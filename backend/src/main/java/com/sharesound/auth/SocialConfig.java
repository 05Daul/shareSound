package com.sharesound.auth;

import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.web.client.RestClient;

@Configuration
public class SocialConfig {

    @Bean
    SocialVerifier googleVerifier(@Value("${sharesound.auth.google.client-id}") String clientId) {
        NimbusJwtDecoder decoder = NimbusJwtDecoder.withJwkSetUri("https://www.googleapis.com/oauth2/v3/certs").build();
        decoder.setJwtValidator(GoogleVerifier.validator(clientId));
        return new GoogleVerifier(decoder);
    }

    @Bean
    SocialVerifier kakaoVerifier(@Value("${sharesound.auth.kakao.app-id}") String appId) {
        // 기본값은 제한 시간이 없어, 카카오가 답하지 않으면 요청이 끝없이 기다린다.
        var http = new SimpleClientHttpRequestFactory();
        http.setConnectTimeout(Duration.ofSeconds(3));
        http.setReadTimeout(Duration.ofSeconds(5));
        return new KakaoVerifier(RestClient.builder().requestFactory(http).baseUrl("https://kapi.kakao.com").build(), appId);
    }
}
