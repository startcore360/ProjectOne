package com.edu360.api.documents;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.Test;

import com.edu360.api.files.FileStorage;
import com.edu360.api.files.FileScanner;

class SharedDocumentFileScannerAdapterTest {
    @Test
    void mapsSharedScannerResultsWithoutFailingOpen() {
        FileStorage storage = mock(FileStorage.class);
        FileScanner scanner = mock(FileScanner.class);
        byte[] content = new byte[] { 1, 2, 3 };
        when(storage.read("opaque-key")).thenReturn(content);
        when(scanner.scan(content)).thenReturn(FileScanner.ScanResult.PENDING);
        SharedDocumentFileScannerAdapter adapter = new SharedDocumentFileScannerAdapter(storage, scanner);

        assertEquals(com.edu360.api.documents.FileScanner.Result.PENDING,
                adapter.scan("opaque-key", "application/pdf", content.length));
    }

    @Test
    void mapsInfectedFilesToQuarantineResult() {
        FileStorage storage = mock(FileStorage.class);
        FileScanner scanner = mock(FileScanner.class);
        byte[] content = new byte[] { 1, 2, 3 };
        when(storage.read("opaque-key")).thenReturn(content);
        when(scanner.scan(content)).thenReturn(FileScanner.ScanResult.INFECTED);

        assertEquals(com.edu360.api.documents.FileScanner.Result.INFECTED,
                new SharedDocumentFileScannerAdapter(storage, scanner)
                        .scan("opaque-key", "application/pdf", content.length));
    }

    @Test
    void mapsStorageOrScannerFailureToNonCleanResult() {
        FileStorage storage = mock(FileStorage.class);
        FileScanner scanner = mock(FileScanner.class);
        when(storage.read("opaque-key")).thenThrow(new IllegalStateException("storage unavailable"));

        assertEquals(com.edu360.api.documents.FileScanner.Result.SCAN_FAILED,
                new SharedDocumentFileScannerAdapter(storage, scanner)
                        .scan("opaque-key", "application/pdf", 3));
    }
}
