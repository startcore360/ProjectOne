import { useEffect, useState } from "react";
import { useAppSelector } from "../../../store/hooks";
import { institutionService } from "../api/institutionService";

// One lookup per tenant per page load. Value is "" when the tenant has several institutions.
const onlyInstitutionByTenant = new Map<string, string>();

/**
 * The institution a page should work on.
 *
 * 1. A role assigned to one institution (Principal, institution Admin, teacher) carries that institution.
 * 2. The owner of a standalone school or college is assigned to the whole tenant, so their role carries
 *    none. A standalone tenant has exactly one institution, so that one is used. Before this, every page
 *    that read only the role's institution showed "no institution" to the owner.
 * 3. A university group has many institutions and a tenant-wide role: "" is returned and the page keeps
 *    asking which one (InstitutionPicker).
 */
export function useActiveInstitutionId(): string {
  const roleInstitutionId = useAppSelector(
    (s) => s.tenantPermissions?.current?.institutionId ?? "",
  );
  const tenantId = useAppSelector((s) => s.auth.user?.tenantId ?? "");
  // The answer fetched by this hook, keyed by tenant; a cached answer is read straight from the cache.
  const [fetched, setFetched] = useState<{ tenantId: string; id: string } | null>(null);
  const onlyInstitutionId =
    onlyInstitutionByTenant.get(tenantId) ?? (fetched?.tenantId === tenantId ? fetched.id : "");

  useEffect(() => {
    if (roleInstitutionId || !tenantId) return undefined;
    if (onlyInstitutionByTenant.has(tenantId)) return undefined;
    let active = true;
    institutionService
      .listInstitutions(tenantId)
      .then((res) => {
        const items = res?.items ?? [];
        const id = items.length === 1 ? items[0].institutionId : "";
        onlyInstitutionByTenant.set(tenantId, id);
        if (active) setFetched({ tenantId, id });
      })
      .catch(() => {
        // Leave it empty; the page shows its own "no institution" message and the person can retry.
      });
    return () => {
      active = false;
    };
  }, [roleInstitutionId, tenantId]);

  return roleInstitutionId || onlyInstitutionId;
}
