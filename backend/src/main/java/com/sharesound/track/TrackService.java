package com.sharesound.track;

import com.sharesound.clip.ClipRepository;
import com.sharesound.common.ApiException;
import com.sharesound.common.PageResponse;
import com.sharesound.common.Paging;
import com.sharesound.track.UploadFiles.StoredFile;
import com.sharesound.track.TrackDtos.TrackMeta;
import com.sharesound.track.TrackDtos.TrackResponse;
import com.sharesound.track.processing.AudioInfo;
import com.sharesound.track.processing.AudioProcessor;
import com.sharesound.media.MediaToolException;
import com.sharesound.media.ImageProcessor;
import com.sharesound.media.ImageUploads;
import com.sharesound.media.InvalidMediaException;
import com.sharesound.playcount.PlayCounter;
import com.sharesound.playcount.PlayCounter.Viewer;
import com.sharesound.user.UserRepository;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;

@Service
public class TrackService {
    private static final Logger log = LoggerFactory.getLogger(TrackService.class);

    private final TrackRepository tracks;
    private final ClipRepository clips;
    private final UserRepository users;
    private final UploadFiles files;
    private final UploadProperties limits;
    private final AudioProcessor audio;
    private final ImageUploads imageUploads;
    private final PlayCounter playCounter;

    public TrackService(TrackRepository tracks, ClipRepository clips, UserRepository users,
                        UploadFiles files, UploadProperties limits, AudioProcessor audio, ImageUploads imageUploads,
                        PlayCounter playCounter) {
        this.tracks = tracks;
        this.clips = clips;
        this.users = users;
        this.files = files;
        this.limits = limits;
        this.audio = audio;
        this.imageUploads = imageUploads;
        this.playCounter = playCounter;
    }

    /**
     * 크기, 형식, ffprobe 검증을 모두 통과한 뒤에만 저장소에 쓴다. 트랙은 PROCESSING으로 시작하고,
     * 변환과 파형 계산은 워커가 맡는다. 커버는 JPEG로 다시 만들어 저장한다(EXIF 제거). DB 저장이 실패하면 방금 쓴 파일을 지운다.
     * 오래 걸리는 ffprobe 동안 DB 연결을 잡지 않도록 이 메서드는 트랜잭션으로 감싸지 않는다.
     */
    public TrackResponse upload(Long userId, TrackMeta meta, MultipartFile audioFile, MultipartFile cover) {
        UploadFormat audioFormat = files.check(audioFile, UploadFormat.audioFormats(), limits.maxAudio().toBytes(), "음원");
        UploadFormat coverFormat = cover == null || cover.isEmpty() ? null
                : files.check(cover, UploadFormat.imageFormats(), limits.maxCover().toBytes(), "커버 이미지");
        AudioInfo info = probe(audioFile, audioFormat);

        String audioKey = null;
        String coverKey = null;
        try {
            audioKey = files.store("tracks/audio", audioFormat, audioFile);
            if (coverFormat != null) coverKey = imageUploads.store("tracks/cover", cover, coverFormat, ImageProcessor.Kind.COVER);
            Track track = new Track(users.getReferenceById(userId), meta.title().trim(), audioKey, coverKey, info.durationSec());
            Track saved = tracks.saveAndFlush(track);
            return TrackResponse.from(tracks.findById(saved.getId()).orElseThrow(), true);
        } catch (RuntimeException | IOException e) {
            files.deleteQuietly(audioKey);
            files.deleteQuietly(coverKey);
            if (e instanceof IOException) throw new IllegalStateException("파일을 저장하지 못했습니다.", e);
            throw (RuntimeException) e;
        }
    }

    private AudioInfo probe(MultipartFile file, UploadFormat format) {
        Path temp = null;
        try {
            temp = Files.createTempFile("upload-", "." + format.extension());
            file.transferTo(temp);
            return audio.probe(temp, format);
        } catch (InvalidMediaException e) {
            throw ApiException.badRequest(e.getMessage());
        } catch (MediaToolException | IOException e) {
            log.error("음원을 분석하지 못했습니다.", e);
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "음원을 분석할 수 없습니다. 잠시 후 다시 시도하세요.");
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

    @Transactional(readOnly = true)
    public PageResponse<TrackResponse> list(Long userId, int page, int size) {
        PageRequest request = pageRequest(page, size);
        Page<Track> result = userId == null
                ? tracks.findByStatus(TrackStatus.READY, request)
                : tracks.findByUserIdAndStatus(userId, TrackStatus.READY, request);
        return page(result, false);
    }

    /** 내 트랙 전부. 처리 중과 실패한 트랙, 실패 사유도 보인다. */
    @Transactional(readOnly = true)
    public PageResponse<TrackResponse> mine(Long userId, int page, int size) {
        return page(tracks.findByUserId(userId, pageRequest(page, size)), true);
    }

    private static PageResponse<TrackResponse> page(Page<Track> result, boolean forOwner) {
        return new PageResponse<>(result.map(t -> TrackResponse.from(t, forOwner)).getContent(), result.getNumber(),
                result.getSize(), result.getTotalElements());
    }

    private static PageRequest pageRequest(int page, int size) {
        return Paging.newestFirst(page, size);
    }

    @Transactional(readOnly = true)
    public TrackResponse get(Long id) {
        return TrackResponse.from(find(id), false);
    }

    @Transactional(readOnly = true)
    public StoredFile audio(Long id) {
        Track track = find(id);
        if (track.getStatus() != TrackStatus.READY) throw notReady(track);
        return files.stored(track.getAudioKey(), "음원");
    }

    @Transactional(readOnly = true)
    public StoredFile cover(Long id) {
        String key = find(id).getCoverKey();
        if (key == null) throw ApiException.notFound("커버 이미지가 없습니다.");
        return files.stored(key, "커버 이미지");
    }

    /** 셌든 안 셌든 결과는 같다(204). 숫자를 올리지 못하면(없음, 처리 중) 남긴 기록도 함께 취소된다. */
    @Transactional
    public void play(Long id, Viewer viewer) {
        if (playCounter.admit(PlayCounter.Kind.TRACK, id, viewer) && tracks.incrementPlays(id) == 1) return;
        Track track = find(id);
        if (track.getStatus() != TrackStatus.READY) throw notReady(track);
    }

    private static ApiException notReady(Track track) {
        String message = track.getStatus() == TrackStatus.FAILED
                ? "처리에 실패한 트랙입니다." : "아직 처리 중인 트랙입니다. 잠시 후 다시 시도하세요.";
        return new ApiException(HttpStatus.CONFLICT, message);
    }

    /** 소유자만 지울 수 있다. 파일은 DB 삭제가 커밋된 뒤에 지운다. */
    @Transactional
    public void delete(Long userId, Long id) {
        Track track = find(id);
        if (!track.getUser().getId().equals(userId)) throw ApiException.forbidden("내 트랙만 삭제할 수 있습니다.");
        List<String> keys = Arrays.asList(track.getAudioKey(), track.getCoverKey());
        clips.detachTrack(id);
        tracks.delete(track);
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                keys.forEach(files::deleteQuietly);
            }
        });
    }

    private Track find(Long id) {
        return tracks.findById(id).orElseThrow(() -> ApiException.notFound("트랙을 찾을 수 없습니다."));
    }
}
