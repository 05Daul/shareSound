package com.sharesound.media;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/** 값이 비어 있으면 기본값을 쓴다. */
@ConfigurationProperties("sharesound.processing")
public record ProcessingProperties(
        Boolean enabled, Integer maxAttempts, Duration staleAfter, Integer concurrency, Integer clipConcurrency,
        String ffmpegPath, String ffprobePath, Duration toolTimeout, Integer ffmpegThreads) {

    public ProcessingProperties {
        if (enabled == null) enabled = true;
        if (maxAttempts == null) maxAttempts = 3;
        if (staleAfter == null) staleAfter = Duration.ofMinutes(30);
        if (concurrency == null) concurrency = 2;
        if (clipConcurrency == null) clipConcurrency = 1;
        if (ffmpegPath == null) ffmpegPath = "ffmpeg";
        if (ffprobePath == null) ffprobePath = "ffprobe";
        // 변환이 모든 코어를 쓰면 같은 서버의 API가 느려진다. 절반은 남긴다.
        if (ffmpegThreads == null) ffmpegThreads = Math.max(1, Runtime.getRuntime().availableProcessors() / 2);
        if (toolTimeout == null) toolTimeout = Duration.ofMinutes(10);
    }
}
