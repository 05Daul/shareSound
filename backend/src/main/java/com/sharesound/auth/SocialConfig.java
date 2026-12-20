package com.sharesound.auth;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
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
        return new KakaoVerifier(RestClient.builder().baseUrl("https://kapi.kakao.com").build(), appId);
    }
}
