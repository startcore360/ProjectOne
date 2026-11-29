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

    @Query("select count(d) from StudentDocument d where d.tenantId=:tenantId and d.institutionId=:institutionId and d.status <> 'VERIFIED'")
    long countPending(@Param("tenantId") UUID tenantId, @Param("institutionId") UUID institutionId);
}
