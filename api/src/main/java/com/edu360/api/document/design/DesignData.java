package com.edu360.api.document.design;

import java.util.Map;

/**
 * The real values printed on one document. {@code fields} is keyed by {@link DesignFields}; {@code qrText} is what the
 * QR code opens; {@code images} holds the uploaded pictures of the design by file id.
 *
 * @param sample true on the design screen: empty places show a dashed box so the designer can see them.
 */
public record DesignData(Map<String, String> fields, String qrText, String barcodeText,
        DesignImage photo, DesignImage logo, Map<String, DesignImage> images, boolean sample) {
    public String field(String key) {
        String value = fields.get(key);
        return value == null ? "" : value;
    }
}
