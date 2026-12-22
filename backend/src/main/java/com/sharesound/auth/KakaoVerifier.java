package com.sharesound.auth;

import java.util.Map;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/** 카카오 액세스 토큰을 카카오 서버에 조회해 검증한다. 다른 앱에서 받은 토큰은 app_id로 거른다. */
public class KakaoVerifier implements SocialVerifier {
    private static final ParameterizedTypeReference<Map<String, Object>> MAP = new ParameterizedTypeReference<>() {};

    private final RestClient client;
    private final String appId;

    public KakaoVerifier(RestClient client, String appId) {
        this.client = client;
        this.appId = appId;
    }

    @Override
    public String provider() {
        return "kakao";
    }

    @Override
    public SocialProfile verify(String token) {
        try {
            Map<String, Object> info = client.get().uri("/v1/user/access_token_info")
                    .headers(h -> h.setBearerAuth(token)).retrieve().body(MAP);
            if (info == null || appId.isBlank() || !appId.equals(String.valueOf(info.get("app_id")))) {
                throw new AuthException("이 앱에서 발급한 카카오 토큰이 아닙니다.");
            }
            Map<String, Object> me = client.get().uri("/v2/user/me")
                    .headers(h -> h.setBearerAuth(token)).retrieve().body(MAP);
            if (me == null || me.get("id") == null) {
                throw new AuthException("카카오 사용자 정보를 읽지 못했습니다.");
            }
            Map<String, Object> account = asMap(me.get("kakao_account"));
            Map<String, Object> profile = asMap(account.get("profile"));
            return new SocialProfile(
                    String.valueOf(me.get("id")),
                    (String) account.get("email"),
                    (String) profile.get("nickname"));
        } catch (HttpClientErrorException e) {
            throw new AuthException("카카오 토큰이 올바르지 않습니다.");
        } catch (RestClientException e) { // 카카오가 5xx거나 제한 시간 안에 답하지 않았다
            throw SocialVerifier.unavailable("카카오", e);
        }
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> asMap(Object value) {
        return value instanceof Map<?, ?> m ? (Map<String, Object>) m : Map.of();
    }
}
