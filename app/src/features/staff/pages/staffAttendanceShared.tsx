import { useEffect, useState } from "react";
import { Button, ErrorState, PermissionDeniedState } from "../../../design-system/components";
import { getApiErrorMessage, getPermissionDenialDetails } from "../../../services/apiHelper";
import { institutionService, type InstitutionType } from "../../institution-admin/api/institutionService";

export function useInstitutionType(tenantId?: string, institutionId?: string) {
  const [type, setType] = useState<InstitutionType>("SCHOOL");
  useEffect(() => {
    let active = true;
    if (!tenantId || !institutionId) return () => { active = false; };
    institutionService.listInstitutions(tenantId).then((page) => {
      const item = page.items?.find((entry) => entry.institutionId === institutionId);
      if (active && item) setType(item.institutionType);
    }).catch(() => undefined);
    return () => { active = false; };
  }, [tenantId, institutionId]);
  return type;
}

export function errorState(error: unknown, retry: () => void) {
  const denied = getPermissionDenialDetails(error);
  if (denied) return <PermissionDeniedState details={denied} variant="page" />;
  return <ErrorState message={getApiErrorMessage(error)} action={<Button variant="secondary" onClick={retry}>Try again</Button>} />;
}
