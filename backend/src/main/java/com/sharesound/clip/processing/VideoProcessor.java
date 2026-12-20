package com.sharesound.clip.processing;

import com.sharesound.media.InvalidMediaException;
import com.sharesound.track.UploadFormat;
import java.nio.file.Path;

/** 영상 파일을 검증하고 변환하는 도구. 테스트에서는 가짜로 바꾼다. */
public interface VideoProcessor {
    /** 올바른 영상인지, 길이와 크기가 범위 안인지 확인한다. 아니면 {@link InvalidMediaException}. */
    VideoInfo probe(Path file, UploadFormat format);

    /** 어떤 입력이든 H.264와 AAC가 든 mp4(faststart)로 바꾼다. */
    void transcode(Path in, Path out, VideoInfo info);

    /** 영상에서 한 장을 JPEG로 뽑는다. */
    void thumbnail(Path video, Path out, int durationSec);
}
