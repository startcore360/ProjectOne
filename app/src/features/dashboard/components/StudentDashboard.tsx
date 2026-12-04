import { Icon } from "../../../components/ui/Icon";
import { PageHeader, Panel } from "../../../design-system/components";
import { renderGreeting } from "../../../utils/greeting";
import { RolePortalFeed } from "./RolePortalFeed";
import { useTenantAccess } from "../../profile/hooks/useTenantAccess";
import { EngagementStudentPanel } from "./EngagementPanels";

export interface StudentDashboardProps {
  name: string;
  tenantId: string;
  roleCode?: string | null;
}

/**
 * Student Today workspace. Each feed is independently loaded and scoped to the authenticated
 * student's active enrollment; unpublished results and unpermitted fees remain hidden.
 */
export function StudentDashboard({ name, roleCode, tenantId }: StudentDashboardProps) {
  const { can, loading: permissionsLoading, error: permissionsError } = useTenantAccess();
  const base = `/api/tenants/${tenantId}/portal/student`;
  const isCollege = roleCode === "STUDENT_COLLEGE";
  const classLabel = isCollege ? "Program and Semester" : "Class and Section";
  const teacherLabel = isCollege ? "Faculty" : "Class Teacher";

  return (
    <div className="app-dashboard app-page">
      <PageHeader
        title={renderGreeting(name)}
        description="Your day at a glance. This workspace shows only information verified for your own student account."
      />

      <Panel title="Today" description="YOUR TIMETABLE, HOMEWORK AND CLASS UPDATES">
      <div className="app-content-grid">
        <RolePortalFeed title="Today’s timetable" endpoint={base + "/timetable"} emptyTitle="No published periods today" emptyMessage={`There are no published timetable slots for your ${classLabel} today. Contact your ${teacherLabel} if you expected a class.`} description="PUBLISHED SLOTS · YOUR CURRENT ENROLLMENT" />
        <RolePortalFeed title="Homework due" endpoint={base + "/homework"} emptyTitle="No homework due today" emptyMessage={`You have no published homework due today. Contact your ${teacherLabel} if an assignment is missing.`} description={isCollege ? "PUBLISHED ASSIGNMENTS · YOUR PROGRAM AND SEMESTER" : "PUBLISHED ASSIGNMENTS · YOUR CLASS AND SECTION"} />
        <Panel title={isCollege ? "Program notices" : "Class notices"} description={`PUBLISHED TO YOUR ${classLabel.toUpperCase()}`}>
          <div className="app-dashboard__data-status" role="status">
            <strong>Class notices are not available yet</strong>
            <p>The current action catalogue has no student/parent notice-read permission. Notices remain hidden until the authorised read action is added. Contact your {teacherLabel} or institution Admin for urgent information.</p>
          </div>
        </Panel>
      </div>
      </Panel>

      <Panel title="Your progress" description="PERSONAL ATTENDANCE AND PUBLISHED RESULTS ONLY">
      <div className="app-content-grid">
        <RolePortalFeed title="Attendance" endpoint={base + "/attendance"} emptyTitle="Attendance not recorded yet" emptyMessage={`No held attendance sessions have been recorded for your enrollment. Contact your ${teacherLabel} if this seems incorrect.`} description="YOUR ATTENDANCE · TERM TO DATE" />
        <RolePortalFeed title="Published results" endpoint={base + "/results"} emptyTitle="No published results yet" emptyMessage="Your results will appear after the institution publishes them. Draft and unpublished marks are never shown." description="APPROVED AND PUBLISHED ASSESSMENTS ONLY" />
        {!permissionsLoading && !permissionsError && can("FEE_VIEW_OWN") && <RolePortalFeed title="Fees due" endpoint={base + "/fees"} emptyTitle="No fees due" emptyMessage="There are no unpaid installments on your active fee account. Contact the Finance Office if you believe this is incorrect." description="YOUR OWN FEE ACCOUNT" actionHref={can("FEE_PAY_ONLINE") ? "/student/payments" : undefined} actionLabel="Pay fees" />}
      </div>
      </Panel>

      <div className="app-dashboard__extension-slot" data-feature-slot="C19">
        <EngagementStudentPanel endpoint={`/api/tenants/${tenantId}/engagement/student`} />
      </div>
      <p className="app-data-note">
        <Icon name="info" size={16} /> Fees appear only when your active role has FEE_VIEW_OWN. Unavailable data is not replaced with sample figures, and staff leave balances are never shown on a student account.
      </p>
    </div>
  );
}
