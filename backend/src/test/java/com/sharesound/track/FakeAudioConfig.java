package com.sharesound.track;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

@TestConfiguration
public class FakeAudioConfig {
    @Bean
    @Primary
    FakeAudioProcessor fakeAudioProcessor() {
        return new FakeAudioProcessor();
    }
}
