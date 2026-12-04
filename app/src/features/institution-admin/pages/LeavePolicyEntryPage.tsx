import { useEffect, useState } from "react";
import { Navigate } from "react-router-dom";
import { PageHeader, Spinner } from "../../../design-system/components";
import { useAppSelector } from "../../../store/hooks";
import { institutionService, type InstitutionItem } from "../api/institutionService";
import { InstitutionPicker } from "../components/InstitutionPicker";
import { useActiveInstitutionId } from "../hooks/useActiveInstitutionId";

/**
 * The menu's "Leave policy" link. The policy page belongs to one institution, so this opens it for the
 * admin's own institution straight away, or asks which one when the admin looks after several.
 */
export default function LeavePolicyEntryPage() {
  const tenantId = useAppSelector((state) => state.auth.user?.tenantId ?? "");
  const activeInstitutionId = useActiveInstitutionId();
  const [institutions, setInstitutions] = useState<InstitutionItem[] | null>(null);
  const [picked, setPicked] = useState("");

  useEffect(() => {
    if (activeInstitutionId || !tenantId) return undefined;
    let active = true;
    institutionService.listInstitutions(tenantId)
      .then((res) => { if (active) setInstitutions(res?.items ?? []); })
      .catch(() => { if (active) setInstitutions([]); });
    return () => { active = false; };
  }, [activeInstitutionId, tenantId]);

  const target = activeInstitutionId || picked || (institutions?.length === 1 ? institutions[0].institutionId : "");
  if (target) return <Navigate to={`/university/institutions/${target}/leave-policy`} replace />;

  return (
    <div className="app-page">
      <PageHeader title="Leave policy" description="Choose the institution whose leave rules you want to set." />
      {institutions === null
        ? <Spinner label="Finding your institution…" />
        : institutions.length === 0
          ? <p>No institution was found for your account.</p>
          : <InstitutionPicker id="leave-policy-institution" institutions={institutions} value={picked} onChange={setPicked} />}
    </div>
  );
}
