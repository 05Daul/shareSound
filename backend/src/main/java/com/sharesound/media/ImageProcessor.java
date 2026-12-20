package com.sharesound.media;

import com.sharesound.track.UploadFormat;
import java.nio.file.Path;

/** 이미지를 검증하고 JPEG로 다시 만드는 도구. 테스트에서는 가짜로 바꾼다. */
public interface ImageProcessor {
    enum Kind {
        /** 가운데 기준 정사각형으로 잘라 256px. */
        AVATAR,
        /** 비율을 유지하고 긴 변이 1024px를 넘으면 줄인다. 작은 이미지는 키우지 않는다. */
        COVER
    }

    /**
     * 결과 JPEG에는 메타데이터(EXIF, GPS)가 남지 않고 EXIF 방향은 반영된다.
     * 이미지가 아니거나 너무 크면 {@link InvalidMediaException}.
     */
    void render(Path in, UploadFormat format, Path out, Kind kind);
}
