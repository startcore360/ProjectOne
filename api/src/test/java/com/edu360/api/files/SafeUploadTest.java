package com.edu360.api.files;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;

import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;

/** Files that are used at once: only a clear "clean" is good enough, and a picture is drawn again. */
public class SafeUploadTest {
    /** Red on the left half, blue on the right half. */
    public static byte[] jpeg(int width, int height) {
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        for (int x = 0; x < width; x++) for (int y = 0; y < height; y++) image.setRGB(x, y, x < width / 2 ? 0xFF0000 : 0x0000FF);
        try (ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            ImageIO.write(image, "jpg", output);
            return output.toByteArray();
        } catch (java.io.IOException ex) {
            throw new java.io.UncheckedIOException(ex);
        }
    }

    /** The same picture with phone data in it: how it was held, and a place name. */
    private static byte[] withPhoneData(byte[] jpeg, int orientation) {
        byte[] place = "GPS 12.9716N 77.5946E".getBytes(StandardCharsets.US_ASCII);
        ByteArrayOutputStream data = new ByteArrayOutputStream();
        data.writeBytes(new byte[] {'E', 'x', 'i', 'f', 0, 0, 'M', 'M', 0, 42, 0, 0, 0, 8, 0, 1, 1, 0x12, 0, 3, 0, 0, 0, 1, 0, (byte) orientation, 0, 0, 0, 0, 0, 0});
        data.writeBytes(place);
        ByteArrayOutputStream result = new ByteArrayOutputStream();
        result.writeBytes(new byte[] {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE1, 0, (byte) (data.size() + 2)});
        result.writeBytes(data.toByteArray());
        result.write(jpeg, 2, jpeg.length - 2);
        return result.toByteArray();
    }

    private static SafeUpload with(FileScanner scanner) { return new SafeUpload(scanner); }
    private static final SafeUpload CLEAN = with(content -> FileScanner.ScanResult.CLEAN);

    @Test
    void removesPhoneDataAndTurnsThePhotoUpright() throws Exception {
        SafeUpload.Picture picture = CLEAN.picture(withPhoneData(jpeg(80, 40), 6), 1_000_000, 1200);
        assertThat(new String(picture.bytes(), StandardCharsets.ISO_8859_1)).doesNotContain("GPS").doesNotContain("Exif");
        assertThat(picture.width()).isEqualTo(40);
        assertThat(picture.height()).isEqualTo(80);
        BufferedImage turned = ImageIO.read(new ByteArrayInputStream(picture.bytes()));
        // Held to the right: what was on the left is now on top.
        assertThat(turned.getRGB(20, 10) >> 16 & 255).isGreaterThan(200);
        assertThat(turned.getRGB(20, 70) & 255).isGreaterThan(200);
    }

    @Test
    void makesBigPicturesSmaller() {
        SafeUpload.Picture picture = CLEAN.picture(jpeg(2400, 1200), 5_000_000, 1200);
        assertThat(picture.width()).isEqualTo(1200);
        assertThat(picture.height()).isEqualTo(600);
    }

    @Test
    void refusesWhatIsNotAPicture() {
        byte[] program = {'M', 'Z', (byte) 0x90, 0, 3, 0, 0, 0};
        assertThatThrownBy(() -> CLEAN.picture(program, 1000, 1200)).hasMessageContaining("not a picture");
        byte[] cut = java.util.Arrays.copyOf(jpeg(80, 40), 100);
        assertThatThrownBy(() -> CLEAN.picture(cut, 1000, 1200)).hasMessageContaining("not a picture");
        assertThatThrownBy(() -> CLEAN.picture(jpeg(80, 40), 10, 1200)).hasMessageContaining("too big");
    }

    @Test
    void refusesUnlessTheScannerSaysClean() {
        byte[] picture = jpeg(80, 40);
        assertThatThrownBy(() -> with(content -> FileScanner.ScanResult.INFECTED).picture(picture, 100_000, 1200)).hasMessageContaining("not safe");
        assertThatThrownBy(() -> with(content -> FileScanner.ScanResult.PENDING).picture(picture, 100_000, 1200)).hasMessageContaining("not available");
        assertThatThrownBy(() -> with(content -> { throw new IllegalStateException("down"); }).picture(picture, 100_000, 1200)).hasMessageContaining("not available");
    }

    @Test
    void readsHowThePhoneWasHeldWithoutFailingOnDamagedData() {
        assertThat(SafeUpload.orientation(withPhoneData(jpeg(8, 8), 8))).isEqualTo(8);
        assertThat(SafeUpload.orientation(jpeg(8, 8))).isEqualTo(1);
        byte[] damaged = withPhoneData(jpeg(8, 8), 6);
        for (int length = 2; length < 60; length++) SafeUpload.orientation(java.util.Arrays.copyOf(damaged, length));
    }
}
