package com.sharesound.media;

import java.time.Instant;
import java.util.List;
import org.springframework.data.domain.Pageable;

/**
 * DB 행으로 만든 처리 큐. 트랙과 클립 저장소가 구현한다.
 * 상태를 바꾸는 갱신은 모두 status = PROCESSING일 때만 적용돼, 여러 번 실행하거나 동시에 실행해도 안전하다.
 */
public interface ProcessingQueue {
    /** 처리할 수 있는 행. 아무도 잡지 않았거나 잡은 지 오래됐고(서버가 죽었다), 시도 횟수가 남은 것. */
    List<Long> findProcessable(Instant staleBefore, int maxAttempts, Pageable pageable);

    /** 바뀐 행이 1개면 내가 잡은 것이다. 시도 횟수를 1 올린다. */
    int claim(Long id, Instant now, Instant staleBefore, int maxAttempts);

    int attemptsOf(Long id);

    int fail(Long id, String reason);

    /** 다음 주기에 다시 집을 수 있게 선점을 푼다. */
    int release(Long id, String reason);

    /** 서버가 꺼지느라 그만둔 행을 돌려놓는다. 파일 탓이 아니므로 시도 횟수도 되돌린다. */
    int requeue(Long id);

    /** 시도 횟수를 다 쓰고도 끝나지 않은 행(처리하던 서버가 매번 죽었다)을 실패로 둔다. */
    int failExhausted(Instant staleBefore, int maxAttempts, String reason);
}
