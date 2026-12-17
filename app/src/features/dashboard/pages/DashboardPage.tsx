import { useState } from "react";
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

export default function DashboardPage() {
  const { isSupportSession, session, endSupportSession } = useSupportSession();
  const user = useAppSelector((s) => s.auth.user);
  const name = formatGreetingName(user?.displayName) || "there";
  const [selectedChildId, setSelectedChildId] = useState("");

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
      <PageHeader title={renderGreeting(user.displayName)} description="Choose one of your children from the active guardian links verified by the institution. Attendance and published results are shown per child; fees and receipts are available only to the verified primary guardian with the existing fee permission." />
      <GuardianChildSwitcher tenantId={user.tenantId ?? ""} value={selectedChildId} onChange={setSelectedChildId} />
    </div>;
  }

  if (user?.roleCode && roleDashboardByCode(user.roleCode)) {
    return <RoleWorkspace name={name} roleCode={user.roleCode} />;
  }

  return <GenericWorkspace name={name} userType={user?.userType ?? "SYSTEM"} roleName={user?.roleName ?? null} />;
}
