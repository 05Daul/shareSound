package com.sharesound;

import org.springframework.boot.flyway.autoconfigure.FlywayMigrationStrategy;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.test.context.DynamicPropertyRegistry;

/**
 * 다른 테스트와 데이터를 나누지 않는 DB. 워커처럼 DB 전체를 훑는 시험에 쓴다.
 * H2는 이름이 다른 인메모리 DB, PostgreSQL(TEST_DB_URL)은 같은 DB의 다른 스키마다.
 * 컨텍스트를 만들 때마다 비우고 마이그레이션한다. 워커가 돌기 전이라, 앞의 시험이나 지난 실행이 남긴 행을 집지 않는다.
 * 쓰는 법: {@code @DynamicPropertySource static void db(DynamicPropertyRegistry r) { OwnDatabase.use(r, "worker"); }}
 * 와 {@code @Import(OwnDatabase.CleanFirst.class)}.
 */
public final class OwnDatabase {
    private OwnDatabase() {}

    public static void use(DynamicPropertyRegistry registry, String name) {
        String shared = System.getenv("TEST_DB_URL");
        if (shared == null || shared.isBlank()) {
            registry.add("spring.datasource.url", () -> "jdbc:h2:mem:" + name + ";MODE=PostgreSQL;DB_CLOSE_DELAY=-1");
        } else {
            // currentSchema가 연결의 search_path가 되어 Hibernate와 JDBC 쿼리가 모두 이 스키마를 쓴다. 스키마는 Flyway가 만든다.
            registry.add("spring.datasource.url", () -> shared + (shared.contains("?") ? "&" : "?") + "currentSchema=" + name);
            registry.add("spring.flyway.schemas", () -> name);
        }
        registry.add("spring.flyway.clean-disabled", () -> "false");
    }

    @TestConfiguration(proxyBeanMethods = false)
    public static class CleanFirst {
        @Bean
        FlywayMigrationStrategy cleanThenMigrate() {
            return flyway -> {
                flyway.clean();
                flyway.migrate();
            };
        }
    }
}
