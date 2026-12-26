package com.edu360.api.document.design;

import java.util.List;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

/** Small helper to write a design in Java. Produces exactly the JSON the design screen saves. */
final class DesignBuilder {
    static final ObjectMapper JSON = new ObjectMapper();
    private final ObjectNode root = JSON.createObjectNode();
    private ArrayNode elements;
    private int next = 1;

    DesignBuilder(String kind, double width, double height, double cornerRadius) {
        root.put("version", 2).put("kind", kind);
        root.putObject("page").put("width", round(width)).put("height", round(height)).put("radius", round(cornerRadius));
        side("front", "#FFFFFF");
        root.putNull("back");
    }

    DesignBuilder side(String side, String fill) {
        ObjectNode page = root.putObject(side);
        page.put("fill", fill);
        elements = page.putArray("elements");
        return this;
    }

    Item add(String type, String name, double x, double y, double w, double h) {
        ObjectNode node = elements.addObject();
        node.put("id", "e" + next++).put("type", type).put("name", name)
                .put("x", round(x)).put("y", round(y)).put("w", round(w)).put("h", round(h));
        return new Item(node);
    }

    ObjectNode build() { return root; }

    private static double round(double value) { return Math.round(value * 1000) / 1000.0; }

    record Item(ObjectNode node) {
        Item set(String key, String value) { if (value != null) node.put(key, value); return this; }
        Item set(String key, double value) { node.put(key, round(value)); return this; }
        Item set(String key, boolean value) { node.put(key, value); return this; }
        Item gradient(List<String> colours, double angle) {
            ArrayNode list = node.putArray("gradient");
            colours.forEach(list::add);
            node.put("gradientAngle", angle);
            return this;
        }
        Item text(String text, String font, String weight, double size, String colour, String align, String valign) {
            node.put("text", text).put("font", font).put("weight", weight).put("size", round(size)).put("color", colour)
                    .put("align", align).put("valign", valign);
            return this;
        }
        Item detail(String field, String label, String font, double size, String colour, double labelSize, String labelColour) {
            node.put("field", field).put("label", label).put("font", font).put("weight", "BOLD").put("size", round(size))
                    .put("color", colour).put("labelSize", round(labelSize)).put("labelColor", labelColour)
                    .put("align", "left");
            return this;
        }
    }
}
