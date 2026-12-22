package com.sharesound.playcount;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.sharesound.clip.Clip;
import com.sharesound.clip.ClipRepository;
import com.sharesound.playcount.PlayCounter.Kind;
import com.sharesound.track.Track;
import com.sharesound.track.TrackRepository;
import com.sharesound.user.User;
import com.sharesound.user.UserRepository;
import jakarta.servlet.http.Cookie;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Clock;
import java.time.temporal.ChronoUnit;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.TimeZone;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * 재생 수(트랙)와 조회 수(클립)의 중복 제거와 IP 상한. 두 종류를 같은 시험으로 돌린다.
 * 시계는 바꿀 수 있는 것으로 바꿔 끼우고, X-Forwarded-For와 동시 요청은 실제 Tomcat에 HTTP로 보낸다.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureMockMvc
@ActiveProfiles("dev")
@Import(PlayCountTest.ClockConfig.class)
class PlayCountTest {
    @Autowired MockMvc mvc;
    @Autowired TrackRepository tracks;
    @Autowired ClipRepository clips;
    @Autowired UserRepository users;
    @Autowired JdbcClient jdbc;
    @Autowired PlayCounter counter;
    @Autowired MutableClock clock;
    @LocalServerPort int port;

    private final HttpClient http = HttpClient.newHttpClient();

    @TestConfiguration
    static class ClockConfig {
        @Bean
        @Primary
        MutableClock mutableClock() {
            return new MutableClock();
        }
    }

    static class MutableClock extends Clock {
        private volatile Instant now = Instant.now();

        void set(Instant instant) { now = instant; }
        void advance(Duration d) { now = now.plus(d); }

        @Override public Instant instant() { return now; }
        @Override public ZoneId getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(ZoneId zone) { return this; }
    }

    @BeforeEach
    void resetClock() {
        // Linux의 시계는 나노초까지 준다(DB TIMESTAMP는 마이크로초). 어느 OS에서 돌든 같은 조건으로 시험한다.
        clock.set(Instant.now().truncatedTo(ChronoUnit.SECONDS).plusNanos(123_456_789));
    }

    // ---- 도우미 ----
    private long ready(Kind kind) {
        User owner = users.save(new User("owner-" + UUID.randomUUID()));
        if (kind == Kind.TRACK) {
            Track t = tracks.save(new Track(owner, "곡", "tracks/audio/x.mp3", null, 100));
            tracks.complete(t.getId(), "tracks/audio/x.mp3", "[]");
            return t.getId();
        }
        Clip c = clips.save(new Clip(owner, null, null, "clips/video/x.mp4", 30));
        clips.complete(c.getId(), "clips/video/derived/x.mp4", "clips/thumb/x.jpg");
        return c.getId();
    }

    private long processing(Kind kind) {
        User owner = users.save(new User("owner-" + UUID.randomUUID()));
        return kind == Kind.TRACK
                ? tracks.save(new Track(owner, "곡", "tracks/audio/y.mp3", null, 100)).getId()
                : clips.save(new Clip(owner, null, null, "clips/video/y.mp4", 30)).getId();
    }

    private static String path(Kind kind, long id) {
        return kind == Kind.TRACK ? "/api/tracks/" + id + "/play" : "/api/clips/" + id + "/view";
    }

    private long count(Kind kind, long id) {
        String sql = kind == Kind.TRACK ? "select plays from tracks where id = :id" : "select views from clips where id = :id";
        return jdbc.sql(sql).param("id", id).query(Long.class).single();
    }

    private long limitRows(Kind kind, long id) {
        return jdbc.sql("select count(*) from play_limits where kind = :kind and item_id = :id")
                .param("kind", kind.name()).param("id", id).query(Long.class).single();
    }

    private static MockHttpServletRequestBuilder play(Kind kind, long id, String ip) {
        return post(path(kind, id)).with(r -> {
            r.setRemoteAddr(ip);
            return r;
        });
    }

    private String login(String name) throws Exception {
        String body = mvc.perform(post("/api/auth/dev").contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"" + name + "\"}")).andReturn().getResponse().getContentAsString();
        Matcher m = Pattern.compile("\"accessToken\":\"([^\"]+)\"").matcher(body);
        assertThat(m.find()).isTrue();
        return m.group(1);
    }

    /** 실제 Tomcat으로 보낸다. 쿠키는 저장하지 않으므로 쿠키를 주지 않으면 매번 새 익명 사용자다. */
    private int send(Kind kind, long id, String forwardedFor, String cookie) throws Exception {
        HttpRequest.Builder req = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path(kind, id)))
                .POST(HttpRequest.BodyPublishers.noBody());
        if (forwardedFor != null) req.header("X-Forwarded-For", forwardedFor);
        if (cookie != null) req.header("Cookie", PlayViewers.COOKIE + "=" + cookie);
        return http.send(req.build(), HttpResponse.BodyHandlers.discarding()).statusCode();
    }

    private String issuedCookie(MockHttpServletResponse response) {
        Cookie cookie = response.getCookie(PlayViewers.COOKIE);
        assertThat(cookie).isNotNull();
        return cookie.getValue();
    }

    // ---- 보는 사람 ----
    @ParameterizedTest
    @EnumSource(Kind.class)
    void 익명은_쿠키를_받고_같은_쿠키로_반복하면_한_번만_센다(Kind kind) throws Exception {
        long id = ready(kind);
        MockHttpServletResponse first = mvc.perform(play(kind, id, "198.51.100.1"))
                .andExpect(status().isNoContent()).andReturn().getResponse();
        String setCookie = first.getHeader("Set-Cookie");
        assertThat(setCookie).contains("HttpOnly", "SameSite=Lax", "Path=/api", "Max-Age=31536000").doesNotContain("Secure");
        String value = issuedCookie(first);
        assertThat(value).matches("[A-Za-z0-9_-]{43}");

        for (int i = 0; i < 5; i++) {
            mvc.perform(play(kind, id, "198.51.100.1").cookie(new Cookie(PlayViewers.COOKIE, value)))
                    .andExpect(status().isNoContent())
                    .andExpect(header().doesNotExist("Set-Cookie"));
        }
        assertThat(count(kind, id)).isEqualTo(1);

        // 쿠키가 없는 다른 사람은 따로 센다
        mvc.perform(play(kind, id, "198.51.100.1")).andExpect(status().isNoContent());
        assertThat(count(kind, id)).isEqualTo(2);
    }

    @ParameterizedTest
    @EnumSource(Kind.class)
    void 모양이_틀린_쿠키는_없는_것으로_보고_새로_발급한다(Kind kind) throws Exception {
        long id = ready(kind);
        MockHttpServletResponse res = mvc.perform(play(kind, id, "198.51.100.2").cookie(new Cookie(PlayViewers.COOKIE, "short")))
                .andExpect(status().isNoContent()).andReturn().getResponse();
        assertThat(issuedCookie(res)).matches("[A-Za-z0-9_-]{43}");
    }

    @ParameterizedTest
    @EnumSource(Kind.class)
    void 로그인_사용자는_쿠키와_상관없이_사용자_기준으로_한_번만_센다(Kind kind) throws Exception {
        long id = ready(kind);
        String token = login("viewer-" + kind);
        for (int i = 0; i < 3; i++) {
            mvc.perform(play(kind, id, "198.51.100.3").header("Authorization", "Bearer " + token)
                            .cookie(new Cookie(PlayViewers.COOKIE, "c".repeat(42) + i)))
                    .andExpect(status().isNoContent())
                    .andExpect(header().doesNotExist("Set-Cookie"));
        }
        assertThat(count(kind, id)).isEqualTo(1);
    }

    @ParameterizedTest
    @EnumSource(Kind.class)
    void 잘못된_토큰은_다른_공개_경로처럼_401이고_세지_않는다(Kind kind) throws Exception {
        long id = ready(kind);
        mvc.perform(play(kind, id, "198.51.100.4").header("Authorization", "Bearer not-a-token"))
                .andExpect(status().isUnauthorized());
        assertThat(count(kind, id)).isZero();
    }

    @ParameterizedTest
    @EnumSource(Kind.class)
    void 한_시간이_지나면_다시_센다_세지_않은_재생은_창을_늘리지_않는다(Kind kind) throws Exception {
        long id = ready(kind);
        String cookie = issuedCookie(mvc.perform(play(kind, id, "198.51.100.5")).andReturn().getResponse());
        assertThat(count(kind, id)).isEqualTo(1);

        clock.advance(Duration.ofMinutes(59));
        mvc.perform(play(kind, id, "198.51.100.5").cookie(new Cookie(PlayViewers.COOKIE, cookie))).andExpect(status().isNoContent());
        assertThat(count(kind, id)).isEqualTo(1);

        clock.advance(Duration.ofMinutes(1));
        mvc.perform(play(kind, id, "198.51.100.5").cookie(new Cookie(PlayViewers.COOKIE, cookie))).andExpect(status().isNoContent());
        assertThat(count(kind, id)).isEqualTo(2);
    }

    // ---- IP 상한 ----
    @ParameterizedTest
    @EnumSource(Kind.class)
    void 같은_IP는_한_시간에_10번까지만_센다(Kind kind) throws Exception {
        long id = ready(kind);
        for (int i = 0; i < 15; i++) {
            mvc.perform(play(kind, id, "203.0.113.7")).andExpect(status().isNoContent());
        }
        assertThat(count(kind, id)).isEqualTo(10);

        mvc.perform(play(kind, id, "203.0.113.8")).andExpect(status().isNoContent());
        assertThat(count(kind, id)).isEqualTo(11);

        clock.advance(Duration.ofHours(1));
        mvc.perform(play(kind, id, "203.0.113.7")).andExpect(status().isNoContent());
        assertThat(count(kind, id)).isEqualTo(12);
    }

    @ParameterizedTest
    @EnumSource(Kind.class)
    void 이미_센_사람의_재생은_IP_몫을_쓰지_않는다(Kind kind) throws Exception {
        long id = ready(kind);
        String cookie = issuedCookie(mvc.perform(play(kind, id, "203.0.113.9")).andReturn().getResponse());
        for (int i = 0; i < 20; i++) {
            mvc.perform(play(kind, id, "203.0.113.9").cookie(new Cookie(PlayViewers.COOKIE, cookie)));
        }
        for (int i = 0; i < 20; i++) mvc.perform(play(kind, id, "203.0.113.9"));
        assertThat(count(kind, id)).isEqualTo(10);
    }

    // ---- 상태 ----
    @ParameterizedTest
    @EnumSource(Kind.class)
    void 처리_중이면_409이고_기록도_남지_않는다(Kind kind) throws Exception {
        long id = processing(kind);
        mvc.perform(play(kind, id, "198.51.100.6")).andExpect(status().isConflict());
        assertThat(count(kind, id)).isZero();
        assertThat(limitRows(kind, id)).isZero();
    }

    @ParameterizedTest
    @EnumSource(Kind.class)
    void 없는_항목은_404(Kind kind) throws Exception {
        mvc.perform(play(kind, 987654321L, "198.51.100.6")).andExpect(status().isNotFound());
        assertThat(limitRows(kind, 987654321L)).isZero();
    }

    // ---- 동시 요청(실제 서버) ----
    @ParameterizedTest
    @EnumSource(Kind.class)
    void 같은_사람이_동시에_보내도_한_번만_세고_IP_상한도_넘지_않는다(Kind kind) throws Exception {
        long sameViewer = ready(kind);
        long sameIp = ready(kind);
        String cookie = "v".repeat(43);
        int threads = 24;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        try {
            CountDownLatch start = new CountDownLatch(1);
            List<Future<Integer>> results = new ArrayList<>();
            for (int i = 0; i < threads; i++) {
                results.add(pool.submit(() -> {
                    start.await();
                    return send(kind, sameViewer, null, cookie);
                }));
                results.add(pool.submit(() -> {
                    start.await();
                    return send(kind, sameIp, "192.0.2.50", null);
                }));
            }
            start.countDown();
            for (Future<Integer> r : results) assertThat(r.get()).isEqualTo(204);
        } finally {
            pool.shutdownNow();
        }
        assertThat(count(kind, sameViewer)).isEqualTo(1);
        assertThat(count(kind, sameIp)).isEqualTo(10);
    }

    // ---- X-Forwarded-For(실제 서버) ----
    @ParameterizedTest
    @EnumSource(Kind.class)
    void 신뢰하는_중계가_보낸_X_Forwarded_For를_원래_IP로_쓴다(Kind kind) throws Exception {
        long id = ready(kind);
        for (int i = 0; i < 12; i++) assertThat(send(kind, id, "198.51.100.20", null)).isEqualTo(204);
        assertThat(count(kind, id)).isEqualTo(10);
        // 다른 원래 IP는 따로 센다. 앞에 붙은 값은 클라이언트가 지어낸 것이라 쓰지 않는다(오른쪽부터 신뢰하는 중계를 건너뛴다).
        assertThat(send(kind, id, "198.51.100.20, 198.51.100.21", null)).isEqualTo(204);
        assertThat(count(kind, id)).isEqualTo(11);
        assertThat(send(kind, id, "198.51.100.99, 198.51.100.21", null)).isEqualTo(204);
        assertThat(count(kind, id)).isEqualTo(12);
    }

    // ---- 정리 ----
    @ParameterizedTest
    @EnumSource(Kind.class)
    void 정리는_창이_끝난_기록만_지우고_다시_돌려도_같다(Kind kind) throws Exception {
        long old = ready(kind);
        mvc.perform(play(kind, old, "198.51.100.30")).andExpect(status().isNoContent());
        clock.advance(Duration.ofMinutes(30));
        long recent = ready(kind);
        mvc.perform(play(kind, recent, "198.51.100.30")).andExpect(status().isNoContent());
        clock.advance(Duration.ofMinutes(31));

        assertThat(counter.purgeExpired()).isGreaterThanOrEqualTo(2);
        assertThat(limitRows(kind, old)).isZero();
        assertThat(limitRows(kind, recent)).isEqualTo(2);
        assertThat(counter.purgeExpired()).isZero();
        assertThat(limitRows(kind, recent)).isEqualTo(2);
        assertThat(count(kind, old)).isEqualTo(1);
    }

    // ---- 시간대 ----
    /**
     * 창 시작은 JVM 시간대와 상관없이 UTC 벽시계로 저장된다. 그래서 JVM 시간대가 바뀌어도(재시작, 서버마다 다른 설정) 창이
     * 밀리지 않는다. java.sql.Timestamp로 쓰던 때는 서울에서 쓴 창(UTC+9)을 로스앤젤레스(UTC-8)에서 읽으면 17시간 동안 다시 세지 않았다.
     */
    @ParameterizedTest
    @EnumSource(Kind.class)
    void JVM_시간대가_바뀌어도_창은_UTC_기준으로_한_시간이다(Kind kind) throws Exception {
        long id = ready(kind);
        TimeZone original = TimeZone.getDefault();
        try {
            TimeZone.setDefault(TimeZone.getTimeZone("Asia/Seoul"));
            String cookie = issuedCookie(mvc.perform(play(kind, id, "198.51.100.50")).andReturn().getResponse());
            assertThat(count(kind, id)).isEqualTo(1);
            Instant first = clock.instant().truncatedTo(ChronoUnit.MICROS);
            assertThat(jdbc.sql("select window_start from play_limits where kind = :kind and item_id = :id")
                    .param("kind", kind.name()).param("id", id).query(LocalDateTime.class).list())
                    .hasSize(2).containsOnly(LocalDateTime.ofInstant(first, ZoneOffset.UTC));

            TimeZone.setDefault(TimeZone.getTimeZone("America/Los_Angeles"));
            clock.advance(Duration.ofMinutes(59));
            mvc.perform(play(kind, id, "198.51.100.50").cookie(new Cookie(PlayViewers.COOKIE, cookie))).andExpect(status().isNoContent());
            assertThat(count(kind, id)).isEqualTo(1);

            clock.advance(Duration.ofMinutes(1));
            mvc.perform(play(kind, id, "198.51.100.50").cookie(new Cookie(PlayViewers.COOKIE, cookie))).andExpect(status().isNoContent());
            assertThat(count(kind, id)).isEqualTo(2);

            // 정리도 같은 기준이다. 새 창(방금 시작)은 한 시간이 지나야 지워진다.
            clock.advance(Duration.ofMinutes(59));
            counter.purgeExpired();
            assertThat(limitRows(kind, id)).isEqualTo(2);
            clock.advance(Duration.ofMinutes(1));
            counter.purgeExpired();
            assertThat(limitRows(kind, id)).isZero();
        } finally {
            TimeZone.setDefault(original);
        }
    }

    /** 백엔드 앞의 신뢰 목록에 이 시험의 주소(127.0.0.1)가 없으면, 보낸 X-Forwarded-For는 무시한다. */
    @Nested
    @TestPropertySource(properties = {
            "server.tomcat.remoteip.internal-proxies=10.255.255.1/32",
            "sharesound.play-count.secure-cookie=true"})
    class 신뢰하지_않는_출처 {
        @Autowired MockMvc nestedMvc;
        @LocalServerPort int nestedPort;

        @ParameterizedTest
        @EnumSource(Kind.class)
        void X_Forwarded_For를_바꿔도_IP_상한을_넘지_못한다(Kind kind) throws Exception {
            long id = ready(kind);
            port = nestedPort;
            for (int i = 0; i < 12; i++) assertThat(send(kind, id, "198.51.100." + (100 + i), null)).isEqualTo(204);
            assertThat(count(kind, id)).isEqualTo(10);
        }

        @ParameterizedTest
        @EnumSource(Kind.class)
        void 운영_설정이면_쿠키에_Secure가_붙는다(Kind kind) throws Exception {
            long id = ready(kind);
            String setCookie = nestedMvc.perform(play(kind, id, "198.51.100.40")).andReturn().getResponse().getHeader("Set-Cookie");
            assertThat(setCookie).contains("Secure", "HttpOnly", "SameSite=Lax");
        }
    }
}
