package com.edu360.api.files;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * Fail-closed fallback used when ClamAV is disabled or not configured.
 * The upload is persisted as PENDING and the scheduled scanner job retries it;
 * downloads and C18 attachment guards keep it hidden until CLEAN.
 */
@Component
@ConditionalOnProperty(prefix = "files.scanner.clamav", name = "enabled", havingValue = "false", matchIfMissing = true)
public class PendingFileScanner implements FileScanner {
    private static final Logger log = LoggerFactory.getLogger(PendingFileScanner.class);

    @Override
    public ScanResult scan(byte[] content) {
        log.warn("Malware scanner is not configured; uploaded file remains PENDING and hidden.");
        return ScanResult.PENDING;
    }
}
