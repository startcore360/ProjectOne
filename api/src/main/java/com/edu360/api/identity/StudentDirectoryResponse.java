package com.edu360.api.identity;

import java.util.UUID;

/** Directory-safe fields only. Sensitive medical/category/quota fields are never present here. */
public record StudentDirectoryResponse(UUID id, UUID institutionId, String admissionNumber, String name, String status) {
    public static StudentDirectoryResponse from(StudentProfile s) {
        return new StudentDirectoryResponse(s.getStudentProfileId(), s.getInstitutionId(), s.getStudentCode(), s.getFullName(), s.getStatus());
    }
}
