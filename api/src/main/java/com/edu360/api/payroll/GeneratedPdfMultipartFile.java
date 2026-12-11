package com.edu360.api.payroll;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;

import org.springframework.web.multipart.MultipartFile;

/** In-memory MultipartFile adapter so generated PDFs use the existing FileService upload pipeline. */
final class GeneratedPdfMultipartFile implements MultipartFile {
    private final String filename;
    private final byte[] bytes;

    GeneratedPdfMultipartFile(String filename, byte[] bytes) {
        this.filename = filename;
        this.bytes = bytes.clone();
    }

    @Override public String getName() { return "file"; }
    @Override public String getOriginalFilename() { return filename; }
    @Override public String getContentType() { return "application/pdf"; }
    @Override public boolean isEmpty() { return bytes.length == 0; }
    @Override public long getSize() { return bytes.length; }
    @Override public byte[] getBytes() { return bytes.clone(); }
    @Override public InputStream getInputStream() { return new ByteArrayInputStream(bytes); }
    @Override public void transferTo(File dest) throws IOException { java.nio.file.Files.write(dest.toPath(), bytes); }
}
