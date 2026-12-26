package com.edu360.api.files;

import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.Iterator;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageInputStream;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import com.edu360.api.exception.ApiException;
import com.edu360.api.exception.BusinessRuleViolationException;

/**
 * The safety check for files that are used at once (photos, logos, design pictures, files checked for a template).
 *
 * WHAT: a virus scan where only a clear "clean" is good enough, and a picture that is drawn again.
 * WHY: a picture is shown or printed right away, so there is no time to wait for a later scan. No answer from the
 * scanner therefore means "not used". Drawing the picture again leaves behind everything that is not picture: hidden
 * programs, and private data such as the place where a phone photo was taken.
 */
@Component
public class SafeUpload {
    public static final String UNSAFE = "FILE_INFECTED";
    public static final String NOT_CHECKED = "FILE_CHECK_UNAVAILABLE";
    /** A small file can unpack to a huge picture; anything above this is refused before it is unpacked. */
    private static final long MAX_PIXELS = 40_000_000L;

    public record Picture(byte[] bytes, String contentType, int width, int height) { }

    private final FileScanner scanner;

    public SafeUpload(FileScanner scanner) { this.scanner = scanner; }

    /** Returns only when the scanner says the file is clean. */
    public void requireClean(byte[] content) {
        FileScanner.ScanResult result;
        try {
            result = scanner.scan(content);
        } catch (RuntimeException unavailable) {
            result = FileScanner.ScanResult.PENDING;
        }
        if (result == FileScanner.ScanResult.INFECTED) {
            throw new BusinessRuleViolationException(UNSAFE, "This file is not safe, so it was not used. Do not upload it again.");
        }
        if (result != FileScanner.ScanResult.CLEAN) {
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, NOT_CHECKED,
                    "The safety check is not available now, so the file was not used. Try again in a few minutes.");
        }
    }

    /** A clean PNG or JPG, turned the right way up, at most maxSide dots on its longer side, and drawn again. */
    public Picture picture(byte[] content, long maxBytes, int maxSide) {
        if (content == null || content.length == 0) throw wrongPicture();
        if (content.length > maxBytes) {
            throw new BusinessRuleViolationException("PAYLOAD_TOO_LARGE",
                    "This picture is too big. Use one of up to " + maxBytes / (1024 * 1024) + " MB.");
        }
        requireClean(content);
        return redraw(content, maxSide);
    }

    static Picture redraw(byte[] content, int maxSide) {
        try (ImageInputStream input = ImageIO.createImageInputStream(new ByteArrayInputStream(content))) {
            Iterator<ImageReader> readers = ImageIO.getImageReaders(input);
            if (!readers.hasNext()) throw wrongPicture();
            ImageReader reader = readers.next();
            try {
                reader.setInput(input, true, true);
                boolean png = reader.getFormatName().equalsIgnoreCase("png");
                if (!png && !reader.getFormatName().equalsIgnoreCase("jpeg")) throw wrongPicture();
                int width = reader.getWidth(0), height = reader.getHeight(0);
                if ((long) width * height > MAX_PIXELS) {
                    throw new BusinessRuleViolationException("PAYLOAD_TOO_LARGE", "This picture has too many dots. Make it smaller and try again.");
                }
                BufferedImage source = reader.read(0);
                int turn = png ? 1 : orientation(content);
                boolean sideways = turn >= 5;
                double scale = Math.min(1, (double) maxSide / Math.max(width, height));
                int w = Math.max(1, (int) Math.round(width * scale)), h = Math.max(1, (int) Math.round(height * scale));
                boolean clear = png && source.getColorModel().hasAlpha();
                BufferedImage result = new BufferedImage(sideways ? h : w, sideways ? w : h,
                        clear ? BufferedImage.TYPE_INT_ARGB : BufferedImage.TYPE_INT_RGB);
                Graphics2D pen = result.createGraphics();
                pen.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
                pen.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
                AffineTransform place = upright(turn, w, h);
                place.scale((double) w / width, (double) h / height);
                pen.drawImage(source, place, null);
                pen.dispose();
                return new Picture(write(result, png), png ? "image/png" : "image/jpeg", result.getWidth(), result.getHeight());
            } finally {
                reader.dispose();
            }
        } catch (BusinessRuleViolationException known) {
            throw known;
        } catch (Exception damaged) {
            throw wrongPicture();
        }
    }

    private static BusinessRuleViolationException wrongPicture() {
        return new BusinessRuleViolationException("FILE_TYPE_NOT_ALLOWED",
                "This is not a picture we can read. Use a JPG or PNG picture.");
    }

    private static byte[] write(BufferedImage picture, boolean png) throws java.io.IOException {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        if (png) {
            ImageIO.write(picture, "png", output);
            return output.toByteArray();
        }
        ImageWriter writer = ImageIO.getImageWritersByFormatName("jpeg").next();
        try (var target = ImageIO.createImageOutputStream(output)) {
            ImageWriteParam quality = writer.getDefaultWriteParam();
            quality.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
            quality.setCompressionQuality(0.9f);
            writer.setOutput(target);
            writer.write(null, new IIOImage(picture, null, null), quality);
        } finally {
            writer.dispose();
        }
        return output.toByteArray();
    }

    /** Places a w x h picture upright; the eight ways are those of the EXIF standard. */
    private static AffineTransform upright(int turn, int w, int h) {
        return switch (turn) {
            case 2 -> new AffineTransform(-1, 0, 0, 1, w, 0);
            case 3 -> new AffineTransform(-1, 0, 0, -1, w, h);
            case 4 -> new AffineTransform(1, 0, 0, -1, 0, h);
            case 5 -> new AffineTransform(0, 1, 1, 0, 0, 0);
            case 6 -> new AffineTransform(0, 1, -1, 0, h, 0);
            case 7 -> new AffineTransform(0, -1, -1, 0, h, w);
            case 8 -> new AffineTransform(0, -1, 1, 0, 0, w);
            default -> new AffineTransform();
        };
    }

    /** How the phone was held (EXIF tag 0x0112). 1 is upright, also when the photo does not say. */
    static int orientation(byte[] jpeg) {
        int at = 2;
        while (at + 4 <= jpeg.length && (jpeg[at] & 255) == 0xFF) {
            int marker = jpeg[at + 1] & 255, length = number(jpeg, at + 2, 2, false);
            if (marker == 0xDA || length < 2) return 1;
            int data = at + 4, end = Math.min(jpeg.length, at + 2 + length);
            if (marker == 0xE1 && data + 14 <= end && jpeg[data] == 'E' && jpeg[data + 1] == 'x' && jpeg[data + 2] == 'i' && jpeg[data + 3] == 'f') {
                int tiff = data + 6;
                boolean little = jpeg[tiff] == 'I';
                long list = tiff + (number(jpeg, tiff + 4, 4, little) & 0xFFFFFFFFL);
                if (list + 2 > end) return 1;
                int count = number(jpeg, (int) list, 2, little);
                for (int i = 0; i < count; i++) {
                    long entry = list + 2 + 12L * i;
                    if (entry + 12 > end) return 1;
                    if (number(jpeg, (int) entry, 2, little) == 0x0112) {
                        int value = number(jpeg, (int) entry + 8, 2, little);
                        return value >= 1 && value <= 8 ? value : 1;
                    }
                }
                return 1;
            }
            at += 2 + length;
        }
        return 1;
    }

    private static int number(byte[] bytes, int at, int size, boolean little) {
        int value = 0;
        for (int i = 0; i < size; i++) value = value << 8 | bytes[little ? at + size - 1 - i : at + i] & 255;
        return value;
    }
}
