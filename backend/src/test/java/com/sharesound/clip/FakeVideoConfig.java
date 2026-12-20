package com.sharesound.clip;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

@TestConfiguration
public class FakeVideoConfig {
    @Bean
    @Primary
    FakeVideoProcessor fakeVideoProcessor() {
        return new FakeVideoProcessor();
    }
}
