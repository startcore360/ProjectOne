package com.edu360.api.files;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * ClamAV clamd INSTREAM adapter. A scanner transport/protocol failure returns PENDING;
 * the file remains hidden and the scheduled retry job scans it when the service recovers.
 */
@Component
@ConditionalOnProperty(prefix = "files.scanner.clamav", name = "enabled", havingValue = "true")
public class ClamAvFileScanner implements FileScanner {
    private static final Logger log = LoggerFactory.getLogger(ClamAvFileScanner.class);
    private static final int CHUNK_BYTES = 8192;
    private static final int MAX_RESPONSE_BYTES = 1024;
    private final String host;
    private final int port;
    private final int connectTimeoutMs;
    private final int readTimeoutMs;

    public ClamAvFileScanner(
            @Value("${files.scanner.clamav.host:127.0.0.1}") String host,
            @Value("${files.scanner.clamav.port:3310}") int port,
            @Value("${files.scanner.clamav.connect-timeout-ms:2000}") int connectTimeoutMs,
            @Value("${files.scanner.clamav.read-timeout-ms:10000}") int readTimeoutMs) {
        this.host = host;
        this.port = port;
        this.connectTimeoutMs = connectTimeoutMs;
        this.readTimeoutMs = readTimeoutMs;
    }

    @Override
    public ScanResult scan(byte[] content) {
        if (content == null) throw new IllegalArgumentException("File content is required for scanning.");
        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress(host, port), connectTimeoutMs);
            socket.setSoTimeout(readTimeoutMs);
            try (DataOutputStream output = new DataOutputStream(socket.getOutputStream());
                    DataInputStream input = new DataInputStream(socket.getInputStream())) {
                output.write("zINSTREAM\0".getBytes(StandardCharsets.US_ASCII));
                int offset = 0;
                while (offset < content.length) {
                    int length = Math.min(CHUNK_BYTES, content.length - offset);
                    output.writeInt(length);
                    output.write(content, offset, length);
                    offset += length;
                }
                output.writeInt(0);
                output.flush();

                String response = readResponse(input);
                if (response.endsWith(": OK")) return ScanResult.CLEAN;
                if (response.endsWith(" FOUND")) return ScanResult.INFECTED;
                log.warn("Malware scanner returned an unrecognized response; file remains PENDING.");
                return ScanResult.PENDING;
            }
        } catch (IOException | IllegalArgumentException ex) {
            log.warn("Malware scanning service is unavailable; file remains PENDING.");
            return ScanResult.PENDING;
        }
    }

    private static String readResponse(DataInputStream input) throws IOException {
        byte[] response = new byte[MAX_RESPONSE_BYTES];
        int length = 0;
        while (length < response.length) {
            int value = input.read();
            if (value == -1 || value == 0 || value == '\n') break;
            response[length++] = (byte) value;
        }
        if (length == 0 || length == response.length) {
            throw new IOException("Invalid ClamAV response.");
        }
        return new String(response, 0, length, StandardCharsets.US_ASCII).trim();
    }


}
