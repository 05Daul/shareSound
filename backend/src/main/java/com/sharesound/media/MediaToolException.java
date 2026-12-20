package com.sharesound.media;

/** ffmpeg나 ffprobe를 실행하지 못했거나 실행이 실패했다. 파일 탓이 아닐 수도 있다. */
public class MediaToolException extends RuntimeException {
    public MediaToolException(String message) {
        super(message);
    }

    public MediaToolException(String message, Throwable cause) {
        super(message, cause);
    }
}
