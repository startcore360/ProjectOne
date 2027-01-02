import { useEffect, useState, type ReactNode } from "react";
import { Link } from "react-router-dom";
import { Icon, type IconName } from "../../../components/ui/Icon";
import { Button, DataTable, EmptyState, ErrorState, Kpi, PageHeader, Panel, SkeletonCard } from "../../../design-system/components";
import { institutionService, type MasterCalendarEventItem } from "../../institution-admin/api/institutionService";
import { campusOperationsApi } from "../../campus-operations/api/campusOperationsApi";
import { useAppSelector } from "../../../store/hooks";
import { selectUnreadCount } from "../../notifications/hooks/useNotifications";
import { renderGreeting } from "../../../utils/greeting";
import type { DashboardMetricResult, DashboardSummary } from "../api/dashboardService";
import { ButtonLink } from "./ButtonLink";
import { SetupGuideCard } from "./SetupGuideCard";
import "./kit/dashboardKit.css";
import { getLocalDateString } from "../../../utils/dateUtils";

type Props = {
  name: string;
  college: boolean;
  tenantId: string;
  institutionId: string;
  summary: DashboardSummary | null;
  overrides: Record<string, DashboardMetricResult>;
  loading: boolean;
  loadError: string | null;
  loadDenied: boolean;
  /** Changes each time the page is refreshed, so notices and dates reload only then. */
  refreshKey: number;
  onRefresh: () => void;
  onRetryMetric: (key: string) => void;
  extension?: ReactNode;
};

type Counts = { present?: number; absent?: number; onLeave?: number; marked?: number; notYetIn?: number };
type MoneyDue = { amount?: number; invoices?: number };
/** eventCount is null when the calendar could not be read. */
type Upcoming = { events: MasterCalendarEventItem[]; eventCount: number | null; notices: { id: string; title: string; date: string | null }[] };
type CardData = { label: string; value: string; context: string; icon: IconName; to: string; progress?: [number, number, string] };
type Job = { key: string; label: string; status: string; to: string; action: string; ariaLabel: string; retry?: boolean };
type Message = { kicker: string; title: string; text: string; to: string; action: string };

const rupees = (value: unknown) => new Intl.NumberFormat("en-IN", { style: "currency", currency: "INR", maximumFractionDigits: 0 }).format(Number(value ?? 0));
const shortDate = (value: string | null) => value ? new Date(value.length === 10 ? `${value}T00:00:00` : value).toLocaleDateString("en-GB", { day: "numeric", month: "short" }) : "";
const plural = (count: number, word: string) => `${count} ${word}${count === 1 ? "" : "s"}`;

/** Dates and notices are extra context: if either cannot be read, the rest of the page still works. */
function useUpcoming(tenantId: string, institutionId: string, refreshKey: number) {
  const [data, setData] = useState<Upcoming>({ events: [], eventCount: null, notices: [] });
  useEffect(() => {
    let active = true;
    const today = getLocalDateString();
    const events = (async () => (await institutionService.listMasterCalendarEvents(tenantId))
      .filter((event) => event.endDate >= today && (!event.institutionId || event.institutionId === institutionId))
      .sort((a, b) => a.startDate.localeCompare(b.startDate)))().catch(() => null);
    const notices = (async () => institutionId ? (await campusOperationsApi.notices(tenantId, institutionId))
      .filter((notice) => notice.status === "PUBLISHED")
      .sort((a, b) => String(b.published_at).localeCompare(String(a.published_at)))
      .slice(0, 3)
      .map((notice) => ({ id: notice.notice_id, title: notice.title, date: notice.published_at })) : [])().catch(() => []);
    void Promise.all([events, notices]).then(([eventRows, noticeRows]) => { if (active) setData({ events: eventRows?.slice(0, 3) ?? [], eventCount: eventRows?.length ?? null, notices: noticeRows }); });
    return () => { active = false; };
  }, [tenantId, institutionId, refreshKey]);
  return data;
}

export function AdminOverview({ name, college, tenantId, institutionId, summary, overrides, loading, loadError, loadDenied, refreshKey, onRefresh, onRetryMetric, extension }: Props) {
  const unread = useAppSelector(selectUnreadCount);
  const unreadKnown = useAppSelector((state) => state.notifications?.hasReadState ?? false);
  const upcoming = useUpcoming(tenantId, institutionId, refreshKey);
  const metrics: Record<string, DashboardMetricResult> = { ...summary?.metrics, ...overrides };
  const read = <T,>(key: string) => metrics[key]?.status === "SUCCESS" ? metrics[key].value as T : undefined;
  const allowed = (key: string) => Boolean(metrics[key]) && metrics[key].status !== "DENIED";

  const students = summary?.totalStudents;
  const staff = summary?.totalStaff;
  const staffLabel = college ? "Faculty and staff" : "Staff";
  const setup = summary?.setup ?? [];
  const nextStep = setup.find((step) => !step.done);
  const isNew = students === 0 && staff === 0;
  const feesReady = setup.find((step) => step.key === "fees")?.done !== false;
  const studentDay = read<Counts>("studentAttendanceToday");
  const staffDay = read<Counts>("staffAttendanceToday");
  const overdue = read<MoneyDue>("overdueFees");
  const notMarked = studentDay && students != null ? Math.max(0, students - Number(studentDay.marked ?? 0)) : 0;
  const approvals = read<number>("pendingApprovals") ?? 0;
  const staffRegister = institutionId ? `/admin/institutions/${institutionId}/staff-attendance/register` : "/admin/staff";

  // Always four cards: the most useful ones the role can read, then totals fill any gap.
  const cards: CardData[] = [];
  cards.push({ label: staffLabel, value: staff == null ? "—" : String(staff), context: "View staff", icon: "users", to: "/admin/staff" });
  if (staffDay) cards.push({ label: `${staffLabel} in today`, value: `${staffDay.present ?? 0} of ${staff ?? 0}`, context: `${staffDay.notYetIn ?? 0} not yet in`, icon: "calendar", to: staffRegister, progress: [Number(staffDay.present ?? 0), Math.max(1, staff ?? 1), "Share of staff in"] });
  if (feesReady && allowed("feesCollectedThisMonth")) cards.push({ label: "Fees collected this month", value: rupees(read("feesCollectedThisMonth")), context: "View invoices", icon: "chart", to: "/finance/invoices" });
  if (feesReady && allowed("overdueFees")) cards.push({ label: "Overdue fees", value: rupees(overdue?.amount), context: plural(Number(overdue?.invoices ?? 0), "invoice"), icon: "clock", to: "/finance/invoices" });
  cards.push({ label: "Students", value: students == null ? "—" : String(students), context: "View students", icon: "users", to: "/admin/students" });
  // Every dashboard shows exactly four cards (user decision 25 Dec), so real figures that are not already in the to-do list fill any gap.
  const steps = setup.length;
  if (cards.length < 4 && steps > 0) cards.push({ label: "Setup steps done", value: `${setup.filter((step) => step.done).length} of ${steps}`, context: "Finish these to go live", icon: "check-circle", to: "/admin/setup/guide" });
  if (cards.length < 4) cards.push({ label: "Unread notifications", value: unreadKnown ? String(unread) : "—", context: "Messages for you", icon: "bell", to: "/self-service" });
  if (cards.length < 4) cards.push({ label: "Upcoming dates", value: upcoming.eventCount == null ? "—" : String(upcoming.eventCount), context: "Next on the calendar", icon: "calendar", to: "/calendar" });

  // Only real jobs are listed; a figure that failed to load stays visible with a retry.
  const jobs: Job[] = [];
  if (notMarked > 0) jobs.push({ key: "attendance", label: "Attendance", status: `${notMarked} not marked today`, to: "/academic/attendance", action: "Mark", ariaLabel: `Attendance not marked: ${notMarked}. Mark` });
  for (const item of [
    { key: "pendingApprovals", label: "Pending approvals", noun: "request", text: "waiting for your decision", to: "/approvals", action: "Review" },
    { key: "pendingAdmissions", label: "Pending admissions", noun: "application", text: "to check", to: "/admissions/scrutiny", action: "Check" },
    { key: "documentsPending", label: "Documents pending", noun: "document", text: "to verify", to: "/admissions/scrutiny", action: "Verify" },
  ]) {
    if (!allowed(item.key)) continue;
    const count = read<number>(item.key);
    if (count === 0) continue;
    jobs.push({
      key: item.key, label: item.label, to: item.to, action: item.action, ariaLabel: `${item.label}: ${count ?? "—"}. ${item.action}`,
      status: count != null ? `${plural(count, item.noun)} ${item.text}` : metrics[item.key].status === "LOADING" ? "Loading…" : "Could not load",
      retry: metrics[item.key].status === "ERROR",
    });
  }

  // One message with one action, most important first.
  const message: Message = nextStep
    ? { kicker: "Next step", title: isNew ? "Start your setup" : nextStep.label, text: isNew ? "Follow the steps below, in order." : "Finish this next. All steps are listed below.", to: nextStep.path, action: "Do this now" }
    : notMarked > 0
      ? { kicker: "Today", title: "Attendance is not complete", text: `${plural(notMarked, "student")} not marked yet.`, to: "/academic/attendance", action: "Mark attendance" }
      : approvals > 0
        ? { kicker: "Today", title: "Approvals are waiting", text: `${plural(approvals, "request")} need your decision.`, to: "/approvals", action: "Review approvals" }
        : Number(overdue?.amount ?? 0) > 0
          ? { kicker: "Fees", title: "Some fees are overdue", text: `${rupees(overdue?.amount)} is overdue.`, to: "/finance/invoices", action: "View invoices" }
          : { kicker: "Today", title: "You are all caught up", text: "Nothing needs your action right now.", to: "/executive-dashboard", action: "View reports" };

  const shortcuts: [string, string, string][] = [
    ["Add student", college ? "Admit one student or upload a file" : "Admit one child or upload a file", "/admin/students?add=1"],
    ["Add staff", "Create a staff account", "/admin/staff?add=1"],
    [college ? "Academic setup" : "Classes & sections", college ? "Departments and programmes" : "Classes, sections and subjects", "/admin/setup/structure"],
    ["Timetable", "Plan teaching periods", "/academic/timetable"],
    ["Fee structure", college ? "Set up what students pay" : "Set up what families pay", "/finance/structures"],
    ["Users & roles", "Give people access", "/admin/users"],
  ];

  const todayLabel = new Date().toLocaleDateString("en-GB", { weekday: "long", day: "numeric", month: "long", year: "numeric" });

  return (
    <div className="app-dashboard app-page dash">
      <PageHeader
        title={renderGreeting(name)}
        description={`${college ? "College" : "School"} Admin · ${todayLabel}`}
        actions={
          <Button variant="tertiary" size="sm" onClick={onRefresh} disabled={loading} aria-label="Refresh all" title="Refresh">
            <Icon name="refresh" size={16} spin={loading} />
          </Button>
        }
      />

      {loading && !summary && <div className="kpi-grid" aria-label="Loading dashboard metrics">{Array.from({ length: 4 }, (_, index) => <SkeletonCard key={index} />)}</div>}
      {loadError && !summary && (
        <ErrorState
          title={loadDenied ? "No access" : "Could not load the dashboard"}
          message={loadError}
          action={!loadDenied ? <Button size="sm" variant="secondary" onClick={onRefresh}>Try again</Button> : undefined}
        />
      )}

      {summary && (
        <section className="hero" aria-labelledby="admin-hero-title">
          <div>
            <p className="kicker">{message.kicker}</p>
            <h2 className="hero__title" id="admin-hero-title">{message.title}</h2>
            <p>{message.text}</p>
            <Link className="hero__cta" to={message.to}>{message.action}<Icon name="send" size={16} /></Link>
          </div>
          <div className="hero__art" aria-hidden="true"><span className="halo" /><span className="leaf" /><span className="star" /></div>
        </section>
      )}

      {summary && (
        <div className="kpi-grid">
          {cards.slice(0, 4).map((card) => (
            <article key={card.label} className="app-dashboard__metric">
              <Link to={card.to} className="app-dashboard__metric-link" aria-label={`${card.label}: ${card.value}. Open ${card.label} list`}>
                <Kpi label={card.label} value={card.value} context={card.context} icon={card.icon} showSparkline={false} progress={card.progress} />
              </Link>
            </article>
          ))}
        </div>
      )}

      {summary && nextStep && <SetupGuideCard steps={setup} institutionType={college ? "COLLEGE" : "SCHOOL"} tenantId={tenantId} institutionId={institutionId} startExpanded />}

      {summary && !isNew && (
        <div className="app-two-col">
          <Panel title="To do today" description={jobs.length === 0 ? "Nothing needs your action." : `${plural(jobs.length, "item")} to look at.`}>
            {jobs.length === 0 && <EmptyState title="Nothing waiting for you" description="No open jobs right now." icon="check-circle" />}
            {jobs.length > 0 && (
              <DataTable pagination={false} headers={["Item", "Status", "Action"]} ariaLabel="To do today" tableClassName="app-table--fit">
                {jobs.map((job) => (
                  <tr key={job.key}>
                    <td>{job.label}</td>
                    <td>{job.status}</td>
                    <td>
                      <ButtonLink to={job.to} aria-label={job.ariaLabel}>{job.action}</ButtonLink>
                      {job.retry && <Button size="sm" variant="tertiary" onClick={() => onRetryMetric(job.key)}>Try again</Button>}
                    </td>
                  </tr>
                ))}
              </DataTable>
            )}
          </Panel>
          <Panel title="Notices and dates" description="Your latest notices and what is coming up" action={<ButtonLink to="/notices">Post notice</ButtonLink>}>
            <div className="app-panel__body">
              {upcoming.events.length === 0 && upcoming.notices.length === 0 && <EmptyState title="No notices or dates yet" description="Published notices and upcoming calendar dates will appear here." icon="calendar" />}
              {upcoming.events.map((event) => <p key={event.academicCalendarEventId}><strong>{shortDate(event.startDate)}</strong> · <Link to="/admin/setup/calendar-events">{event.title}</Link></p>)}
              {upcoming.notices.map((notice) => <p key={notice.id}><strong>{shortDate(notice.date)}</strong> · <Link to="/notices">{notice.title}</Link></p>)}
            </div>
          </Panel>
        </div>
      )}

      <Panel title="Quick actions" description="Start the work you do most often">
        <div className="app-action-grid">
          {shortcuts.map(([label, description, to]) => (
            <Link key={to} to={to} className="app-action-tile">
              <span className="app-action-tile__label">{label}</span>
              <span className="app-action-tile__desc">{description}</span>
            </Link>
          ))}
        </div>
      </Panel>

      {/* A setting, not daily work, so it comes after the figures and the jobs. */}
      {extension}
    </div>
  );
}

export default AdminOverview;
