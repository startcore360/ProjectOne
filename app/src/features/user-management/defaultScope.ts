import type { TenantPermissions } from "../../store/slices/tenantPermissionsSlice";
import type { ActingScope } from "./api/userManagementService";

/** The caller's own active-role scope is the default choice. Scope matching is exact on the server,
 *  so a School/College/Department-scoped role must not default to the whole organisation. Falls back to
 *  TENANT only for genuinely organisation-wide roles or before /me/permissions has loaded. */
export function defaultScopeFrom(permissions: TenantPermissions | null): ActingScope {
  if (!permissions || !permissions.scopeType || permissions.scopeType === "TENANT") {
    return { scopeType: "TENANT" };
  }
  return {
    scopeType: permissions.scopeType,
    institutionId: permissions.institutionId ?? undefined,
    departmentId: permissions.departmentId ?? undefined,
  };
}
