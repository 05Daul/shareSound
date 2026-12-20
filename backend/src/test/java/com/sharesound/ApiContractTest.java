package com.sharesound;

import static org.assertj.core.api.Assertions.assertThat;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import java.lang.reflect.Field;
import java.lang.reflect.RecordComponent;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.core.type.filter.RegexPatternTypeFilter;
import tools.jackson.databind.json.JsonMapper;

/**
 * API 모양을 정하는 레코드의 규칙을 구조로 지킨다. 문서 규칙만으로는 실수가 반복됐다(avatarKey 노출).
 */
class ApiContractTest {
    /**
     * 저장소 키는 서버 안의 값이라 API 응답에 나가면 안 된다. 요청과 응답 모양을 정하는 모든 *Dtos 클래스의 레코드를 훑어,
     * 이름이 Key로 끝나는 필드(avatarKey, audioKey 등)가 있으면 실패한다. 엔티티 getter를 그대로 복사하는 실수를 구조로 막는다.
     */
    @Test
    void 응답과_요청_모양에는_저장소_키_필드가_없다() throws Exception {
        var scanner = new ClassPathScanningCandidateComponentProvider(false);
        scanner.addIncludeFilter(new RegexPatternTypeFilter(Pattern.compile(".*Dtos")));

        List<String> leaks = new ArrayList<>();
        int records = 0;
        for (BeanDefinition def : scanner.findCandidateComponents("com.sharesound")) {
            Class<?> dtos = Class.forName(def.getBeanClassName());
            for (Class<?> nested : dtos.getDeclaredClasses()) {
                if (!nested.isRecord()) continue;
                records++;
                for (RecordComponent c : nested.getRecordComponents()) {
                    if (c.getName().endsWith("Key")) leaks.add(nested.getSimpleName() + "." + c.getName());
                }
            }
        }
        assertThat(records).as("검사한 레코드 수. 작으면 스캔이 깨진 것").isGreaterThan(5);
        assertThat(leaks).as("저장소 키를 내보내는 필드. URL로 바꿔서 내보낸다").isEmpty();
    }

    /**
     * 응답 필드가 null이 될 수 있는지는 작성자만 안다. 그래서 원시 타입이 아닌 응답 필드마다 {@code @Schema(nullable = true)}와
     * {@code @NotNull} 중 하나를 반드시 달게 한다. 표시를 빠뜨리면 생성된 타입이 null을 빼먹는데, 새 필드를 만든 순간 여기서 잡힌다.
     * {@code @NotNull}은 스펙을 바꾸지 않는다(응답 필드는 OpenApiConfig가 이미 모두 필수로 적는다).
     */
    @Test
    void 응답_레코드의_참조_타입_필드는_null_가능_여부를_표시한다() throws Exception {
        var scanner = new ClassPathScanningCandidateComponentProvider(false);
        scanner.addIncludeFilter(new RegexPatternTypeFilter(Pattern.compile(".*Response")));

        List<String> problems = new ArrayList<>();
        int records = 0;
        for (BeanDefinition def : scanner.findCandidateComponents("com.sharesound")) {
            Class<?> type = Class.forName(def.getBeanClassName());
            if (!type.isRecord()) continue;
            records++;
            for (RecordComponent c : type.getRecordComponents()) {
                String field = type.getSimpleName() + "." + c.getName();
                // 두 표시는 레코드 컴포넌트 대상이 아니어서 컴파일러가 필드로 옮긴다.
                Field f = type.getDeclaredField(c.getName());
                Schema schema = f.getAnnotation(Schema.class);
                boolean nullable = schema != null && schema.nullable();
                boolean notNull = f.isAnnotationPresent(NotNull.class);
                if (c.getType().isPrimitive()) {
                    if (nullable || notNull) problems.add(field + ": 원시 타입은 null이 될 수 없다. 표시를 지운다");
                } else if (nullable == notNull) {
                    problems.add(field + (nullable
                            ? ": @Schema(nullable = true)와 @NotNull을 함께 달았다. 하나만 남긴다"
                            : ": null이 될 수 있으면 @Schema(nullable = true), 아니면 @NotNull을 단다"));
                }
            }
        }
        assertThat(records).as("검사한 응답 레코드 수. 작으면 스캔이 깨진 것").isGreaterThan(5);
        assertThat(problems).as("응답 필드의 null 가능 표시").isEmpty();
    }

    /**
     * 위 검사는 이름이 Response로 끝나는 레코드만 본다. 스펙의 모든 모양이 요청(Request, Meta)이나 응답(Response)으로 이름 지어졌는지
     * 확인해, 다른 이름의 응답 레코드가 검사를 빠져나가지 못하게 한다.
     */
    @Test
    void 스펙의_모든_모양은_요청이나_응답으로_이름_짓는다() throws Exception {
        var schemas = JsonMapper.builder().build()
                .readTree(Files.readString(Path.of("..", "docs", "openapi.json"))).at("/components/schemas");
        assertThat(schemas.propertyNames())
                .as("스펙의 모양 이름. 응답 레코드는 이름을 Response로 끝내야 null 가능 표시 검사를 받는다")
                .isNotEmpty()
                .allMatch(name -> name.endsWith("Request") || name.endsWith("Meta") || name.endsWith("Response"));
    }
}
