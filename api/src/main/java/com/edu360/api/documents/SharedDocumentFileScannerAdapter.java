package com.edu360.api.documents;

import org.springframework.stereotype.Component;

import com.edu360.api.files.FileStorage;

/** Bridges the student-document scanning port to the shared ClamAV-backed file scanner. */
@Component
public class SharedDocumentFileScannerAdapter implements FileScanner {
    private final FileStorage storage;
    private final com.edu360.api.files.FileScanner scanner;

    public SharedDocumentFileScannerAdapter(FileStorage storage, com.edu360.api.files.FileScanner scanner) {
        this.storage = storage;
        this.scanner = scanner;
    }

    @Override
    public Result scan(String storageKey, String contentType, long sizeBytes) {
        try {
            return switch (scanner.scan(storage.read(storageKey))) {
                case CLEAN -> Result.CLEAN;
                case INFECTED -> Result.INFECTED;
                case PENDING -> Result.PENDING;
            };
        } catch (RuntimeException ex) {
            return Result.SCAN_FAILED;
        }
    }
}
