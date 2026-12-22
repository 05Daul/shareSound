package com.sharesound.media;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Comparator;
import java.util.stream.Stream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/** 큐의 행 하나를 처리하는 공통 흐름: 선점, 임시 폴더, 실패와 재시도, 종료 때 되돌리기. */
@Component
public class ProcessingJobs {
    private static final Logger log = LoggerFactory.getLogger(ProcessingJobs.class);
    /** 도구의 오류 원문에는 서버 경로가 들어 있어 로그에만 남기고, 사용자에게는 이 문구를 보인다. */
    public static final String FAILED = "파일을 처리하지 못했습니다. 다른 형식으로 바꿔 다시 올려 주세요.";

    /** 항목 종류마다 다른 부분. */
    public interface Job {
        void run(Path workDir) throws Exception;

        /** 끝내 실패했을 때 만들다 만 결과 파일을 지운다. */
        void discard();
    }

    private final ProcessingProperties props;
    private final ToolRunner tools;

    public ProcessingJobs(ProcessingProperties props, ToolRunner tools) {
        this.props = props;
        this.tools = tools;
    }

    public void process(ProcessingQueue queue, String label, Long id, Job job) {
        Instant now = Instant.now();
        if (queue.claim(id, now, now.minus(props.staleAfter()), props.maxAttempts()) == 0) return; // 남이 잡았거나 이미 끝났다
        Path dir = null;
        try {
            dir = Files.createTempDirectory("sharesound-");
            job.run(dir);
        } catch (Exception e) {
            if (tools.isStopping()) { // 서버가 꺼지며 ffmpeg를 끊었다. 파일 탓이 아니다
                log.info("{} {} 처리를 멈추고 큐에 돌려놓습니다.", label, id);
                queue.requeue(id);
                return;
            }
            int attempts = queue.attemptsOf(id);
            String reason = e instanceof InvalidMediaException ? e.getMessage() : FAILED;
            if (attempts < props.maxAttempts()) {
                log.warn("{} {} 처리 실패({}/{}). 다시 시도합니다.", label, id, attempts, props.maxAttempts(), e);
                queue.release(id, reason);
            } else {
                log.error("{} {} 처리에 {}번 실패해 FAILED로 둡니다.", label, id, attempts, e);
                if (queue.fail(id, reason) == 1) job.discard();
            }
        } finally {
            deleteRecursively(dir);
        }
    }

    private static void deleteRecursively(Path dir) {
        if (dir == null) return;
        try (Stream<Path> paths = Files.walk(dir)) {
            paths.sorted(Comparator.reverseOrder()).forEach(p -> p.toFile().delete());
        } catch (IOException e) {
            log.warn("임시 폴더를 지우지 못했습니다. {}", dir, e);
        }
    }
}
