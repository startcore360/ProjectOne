package com.edu360.api.documents;

import java.time.Instant;
import java.util.UUID;

public record StudentDocumentResponse(UUID id, UUID documentTypeId, String documentTypeName,
        boolean required, UUID fileId, String status, String rejectionReason, String scanStatus,
        boolean seenInPerson, String seenByName, Instant seenAt, Instant verifiedAt) {
    public static StudentDocumentResponse from(StudentDocument d, StudentDocumentType type) {
        return new StudentDocumentResponse(d.getStudentDocumentId(), d.getStudentDocumentTypeId(),
                type.getDocumentName(), type.isRequired(), d.getFileId(), d.getStatus(),
                d.getRejectionReason(), d.getScanStatus(), d.isSeenInPerson(), d.getSeenByName(),
                d.getSeenAt(), d.getVerifiedAt());
    }
}
