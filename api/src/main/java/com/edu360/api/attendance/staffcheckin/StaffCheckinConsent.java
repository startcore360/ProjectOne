package com.edu360.api.attendance.staffcheckin;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * Maps app.staff_checkin_consent (sql/113_v41_staff_checkin_consent_and_retention.sql): the consent a
 * staff member gave, per institution and consent text version, before self-check-in collects their
 * photo and location. Append-only: insert once, never updated (fn_checkin_consent_guard, and edu_app
 * holds no UPDATE/DELETE privilege). A new consent text version is a new row.
 */
@Entity
@Table(schema = "app", name = "staff_checkin_consent")
@IdClass(StaffCheckinConsent.Pk.class)
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class StaffCheckinConsent {

    @Id
    @Column(name = "tenant_id")
    private UUID tenantId;

    @Id
    @Column(name = "staff_checkin_consent_id")
    private UUID staffCheckinConsentId;

    @Column(name = "staff_user_id", nullable = false, updatable = false)
    private UUID staffUserId;

    @Column(name = "institution_id", nullable = false, updatable = false)
    private UUID institutionId;

    @Column(name = "consent_text_version", nullable = false, updatable = false)
    private String consentTextVersion;

    @Column(name = "consented_at", nullable = false, updatable = false)
    private Instant consentedAt;

    @Column(name = "created_at", insertable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "created_by", nullable = false, updatable = false)
    private UUID createdBy;

    @Column(name = "updated_at", insertable = false, updatable = false)
    private Instant updatedAt;

    @Column(name = "updated_by", nullable = false, updatable = false)
    private UUID updatedBy;

    @Column(name = "row_version", insertable = false, updatable = false)
    private Integer rowVersion;

    @Getter
    @Setter
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Pk implements java.io.Serializable {
        private UUID tenantId;
        private UUID staffCheckinConsentId;

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof Pk other)) return false;
            return java.util.Objects.equals(tenantId, other.tenantId)
                    && java.util.Objects.equals(staffCheckinConsentId, other.staffCheckinConsentId);
        }

        @Override
        public int hashCode() {
            return java.util.Objects.hash(tenantId, staffCheckinConsentId);
        }
    }
}
