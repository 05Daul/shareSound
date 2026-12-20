package com.sharesound.media;

import com.sharesound.common.ApiException;
import com.sharesound.media.ImageProcessor.Kind;
import com.sharesound.storage.FileStorage;
import com.sharesound.track.UploadFormat;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

/** 올라온 이미지를 JPEG로 다시 만들어 저장한다. 프로필 사진과 트랙 커버가 같이 쓴다. 원본은 저장하지 않는다. */
@Component
public class ImageUploads {
    private static final Logger log = LoggerFactory.getLogger(ImageUploads.class);

    private final ImageProcessor images;
    private final FileStorage storage;

    public ImageUploads(ImageProcessor images, FileStorage storage) {
        this.images = images;
        this.storage = storage;
    }

    /** 저장소 키를 돌려준다. 이미지가 올바르지 않으면 400, 도구를 쓸 수 없으면 503. */
    public String store(String folder, MultipartFile file, UploadFormat format, Kind kind) {
        Path in = null;
        Path out = null;
        try {
            in = Files.createTempFile("image-in-", "." + format.extension());
            out = Files.createTempFile("image-out-", ".jpg");
            file.transferTo(in);
            images.render(in, format, out, kind);
            try (InputStream result = Files.newInputStream(out)) {
                return storage.save(folder, UploadFormat.JPG.extension(), result);
            }
        } catch (InvalidMediaException e) {
            throw ApiException.badRequest(e.getMessage());
        } catch (MediaToolException e) {
            log.error("이미지를 처리하지 못했습니다.", e);
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "이미지를 처리할 수 없습니다. 잠시 후 다시 시도하세요.");
        } catch (IOException e) {
            throw new IllegalStateException("이미지를 저장하지 못했습니다.", e);
        } finally {
            deleteTemp(in);
            deleteTemp(out);
        }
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
