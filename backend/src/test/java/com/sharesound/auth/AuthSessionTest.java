package com.sharesound.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/** 리프레시 토큰의 교체, 응답 유실, 도난 판정과 소셜 가입의 경계 조건. */
@SpringBootTest
@Import(FakeSocialConfig.class)
class AuthSessionTest {
    @Autowired AuthService auth;
    @Autowired RefreshTokenRepository tokens;
    @Autowired SocialAccountRepository accounts;
    @MockitoBean Clock clock;

    private Instant now = Instant.parse("2026-01-01T00:00:00.123456789Z");

    @BeforeEach
    void start() {
        advance(Duration.ZERO);
    }

    private void advance(Duration d) {
        now = now.plus(d);
        when(clock.instant()).thenReturn(now);
    }

    private static SocialProfile someone(String id) {
        return new SocialProfile(id, null, "tester");
    }

    private String login(String id) {
        return auth.login("fake", someone(id)).refreshToken();
    }

    private String refresh(String token) {
        return auth.refresh(token).refreshToken();
    }

    private void assertRejected(String token) {
        assertThatThrownBy(() -> auth.refresh(token)).isInstanceOf(AuthException.class);
    }

    @Test
    void 응답을_못_받아_옛_토큰을_바로_다시_보내면_로그인이_이어진다() {
        String first = login("lost");
        refresh(first); // 응답이 사라졌다
        advance(Duration.ofSeconds(29));
        String retried = refresh(first);
        advance(Duration.ofMinutes(15));
        refresh(retried);
    }

    @Test
    void 유예가_지난_뒤_옛_토큰이_오면_그_로그인만_끊고_다른_기기는_둔다() {
        String phone = login("two-devices");
        String laptop = login("two-devices");
        String current = refresh(phone);
        advance(Duration.ofSeconds(31));
        assertRejected(phone);
        assertRejected(current);
        refresh(laptop);
    }

    @Test
    void 훔친_토큰을_유예_안에_써도_주인이_다음에_갱신할_때_둘_다_끊긴다() {
        String stolen = login("theft");
        String owner = refresh(stolen);
        String thief = refresh(stolen); // 유예 안이라 통과한다
        advance(Duration.ofMinutes(15));
        assertRejected(owner); // 밀려난 토큰이 다시 왔으므로 도난이다
        assertRejected(thief);
    }

    @Test
    void 같은_토큰을_동시에_써도_살아남는_토큰은_하나다() throws Exception {
        for (int round = 0; round < 5; round++) {
            String token = login("race-" + round);
            String family = tokens.findByTokenHash(AuthService.hash(token)).orElseThrow().getFamily();
            together(8, () -> refresh(token));
            assertThat(tokens.countLive(family)).isEqualTo(1);
        }
    }

    @Test
    void 로그아웃하면_응답을_못_받은_새_토큰까지_끊긴다() {
        String first = login("logout");
        String second = refresh(first);
        auth.logout(first);
        assertRejected(second);
        assertRejected(first);
    }

    @Test
    void 만료되거나_폐기된_토큰은_정리하고_쓰던_토큰은_남긴다() {
        String expired = login("purge-old");
        advance(Duration.ofDays(31));
        String loggedOut = login("purge-out");
        auth.logout(loggedOut);
        String live = login("purge-live");
        auth.purge();
        auth.purge();
        assertThat(tokens.findByTokenHash(AuthService.hash(expired))).isEmpty();
        assertThat(tokens.findByTokenHash(AuthService.hash(loggedOut))).isEmpty();
        refresh(live);
    }

    @Test
    void 같은_계정의_첫_로그인이_동시에_와도_모두_같은_사용자로_성공한다() throws Exception {
        String id = UUID.randomUUID().toString();
        List<Long> users = together(8, () -> auth.login("fake", someone(id)).user().id());
        assertThat(users).hasSize(8).containsOnly(users.getFirst());
    }

    @Test
    void 긴_이름은_글자를_깨지_않게_50자로_줄이고_없으면_기본_이름을_쓴다() {
        assertThat(nameOf("가".repeat(60))).isEqualTo("가".repeat(50));
        // 이모지는 두 칸(서로게이트 쌍)이다. 50번째 칸이 쌍의 가운데면 그 앞에서 자른다.
        assertThat(nameOf("a" + "😀".repeat(30))).isEqualTo("a" + "😀".repeat(24));
        assertThat(nameOf("  ")).isEqualTo("user");
        assertThat(nameOf(null)).isEqualTo("user");
    }

    private String nameOf(String socialName) {
        return auth.login("fake", new SocialProfile(UUID.randomUUID().toString(), null, socialName)).user().name();
    }

    private static <T> List<T> together(int count, Callable<T> action) throws Exception {
        CountDownLatch go = new CountDownLatch(1);
        try (ExecutorService pool = Executors.newFixedThreadPool(count)) {
            List<Future<T>> futures = new ArrayList<>();
            for (int i = 0; i < count; i++) {
                futures.add(pool.submit(() -> {
                    go.await();
                    return action.call();
                }));
            }
            go.countDown();
            List<T> results = new ArrayList<>();
            for (Future<T> f : futures) results.add(f.get());
            return results;
        }
    }
}
