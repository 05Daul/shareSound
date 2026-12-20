package com.sharesound.user;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.sharesound.clip.FakeVideoConfig;
import com.sharesound.storage.FileStorage;
import java.nio.charset.StandardCharsets;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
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

/** 가짜 이미지 처리기로 프로필 API를 시험한다. 실제 이미지 처리는 FfmpegImageProcessorTest가 맡는다. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("dev")
@Import({FakeImageConfig.class, FakeVideoConfig.class})
class ProfileApiTest {
    @Autowired MockMvc mvc;
    @Autowired UserRepository users;
    @Autowired FileStorage storage;

    private static String field(String body, String name) {
        Matcher m = Pattern.compile("\"" + name + "\":\"?([^\",}]+)").matcher(body);
        assertThat(m.find()).as(name + " in " + body).isTrue();
        return m.group(1);
    }

    private record Login(String token, String id) {}

    private Login login(String name) throws Exception {
        String body = mvc.perform(post("/api/auth/dev").contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"" + name + "\"}")).andReturn().getResponse().getContentAsString();
        return new Login(field(body, "accessToken"), field(body.substring(body.indexOf("\"user\"")), "id"));
    }

    private static String bearer(Login l) {
        return "Bearer " + l.token();
    }

    private static byte[] jpg() {
        byte[] b = new byte[100];
        b[0] = (byte) 0xFF; b[1] = (byte) 0xD8; b[2] = (byte) 0xFF;
        return b;
    }

    private MockMultipartHttpServletRequestBuilder avatar(String name, byte[] bytes) {
        return multipart(org.springframework.http.HttpMethod.PUT, "/api/me/avatar")
                .file(new MockMultipartFile("avatar", name, "application/octet-stream", bytes));
    }

    private String avatarKeyOf(Login l) {
        return users.findById(Long.valueOf(l.id())).orElseThrow().getAvatarKey();
    }

    @Test
    void 프로필은_로그인_없이_볼_수_있고_이메일과_저장소_키는_없다() throws Exception {
        Login l = login("pf1");
        String body = mvc.perform(get("/api/users/" + l.id()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("pf1"))
                .andExpect(jsonPath("$.avatarUrl").value(org.hamcrest.Matchers.nullValue()))
                .andExpect(jsonPath("$.trackCount").value(0))
                .andExpect(jsonPath("$.clipCount").value(0))
                .andExpect(jsonPath("$.createdAt").exists())
                .andReturn().getResponse().getContentAsString();
        assertThat(body).doesNotContain("email").doesNotContain("avatarKey");
    }

    @Test
    void 없는_사용자는_404() throws Exception {
        mvc.perform(get("/api/users/999999")).andExpect(status().isNotFound());
        mvc.perform(get("/api/users/999999/avatar")).andExpect(status().isNotFound());
    }

    @Test
    void 내_프로필은_로그인이_필요하다() throws Exception {
        Login l = login("pf2");
        mvc.perform(get("/api/me")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/me").header("Authorization", bearer(l)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.name").value("pf2"));
        mvc.perform(patch("/api/me").contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"x\"}"))
                .andExpect(status().isUnauthorized());
        mvc.perform(avatar("a.jpg", jpg())).andExpect(status().isUnauthorized());
        mvc.perform(delete("/api/me/avatar")).andExpect(status().isUnauthorized());
    }

    @Test
    void 이름을_바꾸면_앞뒤_공백을_지우고_중복도_허용한다() throws Exception {
        Login a = login("pf3");
        Login b = login("pf3b");
        mvc.perform(patch("/api/me").header("Authorization", bearer(a)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"  새 이름  \"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.name").value("새 이름"));
        mvc.perform(patch("/api/me").header("Authorization", bearer(b)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"새 이름\"}"))
                .andExpect(status().isOk());
        mvc.perform(get("/api/users/" + a.id())).andExpect(jsonPath("$.name").value("새 이름"));
    }

    @Test
    void 비었거나_공백만이거나_50자를_넘는_이름은_400() throws Exception {
        Login l = login("pf4");
        for (String name : new String[]{"", "    ", "가".repeat(51)}) {
            mvc.perform(patch("/api/me").header("Authorization", bearer(l)).contentType(MediaType.APPLICATION_JSON)
                    .content("{\"name\":\"" + name + "\"}")).andExpect(status().isBadRequest());
        }
        mvc.perform(patch("/api/me").header("Authorization", bearer(l)).contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest());
        mvc.perform(patch("/api/me").header("Authorization", bearer(l)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"" + "가".repeat(50) + "\"}")).andExpect(status().isOk());
    }

    @Test
    void 사진을_올리면_주소가_생기고_받을_수_있다() throws Exception {
        Login l = login("pf5");
        String body = mvc.perform(avatar("me.jpg", jpg()).header("Authorization", bearer(l)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.avatarUrl").value(org.hamcrest.Matchers.startsWith("/api/users/" + l.id() + "/avatar?v=")))
                .andReturn().getResponse().getContentAsString();
        assertThat(body).doesNotContain("avatarKey").doesNotContain("users/avatar/");

        mvc.perform(get("/api/users/" + l.id() + "/avatar"))
                .andExpect(status().isOk())
                .andExpect(content().contentType("image/jpeg"))
                .andExpect(header().string("Cache-Control", org.hamcrest.Matchers.containsString("immutable")));
        // 작성자 정보에도 같은 주소가 들어간다
        mvc.perform(get("/api/me").header("Authorization", bearer(l)))
                .andExpect(jsonPath("$.avatarUrl").value(org.hamcrest.Matchers.startsWith("/api/users/")));
    }

    @Test
    void 사진을_바꾸면_주소의_버전이_바뀌고_옛_파일은_지워진다() throws Exception {
        Login l = login("pf6");
        mvc.perform(avatar("a.jpg", jpg()).header("Authorization", bearer(l))).andExpect(status().isOk());
        String firstKey = avatarKeyOf(l);
        String firstUrl = field(mvc.perform(get("/api/me").header("Authorization", bearer(l))).andReturn().getResponse().getContentAsString(), "avatarUrl");

        mvc.perform(avatar("b.jpg", jpg()).header("Authorization", bearer(l))).andExpect(status().isOk());
        String secondKey = avatarKeyOf(l);
        String secondUrl = field(mvc.perform(get("/api/me").header("Authorization", bearer(l))).andReturn().getResponse().getContentAsString(), "avatarUrl");

        assertThat(secondKey).isNotEqualTo(firstKey);
        assertThat(secondUrl).isNotEqualTo(firstUrl);
        assertThat(storage.load(firstKey).exists()).isFalse();
        assertThat(storage.load(secondKey).exists()).isTrue();
    }

    @Test
    void 사진을_지우면_주소가_사라지고_파일도_지워진다() throws Exception {
        Login l = login("pf7");
        mvc.perform(avatar("a.jpg", jpg()).header("Authorization", bearer(l))).andExpect(status().isOk());
        String key = avatarKeyOf(l);

        mvc.perform(delete("/api/me/avatar").header("Authorization", bearer(l))).andExpect(status().isNoContent());
        assertThat(avatarKeyOf(l)).isNull();
        assertThat(storage.load(key).exists()).isFalse();
        mvc.perform(get("/api/users/" + l.id() + "/avatar")).andExpect(status().isNotFound());
        mvc.perform(get("/api/users/" + l.id())).andExpect(jsonPath("$.avatarUrl").value(org.hamcrest.Matchers.nullValue()));
        // 사진이 없어도 다시 지울 수 있다
        mvc.perform(delete("/api/me/avatar").header("Authorization", bearer(l))).andExpect(status().isNoContent());
    }

    @Test
    void 잘못된_사진은_400이고_옛_사진이_그대로_남는다() throws Exception {
        Login l = login("pf8");
        mvc.perform(avatar("a.jpg", jpg()).header("Authorization", bearer(l))).andExpect(status().isOk());
        String key = avatarKeyOf(l);

        byte[] bad = jpg();
        System.arraycopy("BADIMAGE".getBytes(StandardCharsets.ISO_8859_1), 0, bad, 10, 8);
        mvc.perform(avatar("bad.jpg", bad).header("Authorization", bearer(l))).andExpect(status().isBadRequest());
        mvc.perform(avatar("a.gif", jpg()).header("Authorization", bearer(l))).andExpect(status().isBadRequest());
        mvc.perform(avatar("a.png", jpg()).header("Authorization", bearer(l))).andExpect(status().isBadRequest()); // 이름만 png
        mvc.perform(avatar("a.jpg", "hello".getBytes()).header("Authorization", bearer(l))).andExpect(status().isBadRequest());

        assertThat(avatarKeyOf(l)).isEqualTo(key);
        assertThat(storage.load(key).exists()).isTrue();
    }

    @Test
    void 사진이_5MB를_넘으면_413() throws Exception {
        Login l = login("pf9");
        byte[] big = new byte[1500]; // 테스트 한도는 1KB
        big[0] = (byte) 0xFF; big[1] = (byte) 0xD8; big[2] = (byte) 0xFF;
        mvc.perform(avatar("big.jpg", big).header("Authorization", bearer(l))).andExpect(status().isPayloadTooLarge());
    }

    @Test
    void 사진_파트가_없으면_400() throws Exception {
        Login l = login("pf10");
        mvc.perform(multipart(org.springframework.http.HttpMethod.PUT, "/api/me/avatar").header("Authorization", bearer(l)))
                .andExpect(status().isBadRequest());
    }
}
