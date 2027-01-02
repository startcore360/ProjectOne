package com.edu360.api.document.design;

import java.awt.geom.AffineTransform;
import java.awt.geom.Line2D;
import java.awt.geom.Rectangle2D;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import org.apache.pdfbox.pdmodel.PDDocument;

/**
 * A plain A4 paper (a receipt, a letter) written with the fonts packed with the server.
 *
 * <p>WHY: the built-in PDF fonts have no rupee sign and no Kannada or Hindi letters. The text is drawn as outlines, the
 * same way as certificates, so it looks the same on every screen and printer. All sizes are in millimetres.
 */
public final class TextSheet {
    public enum Align { LEFT, RIGHT }
    public enum Weight { NORMAL, MEDIUM, BOLD }

    private static final double WIDTH = 210, HEIGHT = 297;
    private final List<List<Consumer<Surface>>> pages = new ArrayList<>();

    public TextSheet() { newPage(); }

    public void newPage() { pages.add(new ArrayList<>()); }

    /** Writes the text, on more lines when it is longer than the width, and returns the height it used. */
    public double text(double x, double y, double width, String value, double points, Weight weight, String colour, Align align) {
        String words = value == null ? "" : value.replaceAll("\\p{Cntrl}", " ");
        DesignText.Block block = DesignText.layout(words, new DesignText.Style("MODERN", weight.name(), points, 0), width, HEIGHT, 1.35);
        double base = y + (block.lineHeight() - block.ascent() - block.descent()) / 2 + block.ascent();
        List<DesignText.Line> lines = block.lines();
        for (int i = 0; i < lines.size(); i++) {
            DesignText.Line line = lines.get(i);
            AffineTransform at = AffineTransform.getTranslateInstance(
                    align == Align.RIGHT ? x + width - line.width() : x, base + i * block.lineHeight());
            pages.getLast().add(surface -> surface.fill(at.createTransformedShape(line.outline()), Surface.Paint.of(colour), 1));
        }
        return block.height();
    }

    public void rule(double x, double y, double width, String colour) {
        pages.getLast().add(surface -> surface.stroke(new Line2D.Double(x, y, x + width, y), colour, 0.25, 1));
    }

    public void band(double x, double y, double width, double height, String colour) {
        pages.getLast().add(surface -> surface.fill(new Rectangle2D.Double(x, y, width, height), Surface.Paint.of(colour), 1));
    }

    public byte[] toPdf(String title) {
        try (PDDocument document = new PDDocument(); ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            document.getDocumentInformation().setTitle(title);
            for (List<Consumer<Surface>> page : pages) {
                try (PdfSurface surface = new PdfSurface(document, WIDTH, HEIGHT, new PdfSurface.Shared())) {
                    page.forEach(item -> item.accept(surface));
                }
            }
            document.save(output);
            return output.toByteArray();
        } catch (IOException ex) {
            throw new IllegalStateException("Could not create the PDF.", ex);
        }
    }
}
