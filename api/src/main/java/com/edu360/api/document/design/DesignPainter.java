package com.edu360.api.document.design;

import java.awt.BasicStroke;
import java.awt.Shape;
import java.awt.geom.AffineTransform;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.awt.geom.Point2D;
import java.awt.geom.Rectangle2D;
import java.awt.geom.RoundRectangle2D;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.fasterxml.jackson.databind.JsonNode;
import com.google.zxing.BarcodeFormat;
import com.google.zxing.EncodeHintType;
import com.google.zxing.MultiFormatWriter;
import com.google.zxing.WriterException;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel;

/** Draws the items of a design. The only place that decides where things go; see {@link Surface}. */
final class DesignPainter {
    static final Pattern PLACEHOLDER = Pattern.compile("\\{\\{\\s*([A-Za-z]+)\\s*}}");
    private static final String GREY = "#94A3B8";
    /** The shield of the reference design, drawn in a 62 x 70 box. Used when the institution has no logo. */
    private static final double SHIELD_W = 62, SHIELD_H = 70;

    private final Surface surface;
    private final DesignData data;

    DesignPainter(Surface surface, DesignData data) {
        this.surface = surface;
        this.data = data;
    }

    void background(JsonNode side, double width, double height) {
        DesignElement page = new DesignElement(side);
        Shape shape = new Rectangle2D.Double(0, 0, width, height);
        surface.fill(shape, Surface.Paint.of(page.text("fill", "#FFFFFF")), 1);
        if (page.colours("gradient").size() > 1) {
            surface.fill(shape, paint(page, shape.getBounds2D()), 1);
        }
        DesignImage picture = data.images().get(page.text("fileId", ""));
        if (picture != null) place(picture, shape.getBounds2D(), shape, true, page.number("imageOpacity", 1));
    }

    void draw(DesignElement item) {
        if (!item.flag("visible", true)) return;
        double rotation = item.number("rotation", 0);
        if (rotation != 0) {
            surface.save(AffineTransform.getRotateInstance(Math.toRadians(rotation),
                    item.x() + item.w() / 2, item.y() + item.h() / 2));
        }
        switch (item.type()) {
            case "TEXT" -> text(item);
            case "DETAIL" -> detail(item);
            case "PHOTO" -> picture(item, data.photo(), "Photo");
            case "IMAGE" -> picture(item, data.images().get(item.text("fileId", "")), item.text("name", "Picture"));
            case "LOGO" -> logo(item);
            case "QR" -> qr(item);
            case "BARCODE" -> barcode(item);
            default -> shape(item);
        }
        if (rotation != 0) surface.restore();
    }

    /** Same text = same picture; null for items that differ on every document, so there is nothing to reuse. */
    String reuseKey(DesignElement item) {
        if (List.of("PHOTO", "QR", "BARCODE").contains(item.type())) return null;
        String own = fill(item.text("text", "")) + '|' + data.field(item.text("field", ""));
        // Only words that are the same for a whole school are worth keeping; a person's own name or code is not.
        for (String field : List.of("fullName", "profileCode", "cardNumber", "certificateNumber", "verificationUrl")) {
            if (item.text("text", "").contains("{{" + field) || field.equals(item.text("field", ""))) return null;
        }
        return item.json() + own;
    }

    /** Fills {{field}} places. */
    String fill(String text) {
        Matcher places = PLACEHOLDER.matcher(text);
        return places.replaceAll(place -> Matcher.quoteReplacement(data.field(place.group(1))));
    }

    /** True when the text has places to fill and every one of them is empty, so a lone label is not printed. */
    private boolean nothingToSay(String text) {
        Matcher places = PLACEHOLDER.matcher(text);
        boolean any = false;
        while (places.find()) {
            any = true;
            if (!data.field(places.group(1)).isBlank()) return false;
        }
        return any;
    }

    private void text(DesignElement item) {
        String source = item.text("text", "");
        if (item.flag("hideWhenEmpty", true) && nothingToSay(source)) return;
        box(item);
        String value = fill(source);
        double pad = item.number("padding", 0);
        write(item.flag("uppercase", false) ? value.toUpperCase(Locale.ROOT) : value, item, "",
                new Rectangle2D.Double(item.x() + pad, item.y() + pad, Math.max(1, item.w() - 2 * pad),
                        Math.max(1, item.h() - 2 * pad)), item.text("valign", "top"));
    }

    /** A small label with the value below it, e.g. CARD NUMBER / EDU-0001. */
    private void detail(DesignElement item) {
        String value = data.field(item.text("field", ""));
        if (value.isBlank() && item.flag("hideWhenEmpty", true)) return;
        box(item);
        double pad = item.number("padding", 0);
        double width = Math.max(1, item.w() - 2 * pad), height = Math.max(1, item.h() - 2 * pad);
        double labelHeight = item.text("label", "").isBlank() ? 0
                : Math.min(height / 2, item.number("labelSize", 4) * 25.4 / 72 * 1.25);
        if (labelHeight > 0) {
            write(item.text("label", ""), item, "label",
                    new Rectangle2D.Double(item.x() + pad, item.y() + pad, width, labelHeight), "top");
        }
        write(value.isBlank() ? "-" : value, item, "",
                new Rectangle2D.Double(item.x() + pad, item.y() + pad + labelHeight, width, height - labelHeight), "middle");
    }

    private void write(String value, DesignElement item, String part, Rectangle2D area, String valign) {
        if (value.isBlank()) return;
        boolean label = part.equals("label");
        DesignText.Style style = new DesignText.Style(item.text("font", "MODERN"),
                label ? item.text("labelWeight", "BOLD") : item.text("weight", "NORMAL"),
                label ? item.number("labelSize", 4) : item.number("size", 8),
                label ? item.number("labelSpacing", 0) : item.number("letterSpacing", 0));
        DesignText.Block block = DesignText.layout(value, style, area.getWidth(), area.getHeight(),
                item.number("lineHeight", 1.2));
        double y = switch (valign) {
            case "middle" -> area.getCenterY() - block.height() / 2;
            case "bottom" -> area.getMaxY() - block.height();
            default -> area.getY();
        };
        double baseline = (block.lineHeight() - block.ascent() - block.descent()) / 2 + block.ascent();
        String colour = label ? item.text("labelColor", "#475569") : item.text("color", "#0F172A");
        for (DesignText.Line line : block.lines()) {
            double x = switch (item.text("align", "left")) {
                case "center" -> area.getCenterX() - line.width() / 2;
                case "right" -> area.getMaxX() - line.width();
                default -> area.getX();
            };
            surface.fill(AffineTransform.getTranslateInstance(x, y + baseline).createTransformedShape(line.outline()),
                    Surface.Paint.of(colour), item.number("opacity", 1));
            y += block.lineHeight();
        }
    }

    private void shape(DesignElement item) {
        if ("LINE".equals(item.text("shape", ""))) {
            boolean across = item.w() >= item.h();
            Path2D line = new Path2D.Double();
            line.moveTo(across ? item.x() : item.x() + item.w() / 2, across ? item.y() + item.h() / 2 : item.y());
            line.lineTo(across ? item.x() + item.w() : item.x() + item.w() / 2,
                    across ? item.y() + item.h() / 2 : item.y() + item.h());
            surface.stroke(line, item.text("borderColor", "#0F172A"), Math.max(0.05, item.number("borderWidth", 0.3)),
                    item.number("opacity", 1));
            return;
        }
        box(item);
    }

    /** Shadow, fill and border behind any item. */
    private void box(DesignElement item) {
        Shape outline = outline(item, 0);
        double opacity = item.type().equals("TEXT") ? 1 : item.number("opacity", 1);
        if (item.flag("shadow", false)) shadow(item);
        if (!item.text("fill", "").isEmpty() || item.colours("gradient").size() > 1) {
            surface.fill(outline, paint(item, outline.getBounds2D()), opacity);
        }
        double border = item.number("borderWidth", 0);
        if (border > 0 && !item.text("borderColor", "").isEmpty()) {
            surface.stroke(outline(item, border / 2), item.text("borderColor", "#0F172A"), border, opacity);
            if (item.flag("doubleBorder", false)) {
                surface.stroke(outline(item, border * 2.5), item.text("borderColor", "#0F172A"), border / 2, opacity);
            }
        }
    }

    /** A soft shadow made of see-through layers, which every printer and screen draws the same way. */
    private void shadow(DesignElement item) {
        double reach = Math.min(3, Math.max(0.6, Math.min(item.w(), item.h()) * 0.12));
        for (int i = 5; i >= 1; i--) {
            double grow = reach * i / 5;
            Shape layer = AffineTransform.getTranslateInstance(0, reach * 0.45).createTransformedShape(outline(item, -grow / 2));
            surface.fill(layer, Surface.Paint.of("#102A56"), 0.045);
        }
    }

    /** The outline of the item, made smaller by inset (a negative inset makes it bigger). */
    private static Shape outline(DesignElement item, double inset) {
        double x = item.x() + inset, y = item.y() + inset;
        double w = Math.max(0.01, item.w() - 2 * inset), h = Math.max(0.01, item.h() - 2 * inset);
        if ("ELLIPSE".equals(item.text("shape", ""))) return new Ellipse2D.Double(x, y, w, h);
        if ("SHIELD".equals(item.text("shape", ""))) return shield(x, y, w, h);
        if ("PATH".equals(item.text("shape", ""))) return path(item, x, y, w, h);
        double curve = Math.min(item.number("curve", 0), h);
        if (curve > 0) {
            // The rounded bottom of a header: half an oval, `curve` mm deep.
            double k = 0.5522847498;
            Path2D path = new Path2D.Double();
            path.moveTo(x, y);
            path.lineTo(x + w, y);
            path.lineTo(x + w, y + h - curve);
            path.curveTo(x + w, y + h - curve + curve * k, x + w / 2 + w / 2 * k, y + h, x + w / 2, y + h);
            path.curveTo(x + w / 2 - w / 2 * k, y + h, x, y + h - curve + curve * k, x, y + h - curve);
            path.closePath();
            return path;
        }
        double radius = Math.min(Math.max(0, item.number("radius", 0) - inset), Math.min(w, h) / 2);
        return radius <= 0 ? new Rectangle2D.Double(x, y, w, h)
                : new RoundRectangle2D.Double(x, y, w, h, radius * 2, radius * 2);
    }

    /** A free shape, such as a wave: closed lines of x,y pairs from 0 to 1000 across the item. Lines inside others are holes. */
    private static Shape path(DesignElement item, double x, double y, double w, double h) {
        Path2D path = new Path2D.Double(Path2D.WIND_EVEN_ODD);
        for (JsonNode line : item.json().path("path")) {
            for (int i = 0; i + 1 < line.size(); i += 2) {
                double px = x + line.get(i).asDouble() / 1000 * w, py = y + line.get(i + 1).asDouble() / 1000 * h;
                if (i == 0) path.moveTo(px, py); else path.lineTo(px, py);
            }
            if (line.size() > 1) path.closePath();
        }
        return path;
    }

    private static Shape shield(double x, double y, double w, double h) {
        Path2D path = new Path2D.Double();
        path.moveTo(31, 3); path.lineTo(58, 12); path.lineTo(58, 34);
        path.curveTo(58, 51, 47, 61, 31, 67);
        path.curveTo(15, 61, 4, 51, 4, 34);
        path.lineTo(4, 12); path.closePath();
        AffineTransform fit = AffineTransform.getTranslateInstance(x, y);
        fit.scale(w / SHIELD_W, h / SHIELD_H);
        return fit.createTransformedShape(path);
    }

    /** Same angle rule as a web page: 0 goes up, 90 goes right, 135 goes to the bottom right corner. */
    private static Surface.Paint paint(DesignElement item, Rectangle2D area) {
        List<String> colours = item.colours("gradient");
        if (colours.size() < 2) return Surface.Paint.of(item.text("fill", "#FFFFFF"));
        double angle = Math.toRadians(item.number("gradientAngle", 135));
        double dx = Math.sin(angle), dy = -Math.cos(angle);
        double half = (Math.abs(area.getWidth() * dx) + Math.abs(area.getHeight() * dy)) / 2;
        return new Surface.Paint(colours,
                new Point2D.Double(area.getCenterX() - dx * half, area.getCenterY() - dy * half),
                new Point2D.Double(area.getCenterX() + dx * half, area.getCenterY() + dy * half));
    }

    private void picture(DesignElement item, DesignImage picture, String name) {
        boolean photo = item.type().equals("PHOTO");
        if (picture == null && !photo && !data.sample()) return;
        double border = item.number("borderWidth", 0);
        if (item.flag("shadow", false)) shadow(item);
        if (border > 0) surface.fill(outline(item, 0), Surface.Paint.of(item.text("borderColor", "#FFFFFF")), item.number("opacity", 1));
        Shape inside = outline(item, border);
        if (picture == null) {
            placeholder(inside, name, photo);
            return;
        }
        place(picture, inside.getBounds2D(), inside, !"contain".equals(item.text("fit", photo ? "cover" : "contain")),
                item.number("opacity", 1));
    }

    private void placeholder(Shape inside, String name, boolean solid) {
        Rectangle2D area = inside.getBounds2D();
        if (solid) {
            surface.fill(inside, Surface.Paint.of("#DCE5F0"), 1);
        } else {
            Shape dashes = new BasicStroke(0.25f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER, 10, new float[] {1f, 1f}, 0)
                    .createStrokedShape(inside);
            surface.fill(dashes, Surface.Paint.of(GREY), 1);
        }
        DesignText.Block block = DesignText.layout(name, new DesignText.Style("MODERN", "BOLD",
                Math.min(9, Math.max(3, area.getHeight() * 0.35)), 0), area.getWidth() * 0.9, area.getHeight(), 1.2);
        double y = area.getCenterY() - block.height() / 2 + (block.lineHeight() - block.ascent() - block.descent()) / 2 + block.ascent();
        for (DesignText.Line line : block.lines()) {
            surface.fill(AffineTransform.getTranslateInstance(area.getCenterX() - line.width() / 2, y)
                    .createTransformedShape(line.outline()), Surface.Paint.of("#64748B"), 1);
            y += block.lineHeight();
        }
    }

    private void place(DesignImage picture, Rectangle2D area, Shape clip, boolean cover, double opacity) {
        double wide = area.getWidth() / picture.width(), high = area.getHeight() / picture.height();
        double scale = cover ? Math.max(wide, high) : Math.min(wide, high);
        double w = picture.width() * scale, h = picture.height() * scale;
        surface.image(picture, new Rectangle2D.Double(area.getCenterX() - w / 2, area.getCenterY() - h / 2, w, h), clip, opacity);
    }

    private void logo(DesignElement item) {
        if (data.logo() != null) {
            picture(item, data.logo(), "Logo");
            return;
        }
        Shape shield = shield(item.x(), item.y(), item.w(), item.h());
        String colour = item.text("color", "#FFFFFF");
        if ("filled".equals(item.text("logoStyle", "outlined"))) {
            surface.fill(shield, Surface.Paint.of(colour), item.number("opacity", 1));
        } else {
            surface.stroke(shield, colour, 3 * item.w() / SHIELD_W, item.number("opacity", 1));
        }
    }

    private void qr(DesignElement item) {
        surface.fill(outline(item, 0), Surface.Paint.of("#FFFFFF"), 1);
        double border = item.number("borderWidth", 0);
        if (border > 0) surface.stroke(outline(item, border / 2), item.text("borderColor", "#0F172A"), border, 1);
        double inset = border + item.number("padding", 0.8);
        double side = Math.max(1, Math.min(item.w(), item.h()) - 2 * inset);
        // Always black on white: phones cannot read light or coloured codes well.
        modules(encode(data.qrText(), BarcodeFormat.QR_CODE), item.x() + (item.w() - side) / 2,
                item.y() + (item.h() - side) / 2, side, side);
    }

    private void barcode(DesignElement item) {
        if (data.barcodeText() == null || data.barcodeText().isBlank()) return;
        surface.fill(outline(item, 0), Surface.Paint.of("#FFFFFF"), 1);
        double pad = Math.min(item.w() * 0.06, 3);
        double words = item.flag("showNumber", true) ? Math.min(item.h() * 0.28, 4) : 0;
        modules(encode(data.barcodeText(), BarcodeFormat.CODE_128), item.x() + pad, item.y() + 0.6,
                item.w() - 2 * pad, Math.max(1, item.h() - 1.2 - words));
        if (words > 0) {
            DesignText.Block block = DesignText.layout(data.barcodeText(), new DesignText.Style("CLEAN", "MEDIUM",
                    words * 72 / 25.4 * 0.8, 0), item.w() - 2 * pad, words, 1.1);
            DesignText.Line line = block.lines().getFirst();
            surface.fill(AffineTransform.getTranslateInstance(item.x() + (item.w() - line.width()) / 2,
                    item.y() + item.h() - 0.6 - block.descent()).createTransformedShape(line.outline()),
                    Surface.Paint.of("#000000"), 1);
        }
    }

    private static BitMatrix encode(String value, BarcodeFormat format) {
        try {
            Map<EncodeHintType, Object> hints = format == BarcodeFormat.QR_CODE
                    ? Map.of(EncodeHintType.MARGIN, 0, EncodeHintType.ERROR_CORRECTION, ErrorCorrectionLevel.M,
                            EncodeHintType.CHARACTER_SET, "UTF-8")
                    : Map.of(EncodeHintType.MARGIN, 0);
            return new MultiFormatWriter().encode(value, format, 1, 1, hints);
        } catch (WriterException | IllegalArgumentException ex) {
            throw new IllegalStateException("Could not create the code for this document.", ex);
        }
    }

    /** Dark squares joined along each row, so there are no thin white gaps in print. */
    private void modules(BitMatrix code, double x, double y, double width, double height) {
        List<Rectangle2D> boxes = new java.util.ArrayList<>();
        double w = width / code.getWidth(), h = height / code.getHeight();
        for (int row = 0; row < code.getHeight(); row++) {
            for (int column = 0; column < code.getWidth(); column++) {
                if (!code.get(column, row)) continue;
                int end = column;
                while (end < code.getWidth() && code.get(end, row)) end++;
                boxes.add(new Rectangle2D.Double(x + column * w, y + row * h, (end - column) * w, h * 1.02));
                column = end;
            }
        }
        surface.blocks(boxes);
    }
}
