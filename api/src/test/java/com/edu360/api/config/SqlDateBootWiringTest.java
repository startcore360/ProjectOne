package com.edu360.api.config;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Map;
import java.util.TimeZone;
import org.junit.jupiter.api.Test;
import org.springframework.boot.jackson.autoconfigure.JacksonAutoConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import tools.jackson.databind.json.JsonMapper;

/** Proves Spring Boot itself registers the serializer, not just a hand-built mapper. */
class SqlDateBootWiringTest {
    @Test void bootMapperWritesPlainDay() {
        TimeZone saved = TimeZone.getDefault();
        TimeZone.setDefault(TimeZone.getTimeZone("Asia/Kolkata"));
        try {
            new ApplicationContextRunner()
                    .withConfiguration(AutoConfigurations.of(JacksonAutoConfiguration.class))
                    .withBean(SqlDateJsonSerializer.class)
                    .run(ctx -> assertEquals("{\"d\":\"2026-12-10\"}",
                            ctx.getBean(JsonMapper.class).writeValueAsString(Map.of("d", java.sql.Date.valueOf("2026-12-10")))));
        } finally {
            TimeZone.setDefault(saved);
        }
    }
}
