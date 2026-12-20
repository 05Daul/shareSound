package com.sharesound.auth;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.Jwt;

class GoogleVerifierTest {
    private static Jwt jwt(String issuer, List<String> audience, Instant exp) {
        return Jwt.withTokenValue("t").header("alg", "RS256")
                .issuer(issuer).audience(audience).subject("1")
                .issuedAt(exp.minusSeconds(3600)).expiresAt(exp).build();
    }

    @Test
    void 발급자와_대상과_만료를_모두_확인한다() {
        var v = GoogleVerifier.validator("my-client");
        Instant future = Instant.now().plusSeconds(600);

        assertThat(v.validate(jwt("https://accounts.google.com", List.of("my-client"), future)).hasErrors()).isFalse();
        assertThat(v.validate(jwt("https://evil.example", List.of("my-client"), future)).hasErrors()).isTrue();
        assertThat(v.validate(jwt("https://accounts.google.com", List.of("other"), future)).hasErrors()).isTrue();
        assertThat(v.validate(jwt("https://accounts.google.com", List.of("my-client"), Instant.now().minusSeconds(600))).hasErrors()).isTrue();
    }

    @Test
    void 클라이언트_ID가_비어_있으면_모두_거부한다() {
        var v = GoogleVerifier.validator("");
        assertThat(v.validate(jwt("https://accounts.google.com", List.of(""), Instant.now().plusSeconds(600))).hasErrors()).isTrue();
    }
}
