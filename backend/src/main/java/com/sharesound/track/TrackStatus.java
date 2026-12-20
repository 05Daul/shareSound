package com.sharesound.track;

public enum TrackStatus {
    /** 업로드 직후. 워커가 변환과 파형 계산을 끝낼 때까지. */
    PROCESSING,
    READY,
    /** 재시도를 모두 소진했다. 원본은 보존된다. */
    FAILED
}
