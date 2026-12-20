package com.sharesound.user;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

@TestConfiguration
public class FakeImageConfig {
    @Bean
    @Primary
    FakeImageProcessor fakeImageProcessor() {
        return new FakeImageProcessor();
    }
}
