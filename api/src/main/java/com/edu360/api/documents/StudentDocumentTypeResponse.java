package com.edu360.api.documents;

import java.util.UUID;

public record StudentDocumentTypeResponse(UUID id, String code, String name, boolean required,
        boolean active, int displayOrder) {
    public static StudentDocumentTypeResponse from(StudentDocumentType t) {
        return new StudentDocumentTypeResponse(t.getStudentDocumentTypeId(), t.getDocumentCode(),
                t.getDocumentName(), t.isRequired(), t.isActive(), t.getDisplayOrder());
    }
}
