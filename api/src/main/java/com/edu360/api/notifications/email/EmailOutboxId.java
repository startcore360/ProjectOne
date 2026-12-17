package com.edu360.api.notifications.email;
import java.io.Serializable;import java.util.UUID;import jakarta.persistence.Column;import jakarta.persistence.Embeddable;import lombok.AllArgsConstructor;import lombok.EqualsAndHashCode;import lombok.Getter;import lombok.NoArgsConstructor;
@Embeddable @Getter @NoArgsConstructor @AllArgsConstructor @EqualsAndHashCode
public class EmailOutboxId implements Serializable {@Column(name="tenant_id",nullable=false)private UUID tenantId;@Column(name="email_outbox_id",nullable=false)private UUID emailOutboxId;}
