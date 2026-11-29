package com.edu360.api.documents;

import java.time.Instant;
import java.util.UUID;

public record StudentDocumentResponse(UUID id, UUID documentTypeId, UUID fileId, String status,
        String rejectionReason, String scanStatus, boolean seenInPerson, String seenByName,
        Instant seenAt, Instant verifiedAt) {
    public static StudentDocumentResponse from(StudentDocument d) {
        return new StudentDocumentResponse(d.getStudentDocumentId(), d.getStudentDocumentTypeId(),
                d.getFileId(), d.getStatus(), d.getRejectionReason(), d.getScanStatus(),
                d.isSeenInPerson(), d.getSeenByName(), d.getSeenAt(), d.getVerifiedAt());
    }
}
