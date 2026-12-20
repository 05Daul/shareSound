package com.sharesound.track.processing;

import com.sharesound.media.InvalidMediaException;
import com.sharesound.track.UploadFormat;
import java.nio.file.Path;
import java.util.List;

/** 오디오 파일을 검증하고 변환하는 도구. 테스트에서는 가짜로 바꾼다. */
public interface AudioProcessor {
    /** 올바른 오디오인지, 길이가 범위 안인지 확인한다. 아니면 {@link InvalidMediaException}. */
    AudioInfo probe(Path file, UploadFormat format);

    /** wav를 AAC(m4a)로 바꾼다. */
    void transcodeToM4a(Path in, Path out, AudioInfo info);

    /** 막대 {@value WaveformBuilder#BARS}개, 각 0~100. */
    List<Integer> waveform(Path file, UploadFormat format);
}
