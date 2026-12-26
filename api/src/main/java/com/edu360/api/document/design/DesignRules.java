package com.edu360.api.document.design;

import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.edu360.api.exception.BusinessRuleViolationException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

/**
 * Checks a design before it is saved or drawn. Two forms are accepted:
 * <ul>
 *   <li>a <b>free design</b> ("version": 2): a page with placed items, made on the design screen;</li>
 *   <li><b>card settings</b>: simple switches and colours (showQr, headerColor, gradientColors...), ID cards only.</li>
 * </ul>
 * Every key is kept when saved, also the ones this version does not know. Known keys must have a usable value, so a
 * wrong setting is reported instead of being ignored in silence.
 */
public final class DesignRules {
    public static final String INVALID = "DOCUMENT_DESIGN_INVALID";
    private static final int MAX_BYTES = 200_000;
    private static final int MAX_ELEMENTS = 60;
    private static final Pattern COLOUR = Pattern.compile("#[0-9a-fA-F]{6}");
    private static final Set<String> TYPES = Set.of("TEXT", "DETAIL", "PHOTO", "LOGO", "IMAGE", "QR", "BARCODE", "SHAPE");

    /** Allowed words per setting; the first is the reference design. */
    static final Map<String, List<String>> SETTING_CHOICES = Map.of(
            "layout", List.of("portrait", "landscape"),
            "shadow", List.of("elevated", "none"),
            "qrStyle", List.of("framed", "plain"),
            "typography", List.of("modern", "clean", "classic"),
            "designStyle", List.of("premium", "simple"),
            "headerStyle", List.of("gradient", "solid"),
            "detailLayout", List.of("structured", "list"),
            "decorativePattern", List.of("geometric", "none"),
            "profileImageStyle", List.of("rounded-square", "circle", "square"),
            "institutionLogoStyle", List.of("outlined", "filled", "none"));
    static final Set<String> SETTING_COLOURS = Set.of("textColor", "accentColor", "borderColor", "headerColor", "backgroundColor");
    static final Set<String> SETTING_SWITCHES = Set.of("showQr", "showPhoto", "showExpiry", "showIssueDate", "showWatermark",
            "showCardNumber", "showInstitution", "showProfileCode", "showFooterAccent", "cardBorder", "printOptimized");

    /** Item keys with a number: smallest and largest value. */
    private static final Map<String, double[]> NUMBERS = Map.ofEntries(
            Map.entry("x", range(-300, 450)), Map.entry("y", range(-300, 450)),
            Map.entry("w", range(0.5, 450)), Map.entry("h", range(0.1, 450)),
            Map.entry("rotation", range(-360, 360)), Map.entry("opacity", range(0, 1)),
            Map.entry("borderWidth", range(0, 20)), Map.entry("radius", range(0, 200)), Map.entry("curve", range(0, 200)),
            Map.entry("padding", range(0, 50)), Map.entry("size", range(2, 200)), Map.entry("labelSize", range(2, 100)),
            Map.entry("letterSpacing", range(0, 30)), Map.entry("labelSpacing", range(0, 30)),
            Map.entry("lineHeight", range(0.8, 3)), Map.entry("gradientAngle", range(0, 360)));
    private static final Set<String> COLOURS = Set.of("fill", "color", "labelColor", "borderColor");
    private static final Set<String> SWITCHES = Set.of("visible", "shadow", "uppercase", "hideWhenEmpty", "doubleBorder",
            "showNumber", "locked");
    private static final Map<String, Set<String>> CHOICES = Map.of(
            "font", DesignText.FAMILIES.keySet(), "weight", Set.of("NORMAL", "MEDIUM", "BOLD"),
            "labelWeight", Set.of("NORMAL", "MEDIUM", "BOLD"), "align", Set.of("left", "center", "right"),
            "valign", Set.of("top", "middle", "bottom"), "shape", Set.of("RECT", "ELLIPSE", "LINE", "SHIELD", "PATH"),
            "logoStyle", Set.of("outlined", "filled"), "fit", Set.of("cover", "contain"));

    private DesignRules() { }

    private static double[] range(double low, double high) { return new double[] {low, high}; }

    private static BusinessRuleViolationException wrong(String message) {
        return new BusinessRuleViolationException(INVALID, message);
    }

    public static ObjectNode read(String json) {
        if (json != null && json.length() > MAX_BYTES) throw wrong("This design is too big. Remove some items and try again.");
        JsonNode node;
        try {
            node = DesignBuilder.JSON.readTree(json == null || json.isBlank() ? "{}" : json);
        } catch (Exception ex) {
            throw wrong("The design code is not valid JSON. Check for a missing comma, quote or bracket.");
        }
        if (!(node instanceof ObjectNode object)) throw wrong("The design code must be a JSON object, starting with { and ending with }.");
        return object;
    }

    public static boolean isFree(JsonNode design) {
        return design.path("version").asInt(1) == 2 || design.has("front");
    }

    /** Reads and checks a design for an ID card (either form) or a certificate (free design only). */
    public static ObjectNode check(String json, String kind) {
        ObjectNode design = read(json);
        if (isFree(design)) checkFree(design, kind, true);
        else if ("CERTIFICATE".equals(kind)) throw wrong("A certificate design needs a page with items on it.");
        else checkSettings(design);
        return design;
    }

    /** Same checks, but a certificate may still miss its number or QR code. For the preview only. */
    static void checkDraft(ObjectNode design, String kind) { checkFree(design, kind, false); }

    private static void checkSettings(ObjectNode settings) {
        for (String key : SETTING_SWITCHES) {
            if (settings.has(key) && !settings.get(key).isBoolean()) throw wrong("\"" + key + "\" must be true or false.");
        }
        for (String key : SETTING_COLOURS) {
            if (settings.has(key)) colour(settings.get(key), "\"" + key + "\"");
        }
        SETTING_CHOICES.forEach((key, choices) -> {
            if (settings.has(key) && !choices.contains(settings.get(key).asText())) {
                throw wrong("\"" + key + "\" must be one of: " + String.join(", ", choices) + ".");
            }
        });
        if (settings.has("gradientColors")) gradient(settings.get("gradientColors"), "\"gradientColors\"");
        if (settings.has("borderRadius")) number(settings.get("borderRadius"), range(0, 60), "\"borderRadius\"");
    }

    private static void checkFree(ObjectNode design, String kind, boolean finished) {
        if (design.hasNonNull("kind") && !kind.equals(design.get("kind").asText())) {
            throw wrong("CERTIFICATE".equals(kind) ? "This is an ID card design. Choose a certificate design."
                    : "This is a certificate design. Choose an ID card design.");
        }
        design.put("version", 2).put("kind", kind);
        JsonNode page = design.path("page");
        number(page.path("width"), range(30, 420), "The page width (mm)");
        number(page.path("height"), range(30, 420), "The page height (mm)");
        if (page.has("radius")) number(page.get("radius"), range(0, 50), "The corner radius (mm)");
        Set<String> ids = new HashSet<>();
        side(design.path("front"), "front", kind, ids);
        if (design.hasNonNull("back")) side(design.get("back"), "back", kind, ids);
        if (finished && "CERTIFICATE".equals(kind)) mustBeCheckable(design);
    }

    private static void side(JsonNode side, String name, String kind, Set<String> ids) {
        if (!side.isObject() || !side.path("elements").isArray()) throw wrong("The " + name + " of the design has no items list.");
        if (side.has("fill")) colour(side.get("fill"), "The background colour");
        if (side.has("gradient")) gradient(side.get("gradient"), "The background blend");
        if (side.has("gradientAngle")) number(side.get("gradientAngle"), range(0, 360), "The background blend angle");
        if (side.has("imageOpacity")) number(side.get("imageOpacity"), range(0, 1), "The background picture strength");
        file(side);
        if (side.get("elements").size() > MAX_ELEMENTS) {
            throw wrong("A side can have at most " + MAX_ELEMENTS + " items. Remove some items from the " + name + ".");
        }
        int position = 0;
        for (JsonNode item : side.get("elements")) {
            position++;
            String label = item.path("name").asText("");
            label = "Item " + position + " on the " + name + (label.isBlank() ? "" : " (" + label + ")");
            if (!item.isObject() || !TYPES.contains(item.path("type").asText())) throw wrong(label + " has an unknown type.");
            String id = item.path("id").asText("");
            if (!id.matches("[A-Za-z0-9_-]{1,60}") || !ids.add(id)) throw wrong(label + " needs its own id.");
            if (item.path("name").asText("").length() > 60) throw wrong(label + ": the name is too long (60 letters at most).");
            for (String key : List.of("x", "y", "w", "h")) {
                if (!item.has(key)) throw wrong(label + " has no position or size.");
            }
            for (Iterator<String> keys = item.fieldNames(); keys.hasNext(); ) {
                String key = keys.next();
                JsonNode value = item.get(key);
                String where = label + ", " + key;
                if (NUMBERS.containsKey(key)) number(value, NUMBERS.get(key), where);
                else if (COLOURS.contains(key)) { if (!value.asText().isEmpty()) colour(value, where); }
                else if (SWITCHES.contains(key)) { if (!value.isBoolean()) throw wrong(where + " must be true or false."); }
                else if (CHOICES.containsKey(key)) { if (!CHOICES.get(key).contains(value.asText())) throw wrong(where + " is not an allowed choice."); }
                else if (key.equals("gradient")) gradient(value, where);
                else if (key.equals("path")) path(value, where);
            }
            file(item);
            words(item, label, kind);
            if (item.path("type").asText().equals("QR") && Math.min(item.path("w").asDouble(), item.path("h").asDouble()) < 12) {
                throw wrong(label + ": make the QR code at least 12 mm wide, so phones can read it.");
            }
            if (item.path("type").asText().equals("BARCODE") && item.path("w").asDouble() < ("CERTIFICATE".equals(kind) ? 66 : 36)) {
                throw wrong(label + ": make the barcode at least " + ("CERTIFICATE".equals(kind) ? 66 : 36) + " mm wide, so scanners can read it.");
            }
        }
    }

    private static void path(JsonNode lines, String where) {
        int numbers = 0;
        for (JsonNode line : lines) {
            numbers += line.size();
            if (!line.isArray() || line.size() < 6 || line.size() % 2 != 0) throw wrong(where + " is not a closed shape.");
            for (JsonNode value : line) number(value, range(0, 1000), where);
        }
        if (!lines.isArray() || numbers == 0 || numbers > 4000) throw wrong(where + " is empty or has too many points.");
    }

    private static void words(JsonNode item, String label, String kind) {
        String text = item.path("text").asText("");
        if (text.length() > 2000) throw wrong(label + ": the text is too long (2,000 letters at most).");
        if (item.path("label").asText("").length() > 60) throw wrong(label + ": the label is too long (60 letters at most).");
        Set<String> known = DesignFields.keys(kind);
        Matcher places = DesignPainter.PLACEHOLDER.matcher(text);
        while (places.find()) {
            if (!known.contains(places.group(1))) {
                throw wrong(label + ": \"{{" + places.group(1) + "}}\" is not a known detail. Pick one from the list.");
            }
        }
        if (item.path("type").asText().equals("DETAIL") && !known.contains(item.path("field").asText())) {
            throw wrong(label + ": choose which detail to show.");
        }
    }

    private static void file(JsonNode owner) {
        if (!owner.hasNonNull("fileId") || owner.get("fileId").asText().isEmpty()) return;
        try {
            java.util.UUID.fromString(owner.get("fileId").asText());
        } catch (IllegalArgumentException ex) {
            throw wrong("A picture in this design is not valid. Upload it again.");
        }
    }

    /**
     * Approved 26 Dec 2026: a card or certificate always shows whose it is. Without this, a picture of one finished
     * card used as the background gave every student the same card. Simple card settings always print the name.
     */
    public static void mustShowName(JsonNode design) {
        if (!isFree(design)) return;
        for (JsonNode item : design.path("front").path("elements")) {
            if (shown(item, design) && prints(item, "fullName")) return;
        }
        throw new BusinessRuleViolationException("DOCUMENT_DESIGN_NO_NAME",
                "This design does not show the person's name, so everyone would get the same one. "
                        + "Open the design, press \"+ Person's name\", place it on the front, and save.");
    }

    /** Easy to see and inside the page. */
    private static boolean shown(JsonNode item, JsonNode design) {
        double width = design.path("page").path("width").asDouble(), height = design.path("page").path("height").asDouble();
        double w = item.path("w").asDouble(), h = item.path("h").asDouble();
        double turn = Math.toRadians(item.path("rotation").asDouble(0)), sin = Math.abs(Math.sin(turn)), cos = Math.abs(Math.cos(turn));
        double x = item.path("x").asDouble() + w / 2, y = item.path("y").asDouble() + h / 2;
        double halfW = (w * cos + h * sin) / 2, halfH = (w * sin + h * cos) / 2;
        return item.path("visible").asBoolean(true) && item.path("opacity").asDouble(1) >= 0.5
                && x - halfW >= -0.5 && y - halfH >= -0.5 && x + halfW <= width + 0.5 && y + halfH <= height + 0.5;
    }

    private static boolean prints(JsonNode item, String field) {
        if (item.path("type").asText().equals("DETAIL")) return item.path("field").asText().equals(field);
        if (!item.path("type").asText().equals("TEXT")) return false;
        Matcher places = DesignPainter.PLACEHOLDER.matcher(item.path("text").asText(""));
        while (places.find()) if (places.group(1).equals(field)) return true;
        return false;
    }

    /** Approved 26 Dec 2026: a certificate always shows its number and a QR code, so anyone can check it is real. */
    private static void mustBeCheckable(JsonNode design) {
        boolean number = false, qr = false;
        for (JsonNode item : design.path("front").path("elements")) {
            if (!shown(item, design)) continue;
            number |= prints(item, "certificateNumber");
            qr |= item.path("type").asText().equals("QR");
        }
        if (!number) throw wrong("Show the certificate number on the front, inside the page. Without it nobody can check the certificate.");
        if (!qr) throw wrong("Show the QR code on the front, inside the page. Without it nobody can check the certificate.");
    }

    private static void colour(JsonNode value, String where) {
        if (!COLOUR.matcher(value.asText()).matches()) throw wrong(where + " must be a colour like #102A56.");
    }

    private static void gradient(JsonNode value, String where) {
        if (!value.isArray() || value.size() > 5 || value.size() == 1) throw wrong(where + " must have 2 to 5 colours.");
        value.forEach(colour -> colour(colour, where));
    }

    private static void number(JsonNode value, double[] range, String where) {
        if (!value.isNumber() || value.asDouble() < range[0] || value.asDouble() > range[1]) {
            throw wrong(where + " must be a number from " + SvgSurface.number(range[0]) + " to " + SvgSurface.number(range[1]) + ".");
        }
    }
}
