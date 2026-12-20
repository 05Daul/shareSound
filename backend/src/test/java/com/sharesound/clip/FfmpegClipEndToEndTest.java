package com.sharesound.clip;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.sharesound.clip.processing.ClipProcessor;
import com.sharesound.track.TrackStatus;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

/** 실제 ffmpeg로 업로드, 처리, 재생까지 끝까지 돈다. ffmpeg가 없으면 건너뛴다. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("dev")
class FfmpegClipEndToEndTest {
    @Autowired MockMvc mvc;
    @Autowired ClipProcessor processor;
    @Autowired ClipRepository clips;
    @TempDir Path dir;

    @BeforeAll
    static void requireFfmpeg() {
        assumeTrue(run("ffmpeg", "-version") == 0 && run("ffprobe", "-version") == 0, "ffmpeg가 없어 건너뜁니다.");
    }

    private static int run(String... cmd) {
        try {
            Process p = new ProcessBuilder(cmd).redirectErrorStream(true).start();
            p.getInputStream().readAllBytes();
            return p.waitFor();
        } catch (IOException | InterruptedException e) {
            return -1;
        }
    }

    private static String group(String text, String regex) {
        Matcher m = Pattern.compile(regex).matcher(text);
        assertThat(m.find()).as(regex + " in " + text).isTrue();
        return m.group(1);
    }

    @Test
    void 업로드부터_변환_썸네일_재생까지_실제_영상으로_끝까지_돈다() throws Exception {
        Path in = dir.resolve("phone.mov");
        assertThat(run("ffmpeg", "-v", "error", "-y", "-f", "lavfi", "-i", "testsrc2=size=360x640:rate=30:duration=2",
                "-f", "lavfi", "-i", "sine=duration=2", "-c:v", "libx265", "-preset", "ultrafast", "-pix_fmt", "yuv420p",
                "-tag:v", "hvc1", "-c:a", "aac", in.toString())).isZero();
        byte[] source = Files.readAllBytes(in);
        assertThat(source.length).isLessThan(1_000_000); // 테스트 한도 1MB 이내

        String login = mvc.perform(post("/api/auth/dev").contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"clip-e2e\"}"))
                .andReturn().getResponse().getContentAsString();
        String token = group(login, "\"accessToken\":\"([^\"]+)\"");

        String body = mvc.perform(multipart("/api/clips")
                        .file(new MockMultipartFile("meta", "", "application/json", "{\"caption\":\"실제 영상\"}".getBytes(StandardCharsets.UTF_8)))
                        .file(new MockMultipartFile("video", "phone.mov", "video/quicktime", source))
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("PROCESSING"))
                .andExpect(jsonPath("$.durationSec").value(2))
                .andReturn().getResponse().getContentAsString();
        Long id = Long.valueOf(group(body, "\"id\":(\\d+)"));

        processor.process(id);

        assertThat(clips.findById(id).orElseThrow().getStatus()).isEqualTo(TrackStatus.READY);
        mvc.perform(get("/api/clips/" + id)).andExpect(jsonPath("$.status").value("READY"));
        byte[] served = mvc.perform(get("/api/clips/" + id + "/video"))
                .andExpect(status().isOk()).andExpect(content().contentType("video/mp4"))
                .andReturn().getResponse().getContentAsByteArray();
        Path file = dir.resolve("served.mp4");
        Files.write(file, served);
        Process probe = new ProcessBuilder("ffprobe", "-v", "error", "-select_streams", "v:0", "-show_entries",
                "stream=codec_name,width,height", "-of", "csv=p=0", file.toString()).start();
        assertThat(new String(probe.getInputStream().readAllBytes()).trim()).isEqualTo("h264,360,640");
        mvc.perform(get("/api/clips/" + id + "/video").header("Range", "bytes=0-99")).andExpect(status().isPartialContent());
        byte[] thumb = mvc.perform(get("/api/clips/" + id + "/thumbnail"))
                .andExpect(status().isOk()).andExpect(content().contentType("image/jpeg"))
                .andReturn().getResponse().getContentAsByteArray();
        assertThat(thumb[0] & 0xFF).isEqualTo(0xFF);
        assertThat(thumb[1] & 0xFF).isEqualTo(0xD8);
    }
}
