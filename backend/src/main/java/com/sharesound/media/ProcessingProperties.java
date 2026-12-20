package com.sharesound.media;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/** 값이 비어 있으면 기본값을 쓴다. */
@ConfigurationProperties("sharesound.processing")
public record ProcessingProperties(
        Boolean enabled, Integer maxAttempts, Duration staleAfter, Integer concurrency, Integer clipConcurrency,
        String ffmpegPath, String ffprobePath, Duration toolTimeout) {

    public ProcessingProperties {
        if (enabled == null) enabled = true;
        if (maxAttempts == null) maxAttempts = 3;
        if (staleAfter == null) staleAfter = Duration.ofMinutes(30);
        if (concurrency == null) concurrency = 2;
        if (clipConcurrency == null) clipConcurrency = 1;
        if (ffmpegPath == null) ffmpegPath = "ffmpeg";
        if (ffprobePath == null) ffprobePath = "ffprobe";
        if (toolTimeout == null) toolTimeout = Duration.ofMinutes(10);
    }
}
