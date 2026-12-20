package com.sharesound.user;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;

public final class UserDtos {
    private UserDtos() {}

    /** 실제 규칙은 앞뒤 공백을 뺀 1~50자다(UserService.rename). min = 1은 스펙에 minLength 1을 적기 위한 것이다. */
    public record RenameRequest(@NotBlank @Size(min = 1, max = 50) String name) {}

    /** 트랙, 클립, 로그인 응답에 들어가는 작성자 정보. 저장소 키는 내보내지 않는다. */
    public record UserResponse(long id, @NotNull String name, @Schema(nullable = true) String avatarUrl) {
        public static UserResponse from(User user) {
            return new UserResponse(user.getId(), user.getName(), avatarUrlOf(user));
        }
    }

    /** 프로필 화면용. 개수는 완료(READY)된 것만 센다. 이메일은 내보내지 않는다. */
    public record ProfileResponse(long id, @NotNull String name, @Schema(nullable = true) String avatarUrl, @NotNull Instant createdAt, long trackCount, long clipCount) {}

    /** 사진이 바뀌면 v도 바뀌어 브라우저 캐시가 옛 사진을 붙들지 않는다. */
    static String avatarUrlOf(User user) {
        String key = user.getAvatarKey();
        if (key == null) return null;
        String file = key.substring(key.lastIndexOf('/') + 1);
        return "/api/users/" + user.getId() + "/avatar?v=" + file.substring(0, file.lastIndexOf('.'));
    }
}
