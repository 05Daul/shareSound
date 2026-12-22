package com.sharesound.clip;

import com.sharesound.common.MediaDelivery;
import com.sharesound.track.Track;
import com.sharesound.track.TrackStatus;
import com.sharesound.user.UserDtos.UserResponse;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;

public final class ClipDtos {
    private ClipDtos() {}

    /** 업로드 요청의 meta 부분. 길이와 썸네일은 서버가 영상에서 직접 구한다. 둘 다 선택이다. */
    public record ClipMeta(@Size(max = 300) @Schema(nullable = true) String caption, @Schema(nullable = true) Long trackId) {}

    /**
     * videoUrl과 thumbnailUrl은 READY일 때만 있고 파일이 바뀌면 바뀌는 v가 붙는다(MediaDelivery). failureReason은 소유자 목록에서만 채운다.
     * trackId는 부른 곡이며 비어 있을 수 있다. 곡이 지워졌으면 DB의 연결은 남기고 응답에서만 비운다(되살리면 돌아온다).
     */
    public record ClipResponse(
            long id, @Schema(nullable = true) String caption, int durationSec, long views, @NotNull Instant createdAt,
            @NotNull UserResponse user, @Schema(nullable = true) Long trackId, @NotNull TrackStatus status,
            @Schema(nullable = true) String videoUrl, @Schema(nullable = true) String thumbnailUrl,
            @Schema(nullable = true) String failureReason) {

        static ClipResponse from(Clip c, boolean forOwner) {
            boolean ready = c.getStatus() == TrackStatus.READY;
            return new ClipResponse(
                    c.getId(), c.getCaption(), c.getDurationSec(), c.getViews(), c.getCreatedAt(),
                    UserResponse.from(c.getUser()), trackIdOf(c), c.getStatus(),
                    ready ? MediaDelivery.versioned("/api/clips/" + c.getId() + "/video", c.getVideoKey(), c.getCreatedAt()) : null,
                    ready && c.getThumbKey() != null
                            ? MediaDelivery.versioned("/api/clips/" + c.getId() + "/thumbnail", c.getThumbKey(), c.getCreatedAt()) : null,
                    forOwner ? c.getFailureReason() : null);
        }

        private static Long trackIdOf(Clip c) {
            Track track = c.getTrack();
            return track == null || track.getDeletedAt() != null ? null : track.getId();
        }
    }
}
