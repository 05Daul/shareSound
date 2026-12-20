package com.sharesound.media;

/** 파일이 올바른 오디오나 영상이 아니다. 업로드 시점에는 400으로 돌려준다. */
public class InvalidMediaException extends RuntimeException {
    public InvalidMediaException(String message) {
        super(message);
    }
}
