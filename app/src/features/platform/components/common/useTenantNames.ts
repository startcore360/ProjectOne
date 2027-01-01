import { useEffect, useState } from "react";
import { getAllTenants } from "../overview/platformDash";

/**
 * Names of the institutions by id, for screens whose own data only carries the id.
 * If the list cannot be read, `nameOf` says so rather than showing the raw id.
 */
export function useTenantNames() {
  const [names, setNames] = useState<Map<string, string>>(() => new Map());
  useEffect(() => {
    let active = true;
    void (async () => {
      try {
        const tenants = await getAllTenants();
        if (active) setNames(new Map(tenants.map((tenant) => [tenant.tenantId, tenant.tenantName])));
      } catch {
        // The screen still works; it shows the short fallback below.
      }
    })();
    return () => {
      active = false;
    };
  }, []);
  return (tenantId: string) => names.get(tenantId) ?? `Unknown institution (${tenantId.substring(0, 8)})`;
}
