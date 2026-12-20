package com.sharesound.media;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import org.springframework.stereotype.Component;

/** ffmpeg와 ffprobe 실행을 맡는다. 쉘을 거치지 않고 인자 배열로 실행하며, 제한 시간이 지나면 강제로 끝낸다. */
@Component
public class ToolRunner {
    private static final ScheduledExecutorService WATCHDOG = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "ffmpeg-watchdog");
        t.setDaemon(true);
        return t;
    });

    private final ProcessingProperties props;

    public ToolRunner(ProcessingProperties props) {
        this.props = props;
    }

    public Run start(List<String> cmd) throws IOException {
        Path errFile = Files.createTempFile("ffmpeg-err-", ".log");
        try {
            Process process = new ProcessBuilder(cmd).redirectError(errFile.toFile()).start();
            ScheduledFuture<?> kill = WATCHDOG.schedule(process::destroyForcibly, props.toolTimeout().toMillis(), TimeUnit.MILLISECONDS);
            return new Run(process, errFile, kill);
        } catch (IOException | RuntimeException e) {
            Files.deleteIfExists(errFile);
            throw e;
        }
    }

    /** 실행 중인 프로세스. 닫으면 감시를 풀고 오류 파일을 지운다. */
    public static final class Run implements AutoCloseable {
        public final Process process;
        private final Path errFile;
        private final ScheduledFuture<?> kill;

        Run(Process process, Path errFile, ScheduledFuture<?> kill) {
            this.process = process;
            this.errFile = errFile;
            this.kill = kill;
        }

        public int finish() throws IOException {
            try {
                return process.waitFor();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                process.destroyForcibly();
                throw new IOException("처리가 중단되었습니다.", e);
            }
        }

        public String errorTail() {
            try {
                String text = Files.readString(errFile, StandardCharsets.UTF_8).trim();
                return text.length() <= 300 ? text : text.substring(text.length() - 300);
            } catch (IOException e) {
                return "";
            }
        }

        @Override
        public void close() throws IOException {
            kill.cancel(false);
            if (process.isAlive()) process.destroyForcibly();
            Files.deleteIfExists(errFile);
        }
    }
}
