import { useCallback, useState } from "react";
import { useAppSelector } from "../../../store/hooks";
import { roleDashboardByCode } from "../../role-previews/roleDashboardCatalog";
import {
  StudentDashboard,
  GenericWorkspace,
  RoleWorkspace,
} from "../components";
import { GuardianChildSwitcher } from "../../user-management/components/common/GuardianChildSwitcher";
import { PageHeader } from "../../../design-system/components";
import ApplicantPortalPage from "../../admissions/pages/ApplicantPortalPage";
import { renderGreeting, formatGreetingName } from "../../../utils/greeting";
import { useSupportSession } from "../../support/useSupportSession";
import { SupportSessionDashboard } from "../../support/SupportSessionDashboard";

export { StudentDashboard };

const CHILD_KEY = "edu360.guardian.selectedChild";

export default function DashboardPage() {
  const { isSupportSession, session, endSupportSession } = useSupportSession();
  const user = useAppSelector((s) => s.auth.user);
  const name = formatGreetingName(user?.displayName) || "there";
  // UX-34: the parent's chosen child stays chosen when they move between the parent pages (this tab only).
  const [selectedChildId, setSelectedChildIdState] = useState(() => {
    try { return sessionStorage.getItem(CHILD_KEY) ?? ""; } catch { return ""; }
  });
  const setSelectedChildId = useCallback((id: string) => {
    setSelectedChildIdState(id);
    try { sessionStorage.setItem(CHILD_KEY, id); } catch { /* storage unavailable: keep it in memory only */ }
  }, []);

  if (isSupportSession) {
    return <SupportSessionDashboard session={session} onEndSession={endSupportSession} />;
  }

  if (user?.userType === "APPLICANT") {
    return <ApplicantPortalPage />;
  }

  if (user?.userType === "STUDENT") {
    return <StudentDashboard name={name} tenantId={user.tenantId ?? ""} roleCode={user.roleCode} />;
  }

  if (user?.userType === "GUARDIAN") {
    return <div className="app-page">
      <PageHeader title={renderGreeting(user.displayName)} description="See how your child is doing: attendance, results, fees and school updates, all in one place." />
      <GuardianChildSwitcher tenantId={user.tenantId ?? ""} value={selectedChildId} onChange={setSelectedChildId} />
    </div>;
  }

  if (user?.roleCode && roleDashboardByCode(user.roleCode)) {
    return <RoleWorkspace name={name} roleCode={user.roleCode} />;
  }

  return <GenericWorkspace name={name} userType={user?.userType ?? "SYSTEM"} roleName={user?.roleName ?? null} />;
}
