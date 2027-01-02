package com.edu360.api.documents;

import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface StudentDocumentRepository extends JpaRepository<StudentDocument, UUID> {
    List<StudentDocument> findByTenantIdAndInstitutionIdAndStudentProfileIdOrderByCreatedAtAsc(
            UUID tenantId, UUID institutionId, UUID studentProfileId);
    java.util.Optional<StudentDocument> findByTenantIdAndInstitutionIdAndStudentDocumentId(
            UUID tenantId, UUID institutionId, UUID studentDocumentId);
    java.util.Optional<StudentDocument> findFirstByTenantIdAndInstitutionIdAndStudentProfileIdAndStudentDocumentTypeIdOrderByCreatedAtAsc(
            UUID tenantId, UUID institutionId, UUID studentProfileId, UUID studentDocumentTypeId);
    List<StudentDocument> findByTenantIdAndFileId(UUID tenantId, UUID fileId);
    long countByTenantIdAndInstitutionIdAndStatusNot(UUID tenantId, UUID institutionId, String status);

    @Query(value = """
            SELECT COUNT(*)
              FROM app.student_profile s
              CROSS JOIN app.student_document_type t
              LEFT JOIN app.student_document d
                ON d.tenant_id = s.tenant_id
               AND d.institution_id = s.institution_id
               AND d.student_profile_id = s.student_profile_id
               AND d.student_document_type_id = t.student_document_type_id
             WHERE s.tenant_id = :tenantId
               AND s.institution_id = :institutionId
               AND t.tenant_id = :tenantId
               AND t.institution_id = :institutionId
               AND t.is_active = TRUE
               AND (d.student_document_id IS NULL OR d.status <> 'VERIFIED')
            """, nativeQuery = true)
    long countPending(@Param("tenantId") UUID tenantId, @Param("institutionId") UUID institutionId);
}
