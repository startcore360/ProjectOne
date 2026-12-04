import type { IconName } from "../components/ui/Icon";
import { PLATFORM_PAGE_ACTIONS } from "../features/platform/platformAccess";
import { TENANT_ROUTE_ACTIONS as A } from "../routes/tenantRouteActions";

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
  platform: "Platform",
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
  T({ label: "Approvals", to: "/approvals", icon: "check-circle", important: true, group: GROUP.none, anyOf: A.approvalsInbox }),

  // people
  T({ label: "Students", to: "/tenants/students", icon: "users", important: true, group: GROUP.people, anyOf: ["STUDENT_SEARCH"] }),
  T({ label: "Staff", to: "/university/staff", icon: "users", important: false, group: GROUP.people, anyOf: A.staffRecords }),
  T({ label: "Users & roles", to: "/university/users", icon: "users", important: true, group: GROUP.people, anyOf: A.users, levels: ["university"] }),
  T({ label: "Roles & permissions", to: "/university/roles", icon: "shield", important: false, group: GROUP.people, anyOf: A.roles }),
  T({ label: "Missing roles", to: "/university/missing-roles", icon: "alert", important: false, group: GROUP.people, anyOf: A.missingRoles }),

  // classes
  T({ label: { school: "Classes & structure", default: "Academic structure" }, to: "/university/setup/structure", icon: "grid", important: true, group: GROUP.classes, anyOf: A.academicStructure }),
  T({ label: "Class teachers", to: "/university/setup/class-teacher", icon: "edit", important: false, group: GROUP.classes, anyOf: A.classTeacherAssignment }),
  T({ label: "Mentors", to: "/university/setup/mentor", icon: "edit", important: false, group: GROUP.classes, anyOf: A.mentorAssignment }),
  T({ label: "Timetable", to: "/academic/timetable", icon: "calendar", important: true, group: GROUP.classes, anyOf: A.timetable }),
  T({ label: "Attendance", to: "/academic/attendance", icon: "check-circle", important: true, group: GROUP.classes, anyOf: A.attendance }),
  T({ label: "Staff check-ins", to: "/attendance/check-ins/review", icon: "check-circle", important: false, group: GROUP.classes, anyOf: A.staffCheckInReview }),
  T({ label: "Assignments", to: "/academic/assignments", icon: "book", important: false, group: GROUP.classes, anyOf: A.assignments }),

  // exams
  T({ label: "Exams", to: "/academic/exams", icon: "file-text", important: false, group: GROUP.exams, anyOf: A.exams }),
  T({ label: "Marks entry", to: "/academic/marks", icon: "edit", important: false, group: GROUP.exams, anyOf: A.marks }),
  T({ label: "Results", to: "/academic/report-cards", icon: "chart", important: false, group: GROUP.exams, anyOf: A.reportCards }),
  T({ label: { school: "Year-end promotion", default: "Year-end promotion" }, to: "/academic/year-end", icon: "calendar", important: false, group: GROUP.exams, anyOf: ["PROMOTION_RUN", "CALENDAR_MASTER_SET"] }),
  T({ label: "Academic governance", to: "/university/setup/academic-governance", icon: "book", important: false, group: GROUP.exams, anyOf: A.academicGovernance, levels: ["university", "college"] }),

  // admissions
  T({ label: "Applicant portal", to: "/admissions/apply", icon: "file-text", important: true, group: GROUP.admissions, anyOf: A.applicantPortal }),
  T({ label: "Admission cycles", to: "/admissions/cycles", icon: "calendar", important: false, group: GROUP.admissions, anyOf: ["ADMISSION_FORM_CREATE"] }),
  T({ label: "Application scrutiny", to: "/admissions/scrutiny", icon: "check-circle", important: false, group: GROUP.admissions, anyOf: A.applicationScrutiny }),
  T({ label: "Merit lists & seats", to: "/admissions/merit", icon: "grid", important: false, group: GROUP.admissions, anyOf: ["MERIT_LIST_GENERATE", "MERIT_LIST_APPROVE", "SEAT_ALLOCATE"] }),

  // finance
  T({ label: "Fee structures", to: "/finance/structures", icon: "wallet", important: false, group: GROUP.finance, anyOf: A.financeConfiguration }),
  T({ label: "Fee invoices", to: "/finance/invoices", icon: "file-text", important: false, group: GROUP.finance, anyOf: A.feeInvoices }),
  T({ label: "Pay fees", to: "/finance/payments", icon: "wallet", important: false, group: GROUP.finance, anyOf: A.feePayments }),
  T({ label: "Salary & payroll", to: "/university/payroll", icon: "wallet", important: false, group: GROUP.finance, anyOf: A.payroll }),

  // documents
  T({ label: "Certificates", to: "/documents/certificates", icon: "file-text", important: false, group: GROUP.documents, anyOf: A.certificates }),
  T({ label: "ID cards", to: "/documents/id-cards", icon: "user", important: false, group: GROUP.documents, anyOf: A.identityCards }),

  // communication
  T({ label: "Notices", to: "/notices", icon: "bell", important: false, group: GROUP.communication, anyOf: A.notices }),
  T({ label: "Messages", to: "/communications", icon: "send", important: false, group: GROUP.communication, anyOf: A.communications }),

  // campus
  T({ label: "Library", to: "/library", icon: "book", important: false, group: GROUP.campus, anyOf: A.library }),
  T({ label: "Transport", to: "/transport", icon: "grid", important: false, group: GROUP.campus, anyOf: A.transport }),

  // setup
  T({ label: { university: "Institutions", default: "Institution" }, to: "/university/institutions", icon: "building", important: false, group: GROUP.setup, anyOf: A.institutions }),
  T({ label: "Calendar & events", to: "/university/setup/calendar-events", icon: "calendar", important: false, group: GROUP.setup, anyOf: A.calendarEvents }),
  T({ label: "Leave policy", to: "/university/setup/leave-policy", icon: "calendar", important: false, group: GROUP.setup, anyOf: ["LEAVE_TYPES_SET"] }),
  T({ label: "Weekly off", to: "/university/setup/weekly-off", icon: "clock", important: false, group: GROUP.setup, anyOf: A.weeklyOff }),
  T({ label: "Student login", to: "/university/setup/student-login", icon: "key", important: false, group: GROUP.setup, anyOf: A.studentLogin }),
  T({ label: "Delegations & approvals", to: "/university/setup/delegations", icon: "check-circle", important: false, group: GROUP.setup, anyOf: A.delegations }),
  T({ label: "Term lock", to: "/university/setup/term-lock", icon: "lock", important: false, group: GROUP.setup, anyOf: A.termLock }),
  T({ label: "Check-in location", to: "/university/setup/check-in-location", icon: "building", important: false, group: GROUP.setup, anyOf: A.staffCheckInLocation }),

  // governance
  T({ label: "Grievances", to: "/governance/grievances", icon: "alert", important: false, group: GROUP.governance, anyOf: A.confidentialGrievances }),
  T({ label: "Raise a grievance", to: "/governance/grievances/submit", icon: "edit", important: false, group: GROUP.governance, anyOf: A.grievanceSubmission }),
  T({ label: "Disciplinary", to: "/governance/disciplinary", icon: "shield", important: false, group: GROUP.governance, anyOf: A.disciplinaryIncidents }),

  // help
  T({ label: "Reports", to: "/executive-dashboard", icon: "chart", important: false, group: GROUP.help, anyOf: A.reports }),
  T({ label: "Support", to: "/support", icon: "help", important: false, group: GROUP.help, anyOf: A.support }),
  T({ label: "Data protection", to: "/tenant/data-protection", icon: "key", important: false, group: GROUP.help, anyOf: A.dataProtection }),

  // mySpace
  T({ label: "My check-in", to: "/attendance/check-in", icon: "clock", important: false, group: GROUP.mySpace, anyOf: A.staffCheckIn }),

];

/** Self-service and sessions: personal, always shown to a tenant user, never permission-gated. */
export const personalNavigation: NavItem[] = [
  { label: "Self-service", to: "/self-service", icon: "user", important: false, group: GROUP.mySpace },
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
    }));
}

export const studentNavigation: NavItem[] = [
  { label: "Overview", to: "/dashboard", icon: "home", important: true, group: GROUP.none },
  { label: "Medical exemption", to: "/student/medical-exemptions", icon: "file-text", important: true, group: GROUP.none },
];

export const supportSessionNavigation: NavItem[] = [
  { label: "Overview", to: "/dashboard", icon: "home", important: true, group: GROUP.none },
  { label: "Academic Structure", to: "/university/setup/structure", icon: "grid", important: true, group: GROUP.none },
  { label: "Calendar & Sessions", to: "/university/setup/calendar-events", icon: "calendar", important: true, group: GROUP.none },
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
