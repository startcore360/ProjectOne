package com.edu360.api.files;

import java.nio.charset.StandardCharsets;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.annotation.Profile;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/** Says at start whether the virus scanner answers, so a missing scanner is seen before a user meets it. */
@Component
@Profile("!test")
public class FileScannerStartupCheck {
    private static final Logger log = LoggerFactory.getLogger(FileScannerStartupCheck.class);
    private final FileScanner scanner;

    public FileScannerStartupCheck(FileScanner scanner) { this.scanner = scanner; }

    @EventListener(ApplicationReadyEvent.class)
    public void check() {
        if (scanner.scan("start check".getBytes(StandardCharsets.UTF_8)) == FileScanner.ScanResult.CLEAN) {
            log.info("The virus scanner is ready.");
        } else {
            log.error("THE VIRUS SCANNER DOES NOT ANSWER. Uploads stay hidden or are refused until it works. "
                    + "Check files.scanner.clamav.* and the ClamAV service.");
        }
    }
}
