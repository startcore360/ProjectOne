package com.edu360.api.time;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;

import org.junit.jupiter.api.Test;

class SqlTimeTest {
    @Test
    void instantBecomesUtcOffsetDateTimeTheDriverCanBind() {
        Instant now = Instant.parse("2026-12-02T10:15:30Z");
        OffsetDateTime converted = SqlTime.utc(now);
        assertEquals(ZoneOffset.UTC, converted.getOffset());
        assertEquals(now, converted.toInstant());
    }

    @Test
    void nullStaysNull() {
        assertNull(SqlTime.utc(null));
    }
}
