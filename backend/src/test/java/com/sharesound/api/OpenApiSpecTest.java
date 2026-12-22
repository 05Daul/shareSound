package com.sharesound.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpMethod;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * 웹과 앱의 타입은 docs/openapi.json에서 만든다. 이 테스트가 그 파일이 코드와 같은지 지킨다.
 * API 모양을 바꿨다면: ./gradlew test -Popenapi.update --tests '*OpenApiSpecTest' 로 파일을 갱신해 함께 커밋한다.
 */
@SpringBootTest
@AutoConfigureMockMvc
class OpenApiSpecTest {
    private static final Path SPEC_FILE = Path.of("..", "docs", "openapi.json");
    private static final JsonMapper JSON = JsonMapper.builder().build();

    @Autowired MockMvc mvc;

    private String generated() throws Exception {
        String body = mvc.perform(get("/v3/api-docs")).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertThat(body).as("스펙이 열려 있어야 한다").startsWith("{");
        return body.stripTrailing() + "\n";
    }

    @Test
    void 저장된_스펙_파일이_코드와_같다() throws Exception {
        String spec = generated();
        if (Boolean.getBoolean("openapi.update")) {
            Files.writeString(SPEC_FILE, spec, StandardCharsets.UTF_8);
        }
        assertThat(Files.exists(SPEC_FILE)).as("docs/openapi.json이 있어야 한다. 갱신 방법은 이 클래스의 설명을 본다").isTrue();
        assertThat(Files.readString(SPEC_FILE, StandardCharsets.UTF_8))
                .as("API 모양이 바뀌었다. ./gradlew test -Popenapi.update --tests '*OpenApiSpecTest' 로 docs/openapi.json을 갱신한다")
                .isEqualTo(spec);
    }

    /** 스펙의 인증 표시와 SecurityConfig의 실제 규칙이 따로 놀지 않는지, 모든 경로를 토큰 없이 불러 본다. */
    @Test
    void 스펙에서_로그인이_필요하다고_한_경로만_토큰_없이_401이다() throws Exception {
        JsonNode paths = JSON.readTree(generated()).get("paths");
        List<String> mismatches = new ArrayList<>();
        int checked = 0;
        for (var path : paths.properties()) {
            for (var op : path.getValue().properties()) {
                boolean secured = op.getValue().has("security");
                int status = mvc.perform(request(HttpMethod.valueOf(op.getKey().toUpperCase()), path.getKey().replace("{id}", "1")))
                        .andReturn().getResponse().getStatus();
                checked++;
                if ((status == 401) != secured) {
                    mismatches.add(op.getKey().toUpperCase() + " " + path.getKey() + " 스펙=" + (secured ? "로그인 필요" : "공개") + " 실제=" + status);
                }
                // 스펙에는 HEAD가 없지만 GET이 있는 경로는 HEAD도 받는다. 인증 규칙은 GET과 같아야 한다.
                if (op.getKey().equals("get")) {
                    int head = mvc.perform(request(HttpMethod.HEAD, path.getKey().replace("{id}", "1"))).andReturn().getResponse().getStatus();
                    if ((head == 401) != secured) {
                        mismatches.add("HEAD " + path.getKey() + " 스펙=" + (secured ? "로그인 필요" : "공개") + " 실제=" + head);
                    }
                }
            }
        }
        assertThat(checked).as("검사한 경로 수. 작으면 스펙이 비었다").isGreaterThan(20);
        assertThat(mismatches).isEmpty();
    }

    @Test
    void 스펙의_응답과_요청_모양에는_저장소_키가_없다() throws Exception {
        JsonNode schemas = JSON.readTree(generated()).get("components").get("schemas");
        List<String> leaks = new ArrayList<>();
        for (var schema : schemas.properties()) {
            JsonNode props = schema.getValue().get("properties");
            if (props == null) continue;
            for (var prop : props.properties()) {
                if (prop.getKey().endsWith("Key")) leaks.add(schema.getKey() + "." + prop.getKey());
            }
        }
        assertThat(leaks).isEmpty();
    }

    /** 오류 응답의 모양은 코드의 ErrorResponse에서 나온다. 문서와 실제 본문이 같아야 한다. */
    @Test
    void 오류_본문은_스펙의_ErrorResponse와_같은_모양이다() throws Exception {
        JsonNode spec = JSON.readTree(generated());
        assertThat(spec.at("/components/schemas/ErrorResponse/required").toString()).isEqualTo("[\"message\"]");
        String body = mvc.perform(get("/api/tracks/999999")).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertThat(JSON.readTree(body).propertyNames()).containsExactly("message");
    }
}
