export type RoleLevel = "Platform" | "Tenant" | "University" | "College" | "School" | "External";
export type DashboardFamily = "platform" | "leadership" | "academic" | "teaching" | "finance" | "people" | "operations" | "governance" | "student" | "family" | "admissions";
export type RoleProfile = { code: string; name: string; level: RoleLevel; family: DashboardFamily; purpose: string };

const rows: Array<[string,string,RoleLevel,string]> = [
["PRODUCT_OWNER","Product Owner","Platform","Owns the SaaS product: plans, pricing, tenants, features, discounts, billing and releases."],
["PLATFORM_ADMIN","Platform Admin","Platform","Runs day-to-day platform operations within Product Owner controls."],
["BILLING_MANAGER","Billing Manager","Platform","Runs subscription billing, invoices and overdue account follow-up."],
["SUPPORT_MANAGER","Support Manager","Platform","Runs the support desk and escalations across tenants."],
["RELEASE_MANAGER","Release Manager","Platform","Plans, deploys and rolls back platform versions."],
["DATA_PROTECTION_OFFICER","Data Protection Officer","Platform","Approves full-tenant exports, tenant deletion and retention changes."],
["MANAGEMENT","Management","Tenant","Tenant owner/trust oversight, buyer dashboard and assigned final approvals."],
["DATA_PROTECTION_CONTACT","Data Protection Contact","Tenant","Handles personal-data requests inside the tenant."],
["GOVERNING_BODY_APPROVER","Governing Body Approver","Tenant","Approves only specified senior-role leave when no Management holder exists."],
["VICE_CHANCELLOR","Vice Chancellor","University","University head; oversees institutions and designated approvals."],
["REGISTRAR","Registrar","University","University administration, academic and examination governance."],
["FINANCE_DIRECTOR","Finance Director","University","University finance, fee policy and payroll-total approvals."],
["CONTROLLER_OF_EXAMINATIONS","Controller of Examinations","University","Owns examination schedules, marks process and result publishing."],
["UNIVERSITY_ADMIN","University Admin","University","Configures university institutions, users, calendar and policies."],
["UNIVERSITY_ACCOUNTANT","University Accountant","University","University accounts, fee policy data and reconciliation."],
["UNIVERSITY_HR_MANAGER","University HR Manager","University","University staff records and staff-leave verification."],
["RESEARCH_COORDINATOR","Research Coordinator","University","Governs research projects, grants and publications."],
["AUDIT_OFFICER","Audit Officer","University","Reviews audit logs and audit findings."],
["COMPLIANCE_OFFICER","Compliance Officer","University","Prepares compliance reports and statutory returns."],
["ACCREDITATION_COORDINATOR_UNIVERSITY","Accreditation Coordinator (University)","University","Uploads accreditation documents and maps evidence."],
["QUALITY_ASSURANCE_OFFICER","Quality Assurance Officer","University","Reviews quality data and quality assurance items."],
["LEGAL_OFFICER","Legal Officer","University","Reviews legal matters and assigned legal items."],
["PRINCIPAL_COLLEGE","Principal (College)","College","College head; final approvals for long leave, results, fees, promotion and HR items."],
["VICE_PRINCIPAL_COLLEGE","Vice Principal (College)","College","Deputises for the Principal, handles delegated approvals and setup."],
["COLLEGE_ADMIN","College Admin","College","Configures and runs the college: structure, users, students and settings."],
["COLLEGE_ACCOUNTANT","College Accountant","College","Fee structures, collections, receipts, concessions and finance reports."],
["COLLEGE_AUDIT_OFFICER","College Audit Officer","College","Reviews college-level audit activity and findings."],
["ACCREDITATION_COORDINATOR_COLLEGE","Accreditation Coordinator (College)","College","Prepares college accreditation items and evidence."],
["HEAD_OF_DEPARTMENT","Head of Department","College","Runs the department: subjects, faculty, attendance corrections and marks approval."],
["PROFESSOR","Professor","College","Teaching, attendance, marks, assignments and mentor responsibilities."],
["ASSOCIATE_PROFESSOR","Associate Professor","College","Teaching, attendance, marks, assignments and mentor responsibilities."],
["ASSISTANT_PROFESSOR","Assistant Professor","College","Teaching, attendance, marks, assignments and mentor responsibilities."],
["LAB_ASSISTANT","Lab Assistant","College","Laboratory operations and assigned practical-session support."],
["RESEARCH_ASSISTANT","Research Assistant","College","Research project support."],
["DEPARTMENT_COORDINATOR","Department Coordinator","College","Coordinates department timetables, notices and syllabus."],
["OFFICE_STAFF","Office Staff","College","Front-office record lookups and parent-message handling."],
["ADMISSION_OFFICER","Admission Officer","College","Runs admissions and creates student records (Phase 2 module)."],
["EXAMINATION_CLERK","Examination Clerk","College","Exam logistics: schedules, hall tickets and marks data."],
["RECORDS_OFFICER","Records Officer","College","Maintains student records and certificates."],
["LIBRARIAN","Librarian","College","Runs the library (Phase 2 module)."],
["LIBRARY_ASSISTANT","Library Assistant","College","Supports library operations (Phase 2 module)."],
["IT_ADMINISTRATOR","IT Administrator","College","Users, security, backups and technical support; no academic or finance data."],
["SYSTEM_OPERATOR","System Operator","College","Users, security, backups and technical support; no academic or finance data."],
["HR_MANAGER","HR Manager","College","Staff records, staff leave and future staff-attendance workflows."],
["HR_EXECUTIVE","HR Executive","College","Staff records, staff leave and future staff-attendance workflows."],
["PAYROLL_OFFICER","Payroll Officer","College","Salary structures and payroll generation (Phase 2 module)."],
["PLACEMENT_OFFICER","Placement Officer","College","Runs campus placements (Phase 2 module)."],
["ALUMNI_COORDINATOR","Alumni Coordinator","College","Runs alumni engagement and alumni records (Phase 3 module)."],
["HOSTEL_WARDEN","Hostel Warden","College","Hostel rooms, allocation and hostel attendance (Phase 3 module)."],
["TRANSPORT_MANAGER","Transport Manager","College","Routes, vehicles and student route mapping (Phase 3 module)."],
["DRIVER","Driver","College","Assigned transport routes and vehicle operations."],
["SECURITY_SUPERVISOR","Security Supervisor","College","Operational staff role with minimal record access and self-service."],
["HOUSEKEEPING_SUPERVISOR","Housekeeping Supervisor","College","Operational staff role with minimal record access and self-service."],
["STUDENT_COLLEGE","Student (College)","College","Learns, tracks progress, pays fees, applies for leave and explores placements."],
["PARENT_COLLEGE","Parent (College)","College","Monitors linked student progress, pays fees and applies for leave."],
["SCHOOL_PRINCIPAL","School Principal","School","School head; approves leave, results, notices and attendance corrections."],
["VICE_PRINCIPAL_SCHOOL","Vice Principal (School)","School","Deputises for the School Principal and handles delegated approvals."],
["SCHOOL_ADMIN","School Admin","School","Configures and runs the school; publishes approved results."],
["SCHOOL_ACCOUNTANT","School Accountant","School","School fees, receipts, finance reports and Phase 2 payroll."],
["CLASS_TEACHER","Class Teacher","School","Owns a class: attendance, marks review, student leave and parent contact."],
["SUBJECT_TEACHER","Subject Teacher","School","Teaches a subject: attendance, marks and homework."],
["STUDENT_SCHOOL","Student (School)","School","Optional student login for selected classes; view-oriented experience."],
["SCHOOL_OFFICE_STAFF","School Office Staff","School","School office operations and assigned support duties."],
["SCHOOL_LIBRARIAN","School Librarian","School","School library and book-circulation operations."],
["SCHOOL_LAB_ASSISTANT","School Lab Assistant","School","School laboratory support and practical-session readiness."],
["SCHOOL_IT_SUPPORT","School IT Support","School","School user support, security and technical operations."],
["TRANSPORT_STAFF","Transport Staff","School","Assigned school transport operations."],
["HOSTEL_STAFF","Hostel Staff","School","Assigned hostel operations and attendance."],
["SECURITY_STAFF","Security Staff","School","School security operations with minimal record access."],
["PARENT_SCHOOL","Parent (School)","School","Digital representative for a linked school student."],
["APPLICANT","Applicant","External","Applies for admission using a one-time-code login (Phase 2)."]
];

function familyFor(code: string, level: RoleLevel): DashboardFamily {
  if (level === "Platform") return "platform";
  if (code.includes("STUDENT")) return "student";
  if (code.includes("PARENT")) return "family";
  if (code === "APPLICANT" || code.includes("ADMISSION")) return "admissions";
  if (code.includes("FINANCE") || code.includes("ACCOUNTANT") || code.includes("BILLING") || code.includes("PAYROLL")) return "finance";
  if (code.includes("HR_")) return "people";
  if (code.includes("TEACHER") || code.includes("PROFESSOR") || code.includes("LAB_ASSISTANT") || code.includes("RESEARCH_ASSISTANT")) return "teaching";
  if (code.includes("ACADEMIC") || code.includes("EXAM") || code.includes("DEPARTMENT") || code.includes("REGISTRAR") || code.includes("QUALITY") || code.includes("RESEARCH")) return "academic";
  if (code.includes("AUDIT") || code.includes("COMPLIANCE") || code.includes("LEGAL") || code.includes("DATA_PROTECTION") || code.includes("GOVERNING") || code.includes("ACCREDITATION")) return "governance";
  if (code.includes("PRINCIPAL") || code.includes("MANAGEMENT") || code.includes("CHANCELLOR") || code.includes("VICE_PRINCIPAL") || code.includes("COLLEGE_ADMIN") || code.includes("SCHOOL_ADMIN") || code.includes("UNIVERSITY_ADMIN")) return "leadership";
  if (code.includes("LIBRARY") || code.includes("LIBRARIAN") || code.includes("TRANSPORT") || code.includes("DRIVER") || code.includes("HOSTEL") || code.includes("SECURITY") || code.includes("HOUSEKEEPING") || code.includes("IT_") || code.includes("SYSTEM_OPERATOR") || code.includes("OFFICE_STAFF") || code.includes("RECORDS")) return "operations";
  return "operations";
}

export const roleDashboardCatalog: RoleProfile[] = rows.map(([code,name,level,purpose]) => ({ code,name,level,family:familyFor(code,level),purpose }));
export const roleDashboardByCode = (code?: string) => roleDashboardCatalog.find(role => role.code === code);

// Generic per-family fallback content, used when a role has no roleOverrides entry below.
export const familyCopy: Record<DashboardFamily, { title: string; focus: string; panels: [string,string,string][] }> = {
  platform: { title: "Platform operations", focus: "Service health, tenant operations and app-level work.", panels: [["Tenant portfolio","TENANTS & SERVICES","Tenant lifecycle, plan status and service health"],["Operational queue","NEEDS ATTENTION","Assigned support, release and platform tasks"],["Platform assurance","CONTROL & AUDIT","Security, backups, usage and audit evidence"]] },
  leadership: { title: "Institution leadership", focus: "Institution-wide performance, decision queues and accountable oversight.", panels: [["Institution pulse","PERFORMANCE","Academic, attendance, finance and people summaries in authorised scope"],["Approval desk","DECISIONS","Pending approvals, delegated items and due dates"],["Institution priorities","FOLLOW-THROUGH","Operational risks, notices and upcoming milestones"]] },
  academic: { title: "Academic administration", focus: "Academic delivery, examination readiness and department-level coordination.", panels: [["Academic pulse","DELIVERY","Programmes, subjects, timetable and academic progress"],["Examination desk","ASSESSMENT","Schedules, marks workflow and result publication stages"],["Department follow-up","ACADEMIC OPERATIONS","Faculty allocation, syllabus and unresolved academic items"]] },
  teaching: { title: "Teaching workspace", focus: "Assigned classes, teaching preparation, attendance and assessment work.", panels: [["My teaching","CLASSES & TIMETABLE","Assigned classes, subjects and next teaching sessions"],["Assessment queue","MARKS & ASSIGNMENTS","Draft marks, submissions, reviews and evaluation tasks"],["Learner follow-up","CLASS SUPPORT","Attendance exceptions, student leave and parent communication"]] },
  finance: { title: "Finance workspace", focus: "Collections, reconciliation, finance approvals and payroll tasks within scope.", panels: [["Finance position","COLLECTIONS & LEDGER","Receipts, dues, ledger and reconciliation summaries"],["Payment workbench","TRANSACTIONS","Exceptions, concessions, receipts and payment follow-up"],["Finance approvals","CONTROL QUEUE","Approval items and period controls assigned to this role"]] },
  people: { title: "People operations", focus: "Staff records, leave administration and workforce processes.", panels: [["Workforce pulse","STAFF & RECORDS","Staff records, documents and team status"],["Leave desk","LEAVE WORKFLOW","Applications, verification, balances and delegated approvals"],["People follow-up","HR OPERATIONS","Assigned HR tasks and upcoming workforce milestones"]] },
  operations: { title: "Operations workspace", focus: "Assigned operational services, service requests and day-to-day execution.", panels: [["Service overview","OPERATIONS","Assigned service areas, workload and operating status"],["Work queue","TASKS & REQUESTS","Open work, exceptions and requests assigned to this role"],["Daily coordination","SCHEDULE & FOLLOW-UP","Upcoming schedules, notices and operational hand-offs"]] },
  governance: { title: "Governance and assurance", focus: "Controlled review, compliance evidence and accountable decision-making.", panels: [["Assurance overview","CONTROL ENVIRONMENT","Assigned controls, evidence and compliance status"],["Review queue","PENDING REVIEW","Audit, privacy, legal and governance items in authorised scope"],["Evidence & history","TRACEABILITY","Decision history, findings and records available to this role"]] },
  student: { title: "Your learning space", focus: "A focused student experience for progress, daily learning and next steps.", panels: [["Your day","TIMETABLE","Classes, rooms and teachers"],["Next small steps","ASSIGNMENTS","Assignments, deadlines and study goals"],["From your campus","NOTICES & UPDATES","School announcements and useful updates"]] },
  family: { title: "Family workspace", focus: "A clear view of linked learner information and family actions.", panels: [["Learner overview","PROGRESS","Attendance, published results and learning updates"],["Family actions","FEES & LEAVE","Fee information, receipts and leave requests"],["School connection","MESSAGES & NOTICES","Teacher messages, school notices and upcoming events"]] },
  admissions: { title: "Admissions workspace", focus: "Application progress, required information and next steps.", panels: [["Application journey","STATUS","Application progress and decision updates"],["Documents & details","REQUIREMENTS","Required documents and profile completion"],["Next steps","ADMISSIONS TASKS","Submission actions and institution communications"]] }
};

export const familyMetrics: Record<DashboardFamily,string[]> = {
  platform:["Active tenants","Open escalations","Release readiness"],
  leadership:["Institution overview","Pending approvals","Priority follow-ups"],
  academic:["Academic coverage","Exam milestones","Department actions"],
  teaching:["Assigned classes","Assessment tasks","Learner follow-ups"],
  finance:["Collection position","Reconciliation items","Approval queue"],
  people:["Staff records","Leave requests","HR follow-ups"],
  operations:["Service workload","Open requests","Today's schedule"],
  governance:["Controls in scope","Reviews due","Open findings"],
  student:["Today’s timetable","Homework due","Attendance","Published results","Fees due","Class notices"],
  family:["Your children","Fees due","Attendance","Published results","Class notices"],
  admissions:["Application stage","Documents outstanding","Next required step"]
};

export type RoleContent = { title: string; focus: string; metrics: string[]; panels: [string,string,string][] };
export const roleOverrides: Partial<Record<string,RoleContent>> = {
  PRODUCT_OWNER: { title:"Product portfolio oversight",focus:"Product direction, tenant lifecycle, plans, platform usage and controlled releases.",metrics:["Tenant portfolio","Plan and billing controls","Platform decisions"],panels:[["Tenant portfolio","TENANT LIFECYCLE","Tenant creation, activation, suspension and configuration gates"],["Product controls","PLANS & FEATURES","Plans, discounts, feature controls and product decisions"],["Platform assurance","RELEASES & AUDIT","Release readiness, platform usage and platform audit evidence"]] },
  PLATFORM_ADMIN: { title:"Platform operations",focus:"Day-to-day platform operations within the Product Owner’s approval boundaries.",metrics:["Active tenants","Operational work queue","Service readiness"],panels:[["Tenant operations","TENANTS & SERVICES","Tenant lifecycle status and setup gates"],["Support and release queue","OPERATIONS","Assigned escalations, release tasks and service follow-up"],["Platform health","AUDIT & BACKUPS","Usage, backup status and platform audit events"]] },
  BILLING_MANAGER: { title:"Subscription billing",focus:"Platform subscription invoices, billing follow-up and overdue account status.",metrics:["Invoices to issue","Overdue accounts","Billing exceptions"],panels:[["Invoice register","BILLING","Subscription invoices and invoice status"],["Overdue follow-up","COLLECTIONS","Accounts requiring billing follow-up"],["Billing controls","PLANS & DISCOUNTS","Plan changes and discounts within your authority"]] },
  SUPPORT_MANAGER: { title:"Support operations",focus:"Support tickets, escalations and approved support-access requests.",metrics:["Open tickets","Escalations","Access requests"],panels:[["Support queue","TICKETS","Tickets awaiting triage, response or escalation"],["Escalation desk","FOLLOW-UP","Cases requiring support manager attention"],["Support access","CONTROLLED ACCESS","Time-limited, read-only support access requests and status"]] },
  RELEASE_MANAGER: { title:"Release control",focus:"Release planning, deployment status and rollback readiness.",metrics:["Release status","Pending release tasks","Rollback readiness"],panels:[["Release pipeline","DEPLOYMENTS","Planned and active platform releases"],["Release checklist","PRE-FLIGHT","Validation gates and release tasks"],["Change history","ROLLBACK & AUDIT","Release history and rollback records"]] },
  DATA_PROTECTION_OFFICER: { title:"Data protection approvals",focus:"Review and decide privacy-sensitive tenant export, deletion and retention requests.",metrics:["Requests awaiting review","Retention changes","Privacy decisions"],panels:[["Privacy approval queue","APPROVALS","Tenant export, deletion and retention requests assigned to you"],["Data protection controls","RETENTION","Retention changes and supporting evidence"],["Decision history","AUDIT TRAIL","Recorded approvals, rejections and remarks"]] },
  MANAGEMENT: { title:"Owner and trust oversight",focus:"Owner-level institution oversight and final decisions assigned to Management.",metrics:["Institution performance","Approvals assigned","Priority risks"],panels:[["Institution overview","OVERSIGHT","Institution-level academic, attendance and finance summaries"],["Final approval desk","DECISIONS","Only approval items assigned to Management"],["Institution priorities","RISK & FOLLOW-THROUGH","Risk summaries, governance items and key milestones"]] },
  DATA_PROTECTION_CONTACT: { title:"Personal-data request desk",focus:"Handle personal-data requests within the tenant and its approved scope.",metrics:["Open data requests","Requests due","Completed requests"],panels:[["Request register","DATA RIGHTS","Requests raised by people within the tenant"],["Verification and handling","PROCESS","Identity checks, response preparation and completion status"],["Request history","AUDIT","Actions and decisions recorded for each request"]] },
  GOVERNING_BODY_APPROVER: { title:"Restricted leave approvals",focus:"This role sees only the specified senior-role leave requests when no Management holder exists.",metrics:["Leave requests waiting"],panels:[["Pending senior-role leave","APPROVE OR REJECT","Only the Principal’s, Vice-Chancellor’s or dedicated Data Protection Contact’s own leave where the rules assign it to this role"],["Decision requirements","REMARKS & AUDIT","Reject with a remark; no self-approval and no access to other institution data"],["Decision history","AUDIT TRAIL","Recorded decisions within this restricted approval scope"]] },
  VICE_CHANCELLOR: { title:"University leadership",focus:"University-wide oversight across institutions, with the approvals assigned to the Vice-Chancellor.",metrics:["Institutions in scope","Approvals assigned","University priorities"],panels:[["Institution portfolio","UNIVERSITY OVERSIGHT","Institution activation, blocking and high-level institution status"],["Vice-Chancellor decisions","APPROVALS","Policy and institution decisions assigned to this role"],["University performance","ACADEMIC & OPERATIONS","University-level summaries and priority follow-up"]] },
  REGISTRAR: { title:"Academic and university administration",focus:"University administration, programme rules, examination governance and statutory approvals.",metrics:["Academic structures","Exam governance tasks","Approvals assigned"],panels:[["Academic governance","PROGRAMMES & RULES","Programme structures, grading and academic rules"],["Examination governance","EXAMINATION RULES","Exam rules and examination process oversight"],["Registrar approvals","LEAVE & COMPLIANCE","University staff leave, compliance reports and statutory returns assigned to the Registrar"]] },
  FINANCE_DIRECTOR: { title:"University finance leadership",focus:"University finance policy, fee exceptions and payroll-total approval.",metrics:["Finance position","Fee exceptions","Payroll totals to approve"],panels:[["Finance overview","LEDGER & COLLECTIONS","University-level ledger and financial summaries"],["Fee policy and exceptions","POLICY & APPROVALS","Fee policy changes and fee exceptions assigned to this role"],["Payroll control","TOTALS ONLY","University payroll totals and approval status; no individual salary detail"]] },
  CONTROLLER_OF_EXAMINATIONS: { title:"Examination control",focus:"University examination schedules, marks workflow, result publishing and graduation confirmation.",metrics:["Exam schedules","Marks workflow","Results to publish"],panels:[["Examination calendar","SCHEDULES","University examination schedules and supplementary examinations"],["Marks and results","ASSESSMENT CONTROL","Marks workflow, approved results and publication status"],["Examination records","GRADUATION & REPORTS","Graduation confirmations and examination reporting"]] },
  UNIVERSITY_ADMIN: { title:"University administration",focus:"Configure institutions, users, academic calendar, policies and university services.",metrics:["Institutions","User and role work","Setup milestones"],panels:[["Institution setup","INSTITUTIONS","Draft institution setup, activation requests and configuration readiness"],["Users and roles","IDENTITY & ACCESS","User profiles, role assignment and role roll-down visibility"],["University configuration","CALENDAR & POLICIES","Academic calendar, policies, notices and university settings"]] },
  PRINCIPAL_COLLEGE: { title:"College leadership",focus:"College-wide performance, final approvals and operational priorities.",metrics:["Attendance today","Approvals assigned","Results awaiting publication"],panels:[["Approval desk","LEAVE, MARKS & FEES","Requests requiring the Principal’s decision, oldest first"],["Academic pulse","ATTENDANCE & RESULTS","Attendance registers, approved marks and result publishing readiness"],["College oversight","FINANCE & OPERATIONS","Fee position, notices, staff and institutional priorities"]] },
  SCHOOL_PRINCIPAL: { title:"School leadership",focus:"School-wide attendance, student outcomes, notices and final approval responsibilities.",metrics:["Attendance today","Approvals assigned","Results to publish"],panels:[["Approval desk","LEAVE, CORRECTIONS & RESULTS","Student/staff leave, attendance corrections, marks and other assigned approvals"],["Attendance this week","SCHOOL PERFORMANCE","Register completion and attendance trend in school scope"],["School oversight","FEES & NOTICES","Fee overview, campus notices and operational priorities"]] },
  VICE_PRINCIPAL_COLLEGE: { title:"College leadership support",focus:"Delegated decisions, setup coordination and internal examination scheduling.",metrics:["Delegated approvals","Setup tasks","Academic follow-up"],panels:[["Delegated approvals","DECISIONS","Only approvals delegated to this role"],["Institution setup","ACADEMIC OPERATIONS","Calendar, timetable and operational setup tasks in scope"],["Academic follow-up","EXAMS & ATTENDANCE","Internal examination schedules and attendance items assigned to this role"]] },
  VICE_PRINCIPAL_SCHOOL: { title:"School leadership support",focus:"Delegated approvals, attendance corrections and school coordination.",metrics:["Attendance corrections","Delegated approvals","School follow-up"],panels:[["Attendance correction desk","ATTENDANCE","Correction requests and related approval steps"],["Delegated approvals","DECISIONS","Requests delegated by the School Principal"],["School coordination","ACADEMIC OPERATIONS","Timetable, syllabus and school follow-up"]] },
  COLLEGE_ADMIN: { title:"College administration",focus:"Institution configuration, users, students, academic setup and operational services.",metrics:["User and role tasks","Academic setup","Institution requests"],panels:[["Users and roles","IDENTITY & ACCESS","User lifecycle, standard-role templates and custom role governance"],["Academic setup","STRUCTURE & CALENDAR","Departments, calendar, timetable and academic configuration"],["Institution operations","RECORDS & SERVICES","Student records, imports, notices and enabled institution modules"]] },
  SCHOOL_ADMIN: { title:"School administration",focus:"School configuration, users, academic setup and approved result publication.",metrics:["User and role tasks","Academic setup","Institution operations"],panels:[["Users and roles","IDENTITY & ACCESS","User lifecycle, guardian links and role assignment"],["Academic setup","CLASSES & TIMETABLE","Calendar, classes, grading, timetable and attendance rules"],["School operations","RESULTS & RECORDS","Approved result publication, student records and enabled services"]] },
  HEAD_OF_DEPARTMENT: { title:"Department leadership",focus:"Department teaching capacity, timetable, attendance correction and marks review.",metrics:["Faculty and subjects","Attendance follow-up","Marks awaiting review"],panels:[["Department structure","FACULTY & SUBJECTS","Faculty, subject allocation, mentors and timetable"],["Academic quality","ATTENDANCE & MARKS","Attendance corrections, marks approval and exam follow-up"],["Department priorities","STUDENT & RESEARCH","Student leave, department notices, syllabus and research records"]] },
  PROFESSOR: { title:"Teaching and academic work",focus:"Assigned teaching, attendance, marks, assignments and mentor responsibilities.",metrics:["Teaching sessions","Assessment tasks","Mentor follow-up"],panels:[["My teaching","TIMETABLE & CLASSES","Assigned classes, subjects, rooms and teaching sessions"],["Assessment workspace","MARKS & ASSIGNMENTS","Draft marks, submissions, evaluations and study materials"],["Learner support","ATTENDANCE & LEAVE","Attendance, assigned student follow-up and mentor leave requests"]] },
  ASSOCIATE_PROFESSOR: { title:"Teaching and academic work",focus:"Assigned teaching, attendance, marks, assignments and mentor responsibilities.",metrics:["Teaching sessions","Assessment tasks","Mentor follow-up"],panels:[["My teaching","TIMETABLE & CLASSES","Assigned classes, subjects, rooms and teaching sessions"],["Assessment workspace","MARKS & ASSIGNMENTS","Draft marks, submissions, evaluations and study materials"],["Learner support","ATTENDANCE & LEAVE","Attendance, assigned student follow-up and mentor leave requests"]] },
  ASSISTANT_PROFESSOR: { title:"Teaching and academic work",focus:"Assigned teaching, attendance, marks, assignments and mentor responsibilities.",metrics:["Teaching sessions","Assessment tasks","Mentor follow-up"],panels:[["My teaching","TIMETABLE & CLASSES","Assigned classes, subjects, rooms and teaching sessions"],["Assessment workspace","MARKS & ASSIGNMENTS","Draft marks, submissions, evaluations and study materials"],["Learner support","ATTENDANCE & LEAVE","Attendance, assigned student follow-up and mentor leave requests"]] },
  CLASS_TEACHER: { title:"Class teacher workspace",focus:"Your class, attendance registers, marks review, student leave and parent communication.",metrics:["Class sessions","Registers to complete","Student follow-up"],panels:[["My class today","TIMETABLE & ATTENDANCE","Assigned class timetable and attendance register"],["Class work queue","MARKS & LEAVE","Marks review, student leave requests and class follow-up"],["Parent and student connection","COMMUNICATION","Class notices, parent messages and student support"]] },
  SUBJECT_TEACHER: { title:"Subject teaching workspace",focus:"Subject timetable, attendance, marks entry and homework for assigned classes.",metrics:["Subject sessions","Marks to submit","Homework follow-up"],panels:[["My subject timetable","CLASSES","Assigned subject sessions and class groups"],["Assessment workspace","MARKS & HOMEWORK","Marks entry, draft changes and homework status"],["Class follow-up","ATTENDANCE & COMMUNICATION","Attendance, class broadcast and student support"]] },
  COLLEGE_ACCOUNTANT: { title:"College finance operations",focus:"Fee structures, collections, receipts, concessions and finance reports.",metrics:["Collection position","Payments to verify","Overdue installments"],panels:[["Payments to verify","PAYMENT CONTROL","Initiated payments awaiting verification; no receipt before verification"],["Overdue installments","FEE REGISTER","Past-due unpaid installments and follow-up"],["Finance overview","COLLECTIONS & PERIODS","Collections by fee head, ledger and financial period controls"]] },
  SCHOOL_ACCOUNTANT: { title:"School finance operations",focus:"School fees, receipts, finance reports and Phase 2 payroll.",metrics:["Collection position","Payments to verify","Overdue installments"],panels:[["Payments to verify","PAYMENT CONTROL","Initiated payments awaiting verification; no receipt before verification"],["Overdue installments","FEE REGISTER","Past-due unpaid installments and follow-up"],["Finance overview","COLLECTIONS & PERIODS","Collections by fee head, ledger and financial period controls"]] },
  UNIVERSITY_ACCOUNTANT: { title:"University accounts",focus:"University fee policy data, ledger, reconciliation and Phase 2 payroll.",metrics:["Fee policy data","Reconciliation","Payroll tasks"],panels:[["Fee policy data","UNIVERSITY FINANCE","Enter and maintain university-level fee policy data"],["Ledger and periods","RECONCILIATION","Ledger, period locks and reconciliation tasks"],["Payroll","PHASE 2","Payroll generation and payslip release when enabled"]] },
  UNIVERSITY_HR_MANAGER: { title:"University people operations",focus:"University staff records, documents and leave verification.",metrics:["Staff records","Leave to verify","Document follow-up"],panels:[["Staff register","PEOPLE & RECORDS","University staff records and authorised profile information"],["Leave verification","LEAVE WORKFLOW","Staff leave applications requiring HR verification"],["People follow-up","DOCUMENTS","Staff documents, HR tasks and reports"]] },
  HR_MANAGER: { title:"Institution HR operations",focus:"Staff records, staff leave and enabled workforce processes.",metrics:["Staff records","Leave to verify","HR follow-up"],panels:[["Staff register","PEOPLE & RECORDS","Staff records and documents in your institution scope"],["Leave desk","LEAVE WORKFLOW","Staff leave verification, balances and assigned decisions"],["HR operations","WORKFORCE","Assigned staff and workforce tasks; staff attendance remains a later-phase item where specified"]] },
  HR_EXECUTIVE: { title:"HR administration",focus:"Staff records, leave administration and assigned HR follow-up.",metrics:["Staff records","Leave tasks","HR follow-up"],panels:[["Staff records","PEOPLE","Maintain staff information within your permissions"],["Leave administration","LEAVE","Leave applications and balances assigned to this role"],["HR follow-up","TASKS","Document and record follow-up within institution scope"]] },
  AUDIT_OFFICER: { title:"Audit review",focus:"Review audit logs, findings and control evidence in the assigned institution scope.",metrics:["Audit events","Open findings","Reviews due"],panels:[["Audit log","RECORDED EVENTS","Review recorded actions and access outcomes"],["Findings register","AUDIT FINDINGS","Findings and review status within scope"],["Evidence trail","TRACEABILITY","Records and decision history available to this role"]] },
  COMPLIANCE_OFFICER: { title:"Compliance operations",focus:"Prepare compliance reports and statutory returns for the authorised approver.",metrics:["Compliance items","Returns in preparation","Approvals pending"],panels:[["Compliance register","CONTROL ITEMS","Assigned compliance requirements and due dates"],["Reports and returns","PREPARATION","Prepare compliance reports and statutory returns"],["Approval hand-off","REGISTRAR / PRINCIPAL","Track the approval stage without approving your own prepared report"]] },
  ACCREDITATION_COORDINATOR_UNIVERSITY: { title:"University accreditation evidence",focus:"Upload accreditation documents and map evidence; this role does not approve evidence items.",metrics:["Evidence items","Documents to upload","Mappings to complete"],panels:[["Evidence register","ACCREDITATION","Evidence items available within university scope"],["Document uploads","EVIDENCE","Upload and organise accreditation documentation"],["Evidence mapping","TRACEABILITY","Map evidence to standards and requirements; approval remains with the authorised role"]] },
  ACCREDITATION_COORDINATOR_COLLEGE: { title:"College accreditation evidence",focus:"Prepare college accreditation items and evidence for authorised review.",metrics:["Evidence items","Documents to upload","Mappings to complete"],panels:[["Evidence register","ACCREDITATION","College evidence items and assigned standards"],["Document uploads","EVIDENCE","Prepare and organise college accreditation documentation"],["Evidence mapping","TRACEABILITY","Map evidence to standards; approval remains with the authorised role"]] },
  STUDENT_SCHOOL: { title:"Your school day",focus:"A simple view of your Class and Section timetable, homework, attendance and published results.",metrics:["Today’s timetable","Homework due","Attendance","Published results","Fees due","Class notices"],panels:[["Today’s learning","TIMETABLE & HOMEWORK","Published Class and Section periods, with homework due today"],["My progress","ATTENDANCE & RESULTS","Your attendance and results only after they are published"],["Class updates","NOTICES","Published notices for your Class and Section"]] },
  STUDENT_COLLEGE: { title:"Your college day",focus:"A simple view of your Program and Semester timetable, coursework, attendance and published results.",metrics:["Today’s timetable","Homework due","Attendance","Published results","Fees due","Class notices"],panels:[["Today’s learning","TIMETABLE & COURSEWORK","Published Program and Semester periods, with coursework due today"],["My progress","ATTENDANCE & RESULTS","Your attendance and results only after they are published"],["College updates","NOTICES","Published notices for your class group"]] },
  PARENT_SCHOOL: { title:"Your children today",focus:"Choose a linked child to see the school information shared with your guardian account.",metrics:["Linked children","Fees due","Attendance","Published results","Class notices"],panels:[["Children","VERIFIED GUARDIAN LINKS","Only active child links verified by the institution are shown"],["School progress","ATTENDANCE & RESULTS","Each child’s attendance and published results"],["School connection","FEES & NOTICES","Fee information and notices for each child’s Class and Section"]] },
  PARENT_COLLEGE: { title:"Your children today",focus:"Choose a linked child to see the college information shared with your guardian account.",metrics:["Linked children","Fees due","Attendance","Published results","Class notices"],panels:[["Children","VERIFIED GUARDIAN LINKS","Only active child links verified by the institution are shown"],["College progress","ATTENDANCE & RESULTS","Each child’s attendance and published results"],["College connection","FEES & NOTICES","Fee information and notices for each child’s Program and Semester"]] },
  APPLICANT: { title:"Application journey",focus:"Submit an application and track the required information and next steps (Phase 2).",metrics:["Application stage","Documents outstanding","Next required step"],panels:[["Application status","ADMISSIONS","Your submitted application and its current stage"],["Documents and details","REQUIREMENTS","Required profile information and supporting documents"],["Next steps","APPLICANT ACTIONS","Submission actions and communications when the admissions module is enabled"]] }
};

export type QuickAction = { label: string; href: string; description: string };

export const familyQuickActions: Record<DashboardFamily, QuickAction[]> = {
  platform: [
    { label: "Tenants", href: "/platform/tenants", description: "Tenant lifecycle and configuration" },
    { label: "Platform users", href: "/platform/users", description: "Platform team and roles" },
    { label: "Audit log", href: "/platform/audit", description: "app-level activity log" },
  ],
  leadership: [
    { label: "Institutions", href: "/admin/institutions", description: "Institution management" },
    { label: "Users & roles", href: "/admin/users", description: "People and access" },
    { label: "Staff directory", href: "/admin/staff", description: "Staff records and profiles" },
  ],
  academic: [
    { label: "Academic setup", href: "/admin/setup/structure", description: "Departments and programmes" },
    { label: "Staff directory", href: "/admin/staff", description: "Faculty and staff records" },
    { label: "Roles", href: "/admin/roles", description: "Role and permission management" },
  ],
  teaching: [
    { label: "Staff directory", href: "/admin/staff", description: "Faculty directory" },
    { label: "Self-service", href: "/self-service", description: "Leave balances and campus notices" },
    { label: "Profile", href: "/profile", description: "Your account settings" },
  ],
  finance: [
    { label: "Collect fees", href: "/finance/collect", description: "Record a cash or cheque payment and print the receipt" },
    { label: "Fee invoices", href: "/finance/invoices", description: "See each student's instalments, dues and what is paid" },
    { label: "Fee structures", href: "/finance/structures", description: "Set up fees and instalments" },
    { label: "Self-service", href: "/self-service", description: "Leave and campus notices" },
  ],
  people: [
    { label: "Staff directory", href: "/admin/staff", description: "All staff records" },
    { label: "Users & roles", href: "/admin/users", description: "User lifecycle and access" },
    { label: "Self-service", href: "/self-service", description: "Leave requests and notices" },
  ],
  operations: [
    { label: "Self-service", href: "/self-service", description: "Leave balances and notices" },
    { label: "Staff directory", href: "/admin/staff", description: "Staff records" },
    { label: "Profile", href: "/profile", description: "Your account and settings" },
  ],
  governance: [
    { label: "Users & roles", href: "/admin/users", description: "Access and identity records" },
    { label: "Institutions", href: "/admin/institutions", description: "Institution management" },
    { label: "Roles", href: "/admin/roles", description: "Role and permission management" },
  ],
  student: [
    { label: "Self-service portal", href: "/self-service", description: "Campus notices and leave" },
    { label: "Profile", href: "/profile", description: "Your account settings" },
  ],
  family: [
    { label: "Self-service portal", href: "/self-service", description: "Notices and leave requests" },
    { label: "Profile", href: "/profile", description: "Account settings" },
  ],
  admissions: [
    { label: "Self-service portal", href: "/self-service", description: "Notices and information" },
    { label: "Profile", href: "/profile", description: "Your account settings" },
  ],
};

// Senior oversight/compliance/portfolio roles - a decorative hero banner doesn't fit a pure
// review or single-narrow-queue screen the way it fits a role with real daily work. A plain
// greeting still applies to these roles; only the hero art/banner is skipped. (14 of 71 -
// clearly the minority; every other role gets both greeting and hero.) Shared by the
// /role-previews catalogue and the real signed-in dashboard (DashboardPage.tsx), so both
// surfaces make the same call for the same role.
export const NO_HERO_ROLES = new Set([
  "PRODUCT_OWNER", "DATA_PROTECTION_OFFICER", "MANAGEMENT", "DATA_PROTECTION_CONTACT",
  "GOVERNING_BODY_APPROVER", "VICE_CHANCELLOR", "REGISTRAR", "FINANCE_DIRECTOR",
  "UNIVERSITY_ADMIN", "AUDIT_OFFICER", "COMPLIANCE_OFFICER", "LEGAL_OFFICER",
  "QUALITY_ASSURANCE_OFFICER", "COLLEGE_AUDIT_OFFICER",
]);
