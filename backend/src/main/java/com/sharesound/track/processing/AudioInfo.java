package com.sharesound.track.processing;

/** ffprobe가 읽은 오디오 정보. */
public record AudioInfo(String codec, int channels, int sampleRate, double durationSeconds) {
    /** 반올림한 초. 저장하고 보여주는 길이다. */
    public int durationSec() {
        return (int) Math.round(durationSeconds);
    }
}
