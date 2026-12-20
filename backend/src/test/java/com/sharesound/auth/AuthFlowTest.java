package com.sharesound.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
@Import(FakeSocialConfig.class)
class AuthFlowTest {
    @Autowired MockMvc mvc;

    private String postJson(String path, String json) throws Exception {
        return mvc.perform(post(path).contentType(MediaType.APPLICATION_JSON).content(json))
                .andReturn().getResponse().getContentAsString();
    }

    private static String field(String body, String name) {
        Matcher m = Pattern.compile("\"" + name + "\":\"([^\"]+)\"").matcher(body);
        assertThat(m.find()).as(name + " in " + body).isTrue();
        return m.group(1);
    }

    private String login(String token) throws Exception {
        return postJson("/api/auth/social", "{\"provider\":\"fake\",\"token\":\"" + token + "\"}");
    }

    @Test
    void 소셜_로그인하면_토큰으로_내_정보를_볼_수_있다() throws Exception {
        String body = login("good-a");
        mvc.perform(get("/api/me").header("Authorization", "Bearer " + field(body, "accessToken")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("tester"));
    }

    @Test
    void 같은_소셜_계정은_같은_사용자로_로그인된다() throws Exception {
        String first = login("good-same");
        String second = login("good-same");
        assertThat(first.replaceAll(".*\"user\":", "")).isEqualTo(second.replaceAll(".*\"user\":", ""));
    }

    @Test
    void 토큰_없이_또는_잘못된_토큰으로_보호_경로는_401() throws Exception {
        mvc.perform(get("/api/me")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/me").header("Authorization", "Bearer abc.def.ghi")).andExpect(status().isUnauthorized());
    }

    @Test
    void 잘못된_소셜_토큰은_401_모르는_제공자는_400() throws Exception {
        mvc.perform(post("/api/auth/social").contentType(MediaType.APPLICATION_JSON)
                .content("{\"provider\":\"fake\",\"token\":\"bad\"}")).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/auth/social").contentType(MediaType.APPLICATION_JSON)
                .content("{\"provider\":\"nope\",\"token\":\"x\"}")).andExpect(status().isBadRequest());
        mvc.perform(post("/api/auth/social").contentType(MediaType.APPLICATION_JSON)
                .content("{\"provider\":\"\",\"token\":\"\"}")).andExpect(status().isBadRequest());
    }

    @Test
    void 리프레시하면_새_토큰이_나오고_이전_토큰을_다시_쓰면_모두_폐기된다() throws Exception {
        String refresh1 = field(login("good-r"), "refreshToken");
        String second = postJson("/api/auth/refresh", "{\"refreshToken\":\"" + refresh1 + "\"}");
        String refresh2 = field(second, "refreshToken");
        assertThat(refresh2).isNotEqualTo(refresh1);

        mvc.perform(post("/api/auth/refresh").contentType(MediaType.APPLICATION_JSON)
                .content("{\"refreshToken\":\"" + refresh1 + "\"}")).andExpect(status().isUnauthorized());
        // 재사용 탐지로 새 토큰도 폐기되어야 한다.
        mvc.perform(post("/api/auth/refresh").contentType(MediaType.APPLICATION_JSON)
                .content("{\"refreshToken\":\"" + refresh2 + "\"}")).andExpect(status().isUnauthorized());
    }

    @Test
    void 로그아웃한_리프레시_토큰은_쓸_수_없다() throws Exception {
        String refresh = field(login("good-out"), "refreshToken");
        mvc.perform(post("/api/auth/logout").contentType(MediaType.APPLICATION_JSON)
                .content("{\"refreshToken\":\"" + refresh + "\"}")).andExpect(status().isNoContent());
        mvc.perform(post("/api/auth/refresh").contentType(MediaType.APPLICATION_JSON)
                .content("{\"refreshToken\":\"" + refresh + "\"}")).andExpect(status().isUnauthorized());
    }

    @Test
    void 개발용_로그인은_dev_프로파일이_아니면_없다() throws Exception {
        mvc.perform(post("/api/auth/dev").contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"x\"}")).andExpect(status().isNotFound());
    }

    @Test
    void 조회는_공개_쓰기는_로그인_필요() throws Exception {
        mvc.perform(get("/api/tracks")).andExpect(status().isOk());
        mvc.perform(post("/api/tracks")).andExpect(status().isUnauthorized());
    }
}
