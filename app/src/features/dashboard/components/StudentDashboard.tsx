import { Icon } from "../../../components/ui/Icon";
import { PageHeader, Panel } from "../../../design-system/components";
import { renderGreeting } from "../../../utils/greeting";
import { RolePortalFeed } from "./RolePortalFeed";
import { PublishedResultsFeed } from "./PublishedResultsFeed";
import { useTenantAccess } from "../../profile/hooks/useTenantAccess";
import { EngagementStudentPanel } from "./EngagementPanels";
import { HomeworkList } from "./HomeworkList";
import { useSearchParams } from "react-router-dom";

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
  const [params] = useSearchParams();

  // FN-52: the Homework menu item opens /student/portal?view=homework, a view-only list of the student's homework.
  if (params.get("view") === "homework") {
    return (
      <div className="app-dashboard app-page">
        <PageHeader title="Homework" description={`Published homework for your ${classLabel.toLowerCase()}.`} />
        {!permissionsLoading && !permissionsError && can("ASSIGNMENT_VIEW_OWN")
          ? <HomeworkList endpoint={base + "/homework/list"} teacherLabel={teacherLabel} />
          : !permissionsLoading && <p className="app-data-note">Homework is not available for your account. Ask your {teacherLabel}.</p>}
      </div>
    );
  }

  return (
    <div className="app-dashboard app-page">
      <PageHeader
        title={renderGreeting(name)}
        description="Your day at a glance. This workspace shows only information verified for your own student account."
      />

      <Panel title="Today" description="Your timetable, homework and class updates">
      <div className="app-content-grid">
        <RolePortalFeed title="Today’s timetable" endpoint={base + "/timetable"} emptyTitle="No published periods today" emptyMessage={`There are no published timetable slots for your ${classLabel} today. Contact your ${teacherLabel} if you expected a class.`} description="Published slots for your current enrollment" />
        <RolePortalFeed title="Homework due" endpoint={base + "/homework"} emptyTitle="No homework due today" emptyMessage={`You have no published homework due today. Contact your ${teacherLabel} if an assignment is missing.`} description={isCollege ? "Published assignments for your program and semester" : "Published assignments for your class and section"} />
        <Panel title={isCollege ? "Program notices" : "Class notices"} description={`Published to your ${classLabel.toLowerCase()}`}>
          <div className="app-dashboard__data-status" role="status">
            <strong>See notices under Self-service</strong>
            <p>Notices for your class are shown under Self-service, Notices. Contact your {teacherLabel} or institution Admin for urgent information.</p>
          </div>
        </Panel>
      </div>
      </Panel>

      <Panel title="Your progress" description="Your own attendance and published results only">
      <div className="app-content-grid">
        <RolePortalFeed title="Attendance" endpoint={base + "/attendance"} emptyTitle="Attendance not recorded yet" emptyMessage={`No held attendance sessions have been recorded for your enrollment. Contact your ${teacherLabel} if this seems incorrect.`} description="Your attendance, term to date" />
        <PublishedResultsFeed endpoint={base + "/results"} emptyMessage="Your results will appear after the institution publishes them. Draft and unpublished marks are never shown." description="Approved and published assessments only" />
        {!permissionsLoading && !permissionsError && can("FEE_VIEW_OWN") && <RolePortalFeed title="Fees due" endpoint={base + "/fees"} emptyTitle="No fees due" emptyMessage="There are no unpaid installments on your active fee account. Contact the Finance Office if you believe this is incorrect." description="Your own fee account" actionHref={can("FEE_PAY_ONLINE") ? "/student/payments" : undefined} actionLabel="Pay fees" />}
      </div>
      </Panel>

      <div className="app-dashboard__extension-slot" data-feature-slot="C19">
        <EngagementStudentPanel endpoint={`/api/tenants/${tenantId}/engagement/student`} />
      </div>
      <p className="app-data-note">
        <Icon name="info" size={16} /> Fees appear only when your account is allowed to see its own fees. Unavailable data is not replaced with sample figures, and staff leave balances are never shown on a student account.
      </p>
    </div>
  );
}
