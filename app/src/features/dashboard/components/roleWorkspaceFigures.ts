import type { IconName } from "../../../components/ui/Icon";
import { formatDay } from "../../../utils/dateUtils";
import type { DashCard } from "./kit";

/** Every figure a staff dashboard can show: its words, its page and how the server value reads. */

export const rupees = (value: number) =>
  new Intl.NumberFormat("en-IN", { style: "currency", currency: "INR", maximumFractionDigits: 0 }).format(value);
export const plural = (count: number, word: string, many = `${word}s`) => `${count} ${count === 1 ? word : many}`;

export type View = {
  value: string | number;
  context?: string;
  /** The raw number behind the text; "is there anything?" is decided on this, never on the text. */
  count: number;
  progress?: DashCard["progress"];
};
type Read = (key: string) => unknown;
export type FigureDef = {
  label: string;
  icon: IconName;
  /** First page the person may open wins; none means no link. ":id" is the institution. */
  links: readonly string[];
  view: (value: unknown, read: Read) => View;
  /** Present only when the figure is work to do: it can lead the banner and the to-do list. */
  task?: { title: (count: number) => string; detail: string; action: string; urgent?: boolean };
  /** Depends on fees being set up; hidden before the first fee structure exists. */
  money?: boolean;
  /** Metric key on the server when it differs from the figure key. */
  source?: string;
};

export type InstitutionSummary = { total: number; active: number };

const num = (value: unknown) => {
  const parsed = Number(value ?? 0);
  return Number.isFinite(parsed) ? parsed : 0;
};
const count = (context?: string) => (value: unknown): View => ({ value: num(value), count: num(value), context });
const money = (word: string) => (value: unknown): View => {
  const v = (value ?? {}) as { amount?: number; count?: number; invoices?: number };
  const items = num(v.count ?? v.invoices);
  return { value: rupees(num(v.amount)), context: plural(items, word), count: Math.max(items, num(v.amount)) };
};
const attendance = (value: unknown): View => {
  const v = (value ?? {}) as { present?: number; absent?: number; onLeave?: number; marked?: number };
  const marked = num(v.marked);
  return {
    value: `${num(v.present)} present`,
    context: marked > 0 ? `${num(v.absent)} absent · ${num(v.onLeave)} on leave` : "No attendance marked yet",
    count: marked,
    progress: marked > 0 ? [num(v.present), marked, "Share of students present"] : undefined,
  };
};
const seats = (value: unknown) => {
  const v = (value ?? {}) as { allocated?: number; capacity?: number };
  return { allocated: num(v.allocated), capacity: num(v.capacity) };
};
const waiting = (noun: string, rest: string, many?: string) => (n: number) => `${plural(n, noun, many)} ${rest}`;

const PAYROLL_STATUS: Record<string, string> = { DRAFT: "Draft", SUBMITTED: "Sent for approval", APPROVED: "Approved", LOCKED: "Locked", PAID: "Paid" };
function monthName(month: string) {
  const date = new Date(`${month.slice(0, 7)}-01T00:00:00`);
  return Number.isNaN(date.getTime()) ? month : date.toLocaleDateString("en-GB", { month: "long", year: "numeric" });
}

const INVOICES = ["/finance/invoices"];

export const FIGURES = {
  // The person's own work and account
  approvals: { label: "Approvals waiting", icon: "check-circle", links: ["/approvals"], view: count("For your decision"),
    task: { title: waiting("approval", "waiting for you"), detail: "People are waiting for your decision.", action: "Review" } },
  unreadNotifications: { label: "Unread notifications", icon: "bell", links: ["/self-service"], view: count("Messages for you") },
  leaveBalance: { label: "My leave balance", icon: "calendar", links: ["/self-service"], view: (value) => value == null
    ? { value: "Not set", context: "Ask HR or your Admin to add it", count: 0 }
    : { value: plural(num(value), "day"), context: "Leave you can still take", count: num(value) } },
  leaveRequestsPending: { label: "My leave requests", icon: "clock", links: ["/self-service"], view: count("Waiting for an answer") },
  // Governing Body Approver: leave approvals and own notifications only
  leaveToDecide: { label: "Leave requests waiting", icon: "check-circle", links: ["/approvals"], view: count("For your decision"),
    task: { title: waiting("leave request", "waiting for you"), detail: "People are waiting for your decision.", action: "Review" } },
  longestLeaveWait: { label: "Longest wait", icon: "clock", links: ["/approvals"], view: (value) => value == null
    ? { value: "0 days", context: "No request is waiting", count: 0 }
    : { value: plural(num(value), "day"), context: "Oldest request waiting for you", count: num(value) } },
  // The bell reads the latest 50 only, so a full list means "50 or more".
  notificationsThisWeek: { label: "Notifications this week", icon: "bell", links: ["/self-service"],
    view: (value) => ({ value: num(value) >= 50 ? "50+" : num(value), context: "In the last 7 days", count: num(value) }) },

  studentAttendanceToday: { label: "Attendance today", icon: "users", links: ["/academic/attendance"], view: attendance },
  marksAwaitingApproval: { label: "Marks to approve", icon: "edit", links: ["/approvals", "/academic/marks"], view: count("Marks papers waiting"),
    task: { title: waiting("marks paper", "to approve"), detail: "Results cannot go out until marks are approved.", action: "Review" } },
  resultsAwaitingApproval: { label: "Results to publish", icon: "file-text", links: ["/academic/results"], view: count("Report cards ready"),
    task: { title: waiting("result", "ready to publish"), detail: "Families see results after you publish them.", action: "Publish" } },
  studentsAtRisk: { label: "Students at risk", icon: "alert", links: ["/academic/risk", "/academic/attendance/shortage", "/admin/students"], view: (value) => {
    const v = (value ?? {}) as { attendance?: number; academic?: number };
    // "academic" is every student with any reason, so it already includes low attendance.
    return { value: num(v.academic), context: `${num(v.attendance)} with low attendance`, count: num(v.academic) };
  } },
  students: { label: "Students", icon: "users", links: ["/admin/students"], view: count("Active students") },
  staff: { label: "Staff", icon: "users", links: ["/admin/staff"], view: count("Active staff") },
  staffOnLeave: { label: "Staff on leave", icon: "calendar", links: ["/admin/institutions/:id/leave-calendar", "/admin/staff"], view: count("Away today") },
  institutions: { label: "Institutions", icon: "building", links: ["/admin/institutions"], view: (value) => {
    const v = value as InstitutionSummary;
    return { value: v.total, context: `${v.active} active`, count: v.total };
  } },

  feesCollectedThisMonth: { label: "Collected this month", icon: "chart", links: INVOICES, money: true, view: (value) => ({ value: rupees(num(value)), context: "Fees received", count: num(value) }) },
  feesCollectedToday: { label: "Collected today", icon: "wallet", links: INVOICES, money: true, view: money("payment") },
  paymentsPending: { label: "Payments pending", icon: "clock", links: INVOICES, money: true, view: money("payment"),
    task: { title: () => "Payments are pending", detail: "Check that the money has arrived.", action: "Check" } },
  overdueFees: { label: "Overdue fees", icon: "alert", links: INVOICES, money: true, view: money("invoice"),
    task: { title: () => "Some fees are overdue", detail: "Follow up with these families.", action: "View invoices", urgent: true } },
  payrollStatus: { label: "Payroll", icon: "wallet", links: ["/admin/payroll"], view: (value) => {
    const v = (value ?? {}) as { month?: string | null; status?: string | null };
    return v.month
      ? { value: PAYROLL_STATUS[v.status ?? ""] ?? v.status ?? "—", context: monthName(v.month), count: 1 }
      : { value: "Not started", context: "No payroll run yet", count: 0 };
  } },

  leaveToVerify: { label: "Leave to verify", icon: "calendar", links: ["/approvals", "/admin/institutions/:id/leave-calendar"], view: count("Staff requests with HR"),
    task: { title: waiting("leave request", "to verify"), detail: "Staff are waiting for an answer.", action: "Verify" } },
  staffDocumentsToVerify: { label: "Documents to verify", icon: "file-text", links: ["/admin/staff"], view: count("Staff documents"),
    task: { title: waiting("staff document", "to verify"), detail: "Check them against the originals.", action: "Verify" } },

  departmentAttendanceToday: { label: "Department attendance", icon: "users", links: ["/academic/attendance"], view: attendance },
  departmentMarksToApprove: { label: "Marks to approve", icon: "edit", links: ["/approvals", "/academic/marks"], view: count("From your department"),
    task: { title: waiting("marks paper", "to approve"), detail: "From your department.", action: "Review" } },
  departmentFaculty: { label: "Department staff", icon: "book", links: ["/admin/setup/structure"], view: (value, read) => {
    const subjects = read("departmentSubjects");
    return { value: num(value), count: num(value), context: subjects == null ? "In your department" : plural(num(subjects), "subject") };
  } },

  upcomingExams: { label: "Upcoming exams", icon: "calendar", links: ["/academic/exams", "/academic/hall-tickets"], view: (value) => {
    const v = (value ?? {}) as { count?: number; nextName?: string | null; nextDate?: string | null };
    const next = [v.nextName, v.nextDate && formatDay(v.nextDate)].filter(Boolean).join(" · ");
    return { value: num(v.count), count: num(v.count), context: next ? `Next: ${next}` : "None planned" };
  } },
  hallTicketsIssued: { label: "Hall tickets issued", icon: "file-text", links: ["/academic/hall-tickets"], view: count("For exams not finished") },

  booksOverdue: { label: "Books overdue", icon: "alert", links: ["/library"], view: count("Not returned on time"),
    task: { title: waiting("book", "overdue"), detail: "Ask the readers to return them.", action: "View", urgent: true } },
  bookReservations: { label: "Reservations", icon: "book", links: ["/library"], view: count("Readers waiting for a book"),
    task: { title: waiting("reservation", "waiting"), detail: "Keep these books ready.", action: "View" } },
  booksIssuedToday: { label: "Issued today", icon: "book", links: ["/library"], view: count("Books given out") },
  libraryFinesDue: { label: "Fines due", icon: "wallet", links: ["/library"], view: money("fine"),
    task: { title: () => "Library fines to collect", detail: "Collect them when the readers visit.", action: "View" } },

  pendingAdmissions: { label: "Applications to check", icon: "file-text", links: ["/admissions/scrutiny"], view: count("Waiting for a check"),
    task: { title: waiting("application", "to check"), detail: "Families are waiting for an answer.", action: "Check" } },
  documentsPending: { label: "Documents to verify", icon: "check-circle", links: ["/admissions/scrutiny"], view: count("From applicants and students"),
    task: { title: waiting("document", "to verify"), detail: "Sent by applicants and students.", action: "Verify" } },
  openAdmissionCycles: { label: "Admissions open", icon: "calendar", links: ["/admissions/cycles", "/admissions/scrutiny"], view: count("Cycles taking applications") },

  certificateRequestsOpen: { label: "Certificate requests", icon: "file-text", links: ["/documents/certificates"], view: count("Open requests"),
    task: { title: waiting("certificate request", "open"), detail: "Prepare these certificates.", action: "Prepare" } },
  studentsWithoutIdCard: { label: "Without an ID card", icon: "user", links: ["/documents/id-cards"], view: count("Students who need a card"),
    task: { title: waiting("student", "without an ID card"), detail: "Issue their cards.", action: "Issue" } },

  transportRoutes: { label: "Routes", icon: "grid", links: ["/transport"], view: count("Active routes") },
  transportSeats: { label: "Seats allocated", icon: "users", links: ["/transport"], view: (value) => {
    const { allocated, capacity } = seats(value);
    return { value: `${allocated} of ${capacity}`, context: "Seats in use", count: allocated, progress: capacity > 0 ? [allocated, capacity, "Share of seats in use"] : undefined };
  } },
  transportSeatsFree: { label: "Seats free", icon: "check-circle", links: ["/transport"], source: "transportSeats", view: (value) => {
    const { allocated, capacity } = seats(value);
    return count("Can still be given")(Math.max(0, capacity - allocated));
  } },
  myRoutes: { label: "My routes", icon: "grid", links: ["/transport"], view: count("Active routes you drive") },

  usersPendingActivation: { label: "Waiting to activate", icon: "clock", links: ["/admin/users"], view: count("Accounts not used yet"),
    task: { title: waiting("account", "not activated yet"), detail: "Help these people sign in for the first time.", action: "View" } },
  usersActive: { label: "Active users", icon: "users", links: ["/admin/users"], view: count("Can sign in") },
  usersDeactivated: { label: "Deactivated users", icon: "ban", links: ["/admin/users"], view: count("Cannot sign in") },

  auditFindingsOpen: { label: "Open audit findings", icon: "search", links: [], view: count("Not closed yet"),
    task: { title: waiting("audit finding", "open"), detail: "Follow these up until they are closed.", action: "View" } },
  governanceItemsPending: { label: "Items to approve", icon: "shield", links: [], view: count("Governance items"),
    task: { title: waiting("governance item", "waiting"), detail: "They need a decision.", action: "View" } },
  complianceReportsOpen: { label: "Compliance reports", icon: "file-text", links: [], view: count("Not finished yet"),
    task: { title: waiting("compliance report", "open"), detail: "Finish and send these reports.", action: "View" } },
  evidenceMapped: { label: "Evidence mapped", icon: "layers", links: [], view: count("Accreditation evidence") },
  dataRequestsOpen: { label: "Open data requests", icon: "key", links: [], view: count("Personal-data requests"),
    task: { title: waiting("data request", "open"), detail: "People have asked about their personal data.", action: "View" } },
  grievancesOpen: { label: "Open grievances", icon: "shield", links: ["/governance"], view: count("Not resolved yet"),
    task: { title: waiting("grievance", "open"), detail: "These cases need your care.", action: "Open" } },

  attendanceToMark: { label: "Attendance to mark", icon: "check-circle", links: ["/academic/attendance"], view: count("Classes today"),
    task: { title: waiting("class", "to mark", "classes"), detail: "Mark today's attendance.", action: "Mark attendance" } },
  classesToday: { label: "Today's classes", icon: "calendar", links: ["/academic/timetable"], view: count("On your timetable") },
  homeworkToCheck: { label: "Homework to check", icon: "book", links: ["/academic/assignments/review"], view: count("With new submissions"),
    task: { title: waiting("homework task", "to check"), detail: "Students have handed in work.", action: "Check homework" } },
  marksDue: { label: "Marks due", icon: "edit", links: ["/academic/marks"], view: count("Waiting for your entry"),
    task: { title: waiting("marks sheet", "to finish"), detail: "Enter and send these marks.", action: "Enter marks" } },
} satisfies Record<string, FigureDef>;

export type FigureKey = keyof typeof FIGURES;
