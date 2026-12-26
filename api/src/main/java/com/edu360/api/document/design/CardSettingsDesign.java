package com.edu360.api.document.design;

import java.util.ArrayList;
import java.util.List;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

/**
 * Turns card settings (switches and colours) into a placed design.
 *
 * <p>The portrait layout is the approved reference card (id-card.html, 26 Dec 2026): 360 x 570 px on screen, printed on
 * a 54 x 85.6 mm card, so 1 px is 0.15 mm. Settings with none of the newer keys keep the plain look that cards had
 * before, because issued cards must not change.
 */
final class CardSettingsDesign {
    private static final double PX = 0.15;
    private static final double PX_TO_POINTS = PX * 72 / 25.4;
    private static final List<String> NEW_KEYS = List.of("designStyle", "gradientColors", "headerStyle", "accentColor",
            "typography", "profileImageStyle", "detailLayout", "decorativePattern", "showWatermark", "showFooterAccent",
            "qrStyle", "institutionLogoStyle", "cardBorder", "borderRadius", "borderColor", "shadow");

    private CardSettingsDesign() { }

    static ObjectNode toDesign(ObjectNode settings, String layout) {
        // The layout chosen on the form wins; the key inside the settings is used when the form gives none.
        boolean landscape = "LANDSCAPE".equalsIgnoreCase(layout != null ? layout : settings.path("layout").asText(""));
        if (NEW_KEYS.stream().noneMatch(settings::has)) return plain(settings, landscape);
        return landscape ? landscape(new Look(settings)) : portrait(new Look(settings));
    }

    /** The settings with the reference design's values as defaults. */
    private record Look(JsonNode json) {
        boolean on(String key) { return json.path(key).asBoolean(true); }
        String colour(String key, String fallback) { return json.path(key).asText(fallback); }
        String choice(String key) { return json.path(key).asText(DesignRules.SETTING_CHOICES.get(key).getFirst()); }
        String header() { return colour("headerColor", "#102A56"); }
        String accent() { return colour("accentColor", "#F4B942"); }
        String text() { return colour("textColor", "#13233D"); }
        String border() { return colour("borderColor", "#DCE5F0"); }
        String background() { return colour("backgroundColor", "#F1F5F9"); }
        double radius() { return json.path("borderRadius").asDouble(20) * PX; }
        boolean premium() { return choice("designStyle").equals("premium"); }
        String font() {
            return switch (choice("typography")) { case "classic" -> "CLASSIC"; case "clean" -> "CLEAN"; default -> "MODERN"; };
        }
        List<String> gradient() {
            List<String> colours = new ArrayList<>();
            json.path("gradientColors").forEach(item -> colours.add(item.asText()));
            return choice("headerStyle").equals("gradient") && colours.size() > 1 ? colours : List.of();
        }
        double photoRadius(double side) {
            return switch (choice("profileImageStyle")) {
                case "circle" -> side / 2;
                case "square" -> 0;
                default -> side * 34 / 150;
            };
        }
    }

    private static ObjectNode portrait(Look look) {
        double width = 360 * PX, height = 570.6667 * PX;
        DesignBuilder card = new DesignBuilder("ID_CARD", width, height, look.radius()).side("front", look.background());
        header(card, look, width, 190, 36);
        if (look.on("showInstitution")) institution(card, look, 24, 24, 360 - 24 - 78);
        if (look.on("showWatermark")) watermark(card, look, 148, 380, 220);
        if (look.on("showPhoto")) photo(card, look, 105, 100, 150);
        name(card, look, 22, look.on("showPhoto") ? 262 : 212, 316, "center");
        details(card, look, 22, 306, 154, 2);
        if (look.on("showQr")) qr(card, look, 135, 454, 90);
        footer(card, look, width, height);
        return card.build();
    }

    /** The reference has one drawing; the wide card uses the same parts side by side. */
    private static ObjectNode landscape(Look look) {
        double width = 570.6667 * PX, height = 360 * PX;
        DesignBuilder card = new DesignBuilder("ID_CARD", width, height, look.radius()).side("front", look.background());
        header(card, look, width, 124, 20);
        if (look.on("showInstitution")) institution(card, look, 24, 20, 420);
        if (look.on("showWatermark")) watermark(card, look, 356, 180, 220);
        if (look.on("showPhoto")) photo(card, look, 24, 88, 130);
        double left = look.on("showPhoto") ? 172 : 24;
        name(card, look, left, 134, 570 - 24 - left, "left");
        double end = look.on("showQr") ? 440 : 546;
        details(card, look, left, 188, (end - left - 8) / 2, 2);
        if (look.on("showQr")) qr(card, look, 452, 228, 94);
        footer(card, look, width, height);
        return card.build();
    }

    private static void header(DesignBuilder card, Look look, double width, double height, double curve) {
        double accent = look.premium() ? 7 : 0, bend = look.premium() ? curve : 0;
        if (accent > 0) {
            card.add("SHAPE", "Header edge", 0, 0, width, height * PX).set("shape", "RECT")
                    .set("curve", bend * PX).set("fill", look.accent());
        }
        DesignBuilder.Item header = card.add("SHAPE", "Header", 0, 0, width, (height - accent) * PX)
                .set("shape", "RECT").set("curve", bend * PX).set("fill", look.header());
        if (!look.gradient().isEmpty()) header.gradient(look.gradient(), 135);
        if (look.choice("decorativePattern").equals("geometric")) {
            for (int radius : new int[] {45, 75, 105}) {
                // Circles sit half outside the top right corner, as in the reference.
                double centreX = width / PX + 40 - 110, centreY = -45 + 110;
                double shown = Math.min(radius, height - accent - centreY > 0 ? radius : 0);
                card.add("SHAPE", "Header circle", (centreX - shown) * PX, (centreY - shown) * PX, shown * 2 * PX, shown * 2 * PX)
                        .set("shape", "ELLIPSE").set("borderColor", "#FFFFFF").set("borderWidth", 1.5 * PX).set("opacity", 0.2);
            }
        }
    }

    private static void institution(DesignBuilder card, Look look, double x, double y, double width) {
        boolean logo = !look.choice("institutionLogoStyle").equals("none");
        if (logo) {
            card.add("LOGO", "Logo", x * PX, y * PX, 42 * PX, 48 * PX)
                    .set("logoStyle", look.choice("institutionLogoStyle")).set("color", "#FFFFFF");
        }
        double left = logo ? x + 54 : x;
        card.add("TEXT", "Institution name", left * PX, y * PX, (width + (logo ? 0 : 54)) * PX, 48 * PX)
                .text("{{institutionName}}", look.font(), "BOLD", 19 * PX_TO_POINTS, "#FFFFFF", "left", "middle");
    }

    private static void photo(DesignBuilder card, Look look, double x, double y, double side) {
        card.add("PHOTO", "Photo", x * PX, y * PX, side * PX, side * PX).set("radius", look.photoRadius(side) * PX)
                .set("borderColor", "#FFFFFF").set("borderWidth", 5 * PX).set("fit", "cover")
                .set("shadow", look.choice("shadow").equals("elevated"));
    }

    private static void name(DesignBuilder card, Look look, double x, double y, double width, String align) {
        card.add("TEXT", "Full name", x * PX, y * PX, width * PX, 38 * PX)
                .text("{{fullName}}", look.font(), "BOLD", 26 * PX_TO_POINTS, look.text(), align, "middle").set("lineHeight", 1.1);
    }

    private static void details(DesignBuilder card, Look look, double x, double y, double cell, int columns) {
        record Row(String switchKey, String field, String label) { }
        List<Row> rows = java.util.stream.Stream.of(new Row("showProfileCode", "profileCode", "PROFILE CODE"),
                new Row("showCardNumber", "cardNumber", "CARD NUMBER"), new Row("showIssueDate", "issueDate", "ISSUED"),
                new Row("showExpiry", "expiryDate", "VALID UNTIL")).filter(row -> look.on(row.switchKey())).toList();
        boolean boxes = look.choice("detailLayout").equals("structured");
        double high = boxes ? 45 : 32;
        for (int i = 0; i < rows.size(); i++) {
            // Switched-off details leave no hole: the rest move up.
            Row row = rows.get(i);
            DesignBuilder.Item item = card.add("DETAIL", row.label().charAt(0) + row.label().substring(1).toLowerCase(java.util.Locale.ROOT),
                    (x + (i % columns) * (cell + 8)) * PX, (y + (double) (i / columns) * (high + 8)) * PX, cell * PX, high * PX)
                    .detail(row.field(), row.label(), look.font(), 13 * PX_TO_POINTS, look.text(), 9 * PX_TO_POINTS, "#475569")
                    .set("labelSpacing", PX_TO_POINTS).set("padding", boxes ? 7 * PX : 0);
            if (boxes) item.set("fill", "#FFFFFF").set("borderColor", look.border()).set("borderWidth", PX).set("radius", 11 * PX);
        }
    }

    private static void qr(DesignBuilder card, Look look, double x, double y, double side) {
        boolean framed = look.choice("qrStyle").equals("framed");
        DesignBuilder.Item item = card.add("QR", "QR code", x * PX, y * PX, side * PX, side * PX)
                .set("padding", (framed ? 6 : 4) * PX).set("radius", framed ? 12 * PX : 0);
        if (framed) item.set("borderColor", look.header()).set("borderWidth", 2 * PX);
    }

    private static void watermark(DesignBuilder card, Look look, double x, double y, double width) {
        card.add("TEXT", "Watermark", x * PX, y * PX, width * PX, 120 * PX)
                .text("360", look.font(), "BOLD", 110 * PX_TO_POINTS, look.header(), "right", "middle")
                .set("opacity", 0.06).set("lineHeight", 1);
    }

    private static void footer(DesignBuilder card, Look look, double width, double height) {
        if (look.on("showFooterAccent")) {
            card.add("SHAPE", "Footer line", 0, height - 11 * PX, width * 0.7, 11 * PX).set("shape", "RECT").set("fill", look.header());
            card.add("SHAPE", "Footer accent", width * 0.7, height - 11 * PX, width * 0.3, 11 * PX).set("shape", "RECT").set("fill", look.accent());
        }
        if (look.on("cardBorder")) {
            card.add("SHAPE", "Card border", 0, 0, width, height).set("shape", "RECT").set("borderColor", look.border())
                    .set("borderWidth", PX).set("radius", look.radius());
        }
    }

    /** The look before 26 Dec 2026. Numbers are the pixels of that drawing (520 x 760, or 760 x 520). */
    private static ObjectNode plain(ObjectNode settings, boolean landscape) {
        double width = landscape ? 760 : 520, height = landscape ? 520 : 760;
        double mm = (landscape ? 85.6 : 54) / width, points = mm * 72 / 25.4;
        String text = settings.path("textColor").asText("#0f172a"), grey = "#475569";
        DesignBuilder card = new DesignBuilder("ID_CARD", width * mm, height * mm, 26 * mm)
                .side("front", settings.path("backgroundColor").asText("#ffffff"));
        card.add("SHAPE", "Header", 0, 0, width * mm, 94 * mm).set("shape", "RECT")
                .set("fill", settings.path("headerColor").asText("#172554"));
        if (settings.path("showPhoto").asBoolean(true)) {
            card.add("PHOTO", "Photo", (landscape ? width - 150 : (width - 132) / 2) * mm, 112 * mm,
                    (landscape ? 104 : 132) * mm, (landscape ? 116 : 148) * mm).set("fit", "cover").set("radius", 10 * mm);
        }
        double x = landscape ? 48 : 60, name = landscape ? 205 : 300, wide = landscape ? 540 : 400;
        if (settings.path("showInstitution").asBoolean(true)) {
            card.add("TEXT", "Institution name", x * mm, 20 * mm, (width - x - 40) * mm, 54 * mm)
                    .text("{{institutionName}}", "CLEAN", "BOLD", 28 * points, "#ffffff", "left", "middle");
        }
        card.add("TEXT", "Full name", x * mm, (name - 32) * mm, wide * mm, 44 * mm)
                .text("{{fullName}}", "CLEAN", "BOLD", 30 * points, text, "left", "middle");
        if (settings.path("showProfileCode").asBoolean(true)) {
            card.add("TEXT", "Profile code", x * mm, (name + 22) * mm, wide * mm, 28 * mm)
                    .text("{{profileCode}}", "CLEAN", "NORMAL", 20 * points, grey, "left", "middle");
        }
        double line = name + 80;
        String[][] rows = {{"showCardNumber", "Card: {{cardNumber}}"}, {"showIssueDate", "Issued: {{issueDate}}"},
                {"showExpiry", "Expires: {{expiryDate}}"}};
        for (String[] row : rows) {
            if (!settings.path(row[0]).asBoolean(true)) continue;
            card.add("TEXT", row[1].substring(0, row[1].indexOf(':')), x * mm, line * mm, wide * mm, 26 * mm)
                    .text(row[1], "CLEAN", "NORMAL", 18 * points, text, "left", "middle");
            line += 34;
        }
        if (settings.path("showQr").asBoolean(true)) {
            double side = landscape ? 150 : 210, left = landscape ? width - side - 44 : (width - side) / 2, top = landscape ? 300 : 500;
            card.add("QR", "QR code", left * mm, top * mm, side * mm, side * mm).set("padding", 5 * mm);
            card.add("TEXT", "QR hint", (left - 20) * mm, (top + side + 12) * mm, (side + 40) * mm, 20 * mm)
                    .text("Scan to verify identity", "CLEAN", "NORMAL", 12 * points, "#64748b", "center", "middle");
        }
        card.add("SHAPE", "Card border", 0, 0, width * mm, height * mm).set("shape", "RECT").set("borderColor", "#cbd5e1")
                .set("borderWidth", 4 * mm).set("radius", 26 * mm);
        return card.build();
    }
}
