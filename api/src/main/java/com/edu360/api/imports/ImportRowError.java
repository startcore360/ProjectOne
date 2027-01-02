package com.edu360.api.imports;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * Entity representing an invalid row from an import job in app.import_row_error.
 * Kept to fix and add later [Rule MD-27].
 */
@Entity
@Table(schema = "app", name = "import_row_error")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ImportRowError {

    @EmbeddedId
    private ImportRowErrorId id;

    @Column(name = "import_job_id", nullable = false)
    private UUID importJobId;

    @Column(name = "row_number", nullable = false)
    private int rowNumber;

    @Column(name = "field_name")
    private String fieldName;

    @Column(name = "error_code", nullable = false)
    private String errorCode;

    @Column(name = "error_message", nullable = false)
    private String errorMessage;

    @org.hibernate.annotations.JdbcTypeCode(org.hibernate.type.SqlTypes.JSON)
    @Column(name = "row_data", columnDefinition = "jsonb")
    private String rowData;

    /**
     * rowData that names the person, e.g. {"fullName":"Asha Rao"}, so the problem list can say whose row it is.
     * Only the name: never IDs or contact details (the column must stay "ID numbers masked").
     */
    public static String nameData(String fullName) {
        if (fullName == null || fullName.isBlank()) return "{}";
        String name = fullName.trim();
        if (name.length() > 150) name = name.substring(0, 150);
        return "{\"fullName\":\"" + escape(name) + "\"}";
    }

    /** One problem in a row: the column it is about and what to change. */
    public record Problem(String field, String message) {}

    /** The database keeps error_message to 500 characters (ck_import_row_error_error_message). */
    public static final int MAX_MESSAGE = 500;

    /**
     * Adds every problem of the row to its rowData, as {"problems":[{"field":..,"message":..}]}. A row can have
     * several problems, and error_message holds only 500 characters, so the full list lives here (jsonb has no
     * limit) and the screen shows each one; error_message keeps a summary for anything that reads only that.
     */
    public static String withProblems(String json, java.util.List<Problem> problems) {
        String base = json == null || json.isBlank() ? "{}" : json.trim();
        if (problems == null || problems.isEmpty()) return base;
        StringBuilder out = new StringBuilder(base.substring(0, base.length() - 1));
        if (base.length() > 2) out.append(',');
        out.append("\"problems\":[");
        for (int i = 0; i < problems.size(); i++) {
            if (i > 0) out.append(',');
            out.append("{\"field\":\"").append(escape(problems.get(i).field()))
                    .append("\",\"message\":\"").append(escape(problems.get(i).message())).append("\"}");
        }
        return out.append("]}").toString();
    }

    /** Text cut to fit a column, ending in "…" when it was cut. */
    public static String clip(String value, int max) {
        if (value == null) return null;
        return value.length() <= max ? value : value.substring(0, max - 1) + "…";
    }

    private static String escape(String value) {
        if (value == null) return "";
        StringBuilder json = new StringBuilder();
        for (char c : value.toCharArray()) {
            if (c == '"' || c == '\\') json.append('\\').append(c);
            else if (c < 0x20) json.append(String.format("\\u%04x", (int) c));
            else json.append(c);
        }
        return json.toString();
    }

    @Column(name = "fixed_at")
    private Instant fixedAt;

    @Column(name = "created_at")
    private Instant createdAt;

    @Column(name = "created_by", nullable = false)
    private UUID createdBy;

    @Column(name = "updated_at")
    private Instant updatedAt;

    @Column(name = "updated_by", nullable = false)
    private UUID updatedBy;

    /** Starts at 1: the column is NOT NULL, and most callers never set it (staff and user imports failed on any bad row). */
    @Column(name = "row_version", nullable = false)
    @Builder.Default
    private Integer rowVersion = 1;
}
