import { Fragment, useCallback, useEffect, useState, type ReactNode } from "react";
import { useSearchParams } from "react-router-dom";
import { Button, EmptyState, ErrorState, Notice, SelectField, SkeletonCard, SkeletonText } from "../../../../design-system/components";
import api from "../../../../services/axios";
import { TENANT_ROUTE_ACTIONS } from "../../../../routes/tenantRouteActions";
import { sharedGet } from "../../../dashboard/api/sharedGet";
import { DashboardShell, DashboardHero, KpiRow, NoticesPanel, type DashCard } from "../../../dashboard/components/kit";
import { RolePortalFeed } from "../../../dashboard/components/RolePortalFeed";
import { PublishedResultsFeed, type PublishedResult } from "../../../dashboard/components/PublishedResultsFeed";
import { useAppSelector } from "../../../../store/hooks";
import { selectNotificationItems, selectPendingApprovalCount, selectUnreadCount } from "../../../notifications/hooks/useNotifications";
import { useTenantAccess } from "../../../profile/hooks/useTenantAccess";
import { EngagementStudentPanel } from "../../../dashboard/components/EngagementPanels";
import { ExamHallTicketPanel, type ExamListPaper } from "../../../dashboard/components/ExamHallTicketPanel";
import { GuardianComplaintPanel } from "./GuardianComplaintPanel";
import { formatDay, getLocalDateString } from "../../../../utils/dateUtils";
import { HomeworkList } from "../../../dashboard/components/HomeworkList";
import { isStillDue } from "../../../dashboard/components/studentDay";
import { StudyMaterialList, SyllabusList } from "../../../dashboard/components/LearningViews";
import { FamilyRiskView } from "../../../risk/components/FamilyRiskView";

export type GuardianChild = {
  studentProfileId: string;
  institutionId: string;
  institutionType: "SCHOOL" | "COLLEGE";
  studentCode: string;
  fullName: string;
  status: string;
  primaryGuardian: boolean;
};

/** Parent menu sections (retest 22 Dec, D10 Parent "Family space"): ?view= on /guardian/portal. */
type ParentView = "overview" | "attendance" | "results" | "fees" | "homework" | "materials" | "syllabus" | "support";
const PARENT_VIEWS: ParentView[] = ["overview", "attendance", "results", "fees", "homework", "materials", "syllabus", "support"];

type AttendanceSummary = { marked_sessions?: number; present_sessions?: number; attendance_percentage?: number | string | null };
type Risk = { attendance_level?: "NORMAL" | "WARNING" | "CRITICAL" | null; academic_risk?: boolean | null };
type FeeDue = { billed_amount?: number | string; due_date?: string; overdue?: boolean };
type Leave = { pending?: number };
type Homework = { due_at?: string; assignment_status?: string | null; submitted_at?: string | null };

const rupees = (value: number) =>
  new Intl.NumberFormat("en-IN", { style: "currency", currency: "INR", maximumFractionDigits: 0 }).format(Math.round(value));

const RISK_LABEL = { NORMAL: "On track", WARNING: "Needs attention", CRITICAL: "Needs support" } as const;
const NEW_RESULT_DAYS = 30;

type Figure<T> = { status: "loading" | "ready" | "error" | "hidden"; data?: T; retry: () => void };

/** One figure for the chosen child. "hidden" = not asked for, not allowed (403) or not available (404). */
function useFigure<T>(url: string | null): Figure<T> {
  const [attempt, setAttempt] = useState(0);
  const [state, setState] = useState<{ key: string; status: "ready" | "error" | "hidden"; data?: T } | null>(null);
  const key = `${url}#${attempt}`;
  useEffect(() => {
    if (!url) return undefined;
    let current = true;
    sharedGet<T>(url).then(({ data }) => {
      if (current) setState({ key, status: "ready", data });
    }).catch((cause) => {
      const code = (cause as { response?: { status?: number } })?.response?.status;
      if (current) setState({ key, status: code === 403 || code === 404 ? "hidden" : "error" });
    });
    return () => { current = false; };
  }, [url, key]);
  const retry = () => setAttempt((value) => value + 1);
  if (!url) return { status: "hidden", retry };
  if (state?.key !== key) return { status: "loading", retry };
  return { status: state.status, data: state.data, retry };
}

/** The headline message and exactly four figures for one child. Mounted again for each child, so nothing carries over. */
function ChildSummary({ base, child, childCount, showFees, waiting }: { base: string; child: GuardianChild; childCount: number; showFees: boolean; waiting: boolean }) {
  const [now] = useState(() => Date.now());
  const unread = useAppSelector(selectUnreadCount);
  const approvals = useAppSelector(selectPendingApprovalCount);
  const homework = useFigure<Homework[]>(`${base}/homework`);
  const attendance = useFigure<AttendanceSummary>(`${base}/attendance`);
  const risk = useFigure<Risk>(`${base}/risk`);
  const fees = useFigure<FeeDue[]>(showFees ? `${base}/fees` : null);
  const results = useFigure<PublishedResult[]>(`${base}/results`);
  const leave = useFigure<Leave>(`${base}/leave`);
  const exams = useFigure<ExamListPaper[]>(`${base}/exams`);

  const percentage = attendance.data?.attendance_percentage;
  const percent = percentage == null ? null : Math.round(Number(percentage));
  const level = risk.data?.attendance_level ?? null;
  const today = getLocalDateString();
  const dues = Array.isArray(fees.data) ? fees.data : [];
  const total = (rows: FeeDue[]) => rows.reduce((sum, row) => sum + Number(row.billed_amount ?? 0), 0);
  const overdue = dues.filter((row) => row.overdue || (row.due_date != null && row.due_date < today));
  const nextDue = dues[0]?.due_date;
  // The server lists the newest publication first.
  const latest = Array.isArray(results.data) ? results.data[0] : undefined;
  const score = latest?.percentage != null ? `${Math.round(Number(latest.percentage))}%` : latest?.grade_letter ?? "—";
  const isNew = latest?.published_at != null && now - new Date(latest.published_at).getTime() < NEW_RESULT_DAYS * 86_400_000;
  const exam = Array.isArray(exams.data) ? exams.data.find((row) => row.exam_date && row.subject_name) : undefined;

  const figures = [attendance, risk, fees, results];
  const firstName = child.fullName.split(" ")[0];
  const view = (name: string) => `/guardian/portal?view=${name}`;

  let message: { title: string; text: string; to?: string; action?: string };
  if (waiting || figures.some((figure) => figure.status === "loading")) {
    message = { title: "One moment", text: `Getting the latest for ${firstName}.` };
  } else if (level === "WARNING" || level === "CRITICAL") {
    message = {
      title: "Attendance could use a little support",
      text: percent == null ? "A few regular days will help." : `${firstName} has been present ${percent}% of the time. A few regular days will help.`,
      to: view("attendance"), action: "View attendance",
    };
  } else if (risk.data?.academic_risk) {
    message = {
      title: "A little support could help",
      text: `See how ${firstName} is doing and what may help.`,
      to: view("support"), action: "View progress",
    };
  } else if (overdue.length > 0) {
    message = {
      title: "A fee payment is waiting",
      text: `${rupees(total(overdue))} was due on ${formatDay(overdue[0].due_date)}. If you have already paid, please tell the school office.`,
      to: view("fees"), action: "View fees",
    };
  } else if (nextDue) {
    message = { title: `Next fee is due on ${formatDay(nextDue)}`, text: `${rupees(Number(dues[0].billed_amount ?? 0))} for the next instalment.`, to: view("fees"), action: "View fees" };
  } else if (isNew) {
    message = { title: "A new result is ready", text: `${latest?.exam_name ?? "A result"} has been published.`, to: view("results"), action: "View results" };
  } else if (figures.some((figure) => figure.status === "error")) {
    message = { title: `Here is the latest for ${firstName}`, text: "Some figures could not be loaded. Use Try again on the card." };
  } else {
    message = { title: "All looks well", text: "Nothing needs your attention right now." };
  }
  const nextExam = exam ? ` Next exam: ${exam.subject_name} on ${formatDay(exam.exam_date)}.` : "";

  const card = (figure: Figure<unknown>, content: Omit<DashCard, "status" | "onRetry">): DashCard[] =>
    figure.status === "hidden" ? [] : [{ ...content, status: figure.status, onRetry: figure.retry }];
  const attendanceNote = attendance.data?.marked_sessions
    ? `${attendance.data.present_sessions ?? 0} of ${attendance.data.marked_sessions} days present`
    : "No attendance marked yet";
  const dueHomework = Array.isArray(homework.data)
    ? homework.data.filter((row) => isStillDue(row) && row.due_at != null && new Date(row.due_at).getTime() >= now).length
    : 0;
  const leaveReadable = leave.status !== "ready" || typeof leave.data?.pending === "number";

  // Most important first. A figure that is not allowed gives its place to the next one; the first four are shown.
  const cards: DashCard[] = [
    ...card(attendance, {
      key: "attendance", label: "Attendance this term", icon: "check-circle", to: view("attendance"),
      value: percent == null ? "None yet" : `${percent}%`,
      context: level ? `${attendanceNote} · ${RISK_LABEL[level]}` : attendanceNote,
      tone: level === "NORMAL" ? "good" : level ? "warning" : "neutral",
    }),
    ...card(fees, {
      key: "fees", label: "Fees due", icon: "wallet", to: view("fees"),
      value: rupees(total(dues)),
      context: overdue.length > 0 ? `Overdue since ${formatDay(overdue[0].due_date)}` : nextDue ? `Next due ${formatDay(nextDue)}` : "Nothing due",
      tone: overdue.length > 0 ? "warning" : "neutral",
    }),
    ...card(results, {
      key: "results", label: "Latest result", icon: "chart", to: view("results"),
      value: score === "—" ? "None yet" : score,
      context: latest ? latest.exam_name ?? "Published result" : "No published results yet",
    }),
    ...(leaveReadable ? card(leave, {
      key: "leave", label: "Pending leave", icon: "calendar", value: leave.data?.pending ?? 0, context: "Leave requests waiting for a decision",
    }) : []),
    ...card(homework, {
      key: "homework", label: "Homework due", icon: "book", to: view("homework"), value: dueHomework,
      context: dueHomework > 0 ? "Still to be handed in by date" : "Nothing due right now",
    }),
    ...card(exams, {
      key: "exam", label: "Next exam", icon: "calendar",
      value: exam ? formatDay(exam.exam_date) : "None yet",
      context: exam?.subject_name ?? "No exam scheduled",
    }),
    { key: "unread", label: "Unread notifications", icon: "bell", value: unread, context: unread > 0 ? "Messages for you" : "You have read everything" },
    // Last resorts, from what this account already holds, so the row never falls short of four.
    { key: "children", label: "My children", icon: "users", value: childCount, context: "Linked to your account" },
    { key: "approvals", label: "Approvals waiting", icon: "clock", value: approvals, context: approvals > 0 ? "Waiting for your decision" : "Nothing waiting" },
    { key: "record", label: "Student record", icon: "home", value: "Active", context: child.institutionType === "COLLEGE" ? "College student" : "School student" },
  ];
  const loading = waiting || [...figures, leave, homework, exams].some((figure) => figure.status === "loading");

  return (
    <>
      <DashboardHero kicker={child.fullName} title={message.title} text={`${message.text}${nextExam}`} to={message.to} action={message.action} />
      <KpiRow cards={cards} loading={loading} />
      {exams.status !== "hidden" && (
        <ExamHallTicketPanel status={exams.status} papers={Array.isArray(exams.data) ? exams.data : []} onRetry={exams.retry} />
      )}
    </>
  );
}

/** Four cards from the parent's own account, for a parent with no linked child yet (every role shows four). */
function NoChildCards() {
  const unread = useAppSelector(selectUnreadCount);
  const approvals = useAppSelector(selectPendingApprovalCount);
  const items = useAppSelector(selectNotificationItems);
  const [weekAgo] = useState(() => Date.now() - 7 * 86_400_000);
  const thisWeek = items.filter((item) => new Date(item.createdAt).getTime() >= weekAgo).length;
  return (
    <KpiRow cards={[
      { key: "children", label: "My children", icon: "users", value: 0, context: "Ask the school office to link your child", tone: "warning" },
      { key: "unread", label: "Unread notifications", icon: "bell", value: unread, context: unread > 0 ? "Messages for you" : "You have read everything" },
      { key: "week", label: "Notifications this week", icon: "clock", value: thisWeek >= 50 ? "50+" : thisWeek, context: "In the last 7 days" },
      { key: "approvals", label: "Approvals waiting", icon: "check-circle", value: approvals, context: approvals > 0 ? "Waiting for your decision" : "Nothing waiting" },
    ]} />
  );
}

type GuardianChildSwitcherProps = {
  value: string;
  onChange: (studentProfileId: string) => void;
  tenantId: string;
  /** Page heading (the greeting). */
  title?: ReactNode;
};

export function GuardianChildSwitcher({ value, onChange, tenantId, title = "Your child" }: GuardianChildSwitcherProps) {
  const [children, setChildren] = useState<GuardianChild[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [denied, setDenied] = useState(false);
  const { can, loading: permissionsLoading, error: permissionsError } = useTenantAccess();
  const [params] = useSearchParams();
  const requestedView = params.get("view") as ParentView | null;
  const view: ParentView = requestedView && PARENT_VIEWS.includes(requestedView) ? requestedView : "overview";

  const loadChildren = useCallback(async () => {
    setLoading(true);
    setError(null);
    setDenied(false);
    if (!tenantId) {
      setError("Your tenant session is unavailable. Sign in again, or contact your institution Admin if the problem continues.");
      setLoading(false);
      return;
    }
    try {
      const { data } = await api.get<GuardianChild[]>(`/api/tenants/${tenantId}/guardian/children`);
      const activeChildren = Array.isArray(data)
        ? data.filter((child) => child.status === "ACTIVE")
        : [];
      setChildren(activeChildren);
    } catch (cause) {
      const status = (cause as { response?: { status?: number } })?.response?.status;
      setDenied(status === 403);
      setError(status === 403
        ? "This account is not authorised to view linked children. Contact your institution Admin to verify the guardian account."
        : "Linked children could not be loaded. Check your connection and try again, or contact your institution Admin if the problem continues.");
    } finally {
      setLoading(false);
    }
  }, [tenantId]);

  useEffect(() => {
    void loadChildren();
  }, [loadChildren]);

  useEffect(() => {
    if (!loading && !error && children.length > 0 && !children.some((child) => child.studentProfileId === value)) {
      onChange(children[0].studentProfileId);
    }
  }, [children, error, loading, onChange, value]);

  const shell = (content: ReactNode, actions?: ReactNode) => (
    <DashboardShell title={title} subtitle="Parent" actions={actions}>{content}</DashboardShell>
  );

  // No child is chosen while loading, failed or empty, so the streaks slot stays empty.
  const emptySlot = <div className="app-dashboard__extension-slot" data-feature-slot="C19" aria-hidden="true" />;

  if (loading && children.length === 0) return shell(
    <>
      <div role="status" aria-busy="true" aria-label="Loading linked children">
        <span className="sr-only">Loading linked children...</span>
        <SkeletonCard><SkeletonText height="1rem" width="40%" /><SkeletonText height="2.5rem" /></SkeletonCard>
      </div>
      {emptySlot}
    </>
  );
  if (error) return shell(
    <>
      <ErrorState
        title="Could not load linked children"
        message={error}
        action={!denied ? <Button variant="secondary" onClick={() => void loadChildren()}>Retry</Button> : undefined}
      />
      {emptySlot}
    </>
  );
  if (children.length === 0) return shell(
    <>
      {view === "overview" && <NoChildCards />}
      <EmptyState
        title="No active linked children"
        description="When an institution links a student profile to your account, it will appear here."
        icon="users"
        variant="page"
      />
      {emptySlot}
    </>
  );

  const selected = children.find((child) => child.studentProfileId === value);
  const staffLabel = selected?.institutionType === "COLLEGE" ? "Faculty" : "Class Teacher";
  const permitted = !permissionsLoading && !permissionsError;
  const canSeeFees = Boolean(selected?.primaryGuardian) && permitted && can("FEE_VIEW_OWN");
  const canPay = permitted && can("FEE_PAY_ONLINE");
  const canOpenNotices = permitted && TENANT_ROUTE_ACTIONS.notices.some((action) => can(action));
  const base = `/api/tenants/${tenantId}/portal/guardian/children/${selected?.studentProfileId}`;

  const picker = children.length > 1 ? (
    <SelectField
      id="guardian-child-select"
      label="Child"
      value={selected?.studentProfileId ?? ""}
      onChange={(event) => onChange(event.target.value)}
      options={children.map((child) => ({ value: child.studentProfileId, label: child.fullName }))}
    />
  ) : <strong>{children[0].fullName}</strong>;

  if (!selected) return shell(emptySlot, picker);

  const feePanels = canSeeFees && (
    <div className="app-guardian">
      <RolePortalFeed title="Fees due" endpoint={`${base}/fees`} emptyTitle="No fees due" emptyMessage="Nothing is unpaid for this child. Contact the school office if you think this is wrong." description="UNPAID INSTALMENTS" actionHref={canPay ? `/guardian/payments?student=${encodeURIComponent(selected.studentProfileId)}` : undefined} actionHrefField="item_key" actionQueryParam="instalment" actionLabel="Pay fees" />
      <RolePortalFeed title="Receipts" endpoint={`${base}/receipts`} emptyTitle="No receipts yet" emptyMessage="Receipts appear here after a payment is recorded. Contact the school office for older payments." description="ISSUED RECEIPTS" actionHref={canPay ? "/guardian/payments" : undefined} actionHrefField="payment_key" actionQueryParam="paymentId" actionLabel="Open receipt" />
    </div>
  );
  const attendanceFeed = <RolePortalFeed title="Attendance" endpoint={`${base}/attendance`} emptyTitle="No attendance recorded" emptyMessage={`No attendance has been marked for this child yet this term. Contact the ${staffLabel} if this seems wrong.`} description="THIS TERM" />;
  const resultsFeed = <PublishedResultsFeed canDownload endpoint={`${base}/results`} emptyMessage={`Results appear here once the school publishes them. Contact the ${staffLabel} for an update.`} description="Approved and published marks, subject by subject" />;

  // The key remounts everything when the child changes, so one child's figures never show under another's name.
  return shell(
    <Fragment key={selected.studentProfileId}>
      {view === "overview" && (
        <>
          <ChildSummary base={base} child={selected} childCount={children.length} showFees={canSeeFees} waiting={permissionsLoading} />
          {/* EX-21: the marks table needs the whole width, or its Result column is cut off. */}
          {feePanels}
          {resultsFeed}
          {attendanceFeed}
          <NoticesPanel tenantId={tenantId} institutionId={selected.institutionId} linkTo={canOpenNotices ? "/notices" : null} />
          <GuardianComplaintPanel tenantId={tenantId} institutionId={selected.institutionId} />
        </>
      )}
      {view === "attendance" && attendanceFeed}
      {view === "results" && resultsFeed}
      {view === "fees" && feePanels}
      {/* FN-52: view-only homework for the chosen child (its own menu item, not on the overview). */}
      {view === "homework" && permitted && can("ASSIGNMENT_VIEW_OWN") &&
        <HomeworkList endpoint={`${base}/homework`} teacherLabel={staffLabel} />}
      {(view === "materials" || view === "syllabus") && !permissionsLoading && (
        !permitted || !can(view === "materials" ? "STUDY_MATERIAL_VIEW" : "SYLLABUS_VIEW")
          ? <Notice tone="info">{view === "materials" ? "Study material" : "The syllabus"} is not available for your account. Ask the {staffLabel}.</Notice>
          : view === "materials"
            ? <StudyMaterialList tenantId={tenantId} endpoint={`${base}/study-materials`} teacherLabel={staffLabel} />
            : <SyllabusList tenantId={tenantId} endpoint={`${base}/syllabus`} teacherLabel={staffLabel} />
      )}
      {view === "support" && !permissionsLoading && (permitted && can("RISK_VIEW_OWN")
        ? <FamilyRiskView endpoint={`/api/tenants/${tenantId}/risk/children/${selected.studentProfileId}`} teacherLabel={staffLabel} />
        : <Notice tone="info">This page is not available for your account. Ask the {staffLabel}.</Notice>)}
      {view === "fees" && !canSeeFees && !permissionsLoading && (
        <Notice tone="info">Fees and receipts are shown to the child's main (primary) guardian. Contact the school office if that should be you.</Notice>
      )}
      <div className="app-dashboard__extension-slot" data-feature-slot="C19">
        {view === "overview" && <EngagementStudentPanel
          endpoint={`/api/tenants/${tenantId}/engagement/guardian/children/${selected.studentProfileId}`}
          title="Your child's streaks and badges"
        />}
      </div>
    </Fragment>,
    picker,
  );
}
