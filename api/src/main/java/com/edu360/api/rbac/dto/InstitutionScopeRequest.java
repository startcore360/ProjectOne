package com.edu360.api.rbac.dto;

import java.util.UUID;

/**
 * WHAT: the request body of USER_DEACTIVATE.
 *
 * HOW: institutionId present -> checked at RbacScope.institution(institutionId), the spec's "Own institution".
 * institutionId absent -> checked at RbacScope.tenant(), only for tenant-wide governance accounts and only for
 * the owner Admin (TPA-24, UserGovernanceGuard.requireOwnerAdmin).
 */
public record InstitutionScopeRequest(UUID institutionId) {
}
