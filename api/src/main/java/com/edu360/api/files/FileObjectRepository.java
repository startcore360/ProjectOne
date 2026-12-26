package com.edu360.api.files;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.repository.Repository;

public interface FileObjectRepository extends Repository<FileObject, FileObjectId> {
    FileObject save(FileObject fileObject);
    Optional<FileObject> findById(FileObjectId id);
    /** Institution is empty: the person's OWN photo. A photo the office uploads for someone else always has one (PersonPhotoService). */
    List<FileObject> findByIdTenantIdAndUploadedByAndInstitutionIdIsNullAndPurpose(UUID tenantId, UUID uploadedBy, String purpose);
    Optional<FileObject> findFirstByIdTenantIdAndUploadedByAndInstitutionIdIsNullAndPurposeAndStatusAndScanStatus(
            UUID tenantId, UUID uploadedBy, String purpose, String status, String scanStatus);
}
