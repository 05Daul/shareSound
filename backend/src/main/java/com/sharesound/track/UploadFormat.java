package com.sharesound.track;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import org.springframework.http.MediaType;

/** 허용하는 업로드 형식. 확장자와 파일 앞부분(시그니처)이 모두 맞아야 통과한다. */
public enum UploadFormat {
    MP3("mp3", "audio/mpeg", Kind.AUDIO),
    WAV("wav", "audio/wav", Kind.AUDIO),
    M4A("m4a", "audio/mp4", Kind.AUDIO),
    JPG("jpg", "image/jpeg", Kind.IMAGE),
    PNG("png", "image/png", Kind.IMAGE),
    WEBP("webp", "image/webp", Kind.IMAGE),
    MP4("mp4", "video/mp4", Kind.VIDEO),
    MOV("mov", "video/quicktime", Kind.VIDEO),
    WEBM("webm", "video/webm", Kind.VIDEO);

    public enum Kind { AUDIO, IMAGE, VIDEO }

    public static final int HEADER_BYTES = 12;

    private final String extension;
    private final String mediaType;
    private final Kind kind;

    UploadFormat(String extension, String mediaType, Kind kind) {
        this.extension = extension;
        this.mediaType = mediaType;
        this.kind = kind;
    }

    public String extension() { return extension; }
    public MediaType mediaType() { return MediaType.parseMediaType(mediaType); }

    public static List<UploadFormat> audioFormats() { return of(Kind.AUDIO); }
    public static List<UploadFormat> imageFormats() { return of(Kind.IMAGE); }
    public static List<UploadFormat> videoFormats() { return of(Kind.VIDEO); }

    private static List<UploadFormat> of(Kind kind) {
        return Arrays.stream(values()).filter(f -> f.kind == kind).toList();
    }

    /** 파일 이름의 확장자(jpeg는 jpg로 본다)와 header의 시그니처가 같은 형식이면 그 형식을 돌려준다. */
    public static Optional<UploadFormat> detect(String filename, byte[] header, List<UploadFormat> allowed) {
        String ext = extensionOf(filename);
        return allowed.stream()
                .filter(f -> f.extension.equals(ext) && f.matches(header))
                .findFirst();
    }

    public static Optional<UploadFormat> fromKey(String key) {
        String ext = extensionOf(key);
        return Arrays.stream(values()).filter(f -> f.extension.equals(ext)).findFirst();
    }

    private static String extensionOf(String name) {
        if (name == null) return "";
        int dot = name.lastIndexOf('.');
        String ext = dot < 0 ? "" : name.substring(dot + 1).toLowerCase();
        return ext.equals("jpeg") ? "jpg" : ext;
    }

    private boolean matches(byte[] h) {
        return switch (this) {
            case MP3 -> startsWith(h, 0, "ID3") || (h.length >= 2 && (h[0] & 0xFF) == 0xFF && (h[1] & 0xE0) == 0xE0);
            case WAV -> startsWith(h, 0, "RIFF") && startsWith(h, 8, "WAVE");
            case M4A, MP4 -> startsWith(h, 4, "ftyp");
            // 오래된 QuickTime 파일은 ftyp 없이 moov나 mdat 같은 박스로 시작한다.
            case MOV -> startsWith(h, 4, "ftyp") || startsWith(h, 4, "moov") || startsWith(h, 4, "mdat") || startsWith(h, 4, "wide");
            case WEBM -> h.length >= 4 && (h[0] & 0xFF) == 0x1A && (h[1] & 0xFF) == 0x45 && (h[2] & 0xFF) == 0xDF && (h[3] & 0xFF) == 0xA3;
            case JPG -> h.length >= 3 && (h[0] & 0xFF) == 0xFF && (h[1] & 0xFF) == 0xD8 && (h[2] & 0xFF) == 0xFF;
            case PNG -> h.length >= 8 && (h[0] & 0xFF) == 0x89 && startsWith(h, 1, "PNG\r\n") && h[6] == 0x1A && h[7] == 0x0A;
            case WEBP -> startsWith(h, 0, "RIFF") && startsWith(h, 8, "WEBP");
        };
    }

    private static boolean startsWith(byte[] h, int offset, String text) {
        byte[] t = text.getBytes(StandardCharsets.ISO_8859_1);
        if (h.length < offset + t.length) return false;
        for (int i = 0; i < t.length; i++) {
            if (h[offset + i] != t[i]) return false;
        }
        return true;
    }
}
