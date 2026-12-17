package com.edu360.api.security;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Removes expired rate-limit counters through the shared platform database function. */
@Component
public class RateLimitBucketCleanupJob {
    private static final Logger log = LoggerFactory.getLogger(RateLimitBucketCleanupJob.class);
    private final RateLimitService rateLimits;

    public RateLimitBucketCleanupJob(RateLimitService rateLimits) {
        this.rateLimits = rateLimits;
    }

    @Scheduled(cron = "0 */30 * * * *", zone = "UTC")
    public void removeExpiredBuckets() {
        long removed = rateLimits.cleanupExpiredBuckets();
        log.info("Expired rate-limit buckets removed: {}", removed);
    }
}
