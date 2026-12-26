package com.edu360.api.document.design;

import java.awt.Color;
import java.awt.Shape;
import java.awt.geom.AffineTransform;
import java.awt.geom.PathIterator;
import java.awt.geom.Rectangle2D;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.IdentityHashMap;
import java.util.Map;

import org.apache.pdfbox.cos.COSArray;
import org.apache.pdfbox.cos.COSDictionary;
import org.apache.pdfbox.cos.COSFloat;
import org.apache.pdfbox.cos.COSInteger;
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.PDResources;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.common.function.PDFunction;
import org.apache.pdfbox.pdmodel.graphics.color.PDDeviceRGB;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAppearanceStream;
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject;
import org.apache.pdfbox.pdmodel.graphics.shading.PDShadingType2;
import org.apache.pdfbox.pdmodel.graphics.state.PDExtendedGraphicsState;
import org.apache.pdfbox.util.Matrix;

/** Writes the same shapes into one PDF page of the real document size. */
final class PdfSurface implements Surface, AutoCloseable {
    private static final float POINTS_PER_MM = 72f / 25.4f;
    private final PDDocument document;
    private PDPageContentStream stream;
    private final Shared shared;
    private final PDRectangle area;

    /** Kept once per file and reused on every page: pictures (a logo) and items that look the same on every card. */
    static final class Shared {
        private final Map<DesignImage, PDImageXObject> pictures = new IdentityHashMap<>();
        private final Map<String, PDAppearanceStream> items = new java.util.HashMap<>();
    }

    PdfSurface(PDDocument document, double width, double height, Shared shared) throws IOException {
        this.document = document;
        this.shared = shared;
        this.area = new PDRectangle(-500, -500, (float) width + 1000, (float) height + 1000);
        PDPage page = new PDPage(new PDRectangle((float) width * POINTS_PER_MM, (float) height * POINTS_PER_MM));
        document.addPage(page);
        stream = new PDPageContentStream(document, page);
        // PDF starts at the bottom left in points; designs start at the top left in millimetres.
        stream.transform(new Matrix(POINTS_PER_MM, 0, 0, -POINTS_PER_MM, 0, (float) height * POINTS_PER_MM));
    }

    /** Draws an item, or places the copy made on an earlier page when the key (its settings and words) is the same. */
    void once(String key, Runnable drawing) {
        draw(() -> {
            PDAppearanceStream item = shared.items.get(key);
            if (item == null) {
                item = new PDAppearanceStream(document); // the only drawable "form" PDFBox lets us write to
                item.setResources(new PDResources());
                item.setBBox(area);
                PDPageContentStream page = stream;
                stream = new PDPageContentStream(document, item, item.getContentStream().createOutputStream(COSName.FLATE_DECODE));
                try { drawing.run(); } finally { stream.close(); stream = page; }
                shared.items.put(key, item);
            }
            stream.drawForm(item);
        });
    }

    private interface Drawing { void run() throws IOException; }

    private static void draw(Drawing drawing) {
        try { drawing.run(); } catch (IOException ex) { throw new UncheckedIOException(ex); }
    }

    @Override public void save(AffineTransform transform) {
        draw(() -> { stream.saveGraphicsState(); stream.transform(new Matrix(transform)); });
    }

    @Override public void restore() { draw(stream::restoreGraphicsState); }

    @Override public void fill(Shape shape, Paint paint, double opacity) {
        draw(() -> {
            stream.saveGraphicsState();
            opacity(opacity);
            boolean evenOdd = path(shape) == PathIterator.WIND_EVEN_ODD;
            if (paint.colours().size() > 1) {
                if (evenOdd) stream.clipEvenOdd(); else stream.clip();
                stream.shadingFill(shading(paint));
            } else {
                stream.setNonStrokingColor(Color.decode(paint.colours().getFirst()));
                if (evenOdd) stream.fillEvenOdd(); else stream.fill();
            }
            stream.restoreGraphicsState();
        });
    }

    @Override public void stroke(Shape shape, String colour, double width, double opacity) {
        draw(() -> {
            stream.saveGraphicsState();
            opacity(opacity);
            stream.setStrokingColor(Color.decode(colour));
            stream.setLineWidth((float) width);
            path(shape);
            stream.stroke();
            stream.restoreGraphicsState();
        });
    }

    @Override public void blocks(java.util.List<Rectangle2D> boxes) {
        draw(() -> {
            stream.setNonStrokingColor(Color.BLACK);
            for (Rectangle2D box : boxes) {
                stream.addRect(round(box.getX()), round(box.getY()), round(box.getWidth()), round(box.getHeight()));
            }
            stream.fill();
        });
    }

    /** Thousandths of a millimetre: finer than any printer, and it halves the file. */
    private static float round(double value) { return Math.round(value * 1000) / 1000f; }

    @Override public void image(DesignImage image, Rectangle2D box, Shape clip, double opacity) {
        draw(() -> {
            PDImageXObject picture = shared.pictures.get(image);
            if (picture == null) {
                picture = PDImageXObject.createFromByteArray(document, image.bytes(), "picture");
                shared.pictures.put(image, picture);
            }
            stream.saveGraphicsState();
            opacity(opacity);
            path(clip);
            stream.clip();
            // The page is upside down for PDF pictures, so this one is turned back.
            stream.drawImage(picture, new Matrix((float) box.getWidth(), 0, 0, (float) -box.getHeight(),
                    (float) box.getX(), (float) box.getMaxY()));
            stream.restoreGraphicsState();
        });
    }

    private void opacity(double value) throws IOException {
        if (value >= 1) return;
        PDExtendedGraphicsState state = new PDExtendedGraphicsState();
        state.setNonStrokingAlphaConstant((float) value);
        state.setStrokingAlphaConstant((float) value);
        stream.setGraphicsStateParameters(state);
    }

    private int path(Shape shape) throws IOException {
        PathIterator path = shape.getPathIterator(null);
        float[] c = new float[6];
        float x = 0, y = 0;
        boolean any = false;
        for (; !path.isDone(); path.next()) {
            any = true;
            int kind = path.currentSegment(c);
            switch (kind) {
                case PathIterator.SEG_MOVETO -> { stream.moveTo(round(c[0]), round(c[1])); x = c[0]; y = c[1]; }
                case PathIterator.SEG_LINETO -> { stream.lineTo(round(c[0]), round(c[1])); x = c[0]; y = c[1]; }
                case PathIterator.SEG_QUADTO -> {
                    stream.curveTo(round(x + 2 * (c[0] - x) / 3), round(y + 2 * (c[1] - y) / 3),
                            round(c[2] + 2 * (c[0] - c[2]) / 3), round(c[3] + 2 * (c[1] - c[3]) / 3), round(c[2]), round(c[3]));
                    x = c[2]; y = c[3];
                }
                case PathIterator.SEG_CUBICTO -> {
                    stream.curveTo(round(c[0]), round(c[1]), round(c[2]), round(c[3]), round(c[4]), round(c[5]));
                    x = c[4]; y = c[5];
                }
                default -> stream.closePath();
            }
        }
        if (!any) stream.moveTo(0, 0);
        return path.getWindingRule();
    }

    private static PDShadingType2 shading(Paint paint) throws IOException {
        PDShadingType2 shading = new PDShadingType2(new COSDictionary());
        shading.setShadingType(org.apache.pdfbox.pdmodel.graphics.shading.PDShading.SHADING_TYPE2);
        shading.setColorSpace(PDDeviceRGB.INSTANCE);
        shading.setCoords(numbers(paint.start().getX(), paint.start().getY(), paint.end().getX(), paint.end().getY()));
        COSArray extend = new COSArray();
        extend.add(org.apache.pdfbox.cos.COSBoolean.TRUE);
        extend.add(org.apache.pdfbox.cos.COSBoolean.TRUE);
        shading.setExtend(extend);
        int parts = paint.colours().size() - 1;
        COSArray functions = new COSArray(), bounds = new COSArray(), encode = new COSArray();
        for (int i = 0; i < parts; i++) {
            COSDictionary part = new COSDictionary();
            part.setItem(COSName.FUNCTION_TYPE, COSInteger.TWO);
            part.setItem(COSName.DOMAIN, numbers(0, 1));
            part.setItem(COSName.C0, colour(paint.colours().get(i)));
            part.setItem(COSName.C1, colour(paint.colours().get(i + 1)));
            part.setItem(COSName.N, COSInteger.ONE);
            functions.add(part);
            if (i > 0) bounds.add(new COSFloat((float) i / parts));
            encode.add(COSInteger.ZERO);
            encode.add(COSInteger.ONE);
        }
        COSDictionary function = new COSDictionary();
        function.setItem(COSName.FUNCTION_TYPE, COSInteger.THREE);
        function.setItem(COSName.DOMAIN, numbers(0, 1));
        function.setItem(COSName.FUNCTIONS, functions);
        function.setItem(COSName.BOUNDS, bounds);
        function.setItem(COSName.ENCODE, encode);
        shading.setFunction(PDFunction.create(function));
        return shading;
    }

    private static COSArray colour(String value) {
        Color colour = Color.decode(value);
        return numbers(colour.getRed() / 255.0, colour.getGreen() / 255.0, colour.getBlue() / 255.0);
    }

    private static COSArray numbers(double... values) {
        COSArray array = new COSArray();
        for (double value : values) array.add(new COSFloat((float) value));
        return array;
    }

    @Override public void close() throws IOException { stream.close(); }
}
