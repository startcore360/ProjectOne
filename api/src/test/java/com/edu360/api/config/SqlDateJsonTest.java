package com.edu360.api.config;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TimeZone;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.cfg.DateTimeFeature;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.module.SimpleModule;

/** A school in India (UTC+05:30) must see the same calendar day the database holds (QA-042, QA-049). */
class SqlDateJsonTest {
    private TimeZone saved;

    @BeforeEach void zone() { saved = TimeZone.getDefault(); TimeZone.setDefault(TimeZone.getTimeZone("Asia/Kolkata")); }
    @AfterEach void restore() { TimeZone.setDefault(saved); }

    private static JsonMapper mapper() {
        return JsonMapper.builder()
                .disable(DateTimeFeature.WRITE_DATES_AS_TIMESTAMPS)
                .addModule(new SimpleModule().addSerializer(java.sql.Date.class, new SqlDateJsonSerializer()))
                .build();
    }

    @Test void sqlDateIsWrittenAsPlainDayWithoutShift() {
        assertEquals("{\"d\":\"2026-12-10\"}", mapper().writeValueAsString(Map.of("d", java.sql.Date.valueOf("2026-12-10"))));
    }

    @Test void firstAndLastDayOfYearKeepTheirDay() {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("a", java.sql.Date.valueOf("2026-01-01"));
        row.put("b", java.sql.Date.valueOf("2026-12-31"));
        assertEquals("{\"a\":\"2026-01-01\",\"b\":\"2026-12-31\"}", mapper().writeValueAsString(row));
    }

    @Test void momentsAreNotTouched() {
        assertEquals("{\"t\":\"2026-12-10T08:00:00Z\"}", mapper().writeValueAsString(Map.of("t", Instant.parse("2026-12-10T08:00:00Z"))));
    }

    @Test void componentDeclaresItsType() {
        assertEquals(java.sql.Date.class, new SqlDateJsonSerializer().handledType());
    }
}
