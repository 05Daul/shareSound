package com.sharesound.auth;

import com.sharesound.auth.AuthDtos.AuthResponse;
import com.sharesound.common.ApiException;
import com.sharesound.user.UserDtos.UserResponse;
import com.sharesound.security.JwtProperties;
import com.sharesound.security.JwtService;
import com.sharesound.user.User;
import com.sharesound.user.UserRepository;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class AuthService {
    private static final SecureRandom RANDOM = new SecureRandom();
    /** 바꾼 토큰이 다시 와도 응답 유실로 봐 주는 시간. */
    private static final Duration REUSE_GRACE = Duration.ofSeconds(30);

    private final Map<String, SocialVerifier> verifiers;
    private final SocialAccountRepository socialAccounts;
    private final RefreshTokenRepository refreshTokens;
    private final UserRepository users;
    private final JwtService jwt;
    private final JwtProperties props;
    private final Clock clock;
    private final TransactionTemplate tx;

    public AuthService(List<SocialVerifier> verifiers, SocialAccountRepository socialAccounts,
                       RefreshTokenRepository refreshTokens, UserRepository users,
                       JwtService jwt, JwtProperties props, Clock clock, PlatformTransactionManager txManager) {
        this.verifiers = verifiers.stream().collect(Collectors.toMap(SocialVerifier::provider, Function.identity()));
        this.socialAccounts = socialAccounts;
        this.refreshTokens = refreshTokens;
        this.users = users;
        this.jwt = jwt;
        this.props = props;
        this.clock = clock;
        this.tx = new TransactionTemplate(txManager);
    }

    /** 제공자 서버를 기다리는 동안 DB 연결을 잡지 않도록 트랜잭션으로 감싸지 않는다. */
    public AuthResponse loginWithSocial(String provider, String token) {
        SocialVerifier verifier = verifiers.get(provider);
        if (verifier == null) {
            throw ApiException.badRequest("지원하지 않는 로그인 방식입니다.");
        }
        return login(provider, verifier.verify(token));
    }

    /** 제공자 검증이 끝난 프로필로 사용자를 찾거나 만들고 토큰을 발급한다. */
    public AuthResponse login(String provider, SocialProfile profile) {
        try {
            return tx.execute(status -> findOrCreate(provider, profile));
        } catch (DataIntegrityViolationException e) {
            // 같은 계정의 첫 로그인이 동시에 왔고 상대가 먼저 만들었다. 이제는 찾을 수 있다.
            return tx.execute(status -> findOrCreate(provider, profile));
        }
    }

    /**
     * 살아 있는 연결이 있으면 그 사용자로, 없으면 새 사용자로 로그인한다. 지운 계정은 되살리지 않는다(연결이 끊겨 있다).
     * 사용자 행을 잠가 계정 삭제와 줄을 세운다. 기다리는 사이에 계정이 지워졌으면 새 계정을 만든다.
     */
    private AuthResponse findOrCreate(String provider, SocialProfile profile) {
        User user = socialAccounts.findByProviderAndProviderUserIdAndActiveTrue(provider, profile.providerUserId())
                .flatMap(account -> users.lockLiveById(account.getUser().getId()))
                .orElseGet(() -> {
                    User created = users.save(new User(displayName(profile.name()), profile.email()));
                    socialAccounts.saveAndFlush(new SocialAccount(created, provider, profile.providerUserId()));
                    return created;
                });
        return issue(user, UUID.randomUUID().toString());
    }

    /** 제공자의 이름은 우리 제한(50자)보다 길 수 있다. 이모지 같은 두 칸 문자의 가운데는 자르지 않는다. */
    private static String displayName(String name) {
        if (name == null || name.isBlank()) return "user";
        String trimmed = name.trim();
        if (trimmed.length() <= User.NAME_MAX) return trimmed;
        int end = Character.isHighSurrogate(trimmed.charAt(User.NAME_MAX - 1)) ? User.NAME_MAX - 1 : User.NAME_MAX;
        return trimmed.substring(0, end).trim();
    }

    /**
     * 리프레시 토큰을 새것으로 바꾼다. 묶음(로그인 한 번)마다 쓸 수 있는 토큰은 항상 하나다.
     *
     * <p>이미 바꾼 토큰이 다시 오면 둘 중 하나다. 응답을 못 받은 클라이언트가 다시 보냈거나, 훔친 토큰이다.
     * 바꾼 지 {@link #REUSE_GRACE} 안이면 앞의 것으로 보고 다시 발급하되, 그 사이 나간 토큰은 바꾼 것으로 돌린다.
     * 두 사람이 나눠 가졌다면 밀려난 쪽이 다음에 갱신할 때 유예가 지나 있으므로 도난으로 드러난다.
     * 유예가 지났으면 도난으로 보고 묶음을 폐기한다. 다른 기기의 로그인은 그대로 둔다.
     *
     * <p>사용자 행을 잠가 같은 사용자의 갱신, 로그아웃, 계정 삭제를 한 줄로 세운다. 토큰은 잠근 뒤에 읽어야 최신이다.
     * 지운 계정이면 잠글 행이 없어 거절한다.
     */
    @Transactional(noRollbackFor = AuthException.class)
    public AuthResponse refresh(String rawToken) {
        String hash = hash(rawToken);
        User user = refreshTokens.findUserIdByTokenHash(hash).flatMap(users::lockLiveById).orElseThrow(AuthService::invalid);
        RefreshToken token = refreshTokens.findByTokenHash(hash).orElseThrow(AuthService::invalid);
        Instant now = clock.instant();
        if (token.isRevoked()) throw invalid();
        if (token.isExpired(now)) throw new AuthException("로그인이 만료되었습니다. 다시 로그인하세요.");
        if (token.getUsedAt() != null && !token.getUsedAt().isAfter(now.minus(REUSE_GRACE))) {
            refreshTokens.revokeFamily(token.getFamily());
            throw new AuthException("이미 사용된 리프레시 토큰입니다. 다시 로그인하세요.");
        }
        refreshTokens.retireLive(token.getFamily(), now);
        return issue(user, token.getFamily());
    }

    /** 이 로그인의 토큰을 모두 폐기한다. 응답을 못 받은 새 토큰이 남아 있어도 함께 끊긴다. */
    @Transactional
    public void logout(String rawToken) {
        String hash = hash(rawToken);
        refreshTokens.findUserIdByTokenHash(hash).flatMap(users::lockLiveById)
                .flatMap(user -> refreshTokens.findByTokenHash(hash))
                .ifPresent(token -> refreshTokens.revokeFamily(token.getFamily()));
    }

    /** 어차피 거절할 토큰을 지운다. 교체된 토큰은 도난을 알아보는 데 쓰므로 만료될 때까지 둔다. */
    @Scheduled(initialDelayString = "10m", fixedDelayString = "1h")
    @Transactional
    public void purge() {
        refreshTokens.deleteDead(clock.instant());
    }

    private static AuthException invalid() {
        return new AuthException("리프레시 토큰이 올바르지 않습니다. 다시 로그인하세요.");
    }

    private AuthResponse issue(User user, String family) {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        String raw = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        refreshTokens.save(new RefreshToken(user, family, hash(raw), clock.instant().plus(props.refreshTtl())));
        return new AuthResponse(jwt.issueAccessToken(user.getId()), raw, UserResponse.from(user));
    }

    static String hash(String raw) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(raw.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
