package com.edu360.api.security;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Removes expired rate-limit counters; the database function owns the privileged table delete. */
@Component
public class RateLimitBucketCleanupJob {
    private static final Logger log = LoggerFactory.getLogger(RateLimitBucketCleanupJob.class);
    private final JdbcTemplate jdbc;

    public RateLimitBucketCleanupJob(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Scheduled(cron = "0 */30 * * * *", zone = "UTC")
    public void removeExpiredBuckets() {
        Long removed = jdbc.queryForObject("SELECT platform.fn_rate_limit_cleanup()", Long.class);
        log.info("Expired rate-limit buckets removed: {}", removed == null ? 0 : removed);
    }
}
