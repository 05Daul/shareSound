package com.sharesound;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.RecordComponent;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.core.type.filter.RegexPatternTypeFilter;

/**
 * 저장소 키는 서버 안의 값이라 API 응답에 나가면 안 된다. 요청과 응답 모양을 정하는 모든 *Dtos 클래스의 레코드를 훑어,
 * 이름이 Key로 끝나는 필드(avatarKey, audioKey 등)가 있으면 실패한다. 엔티티 getter를 그대로 복사하는 실수를 구조로 막는다.
 */
class ApiContractTest {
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
}
