package com.sharesound.security;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

/** 브라우저가 업로드와 이름 변경을 백엔드로 직접 보낼 수 있는지(사전 요청) 확인한다. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("dev")
class CorsTest {
    private static final String ALLOWED = "http://localhost:3000";
    @Autowired MockMvc mvc;

    private org.springframework.test.web.servlet.ResultActions preflight(String origin, String method, String path)
            throws Exception {
        return mvc.perform(options(path)
                .header("Origin", origin)
                .header("Access-Control-Request-Method", method)
                .header("Access-Control-Request-Headers", "authorization,content-type"));
    }

    @Test
    void 허용한_출처는_이름_변경_PATCH를_보낼_수_있다() throws Exception {
        preflight(ALLOWED, "PATCH", "/api/me")
                .andExpect(status().isOk())
                .andExpect(header().string("Access-Control-Allow-Origin", ALLOWED))
                .andExpect(header().string("Access-Control-Allow-Methods", org.hamcrest.Matchers.containsString("PATCH")));
    }

    @Test
    void 허용한_출처는_업로드_POST를_보낼_수_있다() throws Exception {
        preflight(ALLOWED, "POST", "/api/clips")
                .andExpect(status().isOk())
                .andExpect(header().string("Access-Control-Allow-Origin", ALLOWED));
    }

    @Test
    void 허용하지_않은_출처는_거절한다() throws Exception {
        preflight("http://evil.example", "PATCH", "/api/me")
                .andExpect(status().isForbidden());
    }
}
