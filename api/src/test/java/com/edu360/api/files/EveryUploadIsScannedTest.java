package com.edu360.api.files;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;

/**
 * Approved 26 Dec 2026: every file that people send is checked for viruses before it is used.
 * This reads our own source, so a new upload that saves or takes a file without the scanner fails the build.
 */
class EveryUploadIsScannedTest {
    private static final Path SOURCE = Path.of("src/main/java/com/edu360/api");
    /** Files made by this server itself, not sent by a person. */
    private static final Set<String> OWN_OUTPUT = Set.of("ExportJob.java");
    private static final List<String> CHECKED_BY = List.of("FileScanner", "SafeUpload");

    @Test
    void whoeverStoresAFileChecksItFirst() throws IOException {
        List<String> unchecked = sources().filter(file -> text(file).matches("(?s).*\\b(storage|fileStorage|localFileStorage)\\.store\\(.*"))
                .filter(file -> !OWN_OUTPUT.contains(file.getFileName().toString()))
                .filter(file -> CHECKED_BY.stream().noneMatch(text(file)::contains))
                .map(file -> file.getFileName().toString()).toList();
        assertEquals(List.of(), unchecked, "These save a file without a virus check");
    }

    @Test
    void whoeverTakesAFileHandsItToACheckedService() throws IOException {
        List<String> open = sources().filter(file -> text(file).contains("@RequestPart(\"file\") MultipartFile")
                        || text(file).contains("@RequestParam(\"file\") MultipartFile"))
                .filter(file -> text(file).matches("(?s).*\\bfile\\.transferTo\\(.*") || text(file).contains("Files.write(") || text(file).contains("Files.copy("))
                .map(file -> file.getFileName().toString()).toList();
        assertEquals(List.of(), open, "These controllers save a file themselves");
        assertTrue(sources().filter(file -> text(file).contains("MultipartFile")).count() >= 10, "The upload places were found");
    }

    private static Stream<Path> sources() throws IOException {
        try (Stream<Path> files = Files.walk(SOURCE)) {
            return files.filter(file -> file.toString().endsWith(".java")).toList().stream();
        }
    }

    private static String text(Path file) {
        try {
            return Files.readString(file);
        } catch (IOException unreadable) {
            throw new IllegalStateException(unreadable);
        }
    }
}
