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
@Table(schema = "app", name = "student_document_type")
@Getter
@Setter
@NoArgsConstructor
public class StudentDocumentType {
    @Id
    @Column(name = "student_document_type_id")
    private UUID studentDocumentTypeId;
    @Column(name = "tenant_id", nullable = false)
    private UUID tenantId;
    @Column(name = "institution_id", nullable = false)
    private UUID institutionId;
    @Column(name = "document_code", nullable = false)
    private String documentCode;
    @Column(name = "document_name", nullable = false)
    private String documentName;
    @Column(name = "is_required", nullable = false)
    private boolean required;
    @Column(name = "is_active", nullable = false)
    private boolean active;
    @Column(name = "display_order", nullable = false)
    private int displayOrder;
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
