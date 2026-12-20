package com.sharesound.auth;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;

@TestConfiguration
public class FakeSocialConfig {
    @Bean
    SocialVerifier fakeVerifier() {
        return new SocialVerifier() {
            public String provider() { return "fake"; }

            public SocialProfile verify(String token) {
                if (!token.startsWith("good-")) throw new AuthException("가짜 토큰이 올바르지 않습니다.");
                return new SocialProfile(token, token + "@example.com", "tester");
            }
        };
    }
}
