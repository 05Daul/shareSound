package com.sharesound.clip;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.sharesound.clip.processing.ClipProcessor;
import com.sharesound.storage.FileStorage;
import com.sharesound.track.Track;
import com.sharesound.track.TrackRepository;
import com.sharesound.user.User;
import com.sharesound.user.UserRepository;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockMultipartHttpServletRequestBuilder;

/** 가짜 영상 처리기로 API와 상태 흐름을 시험한다. 실제 ffmpeg는 FfmpegVideoPipelineTest가 맡는다. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("dev")
@Import(FakeVideoConfig.class)
class ClipApiTest {
    @Autowired MockMvc mvc;
    @Autowired ClipRepository clips;
    @Autowired TrackRepository tracks;
    @Autowired UserRepository users;
    @Autowired FileStorage storage;
    @Autowired ClipProcessor processor;
    @Autowired FakeVideoProcessor fake;

    @BeforeEach
    void resetFake() {
        fake.reset();
    }

    // ---- 도우미 ----
    private static byte[] mp4() {
        byte[] b = new byte[200];
        System.arraycopy("ftyp".getBytes(StandardCharsets.ISO_8859_1), 0, b, 4, 4);
        for (int i = 12; i < b.length; i++) b[i] = (byte) i;
        return b;
    }

    private static String field(String body, String name) {
        Matcher m = Pattern.compile("\"" + name + "\":\"?([^\",}]+)").matcher(body);
        assertThat(m.find()).as(name + " in " + body).isTrue();
        return m.group(1);
    }

    /**
     * 개발용 로그인은 이름이 같으면 같은 사용자다. 다른 테스트 클래스(같은 이름을 쓴다)나 지난 실행(PostgreSQL은 데이터가
     * 남는다)의 업로드가 개수 검사에 섞이지 않게 테스트마다 이름 뒤에 붙인다.
     */
    private final String run = "-" + UUID.randomUUID().toString().substring(0, 8);

    private String login(String name) throws Exception {
        String body = mvc.perform(post("/api/auth/dev").contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"" + name + run + "\"}")).andReturn().getResponse().getContentAsString();
        return field(body, "accessToken");
    }

    private MockMultipartHttpServletRequestBuilder upload(String token, String meta, String name, byte[] video) {
        MockMultipartHttpServletRequestBuilder req = multipart("/api/clips")
                .file(new MockMultipartFile("video", name, "application/octet-stream", video));
        if (meta != null) req.file(new MockMultipartFile("meta", "", "application/json", meta.getBytes(StandardCharsets.UTF_8)));
        if (token != null) req.header("Authorization", "Bearer " + token);
        return req;
    }

    private String uploadOk(String token, String meta) throws Exception {
        String body = mvc.perform(upload(token, meta, "a.mp4", mp4())).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return field(body, "id");
    }

    /** 업로드하고 워커가 끝낸 것처럼 처리까지 마친다. */
    private String uploadReady(String token, String meta) throws Exception {
        String id = uploadOk(token, meta);
        processor.process(Long.valueOf(id));
        return id;
    }

    private Long readyTrack(String title) throws Exception {
        return readyTrackOf(users.save(new User("owner-" + UUID.randomUUID())), title);
    }

    private Long readyTrackOf(User owner, String title) throws Exception {
        String key = "tracks/audio/" + UUID.randomUUID() + ".mp3";
        storage.put(key, new ByteArrayInputStream("x".getBytes()));
        Track t = tracks.save(new Track(owner, title, key, null, 100));
        tracks.complete(t.getId(), key, "[]");
        return t.getId();
    }

    // ---- 업로드 ----
    @Test
    void 업로드하면_처리_중으로_시작하고_길이는_서버가_정한다() throws Exception {
        mvc.perform(upload(login("c1"), "{\"caption\":\"  첫 영상  \"}", "a.mp4", mp4()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.caption").value("첫 영상"))
                .andExpect(jsonPath("$.status").value("PROCESSING"))
                .andExpect(jsonPath("$.durationSec").value(30))
                .andExpect(jsonPath("$.views").value(0))
                .andExpect(jsonPath("$.videoUrl").doesNotExist())
                .andExpect(jsonPath("$.thumbnailUrl").doesNotExist())
                .andExpect(jsonPath("$.trackId").doesNotExist())
                .andExpect(jsonPath("$.user.name").value("c1" + run));
    }

    @Test
    void meta가_없거나_비어_있어도_올라간다() throws Exception {
        String token = login("c2");
        mvc.perform(upload(token, null, "a.mp4", mp4())).andExpect(status().isCreated());
        mvc.perform(upload(token, "{}", "a.mp4", mp4())).andExpect(status().isCreated())
                .andExpect(jsonPath("$.caption").doesNotExist());
        mvc.perform(upload(token, "{\"caption\":\"   \"}", "a.mp4", mp4())).andExpect(status().isCreated())
                .andExpect(jsonPath("$.caption").doesNotExist());
    }

    @Test
    void 세_영상_형식을_받는다() throws Exception {
        String token = login("c3");
        mvc.perform(upload(token, null, "a.mp4", mp4())).andExpect(status().isCreated());
        mvc.perform(upload(token, null, "a.mov", mp4())).andExpect(status().isCreated());
        byte[] webm = new byte[100];
        webm[0] = 0x1A; webm[1] = 0x45; webm[2] = (byte) 0xDF; webm[3] = (byte) 0xA3;
        mvc.perform(upload(token, null, "a.webm", webm)).andExpect(status().isCreated());
    }

    @Test
    void 허용하지_않는_형식은_400이고_허용_목록을_알려준다() throws Exception {
        String token = login("c4");
        mvc.perform(upload(token, null, "a.avi", mp4()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("mp4, mov, webm")));
        mvc.perform(upload(token, null, "a.txt", "hello".getBytes())).andExpect(status().isBadRequest());
        // 이름만 webm이고 내용은 mp4
        mvc.perform(upload(token, null, "fake.webm", mp4())).andExpect(status().isBadRequest());
    }

    @Test
    void 분석에서_올바르지_않다고_나온_파일은_400이고_아무것도_저장하지_않는다() throws Exception {
        long before = clips.count();
        byte[] bad = mp4();
        System.arraycopy("BADVIDEO".getBytes(), 0, bad, 20, 8);
        mvc.perform(upload(login("c5"), null, "a.mp4", bad))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("올바른 영상 파일이 아닙니다."));
        assertThat(clips.count()).isEqualTo(before);
    }

    @Test
    void 크기를_넘으면_413() throws Exception {
        byte[] big = Arrays.copyOf(mp4(), 1_500_000); // 테스트 한도는 1MB
        System.arraycopy("ftyp".getBytes(), 0, big, 4, 4);
        mvc.perform(upload(login("c6"), null, "a.mp4", big)).andExpect(status().isPayloadTooLarge());
    }

    @Test
    void 설명이_300자를_넘으면_400() throws Exception {
        mvc.perform(upload(login("c7"), "{\"caption\":\"" + "가".repeat(301) + "\"}", "a.mp4", mp4()))
                .andExpect(status().isBadRequest());
    }

    @Test
    void 로그인하지_않으면_업로드할_수_없다() throws Exception {
        mvc.perform(upload(null, null, "a.mp4", mp4())).andExpect(status().isUnauthorized());
    }

    @Test
    void 영상_파트가_없으면_400() throws Exception {
        mvc.perform(multipart("/api/clips").header("Authorization", "Bearer " + login("c8")))
                .andExpect(status().isBadRequest());
    }

    // ---- 부른 곡 ----
    @Test
    void 완료된_곡을_부른_곡으로_지정할_수_있다() throws Exception {
        Long trackId = readyTrack("원곡");
        mvc.perform(upload(login("t1"), "{\"trackId\":" + trackId + "}", "a.mp4", mp4()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.trackId").value(trackId));
    }

    @Test
    void 없거나_처리_중인_곡은_지정할_수_없다() throws Exception {
        String token = login("t2");
        mvc.perform(upload(token, "{\"trackId\":999999}", "a.mp4", mp4())).andExpect(status().isBadRequest());

        User owner = users.save(new User("owner-" + UUID.randomUUID()));
        Track processing = tracks.save(new Track(owner, "처리 중", "tracks/audio/p.mp3", null, 100));
        long before = clips.count();
        mvc.perform(upload(token, "{\"trackId\":" + processing.getId() + "}", "a.mp4", mp4()))
                .andExpect(status().isBadRequest());
        assertThat(clips.count()).isEqualTo(before);
    }

    // ---- 처리 전후 ----
    @Test
    void 처리_전에는_재생과_조회수가_막히고_공개_목록에도_없다() throws Exception {
        String token = login("pr1");
        String id = uploadOk(token, null);
        mvc.perform(get("/api/clips/" + id)).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("PROCESSING"));
        mvc.perform(get("/api/clips/" + id + "/video")).andExpect(status().isConflict());
        mvc.perform(get("/api/clips/" + id + "/thumbnail")).andExpect(status().isNotFound());
        mvc.perform(post("/api/clips/" + id + "/view")).andExpect(status().isConflict());
        mvc.perform(get("/api/clips?size=50")).andExpect(jsonPath("$.items[?(@.id==" + id + ")]").isEmpty());
        mvc.perform(get("/api/me/clips").header("Authorization", "Bearer " + token))
                .andExpect(jsonPath("$.items[?(@.id==" + id + ")].status").value("PROCESSING"));
    }

    @Test
    void 처리가_끝나면_변환본과_썸네일을_받을_수_있고_원본은_지워진다() throws Exception {
        String id = uploadOk(login("pr2"), null);
        String sourceKey = clips.findById(Long.valueOf(id)).orElseThrow().getVideoKey();
        assertThat(sourceKey).endsWith(".mp4");

        processor.process(Long.valueOf(id));

        Clip done = clips.findById(Long.valueOf(id)).orElseThrow();
        assertThat(done.getVideoKey()).isEqualTo("clips/video/derived/" + id + ".mp4");
        assertThat(storage.load(sourceKey).exists()).isFalse();
        mvc.perform(get("/api/clips/" + id))
                .andExpect(jsonPath("$.status").value("READY"))
                .andExpect(jsonPath("$.videoUrl").value(org.hamcrest.Matchers.startsWith("/api/clips/" + id + "/video?v=")))
                .andExpect(jsonPath("$.thumbnailUrl").value(org.hamcrest.Matchers.startsWith("/api/clips/" + id + "/thumbnail?v=")));
        mvc.perform(get("/api/clips/" + id + "/video")).andExpect(status().isOk()).andExpect(content().contentType("video/mp4"));
        mvc.perform(get("/api/clips/" + id + "/thumbnail")).andExpect(status().isOk()).andExpect(content().contentType("image/jpeg"));
    }

    @Test
    void Range_요청은_206이다() throws Exception {
        String id = uploadReady(login("pr3"), null);
        mvc.perform(get("/api/clips/" + id + "/video").header("Range", "bytes=0-3"))
                .andExpect(status().isPartialContent())
                .andExpect(header().string("Content-Range", "bytes 0-3/8"))
                .andExpect(content().bytes("fake".getBytes()));
    }

    @Test
    void 처리에_실패한_클립은_소유자만_사유를_본다() throws Exception {
        String token = login("pr4");
        String id = uploadOk(token, null);
        fake.failures = 99;
        for (int i = 0; i < 3; i++) processor.process(Long.valueOf(id));

        mvc.perform(get("/api/clips/" + id)).andExpect(jsonPath("$.status").value("FAILED"))
                .andExpect(jsonPath("$.failureReason").doesNotExist());
        mvc.perform(get("/api/me/clips").header("Authorization", "Bearer " + token))
                .andExpect(jsonPath("$.items[?(@.id==" + id + ")].failureReason").value(org.hamcrest.Matchers.hasItem(com.sharesound.media.ProcessingJobs.FAILED)));
        mvc.perform(get("/api/clips/" + id + "/video")).andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("처리에 실패한 클립입니다."));
    }

    @Test
    void 없는_클립은_404() throws Exception {
        mvc.perform(get("/api/clips/999999")).andExpect(status().isNotFound());
        mvc.perform(get("/api/clips/999999/video")).andExpect(status().isNotFound());
        mvc.perform(get("/api/clips/999999/thumbnail")).andExpect(status().isNotFound());
        mvc.perform(post("/api/clips/999999/view")).andExpect(status().isNotFound());
    }

    @Test
    void 조회하면_로그인_없이도_조회수가_오른다() throws Exception {
        String id = uploadReady(login("v1"), null);
        mvc.perform(post("/api/clips/" + id + "/view")).andExpect(status().isNoContent());
        mvc.perform(post("/api/clips/" + id + "/view")).andExpect(status().isNoContent());
        mvc.perform(get("/api/clips/" + id)).andExpect(jsonPath("$.views").value(2));
    }

    // ---- 목록 ----
    @Test
    void 목록은_완료된_클립만_최신순으로_보여주고_페이지와_필터가_된다() throws Exception {
        String token = login("ls1");
        String other = login("ls2");
        Long songA = readyTrack("A");
        Long songB = readyTrack("B");
        String first = uploadReady(token, "{\"trackId\":" + songA + "}");
        String second = uploadReady(token, "{\"trackId\":" + songB + "}");
        String third = uploadReady(token, "{\"trackId\":" + songA + "}");
        uploadOk(token, null); // 아직 처리 중이라 목록에는 없어야 한다
        uploadReady(other, "{\"trackId\":" + songA + "}");
        String userId = field(mvc.perform(get("/api/me").header("Authorization", "Bearer " + token))
                .andReturn().getResponse().getContentAsString(), "id");

        mvc.perform(get("/api/clips?userId=" + userId + "&size=2"))
                .andExpect(jsonPath("$.items.length()").value(2))
                .andExpect(jsonPath("$.items[0].id").value(Long.parseLong(third)))
                .andExpect(jsonPath("$.items[1].id").value(Long.parseLong(second)))
                .andExpect(jsonPath("$.totalItems").value(3));
        mvc.perform(get("/api/clips?userId=" + userId + "&size=2&page=1"))
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].id").value(Long.parseLong(first)));
        mvc.perform(get("/api/clips?trackId=" + songA)).andExpect(jsonPath("$.totalItems").value(3));
        mvc.perform(get("/api/clips?trackId=" + songB)).andExpect(jsonPath("$.totalItems").value(1));
        mvc.perform(get("/api/clips?userId=" + userId + "&trackId=" + songA)).andExpect(jsonPath("$.totalItems").value(2));
        mvc.perform(get("/api/clips?size=1000")).andExpect(jsonPath("$.size").value(50));
        mvc.perform(get("/api/me/clips").header("Authorization", "Bearer " + token)).andExpect(jsonPath("$.totalItems").value(4));
        mvc.perform(get("/api/me/clips")).andExpect(status().isUnauthorized());
    }

    // ---- 삭제 ----
    @Test
    void 남의_클립은_지울_수_없고_내_클립은_보이지_않게_되지만_파일은_남는다() throws Exception {
        String owner = login("del1");
        String other = login("del2");
        String id = uploadReady(owner, null);
        Clip clip = clips.findById(Long.valueOf(id)).orElseThrow();
        String videoKey = clip.getVideoKey();
        String thumbKey = clip.getThumbKey();

        mvc.perform(delete("/api/clips/" + id).header("Authorization", "Bearer " + other)).andExpect(status().isForbidden());
        mvc.perform(delete("/api/clips/" + id)).andExpect(status().isUnauthorized());
        assertThat(storage.load(videoKey).exists()).isTrue();

        mvc.perform(delete("/api/clips/" + id).header("Authorization", "Bearer " + owner)).andExpect(status().isNoContent());
        mvc.perform(get("/api/clips/" + id)).andExpect(status().isNotFound());
        assertThat(storage.load(videoKey).exists()).isTrue();
        assertThat(storage.load(thumbKey).exists()).isTrue();
    }

    @Test
    void 처리_중인_클립도_소유자가_지울_수_있다() throws Exception {
        String owner = login("del3");
        String id = uploadOk(owner, null);
        String key = clips.findById(Long.valueOf(id)).orElseThrow().getVideoKey();
        mvc.perform(delete("/api/clips/" + id).header("Authorization", "Bearer " + owner)).andExpect(status().isNoContent());
        assertThat(storage.load(key).exists()).isTrue();
        assertThat(clips.findById(Long.valueOf(id))).isEmpty();
    }

    @Test
    void 곡을_삭제해도_그_곡을_부른_클립은_남는다() throws Exception {
        String token = login("del4");
        Long userId = Long.valueOf(field(mvc.perform(get("/api/me").header("Authorization", "Bearer " + token))
                .andReturn().getResponse().getContentAsString(), "id"));
        Long songId = readyTrackOf(users.findById(userId).orElseThrow(), "지워질 곡");
        String id = uploadReady(token, "{\"trackId\":" + songId + "}");
        mvc.perform(delete("/api/tracks/" + songId).header("Authorization", "Bearer " + token)).andExpect(status().isNoContent());

        mvc.perform(get("/api/clips/" + id)).andExpect(status().isOk()).andExpect(jsonPath("$.trackId").doesNotExist());
    }
}
