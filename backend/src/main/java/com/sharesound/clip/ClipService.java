package com.sharesound.clip;

import com.sharesound.clip.ClipDtos.ClipMeta;
import com.sharesound.clip.ClipDtos.ClipResponse;
import com.sharesound.clip.processing.VideoInfo;
import com.sharesound.clip.processing.VideoProcessor;
import com.sharesound.common.ApiException;
import com.sharesound.common.PageResponse;
import com.sharesound.common.Paging;
import com.sharesound.media.InvalidMediaException;
import com.sharesound.media.MediaToolException;
import com.sharesound.playcount.PlayCounter;
import com.sharesound.playcount.PlayCounter.Viewer;
import com.sharesound.track.Track;
import com.sharesound.track.TrackRepository;
import com.sharesound.track.TrackStatus;
import com.sharesound.track.UploadFiles;
import com.sharesound.track.UploadFiles.StoredFile;
import com.sharesound.track.UploadFormat;
import com.sharesound.track.UploadProperties;
import com.sharesound.user.User;
import com.sharesound.user.UserRepository;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.temporal.ChronoUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;

@Service
public class ClipService {
    private static final Logger log = LoggerFactory.getLogger(ClipService.class);

    private final ClipRepository clips;
    private final TrackRepository tracks;
    private final UserRepository users;
    private final UploadFiles files;
    private final UploadProperties limits;
    private final VideoProcessor video;
    private final PlayCounter playCounter;
    private final TransactionTemplate tx;
    private final Clock clock;

    public ClipService(ClipRepository clips, TrackRepository tracks, UserRepository users,
                       UploadFiles files, UploadProperties limits, VideoProcessor video, PlayCounter playCounter,
                       PlatformTransactionManager txManager, Clock clock) {
        this.clips = clips;
        this.tracks = tracks;
        this.users = users;
        this.files = files;
        this.limits = limits;
        this.video = video;
        this.playCounter = playCounter;
        this.tx = new TransactionTemplate(txManager);
        this.clock = clock;
    }

    /**
     * 크기, 형식, ffprobe 검증을 모두 통과한 뒤에만 저장소에 쓴다. 클립은 PROCESSING으로 시작하고,
     * 변환과 썸네일 생성은 워커가 맡는다. DB 저장이 실패하면 방금 쓴 파일을 지운다.
     * 오래 걸리는 ffprobe 동안 DB 연결을 잡지 않도록 이 메서드는 트랜잭션으로 감싸지 않는다.
     * 행은 사용자 행을 잠근 짧은 트랜잭션에서 넣는다. 그 사이에 계정이 지워졌으면 401이고 방금 쓴 파일을 지운다.
     */
    public ClipResponse upload(Long userId, ClipMeta meta, MultipartFile videoFile) {
        UploadFormat format = files.check(videoFile, UploadFormat.videoFormats(), limits.maxVideo().toBytes(), "영상");
        Track track = meta.trackId() == null ? null : readyTrack(meta.trackId());
        VideoInfo info = probe(videoFile, format);

        String key = null;
        try {
            key = files.store("clips/video", format, videoFile);
            String caption = meta.caption() == null || meta.caption().isBlank() ? null : meta.caption().trim();
            String stored = key;
            return tx.execute(status -> {
                User owner = users.lockLiveById(userId).orElseThrow(ApiException::accountGone);
                Clip saved = clips.saveAndFlush(new Clip(owner, track, caption, stored, info.durationSec()));
                return ClipResponse.from(clips.findById(saved.getId()).orElseThrow(), true);
            });
        } catch (RuntimeException | IOException e) {
            files.deleteQuietly(key);
            if (e instanceof IOException) throw new IllegalStateException("파일을 저장하지 못했습니다.", e);
            throw (RuntimeException) e;
        }
    }

    private Track readyTrack(Long trackId) {
        return tracks.findById(trackId).filter(t -> t.getStatus() == TrackStatus.READY)
                .orElseThrow(() -> ApiException.badRequest("부른 곡을 찾을 수 없습니다."));
    }

    private VideoInfo probe(MultipartFile file, UploadFormat format) {
        Path temp = null;
        try {
            temp = Files.createTempFile("upload-", "." + format.extension());
            file.transferTo(temp);
            return video.probe(temp, format);
        } catch (InvalidMediaException e) {
            throw ApiException.badRequest(e.getMessage());
        } catch (MediaToolException | IOException e) {
            log.error("영상을 분석하지 못했습니다.", e);
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "영상을 분석할 수 없습니다. 잠시 후 다시 시도하세요.");
        } finally {
            if (temp != null) {
                try {
                    Files.deleteIfExists(temp);
                } catch (IOException e) {
                    log.warn("임시 파일을 지우지 못했습니다. {}", temp, e);
                }
            }
        }
    }

    /** 완료(READY)된 클립만. userId와 trackId는 둘 다, 하나만, 또는 없이 쓸 수 있다. */
    @Transactional(readOnly = true)
    public PageResponse<ClipResponse> list(Long userId, Long trackId, int page, int size) {
        PageRequest request = Paging.newestFirst(page, size);
        Page<Clip> result;
        if (userId != null && trackId != null) {
            result = clips.findByUserAndLiveTrack(userId, trackId, TrackStatus.READY, request);
        } else if (userId != null) {
            result = clips.findByUserIdAndStatusAndDeletedAtIsNull(userId, TrackStatus.READY, request);
        } else if (trackId != null) {
            result = clips.findByLiveTrack(trackId, TrackStatus.READY, request);
        } else {
            result = clips.findByStatusAndDeletedAtIsNull(TrackStatus.READY, request);
        }
        return page(result, false);
    }

    /** 내 클립 전부. 처리 중과 실패한 클립, 실패 사유도 보인다. */
    @Transactional(readOnly = true)
    public PageResponse<ClipResponse> mine(Long userId, int page, int size) {
        return page(clips.findByUserIdAndDeletedAtIsNull(userId, Paging.newestFirst(page, size)), true);
    }

    private static PageResponse<ClipResponse> page(Page<Clip> result, boolean forOwner) {
        return new PageResponse<>(result.map(c -> ClipResponse.from(c, forOwner)).getContent(), result.getNumber(),
                result.getSize(), result.getTotalElements());
    }

    @Transactional(readOnly = true)
    public ClipResponse get(Long id) {
        return ClipResponse.from(find(id), false);
    }

    @Transactional(readOnly = true)
    public StoredFile video(Long id) {
        Clip clip = find(id);
        if (clip.getStatus() != TrackStatus.READY) throw notReady(clip);
        return files.stored(clip.getVideoKey(), "영상");
    }

    @Transactional(readOnly = true)
    public StoredFile thumbnail(Long id) {
        String key = find(id).getThumbKey();
        if (key == null) throw ApiException.notFound("썸네일이 아직 없습니다.");
        return files.stored(key, "썸네일");
    }

    /** 셌든 안 셌든 결과는 같다(204). 숫자를 올리지 못하면(없음, 처리 중) 남긴 기록도 함께 취소된다. */
    @Transactional
    public void view(Long id, Viewer viewer) {
        if (playCounter.admit(PlayCounter.Kind.CLIP, id, viewer) && clips.incrementViews(id) == 1) return;
        Clip clip = find(id);
        if (clip.getStatus() != TrackStatus.READY) throw notReady(clip);
    }

    private static ApiException notReady(Clip clip) {
        String message = clip.getStatus() == TrackStatus.FAILED
                ? "처리에 실패한 클립입니다." : "아직 처리 중인 클립입니다. 잠시 후 다시 시도하세요.";
        return new ApiException(HttpStatus.CONFLICT, message);
    }

    /** 소유자만 지울 수 있다. 소프트 딜리트라 행과 파일은 남고 지운 시각만 적는다. 이미 지웠으면 404다. */
    @Transactional
    public void delete(Long userId, Long id) {
        Clip clip = find(id);
        if (!clip.getUser().getId().equals(userId)) throw ApiException.forbidden("내 클립만 삭제할 수 있습니다.");
        if (clips.softDelete(id, clock.instant().truncatedTo(ChronoUnit.MICROS)) == 0) {
            throw ApiException.notFound("클립을 찾을 수 없습니다."); // 동시에 지웠다
        }
    }

    private Clip find(Long id) {
        return clips.findById(id).orElseThrow(() -> ApiException.notFound("클립을 찾을 수 없습니다."));
    }
}
