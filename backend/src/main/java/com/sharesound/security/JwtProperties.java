package com.sharesound.security;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("sharesound.jwt")
public record JwtProperties(String secret, Duration accessTtl, Duration refreshTtl) {}
