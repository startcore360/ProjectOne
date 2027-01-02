package com.edu360.api.config;

import org.springframework.boot.jackson.JacksonComponent;
import tools.jackson.core.JsonGenerator;
import tools.jackson.databind.SerializationContext;
import tools.jackson.databind.ValueSerializer;

/**
 * WHAT: writes a SQL DATE column ({@link java.sql.Date}) to JSON as a plain day, "2026-12-10".
 * WHY: Jackson's default turns it into a UTC moment ("2026-12-09T18:30:00.000Z" for India), so screens
 *      showed the day before (QA-042 admission dates, QA-049 library due date). A DATE has no time zone,
 *      so it must never be shifted.
 * HOW: {@code toLocalDate()} reads the date in the same zone the JDBC driver built it in, so the day is exact.
 * SAFE: only {@code java.sql.Date}. Timestamps ({@code java.sql.Timestamp}, Instant, OffsetDateTime) are unchanged,
 *       and screens that cut the first 10 characters of a date still work.
 */
@JacksonComponent
public class SqlDateJsonSerializer extends ValueSerializer<java.sql.Date> {

    @Override
    public void serialize(java.sql.Date value, JsonGenerator gen, SerializationContext ctxt) {
        gen.writeString(value.toLocalDate().toString());
    }

    @Override
    public Class<?> handledType() {
        return java.sql.Date.class;
    }
}
