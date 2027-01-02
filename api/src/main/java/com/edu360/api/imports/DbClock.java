package com.edu360.api.imports;

import java.sql.Timestamp;
import java.time.Instant;

import org.springframework.jdbc.core.JdbcTemplate;

/**
 * WHAT: the database's own "now" for the current transaction.
 * HOW: {@code select now()}, which Postgres fixes at the start of the transaction.
 * WHY: app.fn_touch stamps updated_at with that same now() on every update, and tables check updated_at >= created_at.
 * A row created with the app server's clock (Instant.now(), taken later in the transaction) and then updated in the same
 * transaction failed that check (ck_import_job_upd). Stamping created_at/updated_at with this value keeps the two equal.
 */
public final class DbClock {
    private DbClock() {}

    public static Instant now(JdbcTemplate jdbc) {
        Timestamp at = jdbc.queryForObject("select now()", Timestamp.class);
        return at == null ? Instant.now() : at.toInstant();
    }
}
