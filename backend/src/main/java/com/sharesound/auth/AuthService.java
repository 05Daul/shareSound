package com.sharesound.auth;

import com.sharesound.auth.AuthDtos.AuthResponse;
import com.sharesound.auth.AuthDtos.UserResponse;
import com.sharesound.security.JwtProperties;
import com.sharesound.security.JwtService;
import com.sharesound.user.User;
import com.sharesound.user.UserRepository;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuthService {
    private static final SecureRandom RANDOM = new SecureRandom();

    private final Map<String, SocialVerifier> verifiers;
    private final SocialAccountRepository socialAccounts;
    private final RefreshTokenRepository refreshTokens;
    private final UserRepository users;
    private final JwtService jwt;
    private final JwtProperties props;

    public AuthService(List<SocialVerifier> verifiers, SocialAccountRepository socialAccounts,
                       RefreshTokenRepository refreshTokens, UserRepository users,
                       JwtService jwt, JwtProperties props) {
        this.verifiers = verifiers.stream().collect(Collectors.toMap(SocialVerifier::provider, Function.identity()));
        this.socialAccounts = socialAccounts;
        this.refreshTokens = refreshTokens;
        this.users = users;
        this.jwt = jwt;
        this.props = props;
    }

    @Transactional
    public AuthResponse loginWithSocial(String provider, String token) {
        SocialVerifier verifier = verifiers.get(provider);
        if (verifier == null) {
            throw new IllegalArgumentException("지원하지 않는 로그인 방식입니다: " + provider);
        }
        SocialProfile profile = verifier.verify(token);
        return login(provider, profile);
    }

    /** 제공자 검증이 끝난 프로필로 사용자를 찾거나 만들고 토큰을 발급한다. */
    @Transactional
    public AuthResponse login(String provider, SocialProfile profile) {
        User user = socialAccounts.findByProviderAndProviderUserId(provider, profile.providerUserId())
                .map(SocialAccount::getUser)
                .orElseGet(() -> {
                    String name = profile.name() == null || profile.name().isBlank() ? "user" : profile.name();
                    User created = users.save(new User(name, profile.email()));
                    socialAccounts.save(new SocialAccount(created, provider, profile.providerUserId()));
                    return created;
                });
        return issue(user);
    }

    /** 사용한 리프레시 토큰은 폐기하고 새로 발급한다. 이미 폐기된 토큰이 다시 오면 그 사용자의 모든 토큰을 폐기한다. */
    @Transactional(noRollbackFor = AuthException.class)
    public AuthResponse refresh(String rawToken) {
        RefreshToken stored = refreshTokens.findByTokenHash(hash(rawToken))
                .orElseThrow(() -> new AuthException("리프레시 토큰이 올바르지 않습니다."));
        if (stored.isRevoked()) {
            refreshTokens.revokeAllByUserId(stored.getUser().getId());
            throw new AuthException("이미 사용된 리프레시 토큰입니다. 다시 로그인하세요.");
        }
        if (stored.isExpired(Instant.now())) {
            throw new AuthException("리프레시 토큰이 만료되었습니다.");
        }
        stored.revoke();
        return issue(stored.getUser());
    }

    @Transactional
    public void logout(String rawToken) {
        refreshTokens.findByTokenHash(hash(rawToken)).ifPresent(RefreshToken::revoke);
    }

    @Transactional(readOnly = true)
    public UserResponse me(Long userId) {
        return users.findById(userId).map(UserResponse::from)
                .orElseThrow(() -> new AuthException("사용자를 찾을 수 없습니다."));
    }

    private AuthResponse issue(User user) {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        String raw = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        refreshTokens.save(new RefreshToken(user, hash(raw), Instant.now().plus(props.refreshTtl())));
        return new AuthResponse(jwt.issueAccessToken(user.getId()), raw, UserResponse.from(user));
    }

    private static String hash(String raw) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(raw.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
