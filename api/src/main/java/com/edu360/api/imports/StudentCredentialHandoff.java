package com.edu360.api.imports;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.stereotype.Component;

/**
 * In-memory-only handoff for C1's sign-in sheet integration.
 * C1 should call consumeCreatedStudentCredentials(importJobId) after the C3 import completes.
 * No password is persisted, logged, or returned from an API endpoint.
 */
@Component
public class StudentCredentialHandoff {
    public record StudentCredential(String name, String admissionNumber, String temporaryPassword) {}
    private record Entry(List<StudentCredential> credentials, Instant expiresAt) {}

    private final ConcurrentHashMap<UUID, Entry> pending = new ConcurrentHashMap<>();

    public void publishCreatedStudentCredentials(UUID importJobId, List<StudentCredential> credentials) {
        pending.entrySet().removeIf(entry -> !entry.getValue().expiresAt().isAfter(Instant.now()));
        if (credentials == null || credentials.isEmpty()) return;
        pending.put(importJobId, new Entry(List.copyOf(credentials), Instant.now().plusSeconds(600)));
    }

    /** One-time, in-memory read. Calling this removes the credentials from the handoff. */
    public List<StudentCredential> consumeCreatedStudentCredentials(UUID importJobId) {
        Entry entry = pending.remove(importJobId);
        if (entry == null || !entry.expiresAt().isAfter(Instant.now())) return List.of();
        return entry.credentials();
    }
}
