package com.edu360.api.documents;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(schema = "app", name = "student_document")
@Getter
@Setter
@NoArgsConstructor
public class StudentDocument {
    @Id
    @Column(name = "student_document_id")
    private UUID studentDocumentId;
    @Column(name = "tenant_id", nullable = false)
    private UUID tenantId;
    @Column(name = "institution_id", nullable = false)
    private UUID institutionId;
    @Column(name = "student_profile_id", nullable = false)
    private UUID studentProfileId;
    @Column(name = "student_document_type_id", nullable = false)
    private UUID studentDocumentTypeId;
    @Column(name = "file_id")
    private UUID fileId;
    @Column(nullable = false)
    private String status;
    @Column(name = "rejection_reason")
    private String rejectionReason;
    @Column(name = "scan_status", nullable = false)
    private String scanStatus;
    @Column(name = "seen_in_person", nullable = false)
    private boolean seenInPerson;
    @Column(name = "seen_by_name")
    private String seenByName;
    @Column(name = "seen_at")
    private Instant seenAt;
    @Column(name = "verified_by")
    private UUID verifiedBy;
    @Column(name = "verified_at")
    private Instant verifiedAt;
    @Column(name = "created_at", insertable = false, updatable = false)
    private Instant createdAt;
    @Column(name = "created_by", nullable = false)
    private UUID createdBy;
    @Column(name = "updated_at", insertable = false, updatable = false)
    private Instant updatedAt;
    @Column(name = "updated_by", nullable = false)
    private UUID updatedBy;
    @Column(name = "row_version", insertable = false, updatable = false)
    private Integer rowVersion;
}
