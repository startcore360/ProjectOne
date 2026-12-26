package com.edu360.api.document.design;

import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.Iterator;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;

/** A picture ready to be placed on a page: PNG or JPEG bytes and its size in pixels. */
public record DesignImage(byte[] bytes, String contentType, int width, int height) {
    /** A4 at 300 dots per inch: enough for the largest page we print. */
    static final int MAX_SIDE = 3508;
    /** A small file can unpack to a huge picture; anything above this is refused before it is unpacked. */
    private static final long MAX_PIXELS = 60_000_000L;

    /** Reads a PNG or JPEG; big pictures are made smaller so a batch of cards stays small. Null when unreadable. */
    public static DesignImage read(byte[] source, int maxSide) {
        if (source == null || source.length == 0) return null;
        try (ImageInputStream input = ImageIO.createImageInputStream(new ByteArrayInputStream(source))) {
            Iterator<ImageReader> readers = ImageIO.getImageReaders(input);
            if (!readers.hasNext()) return null;
            ImageReader reader = readers.next();
            try {
                reader.setInput(input, true, true);
                String format = reader.getFormatName().toLowerCase(java.util.Locale.ROOT);
                if (!format.equals("png") && !format.equals("jpeg") && !format.equals("jpg")) return null;
                int width = reader.getWidth(0), height = reader.getHeight(0);
                if ((long) width * height > MAX_PIXELS) return null;
                boolean png = format.equals("png");
                String type = png ? "image/png" : "image/jpeg";
                if (Math.max(width, height) <= maxSide) {
                    // Unpack once, so a damaged file becomes "no picture" here instead of failing the whole batch.
                    if (reader.read(0) == null) return null;
                    return new DesignImage(source, type, width, height);
                }
                double scale = (double) maxSide / Math.max(width, height);
                int w = Math.max(1, (int) Math.round(width * scale)), h = Math.max(1, (int) Math.round(height * scale));
                BufferedImage small = resize(reader.read(0), w, h, png);
                ByteArrayOutputStream output = new ByteArrayOutputStream();
                ImageIO.write(small, png ? "png" : "jpg", output);
                return new DesignImage(output.toByteArray(), type, w, h);
            } finally {
                reader.dispose();
            }
        } catch (Exception unreadable) {
            return null;
        }
    }

    /** Halves the picture step by step: one big jump would leave jagged edges on faces and signatures. */
    private static BufferedImage resize(BufferedImage picture, int w, int h, boolean png) {
        BufferedImage now = picture;
        do {
            int nextW = Math.max(w, now.getWidth() / 2), nextH = Math.max(h, now.getHeight() / 2);
            BufferedImage next = new BufferedImage(nextW, nextH, png ? BufferedImage.TYPE_INT_ARGB : BufferedImage.TYPE_INT_RGB);
            Graphics2D graphics = next.createGraphics();
            graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            graphics.drawImage(now, 0, 0, nextW, nextH, null);
            graphics.dispose();
            now = next;
        } while (now.getWidth() > w || now.getHeight() > h);
        return now;
    }
}
