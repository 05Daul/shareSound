package com.sharesound.track;

import com.sharesound.common.MediaDelivery;
import com.sharesound.user.UserDtos.UserResponse;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;

public final class TrackDtos {
    private TrackDtos() {}

    /** 업로드 요청의 meta 부분. 길이와 파형은 서버가 파일에서 직접 구한다. */
    public record TrackMeta(@NotBlank @Size(max = 100) String title) {}

    /**
     * audioUrl은 READY일 때만 있다. 미디어 주소에는 파일이 바뀌면 바뀌는 v가 붙는다(MediaDelivery). waveform은 READY가 되기 전에는 비어 있다.
     * failureReason은 소유자 목록에서만 채운다.
     */
    public record TrackResponse(
            long id, @NotNull String title, int durationSec, @NotNull List<Integer> waveform, long plays, @NotNull Instant createdAt,
            @NotNull UserResponse user, @NotNull TrackStatus status, @Schema(nullable = true) String audioUrl,
            @Schema(nullable = true) String coverUrl, @Schema(nullable = true) String failureReason) {

        static TrackResponse from(Track t, boolean forOwner) {
            boolean ready = t.getStatus() == TrackStatus.READY;
            return new TrackResponse(
                    t.getId(), t.getTitle(), t.getDurationSec(), parseWaveform(t.getWaveform()), t.getPlays(),
                    t.getCreatedAt(), UserResponse.from(t.getUser()), t.getStatus(),
                    ready ? MediaDelivery.versioned("/api/tracks/" + t.getId() + "/audio", t.getAudioKey(), t.getCreatedAt()) : null,
                    t.getCoverKey() == null ? null
                            : MediaDelivery.versioned("/api/tracks/" + t.getId() + "/cover", t.getCoverKey(), t.getCreatedAt()),
                    forOwner ? t.getFailureReason() : null);
        }
    }

    public static String formatWaveform(List<Integer> waveform) {
        if (waveform == null) return "[]";
        return waveform.stream().map(String::valueOf).collect(Collectors.joining(",", "[", "]"));
    }

    static List<Integer> parseWaveform(String stored) {
        String body = stored.substring(1, stored.length() - 1).trim();
        if (body.isEmpty()) return List.of();
        return Arrays.stream(body.split(",")).map(String::trim).map(Integer::valueOf).toList();
    }
}
