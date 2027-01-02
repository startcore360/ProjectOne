package com.edu360.api.document.design;

import java.awt.Font;
import java.awt.Shape;
import java.awt.font.FontRenderContext;
import java.awt.font.GlyphVector;
import java.awt.font.LineMetrics;
import java.awt.geom.AffineTransform;
import java.awt.geom.Path2D;
import java.awt.geom.Point2D;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Turns text into outlines, using the fonts packed with the server.
 *
 * <p>WHY outlines: PDFBox cannot join Kannada or Hindi letters, and a browser may not have the font of the design.
 * The Java text engine joins the letters correctly, and an outline looks the same on every screen and printer.
 */
final class DesignText {
    /** Font size used for measuring; the result is scaled to the wanted size. */
    private static final float UNIT = 100f;
    private static final double MM_PER_POINT = 25.4 / 72;
    private static final FontRenderContext CONTEXT = new FontRenderContext(null, true, true);
    private static final Map<String, Font> LOADED = new ConcurrentHashMap<>();

    /** Name in the saved design to the font file name. */
    static final Map<String, String> FAMILIES = Map.of("MODERN", "manrope", "CLEAN", "dm-sans", "CLASSIC", "lora",
            "ELEGANT", "playfair-display", "SCRIPT", "great-vibes");

    record Style(String family, String weight, double size, double letterSpacing) {
        Style withSize(double value) { return new Style(family, weight, value, letterSpacing); }
    }
    record Line(Shape outline, double width) { }
    /** top/bottom: distance of the letters above and below the base line, in mm. */
    record Block(List<Line> lines, double size, double lineHeight, double ascent, double descent) {
        double height() { return lines.size() * lineHeight; }
    }

    private DesignText() { }

    /**
     * Breaks the text into lines and, when it does not fit the box, makes the letters smaller (down to 45%).
     * If it still does not fit, the last line ends with "…" so text never runs over another item.
     */
    static Block layout(String text, Style style, double width, double height, double spacing) {
        double size = style.size();
        double smallest = Math.max(2.5, size * 0.45);
        while (true) {
            Style current = style.withSize(size);
            List<String> lines = wrap(text, current, width);
            double lineHeight = size * MM_PER_POINT * spacing;
            // One line may use the whole box height even when the line spacing is a little larger than the box.
            boolean fits = lines.size() * lineHeight <= height + 0.01
                    || (lines.size() == 1 && size * MM_PER_POINT <= height + 0.01);
            boolean broken = lines.stream().anyMatch(line -> measure(line, current) > width + 0.01)
                    || splitsAWord(text, lines);
            if ((fits && !broken) || size <= smallest) {
                if (!fits) lines = cut(lines, Math.max(1, (int) Math.floor((height + 0.01) / lineHeight)), current, width);
                LineMetrics metrics = font(current.family(), "latin", current.weight()).deriveFont(UNIT)
                        .getLineMetrics("Hg", CONTEXT);
                double scale = size * MM_PER_POINT / UNIT;
                List<Line> drawn = lines.stream().map(line -> shape(line, current)).toList();
                return new Block(drawn, size, lineHeight, metrics.getAscent() * scale, metrics.getDescent() * scale);
            }
            size = Math.max(smallest, size * 0.95);
        }
    }

    static double measure(String line, Style style) { return shape(line, style).width(); }

    private static boolean splitsAWord(String text, List<String> lines) {
        return !String.join("", lines).replaceAll("\\s+", "").equals(text.replaceAll("\\s+", ""))
                || lines.size() > 1 && !words(String.join(" ", lines)).equals(words(text));
    }

    private static List<String> words(String text) {
        return List.of(text.trim().split("\\s+"));
    }

    private static List<String> cut(List<String> lines, int allowed, Style style, double width) {
        if (lines.size() <= allowed) return lines;
        List<String> kept = new ArrayList<>(lines.subList(0, allowed));
        String last = kept.getLast();
        while (!last.isEmpty() && measure(last + "…", style) > width) {
            last = last.substring(0, last.offsetByCodePoints(last.length(), -1));
        }
        kept.set(allowed - 1, last.stripTrailing() + "…");
        return kept;
    }

    private static List<String> wrap(String text, Style style, double width) {
        List<String> lines = new ArrayList<>();
        for (String paragraph : text.split("\n", -1)) {
            String line = "";
            for (String word : paragraph.trim().split("\\s+")) {
                String joined = line.isEmpty() ? word : line + " " + word;
                if (measure(joined, style) <= width) { line = joined; continue; }
                if (!line.isEmpty()) lines.add(line);
                line = word;
                while (measure(line, style) > width && line.codePointCount(0, line.length()) > 1) {
                    int end = line.length();
                    while (end > 1 && measure(line.substring(0, end), style) > width) {
                        end = line.offsetByCodePoints(end, -1);
                    }
                    end = Math.max(end, line.offsetByCodePoints(0, 1));
                    if (end >= line.length()) break;
                    lines.add(line.substring(0, end));
                    line = line.substring(end);
                }
            }
            lines.add(line);
        }
        return lines;
    }

    /** The outline of one line, starting at (0,0) on the base line. */
    private static Line shape(String line, Style style) {
        double scale = style.size() * MM_PER_POINT / UNIT;
        Path2D.Double outline = new Path2D.Double(Path2D.WIND_NON_ZERO);
        double pen = 0;
        double extra = style.letterSpacing() * MM_PER_POINT / scale;
        for (Run run : runs(line, style)) {
            char[] letters = run.text().toCharArray();
            GlyphVector glyphs = run.font().layoutGlyphVector(CONTEXT, letters, 0, letters.length, Font.LAYOUT_LEFT_TO_RIGHT);
            int count = glyphs.getNumGlyphs();
            if (extra != 0 && run.simple()) {
                for (int i = 0; i <= count; i++) {
                    Point2D at = glyphs.getGlyphPosition(i);
                    glyphs.setGlyphPosition(i, new Point2D.Double(at.getX() + extra * i, at.getY()));
                }
            }
            outline.append(glyphs.getOutline((float) pen, 0), false);
            pen += glyphs.getGlyphPosition(count).getX();
        }
        return new Line(outline.createTransformedShape(AffineTransform.getScaleInstance(scale, scale)),
                Math.max(0, pen - (line.isEmpty() ? 0 : extra)) * scale);
    }

    /** simple: letters that stand alone, so space may be added between them (not true for Indian scripts). */
    private record Run(String text, Font font, boolean simple) { }

    private static List<Run> runs(String line, Style style) {
        List<Run> runs = new ArrayList<>();
        StringBuilder text = new StringBuilder();
        Font current = null;
        for (int i = 0; i < line.length(); ) {
            int letter = line.codePointAt(i);
            i += Character.charCount(letter);
            boolean joins = letter == 0x200C || letter == 0x200D;
            Font next = current != null && (joins || current.canDisplay(letter) && !Character.isLetter(letter))
                    ? current : fontFor(letter, style);
            if (current != null && next != current) {
                runs.add(run(text.toString(), current));
                text.setLength(0);
            }
            current = next;
            text.appendCodePoint(letter);
        }
        if (current != null) runs.add(run(text.toString(), current));
        return runs;
    }

    private static Run run(String text, Font font) {
        boolean simple = text.codePoints().allMatch(letter -> letter < 0x0300);
        return new Run(text, font, simple);
    }

    private static Font fontFor(int letter, Style style) {
        for (String script : List.of("latin", "latin-ext", "kannada", "devanagari")) {
            Font font = font(style.family(), script, style.weight());
            if (font.canDisplay(letter)) return font;
        }
        // Other scripts (Tamil, Telugu...) use whatever font the server itself has.
        return LOADED.computeIfAbsent("system-" + style.weight(), key -> new Font(Font.SANS_SERIF,
                "NORMAL".equals(style.weight()) ? Font.PLAIN : Font.BOLD, (int) UNIT));
    }

    private static Font font(String family, String script, String weight) {
        String name = switch (script) {
            case "kannada" -> "noto-sans-kannada";
            case "devanagari" -> "noto-sans-devanagari";
            default -> FAMILIES.getOrDefault(family, "manrope");
        };
        int number = switch (name) {
            case "great-vibes" -> 400;
            case "lora" -> "NORMAL".equals(weight) ? 400 : "MEDIUM".equals(weight) ? 600 : 700;
            default -> "NORMAL".equals(weight) ? 400 : "MEDIUM".equals(weight) ? 600 : 800;
        };
        return LOADED.computeIfAbsent(name + "-" + script + "-" + number, key -> {
            try (InputStream file = DesignText.class.getResourceAsStream("/document-fonts/" + key + ".ttf")) {
                if (file == null) throw new IllegalStateException("Missing document font " + key);
                return Font.createFont(Font.TRUETYPE_FONT, file).deriveFont(UNIT);
            } catch (java.io.IOException | java.awt.FontFormatException ex) {
                throw new IllegalStateException("Could not read document font " + key, ex);
            }
        });
    }
}
