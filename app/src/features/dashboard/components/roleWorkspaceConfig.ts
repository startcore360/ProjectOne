import type { IconName } from "../../../components/ui/Icon";
import { personalNavigation, tenantNavigation } from "../../../layout/navigationConfig";
import { TENANT_ROUTE_ACTIONS as A } from "../../../routes/tenantRouteActions";
import type { DashboardMetricResult, DashboardSummary } from "../api/dashboardService";
import type { DashCard, Shortcut, WorkItem } from "./kit";
import { FIGURES, type FigureDef, type FigureKey, type View } from "./roleWorkspaceFigures";

/**
 * What each staff role sees on its dashboard, as plain data: the order of figures per role
 * (ROLE_FIGURES), the fillers and the shortcuts. The figures themselves are in roleWorkspaceFigures.ts;
 * RoleWorkspace.tsx only loads and draws them.
 */

export type { FigureKey } from "./roleWorkspaceFigures";
export { plural } from "./roleWorkspaceFigures";

export const ADMIN_ROLES = new Set(["UNIVERSITY_ADMIN", "COLLEGE_ADMIN", "SCHOOL_ADMIN", "MANAGEMENT"]);
export const PRINCIPAL_ROLES = new Set(["PRINCIPAL_COLLEGE", "SCHOOL_PRINCIPAL"]);
export const TEACHING_ROLES = new Set(["CLASS_TEACHER", "SUBJECT_TEACHER", "PROFESSOR", "ASSOCIATE_PROFESSOR", "ASSISTANT_PROFESSOR"]);
/** Sees only the leave requests sent to them and their own notifications, nothing else about the school. */
export const APPROVALS_ONLY_ROLES = new Set(["GOVERNING_BODY_APPROVER"]);

/** Every role always shows exactly this many cards (user decision 25 Dec 2026). */
export const CARD_COUNT = 4;
const MAX_SHORTCUTS = 6;

/** Decided on the raw number. (Reading the formatted text once made 10 count as zero.) */
export const isZero = (count: number) => !(count > 0);

// ---------------------------------------------------------------- pages the person may open

/** Pages that have a route but no menu entry. Codes match the gates in Routes.tsx. */
const EXTRA_PAGES: Record<string, readonly string[] | null> = {
  "/profile": null,
  "/community": A.community,
  "/engagement": ["ATTENDANCE_VIEW", "REPORTS_VIEW", "STAFF_RECORD_VIEW"],
  "/academic/assignments/review": ["ASSIGNMENT_EVALUATE"],
  "/academic/hall-tickets": ["HALL_TICKET_GENERATE", "HALL_TICKET_OVERRIDE", "HALL_TICKET_CHECKS_SET"],
  "/academic/attendance/shortage": ["ATTENDANCE_VIEW"],
  "/admin/institutions/:id/leave-calendar": A.staffRecords,
  "/admin/institutions/:id/staff-attendance/check-in": A.staffCheckIn,
};

const PAGE_ACTIONS = new Map<string, readonly string[] | null>([
  ...(["school", "college", "university"] as const).flatMap((level) => tenantNavigation(level)),
  ...personalNavigation,
].map((item) => [item.to, item.anyOf ?? null]));
for (const [path, actions] of Object.entries(EXTRA_PAGES)) PAGE_ACTIONS.set(path, actions);

/** True only for a known page whose gate the person passes. An unknown page is never linked. */
export function canOpen(path: string, allowedActions: readonly string[]): boolean {
  const page = path.split(/[?#]/)[0].replace(/^\/admin\/institutions\/[^/]+\//, "/admin/institutions/:id/");
  const actions = PAGE_ACTIONS.get(page);
  if (actions === undefined) return false;
  return actions === null || actions.some((action) => allowedActions.includes(action));
}

const firstOpen = (paths: readonly string[], allowedActions: readonly string[], institutionId: string) => paths
  .filter((path) => institutionId || !path.includes(":id"))
  .map((path) => path.replace(":id", institutionId))
  .find((path) => canOpen(path, allowedActions));

// ---------------------------------------------------------------- the order per role

/** One place in the order. With two keys the first that is above zero takes the place; the other moves down. */
type Slot = FigureKey | readonly FigureKey[];

const PRINCIPAL: Slot[] = ["approvals", "studentAttendanceToday", ["marksAwaitingApproval", "resultsAwaitingApproval"], "feesCollectedThisMonth", "studentsAtRisk", "staffOnLeave", "overdueFees"];
const OWNER: Slot[] = ["approvals", "feesCollectedThisMonth", "studentAttendanceToday", "resultsAwaitingApproval", "overdueFees", "staff"];
const FINANCE: Slot[] = ["paymentsPending", "overdueFees", "feesCollectedToday", "feesCollectedThisMonth", "payrollStatus"];
const HR: Slot[] = ["leaveToVerify", "staffDocumentsToVerify", "staff", "staffOnLeave"];
const TEACHING: Slot[] = ["attendanceToMark", "classesToday", "homeworkToCheck", "marksDue"];
const EXAMS: Slot[] = ["resultsAwaitingApproval", "upcomingExams", "hallTicketsIssued"];
const LIBRARY: Slot[] = ["booksOverdue", "bookReservations", "booksIssuedToday", "libraryFinesDue"];
const OFFICE: Slot[] = ["certificateRequestsOpen", "studentsWithoutIdCard", "students"];
const TRANSPORT: Slot[] = ["transportRoutes", "transportSeats", "transportSeatsFree", "myRoutes"];
const IT: Slot[] = ["usersPendingActivation", "usersActive", "usersDeactivated"];

/** Most important first. A role that is not listed shows only the fillers. */
const ROLE_FIGURES: Record<string, Slot[]> = {
  SCHOOL_PRINCIPAL: PRINCIPAL, PRINCIPAL_COLLEGE: PRINCIPAL, VICE_PRINCIPAL_SCHOOL: PRINCIPAL, VICE_PRINCIPAL_COLLEGE: PRINCIPAL,
  MANAGEMENT: OWNER, VICE_CHANCELLOR: OWNER,
  UNIVERSITY_ADMIN: ["institutions", "students", "staff", "studentAttendanceToday", "feesCollectedThisMonth", "overdueFees", "upcomingExams"],
  REGISTRAR: ["approvals", "staffOnLeave", "upcomingExams"],
  FINANCE_DIRECTOR: FINANCE, UNIVERSITY_ACCOUNTANT: FINANCE, COLLEGE_ACCOUNTANT: FINANCE, SCHOOL_ACCOUNTANT: FINANCE,
  PAYROLL_OFFICER: ["payrollStatus", "approvals"],
  HR_MANAGER: HR, HR_EXECUTIVE: HR, UNIVERSITY_HR_MANAGER: HR,
  HEAD_OF_DEPARTMENT: ["approvals", "departmentAttendanceToday", "departmentMarksToApprove", "departmentFaculty"],
  CLASS_TEACHER: TEACHING, SUBJECT_TEACHER: TEACHING, PROFESSOR: TEACHING, ASSOCIATE_PROFESSOR: TEACHING, ASSISTANT_PROFESSOR: TEACHING,
  CONTROLLER_OF_EXAMINATIONS: EXAMS, EXAMINATION_CLERK: EXAMS,
  LIBRARIAN: LIBRARY, LIBRARY_ASSISTANT: LIBRARY, SCHOOL_LIBRARIAN: LIBRARY,
  ADMISSION_OFFICER: ["pendingAdmissions", "documentsPending", "openAdmissionCycles"],
  RECORDS_OFFICER: OFFICE, OFFICE_STAFF: OFFICE, SCHOOL_OFFICE_STAFF: OFFICE, OFFICE_ADMIN_MANAGER: OFFICE,
  TRANSPORT_MANAGER: TRANSPORT, TRANSPORT_STAFF: TRANSPORT, DRIVER: ["myRoutes"],
  IT_ADMINISTRATOR: IT, SCHOOL_IT_SUPPORT: IT, SYSTEM_OPERATOR: IT,
  AUDIT_OFFICER: ["auditFindingsOpen"], COLLEGE_AUDIT_OFFICER: ["auditFindingsOpen"],
  COMPLIANCE_OFFICER: ["complianceReportsOpen", "governanceItemsPending"],
  LEGAL_OFFICER: ["governanceItemsPending", "grievancesOpen"],
  QUALITY_ASSURANCE_OFFICER: ["governanceItemsPending", "evidenceMapped"],
  ACCREDITATION_COORDINATOR_UNIVERSITY: ["evidenceMapped"], ACCREDITATION_COORDINATOR_COLLEGE: ["evidenceMapped"],
  DATA_PROTECTION_CONTACT: ["dataRequestsOpen"],
  INTERNAL_COMPLAINTS_COMMITTEE: ["grievancesOpen"],
  GOVERNING_BODY_APPROVER: ["leaveToDecide", "longestLeaveWait", "unreadNotifications", "notificationsThisWeek"],
};

/**
 * Fill the gap to four cards with the person's own data. These four never come back "denied"
 * (RoleWorkspace shows "Not set" or 0 when there is no leave record), so four cards are always possible.
 */
const FILLERS: FigureKey[] = ["approvals", "unreadNotifications", "leaveBalance", "leaveRequestsPending"];

/** Figures the browser works out itself; everything else comes from the dashboard summary. */
const LOCAL_FIGURES = new Set<FigureKey>([...FILLERS, "leaveToDecide", "longestLeaveWait", "notificationsThisWeek", "institutions", "attendanceToMark", "classesToday", "homeworkToCheck", "marksDue"]);

const roleSlots = (roleCode: string): Slot[] => ROLE_FIGURES[roleCode] ?? [];
export const usesSummary = (roleCode: string) => roleSlots(roleCode).flat().some((key) => !LOCAL_FIGURES.has(key));

// ---------------------------------------------------------------- building the page

export type Figure = {
  key: FigureKey;
  /** Metric key to send when trying again. */
  source: string;
  status: "SUCCESS" | "ERROR" | "LOADING";
  label: string;
  icon: IconName;
  to?: string;
  view?: View;
  task?: { title: string; detail: string; action: string; urgent: boolean };
};

export type FigureInput = {
  summary: DashboardSummary | null;
  overrides: Record<string, DashboardMetricResult>;
  /** Results for LOCAL_FIGURES. A missing one is hidden, the same as DENIED. */
  local: Partial<Record<FigureKey, DashboardMetricResult>>;
  allowedActions: readonly string[];
  institutionId: string;
};

const feesNotSetUp = (summary: DashboardSummary | null) => summary?.setup?.find((step) => step.key === "fees")?.done === false;

function buildFigure(key: FigureKey, input: FigureInput): Figure | null {
  const def: FigureDef = FIGURES[key];
  const { summary, overrides, local, allowedActions, institutionId } = input;
  if (def.money && feesNotSetUp(summary)) return null;
  const source = def.source ?? key;
  const total = key === "students" ? summary?.totalStudents : key === "staff" ? summary?.totalStaff : undefined;
  const result = LOCAL_FIGURES.has(key)
    ? local[key]
    : overrides[source] ?? summary?.metrics?.[source] ?? (total == null ? undefined : { status: "SUCCESS" as const, value: total });
  if (!result || result.status === "DENIED") return null;
  const base = { key, source, label: def.label, icon: def.icon, to: firstOpen(def.links, allowedActions, institutionId) };
  if (result.status !== "SUCCESS") return { ...base, status: result.status };
  const view = def.view(result.value, (other) => {
    const found = overrides[other] ?? summary?.metrics?.[other];
    return found?.status === "SUCCESS" ? found.value : undefined;
  });
  const task = def.task && !isZero(view.count)
    ? { title: def.task.title(view.count), detail: def.task.detail, action: def.task.action, urgent: Boolean(def.task.urgent) }
    : undefined;
  return { ...base, status: "SUCCESS", view, task };
}

/** The role's four cards, most important first, and the figures that did not fit. Pure, so it is easy to test. */
export function arrangeFigures(roleCode: string, input: FigureInput): { cards: Figure[]; extras: Figure[] } {
  const above = (figure: Figure) => !isZero(figure.view?.count ?? 0);
  const main: Figure[] = [];
  const moved: Figure[] = [];
  for (const slot of roleSlots(roleCode)) {
    const options = [slot].flat().map((key) => buildFigure(key as FigureKey, input)).filter((figure) => figure !== null);
    if (options.length === 0) continue;
    const chosen = options.find(above) ?? options[0];
    main.push(chosen);
    moved.push(...options.filter((figure) => figure !== chosen));
  }
  // The role's own figures come before the fillers, so one that lost its shared place steps back in first.
  while (main.length < CARD_COUNT && moved.length > 0) main.push(moved.shift()!);
  if (!APPROVALS_ONLY_ROLES.has(roleCode)) {
    for (const key of FILLERS) {
      if (main.some((figure) => figure.key === key)) continue;
      const figure = buildFigure(key, input);
      // Anyone can be sent something to approve, so a waiting request also shows when the cards are full.
      if (figure && (main.length < CARD_COUNT || (key === "approvals" && above(figure)))) main.push(figure);
    }
  }
  return { cards: main.slice(0, CARD_COUNT), extras: [...moved, ...main.slice(CARD_COUNT)] };
}

const tone = (figure: Figure): DashCard["tone"] => figure.task ? (figure.task.urgent ? "urgent" : "warning") : "neutral";

export const toCard = (figure: Figure, onRetry: (figure: Figure) => void): DashCard => ({
  key: figure.key, label: figure.label, icon: figure.icon, to: figure.to, tone: tone(figure),
  value: figure.view?.value ?? "—", context: figure.view?.context, progress: figure.view?.progress,
  status: figure.status === "SUCCESS" ? "ready" : figure.status === "ERROR" ? "error" : "loading",
  onRetry: () => onRetry(figure),
});

/** For money the amount matters more than the advice, so it is shown first. */
export const taskDetail = (figure: Figure) => typeof figure.view?.value === "string"
  ? `${figure.view.value} · ${figure.view.context}. ${figure.task?.detail ?? ""}`.trim()
  : figure.task?.detail ?? "";

/** Work first (in the role's order), then the other figures that did not fit in the cards. */
export function toWorkItems(cards: Figure[], extras: Figure[]): WorkItem[] {
  const tasks = [...cards, ...extras].filter((figure) => figure.task);
  const others = extras.filter((figure) => !figure.task && figure.view && !isZero(figure.view.count));
  return [...tasks, ...others].map((figure) => ({
    key: figure.key, icon: figure.icon, to: figure.to, tone: tone(figure),
    title: figure.task?.title ?? `${figure.label}: ${figure.view?.value}`,
    detail: figure.task ? taskDetail(figure) : figure.view?.context,
    action: figure.task?.action ?? "View",
  }));
}

// ---------------------------------------------------------------- shortcuts

const PAGES: Record<string, [label: string, description: string]> = {
  "/approvals": ["Approvals", "Requests waiting for a decision"],
  "/academic/attendance": ["Attendance", "Registers and attendance marking"],
  "/academic/results": ["Publish results", "Check and publish report cards"],
  "/academic/marks": ["Marks", "Enter and approve marks"],
  "/academic/exams": ["Exams", "Plan exam dates and rooms"],
  "/academic/hall-tickets": ["Hall tickets", "Prepare and issue hall tickets"],
  "/academic/timetable": ["Timetable", "Classes and teaching periods"],
  "/academic/assignments": ["Homework", "Give and manage homework"],
  "/admin/students": ["Students", "Find a student's record"],
  "/admin/staff": ["Staff directory", "Staff records and documents"],
  "/admin/users": ["Users & roles", "Accounts and access"],
  "/admin/roles": ["Roles & permissions", "What each role may do"],
  "/admin/institutions": ["Institutions", "Set up and manage institutions"],
  "/admin/setup/structure": ["Academic setup", "Departments, classes and subjects"],
  "/admin/payroll": ["Salary & payroll", "Salary setup and monthly payroll"],
  "/admissions/scrutiny": ["Check applications", "Review applications and documents"],
  "/admissions/cycles": ["Admission cycles", "Open and close admissions"],
  "/admissions/merit": ["Merit lists & seats", "Rank applicants and give seats"],
  "/finance/collect": ["Collect fees", "Record a payment and print the receipt"],
  "/finance/invoices": ["Fee invoices", "Dues and payments for each student"],
  "/finance/structures": ["Fee structures", "Set up fees and instalments"],
  "/documents/certificates": ["Certificates", "Request and prepare certificates"],
  "/documents/id-cards": ["ID cards", "Issue and replace ID cards"],
  "/library": ["Library", "Books, loans and fines"],
  "/transport": ["Transport", "Routes, vehicles and seats"],
  "/executive-dashboard": ["Reports", "Figures for the whole institution"],
  "/governance": ["Governance", "Grievances and discipline"],
  "/tenant/data-protection": ["Data protection", "Data export and deletion requests"],
  "/communications": ["Messages", "Write to staff, students and parents"],
  "/notices": ["Notices", "Read institution notices and announcements"],
  "/self-service": ["Leave and requests", "Apply for leave and see your requests"],
  "/community?view=events": ["Upcoming events", "Events you can join"],
  "/self-service/payslips": ["My payslips", "Your monthly salary slips"],
  "/support": ["Support", "Ask for help"],
  "/profile": ["My profile", "Your account, photo and settings"],
};
const COMMON_PATHS = ["/self-service", "check-in", "/notices", "/community?view=events", "/profile", "/self-service/payslips"];

const LEAD_PATHS = ["/academic/attendance", "/academic/results", "/admin/staff", "/admin/students", "/executive-dashboard", "/notices"];
const MONEY_PATHS = ["/finance/collect", "/finance/invoices", "/finance/structures", "/admin/payroll"];
const HR_PATHS = ["/admin/staff", "/approvals", "/admin/users", "/admin/payroll"];
const TEACHING_PATHS = ["/self-service", "check-in", "/academic/assignments", "/academic/timetable", "/communications", "/community?view=events"];
const EXAM_PATHS = ["/academic/exams", "/academic/hall-tickets", "/academic/results", "/academic/marks"];
const OFFICE_PATHS = ["/documents/certificates", "/documents/id-cards", "/admin/students"];
const IT_PATHS = ["/admin/users", "/admin/roles", "/support"];

const ROLE_SHORTCUTS: Record<string, string[]> = {
  SCHOOL_PRINCIPAL: LEAD_PATHS, PRINCIPAL_COLLEGE: LEAD_PATHS, VICE_PRINCIPAL_SCHOOL: LEAD_PATHS, VICE_PRINCIPAL_COLLEGE: LEAD_PATHS,
  MANAGEMENT: ["/executive-dashboard", ...LEAD_PATHS], VICE_CHANCELLOR: ["/executive-dashboard", "/admin/institutions", ...LEAD_PATHS],
  UNIVERSITY_ADMIN: ["/admin/institutions", "/admin/users", "/admin/setup/structure", "/admin/staff", "/admin/roles", "/notices"],
  REGISTRAR: ["/approvals", "/academic/exams", "/admin/staff", "/admin/setup/structure", "/admin/students"],
  FINANCE_DIRECTOR: MONEY_PATHS, UNIVERSITY_ACCOUNTANT: MONEY_PATHS, COLLEGE_ACCOUNTANT: MONEY_PATHS, SCHOOL_ACCOUNTANT: MONEY_PATHS,
  PAYROLL_OFFICER: ["/admin/payroll", "/admin/staff"],
  HR_MANAGER: HR_PATHS, HR_EXECUTIVE: HR_PATHS, UNIVERSITY_HR_MANAGER: HR_PATHS,
  HEAD_OF_DEPARTMENT: ["/admin/setup/structure", "/academic/timetable", "/academic/attendance", "/academic/marks", "/admin/staff"],
  CLASS_TEACHER: TEACHING_PATHS, SUBJECT_TEACHER: TEACHING_PATHS, PROFESSOR: TEACHING_PATHS, ASSOCIATE_PROFESSOR: TEACHING_PATHS, ASSISTANT_PROFESSOR: TEACHING_PATHS,
  CONTROLLER_OF_EXAMINATIONS: EXAM_PATHS, EXAMINATION_CLERK: EXAM_PATHS,
  LIBRARIAN: ["/library", "/admin/students"], LIBRARY_ASSISTANT: ["/library"], SCHOOL_LIBRARIAN: ["/library", "/admin/students"],
  ADMISSION_OFFICER: ["/admissions/scrutiny", "/admissions/cycles", "/admissions/merit", "/admin/students"],
  RECORDS_OFFICER: OFFICE_PATHS, OFFICE_STAFF: OFFICE_PATHS, SCHOOL_OFFICE_STAFF: OFFICE_PATHS, OFFICE_ADMIN_MANAGER: OFFICE_PATHS,
  TRANSPORT_MANAGER: ["/transport"], TRANSPORT_STAFF: ["/transport"], DRIVER: ["/transport"],
  IT_ADMINISTRATOR: IT_PATHS, SCHOOL_IT_SUPPORT: IT_PATHS, SYSTEM_OPERATOR: IT_PATHS,
  DATA_PROTECTION_CONTACT: ["/tenant/data-protection"],
  INTERNAL_COMPLAINTS_COMMITTEE: ["/governance"], LEGAL_OFFICER: ["/governance"],
};

/** Up to six pages this person can really open: the role's own first, then the ones all staff share. */
export function buildShortcuts(roleCode: string, allowedActions: readonly string[], institutionId: string): Shortcut[] {
  const paths = APPROVALS_ONLY_ROLES.has(roleCode)
    ? ["/approvals", "/self-service", "/profile"]
    : [...(ROLE_SHORTCUTS[roleCode] ?? []), ...COMMON_PATHS];
  return [...new Set(paths)].flatMap((path): Shortcut[] => {
    const to = path !== "check-in" ? path
      : institutionId ? `/admin/institutions/${institutionId}/staff-attendance/check-in` : "/attendance/check-in";
    if (!canOpen(to, allowedActions)) return [];
    const [label, description] = path === "check-in" ? ["My check-in", "Check in and out for your own work day"] : PAGES[path];
    return [{ label, description, to }];
  }).slice(0, MAX_SHORTCUTS);
}
