package com.sharesound.track;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.util.unit.DataSize;

@ConfigurationProperties("sharesound.upload")
public record UploadProperties(DataSize maxAudio, DataSize maxCover, DataSize maxVideo) {}
