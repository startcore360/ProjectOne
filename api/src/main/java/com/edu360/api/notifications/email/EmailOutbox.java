package com.edu360.api.notifications.email;
import java.time.Instant;import java.util.UUID;import jakarta.persistence.Column;import jakarta.persistence.EmbeddedId;import jakarta.persistence.Entity;import jakarta.persistence.Table;import lombok.AllArgsConstructor;import lombok.Builder;import lombok.Getter;import lombok.NoArgsConstructor;import lombok.Setter;
@Entity @Table(schema="app",name="email_outbox") @Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class EmailOutbox {
 @EmbeddedId private EmailOutboxId id;@Column(name="to_address",nullable=false)private String toAddress;@Column(name="template_name",nullable=false)private String templateName;
 @Column(name="payload_json",nullable=false,columnDefinition="text")private String payloadJson;@Column(name="status",nullable=false)private String status;@Column(name="attempts",nullable=false)private Integer attempts;
 @Column(name="last_error")private String lastError;@Column(name="next_attempt_at",nullable=false)private Instant nextAttemptAt;@Column(name="sent_at")private Instant sentAt;
 @Column(name="created_at",nullable=false)private Instant createdAt;@Column(name="created_by",nullable=false)private UUID createdBy;@Column(name="updated_at",nullable=false)private Instant updatedAt;@Column(name="updated_by",nullable=false)private UUID updatedBy;@Column(name="row_version",nullable=false)private Integer rowVersion;
}
