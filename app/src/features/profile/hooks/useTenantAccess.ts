import { useAppSelector } from "../../../store/hooks";

export function useTenantAccess() {
  const stored = useAppSelector((state) => state.tenantPermissions.current);
  const authTenantId = useAppSelector((state) => state.auth?.user?.tenantId);
  // FE-SECURITY-012: permissions that belong to another tenant are never used for this one.
  const permissions = stored && (!authTenantId || !stored.tenantId || stored.tenantId === authTenantId) ? stored : null;
  const loading = useAppSelector((state) => state.tenantPermissions.loading);
  const error = useAppSelector((state) => state.tenantPermissions.error);
  const can = (action: string) => permissions?.allowedActions.includes(action) ?? false;
  const canAny = (actions: readonly string[]) => actions.some(can);
  return { can, canAny, loading, error, permissions };
}
