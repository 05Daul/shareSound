package com.sharesound.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandlers;
import java.sql.Connection;
import javax.sql.DataSource;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import tools.jackson.databind.json.JsonMapper;

/**
 * 토큰 검사(LiveUserValidator)는 DB에서 사용자를 찾는다. DB에 닿지 못할 때(연결 고갈, 장애) 이것이 401로 나가면
 * 웹은 갱신을 시도한 뒤 로그아웃 상태가 된다. 장애는 장애로(5xx) 알려야 한다. 연결을 둘로 두고(Flyway가 둘을 쓴다) 테스트가 모두 잡아 고갈을 만든다.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "spring.datasource.hikari.maximum-pool-size=2",
        "spring.datasource.hikari.connection-timeout=250",
        "sharesound.processing.enabled=false"})
class LiveUserDbFailureTest {
    @LocalServerPort int port;
    @Autowired JwtService jwt;
    @Autowired DataSource dataSource;

    private final HttpClient client = HttpClient.newHttpClient();

    @ParameterizedTest(name = "{0} {1}")
    @CsvSource({"GET, /api/me", "GET, /api/tracks", "DELETE, /api/me"})
    void DB에_닿지_못하면_토큰이_붙은_요청은_401이_아니라_5xx다(String method, String path) throws Exception {
        String token = jwt.issueAccessToken(1L);
        HttpResponse<String> response;
        try (Connection a = dataSource.getConnection(); Connection b = dataSource.getConnection()) { // 연결을 모두 잡는다
            response = client.send(HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                    .method(method, HttpRequest.BodyPublishers.noBody())
                    .header("Authorization", "Bearer " + token).build(), BodyHandlers.ofString());
        }
        assertThat(response.statusCode()).as(response.body()).isBetween(500, 599);
        assertThat(response.headers().firstValue("WWW-Authenticate")).isEmpty();
        var json = JsonMapper.builder().build().readTree(response.body());
        assertThat(json.propertyNames()).as(response.body()).containsExactly("message");
    }
}
