import { Icon } from "../../../components/ui/Icon";
import { PageHeader, Kpi, Panel } from "../../../design-system/components";
import { DashboardPanel, QuietEmpty } from "./DashboardPanel";
import { renderGreeting } from "../../../utils/greeting";

export interface StudentDashboardProps {
  name: string;
  tenantId?: string;
  roleCode?: string | null;
}

/**
 * Student Today workspace. Personal academic read endpoints are not yet available on this
 * branch, so each tile states that explicitly instead of displaying tenant-wide or draft data.
 */
export function StudentDashboard({ name, roleCode }: StudentDashboardProps) {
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
          <DashboardPanel id="student-plan" title="Today’s timetable" eyebrow="PUBLISHED SLOTS">
            <QuietEmpty
              title="Your timetable is not connected yet"
              description={`Published periods for your ${classLabel} will appear here. Contact your institution Admin if today's timetable should already be available.`}
            />
          </DashboardPanel>
          <DashboardPanel id="student-focus" title="Homework due" eyebrow="ASSIGNMENTS & HOMEWORK">
            <QuietEmpty
              title="Your homework list is not connected yet"
              description="Your personal homework list is not connected yet. No class-wide assignments are shown as if they were assigned to you."
            />
          </DashboardPanel>
          <DashboardPanel id="student-updates" title="Class notices" eyebrow={`PUBLISHED TO YOUR ${classLabel.toUpperCase()}`}>
            <QuietEmpty
              title="Class notices are not connected yet"
              description={`Notices will appear when the server confirms the audience is your own ${classLabel}. Contact your ${teacherLabel} or institution Admin for an urgent update.`}
            />
          </DashboardPanel>
        </div>
      </Panel>

      <Panel title="Your progress" description="PERSONAL ATTENDANCE AND PUBLISHED RESULTS ONLY">
        <div className="app-panel__body">
          <div className="kpi-grid">
            <Kpi label="Attendance" value="—" context="Your attendance percentage is not available through a personal read endpoint yet." icon="calendar" />
            <Kpi label="Published results" value="—" context="Draft and unpublished marks are never displayed here." icon="chart" />
          </div>
        </div>
        <div className="app-content-grid app-content-grid--lower">
          <DashboardPanel id="student-attendance" title="Attendance, at a glance" eyebrow="TERM TO DATE">
            <QuietEmpty
              title="Attendance data is not available yet"
              description="Your own attendance percentage and sessions attended will appear when the student-scoped attendance read service is connected."
            />
          </DashboardPanel>
          <DashboardPanel id="student-results" title="Recent results" eyebrow="PUBLISHED ASSESSMENTS">
            <QuietEmpty
              title="Your published results will appear here"
              description="Only results that have passed the existing approval and publication gate will be shown."
            />
          </DashboardPanel>
        </div>
      </Panel>

      <div className="app-dashboard__extension-slot" data-feature-slot="C19" aria-hidden="true" />
      <p className="app-data-note">
        <Icon name="info" size={16} /> Fee information is shown only when the existing fee-view permission allows it. Unavailable data is not replaced with sample figures, and no staff leave balance is shown on a student account.
      </p>
    </div>
  );
}
