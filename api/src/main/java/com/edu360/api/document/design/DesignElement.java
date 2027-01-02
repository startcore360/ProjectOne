package com.edu360.api.document.design;

import java.util.ArrayList;
import java.util.List;

import com.fasterxml.jackson.databind.JsonNode;

/**
 * One item on a card or certificate (text, photo, QR code, shape...). A thin reader over the saved JSON, so a new
 * setting never needs a new class. Positions and sizes are millimetres from the top left corner of the page;
 * font sizes are points.
 */
public record DesignElement(JsonNode json) {
    public String id() { return text("id", ""); }
    public String type() { return text("type", ""); }
    public double x() { return number("x", 0); }
    public double y() { return number("y", 0); }
    public double w() { return number("w", 10); }
    public double h() { return number("h", 10); }

    public double number(String key, double fallback) {
        JsonNode value = json.path(key);
        return value.isNumber() ? value.asDouble() : fallback;
    }

    public String text(String key, String fallback) {
        JsonNode value = json.path(key);
        return value.isTextual() ? value.asText() : fallback;
    }

    public boolean flag(String key, boolean fallback) {
        JsonNode value = json.path(key);
        return value.isBoolean() ? value.asBoolean() : fallback;
    }

    public List<String> colours(String key) {
        List<String> result = new ArrayList<>();
        json.path(key).forEach(item -> result.add(item.asText()));
        return result;
    }
}
