package com.edu360.api.imports;
import java.time.Instant;import java.util.UUID;import jakarta.persistence.Column;import jakarta.persistence.EmbeddedId;import jakarta.persistence.Entity;import jakarta.persistence.Table;
import lombok.AllArgsConstructor;import lombok.Builder;import lombok.Getter;import lombok.NoArgsConstructor;import lombok.Setter;
@Entity @Table(schema="app",name="import_sign_in_sheet") @Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class ImportSignInSheet {
 @EmbeddedId private ImportJobId id;@Column(name="requesting_user_id",nullable=false) private UUID requestingUserId;
 @Column(name="status",nullable=false) private String status;@Column(name="expires_at",nullable=false) private Instant expiresAt;
 @Column(name="downloaded_at") private Instant downloadedAt;@Column(name="created_at",nullable=false) private Instant createdAt;
 @Column(name="created_by",nullable=false) private UUID createdBy;@Column(name="updated_at",nullable=false) private Instant updatedAt;
 @Column(name="updated_by",nullable=false) private UUID updatedBy;@Column(name="row_version",nullable=false) private Integer rowVersion;
}
