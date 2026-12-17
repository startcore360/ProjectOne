package com.edu360.api.imports.dto;

import java.util.List;

/**
 * A bulk-import template: the header row, an example row, the CSV text, and (for the guided imports) one plain
 * explanation per column, so the screen can show "what to put in each column" next to the download.
 */
public record ImportTemplateResponse(
        String importKind,
        String filename,
        List<String> headers,
        List<List<String>> sampleRows,
        String csvTemplate,
        List<ColumnGuide> columns
) {
    /** One column: its header, whether a row must fill it, what to write, and the accepted words (empty = free text). */
    public record ColumnGuide(String header, boolean required, String note, List<String> choices) {}

    public ImportTemplateResponse(String importKind, String filename, List<String> headers,
            List<List<String>> sampleRows, String csvTemplate) {
        this(importKind, filename, headers, sampleRows, csvTemplate, List.of());
    }
}
