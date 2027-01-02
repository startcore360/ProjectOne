export const TENANT_ROUTE_ACTIONS = {
  // APPROVALS_INBOX is not a catalog action, so anyone who can approve or delegate opens the inbox; the server returns only their own steps.
  approvalsInbox: ["APPROVALS_INBOX", "APPROVAL_DELEGATE", "FEE_STRUCTURE_APPROVE", "SCHOLARSHIP_LIST_APPROVE", "CERTIFICATE_APPROVE", "MERIT_LIST_APPROVE", "PROMOTION_APPROVE",
    // EX-28: the named class teacher gets MARKS_REVIEW_CLASS_TEACHER from the server; the Principal approves marks and timetables here.
    "MARKS_REVIEW_CLASS_TEACHER", "MARKS_APPROVE_PRINCIPAL", "EXAM_SCHEDULE_APPROVE",
    // The governing body approver decides only the leave of the top posts.
    "PRINCIPAL_LEAVE_APPROVE", "SENIOR_LEAVE_APPROVE", "LATE_FEE_WAIVER_APPROVE"],
  // Everyone who can give the last approval of a leave; the server lists and cancels only their own approvals.
  approvedLeave: ["STAFF_LEAVE_APPROVE_PRINCIPAL", "STAFF_LEAVE_APPROVE_REGISTRAR", "STAFF_LEAVE_VERIFY_HR", "PRINCIPAL_LEAVE_APPROVE", "SENIOR_LEAVE_APPROVE",
    "STUDENT_LEAVE_APPROVE_MENTOR", "STUDENT_LEAVE_APPROVE_CT", "STUDENT_LEAVE_APPROVE_HOD", "STUDENT_LEAVE_APPROVE_PRINCIPAL"],
  studentLeave: ["STUDENT_LEAVE_VIEW"],
  // HR confirms unpaid days. The staff-record roles may open the page as stand-ins; the server decides who can confirm.
  unpaidLeave: ["LOSS_OF_PAY_CONFIRM", "STAFF_RECORD_VIEW", "STAFF_RECORD_MANAGE"],
  community: ["COMMUNITY_LIKE_COMMENT", "COMMUNITY_POST_DIRECT", "COMMUNITY_POST_SUBMIT", "COMMUNITY_POST_APPROVE", "COMMUNITY_COMMENT_HIDE", "EVENT_PROPOSE", "EVENT_APPROVE", "EVENT_RSVP"],
  // TPA-28. The menu and the page also need one of LOGO_ADMIN_ROLES; the server checks both.
  institutionLogo: ["ID_CARD_TEMPLATE_MANAGE"],
  institutions: ["INSTITUTION_CREATE_DRAFT", "INSTITUTION_ACTIVATE", "PRINCIPAL_LEAVE_APPROVER_SET"],
  users: ["USER_VIEW", "USER_CREATE", "USER_EDIT", "USER_DEACTIVATE"],
  roles: ["ROLE_ASSIGN", "ROLE_CUSTOM_MANAGE"],
  missingRoles: ["ROLLDOWN_VIEW"],
  academicStructure: ["STRUCTURE_MANAGE", "SUBJECT_ALLOCATE", "PROGRAM_RULES_SET"],
  staffRecords: ["STAFF_RECORD_VIEW", "STAFF_RECORD_MANAGE"],
  payroll: ["STAFF_RECORD_MANAGE", "SALARY_STRUCTURE_EDIT", "SALARY_INDIVIDUAL_VIEW", "PAYROLL_GENERATE"],
  termLock: ["TERM_LOCK", "TERM_UNLOCK"],
  hodAssignment: ["HOD_ASSIGN"],
  mentorAssignment: ["MENTOR_ASSIGN"],
  classTeacherAssignment: ["CLASS_TEACHER_ASSIGN"],
  studentLogin: ["STUDENT_LOGIN_SWITCH"],
  calendarEvents: ["CALENDAR_LOCAL_SET"],
  timetable: ["TIMETABLE_VIEW", "TIMETABLE_BUILD"],
  attendance: ["ATTENDANCE_VIEW", "ATTENDANCE_MARK", "ATTENDANCE_CORRECTION_APPROVE"],
  // Staff self check-in (sql/76): submit is personal; review and location are leadership actions.
  staffCheckIn: ["STAFF_ATTENDANCE_CHECKIN_SUBMIT"],
  staffCheckInReview: ["STAFF_ATTENDANCE_CHECKIN_REVIEW"],
  staffCheckInLocation: ["STAFF_ATTENDANCE_CHECKIN_LOCATION_MANAGE"],
  weeklyOff: ["WEEKLY_OFF_SET"],
  delegations: ["APPROVAL_DELEGATE", "APPROVAL_BULK"],
  academicGovernance: ["PROGRAM_RULES_SET", "GRADING_SCHEME_SET", "SUBJECT_ALLOCATE", "PROMOTION_RUN", "PROMOTION_APPROVE", "EXAM_RULES_SET", "EXAM_PATTERN_SET"],
  assignments: ["ASSIGNMENT_CREATE", "ASSIGNMENT_VIEW_OWN", "ASSIGNMENT_SUBMIT", "ASSIGNMENT_EVALUATE", "HOMEWORK_COMPLIANCE_VIEW"],
  studyMaterial: ["STUDY_MATERIAL_VIEW", "STUDY_MATERIAL_UPLOAD"],
  syllabus: ["SYLLABUS_VIEW", "SYLLABUS_MANAGE"],
  studentsAtRisk: ["RISK_LIST_VIEW"],
  riskLimits: ["RISK_THRESHOLDS_SET"],
  // EXAM_VIEW: roles that only look (teachers and others) open the Exams page read-only.
  exams: ["EXAM_SCHEDULE_INTERNAL", "EXAM_SCHEDULE_UNIVERSITY", "HALL_TICKET_GENERATE", "EXAM_VIEW"],
  // Staff figures of published results; the server limits them to what the person teaches or manages.
  resultsAnalysis: ["RESULT_VIEW"],
  // MARKS_APPROVE_PRINCIPAL is included so a School Principal (who approves marks but does not enter
  // them) can open the Marks page — the single-tier "Marks awaiting your approval" queue lives there.
  // Without it the Principal could never reach the approval queue and school results never published (BLK-06).
  marks: ["MARKS_ENTER", "MARKS_SUBMIT", "MARKS_EXTERNAL_UPLOAD", "MARKS_APPROVE_PRINCIPAL"],
  reportCards: ["RESULT_VIEW", "RESULT_VIEW_OWN", "RESULT_PUBLISH"],
  notices: ["SELF_SERVICE_VIEW", "NOTICE_PUBLISH_INSTITUTION", "NOTICE_PUBLISH_CLASS_DEPT", "NOTICE_PUBLISH_UNIVERSITY", "NOTICE_EMERGENCY"],
  communications: ["MESSAGE_SEND", "CLASS_BROADCAST"],
  library: ["BOOK_SEARCH_RESERVE", "CATALOG_MANAGE", "BOOK_ISSUE_RETURN", "RESERVATION_MANAGE", "FINE_COLLECT", "LIBRARY_SETTINGS_SET"],
  transport: ["TRANSPORT_MANAGE", "DRIVER_ROUTE_VIEW"],
  // Whole-school figures: leadership only (D3 action 176). REPORTS_VIEW is own-scope and teachers hold it.
  reports: ["USAGE_ANALYTICS_VIEW"],
  support: ["SUPPORT_TICKET_RAISE", "SUPPORT_ACCESS_GRANT"],
  dataProtection: ["TENANT_EXPORT_REQUEST", "TENANT_DELETION_REQUEST"],
  applicantPortal: ["APPLICATION_SUBMIT"],
  admissionCycles: ["ADMISSION_FORM_CREATE", "APPLICATION_SUBMIT", "APPLICATION_VERIFY", "MERIT_LIST_GENERATE", "SEAT_ALLOCATE"],
  applicationScrutiny: ["APPLICATION_VERIFY"],
  // T9 identity cards and official certificates use their dedicated action codes.
  identityCards: ["ID_CARD_ISSUE", "ID_CARD_REPLACE", "ID_CARD_REPLACEMENT_REQUEST", "ID_CARD_TEMPLATE_MANAGE", "ID_CARD_REVOKE", "ID_CARD_EXPORT"],
  certificates: ["CERTIFICATE_REQUEST", "CERTIFICATE_APPROVE", "CERTIFICATE_PREPARE", "CERTIFICATE_TEMPLATE_MANAGE", "CERTIFICATE_REVOKE", "NO_DUES_OVERRIDE", "DEPARTMENT_EQUIPMENT_CLEARANCE_MANAGE"],
  disciplinaryIncidents: ["DISCIPLINARY_INCIDENT_VIEW", "DISCIPLINARY_INCIDENT_MANAGE"],
  grievanceSubmission: ["GRIEVANCE_CASE_SUBMIT"],
  // PO-T05 confidential case actions; backend allowlisting and database RLS are authoritative.
  confidentialGrievances: ["GRIEVANCE_CASE_VIEW", "GRIEVANCE_CASE_ASSIGN", "GRIEVANCE_HEARING_MANAGE", "GRIEVANCE_CASE_RESOLVE", "GRIEVANCE_EVIDENCE_VIEW", "GRIEVANCE_EVIDENCE_UPLOAD"],
  meritLists: ["MERIT_LIST_GENERATE", "MERIT_LIST_APPROVE", "SEAT_ALLOCATE", "APPLICATION_VERIFY"],
  financeConfiguration: ["FEE_STRUCTURE_CREATE", "FEE_STRUCTURE_APPROVE"],
  feeInvoices: ["LEDGER_VIEW", "FEE_VIEW_OWN"],
  feeCollection: ["PAYMENT_OFFLINE_RECORD"],
  feePayments: ["FEE_PAY_ONLINE"],
  studentFeeAccount: ["LEDGER_VIEW", "FEE_VIEW_OWN"],
  feeReceipts: ["RECEIPT_DOWNLOAD", "LEDGER_VIEW", "FEE_VIEW_OWN"],
  discountRequests: ["CONCESSION_REQUEST", "CONCESSION_APPROVE"],
  lateFees: ["LATE_FEE_RULES_SET", "LATE_FEE_WAIVER_REQUEST", "LATE_FEE_WAIVER_APPROVE", "LEDGER_VIEW"],
  // The Accountant manages, the approvers and the fee viewers read.
  scholarships: ["SCHOLARSHIP_MANAGE", "SCHOLARSHIP_LIST_APPROVE", "LEDGER_VIEW"],
} as const;

/** The two roles that may set the logo of their school or college (TPA-28). */
export const LOGO_ADMIN_ROLES: readonly string[] = ["SCHOOL_ADMIN", "COLLEGE_ADMIN"];
