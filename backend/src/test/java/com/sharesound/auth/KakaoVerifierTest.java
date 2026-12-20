package com.sharesound.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

class KakaoVerifierTest {
    private final RestClient.Builder builder = RestClient.builder().baseUrl("https://kapi.kakao.com");
    private final MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
    private final KakaoVerifier verifier = new KakaoVerifier(builder.build(), "12345");

    @Test
    void 우리_앱의_토큰이면_프로필을_돌려준다() {
        server.expect(requestTo("https://kapi.kakao.com/v1/user/access_token_info"))
                .andExpect(header("Authorization", "Bearer tok"))
                .andRespond(withSuccess("{\"id\":777,\"app_id\":12345}", MediaType.APPLICATION_JSON));
        server.expect(requestTo("https://kapi.kakao.com/v2/user/me"))
                .andRespond(withSuccess("{\"id\":777,\"kakao_account\":{\"email\":\"a@b.c\",\"profile\":{\"nickname\":\"민서\"}}}",
                        MediaType.APPLICATION_JSON));

        assertThat(verifier.verify("tok")).isEqualTo(new SocialProfile("777", "a@b.c", "민서"));
        server.verify();
    }

    @Test
    void 다른_앱의_토큰은_거부한다() {
        server.expect(requestTo("https://kapi.kakao.com/v1/user/access_token_info"))
                .andRespond(withSuccess("{\"id\":777,\"app_id\":99999}", MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> verifier.verify("tok")).isInstanceOf(AuthException.class);
    }

    @Test
    void 카카오가_거절하면_인증_실패다() {
        server.expect(requestTo("https://kapi.kakao.com/v1/user/access_token_info"))
                .andRespond(withStatus(HttpStatus.UNAUTHORIZED));

        assertThatThrownBy(() -> verifier.verify("tok")).isInstanceOf(AuthException.class);
    }
}
