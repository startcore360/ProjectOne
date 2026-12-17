package com.edu360.api.documents;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class NotConfiguredFileScannerTest {
    @Test void defaultScannerNeverClaimsTheFileIsClean() {
        FileScanner scanner = new NotConfiguredFileScanner().fileScanner();
        assertThat(scanner.scan("opaque-key", "application/pdf", 128))
                .isEqualTo(FileScanner.Result.NOT_CONFIGURED);
    }
}
