package com.sharesound.track;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.sharesound.clip.Clip;
import com.sharesound.clip.ClipRepository;
import com.sharesound.storage.FileStorage;
import com.sharesound.track.processing.TrackProcessor;
import com.sharesound.user.User;
import com.sharesound.user.UserRepository;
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

/** 가짜 오디오 처리기로 API와 상태 흐름을 시험한다. 실제 ffmpeg는 FfmpegPipelineTest가 맡는다. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("dev")
@Import({FakeAudioConfig.class, com.sharesound.user.FakeImageConfig.class})
class TrackApiTest {
    @Autowired MockMvc mvc;
    @Autowired TrackRepository tracks;
    @Autowired ClipRepository clips;
    @Autowired UserRepository users;
    @Autowired FileStorage storage;
    @Autowired TrackProcessor processor;
    @Autowired FakeAudioProcessor fake;

    @BeforeEach
    void resetFake() {
        fake.reset();
    }

    // ---- 도우미 ----
    private static byte[] wav() {
        byte[] b = new byte[200];
        System.arraycopy("RIFF".getBytes(StandardCharsets.ISO_8859_1), 0, b, 0, 4);
        System.arraycopy("WAVE".getBytes(StandardCharsets.ISO_8859_1), 0, b, 8, 4);
        for (int i = 12; i < b.length; i++) b[i] = (byte) i;
        return b;
    }

    private static byte[] withHeader(int offset, String magic) {
        byte[] b = new byte[100];
        System.arraycopy(magic.getBytes(StandardCharsets.ISO_8859_1), 0, b, offset, magic.length());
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

    private static String meta(String title) {
        return "{\"title\":\"" + title + "\"}";
    }

    private MockMultipartHttpServletRequestBuilder upload(String token, String meta, String audioName, byte[] audio) {
        MockMultipartHttpServletRequestBuilder req = multipart("/api/tracks")
                .file(new MockMultipartFile("meta", "", "application/json", meta.getBytes(StandardCharsets.UTF_8)))
                .file(new MockMultipartFile("audio", audioName, "application/octet-stream", audio));
        if (token != null) req.header("Authorization", "Bearer " + token);
        return req;
    }

    /** 업로드하고 트랙 id를 돌려준다. */
    private String uploadOk(String token, String title) throws Exception {
        String body = mvc.perform(upload(token, meta(title), "a.wav", wav()))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return field(body, "id");
    }

    /** 업로드하고 워커가 끝낸 것처럼 처리까지 마친다. */
    private String uploadReady(String token, String title) throws Exception {
        String id = uploadOk(token, title);
        processor.process(Long.valueOf(id));
        return id;
    }

    // ---- 업로드 ----
    @Test
    void 업로드하면_처리_중_상태로_시작하고_길이는_서버가_정한다() throws Exception {
        mvc.perform(upload(login("up1"), meta("첫 곡"), "song.wav", wav()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.title").value("첫 곡"))
                .andExpect(jsonPath("$.status").value("PROCESSING"))
                .andExpect(jsonPath("$.durationSec").value(200))
                .andExpect(jsonPath("$.waveform.length()").value(0))
                .andExpect(jsonPath("$.audioUrl").doesNotExist())
                .andExpect(jsonPath("$.user.name").value("up1" + run));
    }

    @Test
    void 클라이언트가_보낸_길이와_파형은_무시한다() throws Exception {
        mvc.perform(upload(login("up1b"), "{\"title\":\"x\",\"durationSec\":5,\"waveform\":[1,2,3]}", "a.wav", wav()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.durationSec").value(200))
                .andExpect(jsonPath("$.waveform.length()").value(0));
    }

    @Test
    void 처리_전에는_재생과_재생수가_막히고_공개_목록에도_없다() throws Exception {
        String token = login("pr1");
        String id = uploadOk(token, "처리 중");
        mvc.perform(get("/api/tracks/" + id)).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("PROCESSING"));
        mvc.perform(get("/api/tracks/" + id + "/audio")).andExpect(status().isConflict());
        mvc.perform(post("/api/tracks/" + id + "/play")).andExpect(status().isConflict());
        mvc.perform(get("/api/tracks?size=50")).andExpect(jsonPath("$.items[?(@.id==" + id + ")]").isEmpty());
        mvc.perform(get("/api/me/tracks").header("Authorization", "Bearer " + token))
                .andExpect(jsonPath("$.items[?(@.id==" + id + ")].status").value("PROCESSING"));
    }

    @Test
    void 처리가_끝나면_wav는_m4a로_바뀌고_원본은_지워진다() throws Exception {
        String id = uploadOk(login("pr2"), "변환");
        String sourceKey = tracks.findById(Long.valueOf(id)).orElseThrow().getAudioKey();
        assertThat(sourceKey).endsWith(".wav");

        processor.process(Long.valueOf(id));

        Track done = tracks.findById(Long.valueOf(id)).orElseThrow();
        assertThat(done.getStatus()).isEqualTo(TrackStatus.READY);
        assertThat(done.getAudioKey()).isEqualTo("tracks/audio/derived/" + id + ".m4a");
        assertThat(storage.load(sourceKey).exists()).isFalse();
        mvc.perform(get("/api/tracks/" + id))
                .andExpect(jsonPath("$.status").value("READY"))
                .andExpect(jsonPath("$.waveform.length()").value(100))
                .andExpect(jsonPath("$.audioUrl").value(org.hamcrest.Matchers.startsWith("/api/tracks/" + id + "/audio?v=")));
        mvc.perform(get("/api/tracks/" + id + "/audio")).andExpect(status().isOk()).andExpect(content().contentType("audio/mp4"));
    }

    @Test
    void mp3는_다시_인코딩하지_않고_그대로_둔다() throws Exception {
        String body = mvc.perform(upload(login("pr3"), meta("mp3"), "a.mp3", withHeader(0, "ID3")))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        String id = field(body, "id");
        String key = tracks.findById(Long.valueOf(id)).orElseThrow().getAudioKey();

        processor.process(Long.valueOf(id));

        Track done = tracks.findById(Long.valueOf(id)).orElseThrow();
        assertThat(done.getStatus()).isEqualTo(TrackStatus.READY);
        assertThat(done.getAudioKey()).isEqualTo(key);
        assertThat(storage.load(key).exists()).isTrue();
        mvc.perform(get("/api/tracks/" + id + "/audio")).andExpect(content().contentType("audio/mpeg"));
    }

    @Test
    void 허용한_세_음원_형식을_받는다() throws Exception {
        String token = login("up3");
        mvc.perform(upload(token, meta("mp3"), "a.mp3", withHeader(0, "ID3"))).andExpect(status().isCreated());
        mvc.perform(upload(token, meta("mp3 프레임"), "a.mp3", new byte[]{(byte) 0xFF, (byte) 0xFB, 0, 0, 0}))
                .andExpect(status().isCreated());
        mvc.perform(upload(token, meta("m4a"), "a.m4a", withHeader(4, "ftyp"))).andExpect(status().isCreated());
    }

    @Test
    void 허용하지_않는_형식은_400이고_허용_목록을_알려준다() throws Exception {
        String token = login("up4");
        mvc.perform(upload(token, meta("x"), "a.txt", "hello".getBytes()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("mp3, wav, m4a")));
        mvc.perform(upload(token, meta("x"), "a.flac", withHeader(0, "fLaC"))).andExpect(status().isBadRequest());
        mvc.perform(upload(token, meta("x"), "fake.mp3", wav())).andExpect(status().isBadRequest());
    }

    @Test
    void 분석에서_올바르지_않다고_나온_파일은_400이고_아무것도_저장하지_않는다() throws Exception {
        long before = tracks.count();
        byte[] bad = wav();
        System.arraycopy("BADAUDIO".getBytes(), 0, bad, 20, 8);
        mvc.perform(upload(login("up4b"), meta("깨진 파일"), "a.wav", bad))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("올바른 오디오 파일이 아닙니다."));
        assertThat(tracks.count()).isEqualTo(before);
    }

    @Test
    void 크기를_넘으면_413() throws Exception {
        byte[] big = Arrays.copyOf(wav(), 1_500_000); // 테스트 한도는 1MB
        mvc.perform(upload(login("up5"), meta("큰 파일"), "a.wav", big)).andExpect(status().isPayloadTooLarge());
    }

    @Test
    void 제목이_비면_400() throws Exception {
        mvc.perform(upload(login("up6"), meta(""), "a.wav", wav())).andExpect(status().isBadRequest());
    }

    @Test
    void 로그인하지_않으면_업로드할_수_없다() throws Exception {
        mvc.perform(upload(null, meta("x"), "a.wav", wav())).andExpect(status().isUnauthorized());
    }

    @Test
    void 커버를_함께_올리면_커버_URL이_생기고_받을_수_있다() throws Exception {
        byte[] png = new byte[]{(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n', 1, 2, 3};
        String body = mvc.perform(upload(login("up7"), meta("커버"), "a.wav", wav()).file(
                        new MockMultipartFile("cover", "c.png", "image/png", png)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.coverUrl").exists()).andReturn().getResponse().getContentAsString();
        mvc.perform(get("/api/tracks/" + field(body, "id") + "/cover"))
                .andExpect(status().isOk()).andExpect(content().contentType("image/jpeg"));
    }

    @Test
    void 커버가_이미지가_아니면_거절하고_음원도_저장하지_않는다() throws Exception {
        long before = tracks.count();
        mvc.perform(upload(login("up8"), meta("커버 나쁨"), "a.wav", wav()).file(
                        new MockMultipartFile("cover", "c.heic", "image/heic", new byte[]{1, 2, 3})))
                .andExpect(status().isBadRequest());
        assertThat(tracks.count()).isEqualTo(before);
    }

    @Test
    void 커버가_망가진_이미지면_400이고_음원도_저장하지_않는다() throws Exception {
        long before = tracks.count();
        byte[] bad = new byte[]{(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n', 'B', 'A', 'D', 'I', 'M', 'A', 'G', 'E'};
        mvc.perform(upload(login("up9"), meta("커버 깨짐"), "a.wav", wav()).file(
                        new MockMultipartFile("cover", "c.png", "image/png", bad)))
                .andExpect(status().isBadRequest());
        assertThat(tracks.count()).isEqualTo(before);
    }

    // ---- 조회와 재생 ----
    @Test
    void Range_요청은_206이다() throws Exception {
        String id = uploadReady(login("pl1"), "스트리밍");
        mvc.perform(get("/api/tracks/" + id + "/audio").header("Range", "bytes=0-3"))
                .andExpect(status().isPartialContent())
                .andExpect(header().string("Content-Range", "bytes 0-3/8"))
                .andExpect(content().bytes("fake".getBytes()));
    }

    @Test
    void 없는_트랙은_404() throws Exception {
        mvc.perform(get("/api/tracks/999999")).andExpect(status().isNotFound());
        mvc.perform(get("/api/tracks/999999/audio")).andExpect(status().isNotFound());
        mvc.perform(post("/api/tracks/999999/play")).andExpect(status().isNotFound());
    }

    @Test
    void 재생하면_로그인_없이도_재생수가_오른다() throws Exception {
        String id = uploadReady(login("pl2"), "재생수");
        mvc.perform(post("/api/tracks/" + id + "/play")).andExpect(status().isNoContent());
        mvc.perform(post("/api/tracks/" + id + "/play")).andExpect(status().isNoContent());
        mvc.perform(get("/api/tracks/" + id)).andExpect(jsonPath("$.plays").value(2));
    }

    @Test
    void 목록은_완료된_트랙만_최신순으로_보여주고_페이지와_사용자_필터가_된다() throws Exception {
        String token = login("ls1");
        String other = login("ls2");
        String first = uploadReady(token, "1번");
        String second = uploadReady(token, "2번");
        String third = uploadReady(token, "3번");
        uploadOk(token, "아직 처리 중"); // 목록에는 없어야 한다
        uploadReady(other, "남의 곡");
        String userId = field(mvc.perform(get("/api/me").header("Authorization", "Bearer " + token))
                .andReturn().getResponse().getContentAsString(), "id");

        mvc.perform(get("/api/tracks?userId=" + userId + "&size=2"))
                .andExpect(jsonPath("$.items.length()").value(2))
                .andExpect(jsonPath("$.items[0].id").value(Long.parseLong(third)))
                .andExpect(jsonPath("$.items[1].id").value(Long.parseLong(second)))
                .andExpect(jsonPath("$.totalItems").value(3));
        mvc.perform(get("/api/tracks?userId=" + userId + "&size=2&page=1"))
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].id").value(Long.parseLong(first)));
        mvc.perform(get("/api/tracks?size=1000")).andExpect(jsonPath("$.size").value(50));
        mvc.perform(get("/api/me/tracks").header("Authorization", "Bearer " + token))
                .andExpect(jsonPath("$.totalItems").value(4));
        mvc.perform(get("/api/me/tracks")).andExpect(status().isUnauthorized());
    }

    // ---- 삭제 ----
    @Test
    void 남의_트랙은_지울_수_없고_내_트랙은_보이지_않게_되지만_파일은_남는다() throws Exception {
        String owner = login("del1");
        String other = login("del2");
        String id = uploadReady(owner, "지울 곡");
        String audioKey = tracks.findById(Long.valueOf(id)).orElseThrow().getAudioKey();

        mvc.perform(delete("/api/tracks/" + id).header("Authorization", "Bearer " + other)).andExpect(status().isForbidden());
        mvc.perform(delete("/api/tracks/" + id)).andExpect(status().isUnauthorized());
        assertThat(storage.load(audioKey).exists()).isTrue();

        mvc.perform(delete("/api/tracks/" + id).header("Authorization", "Bearer " + owner)).andExpect(status().isNoContent());
        mvc.perform(get("/api/tracks/" + id)).andExpect(status().isNotFound());
        assertThat(storage.load(audioKey).exists()).isTrue();
        assertThat(tracks.findAnyById(Long.valueOf(id)).orElseThrow().getDeletedAt()).isNotNull();
    }

    @Test
    void 처리_중인_트랙도_소유자가_지울_수_있다() throws Exception {
        String owner = login("del4");
        String id = uploadOk(owner, "처리 중 삭제");
        String key = tracks.findById(Long.valueOf(id)).orElseThrow().getAudioKey();
        mvc.perform(delete("/api/tracks/" + id).header("Authorization", "Bearer " + owner)).andExpect(status().isNoContent());
        assertThat(storage.load(key).exists()).isTrue();
        assertThat(tracks.findById(Long.valueOf(id))).isEmpty();
    }

    @Test
    void 클립이_가리키는_트랙을_지워도_클립과_연결은_남는다() throws Exception {
        String owner = login("del3");
        String id = uploadReady(owner, "클립 있는 곡");
        Track track = tracks.findById(Long.valueOf(id)).orElseThrow();
        User user = users.findById(track.getUser().getId()).orElseThrow();
        Clip clip = clips.saveAndFlush(new Clip(user, track, "부른 영상", "clips/v.mp4", 30));

        mvc.perform(delete("/api/tracks/" + id).header("Authorization", "Bearer " + owner)).andExpect(status().isNoContent());

        assertThat(clips.findById(clip.getId()).orElseThrow().getTrack().getId()).as("DB의 연결은 그대로").isEqualTo(track.getId());
    }
}
