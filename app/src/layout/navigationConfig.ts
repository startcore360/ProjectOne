import type { IconName } from "../components/ui/Icon";
import { PLATFORM_PAGE_ACTIONS } from "../features/platform/platformAccess";
import { LOGO_ADMIN_ROLES, TENANT_ROUTE_ACTIONS as A } from "../routes/tenantRouteActions";

/**
 * ONE definition of every sidebar menu in the app (platform console, school, college, university,
 * student). Before this, each role had its own hard-coded array in AppLayout and a second ad-hoc list
 * of "academic" links, so about 25 working pages had no link and the platform and tenant menus looked
 * like different products.
 *
 * Rules every menu follows (D10 prototype, "side-card" groups):
 *  - Items sit under short overline headings (People, Academics, ...). A page with no heading is "Overview".
 *  - An item shows only when the signed-in role holds one of its action codes. The codes are the SAME
 *    ones that gate the page (tenantRouteActions.ts), so a link is never shown for a page that would
 *    answer "Access unavailable". The server still enforces every permission; this only hides links.
 *  - `important` items form the mobile bottom bar (first four); the rest go to its "More" drawer.
 */

export type NavLevel = "university" | "college" | "school" | "workspace";

export type NavItem = {
  label: string;
  to: string;
  icon: IconName;
  important: boolean;
  /** Overline heading the item sits under; "" means no heading (the Overview link). */
  group: string;
  /** Action codes, any one of which shows the item. null/undefined = always shown. */
  anyOf?: readonly string[] | null;
  /** Shown only to these active roles, on top of anyOf. */
  roles?: readonly string[];
  disabled?: boolean;
};

export const GROUP = {
  none: "",
  people: "People",
  classes: "Classes & teaching",
  exams: "Exams & results",
  academics: "Academics",
  admissions: "Admissions",
  finance: "Money",
  documents: "Documents",
  campus: "Campus",
  payroll: "Payroll",
  communication: "Communication",
  setup: "Setup",
  governance: "Governance",
  help: "Reports & help",
  mySpace: "My space",
  yourChild: "Your child",
  campusLife: "Campus life",
  platform: "Customers & plans",
  access: "People & access",
  operations: "Operations",
  insight: "Insight & governance",
} as const;

type LevelLabel = string | ({ default: string } & Partial<Record<NavLevel, string>>);
type TenantNavDef = Omit<NavItem, "label"> & { label: LevelLabel; levels?: readonly NavLevel[] };

const T = (def: TenantNavDef): TenantNavDef => def;

/** Every tenant page that has a route, once, in the order a person works through them. */
const TENANT_NAV: readonly TenantNavDef[] = [
  // Top level
  T({ label: "Overview", to: "/dashboard", icon: "home", important: true, group: GROUP.none }),
  T({ label: "Approvals", to: "/approvals", icon: "check-circle", important: true, group: GROUP.none, anyOf: [...A.approvalsInbox, ...A.delegations] }),
  // Everyone may read the calendar, so it is not hidden inside Setup.
  T({ label: "Calendar", to: "/calendar", icon: "calendar", important: false, group: GROUP.none }),

  // people
  T({ label: "Students", to: "/admin/students", icon: "users", important: true, group: GROUP.people, anyOf: ["STUDENT_SEARCH"] }),
  T({ label: "Staff", to: "/admin/staff", icon: "users", important: false, group: GROUP.people, anyOf: A.staffRecords }),
  T({ label: "Staff check-ins", to: "/attendance/check-ins/review", icon: "check-circle", important: false, group: GROUP.people, anyOf: A.staffCheckInReview }),
  T({ label: "Users & roles", to: "/admin/users", icon: "users", important: true, group: GROUP.people, anyOf: A.users }),
  T({ label: "Roles & permissions", to: "/admin/roles", icon: "shield", important: false, group: GROUP.people, anyOf: A.roles }),
  T({ label: "Role coverage", to: "/admin/missing-roles", icon: "alert", important: false, group: GROUP.people, anyOf: A.missingRoles }),

  // classes
  T({ label: "Setup guide", to: "/admin/setup/guide", icon: "check-circle", important: true, group: GROUP.classes, anyOf: A.academicStructure, levels: ["school"] }),
  T({ label: { school: "Classes & structure", default: "Academic structure" }, to: "/admin/setup/structure", icon: "grid", important: true, group: GROUP.classes, anyOf: A.academicStructure }),
  T({ label: "Class teachers", to: "/admin/setup/class-teacher", icon: "edit", important: false, group: GROUP.classes, anyOf: A.classTeacherAssignment }),
  T({ label: "Mentors", to: "/admin/setup/mentor", icon: "edit", important: false, group: GROUP.classes, anyOf: A.mentorAssignment }),
  T({ label: "Timetable", to: "/academic/timetable", icon: "calendar", important: true, group: GROUP.classes, anyOf: A.timetable }),
  T({ label: "Attendance", to: "/academic/attendance", icon: "check-circle", important: true, group: GROUP.classes, anyOf: A.attendance }),
  T({ label: "Attendance overview", to: "/academic/attendance/oversight", icon: "chart", important: false, group: GROUP.classes, anyOf: ["ATTENDANCE_CORRECTION_APPROVE"] }),
  T({ label: "Attendance corrections", to: "/academic/attendance/corrections", icon: "edit", important: false, group: GROUP.classes, anyOf: ["ATTENDANCE_CORRECTION_REQUEST"] }),
  T({ label: "Medical exemptions", to: "/academic/medical-exemptions/review", icon: "file-text", important: false, group: GROUP.classes, anyOf: ["ATTENDANCE_CORRECTION_APPROVE"] }),
  T({ label: "Student leave", to: "/academic/student-leave", icon: "calendar", important: false, group: GROUP.classes, anyOf: A.studentLeave }),
  T({ label: "Assignments", to: "/academic/assignments", icon: "book", important: false, group: GROUP.classes, anyOf: A.assignments }),
  T({ label: "Homework check", to: "/academic/homework/compliance", icon: "check-circle", important: false, group: GROUP.classes, anyOf: ["HOMEWORK_COMPLIANCE_VIEW"] }),
  T({ label: "Study material", to: "/academic/study-material", icon: "file-text", important: false, group: GROUP.classes, anyOf: A.studyMaterial }),
  T({ label: "Syllabus", to: "/academic/syllabus", icon: "book", important: false, group: GROUP.classes, anyOf: A.syllabus }),
  T({ label: "Students at risk", to: "/academic/risk", icon: "alert", important: false, group: GROUP.classes, anyOf: A.studentsAtRisk }),

  // exams
  T({ label: "Exams", to: "/academic/exams", icon: "file-text", important: false, group: GROUP.exams, anyOf: A.exams }),
  T({ label: "Hall tickets", to: "/academic/hall-tickets", icon: "file-text", important: false, group: GROUP.exams, anyOf: ["HALL_TICKET_GENERATE", "HALL_TICKET_OVERRIDE", "HALL_TICKET_CHECKS_SET"] }),
  T({ label: "Marks entry & approval", to: "/academic/marks", icon: "edit", important: false, group: GROUP.exams, anyOf: A.marks }),
  T({ label: "Results", to: "/academic/report-cards", icon: "chart", important: false, group: GROUP.exams, anyOf: A.reportCards }),
  T({ label: "Results analysis", to: "/academic/results/analysis", icon: "chart", important: false, group: GROUP.exams, anyOf: A.resultsAnalysis }),
  // BLK-09 (flow report 22 Dec): the publish screen had no menu entry, so a Principal never found it.
  T({ label: "Publish results", to: "/academic/results", icon: "check-circle", important: false, group: GROUP.exams, anyOf: ["RESULT_PUBLISH", "RESULT_WITHDRAW"] }),
  T({ label: { school: "Year-end promotion", default: "Year-end promotion" }, to: "/academic/year-end", icon: "calendar", important: false, group: GROUP.exams, anyOf: ["PROMOTION_RUN", "CALENDAR_MASTER_SET"] }),
  T({ label: "Academic governance", to: "/admin/setup/academic-governance", icon: "book", important: false, group: GROUP.exams, anyOf: A.academicGovernance, levels: ["university", "college", "school"] }),

  // admissions
  T({ label: "Applicant portal", to: "/admissions/apply", icon: "file-text", important: true, group: GROUP.admissions, anyOf: A.applicantPortal }),
  T({ label: "Admission cycles", to: "/admissions/cycles", icon: "calendar", important: false, group: GROUP.admissions, anyOf: ["ADMISSION_FORM_CREATE"] }),
  T({ label: "Application scrutiny", to: "/admissions/scrutiny", icon: "check-circle", important: false, group: GROUP.admissions, anyOf: A.applicationScrutiny }),
  T({ label: "Merit lists & seats", to: "/admissions/merit", icon: "grid", important: false, group: GROUP.admissions, anyOf: ["MERIT_LIST_GENERATE", "MERIT_LIST_APPROVE", "SEAT_ALLOCATE"] }),

  // finance
  T({ label: "Fee structures", to: "/finance/structures", icon: "wallet", important: false, group: GROUP.finance, anyOf: A.financeConfiguration }),
  // BLK-04 (retest 22 Dec): the collect-fees screen had a route but no menu item, so it could not be found by search.
  T({ label: "Collect fees", to: "/finance/collect", icon: "wallet", important: false, group: GROUP.finance, anyOf: A.feeCollection }),
  T({ label: "Fee invoices", to: "/finance/invoices", icon: "file-text", important: false, group: GROUP.finance, anyOf: A.feeInvoices }),
  T({ label: "Student account", to: "/finance/accounts", icon: "user", important: false, group: GROUP.finance, anyOf: A.studentFeeAccount }),
  T({ label: "Receipts", to: "/finance/receipts", icon: "file-text", important: false, group: GROUP.finance, anyOf: A.feeReceipts }),
  T({ label: "Discount requests", to: "/finance/discounts", icon: "edit", important: false, group: GROUP.finance, anyOf: A.discountRequests }),
  T({ label: "Late fees", to: "/finance/late-fees", icon: "wallet", important: false, group: GROUP.finance, anyOf: A.lateFees }),
  T({ label: "Scholarships", to: "/finance/scholarships", icon: "wallet", important: false, group: GROUP.finance, anyOf: A.scholarships }),
  T({ label: "Pay fees", to: "/finance/payments", icon: "wallet", important: false, group: GROUP.finance, anyOf: A.feePayments }),
  T({ label: "Salary & payroll", to: "/admin/payroll", icon: "wallet", important: false, group: GROUP.finance, anyOf: A.payroll }),
  T({ label: "Unpaid leave", to: "/admin/unpaid-leave", icon: "calendar", important: false, group: GROUP.finance, anyOf: ["LOSS_OF_PAY_CONFIRM"] }),

  // documents
  T({ label: "Record corrections", to: "/academic/student-records/corrections", icon: "edit", important: false, group: GROUP.documents, anyOf: ["NOTE_CORRECT", "RECORD_CORRECTION_APPLY"] }),
  T({ label: "Certificates", to: "/documents/certificates", icon: "file-text", important: false, group: GROUP.documents, anyOf: A.certificates }),
  T({ label: "ID cards", to: "/documents/id-cards", icon: "user", important: false, group: GROUP.documents, anyOf: A.identityCards }),

  // communication
  T({ label: "Notices", to: "/notices", icon: "bell", important: false, group: GROUP.communication, anyOf: A.notices }),
  T({ label: "Community", to: "/community", icon: "users", important: false, group: GROUP.communication, anyOf: A.community }),
  T({ label: "Messages", to: "/communications", icon: "send", important: false, group: GROUP.communication, anyOf: A.communications }),

  // campus
  T({ label: "Library", to: "/library", icon: "book", important: false, group: GROUP.campus, anyOf: A.library }),
  T({ label: "Transport", to: "/transport", icon: "grid", important: false, group: GROUP.campus, anyOf: A.transport }),

  // setup
  T({ label: { university: "Institutions", default: "Institution" }, to: "/admin/institutions", icon: "building", important: false, group: GROUP.setup, anyOf: A.institutions }),
  T({ label: { school: "School logo", college: "College logo", default: "Logo" }, to: "/admin/setup/logo", icon: "edit", important: false, group: GROUP.setup, anyOf: A.institutionLogo, roles: LOGO_ADMIN_ROLES }),
  T({ label: "Leave policy", to: "/admin/setup/leave-policy", icon: "calendar", important: false, group: GROUP.setup, anyOf: ["LEAVE_TYPES_SET"] }),
  T({ label: "Student login", to: "/admin/setup/student-login", icon: "key", important: false, group: GROUP.setup, anyOf: A.studentLogin }),
  T({ label: "Attendance rules", to: "/admin/setup/attendance-rules", icon: "check-circle", important: false, group: GROUP.setup, anyOf: ["ATTENDANCE_RULES_SET"] }),
  T({ label: "Term lock", to: "/admin/setup/term-lock", icon: "lock", important: false, group: GROUP.setup, anyOf: A.termLock }),
  T({ label: "Risk limits", to: "/admin/setup/risk-limits", icon: "alert", important: false, group: GROUP.setup, anyOf: A.riskLimits }),
  T({ label: "Check-in location", to: "/admin/setup/check-in-location", icon: "building", important: false, group: GROUP.setup, anyOf: A.staffCheckInLocation }),

  // governance
  T({ label: "Governance", to: "/governance", icon: "shield", important: false, group: GROUP.governance, anyOf: [...A.confidentialGrievances, ...A.grievanceSubmission, ...A.disciplinaryIncidents] }),

  // help
  T({ label: "Reports", to: "/executive-dashboard", icon: "chart", important: false, group: GROUP.help, anyOf: A.reports }),
  T({ label: "Support", to: "/support", icon: "help", important: false, group: GROUP.help, anyOf: A.support }),
  T({ label: "Data protection", to: "/tenant/data-protection", icon: "key", important: false, group: GROUP.help, anyOf: A.dataProtection }),

  // mySpace
  T({ label: "My check-in", to: "/attendance/check-in", icon: "clock", important: false, group: GROUP.mySpace, anyOf: A.staffCheckIn }),

];

/** Staff only: the leave section of self-service. */
export const MY_LEAVE_PATH = "/self-service?tab=leaves";
/** Staff who have no Approvals page still need to follow and cancel the requests they raised (any signed-in user may). */
export const MY_REQUESTS_PATH = "/my-requests?view=mine";

/** Self-service and sessions: personal, always shown to a tenant user, never permission-gated. */
export const personalNavigation: NavItem[] = [
  { label: "Self-service", to: "/self-service", icon: "user", important: false, group: GROUP.mySpace },
  { label: "My leave", to: MY_LEAVE_PATH, icon: "calendar", important: false, group: GROUP.mySpace },
  { label: "My requests", to: MY_REQUESTS_PATH, icon: "check-circle", important: false, group: GROUP.mySpace },
  { label: "My payslips", to: "/self-service/payslips", icon: "file-text", important: false, group: GROUP.mySpace, anyOf: ["SELF_SERVICE_VIEW"] },
  { label: "My sessions", to: "/sessions", icon: "clock", important: false, group: GROUP.mySpace },
];

function labelFor(label: LevelLabel, level: NavLevel): string {
  return typeof label === "string" ? label : (label[level] ?? label.default);
}

/** Menu for a tenant user at `level`. Permission filtering happens in the layout (it owns the hook). */
export function tenantNavigation(level: NavLevel): NavItem[] {
  return TENANT_NAV
    .filter((def) => !def.levels || def.levels.includes(level))
    .map((def) => ({
      label: labelFor(def.label, level),
      to: def.to,
      icon: def.icon,
      important: def.important,
      group: def.group,
      anyOf: def.anyOf,
      ...(def.roles ? { roles: def.roles } : {}),
    }));
}

/** Students see this only when their role may apply (college students; school students may not). */
export const STUDENT_LEAVE_PATH = "/self-service/leave-requests";

export const studentNavigation: NavItem[] = [
  { label: "Overview", to: "/dashboard", icon: "home", important: true, group: GROUP.none },
  { label: "Homework", to: "/student/portal?view=homework", icon: "book", important: true, group: GROUP.none, anyOf: ["ASSIGNMENT_VIEW_OWN"] },
  { label: "Study material", to: "/student/portal?view=materials", icon: "file-text", important: false, group: GROUP.none, anyOf: ["STUDY_MATERIAL_VIEW"] },
  { label: "Syllabus", to: "/student/portal?view=syllabus", icon: "book", important: false, group: GROUP.none, anyOf: ["SYLLABUS_VIEW"] },
  { label: "Results", to: "/student/portal?view=results", icon: "chart", important: true, group: GROUP.none, anyOf: ["RESULT_VIEW_OWN"] },
  { label: "Fee account", to: "/finance/accounts", icon: "wallet", important: false, group: GROUP.none, anyOf: ["FEE_VIEW_OWN"] },
  { label: "Receipts", to: "/finance/receipts", icon: "file-text", important: false, group: GROUP.none, anyOf: ["FEE_VIEW_OWN"] },
  { label: "Support", to: "/student/portal?view=support", icon: "help", important: false, group: GROUP.none, anyOf: ["RISK_VIEW_OWN"] },
  { label: "Medical exemption", to: "/student/medical-exemptions", icon: "file-text", important: true, group: GROUP.none, anyOf: ["STUDENT_LEAVE_APPLY"] },
  { label: "Leave requests", to: STUDENT_LEAVE_PATH, icon: "calendar", important: false, group: GROUP.none, anyOf: ["STUDENT_LEAVE_APPLY"] },
];

/**
 * Parent / guardian menu (retest 22 Dec), following D10's Parent "Family space": Your child (Overview,
 * Attendance, Results, Fees & receipts) and Campus life. Attendance/Results/Fees open that section of the
 * parent page (?view=…). Each item is filtered by the parent's actions like any other menu; the fee section
 * is additionally shown only to the primary guardian (checked on the page and by the server).
 */
export const guardianNavigation: NavItem[] = [
  { label: "Overview", to: "/dashboard", icon: "home", important: true, group: GROUP.yourChild },
  { label: "Attendance", to: "/guardian/portal?view=attendance", icon: "check-circle", important: true, group: GROUP.yourChild, anyOf: ["ATTENDANCE_VIEW_OWN"] },
  { label: "Results", to: "/guardian/portal?view=results", icon: "chart", important: true, group: GROUP.yourChild, anyOf: ["RESULT_VIEW_OWN"] },
  { label: "Support", to: "/guardian/portal?view=support", icon: "help", important: false, group: GROUP.yourChild, anyOf: ["RISK_VIEW_OWN"] },
  { label: "Fees & receipts", to: "/guardian/portal?view=fees", icon: "wallet", important: true, group: GROUP.yourChild, anyOf: ["FEE_VIEW_OWN"] },
  { label: "Fee account", to: "/finance/accounts", icon: "wallet", important: false, group: GROUP.yourChild, anyOf: ["FEE_VIEW_OWN"] },
  { label: "Receipts", to: "/finance/receipts", icon: "file-text", important: false, group: GROUP.yourChild, anyOf: ["FEE_VIEW_OWN"] },
  { label: "Homework", to: "/guardian/portal?view=homework", icon: "book", important: true, group: GROUP.yourChild, anyOf: ["ASSIGNMENT_VIEW_OWN"] },
  { label: "Study material", to: "/guardian/portal?view=materials", icon: "file-text", important: false, group: GROUP.yourChild, anyOf: ["STUDY_MATERIAL_VIEW"] },
  { label: "Syllabus", to: "/guardian/portal?view=syllabus", icon: "book", important: false, group: GROUP.yourChild, anyOf: ["SYLLABUS_VIEW"] },
  { label: "Notices", to: "/notices", icon: "bell", important: false, group: GROUP.campusLife, anyOf: A.notices },
  // FN-53: parents raise certificate requests (D3: PARENT_SCHOOL holds CERTIFICATE_REQUEST).
  { label: "Certificates", to: "/documents/certificates", icon: "file-text", important: false, group: GROUP.campusLife, anyOf: ["CERTIFICATE_REQUEST"] },
  { label: "Medical exemption", to: "/student/medical-exemptions", icon: "file-text", important: false, group: GROUP.campusLife, anyOf: ["STUDENT_LEAVE_APPLY"] },
  { label: "Leave requests", to: STUDENT_LEAVE_PATH, icon: "calendar", important: false, group: GROUP.campusLife, anyOf: ["STUDENT_LEAVE_APPLY"] },
];

export const supportSessionNavigation: NavItem[] = [
  { label: "Overview", to: "/dashboard", icon: "home", important: true, group: GROUP.none },
  { label: "Academic Structure", to: "/admin/setup/structure", icon: "grid", important: true, group: GROUP.none },
  { label: "Calendar & Sessions", to: "/calendar", icon: "calendar", important: true, group: GROUP.none },
  { label: "Support Status", to: "/support", icon: "help", important: true, group: GROUP.none },
];

type PlatformNavItem = NavItem & { anyOf: string[] | null };

/** Platform console, grouped the way D10 groups it (Platform / Governance) so it reads like the tenant side. */
export const platformNavigation: PlatformNavItem[] = [
  { label: "Overview", to: "/platform", icon: "home", important: true, group: GROUP.none, anyOf: null },
  { label: "Tenants", to: "/platform/tenants", icon: "building", important: true, group: GROUP.platform, anyOf: PLATFORM_PAGE_ACTIONS.tenants },
  { label: "Plans & billing", to: "/platform/plans", icon: "wallet", important: true, group: GROUP.platform, anyOf: PLATFORM_PAGE_ACTIONS.plans },
  { label: "Invoices", to: "/platform/invoices", icon: "file-text", important: false, group: GROUP.platform, anyOf: PLATFORM_PAGE_ACTIONS.invoices },
  { label: "Releases", to: "/platform/releases", icon: "package", important: false, group: GROUP.platform, anyOf: PLATFORM_PAGE_ACTIONS.releases },
  { label: "Landing & leads", to: "/platform/landing", icon: "layers", important: false, group: GROUP.platform, anyOf: PLATFORM_PAGE_ACTIONS.landing },

  { label: "Platform users", to: "/platform/users", icon: "users", important: false, group: GROUP.access, anyOf: PLATFORM_PAGE_ACTIONS.staff },
  { label: "Platform roles", to: "/platform/roles", icon: "shield", important: false, group: GROUP.access, anyOf: PLATFORM_PAGE_ACTIONS.staff },
  { label: "Role templates", to: "/platform/role-templates", icon: "layers", important: false, group: GROUP.access, anyOf: PLATFORM_PAGE_ACTIONS.staff },

  { label: "Support tickets", to: "/platform/tickets", icon: "help", important: false, group: GROUP.operations, anyOf: PLATFORM_PAGE_ACTIONS.tickets },
  { label: "Support access", to: "/platform/support", icon: "eye", important: false, group: GROUP.operations, anyOf: PLATFORM_PAGE_ACTIONS.support },
  { label: "Usage & metrics", to: "/platform/usage-counts", icon: "activity", important: false, group: GROUP.operations, anyOf: PLATFORM_PAGE_ACTIONS.usage },
  { label: "Backup status", to: "/platform/backup-status", icon: "download", important: false, group: GROUP.operations, anyOf: PLATFORM_PAGE_ACTIONS.backup },
  { label: "Integrations", to: "/platform/integration-types", icon: "cpu", important: false, group: GROUP.operations, anyOf: PLATFORM_PAGE_ACTIONS.integrations },

  { label: "Audit log", to: "/platform/audit", icon: "clock", important: true, group: GROUP.insight, anyOf: PLATFORM_PAGE_ACTIONS.audit },
  { label: "Platform reports", to: "/platform/reports", icon: "chart", important: false, group: GROUP.insight, anyOf: PLATFORM_PAGE_ACTIONS.reports },
  { label: "Security policy", to: "/platform/security-policy", icon: "key", important: false, group: GROUP.insight, anyOf: PLATFORM_PAGE_ACTIONS.security },
  { label: "Data protection", to: "/platform/data-protection", icon: "key", important: false, group: GROUP.insight, anyOf: PLATFORM_PAGE_ACTIONS.dataProtection },
];

/** What the phone's bottom bar takes next when a role has fewer than four main pages: daily work first. */
const PHONE_BAR_NEXT: readonly string[] = [
  "/finance/collect", "/library", "/transport", "/admin/payroll", "/admissions/scrutiny", "/academic/exams", "/academic/marks",
  "/academic/student-leave", "/documents/certificates", "/attendance/check-in", MY_LEAVE_PATH, "/notices", "/calendar", "/self-service",
];

/** The four pages in the phone's bottom bar. */
export function phoneBarItems(navigation: readonly NavItem[]): NavItem[] {
  const main = navigation.filter((item) => item.important).slice(0, 4);
  const next = PHONE_BAR_NEXT.flatMap((to) => navigation.filter((item) => item.to === to));
  return [...new Set([...main, ...next, ...navigation])].filter((item) => !item.disabled).slice(0, 4);
}

/** Consecutive items with the same heading, in order. Items with no heading form their own run. */
export function groupNavigation<T extends { group: string }>(items: readonly T[]): Array<{ group: string; items: T[] }> {
  const runs: Array<{ group: string; items: T[] }> = [];
  for (const item of items) {
    const last = runs[runs.length - 1];
    if (last && last.group === item.group) last.items.push(item);
    else runs.push({ group: item.group, items: [item] });
  }
  return runs;
}
