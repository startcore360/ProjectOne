import type { IconName } from "../../../components/ui/Icon";
import { familyQuickActions } from "../../role-previews/roleDashboardCatalog";
import type { DashboardSummary } from "../api/dashboardService";

/**
 * Fixed lookup tables for the role dashboard. They live at module level so they are built once,
 * not on every render of RoleWorkspace.
 */

export const ADMIN_ROLES = new Set(["UNIVERSITY_ADMIN", "COLLEGE_ADMIN", "SCHOOL_ADMIN", "MANAGEMENT"]);
export const PRINCIPAL_ROLES = new Set(["PRINCIPAL_COLLEGE", "SCHOOL_PRINCIPAL"]);
export const TEACHING_ROLES = new Set(["CLASS_TEACHER", "SUBJECT_TEACHER", "PROFESSOR", "ASSOCIATE_PROFESSOR", "ASSISTANT_PROFESSOR"]);

// Summary metrics are evaluated under the authenticated tenant and active institution scope.
export const SCOPED_SUMMARY_ROLES = new Set(["SCHOOL_ADMIN", "COLLEGE_ADMIN", "SCHOOL_PRINCIPAL", "PRINCIPAL_COLLEGE"]);

export const MONEY_KEYS = ["feesCollectedThisMonth", "feesDueToday", "overdueFees", "revenueTrend"];
export const ATTENTION_KEYS = ["pendingApprovals", "pendingAdmissions", "documentsPending", "overdueFees"];

export type QuickAction = { label: string; href: string; description: string };
export type MetricSpec = { key: string; label: string; icon: IconName; href: string };

export const rupees = (value: number) =>
  new Intl.NumberFormat("en-IN", { style: "currency", currency: "INR", maximumFractionDigits: 0 }).format(value);

const PRINCIPAL_ACTIONS: QuickAction[] = [
  { label: "Attendance", href: "/academic/attendance", description: "Review attendance registers and exceptions" },
  { label: "Results", href: "/academic/results", description: "Review results and publication readiness" },
  { label: "Notices", href: "/notices", description: "Institution-wide announcements and notices" },
];

const SCHOOL_ADMIN_ACTIONS: QuickAction[] = [
  { label: "Classes & sections", href: "/admin/setup/structure", description: "School academic structure and sections" },
  { label: "Users & roles", href: "/admin/users", description: "Manage school identities and access" },
  { label: "Staff directory", href: "/admin/staff", description: "Staff records and assignments" },
  { label: "Admissions", href: "/admissions/scrutiny", description: "Review applications and documents" },
  { label: "Timetable", href: "/academic/timetable", description: "Plan classes and teaching periods" },
  { label: "Fee structure", href: "/finance/structures", description: "Set up fees and invoices" },
  { label: "Notices", href: "/notices", description: "Publish a notice to staff, students and parents" },
];

const COLLEGE_ADMIN_ACTIONS: QuickAction[] = [
  { label: "Academic setup", href: "/admin/setup/structure", description: "Departments, programmes and academic structure" },
  { label: "Users & roles", href: "/admin/users", description: "Manage college identities and access" },
  { label: "Staff directory", href: "/admin/staff", description: "Faculty and staff records" },
  { label: "Admissions", href: "/admissions/scrutiny", description: "Review applications and documents" },
  { label: "Timetable", href: "/academic/timetable", description: "Plan classes and teaching periods" },
  { label: "Fee structure", href: "/finance/structures", description: "Set up fees and invoices" },
  { label: "Notices", href: "/notices", description: "Publish a notice to staff, students and parents" },
];

const COMMUNITY_ACTIONS = [
  "COMMUNITY_LIKE_COMMENT", "COMMUNITY_POST_DIRECT", "COMMUNITY_POST_SUBMIT",
  "COMMUNITY_POST_APPROVE", "COMMUNITY_COMMENT_HIDE", "EVENT_PROPOSE", "EVENT_APPROVE", "EVENT_RSVP",
];

/** Quick actions for one role, including the optional approvals and community entries. */
export function buildQuickActions(
  roleCode: string,
  family: string,
  options: { activeInstitutionId: string; pendingApprovalCount: number; grantedActions: string[] },
): QuickAction[] {
  const { activeInstitutionId, pendingApprovalCount, grantedActions } = options;
  let base: QuickAction[];
  if (PRINCIPAL_ROLES.has(roleCode)) base = PRINCIPAL_ACTIONS;
  else if (TEACHING_ROLES.has(roleCode)) {
    base = [
      { label: "Leave and requests", href: "/self-service", description: "Apply for leave and see your requests" },
      ...(activeInstitutionId
        ? [{ label: "My check-in", href: "/admin/institutions/" + activeInstitutionId + "/staff-attendance/check-in", description: "Check in and out for your own work day (separate from student attendance)" }]
        : []),
    ];
  } else if (roleCode === "SCHOOL_ADMIN") base = SCHOOL_ADMIN_ACTIONS;
  else if (roleCode === "COLLEGE_ADMIN") base = COLLEGE_ADMIN_ACTIONS;
  else base = (familyQuickActions as Record<string, QuickAction[]>)[family] ?? [];

  const withApprovals = pendingApprovalCount > 0
    ? [...base, { label: "Approval inbox", href: "/approvals", description: "Review approval requests assigned to your active role" }]
    : base;
  // C18: show the small entry point only to roles granted at least one existing Community action.
  const canOpenCommunity = grantedActions.some((action) => COMMUNITY_ACTIONS.includes(action));
  return canOpenCommunity
    ? [...withApprovals, {
        label: "Upcoming events",
        href: "/community?view=events",
        description: "See approved events for your permitted audiences and open the academic calendar",
      }]
    : withApprovals;
}

const PRINCIPAL_METRICS: MetricSpec[] = [
  { key: "studentAttendanceToday", label: "Attendance today", icon: "users", href: "/academic/attendance" },
  // BLK-06 (retest 22 Dec): marks the Principal must approve (on the Marks page) are counted apart from
  // report cards ready to publish (on the Results page); one tile used to mix the two and read 0.
  { key: "marksAwaitingApproval", label: "Marks papers awaiting approval", icon: "file-text", href: "/approvals" },
  { key: "resultsAwaitingApproval", label: "Results ready to publish", icon: "file-text", href: "/academic/results" },
  { key: "overdueFees", label: "Overdue fees", icon: "clock", href: "/finance/invoices" },
  { key: "staffOnLeave", label: "Staff on leave", icon: "users", href: "/admin/institutions" },
  { key: "pendingApprovals", label: "Pending approvals", icon: "file-text", href: "/approvals" },
  { key: "substitutesNeededToday", label: "Staff absent or on leave today", icon: "calendar", href: "/academic/timetable" },
];

function adminMetrics(college: boolean): MetricSpec[] {
  return [
    { key: "students", label: "Students", icon: "users", href: "/admin/students" },
    { key: "staff", label: college ? "Faculty and staff" : "Staff", icon: "users", href: "/admin/staff" },
    { key: "pendingAdmissions", label: "Pending admissions", icon: "file-text", href: "/admissions/scrutiny" },
    { key: "documentsPending", label: "Documents pending", icon: "file-text", href: "/admissions/scrutiny" },
    { key: "staffAttendanceToday", label: "Staff attendance today", icon: "calendar", href: "/admin/institutions" },
    { key: "studentAttendanceToday", label: "Student attendance today", icon: "users", href: "/academic/attendance" },
    { key: "feesCollectedThisMonth", label: "Fees collected this month", icon: "chart", href: "/finance/invoices" },
    { key: "feesDueToday", label: "Fees due today", icon: "clock", href: "/finance/invoices" },
    { key: "overdueFees", label: "Overdue fees", icon: "clock", href: "/finance/invoices" },
    { key: "pendingApprovals", label: "Pending approvals", icon: "file-text", href: "/approvals" },
    { key: "revenueTrend", label: "Six-month revenue", icon: "chart", href: "/finance/invoices" },
  ];
}
const SCHOOL_METRICS = adminMetrics(false);
const COLLEGE_METRICS = adminMetrics(true);

export function metricSpecsFor(roleCode: string): MetricSpec[] {
  if (roleCode === "UNIVERSITY_ADMIN") return [];
  if (PRINCIPAL_ROLES.has(roleCode) || roleCode === "MANAGEMENT") return PRINCIPAL_METRICS;
  if (ADMIN_ROLES.has(roleCode)) return roleCode === "COLLEGE_ADMIN" ? COLLEGE_METRICS : SCHOOL_METRICS;
  return [];
}

export type FormattedMetric = { value: string; context: string; trend?: Array<{ month?: string; amount?: number }> };

export function formatMetric(key: string, value: unknown, summary: DashboardSummary | null): FormattedMetric {
  if (key === "staffAttendanceToday" || key === "studentAttendanceToday") {
    const v = (value ?? {}) as Record<string, number>;
    const present = Number(v.present ?? 0);
    const absent = Number(v.absent ?? 0);
    const onLeave = Number(v.onLeave ?? 0);
    const extra = key === "staffAttendanceToday"
      ? Number(v.late ?? 0) + " late · " + Number(v.notYetIn ?? 0) + " not yet in"
      : Number(v.marked ?? 0) + " attendance marks";
    return { value: String(present) + " present", context: String(absent) + " absent · " + String(onLeave) + " on leave · " + extra };
  }
  if (key === "feesDueToday" || key === "overdueFees") {
    const v = (value ?? {}) as { amount?: number; invoices?: number };
    return { value: rupees(Number(v.amount ?? 0)), context: String(v.invoices ?? 0) + " invoices" };
  }
  if (key === "revenueTrend" && Array.isArray(value)) {
    const rows = value as Array<{ month?: string; amount?: number }>;
    const total = rows.reduce((sum, item) => sum + Number(item.amount ?? 0), 0);
    const latest = rows[rows.length - 1];
    return { value: rupees(total), context: "Six months · latest " + (latest?.month ?? "month") + ": " + rupees(Number(latest?.amount ?? 0)), trend: rows };
  }
  if (key === "feesCollectedThisMonth") return { value: rupees(Number(value ?? 0)), context: "Collected in the current month" };
  return {
    value: String(value ?? 0),
    context: summary?.institutionId ? "Current institution total" : summary?.institutionScope === "ALL" ? "All colleges total" : summary?.institutionScope === "LIST" ? "Assigned institutions total" : "Institution scope unavailable",
  };
}

/** The five personal feeds a teacher sees. Built once per tenant. */
export function teacherFeeds(tenantId: string) {
  return [
    { title: "Today’s timetable", endpoint: `/api/tenants/${tenantId}/portal/teacher/timetable`, emptyTitle: "No published periods today", emptyMessage: "No published slots are assigned to you today. Contact your Academic Admin if you expected a class.", description: "Your classes today, including any you are covering", notAssignedMessage: "You have no classes yet. Your school admin assigns classes and subjects under Academic structure.", actionHref: "/academic/timetable", actionLabel: "Open timetable" },
    { title: "Classes needing attendance", endpoint: `/api/tenants/${tenantId}/portal/teacher/attendance-to-mark`, emptyTitle: "All attendance marked", emptyMessage: "There are no scheduled classes awaiting your attendance marking today.", description: "Your classes still waiting for today's attendance", notAssignedMessage: "No classes are assigned to you yet, so there is no attendance to mark.", actionHref: "/academic/attendance", actionLabel: "Open marking screen" },
    { title: "Homework to check", endpoint: `/api/tenants/${tenantId}/portal/teacher/homework-to-check`, emptyTitle: "No homework to check", emptyMessage: "There are no submitted homework items awaiting your review.", description: "Submitted homework waiting for you", notAssignedMessage: "No subjects are assigned to you yet, so there is no homework to check.", actionHref: "/academic/assignments/review", actionLabel: "Open submissions to check" },
    { title: "Marks due", endpoint: `/api/tenants/${tenantId}/portal/teacher/marks-due`, emptyTitle: "No marks due", emptyMessage: "There are no draft or returned marks submissions awaiting your entry.", description: "Marks you still need to enter", notAssignedMessage: "No subjects are assigned to you yet, so no marks are due.", actionHref: "/academic/marks", actionLabel: "Open marks entry" },
    { title: "My leave balance", endpoint: `/api/tenants/${tenantId}/me/leave-balances`, emptyTitle: "No leave balance yet", emptyMessage: "Your leave balance isn't set up for this year. Ask HR or your school admin.", description: "Your own staff leave" },
  ];
}
