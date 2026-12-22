package com.sharesound.playcount;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import javax.crypto.Mac;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 재생 한 번을 셀지 정한다. 같은 보는 사람은 창(1시간) 안에 1번, 같은 IP는 창 안에 {@link #IP_LIMIT}번까지 센다.
 * 창은 그 보는 사람(또는 IP)의 첫 번째로 센 재생부터 1시간이다. 세지 않은 재생은 창을 늘리지 않는다.
 *
 * <p>판정은 행마다 조건부 UPDATE 한 번과 "있으면 무시하는" INSERT 한 번이다. 같은 행을 동시에 고치려는 요청은
 * DB가 줄을 세우고 뒤의 요청은 바뀐 행으로 조건을 다시 본다. 그래서 서버가 여러 대이거나 동시에 와도 두 번 세지 않는다.
 * 호출하는 쪽의 트랜잭션 안에서 돌아야 하므로(항목의 숫자를 올리는 갱신과 함께 커밋되거나 함께 취소된다) 트랜잭션을 요구한다.
 *
 * <p>{@code window_start}(시간대 없는 TIMESTAMP)에는 UTC 벽시계를 쓴다(PostgreSQL에서 Hibernate가 다른 시각 열에 쓰는 기준과 같다).
 * {@code java.sql.Timestamp}로 넘기면 JVM 시간대의 벽시계가 들어가, JVM 시간대가 바뀌거나 서버마다 다르면 창이 그 차이만큼 밀린다.
 */
@Component
public class PlayCounter {
    public static final Duration WINDOW = Duration.ofHours(1);
    public static final int IP_LIMIT = 10;

    public enum Kind { TRACK, CLIP }

    /** id는 "u:<사용자 id>" 또는 "a:<익명 쿠키>"다. ip는 신뢰하는 중계를 거른 뒤의 원래 IP다. */
    public record Viewer(String id, String ip) {}

    private final JdbcClient jdbc;
    private final Clock clock;
    private final SecretKeySpec hashKey;

    public PlayCounter(JdbcClient jdbc, Clock clock, SecretKey jwtKey) {
        this.jdbc = jdbc;
        this.clock = clock;
        // JWT 서명 키를 그대로 쓰지 않고 용도를 붙여 따로 키를 만든다. 두 용도의 결과가 서로 섞이지 않는다.
        this.hashKey = new SecretKeySpec(hmac(jwtKey, "sharesound:play-count:v1"), "HmacSHA256");
    }

    /** 이 재생을 세도 되면 기록을 남기고 true. 보는 사람을 먼저 본다(이미 센 사람의 재생이 IP 몫을 쓰지 않게). */
    @Transactional(propagation = Propagation.MANDATORY)
    public boolean admit(Kind kind, long itemId, Viewer viewer) {
        Instant now = now();
        return take(kind, itemId, "VIEWER", viewer.id(), 1, now)
                && take(kind, itemId, "IP", viewer.ip(), IP_LIMIT, now);
    }

    /** 창이 끝난 행을 지운다. 몇 번을 불러도 결과가 같다. */
    @Transactional
    public int purgeExpired() {
        return jdbc.sql("delete from play_limits where window_start <= :cutoff")
                .param("cutoff", utc(now().minus(WINDOW))).update();
    }

    /**
     * DB의 TIMESTAMP는 마이크로초까지 저장하며 그 아래를 반올림한다. Linux의 시계는 나노초까지 주므로 그대로 쓰면
     * 저장한 창 시작이 비교 기준보다 살짝 커져, 정확히 1시간이 지난 재생을 세지 않는다. 쓰기 전에 마이크로초로 맞춘다.
     */
    private Instant now() {
        return clock.instant().truncatedTo(ChronoUnit.MICROS);
    }

    /** 시간대 없는 TIMESTAMP 열에 넣을 UTC 벽시계. JVM 시간대와 상관없이 같은 값이 된다. */
    static LocalDateTime utc(Instant instant) {
        return LocalDateTime.ofInstant(instant, ZoneOffset.UTC);
    }

    private boolean take(Kind kind, long itemId, String scope, String value, int limit, Instant now) {
        String subject = Base64.getUrlEncoder().withoutPadding()
                .encodeToString(hmac(hashKey, scope + "\0" + value));
        LocalDateTime nowUtc = utc(now);
        LocalDateTime cutoffUtc = utc(now.minus(WINDOW));
        // 창이 지났으면 새 창을 1번으로 시작하고, 창 안이면 한도 미만일 때만 1을 더한다. SET의 열은 바뀌기 전 값이다.
        int updated = jdbc.sql("""
                        update play_limits set
                          hits = case when window_start <= :cutoff then 1 else hits + 1 end,
                          window_start = case when window_start <= :cutoff then :now else window_start end
                        where kind = :kind and item_id = :item and scope = :scope and subject = :subject
                          and (window_start <= :cutoff or hits < :limit)""")
                .param("cutoff", cutoffUtc).param("now", nowUtc).param("kind", kind.name()).param("item", itemId)
                .param("scope", scope).param("subject", subject).param("limit", limit)
                .update();
        if (updated == 1) return true;
        return jdbc.sql("""
                        insert into play_limits (kind, item_id, scope, subject, window_start, hits)
                        values (:kind, :item, :scope, :subject, :now, 1) on conflict do nothing""")
                .param("kind", kind.name()).param("item", itemId).param("scope", scope)
                .param("subject", subject).param("now", nowUtc)
                .update() == 1;
    }

    private static byte[] hmac(SecretKey key, String message) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(key);
            return mac.doFinal(message.getBytes(StandardCharsets.UTF_8));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }
}
