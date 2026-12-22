package com.sharesound.track;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assumptions.assumeTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.sharesound.track.processing.AudioInfo;
import com.sharesound.track.processing.AudioProcessor;
import com.sharesound.media.InvalidMediaException;
import com.sharesound.track.processing.TrackProcessor;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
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

/** 실제 ffmpeg로 변환 파이프라인을 시험한다. ffmpeg가 없으면 건너뛴다. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("dev")
class FfmpegPipelineTest {
    @Autowired AudioProcessor audio;
    @Autowired TrackProcessor processor;
    @Autowired TrackRepository tracks;
    @Autowired MockMvc mvc;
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

    /** 440Hz와 660Hz 사인을 섞은 16비트 PCM wav를 만든다. */
    private static byte[] wav(double seconds, int channels, int rate) {
        int frames = (int) (seconds * rate);
        ByteBuffer data = ByteBuffer.allocate(frames * channels * 2).order(ByteOrder.LITTLE_ENDIAN);
        for (int i = 0; i < frames; i++) {
            double v = 0.4 * Math.sin(2 * Math.PI * 440 * i / rate) + 0.2 * Math.sin(2 * Math.PI * 660 * i / rate);
            for (int c = 0; c < channels; c++) data.putShort((short) (v * 32767));
        }
        ByteBuffer out = ByteBuffer.allocate(44 + data.capacity()).order(ByteOrder.LITTLE_ENDIAN);
        out.put("RIFF".getBytes()).putInt(36 + data.capacity()).put("WAVE".getBytes()).put("fmt ".getBytes())
                .putInt(16).putShort((short) 1).putShort((short) channels).putInt(rate)
                .putInt(rate * channels * 2).putShort((short) (channels * 2)).putShort((short) 16)
                .put("data".getBytes()).putInt(data.capacity()).put(data.array());
        return out.array();
    }

    private Path write(String name, byte[] bytes) throws IOException {
        Path p = dir.resolve(name);
        Files.write(p, bytes);
        return p;
    }

    @Test
    void 스테레오_wav를_AAC로_바꾸면_크기가_크게_줄고_길이와_채널이_유지된다() throws Exception {
        Path in = write("in.wav", wav(3, 2, 44100));
        AudioInfo info = audio.probe(in, UploadFormat.WAV);
        assertThat(info.durationSec()).isEqualTo(3);
        assertThat(info.channels()).isEqualTo(2);
        assertThat(info.sampleRate()).isEqualTo(44100);

        Path out = dir.resolve("out.m4a");
        audio.transcodeToM4a(in, out, info);

        AudioInfo converted = audio.probe(out, UploadFormat.M4A);
        assertThat(converted.codec()).isEqualTo("aac");
        assertThat(converted.channels()).isEqualTo(2);
        assertThat(converted.sampleRate()).isEqualTo(44100);
        assertThat(Math.abs(converted.durationSeconds() - info.durationSeconds())).isLessThan(0.1);
        assertThat(Files.size(out)).isLessThan(Files.size(in) / 4);
    }

    @Test
    void 모노는_절반_비트레이트로_바뀐다() throws Exception {
        Path stereoIn = write("s.wav", wav(4, 2, 44100));
        Path monoIn = write("m.wav", wav(4, 1, 44100));
        Path stereoOut = dir.resolve("s.m4a");
        Path monoOut = dir.resolve("m.m4a");
        audio.transcodeToM4a(stereoIn, stereoOut, audio.probe(stereoIn, UploadFormat.WAV));
        audio.transcodeToM4a(monoIn, monoOut, audio.probe(monoIn, UploadFormat.WAV));

        assertThat(audio.probe(monoOut, UploadFormat.M4A).channels()).isEqualTo(1);
        assertThat(Files.size(monoOut)).isLessThan(Files.size(stereoOut) * 6 / 10);
    }

    @Test
    void 샘플레이트가_48kHz를_넘으면_48kHz로_낮춘다() throws Exception {
        Path in = write("hi.wav", wav(2, 2, 96000));
        Path out = dir.resolve("hi.m4a");
        audio.transcodeToM4a(in, out, audio.probe(in, UploadFormat.WAV));
        assertThat(audio.probe(out, UploadFormat.M4A).sampleRate()).isEqualTo(48000);
    }

    @Test
    void 파형은_100개이고_일정한_소리면_모두_비슷하게_높다() throws Exception {
        Path in = write("w.wav", wav(3, 2, 44100));
        List<Integer> bars = audio.waveform(in, UploadFormat.WAV);
        assertThat(bars).hasSize(100);
        assertThat(bars).contains(100);
        assertThat(bars).allMatch(v -> v >= 90);
    }

    @Test
    void 앞쪽이_무음이면_앞쪽_막대가_낮다() throws Exception {
        ByteArrayOutputStream half = new ByteArrayOutputStream();
        byte[] silence = new byte[44100 * 2 * 2]; // 1초 스테레오 무음
        byte[] tone = wav(1, 2, 44100);
        Path in = dir.resolve("mix.wav");
        // 같은 헤더 규칙으로 2초짜리 wav를 만든다: 앞 1초 무음 + 뒤 1초 톤
        byte[] toneData = java.util.Arrays.copyOfRange(tone, 44, tone.length);
        ByteBuffer out = ByteBuffer.allocate(44 + silence.length + toneData.length).order(ByteOrder.LITTLE_ENDIAN);
        out.put("RIFF".getBytes()).putInt(36 + silence.length + toneData.length).put("WAVE".getBytes()).put("fmt ".getBytes())
                .putInt(16).putShort((short) 1).putShort((short) 2).putInt(44100).putInt(44100 * 4).putShort((short) 4)
                .putShort((short) 16).put("data".getBytes()).putInt(silence.length + toneData.length)
                .put(silence).put(toneData);
        Files.write(in, out.array());

        List<Integer> bars = audio.waveform(in, UploadFormat.WAV);
        assertThat(bars.subList(0, 40)).containsOnly(0);
        assertThat(bars.subList(60, 100)).allMatch(v -> v >= 90);
    }

    @Test
    void 텍스트를_wav로_위장하면_거절한다() throws Exception {
        Path in = write("fake.wav", "RIFF....WAVEhello this is not audio".getBytes(StandardCharsets.ISO_8859_1));
        assertThatThrownBy(() -> audio.probe(in, UploadFormat.WAV)).isInstanceOf(InvalidMediaException.class);
    }

    @Test
    void 영상_mp4를_m4a로_위장하면_거절한다() throws Exception {
        Path video = dir.resolve("video.m4a");
        assertThat(run("ffmpeg", "-v", "error", "-f", "lavfi", "-i", "testsrc=size=64x64:rate=10:duration=1",
                "-f", "lavfi", "-i", "sine=duration=1", "-c:v", "mpeg4", "-c:a", "aac", "-f", "mp4", "-y", video.toString())).isZero();
        assertThatThrownBy(() -> audio.probe(video, UploadFormat.M4A))
                .isInstanceOf(InvalidMediaException.class).hasMessageContaining("영상");
    }

    @Test
    void 커버_그림이_들어_있는_mp3는_통과한다() throws Exception {
        Path cover = dir.resolve("cover.png");
        assertThat(run("ffmpeg", "-v", "error", "-f", "lavfi", "-i", "color=c=red:s=64x64", "-frames:v", "1", "-y", cover.toString())).isZero();
        Path mp3 = dir.resolve("art.mp3");
        int exit = run("ffmpeg", "-v", "error", "-f", "lavfi", "-i", "sine=duration=2", "-i", cover.toString(),
                "-map", "0:a", "-map", "1:v", "-c:a", "libmp3lame", "-c:v", "png", "-disposition:v", "attached_pic",
                "-id3v2_version", "3", "-y", mp3.toString());
        assumeTrue(exit == 0, "이 ffmpeg에는 mp3 인코더가 없어 건너뜁니다.");
        AudioInfo info = audio.probe(mp3, UploadFormat.MP3);
        assertThat(info.codec()).isEqualTo("mp3");
        assertThat(info.durationSec()).isEqualTo(2);
    }

    @Test
    void 너무_짧거나_너무_긴_파일은_거절한다() throws Exception {
        Path tooShort = write("short.wav", wav(0.3, 1, 8000));
        assertThatThrownBy(() -> audio.probe(tooShort, UploadFormat.WAV)).isInstanceOf(InvalidMediaException.class);

        Path tooLong = dir.resolve("long.wav");
        assertThat(run("ffmpeg", "-v", "error", "-f", "lavfi", "-i", "anullsrc=r=8000:cl=mono", "-t", "3601", "-y", tooLong.toString())).isZero();
        assertThatThrownBy(() -> audio.probe(tooLong, UploadFormat.WAV))
                .isInstanceOf(InvalidMediaException.class).hasMessageContaining("60분");
    }

    @Test
    void 코덱이_확장자와_다르면_거절한다() throws Exception {
        Path m4a = dir.resolve("tone.m4a");
        assertThat(run("ffmpeg", "-v", "error", "-f", "lavfi", "-i", "sine=duration=2", "-c:a", "aac", "-y", m4a.toString())).isZero();
        assertThatThrownBy(() -> audio.probe(m4a, UploadFormat.WAV)).isInstanceOf(InvalidMediaException.class);
    }

    @Test
    void 업로드부터_변환_재생까지_실제_파일로_끝까지_돈다() throws Exception {
        String login = mvc.perform(post("/api/auth/dev").contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"e2e\"}"))
                .andReturn().getResponse().getContentAsString();
        String token = group(login, "\"accessToken\":\"([^\"]+)\"");
        byte[] wav = wav(3, 2, 44100); // 약 529KB. 테스트 한도 1MB 이내

        String body = mvc.perform(multipart("/api/tracks")
                        .file(new MockMultipartFile("meta", "", "application/json", "{\"title\":\"실제 파일\"}".getBytes(StandardCharsets.UTF_8)))
                        .file(new MockMultipartFile("audio", "tone.wav", "audio/wav", wav))
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("PROCESSING"))
                .andExpect(jsonPath("$.durationSec").value(3))
                .andReturn().getResponse().getContentAsString();
        Long id = Long.valueOf(group(body, "\"id\":(\\d+)"));

        processor.process(id);

        assertThat(tracks.findById(id).orElseThrow().getStatus()).isEqualTo(TrackStatus.READY);
        mvc.perform(get("/api/tracks/" + id))
                .andExpect(jsonPath("$.status").value("READY"))
                .andExpect(jsonPath("$.waveform.length()").value(100));
        byte[] served = mvc.perform(get("/api/tracks/" + id + "/audio"))
                .andExpect(status().isOk()).andExpect(content().contentType("audio/mp4"))
                .andReturn().getResponse().getContentAsByteArray();
        assertThat(served.length).isLessThan(wav.length / 4);
        Path file = write("served.m4a", served);
        assertThat(audio.probe(file, UploadFormat.M4A).durationSec()).isEqualTo(3);
        mvc.perform(get("/api/tracks/" + id + "/audio").header("Range", "bytes=0-99"))
                .andExpect(status().isPartialContent());
    }

    /** 앞에 moov가 없는(ffmpeg 기본값) m4a를 만든다. */
    private Path m4aWithMoovAtEnd(String name, double seconds) throws IOException {
        Path p = dir.resolve(name);
        assertThat(run("ffmpeg", "-v", "error", "-f", "lavfi", "-i", "sine=frequency=440:duration=" + seconds,
                "-c:a", "aac", "-b:a", "128k", "-y", p.toString())).isZero();
        return p;
    }

    /** 파일 맨 위 상자(box) 이름을 순서대로. */
    private static List<String> topLevelBoxes(byte[] file) {
        List<String> names = new java.util.ArrayList<>();
        ByteBuffer buf = ByteBuffer.wrap(file);
        int pos = 0;
        while (pos + 8 <= file.length) {
            long size = Integer.toUnsignedLong(buf.getInt(pos));
            names.add(new String(file, pos + 4, 4, StandardCharsets.ISO_8859_1));
            if (size == 1) size = buf.getLong(pos + 8);
            if (size == 0) break;
            pos += (int) size;
        }
        return names;
    }

    /** 오디오 패킷을 디코딩하지 않고 그대로 해시한다. 같으면 소리가 한 비트도 바뀌지 않았다. */
    private static String packetHash(Path file) throws IOException {
        Process p = new ProcessBuilder("ffmpeg", "-v", "error", "-i", file.toString(), "-map", "0:a:0", "-c", "copy", "-f", "md5", "-")
                .redirectErrorStream(true).start();
        String out = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8).trim();
        try {
            assertThat(p.waitFor()).as(out).isZero();
        } catch (InterruptedException e) {
            throw new IOException(e);
        }
        return out;
    }

    @Test
    void m4a는_다시_인코딩하지_않고_moov만_앞으로_옮긴다() throws Exception {
        Path in = m4aWithMoovAtEnd("late.m4a", 3);
        List<String> before = topLevelBoxes(Files.readAllBytes(in));
        assertThat(before.indexOf("moov")).as(before.toString()).isGreaterThan(before.indexOf("mdat"));

        Path out = dir.resolve("fast.m4a");
        audio.faststartM4a(in, out);
        List<String> after = topLevelBoxes(Files.readAllBytes(out));
        assertThat(after.indexOf("moov")).as(after.toString()).isBetween(0, after.indexOf("mdat"));
        assertThat(packetHash(out)).isEqualTo(packetHash(in));

        Path again = dir.resolve("again.m4a");
        audio.faststartM4a(in, again);
        assertThat(Files.readAllBytes(again)).as("다시 돌려도 같은 파일").isEqualTo(Files.readAllBytes(out));
    }

    @Test
    void 올린_m4a는_처리_뒤_moov가_앞에_있는_파일로_재생된다() throws Exception {
        String login = mvc.perform(post("/api/auth/dev").contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"m4a\"}"))
                .andReturn().getResponse().getContentAsString();
        String token = group(login, "\"accessToken\":\"([^\"]+)\"");
        Path upload = m4aWithMoovAtEnd("up.m4a", 3);

        String body = mvc.perform(multipart("/api/tracks")
                        .file(new MockMultipartFile("meta", "", "application/json", "{\"title\":\"m4a\"}".getBytes(StandardCharsets.UTF_8)))
                        .file(new MockMultipartFile("audio", "song.m4a", "audio/mp4", Files.readAllBytes(upload)))
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        Long id = Long.valueOf(group(body, "\"id\":(\\d+)"));
        String sourceKey = tracks.findById(id).orElseThrow().getAudioKey();

        processor.process(id);

        Track done = tracks.findById(id).orElseThrow();
        assertThat(done.getStatus()).isEqualTo(TrackStatus.READY);
        assertThat(done.getAudioKey()).isEqualTo("tracks/audio/derived/" + id + ".m4a").isNotEqualTo(sourceKey);
        byte[] served = mvc.perform(get("/api/tracks/" + id + "/audio"))
                .andExpect(status().isOk()).andExpect(content().contentType("audio/mp4"))
                .andReturn().getResponse().getContentAsByteArray();
        List<String> boxes = topLevelBoxes(served);
        assertThat(boxes.indexOf("moov")).as(boxes.toString()).isBetween(0, boxes.indexOf("mdat"));
        assertThat(packetHash(write("served-fast.m4a", served))).isEqualTo(packetHash(upload));
    }

    private static String group(String text, String regex) {
        Matcher m = Pattern.compile(regex).matcher(text);
        assertThat(m.find()).as(regex + " in " + text).isTrue();
        return m.group(1);
    }
}
