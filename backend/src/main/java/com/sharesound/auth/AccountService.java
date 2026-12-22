package com.sharesound.auth;

import com.sharesound.clip.ClipRepository;
import com.sharesound.common.ApiException;
import com.sharesound.track.TrackRepository;
import com.sharesound.user.UserRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 계정 삭제. 소프트 딜리트라 행과 파일은 남는다. 사용자와 그 사용자의 살아 있는 트랙, 클립에 같은 시각을 한 트랜잭션으로 적어,
 * 전에 따로 지운 것과 구분한다(되살릴 때 이 시각으로 고른다). 리프레시 토큰은 자격 증명이라 모두 폐기하고,
 * 소셜 연결은 끊어 같은 소셜 계정으로 다시 로그인하면 새 계정이 된다.
 *
 * <p>사용자 행을 먼저 잠근다. 같은 사용자의 업로드 저장과 토큰 갱신도 이 행을 잠그므로 한 줄로 선다.
 * 앞선 업로드는 커밋된 뒤라 여기서 함께 지워지고, 뒤의 업로드와 갱신은 지운 사용자를 보고 거절된다.
 */
@Service
public class AccountService {
    private final UserRepository users;
    private final TrackRepository tracks;
    private final ClipRepository clips;
    private final SocialAccountRepository socialAccounts;
    private final RefreshTokenRepository refreshTokens;
    private final Clock clock;

    public AccountService(UserRepository users, TrackRepository tracks, ClipRepository clips,
                          SocialAccountRepository socialAccounts, RefreshTokenRepository refreshTokens, Clock clock) {
        this.users = users;
        this.tracks = tracks;
        this.clips = clips;
        this.socialAccounts = socialAccounts;
        this.refreshTokens = refreshTokens;
        this.clock = clock;
    }

    @Transactional
    public void delete(Long userId) {
        users.lockLiveById(userId).orElseThrow(ApiException::accountGone); // 동시에 두 번 지우면 뒤의 것은 401
        Instant at = clock.instant().truncatedTo(ChronoUnit.MICROS); // DB 정밀도로 잘라 같은 시각으로 비교된다
        tracks.softDeleteByUser(userId, at);
        clips.softDeleteByUser(userId, at);
        socialAccounts.deactivateByUserId(userId);
        refreshTokens.revokeAllOfUser(userId);
        users.softDelete(userId, at);
    }
}
