package com.sharesound;

import static org.assertj.core.api.Assertions.assertThat;

import com.sharesound.auth.SocialAccountRepository;
import com.sharesound.clip.ClipRepository;
import com.sharesound.track.TrackRepository;
import com.sharesound.user.UserRepository;
import java.io.IOException;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.springframework.data.jpa.repository.Query;

/**
 * 지운 행(deleted_at이 있는 행)은 어느 조회에도 나오면 안 된다. 전역 필터 대신 조회마다 조건을 적으므로,
 * 조건을 빠뜨린 조회가 생기면 이 테스트가 실패한다. 일부러 거르지 않는 조회는 이유와 함께 UNFILTERED에 적는다.
 */
class SoftDeleteQueryTest {
    private static final Map<Class<?>, String> CONDITION = Map.of(
            TrackRepository.class, ".deletedAt is null",
            ClipRepository.class, ".deletedAt is null",
            UserRepository.class, ".deletedAt is null",
            SocialAccountRepository.class, ".active = true");

    /** 저장소.메서드 → 거르지 않는 이유. */
    private static final Map<String, String> UNFILTERED = Map.ofEntries(
            Map.entry("TrackRepository.findAnyById", "워커가 선점한 행을 끝까지 처리하고, 테스트가 지운 행을 읽는다"),
            Map.entry("TrackRepository.attemptsOf", "선점한 행의 시도 횟수"),
            Map.entry("TrackRepository.complete", "선점한 행은 처리 중에 지워져도 끝까지 처리한다(되살리면 READY)"),
            Map.entry("TrackRepository.fail", "선점한 행의 실패 기록"),
            Map.entry("TrackRepository.release", "선점한 행을 놓는다"),
            Map.entry("TrackRepository.requeue", "종료할 때 선점한 행을 돌려놓는다"),
            Map.entry("TrackRepository.failExhausted", "지운 행도 처리 상태는 끝맺는다(되살렸을 때 영원히 처리 중으로 남지 않게)"),
            Map.entry("ClipRepository.findAnyById", "워커가 선점한 행을 끝까지 처리하고, 테스트가 지운 행을 읽는다"),
            Map.entry("ClipRepository.attemptsOf", "선점한 행의 시도 횟수"),
            Map.entry("ClipRepository.complete", "선점한 행은 처리 중에 지워져도 끝까지 처리한다(되살리면 READY)"),
            Map.entry("ClipRepository.fail", "선점한 행의 실패 기록"),
            Map.entry("ClipRepository.release", "선점한 행을 놓는다"),
            Map.entry("ClipRepository.requeue", "종료할 때 선점한 행을 돌려놓는다"),
            Map.entry("ClipRepository.failExhausted", "지운 행도 처리 상태는 끝맺는다"),
            Map.entry("SocialAccountRepository.deactivateByUserId", "계정을 지울 때 연결을 끊는다(이미 끊긴 행은 바뀌지 않는다)"));

    @Test
    void 저장소의_모든_조회는_지운_행을_거르거나_거르지_않는_이유가_있다() {
        List<String> missing = new ArrayList<>();
        List<String> seen = new ArrayList<>();
        CONDITION.forEach((repo, condition) -> {
            for (Method m : repo.getDeclaredMethods()) {
                if (m.isSynthetic() || m.isDefault()) continue;
                String name = repo.getSimpleName() + "." + m.getName();
                seen.add(name);
                if (UNFILTERED.containsKey(name)) continue;
                Query query = m.getAnnotation(Query.class);
                boolean filtered = query != null
                        ? normalize(query.value()).contains(condition)
                        : m.getName().contains("DeletedAtIsNull") || m.getName().contains("ActiveTrue");
                if (!filtered) missing.add(name);
            }
        });
        assertThat(missing).as("지운 행을 거르지 않는 조회. 조건(deleted_at is null)을 더하거나 UNFILTERED에 이유를 적는다").isEmpty();
        assertThat(seen).as("UNFILTERED에 없는 메서드가 남아 있다").containsAll(UNFILTERED.keySet());
    }

    @Test
    void 기본_조회는_지운_행을_거르도록_다시_선언한다() throws NoSuchMethodException {
        for (Class<?> repo : List.of(TrackRepository.class, ClipRepository.class, UserRepository.class)) {
            for (String name : List.of("findById", "existsById")) {
                Method m = Arrays.stream(repo.getDeclaredMethods()).filter(x -> x.getName().equals(name)).findFirst()
                        .orElseThrow(() -> new AssertionError(repo.getSimpleName() + "." + name + "를 다시 선언해 지운 행을 거른다"));
                assertThat(normalize(m.getAnnotation(Query.class).value())).contains(".deletedAt is null");
            }
        }
    }

    /** JpaRepository가 물려주는 조회 중 다시 선언하지 않은 것은 지운 행을 거르지 않으므로 본 코드에서 쓰지 않는다. */
    @Test
    void 본_코드는_거르지_않는_기본_조회를_쓰지_않는다() throws IOException {
        Pattern forbidden = Pattern.compile(
                "\\.(findAll|findAllById|getReferenceById|getById|getOne|findOne|findBy)\\(|\\b(tracks|clips|users|socialAccounts)\\.count\\(");
        List<String> hits = new ArrayList<>();
        try (Stream<Path> files = Files.walk(Path.of("src", "main", "java"))) {
            for (Path file : files.filter(p -> p.toString().endsWith(".java")).toList()) {
                List<String> lines = Files.readAllLines(file);
                for (int i = 0; i < lines.size(); i++) {
                    if (forbidden.matcher(lines.get(i)).find()) hits.add(file + ":" + (i + 1) + " " + lines.get(i).trim());
                }
            }
        }
        assertThat(hits).isEmpty();
    }

    private static String normalize(String jpql) {
        return jpql.replaceAll("\\s+", " ");
    }
}
