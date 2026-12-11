package com.edu360.api.attendance.staffcheckin;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

public interface StaffCheckinConsentRepository
        extends JpaRepository<StaffCheckinConsent, StaffCheckinConsent.Pk> {

    /** uq_staff_checkin_consent_version: at most one row per staff member, institution and text version. */
    Optional<StaffCheckinConsent> findByTenantIdAndStaffUserIdAndInstitutionIdAndConsentTextVersion(
            UUID tenantId, UUID staffUserId, UUID institutionId, String consentTextVersion);
}
