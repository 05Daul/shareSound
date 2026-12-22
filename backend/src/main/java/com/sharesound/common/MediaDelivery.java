package com.sharesound.common;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

/**
 * 미디어 파일 응답과 주소. 주소에 붙는 v는 저장 파일이 바뀌면 바뀌므로, 같은 주소의 내용은 바뀌지 않아
 * 1년 동안 공개 캐시해도 된다. 같은 키에 덮어쓰는 파일(derived, thumb)은 READY가 되기 전에만 쓰이고, 응답 주소는 READY 뒤에만 생긴다.
 * ETag와 Last-Modified를 붙이면 Spring이 조건부 요청에 304를, Range 요청에 206을 준다.
 */
public final class MediaDelivery {
    private static final CacheControl IMMUTABLE = CacheControl.maxAge(Duration.ofDays(365)).cachePublic().immutable();

    private MediaDelivery() {}

    public static ResponseEntity<Resource> immutable(Resource resource, MediaType type) {
        try {
            long modified = resource.lastModified();
            long length = resource.contentLength();
            return ResponseEntity.ok().cacheControl(IMMUTABLE)
                    .eTag(Long.toHexString(modified) + "-" + Long.toHexString(length))
                    .lastModified(modified)
                    .contentType(type).body(resource);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /**
     * 저장 키와 행의 생성 시각에서 만든 버전을 붙인 주소. 키를 드러내지 않으려고 해시만 쓴다.
     * 생성 시각을 넣는 것은 DB를 비워 id가 다시 1부터 시작해도 고정 키(derived/{id})의 주소가 옛 캐시와 겹치지 않게 하려는 것이다.
     */
    public static String versioned(String path, String key, Instant createdAt) {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256")
                    .digest((key + "|" + createdAt.toEpochMilli()).getBytes(StandardCharsets.UTF_8));
            return path + "?v=" + HexFormat.of().formatHex(hash, 0, 8);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
