import { Icon } from "../../../components/ui/Icon";
import { PageHeader, Kpi, Panel } from "../../../design-system/components";
import { DashboardPanel, QuietEmpty } from "./DashboardPanel";
import { renderGreeting } from "../../../utils/greeting";

export interface StudentDashboardProps {
  name: string;
  tenantId?: string;
}

export function StudentDashboard({ name, tenantId }: StudentDashboardProps) {


  return (
    <div className="app-dashboard app-page">
      <PageHeader
        title={renderGreeting(name)}
        description="Your school or college day at a glance. Only information authorised for your own student account is shown."
      />

      <section className="hero" aria-labelledby="student-hero-title">
        <div>
          <p className="kicker">Your week, in balance</p>
          <h2 className="hero__title" id="student-hero-title">
            Progress isn&rsquo;t a race.
            <br />
            It&rsquo;s a rhythm.
          </h2>
          <p>
            Take it one step at a time. Your classes and tasks for today will appear here once your
            institution timetable is connected.
          </p>
          <a className="hero__cta" href="#student-plan">
            View timetable status
            <Icon name="send" size={16} />
          </a>
        </div>
        <div className="hero__art" aria-hidden="true">
          <span className="halo" />
          <span className="leaf" />
          <span className="star" />
        </div>
      </section>

      <Panel title="Your progress" description="AT A GLANCE · Key metrics for this term">
        <div className="app-panel__body">
          <div className="kpi-grid">
            <Kpi label="Attendance" value="—" context="Your attendance percentage is not available through the student read service yet." icon="calendar" />
            <Kpi label="Published results" value="—" context="Only approved and published results will appear here." icon="chart" />
          </div>
        </div>
      </Panel>

      <div className="app-content-grid">
        <DashboardPanel
          id="student-plan"
          title="Your timetable"
          eyebrow="TODAY · WHAT’S AHEAD"
          
        >
          <QuietEmpty
            title="Your classes will appear here"
            description="See today’s periods, subjects, rooms and teachers when your institution timetable is connected."
          />
        </DashboardPanel>
        <DashboardPanel
          id="student-focus"
          title="Next small steps"
          eyebrow="CLEAR PRIORITIES, NO CLUTTER"
          
        >
          <QuietEmpty
            title="Assignments are not connected yet"
            description="Published assignments and due dates will appear here when the assignment service is available."
          />
        </DashboardPanel>
        <DashboardPanel
          id="student-updates"
          title="From your class"
          eyebrow="CLASS OR PROGRAMME NOTICES"
        >
          <QuietEmpty
            title="Class notices are not connected yet"
            description="Notices will appear here when the server can confirm the audience is your own Class and Section or Program and Semester. Contact your Class Teacher or institution Admin if you need an update today."
          />
        </DashboardPanel>rdPanel>
        <DashboardPanel
          id="student-results"
          title="Recent results"
          eyebrow="LATEST PUBLISHED ASSESSMENTS"
          
        >
          <QuietEmpty
            title="Your results will appear here"
            description="Only results that have been approved and published will be shown."
          />
        </DashboardPanel>
      </div>

      <div className="app-content-grid app-content-grid--lower">
        <DashboardPanel
          id="student-attendance"
          title="Attendance, at a glance"
          eyebrow="TERM TO DATE · ALL SUBJECTS"
          
        >
          <div className="app-attendance-summary">
            <div className="app-attendance-ring" aria-hidden="true">
              <span>—</span>
            </div>
            <div>
              <strong>Attendance data isn’t available yet</strong>
              <p>
                When registers are connected, this view will show your attendance percentage and
                sessions attended.
              </p>
            </div>
          </div>
        </DashboardPanel>
        <div className="app-dashboard__extension-slot" data-feature-slot="C19" aria-hidden="true" />rdPanel>
      </div>
      <p className="app-data-note">
        <Icon name="info" size={16} /> Your dashboard shows only information verified for your signed-in student account. Unavailable data is not replaced with sample scores, attendance figures or assignment counts.
      </p>
    </div>
  );
}
