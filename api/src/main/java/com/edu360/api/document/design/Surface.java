package com.edu360.api.document.design;

import java.awt.Shape;
import java.awt.geom.AffineTransform;
import java.awt.geom.Point2D;
import java.awt.geom.Rectangle2D;
import java.util.List;

/**
 * Something a design can be drawn on. {@link DesignPainter} makes every layout decision once and sends the same
 * shapes to the screen picture (SVG) and to the PDF, so the preview and the print cannot differ.
 * All coordinates are millimetres with the origin at the top left.
 */
interface Surface {
    /** One plain colour, or two or more colours blended from start to end. */
    record Paint(List<String> colours, Point2D start, Point2D end) {
        static Paint of(String colour) { return new Paint(List.of(colour), null, null); }
    }

    void save(AffineTransform transform);
    void restore();
    void fill(Shape shape, Paint paint, double opacity);
    void stroke(Shape shape, String colour, double width, double opacity);
    /** Many small black boxes (a QR code or barcode), written in a short form. */
    void blocks(List<Rectangle2D> boxes);
    /** Draws the picture into box, cut to the clip shape. */
    void image(DesignImage image, Rectangle2D box, Shape clip, double opacity);
}
