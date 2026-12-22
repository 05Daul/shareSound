package com.sharesound.auth;

import java.util.Set;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.JwtTimestampValidator;

/** Google ID 토큰을 검증한다. 서명은 전달받은 디코더가, 발급자와 대상은 {@link #validator}가 확인한다. */
public class GoogleVerifier implements SocialVerifier {
    private static final Set<String> ISSUERS = Set.of("https://accounts.google.com", "accounts.google.com");

    private final JwtDecoder decoder;

    public GoogleVerifier(JwtDecoder decoder) {
        this.decoder = decoder;
    }

    public static OAuth2TokenValidator<Jwt> validator(String clientId) {
        OAuth2TokenValidator<Jwt> issuerAndAudience = jwt -> {
            boolean ok = !clientId.isBlank()
                    && jwt.getIssuer() != null
                    && ISSUERS.contains(jwt.getIssuer().toString())
                    && jwt.getAudience() != null
                    && jwt.getAudience().contains(clientId);
            return ok
                    ? OAuth2TokenValidatorResult.success()
                    : OAuth2TokenValidatorResult.failure(new OAuth2Error("invalid_token", "발급자 또는 대상이 올바르지 않습니다.", null));
        };
        return new DelegatingOAuth2TokenValidator<>(new JwtTimestampValidator(), issuerAndAudience);
    }

    @Override
    public String provider() {
        return "google";
    }

    @Override
    public SocialProfile verify(String token) {
        try {
            Jwt jwt = decoder.decode(token);
            return new SocialProfile(jwt.getSubject(), jwt.getClaimAsString("email"), jwt.getClaimAsString("name"));
        } catch (BadJwtException e) {
            throw new AuthException("Google 토큰이 올바르지 않습니다.");
        } catch (JwtException e) { // 공개 키를 받지 못했다. 토큰 탓이 아니다
            throw SocialVerifier.unavailable("Google", e);
        }
    }
}
