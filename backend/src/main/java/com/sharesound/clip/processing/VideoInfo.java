package com.sharesound.clip.processing;

/** ffprobe가 읽은 영상 정보. 스트림 번호는 변환 때 정확한 스트림을 고르는 데 쓴다. */
public record VideoInfo(String videoCodec, int videoIndex, int audioIndex, int width, int height,
                        double fps, double durationSeconds) {
    /** 반올림한 초. 저장하고 보여주는 길이다. */
    public int durationSec() {
        return (int) Math.round(durationSeconds);
    }
}
