package com.edu360.api.document.design;

import java.awt.Shape;
import java.awt.geom.AffineTransform;
import java.awt.geom.PathIterator;
import java.awt.geom.Rectangle2D;
import java.util.Base64;
import java.util.Locale;

/** Writes shapes as SVG. Only numbers, checked colours and picture bytes are written, never text from people. */
final class SvgSurface implements Surface {
    private final StringBuilder body = new StringBuilder();
    private final StringBuilder definitions = new StringBuilder();
    private final String prefix;
    private int next;

    /** @param prefix keeps the internal names of two pictures on one page apart. */
    SvgSurface(String prefix) { this.prefix = prefix.replaceAll("[^A-Za-z0-9]", "") + "-"; }

    String document(double x, double y, double width, double height, String label) {
        return "<svg xmlns=\"http://www.w3.org/2000/svg\" xmlns:xlink=\"http://www.w3.org/1999/xlink\" width=\""
                + number(width) + "mm\" height=\"" + number(height)
                + "mm\" viewBox=\"" + number(x) + ' ' + number(y) + ' ' + number(width) + ' ' + number(height)
                + "\" role=\"img\" aria-label=\"" + escape(label) + "\">"
                + (definitions.isEmpty() ? "" : "<defs>" + definitions + "</defs>") + body + "</svg>";
    }

    @Override public void save(AffineTransform transform) {
        body.append("<g transform=\"matrix(").append(number(transform.getScaleX())).append(' ')
                .append(number(transform.getShearY())).append(' ').append(number(transform.getShearX())).append(' ')
                .append(number(transform.getScaleY())).append(' ').append(number(transform.getTranslateX())).append(' ')
                .append(number(transform.getTranslateY())).append(")\">");
    }

    @Override public void restore() { body.append("</g>"); }

    @Override public void fill(Shape shape, Paint paint, double opacity) {
        String colour = paint.colours().getFirst();
        if (paint.colours().size() > 1) {
            String id = prefix + "g" + next++;
            definitions.append("<linearGradient id=\"").append(id).append("\" gradientUnits=\"userSpaceOnUse\" x1=\"")
                    .append(number(paint.start().getX())).append("\" y1=\"").append(number(paint.start().getY()))
                    .append("\" x2=\"").append(number(paint.end().getX())).append("\" y2=\"")
                    .append(number(paint.end().getY())).append("\">");
            for (int i = 0; i < paint.colours().size(); i++) {
                definitions.append("<stop offset=\"").append(number((double) i / (paint.colours().size() - 1)))
                        .append("\" stop-color=\"").append(paint.colours().get(i)).append("\"/>");
            }
            definitions.append("</linearGradient>");
            colour = "url(#" + id + ")";
        }
        PathIterator path = shape.getPathIterator(null);
        body.append("<path d=\"").append(data(path)).append("\" fill=\"").append(colour).append('"')
                .append(path.getWindingRule() == PathIterator.WIND_EVEN_ODD ? " fill-rule=\"evenodd\"" : "")
                .append(opacity(opacity)).append("/>");
    }

    @Override public void stroke(Shape shape, String colour, double width, double opacity) {
        body.append("<path d=\"").append(data(shape.getPathIterator(null))).append("\" fill=\"none\" stroke=\"")
                .append(colour).append("\" stroke-width=\"").append(number(width)).append('"')
                .append(opacity(opacity)).append("/>");
    }

    @Override public void blocks(java.util.List<Rectangle2D> boxes) {
        body.append("<path d=\"");
        for (Rectangle2D box : boxes) {
            body.append('M').append(number(box.getX())).append(' ').append(number(box.getY())).append('h').append(number(box.getWidth()))
                    .append('v').append(number(box.getHeight())).append('h').append(number(-box.getWidth())).append('z');
        }
        body.append("\" fill=\"#000000\"/>");
    }

    @Override public void image(DesignImage image, Rectangle2D box, Shape clip, double opacity) {
        String id = prefix + "c" + next++;
        String address = "data:" + image.contentType() + ";base64," + Base64.getEncoder().encodeToString(image.bytes());
        definitions.append("<clipPath id=\"").append(id).append("\"><path d=\"")
                .append(data(clip.getPathIterator(null))).append("\"/></clipPath>");
        body.append("<image href=\"").append(address).append("\" x=\"").append(number(box.getX()))
                .append("\" y=\"").append(number(box.getY())).append("\" width=\"").append(number(box.getWidth()))
                .append("\" height=\"").append(number(box.getHeight()))
                .append("\" preserveAspectRatio=\"none\" clip-path=\"url(#").append(id).append(")\"")
                .append(opacity(opacity)).append("/>");
    }

    private static String opacity(double value) { return value >= 1 ? "" : " opacity=\"" + number(value) + '"'; }

    private static String data(PathIterator path) {
        StringBuilder data = new StringBuilder();
        double[] c = new double[6];
        for (; !path.isDone(); path.next()) {
            switch (path.currentSegment(c)) {
                case PathIterator.SEG_MOVETO -> points(data.append('M'), c, 2);
                case PathIterator.SEG_LINETO -> points(data.append('L'), c, 2);
                case PathIterator.SEG_QUADTO -> points(data.append('Q'), c, 4);
                case PathIterator.SEG_CUBICTO -> points(data.append('C'), c, 6);
                default -> data.append('Z');
            }
        }
        return data.toString();
    }

    private static void points(StringBuilder data, double[] values, int count) {
        for (int i = 0; i < count; i++) data.append(i == 0 ? "" : " ").append(number(values[i]));
    }

    static String number(double value) {
        String text = String.format(Locale.ROOT, "%.4f", value);
        text = text.replaceAll("0+$", "").replaceAll("\\.$", "");
        return text.equals("-0") ? "0" : text;
    }

    static String escape(String value) {
        return value == null ? "" : value.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
                .replace("\"", "&quot;").replace("'", "&#39;");
    }
}
