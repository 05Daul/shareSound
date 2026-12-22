package com.sharesound;

import static org.assertj.core.api.Assertions.assertThat;

import com.sharesound.storage.FileStorage;
import com.sharesound.track.Track;
import com.sharesound.track.TrackRepository;
import com.sharesound.user.User;
import com.sharesound.user.UserRepository;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.config.YamlPropertiesFactoryBean;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.core.io.FileSystemResource;

/**
 * 받기를 멈춘 재생기가 요청 처리 스레드를 붙잡아도 다른 API가 응답하는지 실제 Tomcat 포트로 확인한다.
 * 운영체제 스레드 3개로 제한한 서버에 멈춘 연결 6개를 붙인다. 가상 스레드를 끄면 목록 요청이 시간 안에 오지 않는다.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = "server.tomcat.threads.max=3")
class SlowClientTest {
    private static final int STALLED = 6;
    private static final long FILE_BYTES = 64L * 1024 * 1024; // 소켓 버퍼보다 훨씬 커야 서버의 쓰기가 멈춘다

    @LocalServerPort int port;
    @Autowired TrackRepository tracks;
    @Autowired UserRepository users;
    @Autowired FileStorage storage;

    @Test
    void 운영_설정에서_가상_스레드가_켜져_있다() {
        var yaml = new YamlPropertiesFactoryBean();
        yaml.setResources(new FileSystemResource("src/main/resources/application.yml"));
        assertThat(yaml.getObject()).containsEntry("spring.threads.virtual.enabled", true);
    }

    @Test
    void 받기를_멈춘_재생기가_많아도_다른_요청은_응답한다() throws Exception {
        String key = "tracks/audio/" + UUID.randomUUID() + ".mp3";
        storage.put(key, InputStream.nullInputStream());
        try (var file = new java.io.RandomAccessFile(storage.load(key).getFile(), "rw")) {
            file.setLength(FILE_BYTES); // 희소 파일이라 디스크를 거의 쓰지 않는다
        }
        Track track = tracks.save(new Track(users.save(new User("slow-" + UUID.randomUUID())), "big", key, null, 100));
        tracks.complete(track.getId(), key, "[]");

        List<Socket> stalled = new ArrayList<>();
        try {
            for (int i = 0; i < STALLED; i++) {
                Socket s = new Socket();
                s.setReceiveBufferSize(4096);
                s.connect(new InetSocketAddress("127.0.0.1", port));
                OutputStream out = s.getOutputStream();
                out.write(("GET /api/tracks/" + track.getId() + "/audio HTTP/1.1\r\nHost: localhost\r\n\r\n")
                        .getBytes(StandardCharsets.US_ASCII));
                out.flush();
                s.getInputStream().readNBytes(16); // 전송이 시작된 것을 확인하고 더 읽지 않는다
                stalled.add(s);
            }
            Thread.sleep(500); // 서버 쪽 쓰기가 버퍼를 채우고 멈출 시간

            HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
            long start = System.nanoTime();
            HttpResponse<String> res = client.send(HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/api/tracks"))
                    .timeout(Duration.ofSeconds(5)).build(), HttpResponse.BodyHandlers.ofString());
            assertThat(res.statusCode()).isEqualTo(200);
            assertThat(Duration.ofNanos(System.nanoTime() - start)).isLessThan(Duration.ofSeconds(2));
        } finally {
            for (Socket s : stalled) s.close();
            // 인메모리 DB를 다른 테스트 클래스와 같이 쓰므로 큰 파일을 남기지 않는다(id 1을 부르는 검사가 통째로 읽는다).
            tracks.deleteById(track.getId());
            storage.delete(key);
        }
    }
}
