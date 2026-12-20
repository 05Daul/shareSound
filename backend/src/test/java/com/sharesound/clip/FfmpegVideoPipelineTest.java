package com.sharesound.clip;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.sharesound.clip.processing.VideoInfo;
import com.sharesound.clip.processing.VideoProcessor;
import com.sharesound.media.InvalidMediaException;
import com.sharesound.track.UploadFormat;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

/** 실제 ffmpeg로 영상 변환을 시험한다. ffmpeg가 없으면 건너뛴다. 입력 영상은 ffmpeg로 만든다. */
@SpringBootTest
class FfmpegVideoPipelineTest {
    @Autowired VideoProcessor video;
    @TempDir Path dir;

    @BeforeAll
    static void requireFfmpeg() {
        assumeTrue(run("ffmpeg", "-version").exit == 0 && run("ffprobe", "-version").exit == 0, "ffmpeg가 없어 건너뜁니다.");
    }

    record Result(int exit, String out) {}

    private static Result run(String... cmd) {
        try {
            Process p = new ProcessBuilder(cmd).redirectErrorStream(true).start();
            String out = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
            return new Result(p.waitFor(), out);
        } catch (IOException | InterruptedException e) {
            return new Result(-1, e.toString());
        }
    }

    /** lavfi 입력으로 영상을 만든다. codecArgs로 코덱과 컨테이너를 정하고, audio가 false면 소리를 넣지 않는다. */
    private Path make(String name, String size, int fps, int seconds, boolean audio, String... codecArgs) {
        Path out = dir.resolve(name);
        List<String> cmd = new ArrayList<>(List.of("ffmpeg", "-v", "error", "-y",
                "-f", "lavfi", "-i", "testsrc2=size=" + size + ":rate=" + fps + ":duration=" + seconds));
        if (audio) cmd.addAll(List.of("-f", "lavfi", "-i", "sine=frequency=440:duration=" + seconds));
        cmd.addAll(List.of(codecArgs));
        cmd.add(out.toString());
        Result r = run(cmd.toArray(String[]::new));
        assertThat(r.exit).as(r.out).isZero();
        return out;
    }

    private static final String[] H264_AAC = {"-c:v", "libx264", "-preset", "ultrafast", "-pix_fmt", "yuv420p", "-c:a", "aac"};

    private Path h264(String name, String size, int fps, int seconds) {
        return make(name, size, fps, seconds, true, H264_AAC);
    }

    /** 변환 결과의 첫 영상 스트림 값을 읽는다. 키마다 "key=value" 형태. */
    private String field(Path file, String stream, String key) {
        Result r = run("ffprobe", "-v", "error", "-select_streams", stream, "-show_entries", "stream=" + key,
                "-of", "default=noprint_wrappers=1:nokey=1", file.toString());
        return r.out.trim();
    }

    private Path transcode(Path in, UploadFormat format) {
        VideoInfo info = video.probe(in, format);
        Path out = dir.resolve("out-" + in.getFileName().toString() + ".mp4");
        // 처리기는 입력을 in.<확장자> 이름으로 두므로 같은 이름으로 복사한다.
        Path named = dir.resolve("work-" + System.nanoTime()).resolve("in." + format.extension());
        try {
            Files.createDirectories(named.getParent());
            Files.copy(in, named);
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
        video.transcode(named, out, info);
        return out;
    }

    // ---- 변환 결과 ----
    @Test
    void 세로_1080p_H264는_720x1280_H264_AAC로_바뀐다() throws Exception {
        Path in = h264("a.mp4", "1080x1920", 30, 3);
        VideoInfo info = video.probe(in, UploadFormat.MP4);
        assertThat(info.width()).isEqualTo(1080);
        assertThat(info.height()).isEqualTo(1920);
        assertThat(info.durationSec()).isEqualTo(3);

        Path out = transcode(in, UploadFormat.MP4);

        assertThat(field(out, "v:0", "codec_name")).isEqualTo("h264");
        assertThat(field(out, "v:0", "width")).isEqualTo("720");
        assertThat(field(out, "v:0", "height")).isEqualTo("1280");
        assertThat(field(out, "v:0", "pix_fmt")).isEqualTo("yuv420p");
        assertThat(field(out, "a:0", "codec_name")).isEqualTo("aac");
        assertThat(Files.size(out)).isLessThan(Files.size(in));
    }

    @Test
    void faststart라서_moov가_mdat보다_앞에_있다() throws Exception {
        Path out = transcode(h264("f.mp4", "540x960", 30, 2), UploadFormat.MP4);
        String bytes = new String(Files.readAllBytes(out), StandardCharsets.ISO_8859_1);
        assertThat(bytes.indexOf("moov")).isPositive().isLessThan(bytes.indexOf("mdat"));
    }

    @Test
    void 아이폰처럼_HEVC_mov도_H264_mp4로_바뀐다() throws Exception {
        Path in = make("iphone.mov", "1080x1920", 30, 3, true,
                "-c:v", "libx265", "-preset", "ultrafast", "-pix_fmt", "yuv420p", "-tag:v", "hvc1", "-c:a", "aac");
        assertThat(video.probe(in, UploadFormat.MOV).videoCodec()).isEqualTo("hevc");

        Path out = transcode(in, UploadFormat.MOV);

        assertThat(field(out, "v:0", "codec_name")).isEqualTo("h264");
        assertThat(field(out, "v:0", "height")).isEqualTo("1280");
    }

    @Test
    void 웹_녹화처럼_VP9_Opus_webm도_바뀐다() throws Exception {
        Path in = make("web.webm", "720x1280", 30, 3, true,
                "-c:v", "libvpx-vp9", "-deadline", "realtime", "-cpu-used", "8", "-c:a", "libopus");
        assertThat(video.probe(in, UploadFormat.WEBM).videoCodec()).isEqualTo("vp9");

        Path out = transcode(in, UploadFormat.WEBM);

        assertThat(field(out, "v:0", "codec_name")).isEqualTo("h264");
        assertThat(field(out, "a:0", "codec_name")).isEqualTo("aac");
    }

    @Test
    void 가로_1080p는_가로_720p로_줄어든다() throws Exception {
        Path out = transcode(h264("land.mp4", "1920x1080", 30, 2), UploadFormat.MP4);
        assertThat(field(out, "v:0", "width")).isEqualTo("1280");
        assertThat(field(out, "v:0", "height")).isEqualTo("720");
    }

    @Test
    void 이미_작은_영상은_키우지_않는다() throws Exception {
        Path out = transcode(h264("small.mp4", "360x640", 30, 2), UploadFormat.MP4);
        assertThat(field(out, "v:0", "width")).isEqualTo("360");
        assertThat(field(out, "v:0", "height")).isEqualTo("640");
    }

    @Test
    void 홀수_크기도_짝수로_맞춘다() throws Exception {
        Path in = make("odd.mp4", "641x1137", 30, 2, true, "-c:v", "libx264", "-preset", "ultrafast", "-pix_fmt", "yuv420p10le", "-c:a", "aac");
        assumeTrue(in != null);
        Path out = transcode(in, UploadFormat.MP4);
        assertThat(Integer.parseInt(field(out, "v:0", "width")) % 2).isZero();
        assertThat(Integer.parseInt(field(out, "v:0", "height")) % 2).isZero();
        assertThat(field(out, "v:0", "pix_fmt")).isEqualTo("yuv420p"); // 10비트 입력도 8비트로 맞춘다
    }

    @Test
    void 프레임률이_30을_넘으면_30으로_낮추고_이하는_그대로_둔다() throws Exception {
        Path fast = transcode(h264("fps60.mp4", "360x640", 60, 2), UploadFormat.MP4);
        assertThat(field(fast, "v:0", "r_frame_rate")).isEqualTo("30/1");

        Path slow = transcode(h264("fps24.mp4", "360x640", 24, 2), UploadFormat.MP4);
        assertThat(field(slow, "v:0", "r_frame_rate")).isEqualTo("24/1");
    }

    @Test
    void 회전_메타데이터가_있으면_회전한_모양으로_변환한다() throws Exception {
        Path landscape = h264("flat.mp4", "640x360", 30, 2);
        Path rotated = dir.resolve("rot.mp4");
        assertThat(run("ffmpeg", "-v", "error", "-y", "-display_rotation", "90", "-i", landscape.toString(),
                "-c", "copy", rotated.toString()).exit).isZero();

        Path out = transcode(rotated, UploadFormat.MP4);

        assertThat(Integer.parseInt(field(out, "v:0", "width"))).isLessThan(Integer.parseInt(field(out, "v:0", "height")));
    }

    @Test
    void 세로_영상의_썸네일은_짧은_변_540의_JPEG다() throws Exception {
        Path out = transcode(h264("t.mp4", "1080x1920", 30, 3), UploadFormat.MP4);
        Path thumb = dir.resolve("thumb.jpg");
        video.thumbnail(out, thumb, 3);

        byte[] bytes = Files.readAllBytes(thumb);
        assertThat(bytes[0] & 0xFF).isEqualTo(0xFF);
        assertThat(bytes[1] & 0xFF).isEqualTo(0xD8);
        assertThat(field(thumb, "v:0", "width")).isEqualTo("540");
        assertThat(field(thumb, "v:0", "height")).isEqualTo("960");
        assertThat(bytes.length).isLessThan(100_000);
    }

    @Test
    void 가로_영상의_썸네일은_높이가_540이다() throws Exception {
        // 세로 포스터에 가운데를 잘라 채우므로 가로 영상은 높이가 포스터를 채운다.
        Path out = transcode(h264("wide.mp4", "1920x1080", 30, 3), UploadFormat.MP4);
        Path thumb = dir.resolve("wide.jpg");
        video.thumbnail(out, thumb, 3);
        assertThat(field(thumb, "v:0", "width")).isEqualTo("960");
        assertThat(field(thumb, "v:0", "height")).isEqualTo("540");
    }

    @Test
    void 아주_짧고_작은_영상의_썸네일은_키우지_않는다() throws Exception {
        Path out = transcode(h264("short.mp4", "360x640", 30, 1), UploadFormat.MP4);
        Path thumb = dir.resolve("short.jpg");
        video.thumbnail(out, thumb, 1);
        assertThat(field(thumb, "v:0", "width")).isEqualTo("360");
        assertThat(field(thumb, "v:0", "height")).isEqualTo("640");
    }

    // ---- 거절 규칙 ----
    @Test
    void 소리가_없는_영상은_거절한다() throws Exception {
        Path in = make("mute.mp4", "360x640", 30, 2, false, "-c:v", "libx264", "-preset", "ultrafast", "-pix_fmt", "yuv420p");
        assertThatThrownBy(() -> video.probe(in, UploadFormat.MP4))
                .isInstanceOf(InvalidMediaException.class).hasMessageContaining("소리");
    }

    @Test
    void 오디오만_든_파일을_mp4로_위장하면_거절한다() throws Exception {
        Path in = dir.resolve("audio.mp4");
        assertThat(run("ffmpeg", "-v", "error", "-y", "-f", "lavfi", "-i", "sine=duration=2", "-c:a", "aac", "-f", "mp4", in.toString()).exit).isZero();
        assertThatThrownBy(() -> video.probe(in, UploadFormat.MP4))
                .isInstanceOf(InvalidMediaException.class).hasMessageContaining("영상 스트림");
    }

    @Test
    void 텍스트를_영상으로_위장하면_거절한다() throws Exception {
        Path in = dir.resolve("fake.mp4");
        Files.writeString(in, "....ftyp this is not a video");
        assertThatThrownBy(() -> video.probe(in, UploadFormat.MP4)).isInstanceOf(InvalidMediaException.class);
    }

    @Test
    void 허용하지_않는_코덱은_거절한다() throws Exception {
        Path in = make("old.mp4", "320x240", 30, 2, true, "-c:v", "mpeg4", "-c:a", "aac");
        assertThatThrownBy(() -> video.probe(in, UploadFormat.MP4))
                .isInstanceOf(InvalidMediaException.class).hasMessageContaining("영상 코덱");
    }

    @Test
    void 네_K를_넘는_해상도는_거절한다() throws Exception {
        Path in = make("huge.mp4", "4096x2304", 1, 1, true, "-c:v", "libx264", "-preset", "ultrafast", "-pix_fmt", "yuv420p", "-c:a", "aac");
        assertThatThrownBy(() -> video.probe(in, UploadFormat.MP4))
                .isInstanceOf(InvalidMediaException.class).hasMessageContaining("4K");
    }

    @Test
    void 육십_초를_넘으면_거절하고_정확히_육십_초는_허용한다() throws Exception {
        Path tooLong = h264("long.mp4", "160x120", 5, 61);
        assertThatThrownBy(() -> video.probe(tooLong, UploadFormat.MP4))
                .isInstanceOf(InvalidMediaException.class).hasMessageContaining("60초");
        assertThat(video.probe(h264("limit.mp4", "160x120", 5, 60), UploadFormat.MP4).durationSec()).isEqualTo(60);
    }
}
