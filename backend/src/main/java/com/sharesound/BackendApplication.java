package com.sharesound;

import java.time.Clock;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.context.annotation.Bean;

@SpringBootApplication
@ConfigurationPropertiesScan
public class BackendApplication {

	public static void main(String[] args) {
		SpringApplication.run(BackendApplication.class, args);
	}

	/** 시간에 따라 달라지는 판정(재생 수 중복 제거)을 테스트에서 시계를 바꿔 시험할 수 있게 주입한다. */
	@Bean
	Clock clock() {
		return Clock.systemUTC();
	}

}
