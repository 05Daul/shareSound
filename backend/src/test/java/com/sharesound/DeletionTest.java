package com.sharesound;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.fail;

import com.sharesound.clip.FakeVideoConfig;
import com.sharesound.clip.FakeVideoProcessor;
import com.sharesound.clip.processing.ClipProcessor;
import com.sharesound.storage.FileStorage;
import com.sharesound.track.FakeAudioConfig;
import com.sharesound.track.FakeAudioProcessor;
import com.sharesound.track.processing.TrackProcessor;
import com.sharesound.user.FakeImageConfig;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.BodyPublisher;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandlers;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.ActiveProfiles;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * 삭제는 소프트 딜리트다. 행과 파일은 남고 deleted_at이 적히며, 어느 API로도 보이지 않는다.
 * 오류 응답(401, 403, 404)을 보므로 MockMvc가 아니라 실제 포트로 시험한다.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("dev")
@Import({FakeAudioConfig.class, FakeVideoConfig.class, FakeImageConfig.class})
class DeletionTest {
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final Path STORAGE_ROOT = Path.of("build", "test-storage");

    @LocalServerPort int port;
    @Autowired JdbcClient jdbc;
    @Autowired FileStorage storage;
    @Autowired TrackProcessor trackProcessor;
    @Autowired ClipProcessor clipProcessor;
    @Autowired FakeAudioProcessor fakeAudio;
    @Autowired FakeVideoProcessor fakeVideo;

    private final HttpClient client = HttpClient.newHttpClient();

    @BeforeEach
    void reset() {
        fakeAudio.reset();
        fakeVideo.reset();
    }

    // ---- 도우미 ----

    record Login(String access, String refresh, long id) {}

    private HttpResponse<String> send(String method, String path, String token, BodyPublisher body, String contentType) {
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .method(method, body == null ? BodyPublishers.noBody() : body);
        if (token != null) request.header("Authorization", "Bearer " + token);
        if (contentType != null) request.header("Content-Type", contentType);
        try {
            return client.send(request.build(), BodyHandlers.ofString());
        } catch (IOException | InterruptedException e) {
            throw new IllegalStateException(e);
        }
    }

    private HttpResponse<String> call(String method, String path, String token) {
        return send(method, path, token, null, null);
    }

    private HttpResponse<String> json(String method, String path, String token, String body) {
        return send(method, path, token, BodyPublishers.ofString(body), "application/json");
    }

    private static JsonNode body(HttpResponse<String> response) {
        return JSON.readTree(response.body());
    }

    private Login login(String name) {
        HttpResponse<String> response = json("POST", "/api/auth/dev", null, "{\"name\":\"" + name + "\"}");
        assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
        JsonNode b = body(response);
        return new Login(b.get("accessToken").asString(), b.get("refreshToken").asString(), b.get("user").get("id").asLong());
    }

    private Login newUser(String prefix) {
        return login(prefix + "-" + UUID.randomUUID().toString().substring(0, 8));
    }

    record Part(String name, String filename, String contentType, byte[] bytes) {}

    private HttpResponse<String> multipart(String method, String path, String token, Part... parts) {
        String boundary = "b" + UUID.randomUUID();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        for (Part p : parts) {
            String head = "--" + boundary + "\r\nContent-Disposition: form-data; name=\"" + p.name() + "\""
                    + (p.filename() == null ? "" : "; filename=\"" + p.filename() + "\"")
                    + "\r\nContent-Type: " + p.contentType() + "\r\n\r\n";
            out.writeBytes(head.getBytes(StandardCharsets.UTF_8));
            out.writeBytes(p.bytes());
            out.writeBytes("\r\n".getBytes(StandardCharsets.UTF_8));
        }
        out.writeBytes(("--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8));
        return send(method, path, token, BodyPublishers.ofByteArray(out.toByteArray()), "multipart/form-data; boundary=" + boundary);
    }

    private static byte[] wav() {
        byte[] b = new byte[200];
        System.arraycopy("RIFF".getBytes(StandardCharsets.ISO_8859_1), 0, b, 0, 4);
        System.arraycopy("WAVE".getBytes(StandardCharsets.ISO_8859_1), 0, b, 8, 4);
        return b;
    }

    private static byte[] mp4() {
        byte[] b = new byte[200];
        System.arraycopy("ftyp".getBytes(StandardCharsets.ISO_8859_1), 0, b, 4, 4);
        return b;
    }

    private static final byte[] PNG = {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n', 1, 2, 3};

    private HttpResponse<String> uploadTrack(String token, String title, boolean cover) {
        Part meta = new Part("meta", null, "application/json", ("{\"title\":\"" + title + "\"}").getBytes(StandardCharsets.UTF_8));
        Part audio = new Part("audio", "a.wav", "application/octet-stream", wav());
        return cover
                ? multipart("POST", "/api/tracks", token, meta, audio, new Part("cover", "c.png", "image/png", PNG))
                : multipart("POST", "/api/tracks", token, meta, audio);
    }

    private HttpResponse<String> uploadClip(String token, Long trackId) {
        Part video = new Part("video", "a.mp4", "application/octet-stream", mp4());
        if (trackId == null) return multipart("POST", "/api/clips", token, video);
        return multipart("POST", "/api/clips", token, video,
                new Part("meta", null, "application/json", ("{\"trackId\":" + trackId + "}").getBytes(StandardCharsets.UTF_8)));
    }

    private long created(HttpResponse<String> response) {
        assertThat(response.statusCode()).as(response.body()).isEqualTo(201);
        return body(response).get("id").asLong();
    }

    /** 올리고 워커가 끝낸 것처럼 처리까지 마친다. */
    private long readyTrack(Login owner, boolean cover) {
        long id = created(uploadTrack(owner.access(), "곡", cover));
        trackProcessor.process(id);
        return id;
    }

    private long readyClip(Login owner, Long trackId) {
        long id = created(uploadClip(owner.access(), trackId));
        clipProcessor.process(id);
        return id;
    }

    private Timestamp deletedAt(String table, long id) {
        return jdbc.sql("select deleted_at from " + table + " where id = :id").param("id", id)
                .query(Timestamp.class).optional().orElse(null);
    }

    private boolean rowExists(String table, long id) {
        return jdbc.sql("select count(*) from " + table + " where id = :id").param("id", id).query(Long.class).single() == 1;
    }

    private List<String> keysOf(String table, long id, String... columns) {
        Map<String, Object> row = jdbc.sql("select " + String.join(", ", columns) + " from " + table + " where id = :id")
                .param("id", id).query().singleRow();
        List<String> keys = new ArrayList<>();
        for (Object v : row.values()) if (v != null) keys.add((String) v);
        return keys;
    }

    private void assertFilesExist(List<String> keys) {
        assertThat(keys).isNotEmpty();
        for (String key : keys) assertThat(storage.load(key).exists()).as(key).isTrue();
    }

    private static Set<Long> itemIds(HttpResponse<String> response) {
        assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
        Set<Long> ids = new HashSet<>();
        for (JsonNode item : body(response).get("items")) ids.add(item.get("id").asLong());
        return ids;
    }

    private void restore(String table, long id) {
        jdbc.sql("update " + table + " set deleted_at = null where id = :id").param("id", id).update();
    }

    /** 지운 트랙은 상세, 파일, 재생 수, 목록, 내 목록, 프로필 개수 어디에도 없다. */
    private void assertTrackHidden(long id, Login owner) {
        for (String path : List.of("", "/audio", "/cover")) {
            assertThat(call("GET", "/api/tracks/" + id + path, null).statusCode()).as("GET track" + path).isEqualTo(404);
        }
        assertThat(call("POST", "/api/tracks/" + id + "/play", null).statusCode()).isEqualTo(404);
        assertThat(itemIds(call("GET", "/api/tracks?size=50", null))).doesNotContain(id);
        assertThat(itemIds(call("GET", "/api/tracks?size=50&userId=" + owner.id(), null))).doesNotContain(id);
        assertThat(itemIds(call("GET", "/api/me/tracks?size=50", owner.access()))).doesNotContain(id);
    }

    private void assertClipHidden(long id, Login owner) {
        for (String path : List.of("", "/video", "/thumbnail")) {
            assertThat(call("GET", "/api/clips/" + id + path, null).statusCode()).as("GET clip" + path).isEqualTo(404);
        }
        assertThat(call("POST", "/api/clips/" + id + "/view", null).statusCode()).isEqualTo(404);
        assertThat(itemIds(call("GET", "/api/clips?size=50", null))).doesNotContain(id);
        assertThat(itemIds(call("GET", "/api/clips?size=50&userId=" + owner.id(), null))).doesNotContain(id);
        assertThat(itemIds(call("GET", "/api/me/clips?size=50", owner.access()))).doesNotContain(id);
    }

    private JsonNode profile(long userId) {
        HttpResponse<String> response = call("GET", "/api/users/" + userId, null);
        assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
        return body(response);
    }

    private Set<Path> storedFiles(String folder) {
        Path dir = STORAGE_ROOT.resolve(folder);
        if (!Files.exists(dir)) return Set.of();
        try (Stream<Path> files = Files.walk(dir)) {
            return new HashSet<>(files.filter(Files::isRegularFile).toList());
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    // ---- 트랙과 클립 ----

    @Test
    void 남의_것은_403이고_내_것을_지우면_행과_파일은_남지만_어디서도_보이지_않는다() {
        Login owner = newUser("del-owner");
        Login other = newUser("del-other");
        long track = readyTrack(owner, true);
        long clip = readyClip(owner, null);
        List<String> trackFiles = keysOf("tracks", track, "audio_key", "cover_key");
        List<String> clipFiles = keysOf("clips", clip, "video_key", "thumb_key");

        assertThat(call("DELETE", "/api/tracks/" + track, other.access()).statusCode()).isEqualTo(403);
        assertThat(call("DELETE", "/api/clips/" + clip, other.access()).statusCode()).isEqualTo(403);
        assertThat(call("DELETE", "/api/tracks/" + track, null).statusCode()).isEqualTo(401);
        assertThat(deletedAt("tracks", track)).isNull();

        assertThat(call("DELETE", "/api/tracks/" + track, owner.access()).statusCode()).isEqualTo(204);
        assertThat(call("DELETE", "/api/clips/" + clip, owner.access()).statusCode()).isEqualTo(204);
        assertThat(call("DELETE", "/api/tracks/" + track, owner.access()).statusCode()).as("두 번째 삭제").isEqualTo(404);
        assertThat(call("DELETE", "/api/clips/" + clip, owner.access()).statusCode()).as("두 번째 삭제").isEqualTo(404);

        assertThat(deletedAt("tracks", track)).isNotNull();
        assertThat(deletedAt("clips", clip)).isNotNull();
        assertFilesExist(trackFiles);
        assertFilesExist(clipFiles);
        assertTrackHidden(track, owner);
        assertClipHidden(clip, owner);
        assertThat(profile(owner.id()).get("trackCount").asLong()).isZero();
        assertThat(profile(owner.id()).get("clipCount").asLong()).isZero();

        // deleted_at을 비우면 다시 보인다(되살릴 수 있는 데이터를 남긴다).
        restore("tracks", track);
        restore("clips", clip);
        assertThat(call("GET", "/api/tracks/" + track + "/audio", null).statusCode()).isEqualTo(200);
        assertThat(call("GET", "/api/clips/" + clip + "/thumbnail", null).statusCode()).isEqualTo(200);
        assertThat(itemIds(call("GET", "/api/me/tracks?size=50", owner.access()))).contains(track);
        assertThat(profile(owner.id()).get("trackCount").asLong()).isEqualTo(1);
        assertThat(profile(owner.id()).get("clipCount").asLong()).isEqualTo(1);
    }

    @Test
    void 처리_중이거나_실패한_항목도_지울_수_있다() {
        Login owner = newUser("del-pending");
        long processing = created(uploadTrack(owner.access(), "처리 중", false));
        long failed = created(uploadClip(owner.access(), null));
        jdbc.sql("update clips set status = 'FAILED' where id = :id").param("id", failed).update();

        assertThat(call("DELETE", "/api/tracks/" + processing, owner.access()).statusCode()).isEqualTo(204);
        assertThat(call("DELETE", "/api/clips/" + failed, owner.access()).statusCode()).isEqualTo(204);
        assertThat(itemIds(call("GET", "/api/me/tracks?size=50", owner.access()))).doesNotContain(processing);
        assertThat(itemIds(call("GET", "/api/me/clips?size=50", owner.access()))).doesNotContain(failed);
        assertFilesExist(keysOf("tracks", processing, "audio_key"));
        assertFilesExist(keysOf("clips", failed, "video_key"));
    }

    @Test
    void 곡을_지워도_남의_클립은_보이고_곡_연결은_응답에서만_빠진다() {
        Login singer = newUser("del-singer");
        Login fan = newUser("del-fan");
        long song = readyTrack(singer, false);
        long cover = readyClip(fan, song);

        assertThat(call("DELETE", "/api/tracks/" + song, singer.access()).statusCode()).isEqualTo(204);

        HttpResponse<String> clip = call("GET", "/api/clips/" + cover, null);
        assertThat(clip.statusCode()).isEqualTo(200);
        assertThat(body(clip).get("trackId").isNull()).as(clip.body()).isTrue();
        assertThat(itemIds(call("GET", "/api/clips?size=50&userId=" + fan.id(), null))).contains(cover);
        assertThat(itemIds(call("GET", "/api/clips?trackId=" + song, null))).isEmpty();
        assertThat(jdbc.sql("select track_id from clips where id = :id").param("id", cover).query(Long.class).single())
                .as("DB의 연결은 그대로 둔다").isEqualTo(song);
        assertThat(uploadClip(fan.access(), song).statusCode()).as("지운 곡은 고를 수 없다").isEqualTo(400);

        restore("tracks", song);
        assertThat(body(call("GET", "/api/clips/" + cover, null)).get("trackId").asLong()).isEqualTo(song);
    }

    // ---- 계정 ----

    @Test
    void 계정을_지우면_같은_시각이_한꺼번에_적히고_파일과_남의_클립은_남는다() {
        String name = "del-acct-" + UUID.randomUUID().toString().substring(0, 8);
        Login me = login(name);
        Login otherDevice = login(name);
        assertThat(otherDevice.id()).isEqualTo(me.id());
        Login fan = newUser("del-acct-fan");

        long song = readyTrack(me, true);
        long earlier = readyTrack(me, false);
        long myClip = readyClip(me, song);
        long fanClip = readyClip(fan, song);
        assertThat(multipart("PUT", "/api/me/avatar", me.access(), new Part("avatar", "a.png", "image/png", PNG)).statusCode()).isEqualTo(200);
        assertThat(call("DELETE", "/api/tracks/" + earlier, me.access()).statusCode()).isEqualTo(204);
        Timestamp earlierAt = deletedAt("tracks", earlier);
        List<String> files = new ArrayList<>();
        files.addAll(keysOf("tracks", song, "audio_key", "cover_key"));
        files.addAll(keysOf("clips", myClip, "video_key", "thumb_key"));
        files.addAll(keysOf("users", me.id(), "avatar_key"));

        assertThat(call("DELETE", "/api/me", null).statusCode()).isEqualTo(401);
        assertThat(call("DELETE", "/api/me", me.access()).statusCode()).isEqualTo(204);

        Timestamp at = deletedAt("users", me.id());
        assertThat(at).isNotNull();
        assertThat(deletedAt("tracks", song)).isEqualTo(at);
        assertThat(deletedAt("clips", myClip)).isEqualTo(at);
        assertThat(deletedAt("tracks", earlier)).as("전에 따로 지운 것은 그 시각을 지킨다").isEqualTo(earlierAt);
        assertThat(deletedAt("clips", fanClip)).isNull();
        assertFilesExist(files);
        assertThat(jdbc.sql("select count(*) from refresh_tokens where user_id = :u and revoked = false")
                .param("u", me.id()).query(Long.class).single()).as("리프레시 토큰은 모두 폐기").isZero();
        assertThat(jdbc.sql("select count(*) from social_accounts where user_id = :u").param("u", me.id()).query(Long.class).single())
                .as("옛 연결은 남긴다").isEqualTo(1);

        // 지운 사용자는 없는 사용자와 같다.
        assertThat(call("GET", "/api/users/" + me.id(), null).statusCode()).isEqualTo(404);
        assertThat(call("GET", "/api/users/" + me.id() + "/avatar", null).statusCode()).isEqualTo(404);
        assertTrackHidden(song, fan);
        assertThat(call("GET", "/api/clips/" + myClip, null).statusCode()).isEqualTo(404);
        HttpResponse<String> kept = call("GET", "/api/clips/" + fanClip, null);
        assertThat(kept.statusCode()).isEqualTo(200);
        assertThat(body(kept).get("trackId").isNull()).isTrue();

        // 리프레시 토큰은 두 기기 모두 끊긴다.
        assertThat(json("POST", "/api/auth/refresh", null, "{\"refreshToken\":\"" + me.refresh() + "\"}").statusCode()).isEqualTo(401);
        assertThat(json("POST", "/api/auth/refresh", null, "{\"refreshToken\":\"" + otherDevice.refresh() + "\"}").statusCode()).isEqualTo(401);

        // 같은 소셜 계정으로 다시 로그인하면 옛 계정을 되살리지 않고 새 계정을 만든다.
        Login again = login(name);
        assertThat(again.id()).isNotEqualTo(me.id());
        assertThat(profile(again.id()).get("trackCount").asLong()).isZero();
        assertThat(jdbc.sql("select count(*) from social_accounts where provider = 'dev' and provider_user_id = :n")
                .param("n", name).query(Long.class).single()).isEqualTo(2);
        assertThat(login(name).id()).as("새 계정으로 계속 로그인된다").isEqualTo(again.id());

        // 같은 시각을 가진 행의 deleted_at을 비우면 계정과 그때 지운 것만 돌아온다.
        for (String table : List.of("users", "tracks", "clips")) {
            jdbc.sql("update " + table + " set deleted_at = null where deleted_at = :at").param("at", at).update();
        }
        JsonNode restored = profile(me.id());
        assertThat(restored.get("trackCount").asLong()).isEqualTo(1);
        assertThat(restored.get("clipCount").asLong()).isEqualTo(1);
        assertThat(body(call("GET", "/api/clips/" + fanClip, null)).get("trackId").asLong()).isEqualTo(song);
    }

    @Test
    void 지운_사용자의_액세스_토큰은_모든_경로에서_401이다() {
        Login me = newUser("del-token");
        assertThat(call("DELETE", "/api/me", me.access()).statusCode()).isEqualTo(204);

        JsonNode paths = body(call("GET", "/v3/api-docs", null)).get("paths");
        int checked = 0;
        for (var path : paths.properties()) {
            String url = path.getKey().replace("{id}", "1");
            for (var op : path.getValue().properties()) {
                String method = op.getKey().toUpperCase();
                HttpResponse<String> response = method.equals("GET") || method.equals("DELETE")
                        ? call(method, url, me.access()) : json(method, url, me.access(), "{}");
                assertThat(response.statusCode()).as(method + " " + url + " " + response.body()).isEqualTo(401);
                checked++;
            }
        }
        assertThat(checked).isGreaterThan(20);
    }

    /**
     * 공개 GET 경로를 스펙에서 모두 읽어, 지운 항목(따로 지운 것과 계정과 함께 지운 것)이 보이지 않는지 본다.
     * 새 경로가 생기면 이 테스트가 실패하므로 그 경로의 검사를 여기에 더한다.
     */
    @Test
    void 스펙의_모든_GET_경로에서_지운_항목은_없는_것과_같다() {
        Login live = newUser("del-guard-live");
        Login gone = newUser("del-guard-gone");
        long liveTrack = readyTrack(live, true);
        long liveClip = readyClip(live, liveTrack);
        long goneTrack = readyTrack(gone, true);
        long goneClip = readyClip(gone, goneTrack);
        assertThat(multipart("PUT", "/api/me/avatar", gone.access(), new Part("avatar", "a.png", "image/png", PNG)).statusCode()).isEqualTo(200);
        assertThat(call("DELETE", "/api/tracks/" + liveTrack, live.access()).statusCode()).isEqualTo(204);
        assertThat(call("DELETE", "/api/clips/" + liveClip, live.access()).statusCode()).isEqualTo(204);
        assertThat(call("DELETE", "/api/me", gone.access()).statusCode()).isEqualTo(204);
        Set<Long> deletedTracks = Set.of(liveTrack, goneTrack);
        Set<Long> deletedClips = Set.of(liveClip, goneClip);

        JsonNode paths = body(call("GET", "/v3/api-docs", null)).get("paths");
        List<String> unknown = new ArrayList<>();
        for (var entry : paths.properties()) {
            String path = entry.getKey();
            JsonNode ops = entry.getValue();
            if (ops.has("get")) {
                if (path.startsWith("/api/tracks/{id}")) {
                    for (long id : deletedTracks) assertThat(call("GET", path.replace("{id}", "" + id), null).statusCode()).as(path).isEqualTo(404);
                } else if (path.startsWith("/api/clips/{id}")) {
                    for (long id : deletedClips) assertThat(call("GET", path.replace("{id}", "" + id), null).statusCode()).as(path).isEqualTo(404);
                } else if (path.startsWith("/api/users/{id}")) {
                    assertThat(call("GET", path.replace("{id}", "" + gone.id()), null).statusCode()).as(path).isEqualTo(404);
                } else if (path.equals("/api/tracks")) {
                    for (String q : List.of("", "&userId=" + live.id(), "&userId=" + gone.id())) {
                        assertThat(itemIds(call("GET", path + "?size=50" + q, null))).as(path + q).doesNotContainAnyElementsOf(deletedTracks);
                    }
                } else if (path.equals("/api/clips")) {
                    for (String q : List.of("", "&userId=" + live.id(), "&userId=" + gone.id(), "&trackId=" + goneTrack,
                            "&userId=" + gone.id() + "&trackId=" + goneTrack)) {
                        assertThat(itemIds(call("GET", path + "?size=50" + q, null))).as(path + q).doesNotContainAnyElementsOf(deletedClips);
                    }
                } else if (path.equals("/api/me/tracks")) {
                    assertThat(itemIds(call("GET", path + "?size=50", live.access()))).doesNotContainAnyElementsOf(deletedTracks);
                } else if (path.equals("/api/me/clips")) {
                    assertThat(itemIds(call("GET", path + "?size=50", live.access()))).doesNotContainAnyElementsOf(deletedClips);
                } else if (path.equals("/api/me")) {
                    JsonNode me = body(call("GET", path, live.access()));
                    assertThat(me.get("trackCount").asLong()).isZero();
                    assertThat(me.get("clipCount").asLong()).isZero();
                } else {
                    unknown.add("GET " + path);
                }
            }
            if (ops.has("post") && path.matches("/api/(tracks|clips)/\\{id}/(play|view)")) {
                Set<Long> ids = path.startsWith("/api/tracks") ? deletedTracks : deletedClips;
                for (long id : ids) assertThat(call("POST", path.replace("{id}", "" + id), null).statusCode()).as(path).isEqualTo(404);
            }
        }
        if (!unknown.isEmpty()) fail("지운 항목을 숨기는지 검사하지 않은 경로: " + unknown + ". 이 테스트에 검사를 더한다.");
    }

    // ---- 동시 실행 ----

    @Test
    void 업로드를_검사하는_사이에_계정이_지워지면_401이고_행도_파일도_남지_않는다() {
        Login me = newUser("del-race-upload");
        Set<Path> tracksBefore = storedFiles("tracks");
        Set<Path> clipsBefore = storedFiles("clips");
        fakeAudio.onProbe = () -> assertThat(call("DELETE", "/api/me", me.access()).statusCode()).isEqualTo(204);

        HttpResponse<String> response = uploadTrack(me.access(), "늦은 곡", true);

        assertThat(response.statusCode()).as(response.body()).isEqualTo(401);
        assertThat(jdbc.sql("select count(*) from tracks where user_id = :u").param("u", me.id()).query(Long.class).single()).isZero();
        assertThat(storedFiles("tracks")).isEqualTo(tracksBefore);

        Login other = newUser("del-race-clip");
        fakeAudio.onProbe = null;
        fakeVideo.onProbe = () -> assertThat(call("DELETE", "/api/me", other.access()).statusCode()).isEqualTo(204);
        HttpResponse<String> clip = uploadClip(other.access(), null);
        assertThat(clip.statusCode()).as(clip.body()).isEqualTo(401);
        assertThat(jdbc.sql("select count(*) from clips where user_id = :u").param("u", other.id()).query(Long.class).single()).isZero();
        assertThat(storedFiles("clips")).isEqualTo(clipsBefore);
    }

    @Test
    void 업로드와_갱신과_계정_삭제가_동시에_와도_지운_사용자에게_살아_있는_행이_남지_않는다() throws Exception {
        for (int round = 0; round < 5; round++) {
            Login me = newUser("del-race-" + round);
            Set<Path> before = storedFiles("tracks");
            ExecutorService pool = Executors.newFixedThreadPool(12);
            CountDownLatch start = new CountDownLatch(1);
            ConcurrentLinkedQueue<Integer> uploads = new ConcurrentLinkedQueue<>();
            ConcurrentLinkedQueue<Integer> refreshes = new ConcurrentLinkedQueue<>();
            List<Future<?>> tasks = new ArrayList<>();
            for (int i = 0; i < 6; i++) {
                tasks.add(pool.submit(() -> {
                    start.await();
                    uploads.add(uploadTrack(me.access(), "동시", false).statusCode());
                    return null;
                }));
            }
            for (int i = 0; i < 4; i++) {
                tasks.add(pool.submit(() -> {
                    start.await();
                    refreshes.add(json("POST", "/api/auth/refresh", null, "{\"refreshToken\":\"" + me.refresh() + "\"}").statusCode());
                    return null;
                }));
            }
            tasks.add(pool.submit(() -> {
                start.await();
                assertThat(call("DELETE", "/api/me", me.access()).statusCode()).isEqualTo(204);
                return null;
            }));
            start.countDown();
            for (Future<?> task : tasks) task.get();
            pool.shutdown();

            assertThat(uploads).allSatisfy(s -> assertThat(s).isIn(201, 401));
            assertThat(refreshes).allSatisfy(s -> assertThat(s).isIn(200, 401));
            assertThat(jdbc.sql("select count(*) from tracks where user_id = :u and deleted_at is null")
                    .param("u", me.id()).query(Long.class).single()).as("살아 있는 트랙").isZero();
            assertThat(jdbc.sql("select count(*) from refresh_tokens where user_id = :u and revoked = false")
                    .param("u", me.id()).query(Long.class).single()).as("살아 있는 리프레시 토큰").isZero();
            // 201을 받은 업로드만 행과 파일이 있고, 401을 받은 업로드의 파일은 지워졌다.
            long rows = jdbc.sql("select count(*) from tracks where user_id = :u").param("u", me.id()).query(Long.class).single();
            assertThat(rows).isEqualTo(uploads.stream().filter(s -> s == 201).count());
            Set<Path> added = new HashSet<>(storedFiles("tracks"));
            added.removeAll(before);
            assertThat(added).hasSize((int) rows);
        }
    }
}
