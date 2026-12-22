package com.sharesound.user;

import com.sharesound.clip.ClipRepository;
import com.sharesound.common.ApiException;
import com.sharesound.media.ImageProcessor;
import com.sharesound.media.ImageUploads;
import com.sharesound.track.TrackRepository;
import com.sharesound.track.TrackStatus;
import com.sharesound.track.UploadFiles;
import com.sharesound.track.UploadFiles.StoredFile;
import com.sharesound.track.UploadFormat;
import com.sharesound.track.UploadProperties;
import com.sharesound.user.UserDtos.ProfileResponse;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

@Service
public class UserService {
    private static final String AVATAR_FOLDER = "users/avatar";

    private final UserRepository users;
    private final TrackRepository tracks;
    private final ClipRepository clips;
    private final UploadFiles files;
    private final ImageUploads imageUploads;
    private final UploadProperties limits;

    public UserService(UserRepository users, TrackRepository tracks, ClipRepository clips, UploadFiles files,
                       ImageUploads imageUploads, UploadProperties limits) {
        this.users = users;
        this.tracks = tracks;
        this.clips = clips;
        this.files = files;
        this.imageUploads = imageUploads;
        this.limits = limits;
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
        if (trimmed.isEmpty() || trimmed.length() > User.NAME_MAX) throw ApiException.badRequest("이름은 1~50자여야 합니다.");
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
        String newKey = imageUploads.store(AVATAR_FOLDER, file, format, ImageProcessor.Kind.AVATAR);
        try {
            users.setAvatarKey(id, newKey);
        } catch (RuntimeException e) {
            files.deleteQuietly(newKey);
            throw e;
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

}
