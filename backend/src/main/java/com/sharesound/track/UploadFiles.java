package com.sharesound.track;

import com.sharesound.common.ApiException;
import com.sharesound.storage.FileStorage;
import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

/** 트랙과 클립이 같이 쓰는 업로드 파일 검사, 저장, 읽기, 삭제. */
@Component
public class UploadFiles {
    private static final Logger log = LoggerFactory.getLogger(UploadFiles.class);

    private final FileStorage storage;

    public UploadFiles(FileStorage storage) {
        this.storage = storage;
    }

    public record StoredFile(Resource resource, UploadFormat format) {}

    /** 크기, 확장자, 파일 앞부분 순으로 확인한다. 하나라도 어긋나면 저장소에 닿기 전에 거절한다. */
    public UploadFormat check(MultipartFile file, List<UploadFormat> allowed, long maxBytes, String label) {
        if (file == null || file.isEmpty()) throw ApiException.badRequest(label + " 파일이 필요합니다.");
        if (file.getSize() > maxBytes) {
            throw ApiException.tooLarge(label + " 파일은 " + (maxBytes / (1024 * 1024)) + "MB를 넘을 수 없습니다.");
        }
        String allowedText = allowed.stream().map(UploadFormat::extension).collect(Collectors.joining(", "));
        try (InputStream in = file.getInputStream()) {
            byte[] header = in.readNBytes(UploadFormat.HEADER_BYTES);
            return UploadFormat.detect(file.getOriginalFilename(), header, allowed).orElseThrow(() ->
                    ApiException.badRequest(label + " 파일은 " + allowedText + " 형식만 올릴 수 있습니다."));
        } catch (IOException e) {
            throw ApiException.badRequest(label + " 파일을 읽지 못했습니다.");
        }
    }

    public String store(String folder, UploadFormat format, MultipartFile file) throws IOException {
        try (InputStream in = file.getInputStream()) {
            return storage.save(folder, format.extension(), in);
        }
    }

    public StoredFile stored(String key, String label) {
        Resource resource = storage.load(key);
        Optional<UploadFormat> format = UploadFormat.fromKey(key);
        if (!resource.exists() || format.isEmpty()) throw ApiException.notFound(label + " 파일을 찾을 수 없습니다.");
        return new StoredFile(resource, format.get());
    }

    public void deleteQuietly(String key) {
        if (key == null) return;
        try {
            storage.delete(key);
        } catch (IOException e) {
            log.warn("파일을 지우지 못했습니다. key={}", key, e);
        }
    }
}
