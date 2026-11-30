package com.edu360.api.guardian;

import java.util.UUID;

import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.identity.StudentProfile;

/**
 * Re-checks the authenticated guardian's current ACTIVE link before every child-specific read.
 * Implementations must derive the guardian identity from TenantPrincipal, never from request data.
 * Callers must still authorize the requested domain action at the returned child's institution
 * before reading fees, attendance, results or notices.
 */
public interface GuardianChildReadGuard {

    StudentProfile requireActiveGuardianChild(
            UUID tenantId,
            TenantPrincipal principal,
            UUID requestedStudentProfileId);
}
