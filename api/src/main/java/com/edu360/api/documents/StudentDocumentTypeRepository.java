package com.edu360.api.documents;

import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

public interface StudentDocumentTypeRepository extends JpaRepository<StudentDocumentType, UUID> {
    List<StudentDocumentType> findByTenantIdAndInstitutionIdOrderByDisplayOrderAsc(UUID tenantId, UUID institutionId);
    List<StudentDocumentType> findByTenantIdAndInstitutionIdAndActiveTrueOrderByDisplayOrderAsc(
            UUID tenantId, UUID institutionId);
    boolean existsByTenantIdAndInstitutionId(UUID tenantId, UUID institutionId);
    boolean existsByTenantIdAndInstitutionIdAndDocumentCode(UUID tenantId, UUID institutionId, String documentCode);
    java.util.Optional<StudentDocumentType> findByTenantIdAndInstitutionIdAndStudentDocumentTypeId(
            UUID tenantId, UUID institutionId, UUID studentDocumentTypeId);
}
