/**
 * Things a person does INSIDE a page, so search can find them by what they want to do ("add a student",
 * "reset a password") and not only by page name. Each entry opens its page (and, where the page supports it,
 * straight to the action). An entry shows only when its page is in the person's menu, so search can never
 * offer something the role cannot open. The server still checks every permission.
 */
export type NavFeature = {
  label: string;
  /** Where it opens. */
  to: string;
  /** The menu page this action lives on (its `to`). The entry is hidden when that page is not in the menu. */
  page: string;
  /** Extra words people may type. */
  keywords?: string;
};

export const TENANT_FEATURES: readonly NavFeature[] = [
  { label: "Add a student", to: "/tenants/students?add=1", page: "/tenants/students", keywords: "new admit register enrol" },
  { label: "Add students from a file", to: "/tenants/students?import=1", page: "/tenants/students", keywords: "import upload excel csv bulk" },
  { label: "Reset a student's password or unlock their account", to: "/tenants/students", page: "/tenants/students", keywords: "login sign in locked forgot" },
  { label: "Add a guardian to a student", to: "/tenants/students", page: "/tenants/students", keywords: "parent mother father" },
  { label: "Add a staff member", to: "/university/staff?add=1", page: "/university/staff", keywords: "new teacher employee hire join" },
  { label: "Give someone a role", to: "/university/staff", page: "/university/staff", keywords: "assign permission access" },
  { label: "Reset a staff password or unlock their account", to: "/university/staff", page: "/university/staff", keywords: "login sign in locked forgot" },
  { label: "Change a staff member's status", to: "/university/staff", page: "/university/staff", keywords: "leave left inactive resign" },
  { label: "Create a role", to: "/university/roles", page: "/university/roles", keywords: "custom permission template" },
  { label: "Change what a role can do", to: "/university/roles", page: "/university/roles", keywords: "permissions edit reset default" },
  { label: "Subjects", to: "/university/setup/structure?tab=subjects", page: "/university/setup/structure", keywords: "course teaching syllabus" },
  { label: "Add a subject", to: "/university/setup/structure?tab=subjects", page: "/university/setup/structure", keywords: "new course" },
  { label: "Classes and grades", to: "/university/setup/structure?tab=classes", page: "/university/setup/structure", keywords: "year group grade standard" },
  { label: "Add a class", to: "/university/setup/structure?tab=classes", page: "/university/setup/structure", keywords: "new grade standard" },
  { label: "Sections", to: "/university/setup/structure?tab=sections", page: "/university/setup/structure", keywords: "division room" },
  { label: "Add a section", to: "/university/setup/structure?tab=sections", page: "/university/setup/structure", keywords: "new division" },
  { label: "Departments", to: "/university/setup/structure?tab=departments", page: "/university/setup/structure", keywords: "faculty" },
  { label: "Programmes", to: "/university/setup/structure?tab=programmes", page: "/university/setup/structure", keywords: "course degree" },
  { label: "Assign a class teacher", to: "/university/setup/class-teacher", page: "/university/setup/class-teacher", keywords: "section in charge" },
  { label: "Assign a mentor", to: "/university/setup/mentor", page: "/university/setup/mentor", keywords: "student guide" },
  { label: "Set up leave types", to: "/university/setup/leave-policy", page: "/university/setup/leave-policy", keywords: "casual sick leave policy" },
  { label: "Set weekly off days", to: "/university/setup/weekly-off", page: "/university/setup/weekly-off", keywords: "sunday holiday" },
  { label: "Give students a sign-in", to: "/university/setup/student-login", page: "/university/setup/student-login", keywords: "student login password" },
  { label: "Add a salary component", to: "/university/payroll", page: "/university/payroll", keywords: "earning deduction basic" },
  { label: "Record a library book issue", to: "/library", page: "/library", keywords: "borrow return book fine" },
  { label: "Plan a transport route", to: "/transport", page: "/transport", keywords: "bus driver stop" },
  { label: "Record a disciplinary incident", to: "/governance/disciplinary", page: "/governance/disciplinary", keywords: "behaviour complaint" },
  { label: "See your reports", to: "/executive-dashboard", page: "/executive-dashboard", keywords: "analytics numbers summary" },
  { label: "Request data export or deletion", to: "/tenant/data-protection", page: "/tenant/data-protection", keywords: "privacy retention" },
  { label: "Mark attendance", to: "/academic/attendance", page: "/academic/attendance", keywords: "register present absent class" },
  { label: "Build the timetable", to: "/academic/timetable", page: "/academic/timetable", keywords: "periods schedule" },
  { label: "See who checked in today", to: "/attendance/check-ins/review", page: "/attendance/check-ins/review", keywords: "staff attendance late" },
  { label: "Enter marks", to: "/academic/marks", page: "/academic/marks", keywords: "grades exam score" },
  { label: "Publish results", to: "/academic/report-cards", page: "/academic/report-cards", keywords: "report card marksheet" },
  { label: "Promote students to the next year", to: "/academic/year-end", page: "/academic/year-end", keywords: "year end class move" },
  { label: "Create an admission cycle", to: "/admissions/cycles", page: "/admissions/cycles", keywords: "open applications" },
  { label: "Generate a merit list", to: "/admissions/merit", page: "/admissions/merit", keywords: "seats rank" },
  { label: "Create a fee structure", to: "/finance/structures", page: "/finance/structures", keywords: "fees amount installment" },
  { label: "Collect a fee payment", to: "/finance/payments", page: "/finance/payments", keywords: "receipt pay cash record" },
  { label: "Run payroll", to: "/university/payroll", page: "/university/payroll", keywords: "salary pay month" },
  { label: "Set a salary", to: "/university/payroll", page: "/university/payroll", keywords: "pay component template" },
  { label: "Issue a certificate", to: "/documents/certificates", page: "/documents/certificates", keywords: "bonafide transfer" },
  { label: "Issue an ID card", to: "/documents/id-cards", page: "/documents/id-cards", keywords: "card print replace" },
  { label: "Send a notice", to: "/notices", page: "/notices", keywords: "circular announce" },
  { label: "Send a message to parents", to: "/communications", page: "/communications", keywords: "sms whatsapp email" },
  { label: "Approve a request", to: "/approvals", page: "/approvals", keywords: "pending decision" },
  { label: "Add a holiday or event", to: "/university/setup/calendar-events", page: "/university/setup/calendar-events", keywords: "calendar academic year" },
  { label: "Set the check-in location", to: "/university/setup/check-in-location", page: "/university/setup/check-in-location", keywords: "gps staff" },
  { label: "Lock a term", to: "/university/setup/term-lock", page: "/university/setup/term-lock", keywords: "close marks" },
  { label: "Raise a support request", to: "/support", page: "/support", keywords: "help ticket problem" },
];

export type SearchHit = { key: string; label: string; to: string; where: string; kind: "page" | "action" };

type PageLike = { label: string; to: string; group: string };

/** Pages and actions matching what was typed. Every typed word must appear somewhere; label matches rank first. */
export function searchNav(query: string, pages: readonly PageLike[], features: readonly NavFeature[], limit = 8): SearchHit[] {
  const words = query.toLowerCase().split(/\s+/).filter(Boolean);
  if (words.length === 0) return [];
  const pageByTo = new Map(pages.map((page) => [page.to, page]));
  const scored: Array<{ hit: SearchHit; score: number }> = [];
  const consider = (hit: SearchHit, haystack: string) => {
    const label = hit.label.toLowerCase();
    if (!words.every((word) => haystack.includes(word))) return;
    const phrase = words.join(" ");
    const score = (label.startsWith(phrase) ? -2 : label.includes(phrase) ? -1 : 0) + (label.startsWith(words[0]) ? 0 : label.includes(words[0]) ? 1 : 2) + (hit.kind === "action" ? 0.5 : 0);
    scored.push({ hit, score });
  };
  for (const page of pages) consider({ key: `p:${page.to}`, label: page.label, to: page.to, where: page.group || "Home", kind: "page" }, `${page.label} ${page.group}`.toLowerCase());
  for (const feature of features) {
    const page = pageByTo.get(feature.page);
    if (!page) continue;
    consider({ key: `a:${feature.to}:${feature.label}`, label: feature.label, to: feature.to, where: page.label, kind: "action" }, `${feature.label} ${feature.keywords ?? ""} ${page.label}`.toLowerCase());
  }
  return scored.sort((a, b) => a.score - b.score || a.hit.label.localeCompare(b.hit.label)).slice(0, limit).map((item) => item.hit);
}
