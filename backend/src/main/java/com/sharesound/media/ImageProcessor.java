package com.sharesound.media;

import com.sharesound.track.UploadFormat;
import java.nio.file.Path;

/** 이미지를 검증하고 다시 만드는 도구. 테스트에서는 가짜로 바꾼다. */
public interface ImageProcessor {
    /**
     * 가운데를 기준으로 정사각형으로 잘라 {@value FfmpegImageProcessor#AVATAR_SIZE}px JPEG로 다시 만든다.
     * 메타데이터(EXIF, GPS)는 결과에 남지 않는다. 이미지가 아니거나 너무 크면 {@link InvalidMediaException}.
     */
    void avatar(Path in, UploadFormat format, Path out);
}
