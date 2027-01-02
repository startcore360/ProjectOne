package com.edu360.api.document.design;

import java.awt.geom.AffineTransform;
import java.awt.geom.Rectangle2D;
import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.List;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.springframework.stereotype.Component;

/** Makes the screen picture, the print page and the PDF of an ID card or certificate from one design. */
@Component
public class DocumentPrinter {
    public record Job(ObjectNode design, DesignData data) { }
    /** One item as its own picture, so the design screen can move it without asking the server. Sizes are mm. */
    public record Part(String id, double x, double y, double w, double h, String svg) { }
    public record SidePreview(String side, String background, List<Part> items) { }

    /** The placed design for saved JSON of either form. layout is used only for card settings. */
    public ObjectNode open(String json, String layout) {
        ObjectNode saved = DesignRules.read(json);
        return DesignRules.isFree(saved) ? saved : CardSettingsDesign.toDesign(saved, layout);
    }

    /** One picture of the document. A card with a back shows both sides next to each other. */
    public String toSvg(Job job, String label) {
        double width = width(job.design()), height = height(job.design());
        SvgSurface surface = new SvgSurface("d");
        List<JsonNode> sides = sides(job.design());
        double gap = 5;
        for (int i = 0; i < sides.size(); i++) {
            if (i > 0) surface.save(AffineTransform.getTranslateInstance(i * (width + gap), 0));
            draw(surface, sides.get(i), job, width, height);
            if (i > 0) surface.restore();
        }
        return surface.document(0, 0, sides.size() * width + (sides.size() - 1) * gap, height, label);
    }

    /** A page the browser prints at the real paper size. Contains drawings only, no text from people. */
    public String toPrintPage(Job job, String label) {
        double width = width(job.design()), height = height(job.design());
        String size = SvgSurface.number(width) + "mm " + SvgSurface.number(height) + "mm";
        StringBuilder html = new StringBuilder("<!doctype html><html lang=\"en\"><head><meta charset=\"utf-8\"><title>")
                .append(SvgSurface.escape(label)).append("</title>")
                .append("<meta http-equiv=\"Content-Security-Policy\" content=\"default-src 'none'; style-src 'unsafe-inline'; img-src data:; font-src data:\">")
                .append("<style>@page{size:").append(size).append(";margin:0}html,body{margin:0}")
                .append("svg{display:block;break-after:page}svg:last-child{break-after:auto}")
                .append("@media screen{svg{width:100%;height:auto}}</style></head><body>");
        for (JsonNode side : sides(job.design())) {
            SvgSurface surface = new SvgSurface(side == job.design().get("front") ? "f" : "b");
            draw(surface, side, job, width, height);
            html.append(surface.document(0, 0, width, height, label));
        }
        return html.append("</body></html>").toString();
    }

    /** Every side is a page at the real size: a card page is 54 x 85.6 mm, a certificate page is A4 and so on. */
    public byte[] toPdf(List<Job> jobs) {
        if (jobs.isEmpty()) throw new IllegalArgumentException("At least one document is required.");
        try (PDDocument document = new PDDocument(); ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            PdfSurface.Shared shared = new PdfSurface.Shared();
            for (Job job : jobs) {
                double width = width(job.design()), height = height(job.design());
                for (JsonNode side : sides(job.design())) {
                    try (PdfSurface surface = new PdfSurface(document, width, height, shared)) {
                        draw(surface, side, job, width, height);
                    }
                }
            }
            document.save(output);
            return output.toByteArray();
        } catch (java.io.IOException ex) {
            throw new IllegalStateException("Could not create the PDF.", ex);
        }
    }

    public List<SidePreview> preview(Job job) {
        double width = width(job.design()), height = height(job.design());
        List<SidePreview> result = new ArrayList<>();
        for (String name : List.of("front", "back")) {
            JsonNode side = job.design().path(name);
            if (!side.isObject()) continue;
            SvgSurface back = new SvgSurface(name);
            new DesignPainter(back, job.data()).background(side, width, height);
            List<Part> parts = new ArrayList<>();
            for (JsonNode node : side.path("elements")) {
                DesignElement item = new DesignElement(node);
                SvgSurface picture = new SvgSurface(item.id());
                new DesignPainter(picture, job.data()).draw(item);
                double room = item.flag("shadow", false) ? 4 : 0.5;
                Rectangle2D area = AffineTransform.getRotateInstance(Math.toRadians(item.number("rotation", 0)),
                        item.x() + item.w() / 2, item.y() + item.h() / 2).createTransformedShape(
                        new Rectangle2D.Double(item.x() - room, item.y() - room, item.w() + 2 * room, item.h() + 2 * room)).getBounds2D();
                parts.add(new Part(item.id(), area.getX(), area.getY(), area.getWidth(), area.getHeight(),
                        picture.document(area.getX(), area.getY(), area.getWidth(), area.getHeight(), item.text("name", "Item"))));
            }
            result.add(new SidePreview(name, back.document(0, 0, width, height, "Background"), parts));
        }
        return result;
    }

    /** A copy of the design with a large see-through REVOKED across it, so a cancelled document cannot be reused. */
    public ObjectNode markRevoked(ObjectNode design) {
        ObjectNode copy = design.deepCopy();
        double width = width(copy), height = height(copy);
        com.fasterxml.jackson.databind.node.ArrayNode items = (com.fasterxml.jackson.databind.node.ArrayNode) copy.path("front").path("elements");
        items.addObject().put("id", "revoked").put("type", "TEXT").put("name", "Revoked").put("text", "REVOKED")
                .put("x", width * 0.05).put("y", height * 0.3).put("w", width * 0.9).put("h", height * 0.4)
                .put("font", "MODERN").put("weight", "BOLD").put("size", Math.min(200, width * 0.45)).put("color", "#B91C1C")
                .put("align", "center").put("valign", "middle").put("rotation", -20).put("opacity", 0.45);
        return copy;
    }

    private static void draw(Surface surface, JsonNode side, Job job, double width, double height) {
        DesignPainter painter = new DesignPainter(surface, job.data());
        painter.background(side, width, height);
        for (JsonNode node : side.path("elements")) {
            DesignElement item = new DesignElement(node);
            String key = surface instanceof PdfSurface ? painter.reuseKey(item) : null;
            if (key != null) ((PdfSurface) surface).once(key, () -> painter.draw(item));
            else painter.draw(item);
        }
    }

    private static List<JsonNode> sides(JsonNode design) {
        return design.path("back").isObject() ? List.of(design.get("front"), design.get("back")) : List.of(design.get("front"));
    }

    private static double width(JsonNode design) { return design.path("page").path("width").asDouble(54); }
    private static double height(JsonNode design) { return design.path("page").path("height").asDouble(85.6); }
}
