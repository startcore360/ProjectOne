package com.edu360.api.documents;

/** Virus-scanning boundary. A missing provider must never be treated as a clean result. */
public interface FileScanner {
    enum Result { NOT_CONFIGURED, PENDING, CLEAN, INFECTED, SCAN_FAILED }
    Result scan(String storageKey, String contentType, long sizeBytes);
}
