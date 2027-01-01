import { TENANT_ROUTE_ACTIONS } from "../routes/tenantRouteActions";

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
  /** For an action that only some readers of the page may do: shown when the person holds one of these (CT-18). */
  anyOf?: readonly string[];
};

export const TENANT_FEATURES: readonly NavFeature[] = [
  { label: "Add a student", to: "/admin/students?add=1", page: "/admin/students", keywords: "new admit register enrol", anyOf: ["USER_CREATE"] },
  { label: "Add students from a file", to: "/admin/students?import=1", page: "/admin/students", keywords: "import upload excel csv bulk", anyOf: ["USER_BULK_UPLOAD"] },
  { label: "Reset a student's password or unlock their account", to: "/admin/students", page: "/admin/students", keywords: "login sign in locked forgot", anyOf: ["USER_PASSWORD_RESET_UNLOCK"] },
  { label: "Add a guardian to a student", to: "/admin/students", page: "/admin/students", keywords: "parent mother father", anyOf: ["GUARDIAN_LINK"] },
  { label: "Add a staff member", to: "/admin/staff?add=1", page: "/admin/staff", keywords: "new teacher employee hire join" },
  { label: "Give someone a role", to: "/admin/staff", page: "/admin/staff", keywords: "assign permission access" },
  { label: "Reset a staff password or unlock their account", to: "/admin/staff", page: "/admin/staff", keywords: "login sign in locked forgot", anyOf: ["USER_PASSWORD_RESET_UNLOCK"] },
  { label: "Change a staff member's status", to: "/admin/staff", page: "/admin/staff", keywords: "leave left inactive resign" },
  { label: "Create a role", to: "/admin/roles", page: "/admin/roles", keywords: "custom permission template" },
  { label: "Change what a role can do", to: "/admin/roles", page: "/admin/roles", keywords: "permissions edit reset default" },
  { label: "School setup guide", to: "/admin/setup/guide", page: "/admin/setup/guide", keywords: "get started first steps checklist progress classes timetable" },
  { label: "Subjects", to: "/admin/setup/structure?tab=subjects", page: "/admin/setup/structure", keywords: "course teaching syllabus" },
  { label: "Add a subject", to: "/admin/setup/structure?tab=subjects", page: "/admin/setup/structure", keywords: "new course" },
  { label: "Classes and grades", to: "/admin/setup/structure?tab=classes", page: "/admin/setup/structure", keywords: "year group grade standard" },
  { label: "Add a class", to: "/admin/setup/structure?tab=classes", page: "/admin/setup/structure", keywords: "new grade standard" },
  { label: "Sections", to: "/admin/setup/structure?tab=sections", page: "/admin/setup/structure", keywords: "division room" },
  { label: "Add a section", to: "/admin/setup/structure?tab=sections", page: "/admin/setup/structure", keywords: "new division" },
  { label: "Departments", to: "/admin/setup/structure?tab=departments", page: "/admin/setup/structure", keywords: "faculty" },
  { label: "Programmes", to: "/admin/setup/structure?tab=programmes", page: "/admin/setup/structure", keywords: "course degree" },
  // Tabs inside pages: search only finds a tab when it is listed here (navSearch.test.tsx checks these stay listed).
  { label: "Bell schedule", to: "/admin/setup/structure?tab=bell", page: "/admin/setup/structure", keywords: "bell periods period timings school timing start time break recess lunch" },
  { label: "Curriculum", to: "/admin/setup/structure?tab=curriculum", page: "/admin/setup/structure", keywords: "syllabus subjects programme" },
  { label: "Years and semesters", to: "/admin/setup/structure?tab=semesters", page: "/admin/setup/structure", keywords: "semester term programme year" },
  { label: "Teacher for each subject", to: "/admin/setup/academic-governance?tab=allocation", page: "/admin/setup/academic-governance", keywords: "subject allocation allocate assign teacher subject teacher" },
  { label: "Grading schemes", to: "/admin/setup/academic-governance?tab=grading", page: "/admin/setup/academic-governance", keywords: "grades grade scale marks percentage" },
  { label: "Exam rules", to: "/admin/setup/academic-governance?tab=exam-rules", page: "/admin/setup/academic-governance", keywords: "internal marks share percent external" },
  { label: "Exam patterns", to: "/admin/setup/academic-governance?tab=exam-patterns", page: "/admin/setup/academic-governance", keywords: "theory practical parts of a paper marks" },
  { label: "Curriculum and programme rules", to: "/admin/setup/academic-governance?tab=rules", page: "/admin/setup/academic-governance", keywords: "credits programme rules requirements" },
  { label: "Year-end promotions", to: "/admin/setup/academic-governance?tab=promotion", page: "/admin/setup/academic-governance", keywords: "promote next class year end" },
  { label: "Academic years", to: "/calendar?tab=years", page: "/calendar", keywords: "session academic year term dates", anyOf: ["CALENDAR_MASTER_SET"] },
  { label: "Delegations", to: "/approvals?tab=delegations", page: "/approvals", keywords: "delegate approver away leave hand over" },
  { label: "Cancel approved leave", to: "/approvals?tab=leave", page: "/approvals", keywords: "approved leave staff student cancel", anyOf: TENANT_ROUTE_ACTIONS.approvedLeave },
  { label: "Grievances", to: "/governance?tab=grievances", page: "/governance", keywords: "complaint case" },
  { label: "Raise a grievance", to: "/governance?tab=raise", page: "/governance", keywords: "complaint report problem" },
  { label: "Assign a class teacher", to: "/admin/setup/class-teacher", page: "/admin/setup/class-teacher", keywords: "section in charge" },
  { label: "Assign a mentor", to: "/admin/setup/mentor", page: "/admin/setup/mentor", keywords: "student guide" },
  { label: "Set up leave types", to: "/admin/setup/leave-policy", page: "/admin/setup/leave-policy", keywords: "casual sick leave policy" },
  { label: "Set weekly off days", to: "/calendar?tab=weekly-off", page: "/calendar", keywords: "sunday saturday holiday half day weekly off week" },
  { label: "Give students a sign-in", to: "/admin/setup/student-login", page: "/admin/setup/student-login", keywords: "student login password" },
  { label: "Add a salary component", to: "/admin/payroll", page: "/admin/payroll", keywords: "earning deduction basic" },
  { label: "Record a library book issue", to: "/library", page: "/library", keywords: "borrow return book fine" },
  { label: "Plan a transport route", to: "/transport", page: "/transport", keywords: "bus driver stop" },
  { label: "Record a disciplinary incident", to: "/governance?tab=disciplinary", page: "/governance", keywords: "behaviour complaint" },
  { label: "See your reports", to: "/executive-dashboard", page: "/executive-dashboard", keywords: "analytics numbers summary" },
  { label: "Request data export or deletion", to: "/tenant/data-protection", page: "/tenant/data-protection", keywords: "privacy retention" },
  { label: "Mark attendance", to: "/academic/attendance", page: "/academic/attendance", keywords: "register present absent class" },
  { label: "Build the timetable", to: "/academic/timetable", page: "/academic/timetable", keywords: "periods schedule", anyOf: ["TIMETABLE_BUILD"] },
  { label: "Assign a substitute teacher", to: "/academic/timetable?tab=substitutes", page: "/academic/timetable", keywords: "cover absent leave replacement", anyOf: ["SUBSTITUTE_ASSIGN"] },
  { label: "See who checked in today", to: "/attendance/check-ins/review", page: "/attendance/check-ins/review", keywords: "staff attendance late" },
  { label: "Apply for leave", to: "/self-service?tab=leaves", page: "/self-service?tab=leaves", keywords: "my leave casual sick holiday absence balance" },
  { label: "Cancel a request I raised", to: "/my-requests?view=mine", page: "/my-requests?view=mine", keywords: "my request withdraw status" },
  { label: "Cancel a request I raised", to: "/approvals?view=mine", page: "/approvals", keywords: "my requests withdraw status" },
  { label: "Attendance shortage", to: "/academic/attendance/shortage", page: "/academic/attendance", keywords: "low attendance below minimum percent", anyOf: ["ATTENDANCE_VIEW"] },
  { label: "Upload attendance from a file", to: "/academic/attendance/uploads", page: "/academic/attendance", keywords: "import excel csv bulk", anyOf: ["ATTENDANCE_BULK_UPLOAD"] },
  { label: "Daily attendance sheet", to: "/academic/attendance/daily", page: "/academic/attendance", keywords: "day register print" },
  { label: "Check homework students handed in", to: "/academic/assignments/review", page: "/academic/assignments", keywords: "submission marks review", anyOf: ["ASSIGNMENT_EVALUATE"] },
  { label: "Engagement", to: "/engagement", page: "/dashboard", keywords: "activity usage overview", anyOf: ["ATTENDANCE_VIEW", "REPORTS_VIEW", "STAFF_RECORD_VIEW"] },
  { label: "Institution hierarchy", to: "/admin/setup/hierarchy", page: "/admin/institutions", keywords: "campus tree parent" },
  { label: "Enter marks", to: "/academic/marks", page: "/academic/marks", keywords: "grades exam score" },
  { label: "Publish report cards", to: "/academic/report-cards", page: "/academic/report-cards", keywords: "results report card marksheet", anyOf: ["RESULT_PUBLISH"] },
  { label: "Promote students to the next year", to: "/academic/year-end", page: "/academic/year-end", keywords: "year end class move" },
  { label: "Create an admission cycle", to: "/admissions/cycles", page: "/admissions/cycles", keywords: "open applications" },
  { label: "Generate a merit list", to: "/admissions/merit", page: "/admissions/merit", keywords: "seats rank" },
  { label: "Create a fee structure", to: "/finance/structures", page: "/finance/structures", keywords: "fees amount installment" },
  { label: "Collect a fee at the counter", to: "/finance/collect", page: "/finance/collect", keywords: "receipt pay cash cheque record payment counter accountant" },
  { label: "Give a scholarship", to: "/finance/scholarships", page: "/finance/scholarships", keywords: "scholarship scheme merit students discount fee reduce" },
  { label: "See fee invoices", to: "/finance/invoices", page: "/finance/invoices", keywords: "dues outstanding installment ledger" },
  { label: "See a student's fee account", to: "/finance/accounts", page: "/finance/accounts", keywords: "ledger balance dues paid library fine statement" },
  { label: "Print a fee receipt again", to: "/finance/receipts", page: "/finance/receipts", keywords: "download pdf reprint duplicate payment" },
  { label: "Ask for a fee discount", to: "/finance/accounts", page: "/finance/accounts", keywords: "concession reduce waiver", anyOf: ["CONCESSION_REQUEST"] },
  { label: "See discount requests", to: "/finance/discounts", page: "/finance/discounts", keywords: "concession status approved rejected" },
  { label: "Set or waive a late fee", to: "/finance/late-fees", page: "/finance/late-fees", keywords: "fine penalty overdue rule waiver grace days" },
  { label: "Run payroll", to: "/admin/payroll", page: "/admin/payroll", keywords: "salary pay month" },
  { label: "Set a salary", to: "/admin/payroll", page: "/admin/payroll", keywords: "pay component template" },
  { label: "Issue a certificate", to: "/documents/certificates", page: "/documents/certificates", keywords: "bonafide transfer" },
  { label: "Issue an ID card", to: "/documents/id-cards", page: "/documents/id-cards", keywords: "card print replace", anyOf: ["ID_CARD_ISSUE"] },
  { label: "Send a notice", to: "/notices", page: "/notices", keywords: "circular announce" },
  { label: "Send a message to parents", to: "/communications", page: "/communications", keywords: "sms whatsapp email" },
  { label: "Approve a request", to: "/approvals", page: "/approvals", keywords: "pending decision" },
  { label: "Add a holiday or event", to: "/calendar?tab=events", page: "/calendar", keywords: "calendar academic year", anyOf: ["CALENDAR_LOCAL_SET"] },
  { label: "Add or change the logo", to: "/admin/setup/logo", page: "/admin/setup/logo", keywords: "school college picture emblem branding" },
  { label: "Set the check-in location", to: "/admin/setup/check-in-location", page: "/admin/setup/check-in-location", keywords: "gps staff" },
  { label: "Add a remark to a student at risk", to: "/academic/risk", page: "/academic/risk", keywords: "low attendance absent low marks warning critical help", anyOf: ["RISK_REMARK_ADD"] },
  { label: "Change when a student is at risk", to: "/admin/setup/risk-limits", page: "/admin/setup/risk-limits", keywords: "threshold attendance percent warning critical absent days missed" },
  { label: "Set the minimum attendance", to: "/admin/setup/attendance-rules", page: "/admin/setup/attendance-rules", keywords: "percentage shortage hall ticket 75 register half day" },
  { label: "Lock a term", to: "/admin/setup/term-lock", page: "/admin/setup/term-lock", keywords: "close marks" },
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
