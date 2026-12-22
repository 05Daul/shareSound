package com.sharesound.auth;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@TestConfiguration
public class FakeSocialConfig {
    @Bean
    SocialVerifier fakeVerifier() {
        return new SocialVerifier() {
            public String provider() { return "fake"; }

            public SocialProfile verify(String token) {
                // 실제 검증기는 외부 서버를 기다린다. 그동안 DB 연결을 잡고 있으면 다른 요청이 막힌다.
                if (TransactionSynchronizationManager.isActualTransactionActive()) throw new IllegalStateException("트랜잭션 안에서 불렀다");
                if (!token.startsWith("good-")) throw new AuthException("가짜 토큰이 올바르지 않습니다.");
                return new SocialProfile(token, token + "@example.com", "tester");
            }
        };
    }
}
