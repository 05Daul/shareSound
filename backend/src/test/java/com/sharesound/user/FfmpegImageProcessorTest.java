package com.sharesound.user;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.sharesound.media.ImageProcessor;
import com.sharesound.media.ImageProcessor.Kind;
import com.sharesound.media.InvalidMediaException;
import com.sharesound.track.UploadFormat;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

/** 실제 ffmpeg로 프로필 사진 처리를 시험한다. ffmpeg가 없으면 건너뛴다. 입력 이미지는 ffmpeg로 만든다. */
@SpringBootTest
class FfmpegImageProcessorTest {
    @Autowired ImageProcessor images;
    @TempDir Path dir;

    @BeforeAll
    static void requireFfmpeg() {
        assumeTrue(run("ffmpeg", "-version").exit == 0 && run("ffprobe", "-version").exit == 0, "ffmpeg가 없어 건너뜁니다.");
    }

    record Result(int exit, byte[] out) {
        String text() { return new String(out, StandardCharsets.UTF_8); }
    }

    private static Result run(String... cmd) {
        try {
            Process p = new ProcessBuilder(cmd).redirectErrorStream(true).start();
            ByteArrayOutputStream buf = new ByteArrayOutputStream();
            p.getInputStream().transferTo(buf);
            return new Result(p.waitFor(), buf.toByteArray());
        } catch (IOException | InterruptedException e) {
            return new Result(-1, e.toString().getBytes(StandardCharsets.UTF_8));
        }
    }

    /** 왼쪽 절반 빨강, 오른쪽 절반 파랑인 (2*half)x(half) 이미지. 확장자로 형식이 정해진다. */
    private Path redBlue(String name, int half) {
        Path out = dir.resolve(name);
        Result r = run("ffmpeg", "-v", "error", "-y", "-f", "lavfi", "-i", "color=c=red:s=" + half + "x" + half + ":d=1",
                "-f", "lavfi", "-i", "color=c=blue:s=" + half + "x" + half + ":d=1", "-filter_complex", "hstack",
                "-frames:v", "1", out.toString());
        assertThat(r.exit).as(r.text()).isZero();
        return out;
    }

    private Path convert(Path in, UploadFormat format) {
        Path out = dir.resolve("out-" + in.getFileName() + ".jpg");
        images.render(in, format, out, Kind.AVATAR);
        return out;
    }

    private String probe(Path file, String key) {
        return run("ffprobe", "-v", "error", "-select_streams", "v:0", "-show_entries", "stream=" + key,
                "-of", "default=noprint_wrappers=1:nokey=1", file.toString()).text().trim();
    }

    /** 결과를 rgb로 풀어 (x, y) 픽셀의 {r,g,b}를 읽는다. */
    private int[] pixel(Path jpg, int x, int y) {
        int width = Integer.parseInt(probe(jpg, "width"));
        Result r = run("ffmpeg", "-v", "error", "-i", jpg.toString(), "-f", "rawvideo", "-pix_fmt", "rgb24", "-");
        assertThat(r.exit).isZero();
        int i = (y * width + x) * 3;
        return new int[]{r.out[i] & 0xFF, r.out[i + 1] & 0xFF, r.out[i + 2] & 0xFF};
    }

    private static boolean isRed(int[] p) { return p[0] > 180 && p[1] < 90 && p[2] < 90; }
    private static boolean isBlue(int[] p) { return p[2] > 180 && p[0] < 90 && p[1] < 90; }

    @Test
    void jpg_png는_256x256_JPEG가_된다() {
        for (String name : new String[]{"a.jpg", "a.png"}) {
            UploadFormat format = UploadFormat.fromKey(name).orElseThrow();
            Path out = convert(redBlue(name, 300), format);
            assertThat(probe(out, "codec_name")).as(name).isEqualTo("mjpeg");
            assertThat(probe(out, "width") + "x" + probe(out, "height")).as(name).isEqualTo("256x256");
        }
    }

    /** 이 환경의 ffmpeg에는 webp 인코더가 없어 만들 수 없으므로, 손으로 만든 1x1 무손실 webp(단색)를 쓴다. */
    private static final String TINY_WEBP = "UklGRhoAAABXRUJQVlA4TA0AAAAvAAAAEAcQERGIiP4HAA==";

    @Test
    void webp도_256x256_JPEG가_된다() throws IOException {
        Path in = dir.resolve("tiny.webp");
        Files.write(in, java.util.Base64.getDecoder().decode(TINY_WEBP));
        Path out = convert(in, UploadFormat.WEBP);
        assertThat(probe(out, "codec_name")).isEqualTo("mjpeg");
        assertThat(probe(out, "width") + "x" + probe(out, "height")).isEqualTo("256x256");
    }

    @Test
    void 가로_이미지는_가운데를_기준으로_정사각형으로_잘린다() {
        // 600x300에서 가운데 300x300을 자르면 빨강 왼쪽 절반, 파랑 오른쪽 절반이 남는다(경계가 가운데)
        Path out = convert(redBlue("wide.png", 300), UploadFormat.PNG);
        assertThat(isRed(pixel(out, 40, 128))).isTrue();
        assertThat(isBlue(pixel(out, 215, 128))).isTrue();
    }

    @Test
    void 세로_이미지도_가운데를_기준으로_잘린다() {
        Path in = dir.resolve("tall.png");
        Result r = run("ffmpeg", "-v", "error", "-y", "-f", "lavfi", "-i", "color=c=red:s=200x200:d=1",
                "-f", "lavfi", "-i", "color=c=blue:s=200x200:d=1", "-filter_complex", "vstack", "-frames:v", "1", in.toString());
        assertThat(r.exit).as(r.text()).isZero();
        Path out = convert(in, UploadFormat.PNG);
        assertThat(isRed(pixel(out, 128, 40))).isTrue();
        assertThat(isBlue(pixel(out, 128, 215))).isTrue();
    }

    @Test
    void 작은_이미지도_256으로_맞춘다() {
        Path out = convert(redBlue("small.png", 40), UploadFormat.PNG);
        assertThat(probe(out, "width") + "x" + probe(out, "height")).isEqualTo("256x256");
    }

    /** EXIF 방향(6, 시계 방향 90도) 한 항목만 든 최소 APP1 조각. JPEG 맨 앞(SOI 뒤)에 끼워 넣는다. */
    private static final byte[] EXIF_ORIENTATION_6 = {
            (byte) 0xFF, (byte) 0xE1, 0x00, 0x22, 'E', 'x', 'i', 'f', 0, 0,
            'I', 'I', 0x2A, 0, 8, 0, 0, 0,
            1, 0, 0x12, 0x01, 3, 0, 1, 0, 0, 0, 6, 0, 0, 0,
            0, 0, 0, 0};

    private Path withExif(Path jpg) throws IOException {
        byte[] src = Files.readAllBytes(jpg);
        byte[] out = new byte[src.length + EXIF_ORIENTATION_6.length];
        System.arraycopy(src, 0, out, 0, 2);
        System.arraycopy(EXIF_ORIENTATION_6, 0, out, 2, EXIF_ORIENTATION_6.length);
        System.arraycopy(src, 2, out, 2 + EXIF_ORIENTATION_6.length, src.length - 2);
        Path result = dir.resolve("exif.jpg");
        Files.write(result, out);
        return result;
    }

    private static boolean hasApp1(byte[] jpg) {
        for (int i = 2; i + 3 < jpg.length; ) {
            if ((jpg[i] & 0xFF) != 0xFF) return false;
            int marker = jpg[i + 1] & 0xFF;
            if (marker == 0xE1) return true;
            if (marker == 0xDA) return false; // 이미지 데이터 시작
            i += 2 + (((jpg[i + 2] & 0xFF) << 8) | (jpg[i + 3] & 0xFF));
        }
        return false;
    }

    @Test
    void EXIF_방향을_반영해_눕지_않게_하고_EXIF는_결과에_남지_않는다() throws Exception {
        Path source = withExif(redBlue("flat.jpg", 300));
        assertThat(hasApp1(Files.readAllBytes(source))).as("입력에는 EXIF가 있다").isTrue();

        Path out = convert(source, UploadFormat.JPG);

        // 방향 6이면 화면에서는 시계 방향으로 90도 돈 모습이다. 왼쪽 빨강이 위로, 오른쪽 파랑이 아래로 간다.
        assertThat(isRed(pixel(out, 128, 40))).as("위쪽이 빨강").isTrue();
        assertThat(isBlue(pixel(out, 128, 215))).as("아래쪽이 파랑").isTrue();
        assertThat(hasApp1(Files.readAllBytes(out))).as("결과에는 EXIF(GPS 포함)가 없다").isFalse();
    }

    @Test
    void 깨진_파일과_이미지가_아닌_파일은_거절한다() throws Exception {
        Path text = dir.resolve("fake.png");
        Files.writeString(text, "이건 이미지가 아닙니다");
        assertThatThrownBy(() -> images.render(text, UploadFormat.PNG, dir.resolve("o1.jpg"), Kind.AVATAR))
                .isInstanceOf(InvalidMediaException.class);

        Path truncated = dir.resolve("cut.png");
        byte[] good = Files.readAllBytes(redBlue("good.png", 100));
        Files.write(truncated, java.util.Arrays.copyOf(good, 20));
        assertThatThrownBy(() -> images.render(truncated, UploadFormat.PNG, dir.resolve("o2.jpg"), Kind.AVATAR))
                .isInstanceOf(InvalidMediaException.class);
    }

    @Test
    void 오디오나_영상_파일을_이미지_이름으로_올리면_거절한다() {
        Path wav = dir.resolve("sound.png");
        Result r = run("ffmpeg", "-v", "error", "-y", "-f", "lavfi", "-i", "sine=duration=1", "-f", "wav", wav.toString());
        assertThat(r.exit).as(r.text()).isZero();
        assertThatThrownBy(() -> images.render(wav, UploadFormat.PNG, dir.resolve("o3.jpg"), Kind.AVATAR))
                .isInstanceOf(InvalidMediaException.class);
    }

    @Test
    void 해상도가_4천만_화소를_넘으면_디코딩하기_전에_거절한다() {
        Path big = dir.resolve("big.png");
        Result r = run("ffmpeg", "-v", "error", "-y", "-f", "lavfi", "-i", "color=c=black:s=7000x6000:d=1",
                "-frames:v", "1", "-compression_level", "1", big.toString());
        assertThat(r.exit).as(r.text()).isZero();
        assertThatThrownBy(() -> images.render(big, UploadFormat.PNG, dir.resolve("o4.jpg"), Kind.AVATAR))
                .isInstanceOf(InvalidMediaException.class)
                .hasMessageContaining("해상도");
    }

    private Path cover(Path in, UploadFormat format) {
        Path out = dir.resolve("cover-" + in.getFileName() + ".jpg");
        images.render(in, format, out, Kind.COVER);
        return out;
    }

    private String size(Path file) {
        return probe(file, "width") + "x" + probe(file, "height");
    }

    @Test
    void 커버는_비율을_유지하고_긴_변을_1024로_줄인다() {
        assertThat(size(cover(redBlue("c1.png", 1000), UploadFormat.PNG))).as("2000x1000 가로").isEqualTo("1024x512");
        Path tall = dir.resolve("c2.png");
        Result r = run("ffmpeg", "-v", "error", "-y", "-f", "lavfi", "-i", "color=c=red:s=500x1500:d=1", "-frames:v", "1", tall.toString());
        assertThat(r.exit).as(r.text()).isZero();
        assertThat(size(cover(tall, UploadFormat.PNG))).as("500x1500 세로").isEqualTo("341x1024");
    }

    @Test
    void 작은_커버는_키우지_않는다() {
        assertThat(size(cover(redBlue("c3.png", 150), UploadFormat.PNG))).isEqualTo("300x150");
    }

    @Test
    void 커버도_EXIF가_사라지고_방향이_반영된다() throws Exception {
        Path source = withExif(redBlue("c4.jpg", 300)); // 600x300, 방향 6
        Path out = cover(source, UploadFormat.JPG);
        assertThat(size(out)).as("방향이 반영되어 세로가 된다").isEqualTo("300x600");
        assertThat(hasApp1(Files.readAllBytes(out))).as("EXIF 없음").isFalse();
    }

    /** 화면의 아바타 자리 색(web tokens.css의 --color-panel, #171b23). */
    private static final int[] BACKGROUND = {0x17, 0x1b, 0x23};
    /** 알파 127인 흰색을 배경색에 섞은 값. */
    private static final int[] HALF_WHITE = java.util.Arrays.stream(BACKGROUND).map(c -> c + (255 - c) * 127 / 255).toArray();

    private static void assertNear(int[] actual, int[] expected, String what) {
        for (int c = 0; c < 3; c++) {
            assertThat(actual[c]).as(what + " 채널 " + c + " 실제 " + java.util.Arrays.toString(actual))
                    .isBetween(expected[c] - 8, expected[c] + 8);
        }
    }

    @Test
    void 투명한_부분은_배경색에_합성되고_반투명은_섞인다() {
        // 왼쪽 절반은 완전 투명(숨은 색은 검정), 오른쪽 절반은 알파 127인 흰색
        Path in = dir.resolve("alpha.png");
        Result r = run("ffmpeg", "-v", "error", "-y", "-f", "lavfi", "-i", "color=c=black@0.0:s=150x300:d=1,format=rgba",
                "-f", "lavfi", "-i", "color=c=white@0.5:s=150x300:d=1,format=rgba", "-filter_complex", "hstack",
                "-frames:v", "1", in.toString());
        assertThat(r.exit).as(r.text()).isZero();

        Path avatar = convert(in, UploadFormat.PNG); // 256x256
        assertNear(pixel(avatar, 40, 128), BACKGROUND, "아바타 투명 부분");
        assertNear(pixel(avatar, 215, 128), HALF_WHITE, "아바타 반투명 부분");

        Path cover = cover(in, UploadFormat.PNG); // 300x300 그대로
        assertNear(pixel(cover, 40, 150), BACKGROUND, "커버 투명 부분");
        assertNear(pixel(cover, 260, 150), HALF_WHITE, "커버 반투명 부분");
    }

    /** 손으로 만든 16x16 무손실 webp. 왼쪽 절반은 완전 투명(숨은 색 검정), 오른쪽 절반은 알파 127인 흰색. */
    private static final String ALPHA_WEBP = "UklGRpwAAABXRUJQVlA4TJAAAAAvD8ADEDjA/wH+D/B/gL8AAAAA+P///wcAAAD4////BwAAAPj///8H"
            + "AAAA+P///wcAAAD4////BwAAAPj///8HAAAA+P///wcAAAD4////BwAAAPj///8HAAAA+P///wcAAAD4////BwAAAPj///8HAAAA+P///wcA"
            + "AAD4////BwAAAPj///8HAAAA+P///wc=";

    @Test
    void 알파가_있는_webp도_배경색에_합성된다() throws IOException {
        Path in = dir.resolve("alpha.webp");
        Files.write(in, java.util.Base64.getDecoder().decode(ALPHA_WEBP));

        Path out = convert(in, UploadFormat.WEBP);
        assertNear(pixel(out, 40, 128), BACKGROUND, "투명 부분");
        assertNear(pixel(out, 215, 128), HALF_WHITE, "반투명 부분");
    }

    @Test
    void 커버가_이미지가_아니면_거절한다() throws Exception {
        Path text = dir.resolve("c5.png");
        Files.writeString(text, "이미지가 아닙니다");
        assertThatThrownBy(() -> images.render(text, UploadFormat.PNG, dir.resolve("o5.jpg"), Kind.COVER))
                .isInstanceOf(InvalidMediaException.class);
    }
}
