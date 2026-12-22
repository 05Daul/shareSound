package com.sharesound;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.when;

import com.sharesound.track.TrackService;
import com.sharesound.user.User;
import com.sharesound.user.UserRepository;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandlers;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import tools.jackson.databind.json.JsonMapper;

/**
 * 모든 오류 응답의 상태와 본문({"message"})을 실제 포트로 확인한다. MockMvc는 서블릿 컨테이너의 오류 처리(/error)를
 * 거치지 않아, 서버 오류가 401로 바뀌던 문제를 잡지 못했다.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class ErrorContractTest {
    @LocalServerPort int port;
    @Autowired com.sharesound.security.JwtService jwt;
    @MockitoBean TrackService tracks;
    @Autowired UserRepository users;
    @Autowired JdbcClient jdbc;

    /** 토큰의 사용자는 살아 있어야 한다(LiveUserValidator). 없는 id의 토큰은 그 자체로 401이다. */
    private String liveToken() {
        return jwt.issueAccessToken(users.save(new User("error-contract")).getId());
    }

    private final HttpClient client = HttpClient.newHttpClient();

    private HttpResponse<String> send(String method, String path, String body, String... headers) throws Exception {
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .method(method, body == null ? BodyPublishers.noBody() : BodyPublishers.ofString(body));
        if (headers.length > 0) request.headers(headers);
        return client.send(request.build(), BodyHandlers.ofString());
    }

    private static String messageOf(HttpResponse<String> response) {
        var json = JsonMapper.builder().build().readTree(response.body());
        assertThat(json.propertyNames()).as(response.body()).containsExactly("message");
        return json.get("message").asString();
    }

    @ParameterizedTest
    @MethodSource("bugs")
    void 처리하지_않은_예외는_로그인하지_않아도_500이고_내부_정보를_감춘다(RuntimeException bug) throws Exception {
        when(tracks.get(anyLong())).thenThrow(bug);
        HttpResponse<String> response = send("GET", "/api/tracks/1", null);
        assertThat(response.statusCode()).isEqualTo(500);
        assertThat(messageOf(response)).doesNotContain("secret").isNotBlank();
    }

    static Stream<RuntimeException> bugs() {
        return Stream.of(new IllegalStateException("/tmp/secret"), new IllegalArgumentException("/tmp/secret"));
    }

    @ParameterizedTest(name = "{0} {1} → {4}")
    @MethodSource("badRequests")
    void 요청_오류의_본문은_message_하나다(String method, String path, String contentType, String body, int status) throws Exception {
        HttpResponse<String> response = send(method, path, body,
                "Authorization", "Bearer " + liveToken(), "Content-Type", contentType);
        assertThat(response.statusCode()).isEqualTo(status);
        assertThat(messageOf(response)).isNotBlank();
    }

    static Stream<Arguments> badRequests() {
        String json = "application/json";
        return Stream.of(
                Arguments.of("PATCH", "/api/me", json, "{bad", 400),
                Arguments.of("PATCH", "/api/me", json, "{\"name\":\"\"}", 400),
                Arguments.of("GET", "/api/tracks/abc", json, null, 400),
                Arguments.of("GET", "/api/nope", json, null, 404),
                Arguments.of("PUT", "/api/me", json, "{}", 405),
                Arguments.of("POST", "/api/tracks", json, "{}", 415),
                Arguments.of("POST", "/api/auth/social", json, "{\"provider\":\"nope\",\"token\":\"t\"}", 400),
                // 보안 필터가 컨트롤러에 닿기 전에 거절하는 요청. 컨테이너의 /error를 거친다.
                Arguments.of("GET", "/api//tracks", json, null, 400));
    }

    @Test
    void 인증_실패는_401이고_본문과_WWW_Authenticate가_있다() throws Exception {
        for (String[] headers : new String[][] {{}, {"Authorization", "Bearer broken"}}) {
            HttpResponse<String> response = send("GET", "/api/me", null, headers);
            assertThat(response.statusCode()).isEqualTo(401);
            assertThat(messageOf(response)).isNotBlank();
            assertThat(response.headers().firstValue("WWW-Authenticate").orElse("")).startsWith("Bearer");
        }
    }

    @Test
    void 지운_사용자나_없는_사용자의_토큰은_401이고_본문과_WWW_Authenticate가_있다() throws Exception {
        User gone = users.save(new User("error-contract-gone"));
        jdbc.sql("update users set deleted_at = current_timestamp where id = :id").param("id", gone.getId()).update();
        for (String token : new String[] {jwt.issueAccessToken(gone.getId()), jwt.issueAccessToken(Long.MAX_VALUE)}) {
            for (String[] request : new String[][] {{"GET", "/api/me"}, {"DELETE", "/api/me"}, {"GET", "/api/tracks"}}) {
                HttpResponse<String> response = send(request[0], request[1], null, "Authorization", "Bearer " + token);
                assertThat(response.statusCode()).as(request[0] + " " + request[1]).isEqualTo(401);
                assertThat(messageOf(response)).isNotBlank();
                assertThat(response.headers().firstValue("WWW-Authenticate").orElse("")).contains("invalid_token");
            }
        }
    }

    @Test
    void 허용하지_않은_메서드의_응답은_Allow_헤더를_지킨다() throws Exception {
        HttpResponse<String> response = send("PUT", "/api/me", "{}", "Authorization", "Bearer " + liveToken());
        assertThat(response.headers().firstValue("Allow").orElse("")).contains("PATCH");
    }
}
