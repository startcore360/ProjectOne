import { useCallback, useEffect, useMemo, useRef, useState } from "react";
import { Button, ErrorState } from "../../../design-system/components";
import { useInstitutions } from "../../../hooks";
import { useAppSelector } from "../../../store/hooks";
import { formatTime } from "../../../utils/dateUtils";
import { renderGreeting } from "../../../utils/greeting";
import { refreshNotifications, selectNotifications } from "../../notifications/hooks/useNotifications";
import { JoinClassButton } from "../../academic/components/JoinClassButton";
import { roleDashboardByCode } from "../../role-previews/roleDashboardCatalog";
import { dashboardService, type DashboardMetricResult, type DashboardSummary } from "../api/dashboardService";
import { sharedGet } from "../api/sharedGet";
import { AdminOverview } from "./AdminOverview";
import { ClassParentContactsPanel } from "./ClassParentContactsPanel";
import { EngagementFeatureSwitch, EngagementLeadershipPanel, EngagementTeacherPanel } from "./EngagementPanels";
import { SchoolLeadershipPanel } from "./SchoolLeadershipPanel";
import { SetupGuideCard } from "./SetupGuideCard";
import { DashboardHero, DashboardShell, DashColumns, KpiRow, NoticesPanel, ShortcutGrid, WorkList, type DashboardHeroProps, type WorkItem } from "./kit";
import {
  ADMIN_ROLES,
  APPROVALS_ONLY_ROLES,
  PRINCIPAL_ROLES,
  TEACHING_ROLES,
  arrangeFigures,
  buildShortcuts,
  canOpen,
  plural,
  taskDetail,
  toCard,
  toWorkItems,
  usesSummary,
  type Figure,
  type FigureInput,
  type FigureKey,
} from "./roleWorkspaceConfig";

export interface RoleWorkspaceProps {
  name: string;
  roleCode: string;
}

const LOAD_FAILED = "Could not load this. Try again, or contact your Admin.";
// Coming back to the tab only re-reads the figures if the last read is older than this.
const FOCUS_REFRESH_MS = 60_000;
const DAY_MS = 24 * 60 * 60 * 1000;
const NO_ACTIONS: string[] = [];
const LOADING: DashboardMetricResult = { status: "LOADING" };

const statusOf = (error: unknown) => (error as { response?: { status?: number } })?.response?.status;

type Row = Record<string, unknown>;
/** "none" = the server says there is nothing set up for this person (404). */
type ListStatus = "loading" | "ready" | "none" | "denied" | "error";
type ListState = { rows: Row[]; status: ListStatus; retry: () => void };

/** One personal list. A refresh keeps the old rows on screen, and only the newest request may answer. */
function useList(endpoint: string | null, refreshKey: number): ListState {
  const [state, setState] = useState<{ endpoint: string; rows: Row[]; status: ListStatus } | null>(null);
  const [attempt, setAttempt] = useState(0);
  useEffect(() => {
    if (!endpoint) return undefined;
    let active = true;
    sharedGet<Row[] | { items?: Row[] }>(endpoint).then(({ data }) => {
      if (!active) return;
      const rows = Array.isArray(data) ? data : Array.isArray(data?.items) ? data.items : [];
      setState({ endpoint, rows, status: "ready" });
    }).catch((error: unknown) => {
      if (!active) return;
      const code = statusOf(error);
      setState({ endpoint, rows: [], status: code === 404 ? "none" : code === 401 || code === 403 ? "denied" : "error" });
    });
    return () => { active = false; };
  }, [endpoint, refreshKey, attempt]);
  const current = state?.endpoint === endpoint ? state : null;
  const retry = useCallback(() => {
    setState(null);
    setAttempt((value) => value + 1);
  }, []);
  return { rows: current?.rows ?? [], status: current?.status ?? "loading", retry };
}

/** A list as one figure. "Nothing set up" is a real zero; "denied" hides the figure. */
function listFigure(list: ListState, value: (rows: Row[]) => unknown = (rows) => rows.length): DashboardMetricResult {
  if (list.status === "loading") return LOADING;
  if (list.status === "error") return { status: "ERROR" };
  if (list.status === "denied") return { status: "DENIED" };
  return { status: "SUCCESS", value: value(list.rows) };
}

/** Own leave is open to every signed-in user. No leave record means "not set" or 0, never a hidden card. */
const ownFigure = (list: ListState, value: (rows: Row[]) => unknown) =>
  listFigure(list.status === "denied" ? { ...list, status: "none" } : list, value);

function daysLeft(rows: Row[]): number | null {
  if (rows.length === 0) return null;
  const year = Math.max(...rows.map((row) => Number(row.leaveYear ?? 0)));
  return rows.filter((row) => Number(row.leaveYear ?? 0) === year).reduce((sum, row) => sum + Number(row.remainingDays ?? 0), 0);
}

const text = (value: unknown) => (value == null ? "" : String(value));
const joined = (...parts: string[]) => parts.filter(Boolean).join(" · ");
/** Class and section names are the same for a subject group, so the name is shown once. */
const className = (row: Row) => joined(...new Set([text(row.class_or_program), text(row.section_name)]));
const timeRange = (row: Row) => row.start_time ? `${formatTime(text(row.start_time))} to ${formatTime(text(row.end_time))}` : "";

const ROWS_PER_JOB = 4;
/** The first rows of one job, then one row that says how many more there are. Nothing is dropped silently. */
function jobRows(key: string, rows: Row[], to: string | undefined, more: string, item: (row: Row) => Omit<WorkItem, "key">): WorkItem[] {
  const shown = rows.slice(0, ROWS_PER_JOB).map((row, index): WorkItem => ({ to, ...item(row), key: `${key}-${index}` }));
  const rest = rows.length - shown.length;
  return rest > 0 ? [...shown, { key: `${key}-more`, icon: "more", title: `${rest} more ${more}`, to, action: "View all" }] : shown;
}

export interface StaffWorkspaceProps extends RoleWorkspaceProps {
  roleName: string;
  /** One plain sentence under the greeting, for a person without a role dashboard. */
  note?: string;
}

/** The dashboard of one staff member. What it shows per role is set in roleWorkspaceConfig.ts. */
export function StaffWorkspace({ name, roleCode, roleName, note }: StaffWorkspaceProps) {
  const notifications = useAppSelector(selectNotifications);
  const tenantId = useAppSelector((s) => s.auth?.user?.tenantId) ?? "";
  const permissions = useAppSelector((s) => s.tenantPermissions?.current);
  // Permissions that belong to another tenant are never used for this one.
  const ownPermissions = permissions && (!tenantId || !permissions.tenantId || permissions.tenantId === tenantId) ? permissions : null;
  const allowedActions = ownPermissions?.allowedActions ?? NO_ACTIONS;
  const activeInstitutionId = ownPermissions?.institutionId ?? "";

  const isUniversityAdmin = roleCode === "UNIVERSITY_ADMIN";
  const isTeacher = TEACHING_ROLES.has(roleCode);
  const isApprovalsOnly = APPROVALS_ONLY_ROLES.has(roleCode);
  const isInstitutionAdmin = roleCode === "SCHOOL_ADMIN" || roleCode === "COLLEGE_ADMIN";

  // The server applies the tenant, institution and permission rules to every metric.
  const loadsSummary = Boolean(tenantId) && !isApprovalsOnly;
  const needsSummary = loadsSummary && usesSummary(roleCode);
  const [summary, setSummary] = useState<DashboardSummary | null>(null);
  const [summaryLoading, setSummaryLoading] = useState(loadsSummary);
  const [summaryError, setSummaryError] = useState<string | null>(null);
  const [summaryDenied, setSummaryDenied] = useState(false);
  const [metricOverrides, setMetricOverrides] = useState<Record<string, DashboardMetricResult>>({});
  const [refreshVersion, setRefreshVersion] = useState(0);
  const [updatedAt, setUpdatedAt] = useState<Date | null>(null);
  const lastLoadRef = useRef(0);
  const metricContextRef = useRef({ tenantId, roleCode, refreshVersion });
  metricContextRef.current = { tenantId, roleCode, refreshVersion };

  // University Admin reads the shared, cached institution list instead of its own copy.
  const institutions = useInstitutions(tenantId, { enabled: isUniversityAdmin });
  const reloadInstitutions = institutions.reload;

  const refresh = useCallback(() => {
    setRefreshVersion((version) => version + 1);
    if (isUniversityAdmin) void reloadInstitutions();
    void refreshNotifications(tenantId);
  }, [isUniversityAdmin, reloadInstitutions, tenantId]);

  // A different person, role or tenant starts clean. A plain refresh does not clear anything, so
  // the figures on screen stay put while the new ones load (no flashing skeletons).
  useEffect(() => {
    setSummary(null);
    setMetricOverrides({});
    setSummaryError(null);
    setSummaryDenied(false);
    setUpdatedAt(null);
  }, [roleCode, tenantId]);

  useEffect(() => {
    lastLoadRef.current = Date.now();
    if (!loadsSummary) {
      setSummaryLoading(false);
      return undefined;
    }
    let active = true;
    setSummaryLoading(true);
    setSummaryError(null);
    setSummaryDenied(false);
    const load = async () => {
      try {
        const response = await dashboardService.getSummary(tenantId);
        if (active) {
          setSummary(response.data);
          setMetricOverrides({});
          setUpdatedAt(new Date());
        }
      } catch (error) {
        if (active) {
          const denied = statusOf(error) === 403;
          setSummaryDenied(denied);
          setSummaryError(denied
            ? "You don't have access to these dashboard figures. Contact your Admin if you need access."
            : LOAD_FAILED);
        }
      } finally {
        if (active) setSummaryLoading(false);
      }
    };
    void load();
    return () => {
      active = false;
    };
  }, [loadsSummary, tenantId, roleCode, refreshVersion]);

  // Re-read when the person comes back to this tab, so work finished on another screen is gone
  // without a manual reload. Quick tab switches do not refetch.
  useEffect(() => {
    if (!tenantId) return undefined;
    const onVisible = () => {
      if (document.visibilityState === "visible" && Date.now() - lastLoadRef.current > FOCUS_REFRESH_MS) refresh();
    };
    document.addEventListener("visibilitychange", onVisible);
    return () => document.removeEventListener("visibilitychange", onVisible);
  }, [tenantId, refresh]);

  const retryMetric = async (key: string) => {
    if (!tenantId) return;
    const asked = metricContextRef.current;
    const isCurrent = () => metricContextRef.current.tenantId === asked.tenantId
      && metricContextRef.current.roleCode === asked.roleCode
      && metricContextRef.current.refreshVersion === asked.refreshVersion;
    setMetricOverrides((current) => ({ ...current, [key]: LOADING }));
    try {
      const response = await dashboardService.getMetric(tenantId, key);
      if (isCurrent()) setMetricOverrides((current) => ({ ...current, [key]: response.data }));
    } catch (error) {
      if (!isCurrent()) return;
      setMetricOverrides((current) => ({ ...current, [key]: { status: statusOf(error) === 403 ? "DENIED" : "ERROR", message: LOAD_FAILED } }));
    }
  };

  const base = tenantId ? `/api/tenants/${tenantId}` : null;
  const teacher = base && isTeacher ? `${base}/portal/teacher` : null;
  const toMark = useList(teacher && `${teacher}/attendance-to-mark`, refreshVersion);
  const classes = useList(teacher && `${teacher}/timetable`, refreshVersion);
  const homework = useList(teacher && `${teacher}/homework-to-check`, refreshVersion);
  const marks = useList(teacher && `${teacher}/marks-due`, refreshVersion);
  const inbox = useList(base && isApprovalsOnly ? `${base}/approvals/inbox` : null, refreshVersion);

  const institutionId = summary?.institutionId ?? activeInstitutionId;
  const notificationsKnown = notifications.hasReadState || notifications.items.length > 0;
  const notificationFigure = (value: number): DashboardMetricResult => notificationsKnown
    ? { status: "SUCCESS", value }
    : { status: notifications.error ? "ERROR" : "LOADING" };
  const unread = notifications.hasReadState ? notifications.unreadCount : notifications.items.filter((item) => !item.readAt).length;

  const local: FigureInput["local"] = {
    approvals: notifications.approvalCountStatus === "ready"
      ? { status: "SUCCESS", value: notifications.pendingApprovalCount }
      : { status: notifications.approvalCountStatus === "error" ? "ERROR" : "LOADING" },
    unreadNotifications: notificationFigure(unread),
    leaveBalance: LOADING,
    leaveRequestsPending: LOADING,
  };
  if (isUniversityAdmin) {
    const items = institutions.institutions;
    local.institutions = institutions.error
      ? { status: statusOf(institutions.error) === 403 ? "DENIED" : "ERROR" }
      : institutions.loading && items.length === 0 ? LOADING
        : { status: "SUCCESS", value: { total: items.length, active: items.filter((item) => item.status === "ACTIVE").length } };
  }
  if (isTeacher) {
    local.attendanceToMark = listFigure(toMark);
    local.classesToday = listFigure(classes);
    local.homeworkToCheck = listFigure(homework);
    local.marksDue = listFigure(marks);
  }
  if (isApprovalsOnly) {
    // This role's dashboard is about leave requests only, so any other kind of request is left out.
    const leaveOnly = (rows: Row[]) => rows.filter((row) => row.subjectType === "LEAVE_REQUEST");
    // Everyone may read their own inbox, so a refusal is a fault to retry: the card stays, never a false 0.
    const ownInbox: ListState = inbox.status === "denied" ? { ...inbox, status: "error" } : inbox;
    local.leaveToDecide = listFigure(ownInbox, (rows) => leaveOnly(rows).length);
    local.longestLeaveWait = listFigure(ownInbox, (rows) => {
      const times = leaveOnly(rows).map((row) => new Date(text(row.requestedAt)).getTime()).filter(Number.isFinite);
      return times.length > 0 ? Math.max(0, Math.floor((Date.now() - Math.min(...times)) / DAY_MS)) : null;
    });
    local.notificationsThisWeek = notificationFigure(notifications.items.filter((item) => Date.now() - new Date(item.createdAt).getTime() < 7 * DAY_MS).length);
  }

  const input: FigureInput = { summary, overrides: metricOverrides, local, allowedActions, institutionId };
  const summaryPending = needsSummary && summaryLoading && !summary;
  // Leave is read only when it is going to be shown (a teacher sees the balance beside the leave shortcut).
  const planned = summaryPending || isInstitutionAdmin ? [] : arrangeFigures(roleCode, input).cards.map((figure) => figure.key);
  const balances = useList(base && (isTeacher || planned.includes("leaveBalance")) ? `${base}/me/leave-balances` : null, refreshVersion);
  const leaveRequests = useList(base && planned.includes("leaveRequestsPending") ? `${base}/me/leave-requests` : null, refreshVersion);
  local.leaveBalance = ownFigure(balances, daysLeft);
  local.leaveRequestsPending = ownFigure(leaveRequests, (rows) => rows.filter((row) => row.status === "PENDING" || row.status === "BLOCKED").length);
  const { cards, extras } = arrangeFigures(roleCode, input);

  const shortcuts = useMemo(() => buildShortcuts(roleCode, allowedActions), [roleCode, allowedActions]);

  const canManageStructure = allowedActions.includes("STRUCTURE_MANAGE");
  const isLeadership = ADMIN_ROLES.has(roleCode) || PRINCIPAL_ROLES.has(roleCode);
  const engagementSlot = tenantId && isLeadership && (isInstitutionAdmin || canOpen("/engagement", allowedActions)) && (
    <div className="app-dashboard__extension-slot" data-feature-slot="C19">
      <EngagementLeadershipPanel tenantId={tenantId} />
      {activeInstitutionId && ADMIN_ROLES.has(roleCode) && canManageStructure
        && <EngagementFeatureSwitch tenantId={tenantId} institutionId={activeInstitutionId} />}
    </div>
  );

  if (isInstitutionAdmin && tenantId) {
    return (
      <AdminOverview
        name={name}
        college={roleCode === "COLLEGE_ADMIN"}
        tenantId={tenantId}
        institutionId={institutionId}
        summary={summary}
        overrides={metricOverrides}
        loading={summaryLoading}
        loadError={summaryError}
        loadDenied={summaryDenied}
        refreshKey={refreshVersion}
        onRefresh={refresh}
        onRetryMetric={(key) => void retryMetric(key)}
        extension={engagementSlot}
      />
    );
  }

  const retryFigure = (figure: Figure) => {
    const retryNotifications = () => void refreshNotifications(tenantId);
    const own: Partial<Record<FigureKey, () => void>> = {
      attendanceToMark: toMark.retry, classesToday: classes.retry, homeworkToCheck: homework.retry, marksDue: marks.retry,
      leaveToDecide: inbox.retry, longestLeaveWait: inbox.retry, leaveBalance: balances.retry, leaveRequestsPending: leaveRequests.retry,
      approvals: retryNotifications, unreadNotifications: retryNotifications, notificationsThisWeek: retryNotifications,
      institutions: () => void reloadInstitutions(),
    };
    const retry = own[figure.key];
    if (retry) retry();
    else void retryMetric(figure.source);
  };

  // While a refresh runs, keep showing what is already on screen. Skeletons are for the first load only.
  const firstLoad = summaryPending || (isTeacher && [toMark, classes, homework, marks].every((list) => list.status === "loading"));
  const all = [...cards, ...extras];
  const failedExtras = extras.filter((figure) => figure.status === "ERROR");
  const summaryFailed = needsSummary && Boolean(summaryError) && !summaryDenied && !summary;
  const somethingFailed = summaryFailed || all.some((figure) => figure.status === "ERROR");
  const isNew = summary?.totalStudents === 0 && summary.totalStaff === 0;

  // The banner says one thing: the most important work, or that there is none (only when everything was read).
  const urgent = all.find((figure) => figure.task);
  const setupStep = canManageStructure ? summary?.setup?.find((step) => !step.done) : undefined;
  let hero: DashboardHeroProps;
  if (urgent?.task) hero = { kicker: "Most important now", title: urgent.task.title, text: taskDetail(urgent), to: urgent.to, action: urgent.task.action };
  else if (isNew && setupStep) hero = { kicker: "Next step", title: setupStep.label, text: setupStep.hint, to: canOpen(setupStep.path, allowedActions) ? setupStep.path : undefined, action: "Do this now" };
  else if (somethingFailed) hero = { kicker: "Today", title: "Some figures could not be loaded", text: "Use Try again to see your latest work." };
  else if (all.some((figure) => figure.status === "LOADING")) hero = { kicker: "Today", title: "Getting your latest work", text: "This takes a moment." };
  else hero = { kicker: "Today", title: "You are all caught up", text: "Nothing needs your action right now." };

  const pageLink = (path: string) => canOpen(path, allowedActions) ? path : undefined;
  let jobs = toWorkItems(cards, extras);
  if (isTeacher) {
    // A teacher works through the rows themselves, so each job lists its classes instead of one total.
    const listed = ["attendanceToMark", "homeworkToCheck", "marksDue"];
    jobs = [
      ...jobRows("attendance", toMark.rows, pageLink("/academic/attendance"), "classes to mark", (row) => ({
        icon: "check-circle", title: `Mark attendance: ${className(row) || "your class"}`, action: "Mark", tone: "warning",
        // AC-15: the register opens on this class.
        ...(row.section_id && pageLink("/academic/attendance")
          ? { to: `/academic/attendance?section=${encodeURIComponent(text(row.section_id))}${row.institution_id ? `&institution=${encodeURIComponent(text(row.institution_id))}` : ""}` }
          : {}),
        detail: joined(row.period_no == null ? "" : `Period ${text(row.period_no)}`, timeRange(row)),
      })),
      ...jobRows("homework", homework.rows, pageLink("/academic/assignments/review"), "homework tasks to check", (row) => ({
        icon: "book", title: `Check homework: ${text(row.title) || "Homework"}`, action: "Check",
        detail: joined(className(row), row.awaiting_check == null ? "" : `${plural(Number(row.awaiting_check), "submission")} to check`),
      })),
      ...jobRows("marks", marks.rows, pageLink("/academic/marks"), "marks sheets to finish", (row) => ({
        icon: "edit", title: `Enter marks: ${text(row.exam_name) || "Exam"}`, action: "Enter",
        detail: joined(className(row), row.status === "REJECTED" ? "Sent back to you" : "Not sent yet"),
      })),
      ...jobs.filter((job) => !listed.includes(job.key)),
    ];
  }

  const classRows = [...classes.rows]
    .sort((a, b) => text(a.start_time).localeCompare(text(b.start_time)))
    .map((row, index): WorkItem => ({
      key: `${text(row.slot_key)}-${index}`, icon: "calendar",
      title: joined(text(row.subject_name), className(row)) || "Class",
      detail: joined(timeRange(row), row.room_label ? `Room ${text(row.room_label)}` : "", row.is_online ? "Online" : "", row.substituted ? "You are covering this class" : ""),
      control: tenantId && row.is_online && row.slot_key
        ? <JoinClassButton tenantId={tenantId} slotId={text(row.slot_key)} title={joined(text(row.subject_name), className(row), timeRange(row))} /> : undefined,
    }));

  const todo = (
    <WorkList
      title="To do today" description="Most important first" items={jobs} loading={firstLoad}
      error={jobs.length === 0 && somethingFailed ? "Some of your work could not be loaded." : null} onRetry={refresh}
    />
  );
  const showNotices = !isApprovalsOnly && Boolean(tenantId && institutionId) && canOpen("/notices", allowedActions);
  const balance = local.leaveBalance;
  const leaveNote = isTeacher && balance.status === "SUCCESS" && balance.value != null ? `${plural(Number(balance.value), "day")} of leave left. ` : "";

  return (
    <DashboardShell title={renderGreeting(name)} subtitle={roleName} onRefresh={tenantId ? refresh : undefined} refreshing={summaryLoading} updatedAt={updatedAt}>
      {note && <p role="note">{note}</p>}
      {!firstLoad && <DashboardHero {...hero} />}
      {summaryFailed && (
        <ErrorState title="Could not load your work figures" message={summaryError ?? LOAD_FAILED}
          action={<Button size="sm" variant="secondary" onClick={refresh} disabled={summaryLoading}>Try again</Button>} />
      )}
      <KpiRow cards={cards.map((figure) => toCard(figure, retryFigure))} loading={firstLoad} />

      {canManageStructure && summary?.setup && (
        <SetupGuideCard steps={summary.setup} institutionType={roleDashboardByCode(roleCode)?.level === "College" ? "COLLEGE" : "SCHOOL"} tenantId={tenantId} institutionId={institutionId} />
      )}

      {showNotices
        ? <DashColumns>{todo}<NoticesPanel tenantId={tenantId} institutionId={institutionId} refreshKey={refreshVersion} /></DashColumns>
        : todo}
      {failedExtras.length > 0 && (
        <div className="app-dashboard__data-status" role="status">
          <span>Could not load: {failedExtras.map((figure) => figure.label).join(", ")}.</span>
          <Button size="sm" variant="tertiary" onClick={() => failedExtras.forEach(retryFigure)}>Try again</Button>
        </div>
      )}

      {isTeacher && classes.status !== "denied" && (
        <WorkList
          title="Today's classes" description="In time order, with any class you are covering" items={classRows}
          loading={classes.status === "loading"} error={classes.status === "error" ? "Your classes could not be loaded." : null} onRetry={classes.retry}
          emptyTitle={classes.status === "none" ? "No classes assigned yet" : "No classes today"}
          emptyText={classes.status === "none" ? "Your Admin gives you classes and subjects under Academic setup." : "Nothing is on your timetable for today."}
          link={pageLink("/academic/timetable") ? { label: "Open timetable", to: "/academic/timetable" } : undefined}
        />
      )}

      <ShortcutGrid items={shortcuts.map((item) => item.to === "/self-service" ? { ...item, description: leaveNote + item.description } : item)} />

      {isTeacher && tenantId && (
        <>
          <SchoolLeadershipPanel tenantId={tenantId} />
          <ClassParentContactsPanel tenantId={tenantId} />
          <EngagementTeacherPanel tenantId={tenantId} endpoint={`/api/tenants/${tenantId}/engagement/teacher`} />
        </>
      )}
      {engagementSlot}
    </DashboardShell>
  );
}

export function RoleWorkspace({ name, roleCode }: RoleWorkspaceProps) {
  const role = roleDashboardByCode(roleCode);
  return role ? <StaffWorkspace name={name} roleCode={role.code} roleName={role.name} /> : null;
}
