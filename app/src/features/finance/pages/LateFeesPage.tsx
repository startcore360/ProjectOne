import { useState } from "react";
import { useSearchParams } from "react-router-dom";
import { EmptyState, ErrorState, PageHeader, SkeletonTable, Tabs } from "../../../design-system/components";
import { useInstitutions } from "../../../hooks";
import { getApiErrorMessage } from "../../../services/apiHelper";
import { useAppSelector } from "../../../store/hooks";
import { InstitutionPicker } from "../../institution-admin/components/InstitutionPicker";
import { useActiveInstitutionId } from "../../institution-admin/hooks/useActiveInstitutionId";
import { LateFeeFinesPanel } from "../components/LateFeeFinesPanel";
import { LateFeeRulesPanel } from "../components/LateFeeRulesPanel";
import { LateFeeWaiversPanel } from "../components/LateFeeWaiversPanel";

const TABS = [
  { id: "fines", label: "Late fees" },
  { id: "waivers", label: "Waiver requests" },
  { id: "rules", label: "Rules" },
];

/** UD-60, UD-63: late fee rules, the unpaid fees that have a late fee, and asking to waive one. */
export default function LateFeesPage() {
  const tenantId = useAppSelector((state) => state.auth.user?.tenantId);
  const actions = useAppSelector((state) => state.tenantPermissions?.current?.allowedActions);
  const { institutions, loading, error } = useInstitutions(tenantId);
  const activeInstitutionId = useActiveInstitutionId();
  const [chosen, setChosen] = useState("");
  const [params, setParams] = useSearchParams();
  const tab = TABS.find((item) => item.id === params.get("tab"))?.id ?? "fines";
  const institutionId = chosen || activeInstitutionId || "";
  const can = (action: string) => actions?.includes(action) === true;

  return (
    <div className="app-page">
      <PageHeader title="Late fees" description="Set the late fee, see who has one, and ask to waive it." />
      <InstitutionPicker id="late-fees-institution" institutions={institutions} value={institutionId} onChange={setChosen} loading={loading} />
      <Tabs items={TABS} activeId={tab} ariaLabel="Late fees" onChange={(id) => setParams({ tab: id }, { replace: true })} />
      {tenantId && institutionId ? (
        <div role="tabpanel" id={`panel-${tab}`} key={institutionId}>
          {tab === "fines" && <LateFeeFinesPanel tenantId={tenantId} institutionId={institutionId} canAsk={can("LATE_FEE_WAIVER_REQUEST")} />}
          {tab === "waivers" && <LateFeeWaiversPanel tenantId={tenantId} institutionId={institutionId} />}
          {tab === "rules" && <LateFeeRulesPanel tenantId={tenantId} institutionId={institutionId} canEdit={can("LATE_FEE_RULES_SET")} />}
        </div>
      ) : error ? <ErrorState title="The institutions could not be loaded" message={getApiErrorMessage(error)} />
        : loading ? <SkeletonTable columns={5} rows={4} />
        : <EmptyState icon="building" title="Choose an institution" description="Late fees are kept for each school or college." />}
    </div>
  );
}
