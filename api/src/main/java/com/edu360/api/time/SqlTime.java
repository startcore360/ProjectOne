package com.edu360.api.time;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;

/**
 * WHAT: converts an Instant to a value the PostgreSQL JDBC driver can bind.
 * WHY: the driver cannot infer an SQL type for java.time.Instant when it is passed to JdbcTemplate or
 * NamedParameterJdbcTemplate (live failure "Can't infer the SQL type"). JPA entities are not affected,
 * because Hibernate converts. Use this helper for every raw JDBC bind of an Instant.
 */
public final class SqlTime {
    private SqlTime() {}

    public static OffsetDateTime utc(Instant value) {
        return value == null ? null : value.atOffset(ZoneOffset.UTC);
    }

    public static OffsetDateTime nowUtc() {
        return OffsetDateTime.now(ZoneOffset.UTC);
    }
}
