package com.edu360.api.rbac.dto;

import java.util.UUID;

/**
 * WHAT: the request body of the three USER_PASSWORD_RESET_UNLOCK operations (password-reset, unlock,
 * temporary-password reveal).
 *
 * HOW: institutionId present -> the check runs at RbacScope.institution(institutionId), exactly as
 * before (the spec's "Own institution" row, sql/05_ref_data.sql 455-459). institutionId absent ->
 * the check runs at RbacScope.tenant(), and UserGovernanceGuard.checkTenantScopedTargetAuthority then
 * accepts only a target whose every ACTIVE assignment is TENANT-scope (QA S8: Management, Governing
 * body approver, Vice Chancellor and Data protection contact accounts belong to no institution, so
 * no institution-scoped reset could ever reach them).
 *
 * WHY a separate type from InstitutionScopeRequest: a tenant-scope deactivation is limited to the owner Admin
 * (TPA-24); a tenant-scope password reset is not.
 */
public record PasswordScopeRequest(UUID institutionId) {
}
