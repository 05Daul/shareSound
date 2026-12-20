package com.sharesound.user;

import com.sharesound.clip.ClipRepository;
import com.sharesound.common.ApiException;
import com.sharesound.media.ImageProcessor;
import com.sharesound.media.InvalidMediaException;
import com.sharesound.media.MediaToolException;
import com.sharesound.storage.FileStorage;
import com.sharesound.track.TrackRepository;
import com.sharesound.track.TrackStatus;
import com.sharesound.track.UploadFiles;
import com.sharesound.track.UploadFiles.StoredFile;
import com.sharesound.track.UploadFormat;
import com.sharesound.track.UploadProperties;
import com.sharesound.user.UserDtos.ProfileResponse;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

@Service
public class UserService {
    private static final Logger log = LoggerFactory.getLogger(UserService.class);
    private static final String AVATAR_FOLDER = "users/avatar";

    private final UserRepository users;
    private final TrackRepository tracks;
    private final ClipRepository clips;
    private final UploadFiles files;
    private final FileStorage storage;
    private final UploadProperties limits;
    private final ImageProcessor images;

    public UserService(UserRepository users, TrackRepository tracks, ClipRepository clips, UploadFiles files,
                       FileStorage storage, UploadProperties limits, ImageProcessor images) {
        this.users = users;
        this.tracks = tracks;
        this.clips = clips;
        this.files = files;
        this.storage = storage;
        this.limits = limits;
        this.images = images;
    }

    public ProfileResponse profile(Long id) {
        User user = find(id);
        return new ProfileResponse(user.getId(), user.getName(), UserDtos.avatarUrlOf(user),
                user.getCreatedAt(), tracks.countByUserIdAndStatus(id, TrackStatus.READY),
                clips.countByUserIdAndStatus(id, TrackStatus.READY));
    }

    /** 표시 이름이라 중복을 허용한다. 앞뒤 공백은 지운다. */
    public ProfileResponse rename(Long id, String name) {
        String trimmed = name.trim();
        if (trimmed.isEmpty() || trimmed.length() > 50) throw ApiException.badRequest("이름은 1~50자여야 합니다.");
        find(id);
        users.rename(id, trimmed);
        return profile(id);
    }

    /**
     * 사진을 정사각 JPEG로 다시 만들어 저장한다(메타데이터 제거). 새 파일을 먼저 쓰고 DB 키를 바꾼 뒤에 옛 파일을 지우므로,
     * 중간에 서버가 죽어도 옛 사진이 그대로 남는다.
     */
    public ProfileResponse replaceAvatar(Long id, MultipartFile file) {
        User user = find(id);
        UploadFormat format = files.check(file, UploadFormat.imageFormats(), limits.maxCover().toBytes(), "사진");
        String newKey = null;
        Path in = null;
        Path out = null;
        try {
            in = Files.createTempFile("avatar-in-", "." + format.extension());
            out = Files.createTempFile("avatar-out-", ".jpg");
            file.transferTo(in);
            images.avatar(in, format, out);
            try (InputStream result = Files.newInputStream(out)) {
                newKey = storage.save(AVATAR_FOLDER, UploadFormat.JPG.extension(), result);
            }
            users.setAvatarKey(id, newKey);
        } catch (InvalidMediaException e) {
            throw ApiException.badRequest(e.getMessage());
        } catch (MediaToolException e) {
            log.error("이미지를 처리하지 못했습니다.", e);
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "이미지를 처리할 수 없습니다. 잠시 후 다시 시도하세요.");
        } catch (IOException | RuntimeException e) {
            files.deleteQuietly(newKey);
            if (e instanceof RuntimeException runtime) throw runtime;
            throw new IllegalStateException("사진을 저장하지 못했습니다.", e);
        } finally {
            deleteTemp(in);
            deleteTemp(out);
        }
        files.deleteQuietly(user.getAvatarKey());
        return profile(id);
    }

    public void deleteAvatar(Long id) {
        String old = find(id).getAvatarKey();
        users.setAvatarKey(id, null);
        files.deleteQuietly(old);
    }

    public StoredFile avatar(Long id) {
        String key = find(id).getAvatarKey();
        if (key == null) throw ApiException.notFound("프로필 사진이 없습니다.");
        return files.stored(key, "프로필 사진");
    }

    private User find(Long id) {
        return users.findById(id).orElseThrow(() -> ApiException.notFound("사용자를 찾을 수 없습니다."));
    }

    private static void deleteTemp(Path path) {
        if (path == null) return;
        try {
            Files.deleteIfExists(path);
        } catch (IOException e) {
            log.warn("임시 파일을 지우지 못했습니다. {}", path, e);
        }
    }
}
