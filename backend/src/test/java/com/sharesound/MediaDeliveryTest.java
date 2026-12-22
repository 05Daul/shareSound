package com.sharesound;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.head;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.jayway.jsonpath.JsonPath;
import com.sharesound.clip.Clip;
import com.sharesound.clip.ClipRepository;
import com.sharesound.storage.FileStorage;
import com.sharesound.track.Track;
import com.sharesound.track.TrackRepository;
import com.sharesound.user.User;
import com.sharesound.user.UserRepository;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;

/** 미디어 응답의 캐시, 조건부 요청, Range, HEAD(본문을 비우는 것은 Tomcat이라 여기서는 상태와 헤더만 본다). 파일은 READY가 된 뒤 바뀌지 않으므로 오래 캐시하고 304로 재검증한다. */
@SpringBootTest
@AutoConfigureMockMvc
class MediaDeliveryTest {
    private static final String IMMUTABLE = "max-age=31536000, public, immutable";
    private static final byte[] AUDIO = "0123456789abcdef".getBytes(StandardCharsets.ISO_8859_1);

    @Autowired MockMvc mvc;
    @Autowired TrackRepository tracks;
    @Autowired ClipRepository clips;
    @Autowired UserRepository users;
    @Autowired FileStorage storage;

    private String put(String folder, String ext, byte[] content) throws Exception {
        String key = folder + "/" + UUID.randomUUID() + "." + ext;
        storage.put(key, new ByteArrayInputStream(content));
        return key;
    }

    private Track readyTrack() throws Exception {
        User owner = users.save(new User("media-" + UUID.randomUUID()));
        String audio = put("tracks/audio", "mp3", AUDIO);
        String cover = put("tracks/cover", "jpg", new byte[]{1, 2, 3});
        Track t = tracks.save(new Track(owner, "t", audio, cover, 10));
        tracks.complete(t.getId(), audio, "[]");
        return t;
    }

    private String url(String apiPath, String field) throws Exception {
        String body = mvc.perform(get(apiPath)).andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$." + field);
    }

    @Test
    void 완료된_파일은_공개로_오래_캐시하고_검증값을_붙인다() throws Exception {
        Track t = readyTrack();
        String audioUrl = url("/api/tracks/" + t.getId(), "audioUrl");
        assertThat(audioUrl).matches("/api/tracks/" + t.getId() + "/audio\\?v=[0-9a-f]{16}");

        MockHttpServletResponse res = mvc.perform(get(audioUrl)).andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", IMMUTABLE))
                .andExpect(header().doesNotExist("Pragma"))
                .andExpect(header().doesNotExist("Expires"))
                .andExpect(header().exists("Last-Modified"))
                .andExpect(header().string("Accept-Ranges", "bytes"))
                .andExpect(content().bytes(AUDIO)).andReturn().getResponse();
        assertThat(res.getHeader("ETag")).matches("\"[0-9a-f]+-10\"");

        mvc.perform(get(url("/api/tracks/" + t.getId(), "coverUrl")))
                .andExpect(status().isOk()).andExpect(header().string("Cache-Control", IMMUTABLE)).andExpect(header().exists("ETag"));
    }

    @Test
    void 조건부_요청은_304이고_본문이_없다() throws Exception {
        Track t = readyTrack();
        String path = "/api/tracks/" + t.getId() + "/audio";
        MockHttpServletResponse first = mvc.perform(get(path)).andReturn().getResponse();

        mvc.perform(get(path).header("If-None-Match", first.getHeader("ETag")))
                .andExpect(status().isNotModified())
                .andExpect(header().string("Cache-Control", IMMUTABLE))
                .andExpect(header().string("ETag", first.getHeader("ETag")))
                .andExpect(content().bytes(new byte[0]));
        mvc.perform(get(path).header("If-Modified-Since", first.getHeader("Last-Modified")))
                .andExpect(status().isNotModified());
        mvc.perform(get(path).header("If-None-Match", "\"other\"")).andExpect(status().isOk()).andExpect(content().bytes(AUDIO));
    }

    @Test
    void Range는_206이고_If_Range가_맞을_때만_부분을_준다() throws Exception {
        Track t = readyTrack();
        String path = "/api/tracks/" + t.getId() + "/audio";
        MockHttpServletResponse first = mvc.perform(get(path)).andReturn().getResponse();

        mvc.perform(get(path).header("Range", "bytes=4-7"))
                .andExpect(status().isPartialContent())
                .andExpect(header().string("Content-Range", "bytes 4-7/16"))
                .andExpect(header().string("Cache-Control", IMMUTABLE))
                .andExpect(header().string("ETag", first.getHeader("ETag")))
                .andExpect(content().bytes("4567".getBytes()));
        mvc.perform(get(path).header("Range", "bytes=4-7").header("If-Range", first.getHeader("ETag")))
                .andExpect(status().isPartialContent()).andExpect(content().bytes("4567".getBytes()));
        mvc.perform(get(path).header("Range", "bytes=4-7").header("If-Range", first.getHeader("Last-Modified")))
                .andExpect(status().isPartialContent()).andExpect(content().bytes("4567".getBytes()));
        // 파일이 바뀌었다고 알리면(검증값이 다르면) 부분이 아니라 전체를 준다. 옛 조각과 새 조각이 섞이지 않게.
        mvc.perform(get(path).header("Range", "bytes=4-7").header("If-Range", "\"other\""))
                .andExpect(status().isOk()).andExpect(content().bytes(AUDIO));
    }

    @Test
    void 처리_중과_오류_응답은_캐시하지_않는다() throws Exception {
        User owner = users.save(new User("media-" + UUID.randomUUID()));
        Track processing = tracks.save(new Track(owner, "p", put("tracks/audio", "mp3", AUDIO), null, 10));
        mvc.perform(get("/api/tracks/" + processing.getId() + "/audio"))
                .andExpect(status().isConflict())
                .andExpect(header().string("Cache-Control", "no-cache, no-store, max-age=0, must-revalidate"))
                .andExpect(header().doesNotExist("ETag"));
        mvc.perform(get("/api/tracks/" + processing.getId() + "/cover"))
                .andExpect(status().isNotFound())
                .andExpect(header().string("Cache-Control", "no-cache, no-store, max-age=0, must-revalidate"));
        mvc.perform(get("/api/clips/999999/video"))
                .andExpect(status().isNotFound())
                .andExpect(header().string("Cache-Control", "no-cache, no-store, max-age=0, must-revalidate"));
    }

    @Test
    void 토큰_없는_HEAD는_GET과_같은_헤더를_준다() throws Exception {
        Track t = readyTrack();
        User owner = users.save(new User("media-" + UUID.randomUUID()));
        users.setAvatarKey(owner.getId(), put("users/avatar", "jpg", new byte[]{9}));
        Clip c = clips.save(new Clip(owner, null, null, put("clips/video", "mp4", new byte[]{1}), 5));
        clips.complete(c.getId(), put("clips/video/derived", "mp4", new byte[]{1, 2}), put("clips/thumb", "jpg", new byte[]{3}));

        for (String path : new String[]{
                "/api/tracks/" + t.getId() + "/audio", "/api/tracks/" + t.getId() + "/cover",
                "/api/clips/" + c.getId() + "/video", "/api/clips/" + c.getId() + "/thumbnail",
                "/api/users/" + owner.getId() + "/avatar", "/api/tracks/" + t.getId(), "/api/tracks"}) {
            MockHttpServletResponse got = mvc.perform(get(path)).andExpect(status().isOk()).andReturn().getResponse();
            mvc.perform(head(path))
                    .andExpect(status().isOk())
                    .andExpect(header().string("Content-Type", got.getContentType()));
        }
        mvc.perform(head("/api/me")).andExpect(status().isUnauthorized());
        mvc.perform(head("/api/me/tracks")).andExpect(status().isUnauthorized());
    }

    @Test
    void 클립_주소에도_버전이_붙는다() throws Exception {
        User owner = users.save(new User("media-" + UUID.randomUUID()));
        Clip c = clips.save(new Clip(owner, null, null, put("clips/video", "mp4", new byte[]{1}), 5));
        assertThat((Object) JsonPath.read(mvc.perform(get("/api/clips/" + c.getId())).andReturn().getResponse().getContentAsString(), "$.videoUrl")).isNull();
        clips.complete(c.getId(), put("clips/video/derived", "mp4", new byte[]{1, 2}), put("clips/thumb", "jpg", new byte[]{3}));

        assertThat(url("/api/clips/" + c.getId(), "videoUrl")).matches("/api/clips/" + c.getId() + "/video\\?v=[0-9a-f]{16}");
        assertThat(url("/api/clips/" + c.getId(), "thumbnailUrl")).matches("/api/clips/" + c.getId() + "/thumbnail\\?v=[0-9a-f]{16}");
    }
}
