/** Plain names for permission codes: STUDENT_SEARCH -> "Student search", grouped by area. */
export function permissionLabel(code: string) {
  return code
    .replace(/_/g, " ")
    .toLowerCase()
    .replace(/^./, (letter) => letter.toUpperCase());
}

const AREAS: [RegExp, string][] = [
  [/^(STUDENT|GUARDIAN|NOTE)_/, "Students and guardians"],
  [/^(STAFF|APPRAISAL|LEAVE|APPROVER)_/, "Staff and leave"],
  [/^(USER|ROLE|ROLLDOWN|AUTH)_/, "Users and roles"],
  [
    /^(ATTENDANCE|MEDICAL|HOMEWORK|ASSIGNMENT|STUDY|TIMETABLE|CLASS|SECTION|SUBJECT|MENTOR)_/,
    "Classes and daily work",
  ],
  [
    /^(EXAM|MARKS|RESULT|HALL|GRADING|PROGRAM|PROMOTION|GRADUATION|TERM|CALENDAR|STRUCTURE)_/,
    "Exams and academics",
  ],
  [/^(ADMISSION|APPLICATION|MERIT|SEAT)_/, "Admissions"],
  [
    /^(FEE|PAYMENT|RECEIPT|CONCESSION|SCHOLARSHIP|LATE|INSTALLMENT|PERIOD|LEDGER|DUES|NO|TALLY|DAILY)_/,
    "Fees",
  ],
  [/^(SALARY|PAYROLL|PAYSLIP|BANK)_/, "Salary and payroll"],
  [/^(CERTIFICATE|ID|DOCUMENT)_/, "Certificates and ID cards"],
  [/^(NOTICE|MESSAGE|COMMUNITY|EVENT)_/, "Communication"],
  [
    /^(LIBRARY|BOOK|CATALOG|FINE|RESERVATION|INVENTORY|TRANSPORT|DRIVER|HOSTEL)_/,
    "Library and transport",
  ],
  [
    /^(GRIEVANCE|DISCIPLIN|COMPLAINT|APPROVAL|APPROVALS|SUPPORT|AUDIT|TENANT|RETENTION)/,
    "Approvals, support and compliance",
  ],
];

export function permissionGroup(code: string) {
  return AREAS.find(([pattern]) => pattern.test(code))?.[1] ?? "Other";
}
