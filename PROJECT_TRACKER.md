# EDU 360 Project Tracker

**This is the only tracker.** Progress, features, open work, bugs, retests, decisions and go-live items are all here.
**Last updated:** 2027-01-02 | **Branch:** `manoj_feature`, batch 4 included

It replaces these files, removed on 2026-12-29. Their full text is in git at commit `da2daa26d`:
`PHASE1_PROGRESS_CHECKLIST.md`, `TODO_CHECKLIST.md`, and in `docs/`: `OPEN_ITEMS_AND_DECISIONS.md`,
`TEST_HANDOFF.md`, `FRONTEND_AUDIT_TRACKER.md`, `FRONTEND_AUDIT_SPRINT3.md`,
`LIVE_API_VERIFICATION_REPORT.md`, `user-manual/platform/PROBLEMS.md`, and
`PROBLEMS.md`, `TEST_LOG.md`, `COVERAGE.md`, `UX_REPORT.md` in `user-manual/school/`.

**How to use it**
1. Every new request goes in section 3 the day it arrives.
2. When it is built and tested, move it to section 4 (waiting for a live check).
3. When the tester or user confirms it, move it to section 5.
4. Update section 1 (numbers and "What is left for 100%") and section 2 together, only after checking the code. Only the Product Owner can accept a feature.

**Contents:** 1 Progress | 2 Features by phase (1, 2, 3) | 3 Open work | 4 Built, needs a live check | 5 Done |
6 Decisions needed | 7 Decisions made (link) | 8 Go-live | 9 Testing | 10 Audit findings | 11 Reference

---

## 1. Progress

Checked feature by feature in the code on 2026-12-29, and updated on 2027-01-01. A feature counts as **built** only when both the
server part and the screen exist. Partly built counts as half.

| Phase | Features | Built | Partly | Not built | Score | **Ready** | Server only |
|---|---:|---:|---:|---:|---:|---:|---:|
| Phase 1: main school and college system | 238 | 187 | 17 | 34 | 195.5 | **82%** | 82% |
| Phase 2: payroll, library, admissions, placement | 32 | 12 | 10 | 10 | 17 | **53%** | 55% |
| Phase 3: transport, hostel, alumni, research, API and integrations | 12 | 0 | 3 | 9 | 1.5 | **12%** | 12% |
| **All 3 phases** | **282** | **199** | **30** | **53** | **214** | **76%** | **76%** |

There is no Phase 4. The feature list is `ref.action_catalog` in `sql/`.

**What this number does not say**
- It comes from reading the code. The features were not clicked through on a live system for this count.
- Built does not mean free of bugs. See section 3.2 and section 10.
- **Accepted by the Product Owner: 0.** No sign-off is recorded.
- Readiness to go live has no percentage. It depends on section 8, most of which is open.
- The first count on 29 December said 78% for Phase 1 and 74% overall. It looked at the server only and was too generous.

### By module

| Phase | Module | Features | Built | Partly | Not built | Ready |
|---|---|---:|---:|---:|---:|---:|
| 1 | Community and events | 8 | 8 | 0 | 0 | 100% |
| 1 | Sign-in and account | 7 | 7 | 0 | 0 | 100% |
| 1 | Staff records | 3 | 3 | 0 | 0 | 100% |
| 1 | Users and roles | 18 | 18 | 0 | 0 | 100% |
| 1 | Institution setup | 22 | 22 | 0 | 0 | 100% |
| 1 | Assignments and homework | 9 | 9 | 0 | 0 | 100% |
| 1 | Platform | 21 | 20 | 1 | 0 | 98% |
| 1 | Timetable | 5 | 4 | 1 | 0 | 90% |
| 1 | Complaints | 4 | 3 | 1 | 0 | 88% |
| 1 | Leave | 17 | 17 | 0 | 0 | 100% |
| 1 | Attendance | 10 | 10 | 0 | 0 | 100% |
| 1 | Results | 5 | 5 | 0 | 0 | 100% |
| 1 | Student notes | 5 | 4 | 0 | 1 | 80% |
| 1 | Data and records | 9 | 5 | 3 | 1 | 72% |
| 1 | Exams | 20 | 17 | 0 | 3 | 85% |
| 1 | Communication | 13 | 5 | 4 | 4 | 54% |
| 1 | Governance and data protection | 16 | 7 | 3 | 6 | 53% |
| 1 | Reports and dashboards | 6 | 1 | 4 | 1 | 50% |
| 1 | Fees | 31 | 18 | 0 | 13 | 58% |
| 1 | Risk monitoring | 4 | 4 | 0 | 0 | 100% |
| 1 | Policies and documents | 5 | 0 | 0 | 5 | 0% |
| 2 | Admissions | 7 | 5 | 1 | 1 | 79% |
| 2 | Payroll | 8 | 4 | 3 | 1 | 69% |
| 2 | Library | 10 | 3 | 5 | 2 | 55% |
| 2 | Placement | 7 | 0 | 1 | 6 | 7% |
| 3 | Transport | 3 | 0 | 2 | 1 | 33% |
| 3 | Alumni | 2 | 0 | 1 | 1 | 25% |
| 3 | API and integrations | 1 | 0 | 0 | 1 | 0% |
| 3 | Hostel | 3 | 0 | 0 | 3 | 0% |
| 3 | Research | 3 | 0 | 0 | 3 | 0% |

### What is left for 100%

**100% built** means every feature below works on the server and on a screen. **100% ready** also needs steps 2 to 7.

1. **Finish the features: 83 left** (53 to build from the start, 30 to finish). Listed below. The reason for each one is in section 2.
2. **Fix the bugs:** section 3.2 first, then 3.3, 3.5 and the audit findings in section 10.
3. **Check on a live system and retest:** section 4.
4. **Run the remaining tests:** section 9.
5. **Take the open decisions:** section 6. Some features and the go-live wait for these.
6. **Complete the production setup:** section 8.
7. **Product Owner accepts each feature.** Accepted today: 0 of 282.

**Phase 1: 51 left** (34 to build, 17 to finish)

- [ ] **Platform** (1). Finish: Upload, test, deploy and roll back releases.
- [ ] **Complaints** (1). Finish: Review escalated complaints.
- [ ] **Student notes** (1). Build: Turn parents' view of health notes on or off.
- [ ] **Data and records** (4). Build: Correct many records at once. Finish: Import students, staff, parents, fee dues or past results from templates; See own student record; Request a certificate, TC or record correction.
- [ ] **Exams** (3). Build: Download a hall ticket; Track backlogs and run supplementary exam registration; See own backlogs and register for supplementary exams.
- [ ] **Communication** (8). Build: Handle messages sent to the office; Tick which optional notifications the institution sends; Set up SMS sender ID and templates (DLT), email and meeting tools; See SMS, email and meeting-tool settings and status (read-only). Finish: Publish a university notice; Send an emergency notice; Send a one-way broadcast to a class; See failed SMS / email and wrong numbers.
- [ ] **Governance and data protection** (9). Build: Record audit findings; Prepare compliance reports and statutory returns (AISHE, UDISE+ and the like); Upload accreditation documents and map evidence; Approve or reject items in own governance area; Ask for own personal data, a correction or deletion; Handle personal-data requests. Finish: See audit logs; Export audit logs; Record a parent's consent with its date.
- [ ] **Reports and dashboards** (5). Build: Export UDISE+, AISHE and affiliating-university files. Finish: See fixed reports with filters; See the buyer dashboard (fees, attendance, results); Export ID card data (photo + details); See every tenant area read-only (oversight).
- [ ] **Timetable** (1). Finish: Mark a period as online (meeting created automatically). Everything is built except the link to a real meeting app, which needs an account (UD-45).
- [ ] **Fees** (13). Build: Enter fee policy data for the Finance Director; Ask for an out-of-range fee; First approval of a fee exception; Principal approval of a fee exception; Mark an online payment as paid by hand; Ask to cancel a wrong receipt; Approve a receipt cancellation; Lock a financial month; Ask to unlock a locked month; Approve unlocking a month; Send a manual fee reminder; See whether a student has dues (yes / no only); Export the ledger as a Tally-format file.
- [ ] **Policies and documents** (5). Build: Draft a university policy; Publish a policy; Read and accept a policy; Upload department documents; Approve or reject a university policy.

**Phase 2: 20 left** (10 to build, 10 to finish)

- [ ] **Admissions** (2). Build: See application-fee collection. Finish: Apply for admission and pay the application fee.
- [ ] **Payroll** (4). Build: See payroll totals for reconciliation. Finish: Verify generated payroll; Release payslips; Approve the payroll maker's own salary change.
- [ ] **Library** (7). Build: Issue library cards; See issued books and fines. Finish: Set issue limits and fines per role; Add and update books and digital records; print barcode labels; Handle reservations; Mark books damaged or lost; Search and reserve books.
- [ ] **Placement** (7). Build: Manage companies, job posts, eligibility, shortlists, interviews, offers and Placed status; Keep a placement profile with resume; Apply for a job; Accept or decline an offer; See job posts and the child's applications and offers; See placement reports. Finish: Create the Placement Officer account.

**Phase 3: 12 left** (9 to build, 3 to finish)

- [ ] **Transport** (3). Build: See route, driver contact and pickup point. Finish: Manage routes, vehicles, drivers and pickup points; See own route and student list.
- [ ] **Alumni** (2). Build: Manage alumni records and communications. Finish: Confirm graduation (creates the alumni record).
- [ ] **API and integrations** (1). Build: Manage the tenant's API keys and webhooks.
- [ ] **Hostel** (3). Build: Manage blocks, rooms, allocation and vacancies; Mark hostel attendance; See own or own child's room, hostel attendance and mess fees.
- [ ] **Research** (3). Build: Add research records and publications; Verify research records; Approve research and grant records.

### Test results

| Check | Date | Result |
|---|---|---|
| Backend unit tests, before the fixes | 29 Dec | **Passed.** 2,694 tests, 0 failed, 3 skipped |
| Backend unit tests, after the fixes | 29 Dec | 2,708 tests, **1 failed**, 3 skipped. The failure is the ID card speed test (64 seconds, limit 60). The code without the fixes also fails it on this computer (60.7 seconds) |
| Frontend type check and lint | 29 Dec, today's code | **Passed** |
| Frontend tests, after the fixes | 29 Dec | **Passed.** 1,792 tests, 0 failed |
| Fee and library fixes: backend unit tests | 29 Dec | **Passed.** 2,727 tests, 0 failed, 3 skipped. The ID card speed test passed this time |
| Fee and library fixes: frontend tests, type check, lint, build | 29 Dec | **Passed.** 1,794 tests, 0 failed |
| Database bundle (`sql/run_all.sh`) with SQL 169 and 171 | 29 Dec | **Passed.** 212 checks, on a throwaway Postgres 16 |
| Staff approvals on a real database (`StaffApprovalDecisionIT`) | 29 Dec | **Passed.** 3 of 3. The same test fails on the old code |
| Fee ledger test on a real database (`FeeLedgerIT`) | 29 Dec | **Passed.** 7 of 7, with the app's own database user |
| Batch 1 (learning), joined with the fee and library fixes: backend unit tests | 29 Dec | **Passed.** 2,747 tests, 0 failed, 3 skipped |
| Batch 1: frontend tests, type check, lint, build | 29 Dec | **Passed.** 1,857 tests, 0 failed |
| Batch 1: learning test on a real database (`LearningFeaturesIT`) | 29 Dec | **Passed.** 15 of 15 |
| Batch 1: database bundle with SQL 169, 170 and 171 | 29 Dec | **Passed.** 212 checks, and all three can be rolled back |
| Batch 2 (exams): backend unit tests | 29 Dec | **Passed.** 2,781 tests, 0 failed, 3 skipped |
| Batch 2: frontend tests, type check, lint, build | 29 Dec | **Passed.** 1,884 tests, 0 failed |
| Batch 2: real database tests (exams 8, college marks 6, results 4, learning 15, fees 7, staff approvals 3) | 29 Dec | **Passed.** 43 of 43 |
| Batch 2: database bundle with SQL 172 | 29 Dec | **Passed.** 212 checks, and 170, 171 and 172 can be rolled back |
| Batch 2: new screens looked at in a browser with sample data (laptop, phone, light, dark) | 29 Dec | 9 layout faults found and fixed. Not tried with a real login |
| Exam decisions (NB-15 to NB-18, university publish): backend unit tests | 30 Dec | **Passed.** 2,799 tests, 0 failed, 3 skipped |
| Exam decisions: frontend tests, type check, lint, build | 30 Dec | **Passed.** 1,901 tests, 0 failed. A first run on a busy computer did not start 4 test files and failed 1 test; the second run was clean |
| Exam decisions: real database tests | 30 Dec | **Passed.** 53 of 53 |
| Exam decisions: database bundle with SQL 173 | 30 Dec | **Passed.** 213 checks, and 173 can be rolled back |
| Exam decisions: changed screens looked at in a browser with sample data | 30 Dec | Hall tickets page: spacing, date style and wording fixed. Not tried with a real login |
| Batch 3 (leave, attendance, online periods, risk): backend unit tests | 30 Dec | 2,814 tests: all passed except the ID card speed test (PERF-1), which took 119 seconds on a very busy computer (limit 60). A second test could not start its database in time and passed when run again |
| Batch 3: frontend tests, type check, lint, build | 30 Dec | **Passed.** 1,962 tests. One landing page test needed more than its 15 second limit on the busy computer; it passed with a longer limit |
| Batch 3: real database tests, all parts on one database | 30 Dec | **Passed.** 99 of 99. A first run on an incomplete database failed; the database was at fault, not the code |
| Batch 3: database bundle with SQL 174, 175 and 176 | 30 Dec | **Passed.** 213 checks, and all three can be rolled back |
| Batch 3: new screens looked at in a browser with sample data (laptop, phone, light, dark) | 30 Dec | Layout faults found and fixed. Not tried with a real login. The student's Join button was not looked at |
| Older database tests | 29 Dec | 2 fail: `LibraryOverdueFineIT` (its test data has no tenant) and `DispatchWorkerIT` (cause not found). Not checked without the fixes |
| Tenant separation tests (`*IT`) | not run on 29 Dec | The normal build does not run them |
| UI and UX fixes: frontend tests, type check, lint, build | 1 Jan 2027 | **Passed.** 2,032 tests, 0 failed; lint 0 errors, 4 warnings |
| UI and UX fixes: backend unit tests | 1 Jan 2027 | 2,814 tests, **1 failed**, 1 skipped. The failure is the ID card speed test on a busy computer (104 seconds, limit 60). Run alone on a quiet computer it **passed** (31 seconds) |
| Check-in, event and payment time faults on a real database | 1 Jan 2027 | **Passed.** 8 of 8 |
| Database bundle (`sql/run_all.sh`) with SQL 169b and 177 | 1 Jan 2027 | **Passed.** 212 tests, 26 rollback checks, 133 order checks |
| Batch 4 (fees and scholarships), joined with the UI and UX fixes: backend unit tests | 1 Jan 2027 | **Passed.** 2,851 tests, 0 failed, 1 skipped. The ID card speed test passed too (37 seconds, limit 60) |
| Batch 4: real database tests (scholarships, student account, late fees, leave, attendance, staff approvals, ledger) | 1 Jan 2027 | **Passed.** 100 of 100 |
| Batch 4: database bundle with SQL 178, 179 and 180 | 1 Jan 2027 | **Passed.** 213 checks, and all three can be rolled back |
| Batch 4: frontend tests, type check, lint, build | 1 Jan 2027 | 2,082 tests. One dashboard test ran past its 15 second limit in the full run and passed when run alone. Type check and build passed; lint 0 errors, 5 warnings |
| Batch 4: new screens looked at in a browser with sample data (laptop, phone, light, dark) | 1 Jan 2027 | No layout fault left. Not tried with a real login. Looked at before the new green colours of 2 Jan |

---

## 2. Features by phase

All 282 features. "Server" is the backend, "Screen" is what the user sees.

### 2.1 Phase 1: main school and college system (195.5 of 238, 82%)

**Community and events: 8 of 8**

| Feature | Server | Screen | Note |
|---|---|---|---|
| Publish a community post directly (`COMMUNITY_POST_DIRECT`) | Built | Built | Direct publish. |
| Write a community post for approval (`COMMUNITY_POST_SUBMIT`) | Built | Built | Creates approval request. |
| Approve or reject a community post (`COMMUNITY_POST_APPROVE`) | Built | Built | Decided in shared approval inbox. |
| Like and comment on posts (`COMMUNITY_LIKE_COMMENT`) | Built | Built | Like and comment. |
| Hide a comment (`COMMUNITY_COMMENT_HIDE`) | Built | Built | Hide with reason. |
| Propose an event (`EVENT_PROPOSE`) | Built | Built | Creates approval request. |
| Approve or reject an event (`EVENT_APPROVE`) | Built | Built | Decided in shared approval inbox. |
| Register for an event (`EVENT_RSVP`) | Built | Built | Register and cancel with waitlist. |

**Sign-in and account: 7 of 7**

| Feature | Server | Screen | Note |
|---|---|---|---|
| Log in (`AUTH_LOGIN`) | Built | Built | Tenant comes from host name; MFA supported. |
| Change the printed first-login password (`AUTH_FIRST_LOGIN_RESET`) | Built | Built | Forced change before other endpoints work. |
| Change own password (`AUTH_PASSWORD_CHANGE`) | Built | Built | Same screen as first-login change. |
| See own active devices and log them out (`AUTH_DEVICES_MANAGE`) | Built | Built | List and revoke own sessions. |
| Edit own profile and contact details (`PROFILE_EDIT_OWN`) | Built | Built | Profile and photo editing. |
| Switch the active role (`ROLE_SWITCH`) | Built | Built | Header role switcher. |
| See own payslips, notices and leave (`SELF_SERVICE_VIEW`) | Built | Built | Payslips, notices and leave pages. |

**Staff records: 3 of 3**

| Feature | Server | Screen | Note |
|---|---|---|---|
| Create and update staff profiles and service records (`STAFF_RECORD_MANAGE`) | Built | Built | Profiles and service records. |
| Verify staff documents (degrees, ID) (`STAFF_DOCUMENT_VERIFY`) | Built | Built | Verify on staff record. |
| See staff records (`STAFF_RECORD_VIEW`) | Built | Built | Staff list and detail. |

**Users and roles: 18 of 18**

| Feature | Server | Screen | Note |
|---|---|---|---|
| See user accounts (`USER_VIEW`) | Built | Built | List and detail pages. |
| Create a user (single) (`USER_CREATE`) | Built | Built | Single user creation with pre-check. |
| Create users from a file (`USER_BULK_UPLOAD`) | Built | Built | File check, start and errors. |
| Edit a user account (`USER_EDIT`) | Built | Built | Edit from user detail. |
| Deactivate a user (`USER_DEACTIVATE`) | Built | Built | Wired on user detail. |
| Reset a password or unlock an account (`USER_PASSWORD_RESET_UNLOCK`) | Built | Built | Reset and unlock both present. |
| Reset a user's two-step login so they can set up a new authenticator (`USER_MFA_RESET`) | Built | Built | Reason required. |
| Give a user any role (`ROLE_ASSIGN`) | Built | Built | Screen assigns at institution scope only. |
| Give a user a non-sensitive role (`ROLE_ASSIGN_NON_SENSITIVE`) | Built | Built | Server limits to non-sensitive roles. |
| Create a custom role and set its rights (`ROLE_CUSTOM_MANAGE`) | Built | Built | Create, edit actions, retire. |
| Link a parent or guardian to a student (`GUARDIAN_LINK`) | Built | Built | Link from student record. |
| Ask to change or block a guardian (`GUARDIAN_CHANGE_REQUEST`) | Built | Built | Change and block requests. |
| Approve a guardian change or block (`GUARDIAN_CHANGE_APPROVE`) | Built | Built | Also in approval inbox. |
| Hand own approvals to someone else for set dates (`APPROVAL_DELEGATE`) | Built | Built | Delegations tab under approvals. |
| Approve several requests at once (`APPROVAL_BULK`) | Built | Built | Bulk decisions on delegations tab. |
| Create the Management, Data Protection Contact, Vice-Chancellor and Governing Body Approver accounts (`TENANT_TOP_USERS_CREATE`) | Built | Built | Top accounts panel on staff page. |
| View who acts for each missing role (roll-down map) (`ROLLDOWN_VIEW`) | Built | Built | Roll-down map page. |
| Change who acts for a missing role, or withhold a non-approval right (`ROLLDOWN_OVERRIDE_SET`) | Built | Built | Override modal. |

**Institution setup: 22 of 22**

| Feature | Server | Screen | Note |
|---|---|---|---|
| Create and edit departments, programs, years, semesters, sections, classes, subjects and subject groups (`STRUCTURE_MANAGE`) | Built | Built | Subject groups added, with their students and teachers. |
| Create a college or school (as Draft) (`INSTITUTION_CREATE_DRAFT`) | Built | Built | Creates draft institution. |
| Approve a Draft institution so it goes live (`INSTITUTION_ACTIVATE`) | Built | Built | Request and approval both exist. |
| Ask to block an institution's access (`INSTITUTION_BLOCK_REQUEST`) | Built | Built | Reason required. |
| Approve or reject an institution block (`INSTITUTION_BLOCK_APPROVE`) | Built | Built | Approve or reject block. |
| Set program and curriculum rules (`PROGRAM_RULES_SET`) | Built | Built | Create and activate rule sets. |
| Set semester dates and university holidays (`CALENDAR_MASTER_SET`) | Built | Built | Holidays here; semester dates in academic sessions. |
| Add local holidays and events (`CALENDAR_LOCAL_SET`) | Built | Built | Local events and holidays. |
| Set the weekly-off pattern (`WEEKLY_OFF_SET`) | Built | Built | Weekly off tab under calendar. |
| Set grade points, credits and grade bands (`GRADING_SCHEME_SET`) | Built | Built | Academic governance page. |
| Make a faculty member HOD (`HOD_ASSIGN`) | Built | Built | Assign from structure page. |
| Give subjects to teachers (`SUBJECT_ALLOCATE`) | Built | Built | Allocate and end allocations. |
| Assign a mentor / class coordinator to a section (`MENTOR_ASSIGN`) | Built | Built | Mentor per section. |
| Assign a Class Teacher to a class (`CLASS_TEACHER_ASSIGN`) | Built | Built | Assign and remove. |
| Run year-end promotion (`PROMOTION_RUN`) | Built | Built | Preview, submit, execute and undo. |
| Approve year-end promotion (`PROMOTION_APPROVE`) | Built | Built | Approval in page and inbox. |
| Change a student's status (On hold, Withdrawn, Transferred, Dropped, Detained, Graduated) (`STUDENT_STATUS_CHANGE`) | Built | Built | All listed statuses accepted. |
| Turn on view-only login for chosen school classes (`STUDENT_LOGIN_SWITCH`) | Built | Built | Per class switch. |
| Lock the term (`TERM_LOCK`) | Built | Built | Term lock page. |
| Unlock a locked term (`TERM_UNLOCK`) | Built | Built | Unlock from same page. |
| Set who approves the Principal's own leave (`PRINCIPAL_LEAVE_APPROVER_SET`) | Built | Built | Set from institutions page. |
| Set who approves the Vice-Chancellor's own leave (`VC_LEAVE_APPROVER_SET`) | Built | Built | Set from institutions page. |

**Platform: 20.5 of 21**

| Feature | Server | Screen | Note |
|---|---|---|---|
| Upload, test, deploy and roll back releases (`RELEASE_MANAGE`) | Partly | Partly | Tracks release status only; no real upload or deploy. |
| Create plans and set prices (`PLAN_MANAGE`) | Built | Built | Plans and prices. |
| Create a tenant (starts in Trial) (`TENANT_CREATE`) | Built | Built | Creates trial tenant. |
| Activate a tenant after payment (`TENANT_ACTIVATE`) | Built | Built | Payment recorded before activation. |
| Suspend or archive a tenant (`TENANT_SUSPEND_ARCHIVE`) | Built | Built | Suspend, reactivate and archive. |
| Change a tenant's limits, features and branding within its plan (`TENANT_SETTINGS`) | Built | Built | Limits, features and branding. |
| Switch modules and features on or off per plan or tenant (`FEATURE_TOGGLE`) | Built | Built | Plan and tenant entitlement editor. |
| Generate, send and record platform invoices (`INVOICE_MANAGE`) | Built | Built | Generate, send, record payment. |
| Give a platform discount (`DISCOUNT_APPLY`) | Built | Built | Discount on invoice. |
| Flag an overdue tenant for suspension review (`OVERDUE_FLAG`) | Built | Built | Flag from invoice list. |
| Raise a support ticket (`SUPPORT_TICKET_RAISE`) | Built | Built | Tenant raises tickets. |
| Triage, assign, escalate and close tickets (`SUPPORT_TICKET_MANAGE`) | Built | Built | Triage, assign, escalate, close. |
| Give Support read-only access for one ticket (`SUPPORT_ACCESS_GRANT`) | Built | Built | Tenant grants and withdraws. |
| View tenant data under a granted ticket (`SUPPORT_ACCESS_USE`) | Built | Built | Read-only support session. |
| Manage the list of allowed integration types (`INTEGRATION_TYPES_MANAGE`) | Built | Built | Allowed type catalogue. |
| See platform audit logs (`PLATFORM_AUDIT_VIEW`) | Built | Built | Audit log viewer. |
| See built-in usage counts and revenue (`USAGE_COUNTS_VIEW`) | Built | Built | Revenue shown via platform reports. |
| Set password, session and backup policy (`SECURITY_POLICY_SET`) | Built | Built | Password, session, backup retention. |
| See backup status (`BACKUP_STATUS_VIEW`) | Built | Built | Shows ingested backup status. |
| Create and deactivate platform staff accounts (`PLATFORM_USER_MANAGE`) | Built | Built | Create and deactivate staff. |
| See platform reports for own area (`PLATFORM_REPORTS_VIEW`) | Built | Built | Reports restricted by platform role. |

**Complaints: 3.5 of 4**

| Feature | Server | Screen | Note |
|---|---|---|---|
| Review escalated complaints (`COMPLAINT_ESCALATED_VIEW`) | Partly | Partly | No escalated list or flag returned |
| Raise a complaint (`COMPLAINT_RAISE`) | Built | Built | Built as grievance |
| Assign a complaint to an owner (`COMPLAINT_ASSIGN`) | Built | Built | Built as grievance assign |
| Resolve or escalate a complaint (`COMPLAINT_RESOLVE`) | Built | Built | Resolve, dismiss, escalate overdue |

**Leave: 14.5 of 17**

| Feature | Server | Screen | Note |
|---|---|---|---|
| Confirm flagged loss of pay (`LOSS_OF_PAY_CONFIRM`) | Built | Built | "Unpaid leave" page. Payroll cannot be sent or approved before it (SQL 174) |
| Set leave types and the sandwich rule (`LEAVE_TYPES_SET`) | Built | Built | Leave types, and "count the off days in between", off by default |
| See student leave (`STUDENT_LEAVE_VIEW`) | Built | Built | Staff list by role. Reason and medical paper only for the approver and College/School Admin |
| Cancel own leave request (`LEAVE_CANCEL_OWN`) | Built | Built | Staff cancel before the start with a reason; after that the final approver cancels |
| Apply for student leave (`STUDENT_LEAVE_APPLY`) | Built | Built | Student or parent applies |
| Approve or reject student leave as mentor (`STUDENT_LEAVE_APPROVE_MENTOR`) | Built | Built | Named mentor step |
| Approve or reject student leave (`STUDENT_LEAVE_APPROVE_HOD`) | Built | Built | HOD step for longer leave |
| Approve or reject student leave (`STUDENT_LEAVE_APPROVE_CT`) | Built | Built | School class teacher step |
| Approve or reject long student leave (`STUDENT_LEAVE_APPROVE_PRINCIPAL`) | Built | Built | Principal step |
| Apply for own leave (`STAFF_LEAVE_APPLY`) | Built | Built | Apply with balance and overlap checks |
| Recommend faculty leave (`STAFF_LEAVE_RECOMMEND_HOD`) | Built | Built | Chain step in inbox |
| Verify staff leave (balance, overlap) (`STAFF_LEAVE_VERIFY_HR`) | Built | Built | HR step; overlap checked at apply |
| Approve or reject staff leave (`STAFF_LEAVE_APPROVE_PRINCIPAL`) | Built | Built | Chain step in inbox |
| Approve university staff leave (`STAFF_LEAVE_APPROVE_REGISTRAR`) | Built | Built | Chain step in inbox |
| Approve the Principal's own leave (`PRINCIPAL_LEAVE_APPROVE`) | Built | Built | Routed to named approver |
| Credit yearly leave balances (`LEAVE_BALANCE_CREDIT`) | Built | Built | Credit per staff, with reason |
| Approve the Registrar's or the Vice-Chancellor's own leave (`SENIOR_LEAVE_APPROVE`) | Built | Built | Registrar and VC leave routed |

**Attendance: 8.5 of 10**

| Feature | Server | Screen | Note |
|---|---|---|---|
| Set attendance rules (minimums, formula, school marking pattern) (`ATTENDANCE_RULES_SET`) | Built | Built | Minimum per institution and department with a start date; school marking pattern. The formula is fixed |
| Assign a substitute teacher for a date (`SUBSTITUTE_ASSIGN`) | Built | Built | One subject or the daily register, on chosen dates (SQL 175) |
| Mark student attendance (`ATTENDANCE_MARK`) | Built | Built | Register create, entries, submit |
| Mark a period "Not held" (`ATTENDANCE_NOT_HELD`) | Built | Built | Session marked not held |
| Ask to correct submitted attendance (`ATTENDANCE_CORRECTION_REQUEST`) | Built | Built | Entry correction and session cancel requests |
| Approve or reject an attendance correction (`ATTENDANCE_CORRECTION_APPROVE`) | Built | Built | Decided in approval inbox |
| Upload attendance from a file (`ATTENDANCE_BULK_UPLOAD`) | Built | Built | Template, validate, apply |
| Approve an Admin attendance upload (`ATTENDANCE_BULK_UPLOAD_APPROVE`) | Built | Built | Decided in approval inbox |
| See attendance and defaulter lists (`ATTENDANCE_VIEW`) | Built | Built | Register, percentage, shortage list |
| See own or own child's attendance (`ATTENDANCE_VIEW_OWN`) | Built | Built | Student and parent attendance feeds |

**Results: 5 of 5**

| Feature | Server | Screen | Note |
|---|---|---|---|
| Approve a College Admin's result withdrawal (`RESULT_WITHDRAW_APPROVE`) | Built | Built | Goes to the real Principal role. In a standalone college with no Principal: Management, else the Governing Body Approver (UD-50). |
| See results and analysis (`RESULT_VIEW`) | Built | Built | Marksheets, lists and a Results analysis page by subject and class. |
| Publish results (`RESULT_PUBLISH`) | Built | Built | Publish and republish. |
| Withdraw a published result (`RESULT_WITHDRAW`) | Built | Built | Reason and mode rules. |
| See own or own child's published results (`RESULT_VIEW_OWN`) | Built | Built | Student and guardian, with PDF. |

**Student notes: 4 of 5**

| Feature | Server | Screen | Note |
|---|---|---|---|
| Turn parents' view of health notes on or off (`HEALTH_NOTES_SWITCH`) | Not built | Not built | Parents cannot see health notes at all |
| Add a discipline or health note (`NOTE_ADD`) | Built | Built | Discipline and health notes |
| Add a correction to an existing note (`NOTE_CORRECT`) | Built | Built | Append-only correction |
| See discipline notes (`NOTE_VIEW_DISCIPLINE`) | Built | Built | Filtered by permission |
| See health notes (`NOTE_VIEW_HEALTH`) | Built | Built | Filtered by permission, audited |

**Data and records: 6.5 of 9**

| Feature | Server | Screen | Note |
|---|---|---|---|
| Correct many records at once (`BULK_CORRECT`) | Not built | Not built | Nothing found |
| Import students, staff, parents, fee dues or past results from templates (`DATA_IMPORT`) | Partly | Partly | Students, parents, staff; no fee dues or past results |
| See own student record (`STUDENT_RECORD_VIEW_OWN`) | Partly | Partly | Account details only; no student record view |
| Request a certificate, TC or record correction (`CERTIFICATE_REQUEST`) | Built | Partly | Record correction request has no screen |
| Search students by name, ID or phone (`STUDENT_SEARCH`) | Built | Built | Name, code, admission ID, mobile |
| Approve a certificate, TC or record correction (`CERTIFICATE_APPROVE`) | Built | Built | Approve or reject; corrections via inbox |
| Prepare the approved certificate or TC (`CERTIFICATE_PREPARE`) | Built | Built | Prepare and print |
| Edit an individual student record (`STUDENT_RECORD_EDIT`) | Built | Built | Edit profile |
| Apply an approved record correction (`RECORD_CORRECTION_APPLY`) | Built | Built | Apply approved correction |

**Exams: 16.5 of 20**

| Feature | Server | Screen | Note |
|---|---|---|---|
| Set exam rules (internal / external split, grading) (`EXAM_RULES_SET`) | Built | Built | Internal share and grading scheme, with versions. |
| Download a hall ticket (`HALL_TICKET_DOWNLOAD`) | Not built | Not built | No download endpoint or button. |
| Approve or reject department marks (`MARKS_APPROVE_HOD`) | Built | Built | College marks: HOD of the paper's department, first step. |
| Track backlogs and run supplementary exam registration (`SUPPLEMENTARY_EXAM_MANAGE`) | Not built | Not built | No backlog or supplementary code. |
| See own backlogs and register for supplementary exams (`SUPPLEMENTARY_REGISTER`) | Not built | Not built | No endpoint or screen. |
| Set exam patterns and grade bands (`EXAM_PATTERN_SET`) | Built | Built | Papers made of parts, with versions; grade bands. |
| Create university exam schedules (`EXAM_SCHEDULE_UNIVERSITY`) | Built | Built | One exam planned for many colleges. After "Publish", students and parents see the dates (UD-51). |
| Upload external / paper marks (`MARKS_EXTERNAL_UPLOAD`) | Built | Built | CSV file per section, with a check first, then HOD and Principal. |
| Approve or reject results (`MARKS_APPROVE_PRINCIPAL`) | Built | Built | Schools as before; colleges after the HOD. |
| See exam schedules and marks status (`EXAM_VIEW`) | Built | Built | Read-only exam page. An HOD or department teacher sees own department and own papers. |
| See own or own child's exam schedule and hall-ticket status (`EXAM_SCHEDULE_VIEW_OWN`) | Built | Built | Exam dates with hall ticket status and reason. |
| Create internal exam schedules (`EXAM_SCHEDULE_INTERNAL`) | Built | Built | Cycles, papers, invigilators. |
| Approve exam schedules (`EXAM_SCHEDULE_APPROVE`) | Built | Built | Standalone school and college use the approval inbox. |
| Switch hall-ticket checks (attendance, overdue fees) on or off (`HALL_TICKET_CHECKS_SET`) | Built | Built | Attendance and fee switches. |
| Generate hall tickets (`HALL_TICKET_GENERATE`) | Built | Built | Applies attendance and dues checks. |
| Release a withheld hall ticket for one student (`HALL_TICKET_OVERRIDE`) | Built | Built | Reason required. |
| Enter marks (draft) (`MARKS_ENTER`) | Built | Built | Draft marks entry. |
| Edit marks while in Draft (`MARKS_EDIT_DRAFT`) | Built | Built | Same save updates draft marks. |
| Submit marks for approval (`MARKS_SUBMIT`) | Built | Built | School paper submit; college course-teacher approve. |
| Review subject marks for the class (`MARKS_REVIEW_CLASS_TEACHER`) | Built | Built | School chain step in approval inbox. |

**Communication: 7 of 13**

| Feature | Server | Screen | Note |
|---|---|---|---|
| Handle messages sent to the office (`MESSAGE_OFFICE_HANDLE`) | Not built | Not built | Nothing found |
| Tick which optional notifications the institution sends (`NOTIFICATION_OPTIONS_SET`) | Not built | Not built | Nothing found |
| Set up SMS sender ID and templates (DLT), email and meeting tools (`SMS_EMAIL_SETUP`) | Not built | Not built | No sender ID, template DLT or meeting setup |
| See SMS, email and meeting-tool settings and status (read-only) (`INTEGRATION_SETTINGS_VIEW`) | Not built | Not built | Nothing found |
| Publish a university notice (`NOTICE_PUBLISH_UNIVERSITY`) | Partly | Partly | One institution at a time; no university-wide audience |
| Send an emergency notice (`NOTICE_EMERGENCY`) | Partly | Partly | Only urgent flag; no SMS or push alert |
| Send a one-way broadcast to a class (`CLASS_BROADCAST`) | Partly | Partly | Class parents or staff only; students excluded; uses MESSAGE_SEND |
| See failed SMS / email and wrong numbers (`DELIVERY_FAILURES_VIEW`) | Partly | Partly | Send history shows failures; no wrong-number list |
| Publish an institution-wide notice directly (`NOTICE_PUBLISH_INSTITUTION`) | Built | Built | Draft then publish |
| Publish a class or department notice directly (`NOTICE_PUBLISH_CLASS_DEPT`) | Built | Built | Own class or department direct |
| Write a notice for Principal approval (`NOTICE_SUBMIT`) | Built | Built | Goes to pending approval |
| Approve or reject a notice (`NOTICE_APPROVE`) | Built | Built | Approve or reject, no self approval |
| Send a private message (`MESSAGE_SEND`) | Built | Built | One person, in-app, SMS or email; no replies |

**Governance and data protection: 8.5 of 16**

| Feature | Server | Screen | Note |
|---|---|---|---|
| Record audit findings (`AUDIT_FINDING_RECORD`) | Not built | Not built | Database table only |
| Prepare compliance reports and statutory returns (AISHE, UDISE+ and the like) (`COMPLIANCE_REPORT_MANAGE`) | Not built | Not built | Database table only |
| Upload accreditation documents and map evidence (`ACCREDITATION_EVIDENCE_MAP`) | Not built | Not built | Database table only |
| Approve or reject items in own governance area (`GOVERNANCE_ITEM_APPROVE`) | Not built | Not built | No such approval flow found |
| Ask for own personal data, a correction or deletion (`DATA_REQUEST_RAISE`) | Not built | Not built | Database table only |
| Handle personal-data requests (`DATA_REQUEST_HANDLE`) | Not built | Not built | Database table only |
| See audit logs (`AUDIT_LOG_VIEW`) | Partly | Partly | Platform staff only; school users cannot |
| Export audit logs (`AUDIT_LOG_EXPORT`) | Partly | Partly | Platform staff only; school users cannot |
| Record a parent's consent with its date (`CONSENT_RECORD`) | Partly | Partly | Photo consent by parent only; parent_consent table unused |
| Request a full-tenant export (`TENANT_EXPORT_REQUEST`) | Built | Built | Request, list, download |
| Approve a full-tenant export (`TENANT_EXPORT_APPROVE`) | Built | Built | Platform console decision |
| Request tenant deletion (`TENANT_DELETION_REQUEST`) | Built | Built | Tenant raises request |
| Confirm a tenant deletion request (`TENANT_DELETION_CONFIRM`) | Built | Built | Platform console confirm |
| Approve tenant deletion (`TENANT_DELETION_APPROVE`) | Built | Built | Platform console decision |
| Approve retention changes (`RETENTION_CHANGE_APPROVE`) | Built | Built | Platform console decision |
| Compare live permissions with the matrix and custom roles (`RBAC_MAPPING_CHECK`) | Built | Built | Platform report with export |

**Assignments and homework: 9 of 9**

| Feature | Server | Screen | Note |
|---|---|---|---|
| Upload study material (`STUDY_MATERIAL_UPLOAD`) | Built | Built | Upload, list and remove, per subject. Waits for the virus check before families can open it. |
| Submit an assignment (`ASSIGNMENT_SUBMIT`) | Built | Built | Student hands in one file. A second hand-in is refused. |
| Mark school homework status (`HOMEWORK_STATUS_MARK`) | Built | Built | Teacher marks each student Completed, Pending or Not submitted, with a remark. |
| View study material for assigned subjects or own active enrollment/children (`STUDY_MATERIAL_VIEW`) | Built | Built | Staff page, and student and parent pages. |
| See assignments, status and feedback (`ASSIGNMENT_VIEW_OWN`) | Built | Built | Student and parent see status, marks and feedback. |
| Create an assignment or homework (`ASSIGNMENT_CREATE`) | Built | Built | Create and publish. |
| Close an assignment (`ASSIGNMENT_CLOSE`) | Built | Built | Authorised under ASSIGNMENT_CREATE. |
| Mark and give feedback (`ASSIGNMENT_EVALUATE`) | Built | Built | Marks and feedback. |
| See homework compliance (`HOMEWORK_COMPLIANCE_VIEW`) | Built | Built | Weekly class and teacher figures. |

**Reports and dashboards: 3 of 6**

| Feature | Server | Screen | Note |
|---|---|---|---|
| Export UDISE+, AISHE and affiliating-university files (`STATUTORY_EXPORT`) | Not built | Not built | No UDISE, AISHE or university files |
| See fixed reports with filters (`REPORTS_VIEW`) | Partly | Partly | Separate overviews; no fixed report set with filters |
| See the buyer dashboard (fees, attendance, results) (`BUYER_DASHBOARD_VIEW`) | Partly | Partly | Fees and attendance figures; no results analysis |
| Export ID card data (photo + details) (`ID_CARD_EXPORT`) | Partly | Partly | Card PDFs only; no data and photo export |
| See every tenant area read-only (oversight) (`TENANT_OVERSIGHT_VIEW`) | Partly | Partly | Only some users, roles, homework reads; not every area |
| See usage analytics for own scope (`USAGE_ANALYTICS_VIEW`) | Built | Built | Institution figures; needs reporting database configured |

**Timetable: 4.5 of 5**

| Feature | Server | Screen | Note |
|---|---|---|---|
| See the syllabus of own or own child's subjects (`SYLLABUS_VIEW`) | Built | Built | Staff page, and student and parent pages. |
| Create and maintain the syllabus of subjects (`SYLLABUS_MANAGE`) | Built | Built | Syllabus per subject and year, with an optional file. |
| Mark a period as online (meeting created automatically) (`ONLINE_PERIOD_SET`) | Partly | Built | On/off per period, typed link, Join button. No real meeting app is connected yet; that needs an account |
| Build and publish the timetable (`TIMETABLE_BUILD`) | Built | Built | Manual slots, generator and publish all work. |
| See the timetable (`TIMETABLE_VIEW`) | Built | Built | Staff grid and student portal timetable. |

**Fees: 18 of 31**

| Feature | Server | Screen | Note |
|---|---|---|---|
| Enter fee policy data for the Finance Director (`FEE_POLICY_DATA_ENTER`) | Not built | Not built | No separate data entry for Finance Director. |
| Ask for an out-of-range fee (`FEE_EXCEPTION_REQUEST`) | Not built | Not built | No fee exception code. |
| First approval of a fee exception (`FEE_EXCEPTION_APPROVE_FIRST`) | Not built | Not built | No exception approval chain. |
| Principal approval of a fee exception (`FEE_EXCEPTION_APPROVE_PRINCIPAL`) | Not built | Not built | No exception approval chain. |
| Create scholarship schemes and run eligibility (`SCHOLARSHIP_MANAGE`) | Built | Built | Scholarships page: scheme, then pick students by hand with a reason (UD-62). No automatic rules, by decision. |
| Approve the scholarship list (`SCHOLARSHIP_LIST_APPROVE`) | Built | Built | Same approvers as a discount. The amount is split evenly over unpaid instalments (UD-61). |
| Ask for a one-off discount for a student (`CONCESSION_REQUEST`) | Built | Built | From the Student account and the Discounts page. |
| Set late-fee rules (`LATE_FEE_RULES_SET`) | Built | Built | A rule counts only for fees due on or after its start date (UD-63). |
| Ask to waive a late fee (`LATE_FEE_WAIVER_REQUEST`) | Built | Built | From Late fees and the Student account. |
| Approve a late-fee waiver (`LATE_FEE_WAIVER_APPROVE`) | Built | Built | Approval inbox. Same approvers as a discount. |
| Mark an online payment as paid by hand (`PAYMENT_MARK_PAID_MANUAL`) | Not built | Not built | No manual mark-paid. |
| Ask to cancel a wrong receipt (`RECEIPT_CANCEL_REQUEST`) | Not built | Not built | No cancellation endpoint. |
| Approve a receipt cancellation (`RECEIPT_CANCEL_APPROVE`) | Not built | Not built | No cancellation approval. |
| Lock a financial month (`PERIOD_LOCK`) | Not built | Not built | No financial month lock. |
| Ask to unlock a locked month (`PERIOD_UNLOCK_REQUEST`) | Not built | Not built | Payroll month lock is separate. |
| Approve unlocking a month (`PERIOD_UNLOCK_APPROVE`) | Not built | Not built | No endpoint. |
| Send a manual fee reminder (`FEE_REMINDER_SEND`) | Not built | Not built | Interface only, never used. |
| See whether a student has dues (yes / no only) (`DUES_STATUS_VIEW`) | Not built | Not built | Dues flag used internally only. |
| Export the ledger as a Tally-format file (`TALLY_EXPORT`) | Not built | Not built | Only a generic collection CSV. |
| Set the fee policy (heads, ranges, schemes, penalty policy) (`FEE_POLICY_SET`) | Built | Built | Heads and ranges in the fee policy, schemes on Scholarships, late fee rules on Late fees. |
| Download a receipt (`RECEIPT_DOWNLOAD`) | Built | Built | Receipts page for staff, receipt list for the family. Print, or save as PDF from the server. |
| See student ledgers, collections and fee reports (`LEDGER_VIEW`) | Built | Built | Student account page with instalments, account lines and payments. |
| Build a fee structure (`FEE_STRUCTURE_CREATE`) | Built | Built | Wizard creates structures. |
| Approve a fee structure (`FEE_STRUCTURE_APPROVE`) | Built | Built | Submit then approve in inbox. |
| Define installments (`INSTALLMENT_SET`) | Built | Built | Done inside fee structure creation. |
| Approve a concession (`CONCESSION_APPROVE`) | Built | Built | Approval inbox. |
| Pay fees online (`FEE_PAY_ONLINE`) | Built | Built | Needs gateway keys configured. |
| Record a cash or cheque payment (`PAYMENT_OFFLINE_RECORD`) | Built | Built | Cash or cheque with receipt. |
| Override the no-dues check for a certificate or TC (`NO_DUES_OVERRIDE`) | Built | Built | Reason audited. |
| See the daily collection report (`DAILY_COLLECTION_REPORT_VIEW`) | Built | Built | Includes CSV download. |
| See own or own child's fees, dues and receipts (`FEE_VIEW_OWN`) | Built | Built | Dues and receipts. |

**Risk monitoring: 4 of 4**

| Feature | Server | Screen | Note |
|---|---|---|---|
| Change risk thresholds (`RISK_THRESHOLDS_SET`) | Built | Built | "Risk limits" page per institution |
| See risk lists (`RISK_LIST_VIEW`) | Built | Built | "Students at risk" page. Calculated every minute for changes, and every night |
| Add remarks to a flagged student (`RISK_REMARK_ADD`) | Built | Built | Remarks, shared with the family only when ticked |
| See own or own child's risk status (`RISK_VIEW_OWN`) | Built | Built | "Support" page for college students and for parents. School students do not see it |

**Policies and documents: 0 of 5**

| Feature | Server | Screen | Note |
|---|---|---|---|
| Draft a university policy (`POLICY_DRAFT`) | Not built | Not built | Database table only |
| Publish a policy (`POLICY_PUBLISH`) | Not built | Not built | Database table only |
| Read and accept a policy (`POLICY_ACCEPT`) | Not built | Not built | Database table only |
| Upload department documents (`DEPT_DOCUMENT_UPLOAD`) | Not built | Not built | Database table only |
| Approve or reject a university policy (`UNIVERSITY_POLICY_APPROVE`) | Not built | Not built | No policy feature |

### 2.2 Phase 2: payroll, library, admissions, placement (17 of 32, 53%)

**Admissions: 5.5 of 7**

| Feature | Server | Screen | Note |
|---|---|---|---|
| See application-fee collection (`APPLICATION_FEE_VIEW`) | Not built | Not built | No fee collection view or report. |
| Apply for admission and pay the application fee (`APPLICATION_SUBMIT`) | Partly | Partly | Apply works; fee is receipt upload, no online payment. |
| Create the application form for a session (`ADMISSION_FORM_CREATE`) | Built | Built | Cycle per session with fee and quotas. |
| Verify documents and fees (`APPLICATION_VERIFY`) | Built | Built | Documents and fee confirmation. |
| Generate the merit list (`MERIT_LIST_GENERATE`) | Built | Built | Generate by round. |
| Approve the final merit list (`MERIT_LIST_APPROVE`) | Built | Built | Not delegable. |
| Allocate seats and confirm admissions (`SEAT_ALLOCATE`) | Built | Built | Allocate, confirm fee, convert to student. |

**Payroll: 5.5 of 8**

| Feature | Server | Screen | Note |
|---|---|---|---|
| See payroll totals for reconciliation (`PAYROLL_TOTALS_VIEW`) | Not built | Not built | No totals-only view; totals need individual salary right. |
| Verify generated payroll (`PAYROLL_VERIFY`) | Built | Partly | HR Manager lacks run tab, so cannot lock. |
| Release payslips (`PAYSLIP_RELEASE`) | Partly | Partly | No release step; generating shows payslips to staff. |
| Approve the payroll maker's own salary change (`OWN_SALARY_CHANGE_APPROVE`) | Partly | Partly | Generic approval; maker-specific approver and code not used. |
| Set salary structures and deductions (`SALARY_STRUCTURE_EDIT`) | Built | Built | Components, templates, assignments with approval. |
| Generate monthly payroll (`PAYROLL_GENERATE`) | Built | Built | Monthly draft, adjustments, submit. |
| Approve payroll totals (`PAYROLL_APPROVE_TOTALS`) | Built | Built | Approved in shared inbox. |
| See individual salaries (`SALARY_INDIVIDUAL_VIEW`) | Built | Built | Views are audited. |

**Library: 5.5 of 10**

| Feature | Server | Screen | Note |
|---|---|---|---|
| Issue library cards (`LIBRARY_CARD_ISSUE`) | Not built | Not built | No library card issue found. |
| See issued books and fines (`LIBRARY_VIEW_OWN`) | Not built | Not built | Borrowers cannot see own loans or fines. |
| Set issue limits and fines per role (`LIBRARY_SETTINGS_SET`) | Partly | Partly | Fines configurable; issue limits hardcoded 3 and 10. |
| Add and update books and digital records; print barcode labels (`CATALOG_MANAGE`) | Partly | Partly | Add and withdraw only; no edit, digital, barcodes. |
| Handle reservations (`RESERVATION_MANAGE`) | Partly | Partly | Create and list only; no cancel or fulfil. |
| Mark books damaged or lost (`INVENTORY_AUDIT`) | Partly | Partly | Withdraw copy only; no damaged or lost status. |
| Search and reserve books (`BOOK_SEARCH_RESERVE`) | Partly | Partly | Search works; readers cannot reserve themselves. |
| Issue and return books (`BOOK_ISSUE_RETURN`) | Built | Built | Issue, return, renew, overdue. |
| Collect library fines (`FINE_COLLECT`) | Built | Built | Marks paid; student fee charge not reversed. |
| Waive a library fine (`FINE_WAIVE`) | Built | Built | Via concession request and approval, with reversal. |

**Placement: 0.5 of 7**

| Feature | Server | Screen | Note |
|---|---|---|---|
| Manage companies, job posts, eligibility, shortlists, interviews, offers and Placed status (`PLACEMENT_MANAGE`) | Not built | Not built | No placement module. |
| Keep a placement profile with resume (`PLACEMENT_PROFILE_EDIT`) | Not built | Not built | No placement module. |
| Apply for a job (`JOB_APPLY`) | Not built | Not built | No placement module. |
| Accept or decline an offer (`OFFER_RESPOND`) | Not built | Not built | No placement module. |
| See job posts and the child's applications and offers (`PLACEMENT_VIEW_CHILD`) | Not built | Not built | No placement module. |
| See placement reports (`PLACEMENT_REPORT_VIEW`) | Not built | Not built | No placement module. |
| Create the Placement Officer account (`PLACEMENT_OFFICER_CREATE`) | Partly | Partly | Only generic user creation with seeded role. |

### 2.3 Phase 3: transport, hostel, alumni, research, API and integrations (1.5 of 12, 12%)

**Transport: 1 of 3**

| Feature | Server | Screen | Note |
|---|---|---|---|
| See route, driver contact and pickup point (`TRANSPORT_VIEW_OWN`) | Not built | Not built | No student or parent transport view. |
| Manage routes, vehicles, drivers and pickup points (`TRANSPORT_MANAGE`) | Partly | Partly | No route editing; vehicles and drivers are text. |
| See own route and student list (`DRIVER_ROUTE_VIEW`) | Partly | Partly | Sees all institution routes, not only own. |

**Alumni: 0.5 of 2**

| Feature | Server | Screen | Note |
|---|---|---|---|
| Manage alumni records and communications (`ALUMNI_RECORD_MANAGE`) | Not built | Not built | No alumni records or communications. |
| Confirm graduation (creates the alumni record) (`GRADUATION_CONFIRM`) | Partly | Partly | Promotion sets ALUMNI status; no alumni record. |

**API and integrations: 0 of 1**

| Feature | Server | Screen | Note |
|---|---|---|---|
| Manage the tenant's API keys and webhooks (`TENANT_INTEGRATION_MANAGE`) | Not built | Not built | No tenant API key or webhook management. |

**Hostel: 0 of 3**

| Feature | Server | Screen | Note |
|---|---|---|---|
| Manage blocks, rooms, allocation and vacancies (`HOSTEL_MANAGE`) | Not built | Not built | No hostel module. |
| Mark hostel attendance (`HOSTEL_ATTENDANCE_MARK`) | Not built | Not built | No hostel module. |
| See own or own child's room, hostel attendance and mess fees (`HOSTEL_VIEW_OWN`) | Not built | Not built | No hostel module. |

**Research: 0 of 3**

| Feature | Server | Screen | Note |
|---|---|---|---|
| Add research records and publications (`RESEARCH_RECORD_ADD`) | Not built | Not built | No research module. |
| Verify research records (`RESEARCH_RECORD_VERIFY`) | Not built | Not built | No research module. |
| Approve research and grant records (`RESEARCH_GRANT_APPROVE`) | Not built | Not built | No research module. |

### 2.4 Left out of Phase 1 on purpose
The specification says not to build these in Phase 1: refunds, partial fee payments, tax handling,
re-evaluation, moderation queues, WhatsApp, reporting abuse, custom report builder, alumni login.
Reporting a community post is already built early (section 11.1).

---

## 3. Open work

**UI and UX audit, 30 Dec:** the list and the fix order are in section 10.3. Approved and built; what is left is marked in the last column there.

### 3.1 Being built or next
- [ ] PERF-1 the 500 ID card test takes about 60 seconds (119 on a busy computer, 30 Dec), right at its limit, so it passes on some runs and fails on others. Make it faster or change the limit.
- [ ] COL-S5 college: 75% attendance per subject for exams, backlogs and supplementary exams, report-card withdraw. Mentor assignment exists.
- [ ] NOTIF-2 phone push alerts (installable app). Needs its own plan and approval.
- [ ] PART-1c (asked 2 Jan) **Batch 5, notices and complaints: approved, being built.** 5 features: university notice, emergency notice, class message, failed messages list, escalated complaints. Decisions UD-64 to UD-67. Edge cases must be tested too.
- [ ] PART-1 (asked by the user, 29 Dec) finish every half-built feature of Phase 1 and Phase 2, with screen, server and database, tested end to end. 55 features: 45 in Phase 1 (35 partly built, and 10 with server parts but no screen) and 10 in Phase 2. The first count of 52 missed 3 with no screen: submit an assignment, confirm loss of pay, ask for a discount. Overall plan approved on 29 Dec (UD-44, UD-45). Each batch needs its own yes. Principal approvals stay the same (UD-46). Batch 1 (learning, with homework status marking): approved on 29 Dec, **built and tested on 29 Dec** (SQL 170), waiting for live checks in section 4.1. 48 of the 55 left. Batch 2 (exams and results, 9 features, with NB-3 and COL-S3): approved on 29 Dec, college marks go to the HOD and then the Principal (UD-47). **Built and tested on 29 Dec** (SQL 172), waiting for live checks in section 4.1. All 9 are complete since 30 Dec. 39 of the 55 left. Next: batch 3 (attendance, leave, online periods, risk, 11 features): plan approved on 29 Dec (UD-52 to UD-57). **Built and tested on 30 Dec** (SQL 174 to 176), waiting for live checks in section 4.1. 10 of 11 are complete; the online period waits for a meeting account. 32 of the 55 left (3 of the 11 were not half-built before). Batch 4 (fees and scholarships, 9 features, with NB-27): approved on 31 Dec (UD-59 to UD-63). **Built and tested on 1 Jan** (SQL 178 to 180), waiting for live checks in section 4.1. 27 of the 55 left (4 of the 9 were not half-built before). Batch 5 (notices and complaints, 5 features): approved on 2 Jan (UD-64 to UD-67), being built.
- [ ] DOCS-1 clean-up of `docs/` done on 29 Dec: 69 files removed, useful rules moved to `docs/ENGINEERING_RULES.md`. Still open, waiting for the user: keep or remove `docs/E2E_FLOW/` (6 files), the Platform Owner manual (Word) and `docs/user-manual/school/TEST_DATA_LIST.md`.
- [ ] Features marked "Not built" in section 2.

### 3.2 Bugs found, not fixed
Status on 29 December. **Confirmed** means the fault was read in the code twice. None was tried on a live system. Each fix needs approval first.

**Serious**
- [ ] NB-24 (found 30 Dec, read in the code) **A result withdrawal can get stuck.** The approver is chosen by role, not by person. If the College Admin who asks is also the only Principal or Management person, nobody can decide it (`ResultPublicationService.java`). Not approved yet.
- [ ] NB-25 (found 30 Dec, read in the code) **A college code in capital letters shows wrongly on the detail page**, for example "NBC" shows as "Nbc" (`DetailPageFrame.tsx`). Small. Not approved yet.
- [ ] NB-26 (found 30 Dec, read in the code) **"Odd and even Saturdays" are counted by the week of the year in the daily activity job and the engagement page.** Everywhere else they mean the 1st, 3rd and 5th of the month (`EngagementDailyJob.java`, `EngagementService.java`). Not approved yet.
- [ ] NB-35 (found 1 Jan, read in the code) **A leave whose first or last day later becomes a holiday** cuts pay for fewer days than the HR Manager confirmed. Never more. Not approved yet.
- [ ] NB-36 (found 1 Jan, read in the code) **"Pay fees" does not open the chosen child** when a parent has two or more children. The parent must choose the child again. Not approved yet.
- [ ] NB-37 (found 1 Jan, read in the code) **Approvers outside standalone schools and colleges get no alert** for a discount or a late fee waiver. They see it only in Approvals. Not approved yet.
- [ ] NB-28 (found 30 Dec, read in the code) **A prepared payroll is not worked out again** when a leave is cancelled. The screen names the month to check. Not approved yet.
- [ ] NB-29 (found 30 Dec, read in the code) **Unpaid leave approved after that month's payroll is approved never reaches the pay.** Not approved yet.
- [ ] NB-30 (found 30 Dec, read in the code) **The document link on the staff leave calendar probably does not open**, because it is a plain link without the sign-in (`StaffLeaveCalendarPage.tsx`). Small. Not approved yet.
- [ ] NB-31 (found 30 Dec, read in the code) **Opening a medical exemption paper is not recorded.** Student leave papers are recorded (UD-54); these are not. Not approved yet.
- [ ] NB-32 (found 30 Dec, read in the code) **The parent and student attendance pages can show a different percentage from staff**, because they ignore approved corrections and count registers not sent yet. Not approved yet.
- [ ] NB-33 (found 30 Dec, read in the code) **A teacher can save marks in a register another teacher opened**, before it is sent (`AttendanceService.java`, `recordEntries`). The same department and right are still needed. Not approved yet.
- [ ] NB-34 (found 30 Dec) **An HOD who opens the timetable without choosing a section gets an error.** Reported by the build, not tried live. Not approved yet.
- [ ] NB-10 old library fines already marked paid at the library may still show as unpaid on the student's fee account. Needs a decision on old records.
- [ ] DASH-8 (wider than first thought, see 10.3 FIN-16: the complaints committee is hit too) Principals with only one role see no grievance cases. The database rule (SQL 143) needs a saved active role, and only switching roles saves one. Waiting for user.
- [ ] AUTH-C01 (confirmed) changing a password does not end the user's other sessions. `AuthService.java`, `changeTenantPassword`.
- [ ] API-SEC-001 any platform user who can see reports, including the Support Manager, can see a school's billed total. `PlatformReportController.java:196`.
- [ ] NB-5 (confirmed) the HR Manager may verify payroll but has no "Payroll run" tab, so cannot lock a month. `PayrollPage.tsx:45`.

**Other**
- [ ] UX-48 (confirmed) the "was" figure in a salary approval uses the previous version, even if that one was rejected. `ApprovalInboxService.java`.
- [ ] AUDIT-1 (confirmed) creating or retiring a salary template writes no audit record. `SalaryTemplateService.java`.
- [ ] FE-STUDENT-005 (confirmed) if saving guardian preferences fails, the guardian is already added, and the one-time password is not shown. Trying again sends the link a second time. `GuardianManagerModal.tsx`.
- [ ] NB-6 (confirmed) the usage window can show another school's usage. `TenantUsageModal.tsx` (FE-PLATFORM-024).
- [ ] NB-7 urgent notices send no extra alert. They only carry an "urgent" mark.
- [ ] SETUP-5 a community event can be changed from the school calendar. It then becomes a normal event and can no longer be marked complete. Waiting for user.
- [ ] SETUP-6 changing a staff bank approval record is refused with a wrong technical message (SQL 98). No data risk. Waiting for user.
- [ ] FN-58 (P2, partly fixed) a reload no longer signs the user out. Some lists, such as legal holds and notes, still look empty when loading fails.
- [ ] LEAVE-1 student leave: a half day counts as the first half; when a parent applies, only the approver is told. Check: a mentor can still reject past 2 days; a stand-in for a missing Principal may lack the approve right.
- [ ] TC-34 (P3) role history and the "Since" date are not shown on the user page.
- [ ] ARREARS-1 back-dating a salary into a paid month creates no arrears. Only a manual adjustment exists.
- [ ] CONC-1 college period timings: the last save wins, with no warning.
- [ ] NEW-DUES "Fee Reports" showed "No outstanding dues" while 9 invoices were overdue. A failed load now says so. Needs a live check and the screen name.

### 3.3 Small screen polish (P3)
- [ ] UX-11, 14, 15, 16, 17, 18, 19, 20, 22, 25, 26, 31, 32, 45, 46, 47 from the 23 Dec bug chart. **The chart text is not in this repository, so these could not be checked. The user needs to share the chart again.**
- [ ] Need a look on screen: roles list highlight (TC-16), subject messages and automatic code (TC-26), parent child selector (TC-18), "Read by" label (TC-23), staff status confirmation (TC-15, 25), withdraw confirmation (TC-14), substitutes count and Management leave balance (TC-19), admissions apply link (TC-24), library placeholder text (RT-73).
- [ ] Internal codes on screen, college words in schools, parent menu, date format, speed.
- [ ] "Principal: many UI breaking" (user, 22 Dec). Only one screenshot received, and that one is fixed. More screenshots needed.

### 3.4 Data and setup tasks
- [ ] Clean the test school "Claude Institution": wrong attendance sessions of 20 and 22 Dec (database refused, term locked; decided to leave), Aarav's Maths mark 1/50, calendar event "QA TEST event", draft timetable copy, ticket SUP-2026-4A7BE.
- [ ] Add rooms to the test school. "No room" and "Not assigned" come from missing rooms (TC-12, TC-30, FN-35).
- [ ] TC-31 the exam label in the calendar uses the exam cycle dates, not the paper dates. Check the dates of Unit Test 2.
- [ ] Create Aarav's sign-in account on the live site. **Do not do this without the user's approval.**
- [ ] DASH-9 dashboard figures with no data yet: driver routes (no driver linked) and HOD marks to approve. HOD marks now exist (batch 2) and show in Approvals, but the dashboard figure is not connected.

### 3.5 Left over from the 1 to 3 December live tests
Moved here from the old problem lists and test logs. 60 of 86 points there are fixed in the code. The rest:

**Platform, partly fixed**
- [ ] PM-5 the moving strip on the landing page draws every card twice.
- [ ] PM-9 both retention boxes start blank when creating a tenant.
- [ ] PM-15 the word "realms" still shows in security settings.
- [ ] PM-21 the tab strip scrolls but hides its scrollbar, so tabs look cut.
- [ ] PM-22 long labels in the bottom menu are cut.
- [ ] PM-25 old plans with no per-student type still count months only.

**Platform, needs a live look**
- [ ] PM-6 messages covering windows. PM-16 clear activation steps. PM-24 the old "not signed in" error on sessions. PM-35 double click.

**School, partly fixed**
- [ ] SM-31 "Lock term" can be pressed before choosing anything.
- [ ] SM-32 the support form still hints "Leave blank".
- [ ] SM-33 the word "campus" still shows in schools.

**School, needs a live look**
- [ ] SM-8 notice step in the setup guide. SM-9 Students filter. SM-11 errors on notes and legal holds. SM-13 exam menu. SM-14 exam cycles after a reload. SM-15 attendance window layout. SM-21 salary assignment and draft payroll. SM-28 data protection page.
- [ ] School Admin look and feel report (2 Dec), not checked again: choose class and student for results, permission picker for custom roles, "Load" buttons, "Contact your Admin" shown to the Admin, fee roles offered to teachers, long forms in steps. Phone size, light theme and other roles were not looked at.

**API**
- [ ] F6 (low) the engagement overview answers 204 when it is empty.
- [ ] Server errors never explained: salary assignment, notice draft, ID card list, and certificate issue (F7). Try each one live.

---

## 4. Built, needs a live check or retest

**Do this first:** run `.\dev-up.ps1`. It applies the waiting database changes (167 to 180 and any earlier ones) and restarts the backend.
Never build `api/` while the backend runs from the same folder. That caused the TC-30 timetable error.

### 4.1 Live checks by the team
- [ ] Scholarships (1 Jan, SQL 178, UD-60 to UD-62): create a scheme, pick students with a reason, send the list. Management approves. Each unpaid instalment goes down by an equal part, and an amount that cannot be used is shown. Send one list back and check the reason shows. Library fines, a student who left, and an instalment with an online payment still open are not reduced.
- [ ] Discount (1 Jan): ask from the Student account. Nobody approves their own. Once it is approved, the amount to pay goes down. A locked month is refused with a message.
- [ ] Late fee rules (1 Jan, SQL 179, UD-63): add a rule that starts today. Only fees due from today get it. Old fines do not change.
- [ ] Late fee waiver (1 Jan, SQL 179): ask from Late fees or the Student account, for all or part of the fine. After approval the fine goes down, and the nightly job does not add it back.
- [ ] Student account and receipts (1 Jan): open a student, compare instalments, account lines and payments with the paper record. Open, print and save a receipt as staff and as a parent.
- [ ] NB-27 (fixed 1 Jan, SQL 180, UD-59) with "count the off days in between" on, a new unpaid Friday to Monday leave cuts pay for 4 days. Pay never goes below zero. Old requests do not change.
- [ ] UI fixes of 1 Jan, already opened (read only) in the browser for 7 roles on laptop, tablet and phone, light and dark: no crash. Still to try by hand **with saving**: submit attendance, approve a staff check-in (STF-01), publish a community post and a comment (STF-02), collect a fee and open its receipt again, add a second library book without an ISBN, add a college subject, clear a profile box and save.
- [ ] Pop-ups: type something, then press Escape or click outside. It must ask "Close without saving?". A new password window must ask whether you copied it.
- [ ] Landing page on a laptop: the video play button, the password eye and the side menu button must work on the first click. The nav bar floats, with no slogan beside the logo.
- [ ] Platform screens were checked with made-up data only: archive and reactivate a customer, invoice payment reference, deletion decision.
- [ ] SQL 175 (already applied) sets the school attendance pattern to "teacher's choice". Check this is what each school wants.
- [ ] TCH-01, TCH-02 (fixed 31 Dec) marks entry: type a mark, choose another student. The box must be empty and a warning must name the first student. Change a mark in the class list without saving. "Send for approval" must stay off and name the student. After saving, the approver must see the new mark. "Reload class list" must ask before it removes unsaved marks.
- [ ] NB-1 (fixed 29 Dec) tenant settings: open one school, make the next one fail to load. Save must stay off, with "Try again".
- [ ] NB-2 (fixed 29 Dec) Data Protection window: switch schools. No request of the first school may show.
- [ ] First, one time: run `.\dev-up.ps1` (applies SQL 169 to 176). Then in Set up fees add an item such as "Library fine" with the type Library. A school that skips this collects fines in the library.
- [ ] LEDGER-1 (fixed 29 Dec) give fees to a student: the fee ledger shows the charges. Give them again: nothing is added. In a locked month the whole step is refused with a message. Old students' balances stay too low, because old records are not changed (UD-41).
- [ ] Hall tickets (UD-42, 29 Dec): a student with an overdue fee gets no ticket. A student whose next instalment is not yet due gets one. **In practice overdue fees now hold tickets; before, they never did.**
- [ ] NB-8 (fixed 29 Dec) return a late book: it always works. The fine goes to the fee account, or stays in the library with the reason.
- [ ] NB-9 (fixed 29 Dec) cancel a transport seat that has a fee: the charge is taken back.
- [ ] NB-12 (fixed 29 Dec, SQL 171) ask for a library fine waiver, then approve it: the fine and its fee charge are taken off. It goes to the same approvers as a fee discount (Management first). Principal approvals did not change.
- [ ] NB-13 (fixed 29 Dec) approve and reject a staff attendance correction and a staff bank account change. Both failed before. Nobody can approve their own.
- [ ] Study material (29 Dec, SQL 170): a teacher uploads a file for their subject. After the virus check the student and parent see it and open it. Another class does not see it.
- [ ] Syllabus (29 Dec): add one for a subject and year with a file. The student and parent see it.
- [ ] Hand in homework (29 Dec): a student hands in once. A second try is refused. The teacher marks it, and the student and parent see the marks and feedback.
- [ ] Homework status (29 Dec): the teacher marks students Completed, Pending or Not submitted. The family sees it.
- [ ] Subject groups (29 Dec, DEC-9): create a group, add students, give it a teacher.
- [ ] File access is tighter (29 Dec): a teacher opens learning files only for subjects they teach. A class teacher also opens those of their own class.
- [ ] College marks (29 Dec, SQL 172, COL-S3, UD-47): a teacher sends a paper. The HOD of that department approves, then the Principal, then it can be published. Another department's HOD does not see it. Send one back and check the reason shows. School marks work as before.
- [ ] Outside marks (29 Dec): the Examination Clerk picks a section, downloads the template, checks the file, then uploads. Try a wrong student code and AB for absent. The file itself is not kept or virus-scanned; only its name and the marks are saved.
- [ ] Exam rules and patterns (29 Dec): make a rule active, make a pattern with Theory and Practical, use it on a paper, enter marks by part. The total adds up by itself.
- [ ] University exams (29 Dec, publish added 30 Dec, UD-51): the Controller plans one exam for two colleges. A college cannot change it. Before "Publish" no student sees it. After it, students and parents of both colleges see the dates, and it is locked.
- [ ] NB-15 (fixed 30 Dec, UD-48) a held hall ticket: clear the fee, click Generate again, the ticket is released. A ticket already given stays given.
- [ ] NB-16 (fixed 30 Dec, SQL 173, UD-49) open a college of a university, choose who publishes results. With the Controller chosen, the College Admin is refused, and the other way round. The choice is refused when nobody is Controller.
- [ ] NB-17 (fixed 30 Dec, SQL 173, UD-50) standalone college without a Principal: Management decides college marks and a result withdrawal. With no Management person, the Governing Body Approver decides. With a Principal nothing changes.
- [ ] NB-18 (fixed 30 Dec, UD-58) a university's college: the College Admin publishes its own exam, then students and parents see the dates. The Examination Clerk cannot publish. A published exam cannot be changed or taken back.
- [ ] Unpaid leave (30 Dec, SQL 174, UD-52, NB-20): approve a leave with unpaid days. The payroll of that month cannot be sent until the HR Manager or School Admin confirms on "Unpaid leave". Nobody confirms their own.
- [ ] Off days between leave days (30 Dec, UD-53, NB-21): a school that works on Saturday counts Saturday. Turn "count the off days in between" on: a new Friday to Monday leave takes 4 days with a Saturday and Sunday off. Old requests do not change.
- [ ] Student leave list (30 Dec, UD-54): a class teacher sees dates and status only. The approver and the College or School Admin open the medical paper, and each view is in the audit log.
- [ ] Cancel leave (30 Dec): staff cancel their own before it starts, with a reason. After that the final approver cancels in Approvals, "Approved leave". The days come back and a linked substitute ends. Refused when that month's payroll is approved.
- [ ] Attendance rules (30 Dec, SQL 175, NB-22): set a minimum that starts next month. Today's stays in force until then. Set the school register to once a day: the teacher cannot choose half days.
- [ ] Attendance percentage (30 Dec, NB-23): a student without any sent register shows no percentage, is not on the shortage list and gets a hall ticket. Classes before the student joined do not count.
- [ ] Substitute teacher (30 Dec, UD-55, NB-19): assign one for a subject for one day, and one for a daily register. The substitute marks attendance on those days only. End one early.
- [ ] Online periods (30 Dec): switch a period online, type a link for a class day. The teacher and today's substitute press Join; a student types the class code. No meeting app is connected.
- [ ] Students at risk (30 Dec, SQL 176, UD-56, UD-57): the first calculation sends no alert. When a level changes, the parent, class teacher and mentor hear it once. Add a remark with and without "Share with family". **Set the limits before many registers are in,** because new limits can change many students at once.
- [ ] Exams page read-only (29 Dec): an HOD and a department teacher open Exams. They see their own department's papers and no edit buttons.
- [ ] Hall ticket status (29 Dec): the student and the parent see ready, held (with the reason) or not made.
- [ ] Results analysis (29 Dec): a teacher sees only own subjects and classes; the Principal sees all.
- [ ] NB-3 (fixed 29 Dec) approvals sent to "Principal" now reach the real Principal: result withdrawal, attendance upload and student record changes. Old waiting requests work too.
- [ ] NB-14 (fixed 29 Dec) a Controller of Examinations given the whole university opens exams and results of its colleges.
- [ ] Phone screens (29 Dec): marks page, exam patterns and results. No table is cut off. Dropdowns look the same as text boxes everywhere, so look at a few other pages too.
- [ ] NB-4, NB-11 (fixed 29 Dec) the fine shows as "Library fine" on Collect fees. After payment there it closes in the library.
- [ ] NOTIF-1 a click opens the right item, the count goes down, desktop alert works, the icon turns alerts on and off.
- [ ] MFA-SW-2 turn two-step login off, then sign in to the platform and one school with only a password.
- [ ] SETUP-4 sign in several times. Nothing may be blocked.
- [ ] CARD-6 make a design, issue a card and a certificate, print at 100%, scan the QR code.
- [ ] TPL-10 upload a card picture, save, issue two cards, print at 100%, scan both codes.
- [ ] TPL-11 user compares the original and the recreated Sunrise card.
- [ ] DASH-7 each role's dashboard with a real login.
- [ ] LOGO-1 School and College Admin add, change and remove the logo (SQL 167).
- [ ] COL-S1c college setup walkthrough: `postman/college-setup-walkthrough.postman_collection.json` (27 requests). Needs a fresh sign-in token from the user.
- [ ] COL-S1d, COL-UX1, COL-UX2 look of the college setup guide, sections and period timings: laptop height, light and dark.
- [ ] COL-S2 college approval ladder (SQL 163).
- [ ] COL-S4 student leave, college and school (SQL 164).
- [ ] SCHOOL-SAFE school screens still work after the college and leave changes. The code review is done and 688 school tests passed.

### 4.2 Retest by the tester
- [ ] **Class teacher report (26 Dec), fixed in code:** CT-01 to CT-23. Needs SQL 167 and 168. Check CT-20 (grievance receipt text) after CT-10 is live.
- [ ] **Tester PDF (26 Dec):** BC-1 to BC-10, BC-12, BC-13.
- [ ] **Exams bug log (25 Dec):** EX-01 to EX-23, EX-25 to EX-28, EX-27b, EX-27c, EX-Q1, DOC-1 to DOC-7, DOC-1b, staff ID clash. Needs SQL 161 and 162. Marks and publishing work only from the exam date, so test exams need dates of today or earlier. EX-24 is not a bug.
- [ ] **School bug chart (25 Dec):** BUG-03, BUG-04, BUG-05, UX-01, UX-05, UX-06, Accountant "Create user".
- [ ] **Round 7 (23 Dec), found fixed in the code on 29 Dec:** FN-48 notice audience, FN-52 publish wording, FN-54 student name on certificate requests, FN-55 who can be a delegate, FN-56 parent certificate list, FN-57 duplicate certificate requests (also check that the Principal is told).
- [ ] **Round 4 (23 Dec):** FN-10, FN-48 to FN-53, UX-05, 06, 08, 10, 12, 21, 34, 35, 42, 43, 44. Old notices must be created again.
- [ ] **Round 3 (23 Dec):** FN-10, FN-22, FN-26, FN-41 to FN-46, UX-29, UX-39, UX-40, UX-41.
- [ ] **22 Dec reports:** RT-02 to RT-05, TC-01, TC-02, TC-06, TC-07 with BLK-09 (publish results), TC-13, TC-14, TC-17, TC-19, TC-20, TC-22, TC-23, TC-27 to TC-30, CI-005, NEW-05, BLK-05 student list.

### 4.3 Steps to give the tester
1. **Grades:** Academic setup > Grading schemes > add bands > Make active.
2. **Marks:** the Subject Teacher fills a paper and clicks "Send for approval". The Class Teacher approves, then the Principal. Every section needs a class teacher, or it is "not sent".
3. **Allocate** a teacher to English Grade 2 first.
4. **Grade 1 A cards:** the Principal withdraws each card, then "Make draft report cards", then "Publish class".
5. **Wrong sessions of 20 and 22 Dec:** Attendance corrections > Cancel the whole session.
6. **NEW-08 salary:** retire "Teaching staff standard", create a template with basic 25,000 and HRA 40% only, then retire "Basic Pay". A back-dated salary (such as 1 Nov) can then be tried.
7. **BLK-05:** reload the page, choose the exam paper first, then the student list shows only that class (Grade 1 = 2, Grade 2 = 1).
8. **Tell the tester:** the school must add holidays itself (25 Dec); Kabir's wrong mark is gone, with no audit record of who removed it (TC-05); the temporary password stays visible until first sign-in by design.

---

## 5. Done

### Confirmed by the tester
- **Sign-in and people:** student login, Parent Meena, BLK-01 ID card.
- **Fees:** BLK-03 and BLK-04 cash payment, NEW-01 fee reports, UX-NEW-04 parent fees, CI-014 rounding, parent receipt.
- **Payroll:** BLK-07, BLK-08.
- **Exams and attendance:** BLK-02 date guard, BLK-05 subject refusal, BLK-06 Principal approval, UX-NEW-01 exam dates, NEW-02.
- **Other:** CI-026 certificate check, in-app messages, BUG-01, BUG-02, UX-02, UX-03, UX-04 (25 Dec chart).

### Built and tested by the team
- **Setup:** SETUP-1 to SETUP-3, MFA-SW-1, API limits (SQL 166), new-computer setup.
- **ID cards and certificates:** CARD-1 to CARD-5, CARD-7 to CARD-11, TPL-1 to TPL-9.
- **Dashboards:** DASH-1 to DASH-6, DASH-10, DASH-11, PDF-PR-1.
- **College:** COL-S1a, COL-S1b.
- **December QA round:** NEW-06, CI-001, 002, 003, 007, 008, 011, 012, 018, 019, UX-18, 20, 21, 22, 23, 24, 28, 32, PDF-SA-1 to 5, PDF-AG-1 to 3, PDF-ST-2, PDF-ST-3, ST-1.
- **Old findings now fixed:** SEC-01, SEC-02, SEC-03 (activation is now audited, checked 29 Dec), SEC-08, PERF-01, PERF-02, PERF-04.

---

## 6. Decisions needed

### 6.1 From the user, about features
- [ ] **From the UI audit (1 Jan):** show the requester's name on approval cards (needs a server field); how many days a library loan lasts by default; which university roles a school should see; keep one or both check-in location forms; hide the payment provider choice from parents (SF-44); shorten the landing page (PLT-11); brand colours on the WhatsApp and Telegram share buttons; menu entries that open partly refused pages for the Vice Principal, Management and mentors.
- [ ] **S-13 send back for correction:** you approved it on 16 Dec, but it conflicts with TPA-16 ("reject and submit again"). Keep TPA-16, allow it only for leave and marks, or replace the rule? (TPA-21)
- [ ] **MFA-SW-3** turn two-step login on before go-live? The specification says it is mandatory (D1 NF-09).
- [ ] **DASH-12** should the 3 office staff roles handle certificates and ID cards?
- [ ] **TPL-12** the parents' permission rule for children's photos, before go-live.
- [ ] **FN-19, FN-37, FN-38, FN-59, UX-31** from the 23 Dec bug chart. **FN-47** selfie screen: ask the developer.
- [ ] **Study material rights:** School Admin and College Admin have no study material right. Management can see the list but not open the files. An HOD can only list subject groups. This may conflict with "top post holds all authority". Give them the rights, or keep it so?
- [ ] **Homework compliance:** it counts only work handed in online, so a school that marks homework by hand shows 0%. Count the teacher's marks too?
- [ ] **University exams:** may college staff choose the invigilators?
- [ ] **Undo publish for exam dates** (asked 30 Dec): today nobody can change or take back published dates. Add an undo for the person who may publish, only until the first hall ticket or mark?
- [ ] **NB-24 to NB-37** (NB-24 and NB-25 asked 30 Dec; NB-27 is done): fix these small faults before batch 5?
- [ ] **Unpaid leave stand-in** (30 Dec, built, not in UD-52): if nobody else holds the right, Management, the Admin or the Principal may confirm, so payroll is never stuck. Keep it?
- [ ] **Risk at the start of a year** (30 Dec): with 2 classes held, one absence already gives "Critical". Wait until a number of classes is held, for example 10?
- [ ] **Passing a paper with parts:** pass on the total only (today), or in each part too?
- [ ] **Vice Chancellor and exam rules:** the authority list gives this right, but it is not given yet. Give it?
- [ ] **Late cutoff:** is a person arriving exactly at the cutoff present or late? The code says present (`StaffAttendanceEndOfDayJob.java:205`). Confirm that is what you want.
- [ ] **Class teacher and mentor approve leave without a role grant.** Needs an entry in the decision log.
- [ ] **College ladder open points:** see TPA-23 in `docs/GOVERNANCE_DECISION_LOG.md`. The salary view point is already closed there.
- [ ] **Automatic full-journey tests:** give them their own Platform Owner login with two-step login, or run the 24 steps by hand? Remove any test login before production.

### 6.2 From management, before go-live

1. **Hosting (C12):** production domain, wildcard DNS, TLS certificates and renewal, reverse
   proxy or CDN, trusted proxy chain, storage backend. See `docker/PRODUCTION_TENANT_ROUTING.txt`.
2. **Security (C12, C6):** which KMS or secrets manager, who holds the keys, rotation and recovery.
   Bank account numbers need approved encryption before going live. Run the bank-encryption
   backfill only after an approved backup and change window.
3. **Virus scanner (C12, C3):** how ClamAV is deployed, who owns it, its network path and updates.
   Until then uploads stay `PENDING`.
4. **Backups (C12):** a named owner, where backups go, encryption, retention, continuous WAL/PITR,
   and a restore drill.
5. **Monitoring (C12):** log and metrics backend, alert thresholds, paging, and on-call contacts.
6. **DPO / Legal (C12):** retention schedule, lawful basis and notices, children's-photo consent
   wording, legal-hold lifecycle, data-request deadline (DSR SLA), load-test limits.
7. **Event reminders (C12):** does "reminder" mean 24 hours before, or the day before by local
   date? Code now uses a 23–25 hour UTC window.
8. **Finance (C12, C16):** a refund or account-credit process for paid or part-paid library and
   transport charges. Code now blocks reversing any charge once a payment is applied.
9. **Fee heads (C16):** which fee-head category and structure library and transport charges use.
10. **Room rules (C7):** migration 65 says room capacity must be 1–10,000. Migration 80 allows
    empty or 0. 65 wins for now. Old rooms have no `name`/`kind` until an Admin sets them, so
    room-kind scheduling skips them. `room_type` and `kind` use different word lists.
11. **Promotion rules (C15):** the exact shape of `program_rule_set.rules`. Code only reads simple
    pass-percentage keys, not subject-wise or attendance rules.
12. **Certificates (C15):** is a saved PDF copy of each certificate needed? Today it is printed only.
13. **Teacher marks due (C17):** is there a due date? Today the feed lists DRAFT and REJECTED marks.
14. **Bell schedule defaults (C2):** short primary day is 6 periods × 35 minutes, lunch after
    period 3, start 08:00, Monday–Friday. Confirm these defaults.
15. **Student checklist (C3):** default checklist items are optional. Confirm which must be required.
16. **Payroll owner approval (C6):** `PAYROLL_APPROVE_TOTALS` stays locked for owner posts.
    Decide the governance boundary.
17. **Principal approver (C9, C13):** each institution must map `approver_for_principal_role` to
    its real Owner post, or Principal requests are blocked.
18. **API request limits (OD-77, SEC-V4-12), added 2026-12-08:** `ApiRateLimitFilter` limits every
    API call. Proposed numbers per minute: signed-in user 300 reads / 60 writes; no sign-in, per
    network address 60 reads / 20 writes (`app.rate-limit.api.*`). Decide the real numbers. Open points:
    (a) a school where everyone shares one public IP may hit the per-address limit of
    `ApiRateLimitFilter` at sign-in time. The `RateLimitService` part is DECIDED (user, 26 Dec):
    sign-in 20 per account and 300 per address per 15 minutes, bulk import 30 per person per hour.
    The other per-address numbers were raised in the same approved plan;
    (b) counters are in memory per API instance, so several instances need Redis;
    (c) DONE 26 Dec: every `RateLimitService` caller now uses `ApiRateLimitFilter.clientIp`. Before
    SQL 166 the counter of SQL 97 never refused anyone, so these limits only work once 166 is applied;
    (d) edge protection (Cloudflare rate-limit rule, Turnstile, nginx `limit_req`) is not set up.
19. **Platform points left open in the platform plan:** how long data is kept (OD-06); what usage is
    billed and how (OD-42, OD-70, OD-73); backup warning limits (OD-63); moving a tenant to another
    region and the migration tool (OD-11, OD-60); support access per module (OD-79); proof that a
    school owns its custom domain (P9); support ticket categories (OD-15); the feature list per
    module (OD-43); who asks for a retention change (OD-130); security incidents (OD-137).
20. **Log and idempotency points:** OD-39 and OD-59, see section 10.1.

---

## 7. Decisions made

**All decisions already made are in one file: `docs/GOVERNANCE_DECISION_LOG.md`.** Do not write them here.
When a decision from section 6 is taken, add it to that file and remove it from section 6.

---

## 8. Go-live

### 8.1 Production setup
- [ ] Domain, wildcard DNS and HTTPS certificate (P1 in `docker/PRODUCTION_TENANT_ROUTING.txt`).
- [ ] Reverse proxy that serves the app and API from one address, with port 8080 private (P2).
- [ ] Check routing items P3 to P10 on a staging server. Their code is done. Existing Keycloak realms still need their redirect addresses updated (P7).
- [ ] A running ClamAV virus scanner that the API can reach. Without it uploads wait or are refused.
- [ ] Backups with a named owner, and one restore test using `docs/RESTORE_DRILL_CHECKLIST.md`.
- [ ] Monitoring, alerts and on-call contacts.
- [ ] Keys and secrets store. Encrypt bank account numbers before go-live, only after an approved backup.
- [ ] Object storage for files. Local disk is a temporary stand-in.
- [ ] Shared counters (Redis) and sticky routing if more than one API server runs.
- [ ] Remove test-only accounts.
- [ ] GitHub settings and release controls: branch protection, Dependabot, a test coverage baseline, SBOM. Rules in `docs/ENGINEERING_RULES.md`.
- [ ] Change any real password written in `docs/EDU360_Master_Collection.postman_collection.json`, then replace it there with a variable.

### 8.2 Not connected or not finished
- [ ] Email and SMS provider. Reset emails, invitations, fee reminders and parent notices do not go out. The Product Owner put this on hold.
- [ ] Sign-in sheet PDF shows Indian-language names as `?`.
- [ ] No endpoint to renew a tenant.
- [ ] Community: event fees are not built. Automatic reminders are built. The student-tag picker is not tested.
- [ ] College portals: subject-group attendance (with COL-S5). Mentor assignment exists. Check who can edit college goals.
- [ ] ID card replacement needs a typed receipt number. There is no receipt picker.
- [ ] Year-end: rollover does not fill `academic_year_rollover_item`. The admission fee link to the main ledger is not checked.
- [ ] Figures per college for a university owner. Needs institution scope (Foundation Item 7). Do not set scope to `ALL`.
- [ ] Design-system pass over all screens, including `BillingEstimateShareModal`.
- [ ] Scheduled jobs need an active SYSTEM user in each tenant. Test this for new and old tenants.
- [ ] Rows marked `REVIEW_REQUIRED` in `app.leave_balance_duplicate_report` block leave credits until an Admin fixes them.
- [ ] An email can be sent twice if the server stops right after the provider accepts it. An idempotency key at the provider would fix it.
- [ ] Attach a file to any record. Only some records can have files.
- [ ] Alerts inside the app for timetable publish, assignment publish and absence, and for a request an HOD may not approve for themselves. Open since Sprint 2; check in the code what is left.
- [ ] Timetable: publishing by class, teacher or room, and version history, are not confirmed. Do not add buttons until the server supports them.
- [ ] Review of missing action codes (section 11.1).
- [ ] Audit screens do not link to the support session. The ticket and session are saved in the record.

---

## 9. Testing still to do

- [ ] Run `sql/run_all.sh` on a new database and save the result. On 26 Dec one note said it stopped at 109t, 110t, 111 and 126, and a later note said it passes. Confirm.
- [ ] Apply all database changes to a copy of real data. Run each rollback, then apply again. Check 65 then 80 both ways, and 101.
- [ ] Run the `*IT` classes on the live stack. The normal build does not run them, and they are the only real tests of tenant separation.
- [ ] Full school and college journey, 24 steps each: `docs/LIFECYCLE_ACCEPTANCE_CHECKLIST.md`. The automatic version needs a Product Owner login that works with two-step login, `EDU360_C11_RAZORPAY_WEBHOOK_SECRET`, `EDU360_C11_DPO_USERNAME`, `EDU360_C11_DPO_PASSWORD`, and a fake clock for library fines.
- [ ] **Tenant and parent privacy:** tenant A sees nothing of tenant B. A parent cannot reach another child by changing an ID. Community photos need consent.
- [ ] **Money:** a library fine posts once, and a waiver reverses it. Check half day, loss of pay and mid-month joiner. A locked month refuses changes. Also ledger, reversals, transport charges and No-Dues on a real database.
- [ ] **Salary privacy:** payslips and bank accounts are visible only to the owner and approved roles. Platform staff see nothing. Every view is audited.
- [ ] **Self-approval:** nobody approves their own fee, payroll, post, event, correction or bank change.
- [ ] **Scheduled jobs:** run each one twice. The second run must change nothing. Use the school's time zone.
- [ ] **Browser check per role:** light and dark, phone width, short laptop height, plain wording.
- [ ] Load test (scripts are written, not run), accessibility check (keyboard, screen reader, contrast), full secret scan.
- [ ] Own-data checks: every new student, parent or staff endpoint needs a test that a person sees only their own data.
- [ ] Re-run the API check. On 1 Dec, 286 of 887 requests were real failures and 331 were test mistakes. Many fixes came later. Use `docs/EDU360_Master_Collection.postman_collection.json`.

---

## 10. Audit findings

### 10.1 Security and speed audit (17 Nov 2026), checked again 29 Dec
- [ ] SEC-06 (Medium) no CSP, HSTS or Referrer-Policy is set in `SecurityConfig.java`. Decide if the proxy sets them.
- [ ] SEC-07 (Low) `TenantManagementService.java` and `TenantRoutingDataSource.java` still build `SET app.tenant_id` by joining text. Use `set_config` with a parameter.
- [ ] SEC-04 (Low) two filters allow `/api/auth` paths only, not `/v1`. This blocks too much, not too little.
- [ ] PERF-05 calendar and grading lists return everything, without pages.
- [ ] PERF-08 search waits for typing to stop on the Staff page only.
- [ ] PERF-09 the proxy plan has no cache rule for app files.
- [ ] PERF-07 (partly) the shared table shows pages of rows. Very long lists are not virtual.
- [ ] Not confirmed: SEC-05 (generic staff name), PERF-03.
- [ ] Decisions: OD-39 (how long idempotency records are kept), OD-59 (one log row per list or per profile), and use of scope `ALL` during tenant setup.

### 10.2 Frontend audit (Dec 2026), checked again 29 Dec

All 240 entries were compared with today's code: **84 fixed, 114 open, 29 partly fixed, 13 not a bug.** (3 more fixed with batch 4 on 1 Jan.)
The table leaves out 6 entries that repeat another one, so it has 140 rows.

- Rows marked "confirmed" in section 3.2 were checked twice. The others were checked once, by reading code.
- Many rows are the same kind of fault: a slow answer for an old choice replaces the new one. One shared fix could close most of them.
- The original long report is in git: `git show ba6d19617:docs/FRONTEND_AUDIT_SPRINT3.md`.
- 16 small files (helpers and config) were never audited.

**High (13)**

| ID | Status | Where | Problem |
|---|---|---|---|
| API-SEC-001 | Open | `PlatformReportController.java:196` | Any report viewer sees any tenant's billed total, including Support Manager, who is barred from revenue reports. |
| FE-BILLING-005 | Open | `PlansView.tsx:624` | Simplified local quote is still used when the server returns 404. |
| FE-BILLING-007 | Partly | `CreatePlanModal.tsx:173` | Estimate matches server's monthly calculation, but plan card says "/ year flat fee" (PlansView.tsx:42). |
| FE-PAYROLL-001 | Partly | `PayrollPage.tsx:139` | Main load is guarded; payroll preview and salary history can still show the previous institution. |
| FE-PLATFORM-015 | Open | `PlansView.tsx:531` | Clearing all items or modules is not saved; unticked modules also stay on. |
| FE-PLATFORM-019 | Open | `PlatformDetailPages.tsx:84` | Late answers are not ignored; affects direct jumps between tenants only. |
| FE-PLATFORM-021 | Open | `CreateTenantModal.tsx:119` | Old plan is kept when no name matches; plan list is not filtered by type. |
| FE-PLATFORM-025 | Open | `TenantDataProtectionModal.tsx:58` | Deletion confirmation for one tenant can stay on screen under another tenant. |
| FE-PLATFORM-028 | Open | `TenantSettingsModal.tsx:97` | If settings fail to load, previous tenant's values can still be saved. |
| FE-SEC-002 | Open | `tokenStorage.ts:7` | Both login tokens are still in sessionStorage, readable by scripts; needs secure cookies. |
| FE-STAFF-001 | Open | `StaffAppraisalPage.tsx:42` | Institution change keeps the old cycle and submission; late answers are not ignored. |
| FE-STUDENT-001 | Open | `StudentDirectoryPage.tsx:651` | Direct jump between students keeps old record and draft; late answers are not ignored. |
| FE-USERMGMT-001 | Partly | `GuardianManagementPanel.tsx:67` | Status panel is guarded; guardian and document panels still accept late answers. |

**Medium (100)**

| ID | Status | Where | Problem |
|---|---|---|---|
| FE-APPROVAL-002 | Partly | `InstitutionSetupPages.tsx:5576` | Server refuses bulk rejects (ApprovalDelegationService:442), yet screen still offers Reject all. |
| FE-APPROVAL-003 | Open | `InstitutionSetupPages.tsx:5395` | Bulk success clears selection but never calls fetchInbox. |
| FE-ARCH-001 | Open | `InstitutionSetupPages.tsx:1` | File now 6257 lines, all pages in one. |
| FE-BILLING-002 | Open | `estimateExportUtils.ts:462` | Export still invents tier, campus and term when scope missing. |
| FE-BILLING-003 | Open | `estimateExportUtils.ts:574` | Tax amount and rate never drawn in exports. |
| FE-BILLING-004 | Open | `estimateExportUtils.ts:275` | Fixed 1754px canvas, no pagination. |
| FE-BILLING-006 | Open | `PlansView.tsx:325` | Lines list every plan; total counts only recommended plan. |
| FE-CSS-001 | Open | `LandingPage.css:1` | Stylesheet now 2706 lines with layered overrides. |
| FE-DATA-003 | Open | `ResultsAndMarksheetPage.tsx:487` | Changing exam or admission number still leaves the old marksheet on screen. |
| FE-DATA-004 | Open | `MeritListGenerationPage.tsx:122` | If a list fails to load, the previous ranking stays under the new selection. |
| FE-DATA-006 | Open | `LibraryCatalogPage.tsx:140` | Late answer can show copies of the previously chosen book. |
| FE-DATA-007 | Open | `TransportRoutePage.tsx:214` | Removing then adding a stop can still give two stops the same order. |
| FE-DATA-008 | Open | `CommunityPage.tsx:267` | Retry after a tag failure uploads and adds the photo again. |
| FE-DATA-009 | Open | `RoleWorkspace.tsx:201` | Same role at another school does not trigger reload of dashboard figures. |
| FE-DATA-013 | **Fixed** (1 Jan) | `FeePaymentPortalPage.tsx:167` | Failed lookup clears the receipt; editing the reference still leaves the old one. |
| FE-DATA-014 | Open | `AddMasterEventModal.tsx:41` | A chosen session is kept after the session list changes. |
| FE-DATA-015 | Open | `AddProgramModal.tsx:34` | A chosen department is kept after the institution's department list changes. |
| FE-ERROR-007 | Partly | `InstitutionSetupPages.tsx:3071` | Year and semester are fixed; curriculum version can still report a saved item as failed. |
| FE-GOV-001 | Open | `GrievanceCaseManagementPage.tsx:467` | Assignment and hearing share one notes box; disciplinary status save also sends unsent action notes. |
| FE-GOV-002 | Open | `GrievanceCaseManagementPage.tsx:163` | Late answer for an earlier case can replace the open case, on both pages. |
| FE-LANDING-001 | Open | `LandingPage.tsx:381` | Effect handles switch flag but never opens the selector after mount. |
| FE-LIVE-001 | Open | `liveSocket.ts:onclose` | Code 4401 with no access token never refreshes or reconnects. |
| FE-MOD-001 | Open | `CommunityPage.tsx:526` | All moderation rows still share one reason box. |
| FE-PAYROLL-002 | Open | `PayrollPage.tsx:144` | Preview and payslips written without checking month or institution. |
| FE-PAYROLL-003 | Open | `PayrollPage.tsx:165` | Salary history has no stale-staff guard. |
| FE-PAYROLL-005 | Open | `PayrollPage.tsx:109` | Staff list not institution filtered; only first 100. |
| FE-PAYROLL-006 | Open | `PayrollPage.tsx:416` | Generate and refetch share one catch; refresh failure reads as failed generation. |
| FE-PERF-003 | Open | `AdmissionEnquiryPanel.tsx:78` | Choosing a cycle still reloads all cycles and enquiries. |
| FE-PERF-004 | Open | `LibraryCatalogPage.tsx:126` | Each letter typed in search still reloads all library lists. |
| FE-PERF-007 | Partly | `InstitutionSetupPages.tsx:1588` | Sessions and weekly rules load once; calendar events still load twice. |
| FE-PERF-009 | Open | `InstitutionSelectorModal.tsx:41` | Still downloads whole public directory, then filters in browser. |
| FE-PERF-010 | Open | `notificationsApi.ts:pendingApprovalCount` | Still downloads approval inbox on every poll to count it. |
| FE-PLATFORM-001 | Open | `platformOpsService.ts:411` | Polls global latest run; may return an earlier run at once. |
| FE-PLATFORM-003 | Open | `InvoicesView.tsx:378` | getTenants default returns first 50 only. |
| FE-PLATFORM-005 | Open | `EntitlementEditor.tsx:toggle` | Turning module off keeps pending feature overrides in payload. |
| FE-PLATFORM-006 | Partly | `AuditLogView.tsx:100` | Overview fixed; audit filter still loads only 100 tenants. |
| FE-PLATFORM-013 | Open | `ProductOwnerDashboard.tsx:175` | Unbounded Promise.all provisioning lookups; also PlatformAdminDashboard.tsx:27. |
| FE-PLATFORM-014 | Open | `PlansView.tsx:365` | Allocation counts use first 50 tenants. |
| FE-PLATFORM-016 | Open | `PlansView.tsx:539` | 404 on component save still swallowed, success shown. |
| FE-PLATFORM-017 | Open | `PlansView.tsx:544` | Empty selection not sent; failed feature update silently ignored. |
| FE-PLATFORM-018 | Open | `PlatformDetailPages.tsx:86` | Searches only first 200 tenants. |
| FE-PLATFORM-020 | Partly | `RoleEditorModal.tsx:48` | Base change filters locked actions; applying a template does not. |
| FE-PLATFORM-022 | Partly | `TenantSettingsModal.tsx:141` | Creation validated; settings limits accept negatives, retention reason not trimmed. |
| FE-PLATFORM-024 | Open | `TenantUsageModal.tsx:fetchUsage` | Old usage rows kept and late responses not discarded. |
| FE-PLATFORM-026 | Open | `TenantsView.tsx:354` | Register loads first 50 tenants only. |
| FE-PLATFORM-027 | Open | `TenantsView.tsx:671` | Spaces-only archive reason sent as undefined. |
| FE-PLATFORM-030 | Open | `TenantsView.tsx:372` | Gate count still hard-coded from trial state. |
| FE-SEC-005 | Partly | `useNotifications.ts:refreshNotifications` | Cleanup resets dedupe, but old tenant's in-flight response still writes store. |
| FE-SEC-010 | Open | `TenantDataProtectionModal.tsx:74` | No tenant or tab check before writing responses. |
| FE-SEC-013 | Open | `MyPayslipsPage.tsx:23` | No stale-response guard or row clearing on tenant change; low practical risk. |
| FE-SEC-014 | Open | `TransportRoutePage.tsx:113` | Late manifest response can show after institution changes. |
| FE-SEC-019 | Open | `PlatformDetailPages.tsx:84` | No request guard; admin, setup and usage not cleared on tenant change. |
| FE-SEC-020 | Open | `GrievanceCaseManagementPage.tsx:163` | Grievance openCase and disciplinary open accept late responses for other case or institution. |
| FE-SEC-021 | Open | `StaffLeaveApplicationPanel.tsx:194` | Changing leave type keeps the uploaded document reference. |
| FE-SECURITY-002 | Open | `CreateCustomRoleModal.tsx:181` | Unheld permissions are not locked on screen; server still refuses them. |
| FE-SECURITY-004 | Partly | `landingApi.ts:toEmbeddableVideoUrl` | Bad schemes blocked; any http host still framed, iframe lacks sandbox. |
| FE-SECURITY-009 | Open | `SecurityPolicyView.tsx:117` | Saving or editing policy keeps old realm preview applyable. |
| FE-SECURITY-010 | Open | `SecurityPolicyView.tsx:169` | Success message shown regardless of failed realms; warning shown below. |
| FE-SECURITY-011 | Open | `platformAccess.ts:usePlatformAccess` | Static role actions granted until server permissions arrive. |
| FE-STAFF-002 | Open | `StaffImportModal.tsx:59` | Old import job stays after closing or changing institution. |
| FE-STAFF-004 | Open | `StaffOnboardingChecklistPanel.tsx:31` | Late answer for another staff member can replace the current checklist. |
| FE-STAFF-005 | Open | `InstitutionSetupPages.tsx:953` | Selected section and staff IDs not cleared when active institution changes. |
| FE-STAFF-006 | Open | `staffService.ts:177` | Fixed limit 100; cursor and hasMore never used. |
| FE-STATE-002 | Open | `ResultsAndMarksheetPage.tsx:166` | Late answer from the previous institution can replace the new lists. |
| FE-STATE-003 | Open | `TimetableGridView.tsx:290` | Late answer for old filters can replace the current timetable. |
| FE-STATE-005 | Partly | `TransportRoutePage.tsx:71` | Permission dependency is fixed; late stops from another route can still appear. |
| FE-STATE-006 | Partly | `EngagementPanels.tsx:304` | Panels now ignore late answers; the on/off switch still does not. |
| FE-STATE-008 | Open | `CommunityPage.tsx:104` | Late answer from the previous institution can replace the current feed. |
| FE-STATE-010 | Open | `CertificateRequestPage.tsx:86` | Certificate and ID card pages still accept late answers from the previous institution. |
| FE-STATE-012 | **Fixed** (1 Jan) | `StudentFeeInvoicesPage.tsx:66` | Payment page is guarded; own-invoices page can still show the previous student's invoices. |
| FE-STATE-013 | Open | `FeeStructureManagementPage.tsx:62` | Late answer from the previous institution can replace fee options and structures. |
| FE-STATE-014 | Open | `StaffInvoiceList.tsx:36` | Late answer can show invoices from an earlier search or institution. |
| FE-STATE-015 | Open | `AcademicSchedulePanel.tsx:114` | Late answer from the previous institution can replace years, periods and rooms. |
| FE-STATE-016 | Open | `PromotionWorkflowPanel.tsx:47` | Switching runs keeps the old preview; late answers are not ignored. |
| FE-STATE-019 | Open | `InstitutionSetupPages.tsx:4866` | fetchLocks has no request guard; old institution response can overwrite list. |
| FE-STATE-022 | Open | `StaffLeaveCalendarPage.tsx:load callback` | No request guard on month or filter changes. |
| FE-STATE-023 | Open | `StaffLeavePolicyPage.tsx:315` | Policy and leave type responses written without any stale check. |
| FE-STUDENT-006 | Partly | `StudentImportModal.tsx:297` | Tenant switch impossible in session, but close keeps old import state. |
| FE-SUPPORT-003 | Partly | `useSupportSession.ts:66` | Malformed expiry handled; missing expiry still counts as support mode (axios.ts:93). |
| FE-USERMGMT-003 | Partly | `BulkUploadModal.tsx:83` | URLs revoked and close resets; FileReader result still unguarded. |
| FE-UX-014 | Open | `StudentDirectoryPage.tsx:654` | Student and guardian loads have no stale-response guard. |
| FE-UX-017 | Partly | `CheckInLocationSettingsPage.tsx:128` | Institution config load unguarded; other loaders are tenant-only, low risk. |
| FE-UX-018 | Partly | `InstitutionSetupPages.tsx:2725` | Structure loader guarded; locks, events and weekly rules not. overlaps FE-STATE-019 |
| FE-UX-020 | Partly | `CertificateRequestPage.tsx:86` | Lists cleared on switch; late responses still written, also IdCardManagementPage.tsx:92. |
| FE-UX-022 | Partly | `AttendanceOversightPage.tsx:82` | Rows cleared on switch; loaders still accept late responses, also shortage page. |
| FE-UX-023 | Open | `StudentRecordsCorrectionPage.tsx:67` | Late responses can refill students or notes; corrections list not cleared. |
| FE-UX-024 | Open | `ResultsAndMarksheetPage.tsx:188` | Exam, publication and marksheet responses unguarded. |
| FE-UX-026 | Open | `TimetableGridView.tsx:290` | Slot load has no stale-response guard. |
| FE-UX-027 | **Fixed** (1 Jan) | `StudentFeeInvoicesPage.tsx:66` | Portal invoices guarded; own-invoice page and receipt lookup still accept late responses. |
| FE-UX-029 | Open | `FeeStructureManagementPage.tsx:62` | Setup and structure loaders still accept late responses from earlier institution. |
| FE-UX-033 | Open | `InvoicesView.tsx:561` | Late invoice lines can show under another invoice. |
| FE-UX-041 | Open | `useActiveInstitutionId.ts:6` | Cached institution never cleared after a new institution is created. |
| FE-UX-044 | Open | `RolldownOverrideModal.tsx:123` | Switching to Approval keeps WITHHOLD selected; submit does not block it. |
| FE-UX-045 | Open | `InstitutionAdminPages.tsx:117` | Institution list and readiness loads have no stale-response guard. |
| FE-UX-046 | Open | `CreateCustomRoleModal.tsx:54` | Earlier template lookup can overwrite the newer selection. |
| FE-UX-047 | Partly | `InstitutionAdminPages.tsx:757` | Status and sensitivity shown; no holder count column or status/sensitive filters. |
| FE-UX-048 | Open | `roleAssignmentService.ts:93` | No separate activate operation for custom roles; scope decision needed. |
| FE-UX-049 | Open | `PersonRolesCard.tsx:41` | Assignment is institution scope only, with no effective date inputs. |
| FE-UX-050 | Open | `InstitutionSetupPages.tsx:5581` | Bulk "Reject all" still offered; server refuses it. |
| FE-UX-051 | Open | `approvalDelegationService.ts:189` | Only own delegations listed; no admin view-only screen. |

**Low (18)**

| ID | Status | Where | Problem |
|---|---|---|---|
| FE-A11Y-004 | Partly | `ActionMenu.tsx:55` | Closes on focus leaving; opening still does not focus first item. |
| FE-DS-001 | Partly | `components.css:2183` | Some duplicates remain, mainly page-header, empty and error state rules. |
| FE-GOV-003 | Open | `HearingMinutesModal.tsx:15` | Saved minutes stay in the box when reopened. |
| FE-PERF-005 | Open | `LibraryCatalogPage.tsx:93` | Each search keystroke still reloads all library data. |
| FE-PERF-006 | Open | `GrievanceCaseManagementPage.tsx:89` | User directory still fetched in review mode. |
| FE-PERF-006 | Partly | `InstitutionSetupPages.tsx:1538` | Session requests deduplicated; local events still loaded by two effects. |
| FE-PLATFORM-031 | Open | `TenantsView.tsx:972` | Column says "Last updated" but shows created date. |
| FE-SEC-015 | Open | `ReportsView.tsx:35` | Still fetches tenants, invoices and tickets for every report. |
| FE-SEC-016 | Open | `platformAccess.ts:83` | Support ticket permission still opens the tenant directory. |
| FE-STAFF-001 | Open | `StaffPicker.tsx:45` | Old search results stay selectable while new search is pending. |
| FE-STATE-001 | Open | `AttendanceCorrectionRequestPage.tsx:130` | Incomplete scope clears rows but never resets loading. |
| FE-STATE-017 | Open | `StepInHistoryPanel.tsx:45` | Hidden flag never reset when tenant changes. |
| FE-STATE-024 | Open | `YearEndOperationsPage.tsx:280` | Session refresh after rollover has no institution check. |
| FE-UX-001 | Open | `BackupCodesSection.tsx:42` | Closing discards codes without confirmation and reports done. |
| FE-UX-003 | Open | `IdCardManagementPage.tsx:307` | Still treats null from noopener window.open as popup blocked. |
| FE-UX-009 | Partly | `tokens.css:240` | Content width still 1440 versus 1280 guide, awaiting owner decision. |
| FE-UX-037 | Open | `UserSecurityPanel.tsx:13` | Edit and security buttons not gated by individual permissions. |
| FE-UX-040 | Open | `components.css:1` | Many non-standard breakpoints remain (480 to 1100 px). |

**Not rated (9)**

| ID | Status | Where | Problem |
|---|---|---|---|
| AUTH-C01 | Open | `AuthService.java:690` | Password change does not end the user's other sessions. |
| FE-CHECKIN-003 | Open | `CheckInLocationSettingsPage.tsx:122` | Late load or save can show another institution's location settings. |
| FE-STUDENT-002 | Partly | `StudentDirectoryPage.tsx:174` | Picker ignores late results but keeps old rows; directory load unguarded. |
| FE-STUDENT-003 | Open | `StudentAcademicTabs.tsx:29` | Loader has no stale guard and keeps previous student's data. |
| FE-STUDENT-004 | Open | `StudentFeesTab.tsx:61` | No stale guard; previous student's invoices can appear. |
| FE-STUDENT-005 | Open | `GuardianManagerModal.tsx:53` | Retry after preference failure links the guardian again. |
| FE-USERMGMT-002 | Open | `CreateStudentModal.tsx:73` | Slower institution request can overwrite newer sections and sessions. |
| FE-USERMGMT-005 | Partly | `StudentFamilyImportModal.tsx:52` | Poll stops on unmount and close blocked while busy; file read unguarded. |
| FE-USERMGMT-006 | Open | `UserManagementPages.tsx:105` | No request guard or clearing on tenant/scope change; same as FE-SEC-017 |

### 10.3 UI and UX audit with live tests (30 Dec 2026)

Six areas were read in code, then tried in a browser on a copy of the local database: QA School 1201, QA College 1201, and platform screens with made-up answers. **Fixed on 31 Dec and 1 Jan (the user approved all): 267 rows fixed, 43 partly, 26 left.** The last column of each table says which. "Fixed" means changed and covered by a passing test run; the live checks are in section 4.1.

- Code was read at `3db72bd5c`; the server under test was built from it. Batch 3 (`72caae30e`) came later and changed the attendance, timetable, approval inbox, leave policy, payroll and self-service screens. Check rows in those files again before fixing. The "Fix first" rows were checked in the code after batch 3, except rows 4 and 10 (seen live only).
- The two tables overlap: a fault seen live may also have a code row.
- Live: 39 high, 62 medium, 26 low. From code: 50 high, 119 medium, 40 low.
- **Not tested:** real saving on platform screens, two-step login, changing role, switching child, marking attendance or marks in a college, applicant forms, locking payroll, promotion, hall tickets, full keyboard pass, most tablet sizes.
- **Set-up faults found on the way:** (a) `dev-up.ps1` stopped on 30 Dec at SQL 170 because `app.homework_status` was missing from the local database (67 drops `app.assignment`, 170 needs the table). (b) Adding several staff at the same moment in a new school fails with "already exists" (`ux_staff_code_sequence_institution`).

- **More faults with the same causes, found in code on 31 Dec (all fixed 1 Jan, tested on a real database):**
  - [x] UX-A High: starting an online fee payment fails, raw time value (`OnlinePaymentCheckoutService.java:153`).
  - [x] UX-B High: proposing a community event fails, raw time value (`CommunityService.java:519`).
  - [x] UX-C High: the end-of-day staff attendance job fails when a check-in has no daily row yet (`StaffAttendanceEndOfDayJob.java:171`).
  - [x] UX-D High: adding a payroll bonus, arrears or advance recovery fails, shared trigger (`sql/89_v41_payroll_approval_lock_payslips.sql:126`).
  - [x] UX-E High: community comments fail as well as posts, shared trigger (`sql/109_v41_c18_community_posts.sql:429`).
  - [x] UX-F Medium: a fresh database never gets the new assignment tables, because `provision-edu-app.ps1` skips SQL 67.

- **Shared component audit, batch 01 (`docs/ui-ux-audit/EDU360_UI_UX_AUDIT_BATCH_01.md`), checked 2 Jan 2027:**
  - [x] UX-003, 004, 007, 008 fixed: number cards, role preview and import problem lists use the design tokens. Big card numbers are 30px, as in the design.
  - [x] UX-005, 006: `StatusToggleRoster` and `WarningsPanel` were on no screen, so they were removed. So was `SubjectAllocationPicker`.
  - UX-001 (four text sizes) and UX-002 (8-point spacing) are **rejected**: they go against the Master Design System.
  - [ ] UX-009, UX-010 Low, clean-up only: move the two old-style pickers and the file drop to the shared field parts.

**Fix first**

| Order | What | Where | Rows |
|---|---|---|---|
| 1 | One student's mark is saved for another student; sending for approval ignores unsaved marks | `MarksEntrySheetPage.tsx:634`, `:318` | TCH-01, TCH-02. **Fixed in code 31 Dec, needs a live check (section 4.1)** |
| 2 | Approving a staff check-in fails (the time is passed in a form the database refuses) | `StaffDailyAttendanceService.java:91` | STF-01 |
| 3 | A community post cannot be published (a database rule reads a field posts do not have) | `sql/109_v41_c18_community_posts.sql:430` | STF-02 |
| 4 | A submitted grievance is seen by nobody. Same cause as DASH-8, but it also hits the complaints committee | `app.user_active_role` | FIN-16 |
| 5 | One-time passwords are lost by one click outside the window | `AddStudentModal.tsx:235` | FIN-01 |
| 6 | A cleared profile box keeps the old value | `StudentDirectoryPage.tsx:575` | FIN-02 |
| 7 | A made-up payment reference is filled in, and also saved when the box is emptied | `InvoicesView.tsx:524`, `:666` | PL-04 |
| 8 | Archive fails silently; a failed reactivation shows as success; "Approve" is chosen already for a deletion | `TenantsView.tsx:686`, `:705`; `DataProtectionWorkspaceView.tsx:92` | PL-02, PL-03, PL-07 |
| 9 | A college cannot add a subject | `InstitutionSetupPages.tsx:3518` | COL-17 |
| 10 | Main pages refused to the role that needs them: payroll officer, HOD mentors, exam clerk, admission officer | rights | COL-01, 02, 03, 19 |
| 11 | Check-out not offered on the menu page; dashboard link opens the old check-in page | `roleWorkspaceConfig.ts:292` | STF-04, STF-05 |
| 12 | The document link on the staff leave calendar has no sign-in (NB-30). The same fault in the approval inbox was fixed by batch 3; needs a live retest | `StaffLeaveCalendarPage.tsx` | IA-06, N4 |
| 13 | Fee receipts cannot be opened again, by staff or parents | `CollectFeesPage.tsx:325` | FIN-03, FIN-04 |
| 14 | Only one library book without an ISBN can be saved | `CampusOperationsService.java`, `addBook` | STF-06 |
| 15 | Shared pop-up fixes: Tab order, Escape, click outside, first focus. Also text box padding | `useDialogFocus.ts`, `Modal.tsx`, `components.css:3552`, `:3745` | FIN-21, COL-14, 15, 16, 23 |

**Seen on screen (127)**

| ID | Level | Role | Screen | What was seen | Where | Fix | State, 1 Jan |
|---|---|---|---|---|---|---|---|
| ADM-01 | High | Principal | Approvals > inbox list | Card text is centred and cut off on BOTH sides; name, type and date become unreadable. Short cards are also centred unevenly (Staff Attendance Review) | features/approvals/pages/ApprovalInboxPage.tsx:539-570; design-system/components.css:3958 (item is rendered with Button classes) | Plain button, left aligned, min-width:0, overflow-wrap:anywhere, clamp the reason | **Fixed** |
| ADM-02 | High | Principal | Approvals > Delegations | 5 identical checkboxes "Request awaiting School Principal - Step 1" and 5 identical rows with Approve/Reject (desktop and 390px). Second inbox next to the good one | InstitutionSetupPages.tsx:5576,5647 | Remove the duplicate inbox or show subject/requester/date | **Fixed** |
| ADM-03 | High | Principal | Approvals > inbox decision buttons | Reject turns dark red with dark text (unreadable); Approve looks like a secondary button because a local CSS rule overrides the design-system variants | design-system/components.css:3945-3950 | Delete the override for .app-approval-decision__actions button | **Fixed** |
| ADM-04 | High | Management | Menu, several pages | Menu offers Academic governance ("could not load ... no permission" + an active "+ Set Program Rules" button), Assignments (full create form, "subjects could not be loaded", "No sections yet. Create one" although sections exist), Attendance, Results ("No classes yet"), Timetable, Certificates: all make 403 calls and show wrong empty text | InstitutionSetupPages.tsx:5939-5948; Routes.tsx gates | Gate menu and header buttons by permission; show denied state, not empty | **Partly: page part done; menu entries stay** |
| STF-01 | High | Principal | /attendance/check-ins/review | 503 "could not save". Backend: PSQLException cannot infer SQL type for java.time.Instant. The auto-approve path (StaffCheckInService.java:286) uses the same method, not run live | api StaffDailyAttendanceService.java:91 (capturedAt) | Bind as OffsetDateTime; add test | **Fixed** |
| STF-02 | High | Principal | /community | 503 DATABASE_UNAVAIL. Trigger reads NEW.comment_text on community_post. Screen says "Check the audience and file scan status", which is wrong | sql/109_v41_c18_community_posts.sql:430 | Nest the table check before reading the column | **Fixed** |
| STF-03 | High | Approver (Principal) | /approvals leave with file | Browser leaves the app and shows raw JSON 401 "Authentication is required" | ApprovalInboxPage.tsx:679 | Download via axios as blob. **Fixed in code by batch 3, needs a live retest** | **Fixed** |
| STF-04 | High | All staff | Dashboard > My check-in | Photo is uploaded, then 422 CHECKIN_CONSENT_REQUIRED "Something went wrong" | roleWorkspaceConfig.ts:292 | Link to /attendance/check-in | **Fixed** |
| STF-05 | High | Librarian | Old check-in page | "You do not have a check-in recorded... contact your Admin". New page has no check-out. Old page still offers "Start camera" to check in again | StaffAttendanceCheckInPage.tsx:185 | One page; explain pending state | **Fixed** |
| STF-06 | High | Librarian | /library > Add a book | Second gets 409 "A record with this identifier already exists." Blank ISBN is stored as "" so only one book without ISBN can exist. With an ISBN it saves | CampusOperationsService.java:1020 | Store null when blank; name the field in the message | **Fixed** |
| STF-07 | High | Librarian, Transport staff | /library, /transport | Red toast every time ("could not load the list of members/passengers"), 403 on /users. Toast covers the header. Borrower list itself has students | LibraryCatalogPage.tsx:133 | Do not call /users without permission | **Fixed** |
| TCH-01 | High | Subject Teacher | /academic/marks | Field still 45; Diya saved as 45 and it reached approval, publish. | A/MarksEntrySheetPage.tsx:634,:385 | Clear/prefill on student change and after save. **Fixed in code 31 Dec, needs a live check (section 4.1)** | **Fixed** |
| TCH-02 | High | Subject Teacher | /academic/marks | Approver got 45; screen still shows 12 and stays editable after sending | A/MarksEntrySheetPage.tsx:318,:417 | Block send while unsaved; lock grid after send. **Fixed in code 31 Dec, needs a live check (section 4.1)** | **Fixed** |
| TCH-03 | High | School Admin, Subject Teacher | Timetable, Subject teachers, Exams, Assignments, Study material, Students | "Class 5 - A" twice, "Mathematics - Class 5" twice, identical chips and rows. My first allocation and first exam went to the wrong year: "not your subject" and "No students in this class". Add-a-student dialog does show the year | TimetableGridView.tsx and pickers | Show year in every label, default to active year, mark planned | **Partly: timetable, class teacher and allocation only** |
| TCH-04 | High | Student | /student/medical-exemptions | "Access unavailable". It also takes a bottom-bar slot | navigation config | Hide for students | **Fixed** |
| TCH-05 | High | Parent | Overview | "Could not load this"; 403 GET notice-bulletins every time; student sees the notice | dashboard notices panel | Use the parent-allowed call | **Fixed** |
| TCH-06 | High | Parent (390px) | Overview | Marks cut to "Mark", Out of/Result hidden; complaints empty text cut to "You have not" | design-system/components.css:2319 | Card/fit table (student dashboard table fits) | **Partly: marks fixed; complaint text not checked** |
| TCH-07 | High | Principal | /academic/assignments | Full "New assignment" form, error "Your subjects could not be loaded. Refresh..." (403 choices) | A/AssignmentManagementPage.tsx | Hide form without create right | **Fixed** |
| TCH-08 | High | Principal, VP | /admin/setup/academic-governance | First tab: red "could not load / no permission" + Retry, yet "+ Set Program Rules" button shown | governance page | Hide tab and button; no Retry on denial | **Partly: page part only** |
| COL-01 | High | HOD | /admin/setup/mentor | "Permission denied ... tenant-scoped ... no tenant to act within"; sections and my-teaching 403; page unusable | features/institution-admin/pages/InstitutionSetupPages.tsx:164 | Fix access or hide menu; plain message | **Fixed** |
| COL-02 | High | Exam Clerk | /academic/exams | academic-sessions 403 shown as "No sessions available. Create one under Academic structure" (clerk has no such menu); Create cycle disabled |  | Allow reading sessions; show denied, not empty | **Fixed** |
| COL-03 | High | Admission Officer | /admissions/cycles, /merit | admissions/cycles 403, "You do not have permission" toast over header, yet full create form shown |  | Grant view or hide page/form | **Fixed** |
| COL-04 | High | Vice Principal | dashboard, /admin/users, structure, attendance, study material, exams, communications | many 403s: notices "Could not load", departments could not be loaded, "no permission to Set semester dates..." toast |  | Trim menu; do not call APIs the role cannot use | **Partly: page part only** |
| COL-05 | High | Principal | /academic/assignments (also study material, syllabus, exams) | "Your subjects could not be loaded. Refresh" (403 assignments/choices; refresh never helps) |  | Hide or show read-only | **Partly: assignments fixed; others already hid the buttons** |
| COL-17 | High | College Admin | /admin/setup/structure, academic governance | College tabs are Departments, Programmes, Curriculum, Years, Periods, Groups; no way to add a subject (school only). Curriculum asks admin to build a data document (Field name / Value type) | pages/InstitutionSetupPages.tsx:3518-3534,3769 | Add college subject screen; replace JSON builder | **Partly: college Subjects tab added; rules builder unchanged** |
| COL-19 | High | Payroll Officer | /admin/payroll | "Payroll could not be loaded, no permission to See staff records" (403 /staff); Try again cannot help; action buttons still shown below | features/payroll/pages/PayrollPage.tsx | Grant staff read for payroll or use a payroll staff list; hide actions | **Fixed** |
| COL-20 | High | Admission Officer, Exam Clerk, Librarian, Coordinator and most roles with Calendar | /calendar | sessions/events 403, "Permission denied ... Add local holidays" toast, yet New academic year / Add event buttons shown; calendar empty |  | Read access for all staff; hide write buttons | **Partly: buttons hidden; read access needs the server** |
| COL-23 | High | College Admin (phone) | Create user dialog | whole dialog closes, typed data lost | design-system/components/SelectField.tsx:88; useDialogFocus.ts:25 | stopPropagation when list open | **Fixed** |
| FIN-01 | High | School Admin | /admin/students Add a student | dialog closes at once, both one-time passwords gone | AddStudentModal.tsx:235, NewLogins.tsx | no close on backdrop/Escape; confirm "Have you copied these?" | **Fixed** |
| FIN-02 | High | School Admin | /admin/students/:id Edit profile | old values back; clear is not sent in the request; no error | StudentDirectoryPage.tsx:575 | send empty string or null for cleared fields | **Fixed** |
| FIN-03 | High | Accountant | /finance/invoices, /finance/payments | no link on invoice row; /finance/payments says Access unavailable | CollectFeesPage.tsx:325 | receipt list / link on paid instalment | **Fixed** |
| FIN-04 | High | Parent | /guardian/payments | "not ready yet. Wait for the payment confirmation"; 404 on /payments/R26/1/receipt; box wants an internal ID the receipt does not print | FeePaymentPortalPage.tsx:271 | look up by receipt number, or list own receipts | **Fixed** |
| FIN-16 | High | ICC, College Principal | /governance?tab=grievances | API 200 [] for both; screen says "No cases in this queue" | sql/72:375-392 + fn_complaint_guard needs an app.user_active_role row; only UserMeService.switchActiveRole (line 299) writes it, so a one-role user never has one (likely cause, DB not checked) | write the active role at sign-in/assignment, or let the guard fall back to the single assignment | **Left: server, see DASH-8** |
| FIN-19 | High | College Admin | /admissions/cycles | closes at once, no way to reopen on screen (SF-07 confirmed) | AdmissionCyclesPage.tsx:387 | confirm | **Fixed** |
| FIN-21 | High | any (keyboard) | Add a student (any dialog with "More ... details") | focus jumps back to Close and loops; guardian fields, Cancel and Add student cannot be reached going forward (Shift+Tab from Close still can) | design-system/components/useDialogFocus.ts:3 FOCUSABLE_SELECTOR has no summary | add summary; skip hidden elements | **Fixed** |
| PLT-01 | High | DPO | Overview | "2 export, 0 erasure, 1 retention"; queue tab shows 1 deletion | P/overview/DataProtectionOfficerDashboard.tsx:25-27 | count PENDING_DPO for deletions (code filters REQUESTED) | **Fixed** |
| PLT-02 | High | Billing Mgr, Support Mgr, Platform roles without TENANT_CREATE | Tenants | "Create trial tenant" shown; modal not gated | P/tenants/TenantsView.tsx:910,1046 | render only if canCreate | **Fixed** |
| PLT-03 | High | PO | Overview, all loads 500 | "All clear - nothing needs your action" beside 7 load errors | overview attention banner | show "could not check" state | **Fixed** |
| PLT-04 | High | public | /verify/certificate | toast "We couldn't find that record. It may have been removed. Refresh the page and try again."; nothing stays on page; toast covers heading on phone. ID card page does this well | public certificate verify page | inline verdict like ID card page | **Fixed** |
| ADM-05 | Medium | Governing Body | Calendar, Fee invoices, ICC grievance | 403 on academic-sessions, fee-invoices, users | routes | Same as L-04 | **Left: not done** |
| ADM-06 | Medium | School Admin | Missing roles | A standalone school sees university roles (Accreditation Coordinator University, Audit Officer, Registrar, "University-wide"), every row "View only". Menu says "Missing roles", page says "Role coverage" | InstitutionAdminPages.tsx:980-1060 | Filter by tenant type; one name | **Left: needs a decision** |
| ADM-07 | Medium | School Admin | Staff > Sign-in & roles | Button reads "Change role" and replaces the old role at once, no confirm (End role does confirm) | components/common/PersonRolesCard.tsx:74 | Confirm "X will be replaced by Y" | **Fixed** |
| ADM-08 | Medium | School Admin | New staff password | Dialog says "only shown once / will not be shown again", but the record shows the same password until first sign-in | CreatedCredentialsModal.tsx:109; StaffRecordsPage.tsx:1587; PendingCredentials.tsx:27 | Fix the dialog wording | **Fixed** |
| ADM-09 | Medium | School Admin | Leave types | First saved although the hint says letters only; second refused 422 "A type with a very similar name may already exist" (the hidden code drops digits). Two types both named "Casual Leave QA" exist and look the same in the teacher's dropdown | StaffLeavePolicyPage.tsx:31-37 | Unique name check, make code unique on the server | **Partly: screen blocks near duplicates; server does not** |
| ADM-10 | Medium | Teacher | Self-service | Form is hidden inside a tab called "Leave balances and history"; the page intro does not mention applying. After submit no success message seen, only a new row below | StaffLeaveApplicationPanel.tsx:172 | "Apply for leave" tab/button; toast | **Fixed** |
| ADM-11 | Medium | Principal | Staff Attendance Review request | Title only "Staff Attendance Review", requester shown as a role, no person name/date; text says "Open staff check-in review" but has no link | ApprovalInboxPage.tsx:544-570 | Add name, date, link | **Partly: requester name needs the server** |
| ADM-12 | Medium | All | Sidebar and breadcrumb, 1366 | "Roles & permissi...", "Classes & struct...", "Academic gover...", own name cut; breadcrumb cut ("QA SCHOOL 12... / School adm...") with free space beside it | app shell CSS | Widen sidebar or wrap; let breadcrumb use space; add title | **Fixed** |
| STF-08 | Medium | Librarian | /library > Add a book | Saved a book with 0 of 0 copies, cannot be issued | LibraryCatalogPage.tsx:252-260 | Validate 1+ both sides | **Fixed** |
| STF-09 | Medium | All | Any textarea | Computed padding 0px 12px: text touches the top edge (leave reason, notice message, decision remark) | design-system/components.css:505-517 (some rule overrides) | Find override, keep var(--space-3) | **Fixed** |
| STF-10 | Medium | All | /sessions 1366 | "Chrome on Windows" breaks into "Chrome / on / Window / s" beside the badge | SessionsPage.css .session-device__heading/.__title | Let badge wrap under the name | **Fixed** |
| STF-11 | Medium | Principal | /approvals | Whole reason is used as list title and heading (8+ lines). On phone that list item loses its left padding. Check-in request reads only "Staff Attendance Review" (no name or date) | ApprovalInboxService.java:949 ; approval css | Title = who + type + date; clamp; put reason below; name the check-in | **Partly: requester name needs the server** |
| STF-12 | Medium | Principal | /approvals 390 | Detail is below all 5 items (page 3811px); Approve far down | ApprovalInboxPage.tsx | Master-detail | **Fixed** |
| STF-13 | Medium | Librarian | Self-service > leave | No message; form just empties (saved, shown Pending). Double click made one request | SelfServicePage.tsx:238 | Keep panel mounted, toast | **Fixed** |
| STF-14 | Medium | Transport staff | /transport > Create route | Shown as 2 and 3 (order is 0-based, display adds 1). Form keeps all values after success; phone "abc" accepted; manifest stays under Create route tab; pickup shows 07:30:00 | TransportRoutePage.tsx:210,248,256 | Auto number; reset; validate phone | **Fixed** |
| STF-15 | Medium | School admin, Librarian, others | /community | 403 on student-tag-candidates and a notice "Student tags were not loaded... contact your Admin" to users who cannot post | CommunityPage.tsx | Load only for posters | **Fixed** |
| STF-16 | Medium | Principal | /community | Same long consent sentence repeated under every student | CommunityPage.tsx | One note above the list | **Fixed** |
| STF-17 | Medium | Class teacher | /community | "Section audience 3", "Class audience 4" | CommunityPage.tsx:101 | Real names | **Fixed** |
| STF-18 | Medium | Librarian, Transport, Security etc | Menu "Governance" | Page is "Raise a grievance" | navigationConfig.ts | Call it "Grievances" | **Fixed** |
| STF-19 | Medium | All | Leave type list | "Casual Leave QA" listed twice, cannot tell apart (may be test data) | StaffLeaveApplicationPanel.tsx | Block duplicate names | **Partly: server can still save duplicates** |
| TCH-09 | Medium | School Admin | Timetable > Publish 1 draft | Published at once, no confirm, no toast | TimetableGridView.tsx:440,:1088 | Confirm + toast | **Fixed** |
| TCH-10 | Medium | School Admin | Timetable step 1 | Empty, no warning. Guide says "Step 1 of 2"/"Continue" under a 3-step header; "1 subject still need" | TimetableGridView.tsx:858 | Guard; fix words | **Fixed** |
| TCH-11 | Medium | Class Teacher | Attendance | No confirm; button stays on; 409, then "already submitted" toast. After reload Save is off but marking buttons stay on | A/AttendanceRegisterPage.tsx:659,:267 | Name it "Submit", confirm, make read-only | **Fixed** |
| TCH-12 | Medium | Class Teacher | Attendance | Can mark all and Save is on (not submitted, server not tested) | AttendanceRegisterPage.tsx | max = today | **Fixed** |
| TCH-13 | Medium | Subject Teacher | Marks class list | "2 students saved" plus "Enter a number from 0 to 50", and a stray "Find and choose the student." from the single-entry form on every grid save | MarksEntrySheetPage.tsx:510 | Name failed rows; separate the two forms | **Fixed** |
| TCH-14 | Medium | Teacher, Subject Teacher | Attendance, Assignments, Marks, Results, Students | 403s on classes, sections, subjects, offerings, departments, programs, staff on most visits; class list shows "A" without class for about 2s | page loaders | Call only allowed endpoints | **Left: rights unclear** |
| TCH-15 | Medium | VP | Overview | 17-row "Set up your school" list (admin work) pushes "To do today" far down; "Unread notifications" opens Self-service | dashboard | Show setup only to those who do it | **Left: rights unclear** |
| TCH-16 | Medium | College Admin | Timetable chips, Students filter | Two chips both just "A" | label helper | sectionDisplayLabel | **Left: needs server data** |
| TCH-17 | Medium | College HOD | /academic/attendance | Section list empty with no explanation (test HOD has no department: setup gap, but page is silent) | AttendanceRegisterPage.tsx | Explain | **Fixed** |
| COL-06 | Medium | Principal, HOD | /admin/setup/academic-governance | "This section could not load, no permission to Set program and curriculum rules", yet "+ Set Program Rules" button shown |  | Hide button and tab without right | **Partly: page part only** |
| COL-07 | Medium | HOD, Professor, coordinators, HOD comms | many | 403 on classes/sections/subjects/course-offerings/my-teaching; communications "could not load recipients" for HOD/assistant professor |  | Role-scoped lists; hide compose | **Partly: communications part only** |
| COL-08 | Medium | Professor | /academic/attendance | period select text clipped "No slots available for date/se"; Load roster and Save disabled with no reason (likely no teaching data) |  | Say why disabled; shorter option text | **Fixed** |
| COL-09 | Medium | College Admin | /dashboard | "Admit one child or upload a file", "what families pay" | features/dashboard/components/AdminOverview.tsx:130,134 | College wording | **Fixed** |
| COL-10 | Medium | College Admin, all | timetable, results, roles, communications | "Class Teacher", "School", "Standard", "classes", "done by your School Admin" (timetable, professor) |  | Use tenant type terms | **Left: no clear list of words** |
| COL-11 | Medium | all | top bar | breadcrumb keeps the long tenant name, page name cut to "S." / "Us..."; VP role context wraps to 4 lines | components/layout/RoleSwitcher.tsx:135; layout/AppLayout.tsx:764 | Truncate tenant first, ellipsis on context | **Fixed** |
| COL-13 | Medium | College Admin | tables on phone 390 | empty text off screen / cut (students, invoices, roles, governance; table 720px in 324px) | design-system/components/DataTable.tsx:166; components.css:2319 | no min-width when empty | **Fixed** |
| COL-14 | Medium | College Admin | dialogs Add department, Create user, Add staff, New notice | focus is on the Close (X) button in all four | design-system/components/useDialogFocus.ts:63 | focus first field | **Fixed** |
| COL-15 | Medium | College Admin | dialogs Add department, Create user, Add staff | dialog closes, value empty on reopen (notice dialog keeps it) | design-system/components/Modal.tsx:58 | no backdrop close when dirty | **Fixed** |
| COL-16 | Medium | College Admin | New notice | padding 0px 12px, min-height 48px: rule with :is(input...:not x7) beats the textarea rule | design-system/components.css:3550-3570 and 3745-3765 (lose: 3572, 3765) | drop textarea from the first selector | **Fixed** |
| COL-18 | Medium | College Admin | academic governance > Subject allocations | "Give each class its sections and subjects in Classes & structure" (no such menu for college) | components/academic/SubjectCoveragePanel.tsx:128 | College wording, link | **Fixed** |
| COL-21 | Medium | Librarian, Transport Mgr, everyone on /governance (and several on /support) | /library, /transport, /governance | 403 /users: "could not load members / passengers"; borrower or passenger cannot be chosen; Add book / Add copy disabled with no reason |  | Scoped people lookup; say why disabled | **Partly: library and transport only** |
| COL-22 | Medium | College Admin | Add department / Add program | dialog just closes, no toast | pages/InstitutionSetupPages.tsx:4797,4828 | toast.success | **Fixed** |
| COL-24 | Medium | HR Manager | New salary template | "Include components" heading with nothing under it | features/payroll | Empty hint | **Fixed** |
| FIN-05 | Medium | School Admin | Add a student | label not marked required; server 422 shown as floating message covering the dialog title; says "Contact your Institution Admin" to the admin | AddStudentModal.tsx | required mark + inline check | **Left: rule depends on the case** |
| FIN-06 | Medium | Accountant | Fee wizard | closes, all typing lost | FeeSetupWizard.tsx:260 | dirty check | **Fixed** |
| FIN-07 | Medium | Accountant | Fee wizard at 1366 | Total is cut ("Rs 101.0") | FeeSetupWizard.tsx:319 | narrower inputs / scroll with sticky total | **Fixed** |
| FIN-08 | Medium | Accountant | Fee wizard | default is 01-04-2026 (past) | FeeSetupWizard.tsx:374 | default to max(year start, today) | **Fixed** |
| FIN-09 | Medium | Accountant | receipt Print | dialog title, "Print or save it" text, close X and border print; "EDU 360" watermark prints dark over amount and due date | PrintableFeeReceipt.tsx, components.css | print only receipt body; lighten watermark | **Fixed** |
| FIN-10 | Medium | Accountant | /finance/collect | stays "Choose a student"; Record payment has no confirm step | CollectFeesPage.tsx:315 | preselect; confirm amount and name | **Fixed** |
| FIN-11 | Medium | Parent | /guardian/payments | asks parent for a "Fee account reference", says "Staff can paste the reference" | FeePaymentPortalPage.tsx | parent wording; hide reference box | **Fixed** |
| FIN-12 | Medium | School Admin | ID cards, built-in "Premium blue" | warns QR may not scan | designer templates | fix template | **Left: file is made by the server** |
| FIN-18 | Medium | Admission Officer | /admissions/cycles, /admissions/merit | 403 on GET cycles; page still shows the create form and "No admission cycles yet" plus a permission toast | AdmissionCyclesPage.tsx | show access state; hide menu/create without the right | **Fixed** |
| FIN-20 | Medium | Accountant | /admin/payroll Payroll run | current month preselected, always refused; heading says "Payroll could not be loaded" | PayrollPage.tsx | default previous month; plain heading | **Fixed** |
| FIN-22 | Medium | School Office Staff | student record, Guardians tab | tab offered then "You don't have permission to Link a parent or guardian to a student" (403) | GuardianManagerModal / StudentDirectoryPage | gate the tab | **Fixed** |
| FIN-23 | Medium | School Admin, Accountant | ID cards, Certificates | "Institution scope" card shows no institution (name is screen-reader only) and a lone primary Load/Refresh button (SF-41) | IdCardManagementPage / CertificateRequestPage, InstitutionPicker | drop the card; auto-load | **Fixed** |
| PLT-05 | Medium | PO, SM | Ticket detail | no school field at all | P/support/TicketsView.tsx | add School | **Fixed** |
| PLT-06 | Medium | DPO | Deletion review | raw request id and tenant name only | P/dataprotection/DataProtectionWorkspaceView.tsx:343 | show facts, drop id | **Fixed** |
| PLT-07 | Medium | PO | Tenants 1366 | name scrolls off; at first view table is below fold and actions off screen (175px over) | P/tenants/TenantsView.tsx | sticky name/actions, fewer columns, collapse notice | **Fixed** |
| PLT-08 | Medium | PO | Landing CMS, load 500 | blank tab, toast only, "Reset to default" still active | P/landing/PlatformLandingCmsView.tsx | ErrorState, disable reset | **Fixed** |
| LT-01 | Medium | all roles 1366 | long text | breadcrumb: long school name takes the room, page name becomes "Us..." / "Ce..." |  | | **Partly: breadcrumb cap added; very long names still shorten** |
| LT-02 | Medium | School Admin 1366 | long text | Users table: long email column pushes Status and row actions off screen |  | | **Fixed** |
| LT-03 | Medium | School Admin | long text | Certificates: large "Institution" card holds only a primary "Refresh certificates" button (visible part) |  | | **Fixed** |
| ADM-13 | Low | School Admin | Joining checklist, roles table | "STAFF - pending", "ADMIN - pending"; role "Since 2026-12-30" raw date; "Done/Waive" one click (not tried); new staff dialog says "provisioned" | StaffOnboardingChecklistPanel.tsx; PersonRolesCard.tsx | Sentence case, formatDay | **Partly: wording and role date done** |
| ADM-14 | Low | School Admin | Classes & structure | No success message seen after Add class; duplicate error sits above the tabs, far from the field. Session list shows "2026-27" and "2026-27 Tenant" | InstitutionSetupPages.tsx | Toast; field error | **Partly: success message only** |
| ADM-15 | Low | School Admin | 390px | Staff/users/roles become 3700px+ card lists (one field per line); header buttons wrap to two rows | DataTable | Compact card: name + one meta line | **Partly: tighter cards** |
| STF-20 | Low | Librarian, office, lab roles | /admin/students, /calendar, /governance | Background 403s (departments, programs, classes, sections, my-teaching, academic-sessions, users). No visible error |  | Gate calls by action | **Left: no visible error; needs rights check** |
| STF-21 | Low | All | Phone header | "QA SCH..." and "Transport..." although space is free | AppLayout.css | Let identity block grow | **Partly: school name shows in full; a long role name is still cut** |
| STF-22 | Low | All | Sidebar at 768 high | Active item sits under the fade and looks disabled | components.css sidebar mask | Scroll active item into view | **Fixed** |
| STF-23 | Low | All | Sessions, check-in, notices | 12/30/2026, Dec 30, 2026 and 30 Dec 2026 all used |  | formatDay everywhere | **Partly: check-in and sessions only** |
| TCH-18 | Low | Parent, Student | Overview | "." wraps to its own line | dashboard heading | keep together | **Left: not done** |
| TCH-19 | Low | Parent | Overview | 3900px on phone: large empty panels and a complaint form sit on the home page | guardian portal | Move complaint to own page; compact empty states | **Left: not done** |
| TCH-20 | Low | Principal | Publish results | Only school must still be chosen; text talks of "College Admin" | A/ResultsAndMarksheetPage.tsx | preselect, per-type text | **Partly: single school preselected** |
| TCH-21 | Low | Teacher (view only) | Timetable | "Draft: not visible to students yet" legend shown | TimetableGridView.tsx | hide | **Fixed** |
| TCH-22 | Low | Admin | Add a period | Add period disabled until link filled; no reason line beside button (fields marked Required) | period dialog | hint | **Fixed** |
| TCH-23 | Low | Admin | Exams | Cycle still "Scheduled" (amber) | exams | show marks/published state | **Left: not done** |
| COL-12 | Low | College Admin | sidebar 1366 | "Roles & permissi...", "Academic struct..." (title exists) |  | Widen or shorter labels | **Fixed** |
| COL-25 | Low | many | all pages | error toasts sit over breadcrumb/search; on phone over page title |  | Place below top bar | **Fixed** |
| FIN-13 | Low | School Admin | ID cards Issue one card | 422 toast "accept cards without them" though no such option shown; after waiting, confirm dialog works | IdCardManagementPage.tsx:161 | disable while photo status loads | **Left: not done** |
| FIN-14 | Low | School Admin | ID cards list | card number wraps "EDU-/009EEFDB"; 3 buttons on 2 lines | IdCardManagementPage.tsx | nowrap | **Fixed** |
| FIN-15 | Low | Accountant/Admin | misc | "1 invoices created"; "Installment" on receipt vs "Instalment" in app; receipt has no admission no./class |  | wording | **Partly: server data needed** |
| FIN-17 | Low | ICC | same | 403 GET /users (investigator list would be empty) |  | permitted lookup | **Left: needs the server** |
| FIN-24 | Low | all | header with long school name | crumbs become "Scho.../St...", search box shrinks to "Search p" | app header | cap tenant name width | **Partly: very long names still shorten** |
| FIN-25 | Low | Accountant | 390px bottom bar / Fee invoices | bar has Overview, Students, Users & roles, More (no Collect fees); "No invoices found. Assign an appr..." cut |  | put Collect fees in bar; wrap empty row | **Fixed** |
| PLT-09 | Low | all | denied page | no h1; breadcrumb "Overview" | access-unavailable component | add h1 | **Fixed** |
| PLT-10 | Low | PO | sidebar | "PLATFORM" twice; active item half hidden behind user card | sidebar | rename group, scroll into view | **Fixed** |
| PLT-11 | Low | public | Landing phone | about 20,500px tall (13,000 laptop) | landing | collapse or trim sections | **Left: needs a decision** |
| LT-04 | Low | sidebar 1366 | long text | "Roles & permissi...", "Application scru..." cut with normal text (title present) |  | | **Fixed** |
| LT-05 | Low | phone | long text | school name in header cut to "QA SCH..." |  | | **Fixed** |

**Read in code (209)**

Short names: A = `academic/pages`, D = `dashboard/components`, IA = `InstitutionSetupPages.tsx`, IAP = `InstitutionAdminPages.tsx`, LP = `StaffLeavePolicyPage.tsx`, SR = `StaffRecordsPage.tsx`, UM = `user-management`, P = `platform/components`, css = `design-system/components.css`.

| ID | Level | Seen live | Where | Problem | Fix | State, 1 Jan |
|---|---|---|---|---|---|---|
| AC-01 | High | Yes | A/pages/MarksEntrySheetPage.tsx:634,:385 | Single entry keeps last student's mark on student change / after save; existing mark not prefilled | Clear or prefill. **Fixed in code 31 Dec, needs a live check (section 4.1)** | **Fixed** |
| AC-02 | High | No | A/pages/AttendanceRegisterPage.tsx:377,:180 | Changing class/date keeps old period and subject | Clear them | **Fixed** |
| AC-03 | High | Yes | AttendanceRegisterPage.tsx:659,:267 | Save also submits/locks, no confirm, button stays enabled | Rename, confirm, lock after | **Fixed** |
| AC-04 | High | No | AttendanceRegisterPage.tsx:210 | Period mode never reads saved register; reopens blank | Read register | **Left: needs a new server field** |
| AC-05 | High | Yes | MarksEntrySheetPage.tsx:318,:417 | Send ignores unsaved grid edits; Reload drops them | Dirty guard. **Fixed in code 31 Dec: sending waits for unsaved marks, and Reload class list asks first. Needs a live check (section 4.1)** | **Fixed** |
| AC-06 | High | Yes | A/pages/TimetableGridView.tsx:858 | Step change drops unsaved weekly periods; guide mentions missing "Continue" | Guard | **Fixed** |
| AC-07 | High | Yes | TimetableGridView.tsx:440,:1088 | Publish single/bulk drafts with no confirm | Confirm | **Fixed** |
| AC-08 | High | Yes | A/pages/AttendanceOversightPage.tsx:317,:304 | Developer text shown to HOD | Remove | **Fixed** |
| AC-09 | High | Yes | AttendanceOversightPage.tsx:187 | Sections without class name | sectionDisplayLabel | **Fixed** |
| AC-10 | High | No | A/pages/StudentRecordsCorrectionPage.tsx:325 | Raw JSON as requested change | Plain labels | **Fixed** |
| IA-01 | High | Yes | IA:5576,5647-5660 | Approvals show only role and step; no requester/type/subject though data has them | Add What/Who/When columns, or drop duplicate inbox | **Fixed** |
| IA-02 | High | Partly | IA:5383-5404,5666 | Bulk and single Approve run with no confirm | useConfirm | **Fixed** |
| IA-03 | High | No | IA:6177-6178 | Promotion table prints fixed words "Previous/Next academic session"; no Reject | Show session labels; Reject | **Fixed** |
| IA-04 | High | Yes | LP:783-789,478 | Deactivate leave type on one click | ConfirmDialog | **Fixed** |
| IA-05 | High | No | LP:866 | Apply carry-forward with no confirm | Confirm with counts | **Fixed** |
| IA-06 | High | Partly | StaffLeaveCalendarPage.tsx:180-185 | Download document is a plain link to /api without token (needs live check) | Blob download via axios | **Fixed** |
| IA-07 | High | Partly | IA:773,850,1049 | Mentor/Class teacher pages can show "Permission denied" instead of a picker (needs live check) | InstitutionPicker + plain empty state | **Fixed** |
| N1 | High | Yes | features/dashboard/components/roleWorkspaceConfig.ts:292 | Dashboard "My check-in" opens old page without consent step; server refuses (StaffCheckInService.java:229) | Point to /attendance/check-in | **Fixed** |
| N2 | High | Yes | features/staff-checkin/pages/StaffCheckInPage.tsx; features/staff/pages/StaffAttendanceCheckInPage.tsx:185-196 | Check-out and correction only on old page | Move to menu page | **Fixed** |
| N3 | High | Partly | design-system/components.css:1058, 1636 | 641-1024px: role switcher hidden, no drawer | Show switcher on tablet | **Fixed** |
| N4 | High | Yes | features/approvals/pages/ApprovalInboxPage.tsx:679; institution-admin/pages/StaffLeaveCalendarPage.tsx:182 | Plain link to /api sends no token (401) | Blob download via axios | **Fixed** |
| N5 | High | No | features/self-service/pages/SelfServicePage.tsx:255 | Leave balance card has no leave type | Show type name | **Fixed** |
| N6 | High | Yes | features/community/pages/CommunityPage.tsx:95-101 | Audience "Class audience 1" | Real names | **Fixed** |
| N7 | High | No | CommunityPage.tsx:74-75,412,526-535 | One reason state shared by all posts/queue items | Per item | **Fixed** |
| N8 | High | No | features/staff/pages/StaffAppraisalPage.tsx:219-223 | Staff shown as UUIDs | Name + code | **Fixed** |
| N9 | High | No | StaffAppraisalPage.tsx:142-246 | No CSS for classes; all forms shown to all; no confirm; ISO dates | Shared classes, gate, confirm | **Fixed** |
| PL-01 | High | Yes | auth/pages/ChangePasswordPage.tsx:34; api PasswordPolicyService.java:51-70 | Screen says 8 characters; server needs 12+ upper/lower/digit/special; shows "Rule R2-12" | Live checklist, drop code | **Fixed** |
| PL-02 | High | Yes | P/tenants/TenantsView.tsx:686 | Archive failure goes to closed Create form: silent | Error inside archive dialog | **Fixed** |
| PL-03 | High | Yes | P/tenants/TenantsView.tsx:705 | Reactivate failure shown as green success | Danger in dialog | **Fixed** |
| PL-04 | High | Yes | P/billing/InvoicesView.tsx:655,496 | Made-up payment reference TXN-time prefilled and saved | Empty required field | **Fixed** |
| PL-05 | High | Yes | P/release/ReleasesView.tsx:373,383 | Rollback and Pass Staging on one click | Confirm | **Fixed** |
| PL-06 | High | Yes | P/security/SecurityPolicyView.tsx:492-502,226 | Incident close on one click with canned note | Confirm and ask note | **Fixed** |
| PL-07 | High | Yes | P/dataprotection/DataProtectionWorkspaceView.tsx:92 | Approve preselected, also for deletion | No default | **Fixed** |
| PL-08 | High | Yes | P/landing/PlatformLandingCmsView.tsx:1115 | Delete testimonial without confirm | Confirm | **Fixed** |
| PL-09 | High | Yes | BackupStatusView.tsx:83; SupportAccessView; TicketsView; InvoicesView | Schools shown as raw ids | School names | **Fixed** |
| PL-10 | High | Yes | P/plans/PlansView.tsx:733,1021 | Add/Edit plan shown to roles server refuses | Gate on PLAN_MANAGE | **Fixed** |
| PL-33 | High | Yes | InvoicesView.css:4; PlatformUsers menu | Row menu likely clipped in scroll table | ActionMenu | **Fixed** |
| SF-01 | High | Yes | finance/pages/CollectFeesPage.tsx:325; FeePaymentPortalPage.tsx:271 | Receipt cannot be reopened; portal asks internal payment reference that the receipt does not print | History with View receipt; search by receipt number | **Fixed** |
| SF-02 | High | Partly | CollectFeesPage.tsx:335; design-system/components.css:2876 | window.print from a modal prints page behind (needs live check) | Print only receipt | **Fixed** |
| SF-03 | High | Yes | CollectFeesPage.tsx:315 | Record payment on one click, no confirm; disabled with no reason | Confirm with student and amount | **Fixed** |
| SF-04 | High | Yes | students/components/AddStudentModal.tsx:235; NewLogins.tsx; StudentImportModal.tsx:501 | One-time passwords lost on X/Escape/backdrop | Block those closes | **Fixed** |
| SF-05 | High | Yes | students/pages/StudentDirectoryPage.tsx:575 | Cleared box not sent; old value stays though save succeeds | Send clear | **Fixed** |
| SF-06 | High | No | admissions/pages/ApplicantPortalPage.tsx:297 | Must press Load open cycles before dropdown fills | Auto load | **Fixed** |
| SF-07 | High | Yes | ApplicantPortalPage.tsx:456; AdmissionCyclesPage.tsx:387 | Decline seat / Close applications with no confirm | Confirm | **Fixed** |
| SF-08 | High | Partly | payroll/pages/PayrollPage.tsx:703,636 | Payslips/Bank export say lock a month until a preview is created on another tab | Shared month picker that loads run | **Fixed** |
| SF-09 | High | No | PayrollPage.tsx:673,678,680 | Submit/Lock/Mark paid without confirm | Confirm with totals | **Fixed** |
| SF-10 | High | No | documents/pages/IdCardManagementPage.tsx:456 | Replacement approval shows no name or card number | Show them | **Fixed** |
| SF-11 | High | No | governance/pages/GrievanceCaseManagementPage.tsx:418 | Accused: Recorded / Assigned, never who | Show names | **Fixed** |
| DS-01 | High | No | features/platform/components/overview/ProductOwnerDashboard.tsx:345,559,590; design-system/components.css:3364-3396 | Template-built classes po-state--*, po-pill--*, po-timeline__dot--* are purged by Tailwind (11 rules missing from build) | Full class names in a map / safelist | **Fixed** |
| DS-22 | High | Yes | features/approvals/pages/ApprovalInboxPage.tsx:678 | Plain <a href=/api/...> download sends no token | Fetch blob via axios. **Fixed in code by batch 3, needs a live retest** | **Fixed** |
| AC-11 | Medium | Yes | css:2862 + css:4704 | Fields in Panel get double side padding | :not() list | **Fixed** |
| AC-12 | Medium | Yes | css:2319; D/AdminOverview.tsx:192 | Tables min 720px; To do action off-screen | app-table--fit | **Fixed** |
| AC-13 | Medium | Yes | design-system/components/StatusBadge.tsx | Published/Entered/Issued/Withheld grey; Scheduled amber | tones | **Fixed** |
| AC-14 | Medium | Yes | 9 pages | Result notice at top, far from button | toast | **Partly: not all 9 pages checked** |
| AC-15 | Medium | No | D/RoleWorkspace.tsx:358 | Teacher row actions do not preselect | pass ids | **Partly: only the teacher's attendance rows open on the class** |
| AC-16 | Medium | Partly | D/StudentDashboard.tsx:217,:121 | Notices not openable; result card not linked | links | **Partly: notices do not open on the dashboard** |
| AC-17 | Medium | Yes | A/pages/ExamSchedulePage.tsx:343 | Send for approval without confirm | confirm | **Fixed** |
| AC-18 | Medium | Yes | ExamSchedulePage.tsx:396 | Load failure shows "No papers yet" | error state | **Fixed** |
| AC-19 | Medium | No | TimetableGridView.tsx:1566 | Errors shown as blue info | tone | **Fixed** |
| AC-20 | Medium | No | A/components/TimetableGenerationPanel.tsx:1844 | Internal codes C5/C13 | plain words | **Fixed** |
| AC-21 | Medium | Partly | MarksEntrySheetPage.tsx:510 | Partial bulk save reports success only | say failures | **Fixed** |
| AC-22 | Medium | Yes | MarksEntrySheetPage.tsx:560 | Class grid second and needs extra click | grid first | **Left: needs a bigger layout change** |
| AC-23 | Medium | Yes | A/pages/AssignmentManagementPage.tsx:160,:392 | No description; draft cannot be edited/deleted | add | **Partly: instructions added; edit or delete a draft needs the server** |
| AC-24 | Medium | Yes | A/components/HomeworkMarkingModal.tsx:127 | Close drops unsaved marks | confirm | **Fixed** |
| AC-25 | Medium | Yes | A/pages/ResultsAndMarksheetPage.tsx:586 | Publications as dropdown; withdraw not danger | table | **Partly: button is red, the dropdown stays** |
| AC-26 | Medium | Yes | AttendanceRegisterPage.tsx:486 | Redundant Load roster wipes marks | remove/confirm | **Fixed** |
| AC-27 | Medium | Yes | ExamSchedule, Assignments, Study material, Timetable tabs | Create form above list | list first | **Partly: list first on Assignments and Exams only** |
| IA-08 | Medium | No | IA:5673,5739 | Cancel delegation no confirm | Confirm | **Fixed** |
| IA-09 | Medium | Yes | IA:5281-5311 | Cancel in reject dialog shows red error; "marked as APPROVED" | Silent return; plain words | **Fixed** |
| IA-10 | Medium | No | IA:6008-6028 | Programme rules show raw ID and raw JSON | Plain lines | **Fixed** |
| IA-11 | Medium | No | IAP:461-469 | "Review block decision" on every row; 5 equal buttons | Show only when pending; ActionMenu | **Partly: one Actions menu; server sends no "block pending" flag** |
| IA-12 | Medium | No | IAP:500 | "[WF-16]" in success message | Remove | **Fixed** |
| IA-13 | Medium | Yes | IA:437-444,547 | Hierarchy edit panel opens below tree, no scroll; "Assign HOD" when assigned | Modal; "Change HOD" | **Fixed** |
| IA-14 | Medium | No | IA:4333-4449 | Extra Load click after choosing program | Load on select | **Fixed** |
| IA-15 | Medium | Yes | LP:585-599,341-346 | No institution name; messages at page top; long vague texts | Header + toast | **Fixed** |
| IA-16 | Medium | Yes | StaffLeaveCalendarPage.tsx:209-290 | app-inline-form has no CSS; green "data loaded" notice every load | app-filter-bar; remove | **Fixed** |
| IA-17 | Medium | Yes | SR:1899,1983,2029 | Modal main button secondary, left, no Cancel | FormModal | **Fixed** |
| IA-18 | Medium | No | SR:1447-1478 | Reject staff document one click, reason optional | ReasonDialog | **Fixed** |
| IA-19 | Medium | Yes | SR:956-988 | Export hand-made <details> menu stays open | ActionMenu | **Fixed** |
| IA-20 | Medium | No | UM/components/common/ScopeFields.tsx:70; UM/pages/UserDetailPage.tsx:119-126 | "Acting scope"/"Load user" system words | "Show users of"; preselect | **Fixed** |
| N10 | Medium | Partly | features/staff-checkin/pages/StaffCheckInReviewPage.tsx:239-262 | Final approve has no confirm | useConfirm | **Fixed** |
| N11 | Medium | No | features/campus-operations/pages/NoticeBulletinPage.tsx:160-166 | Publish to institution without confirm | Confirm | **Fixed** |
| N12 | Medium | Yes | LibraryCatalogPage.tsx:299-302; TransportRoutePage.tsx:186 | Forms not reset after success | Reset | **Fixed** |
| N13 | Medium | Partly | 8 pages (approvals, leave panel, library, transport, community, check-in review, rules, location settings) | Messages at top, button far below | Toast or beside buttons | **Fixed** |
| N14 | Medium | Yes | SelfServicePage.tsx:238 | Leave panel unmounts on reload if empty; success lost | Keep mounted | **Fixed** |
| N15 | Medium | No | components/layout/RoleSwitcher.tsx:78-79 | Role change failure silent | Toast | **Fixed** |
| N16 | Medium | No | ApprovalInboxPage.tsx:464-530 | "All caught up" shown under load error | Hide on error | **Fixed** |
| N17 | Medium | Yes | ApprovalInboxPage.tsx:498+ | Phone: detail far below list; no paging | Master-detail | **Fixed** |
| N18 | Medium | Yes | SelfServicePage.tsx:141-144; layout/navigationConfig.ts:149; navFeatures.ts | Apply leave hidden in 2nd tab; no menu/search entry; no cancel; tabs not filtered by user type | My leave entry | **Fixed** |
| N19 | Medium | Yes | navigationConfig.ts:68 | Roles without approval action have no way to cancel own request | Always offer My requests | **Fixed** |
| N20 | Medium | Partly | routes/Routes.tsx; navigationConfig.ts | 11 pages with no menu/link; others dashboard-only | Add entries | **Fixed** |
| N21 | Medium | Yes | navigationConfig.ts; layout/AppLayout.tsx:550 | Phone bottom bar only Overview+More for some roles | Fill 4 | **Fixed** |
| N22 | Medium | No | navigationConfig.ts:84,128; AppLayout.tsx:83 | Calendar under folded Setup; Staff check-ins under Classes | Move | **Fixed** |
| N23 | Medium | Yes | routes/RouteTitleListener.tsx:84-87 | Tab titles differ from menu or "EDU 360" | One table | **Fixed** |
| N24 | Medium | No | CommunityPage.tsx:160,218,447-448,527-535 | Internal wording, JSON field, long messages | Plain | **Fixed** |
| N25 | Medium | No | StaffAttendanceRulesPage.tsx:103,115,142; MessageComposerPage.tsx:175,263; StaffCheckInReviewPage.tsx:123-126 | C2/C7/ISO/Queue dispatch/liveness | Plain | **Fixed** |
| N26 | Medium | Partly | CommunityPage.tsx (panels, 385, 505) | Crowded; no panel body; details at bottom | Collapse, app-panel__body | **Fixed** |
| N27 | Medium | No | StaffLeaveApplicationPanel.tsx:198,204; StaffAttendancePages.css:18 | app-grid--2 has no CSS; undefined var falls to hex | app-form-grid; token | **Fixed** |
| N28 | Medium | No | LibraryCatalogPage.tsx:126-128,252 | Full reload per keystroke; no default due date | Debounce | **Partly: search done; default due date needs a decision** |
| N29 | Medium | Yes | TransportRoutePage.tsx:248 | Manifest under every tab, no Close | Dialog | **Fixed** |
| N30 | Medium | No | StaffAttendanceCheckInPage.tsx:196 | Submit disabled without hint | Hint | **Fixed** |
| PL-11 | Medium | Partly | design-system Notice; many modals | Modal form errors are vanishing toasts | Inline in Modal | **Fixed** |
| PL-12 | Medium | No | landing/LandingPage.tsx:1675 | Demo success is a toast, form just empties | Inline success | **Fixed** |
| PL-13 | Medium | No | InvoicesView.tsx:719; IntegrationTypes; Releases | Success message never cleared so repeat shows nothing | Clear on dismiss | **Fixed** |
| PL-14 | Medium | Yes | InvoicesView.tsx:722 | Buttons "Cancel" and "Cancel invoice", no number/amount | Keep invoice / Void invoice X | **Fixed** |
| PL-15 | Medium | Yes | InvoicesView.tsx | Approve and Send on one click | Confirm | **Fixed** |
| PL-16 | Medium | Yes | InvoicesView.tsx:440 | Create invoice preselects first school | No default | **Fixed** |
| PL-17 | Medium | No | InvoicesView discount | 10% prefilled, no new total | Preview | **Fixed** |
| PL-18 | Medium | No | InvoicesView.tsx:628 | No line editing from invoice detail | Add Edit lines | **Fixed** |
| PL-19 | Medium | No | InvoicesView.tsx:752 | Skipped billing notice shows ids and codes | Names | **Fixed** |
| PL-20 | Medium | Yes | TicketsView, SupportAccessView | End access on one click | Confirm | **Fixed** |
| PL-21 | Medium | No | TicketsView | No reassign; Resolved cannot reopen | Add | **Fixed** |
| PL-22 | Medium | Yes | TicketsView.tsx:553 | "Assigned" instead of name | Load assignees | **Fixed** |
| PL-23 | Medium | Partly | TicketsView | CRITICAL not red; "Resolved on time" unfounded | Fix | **Fixed** |
| PL-24 | Medium | No | TicketsView.tsx:625 | Undefined colour variables on subject link | Use token | **Fixed** |
| PL-25 | Medium | Yes | TicketsView, LandingCms, Releases | Long text unclamped in cells | Clamp | **Fixed** |
| PL-26 | Medium | Yes | TenantsView.tsx:955 | Unknown tenant id shows skeleton forever | Not found | **Fixed** |
| PL-27 | Medium | No | Invoices/Tickets detail | Load error also says not found | Branch | **Fixed** |
| PL-28 | Medium | Yes | PlansView.tsx:900 | Price printed twice on card | Remove | **Fixed** |
| PL-29 | Medium | No | PlansView.tsx:770 | Reactivate plan is red | primary | **Fixed** |
| PL-30 | Medium | Yes | ChangePasswordPage | No sign out on forced change | Add | **Fixed** |
| PL-32 | Medium | No | ChangePasswordPage | Errors not by field | Field errors | **Fixed** |
| PL-34 | Medium | No | 3 hand-made menus, 7 filter pill sets | Use shared components | | **Left: clean-up only** |
| PL-35 | Medium | Yes | TenantLifecycleModals.tsx:58,107 | Suspend/Archive primary not danger | danger | **Fixed** |
| PL-36 | Medium | Yes | TenantsView | 9 columns; "Open gates" jargon | Trim | **Fixed** |
| PL-37 | Medium | No | CreateTenantModal | Internal codes, one-option select, no sections | Plain words | **Fixed** |
| PL-38 | Medium | No | ActivateTenantModal | Role codes; close and reopen to refresh | Refresh button | **Fixed** |
| SF-12 | Medium | No | Grievance:396; Disciplinary:308; MeritList:290 | Row click fills panel below, no scroll/selection | Master-detail | **Partly: merit list row is not marked** |
| SF-13 | Medium | No | Grievance:518 | Actions offered on closed cases | Hide by status | **Fixed** |
| SF-14 | Medium | Partly | Grievance:322,339,358,374 | Jargon, unsearchable accused list, no copy receipt, Load button | Plain words, auto load | **Fixed** |
| SF-15 | Medium | No | Disciplinary:316 | Full description in each row | Clamp | **Fixed** |
| SF-16 | Medium | No | Grievance:258; Disciplinary:212 | Evidence download fixed name, no extension | Server name | **Fixed** |
| SF-17 | Medium | No | AddStudentModal.tsx:41; GuardianManagerModal.tsx:135 | Two relationship lists; Grandparent/Sibling saved as Other | One list | **Fixed** |
| SF-18 | Medium | No | StudentDirectoryPage.tsx:1116 | Edit profile flat grid ~18 boxes | Sections | **Fixed** |
| SF-19 | Medium | No | AddStudentModal.tsx:340 | app-form-section__title has no CSS | Define | **Fixed** |
| SF-20 | Medium | No | students/components/StudentPicker.tsx:41,76 | Two stacked fields break grids; 25 cap silent | Combobox | **Partly: only a "first 25 shown" hint** |
| SF-21 | Medium | Yes | StudentDirectoryPage.tsx:722 | No Collect fee/Certificate/ID links on student; single search result not preselected | Deep links | **Fixed** |
| SF-22 | Medium | Yes | finance/components/PrintableFeeReceipt.tsx:38,54 | No admission no/class/cheque no; raw CASH; two print buttons | Add; one button | **Partly: admission number added; class and cheque number need the server** |
| SF-23 | Medium | No | FeeStructureManagementPage.tsx:345 | Send for approval no confirm | Confirm | **Fixed** |
| SF-24 | Medium | Yes | finance/components/FeeSetupWizard.tsx:260 and other modals | Escape/backdrop discards filled form | Guard when dirty | **Fixed** |
| SF-25 | Medium | No | AddStudentModal.tsx:244 etc. | Form errors are auto-dismissing toasts | inline | **Left: not done** |
| SF-26 | Medium | No | ApplicantPortalPage.tsx:315,379,391,468 | ISO dates, bare fee, code categories, no document list | Format | **Fixed** |
| SF-27 | Medium | No | ApplicationScrutinyPage.tsx:224-270 | Little applicant detail; APPLICATION_FEE_RECEIPT labels; wide table | Detail drawer | **Partly: no side drawer** |
| SF-28 | Medium | No | MeritApprovalModal.tsx:26 | Approve dialog lacks cycle/round; jargon | Summarise | **Fixed** |
| SF-29 | Medium | Partly | MeritListGenerationPage.tsx:206,347 | Error state for no cycle; no link after conversion | EmptyState, link | **Fixed** |
| SF-30 | Medium | Partly | AdmissionCyclesPage.tsx:204,207; AdmissionEnquiryPanel.tsx:208 | Form above list; institution not auto; plain phone box | List first | **Partly: enquiry phone box stays plain** |
| SF-31 | Medium | Yes | payroll/pages/PayrollPage.css:57 | 9 CSS tokens do not exist | Real tokens | **Fixed** |
| SF-32 | Medium | No | PayrollPage.tsx:651 | Inline small texts run together | block | **Fixed** |
| SF-33 | Medium | Yes | PayrollPage.tsx:673 | Two primary buttons; Submit far down | Header action | **Fixed** |
| SF-34 | Medium | No | payroll/pages/MyBankAccountSection.tsx:50-75 | No re-enter/IFSC check; mixed error | Field errors | **Fixed** |
| SF-35 | Medium | No | documents/pages/CertificateRequestPage.tsx:295 | Year-end TC above ordinary request | Reorder | **Fixed** |
| SF-36 | Medium | Yes | CertificateRequestPage.tsx:323,376 | Result below lists; no search/paging | Top; filter | **Fixed** |
| SF-37 | Medium | Yes | PublicCertificateVerificationPage.tsx:49 | Shows TRANSFER_CERTIFICATE | humanize | **Fixed** |
| SF-38 | Medium | No | IdCardManagementPage.tsx:429,435 | Expired shows Active; ISO expiry; no search; 4 buttons | Badge, format | **Fixed** |
| SF-39 | Medium | Yes | PayrollPage.tsx:517,708 and others | Four date formats, many money formatters | Shared utils | **Partly: only the screens touched** |
| SF-40 | Medium | No | StaffInvoiceList.tsx:95; StudentFeesTab.tsx:157; StatusBadge.tsx:25 | Plain status text; many statuses grey | StatusBadge, tones | **Fixed** |
| SF-41 | Medium | Yes | several | Institution picker placed differently; Refresh/Load primaries | One place, auto | **Partly: ID cards, certificates and admissions only** |
| DS-02 | Medium | No | design-system/components/ConfirmDialog.tsx:34 | X, Escape, backdrop close the dialog while busy | Guard onClose while busy | **Fixed** |
| DS-03 | Medium | Yes | design-system/components/SelectField.tsx:88; MultiSelectField.tsx:250; ActionMenu.tsx:49; useDialogFocus.ts:25 | Escape on an open list also closes the dialog behind | stopPropagation; dialog stack | **Fixed** |
| DS-04 | Medium | Yes | design-system/components/Modal.tsx:58; FormModal.tsx:110 | Backdrop/Escape discards a half-filled form | Confirm discard / no backdrop close when dirty | **Fixed** |
| DS-05 | Medium | Yes | design-system/components/useDialogFocus.ts:63 | Focus goes to the X button, overrides autoFocus | Prefer first field | **Fixed** |
| DS-06 | Medium | Yes | design-system/components/DataTable.tsx:166; components.css:2319 | Empty table keeps 720px width on phones | Drop min-width when empty | **Fixed** |
| DS-07 | Medium | No | features/branding/useTenantBranding.ts:132 | Tenant colour not contrast-checked, same in both themes | Compute on-brand colour | **Fixed** |
| DS-08 | Medium | Yes | features/payroll/pages/PayrollPage.css:57-272 | Undefined tokens (--border-subtle, --surface-subtle, --text-secondary, --font-size-*, ...) | Use real tokens | **Fixed** |
| DS-09 | Medium | No | features/platform/components/dataprotection/DataProtectionWorkspaceView.tsx:335 | app-feedback-error/success have no CSS | Use Notice | **Fixed** |
| DS-10 | Medium | No | features/platform/components/support/TicketsView.tsx:625 | Two undefined colour vars; link looks like text | --color-text-brand | **Fixed** |
| DS-11 | Medium | No | features/landing/LandingPage.css | Own palette, hardcoded colours and px sizes, layered dark overrides | One token block per theme | **Fixed** |
| DS-12 | Medium | No | features/platform/components/billing/BillingEstimateShareModal.tsx:215-567 | 30px inputs, hand-made buttons, hardcoded colours/sizes | Shared components and tokens | **Partly: share buttons still hand-made** |
| DS-13 | Medium | No | design-system/components/DataTable.tsx:20 | No sort, search, numeric alignment | Add to shared table | **Partly: table supports sort, no page uses it, no search** |
| AC-28 | Low | No | D/HomeworkList.tsx:45,:60,:149 | app-note margin in cells | | **Fixed** |
| AC-29 | Low | No | A/pages/ReportCardViewerPage.tsx:669 | Long hash no wrap | | **Fixed** |
| AC-30 | Low | No | ReportCard:538, Oversight:237, Compliance:147, Review:311 | Raw codes / dates | | **Fixed** |
| AC-31 | Low | Yes | various | Wording | | **Left: no clear list of words** |
| AC-32 | Low | Yes | ExamSchedulePage.tsx:742 | Open vs Open cycle; Edit/Delete same look | | **Fixed** |
| AC-33 | Low | No | BulkUpload:187, HallTicket:217, SubjectGroups | Shared components not used | | **Left: clean-up only, no visible change** |
| AC-34 | Low | No | GenerationPanel:1170, HallTicket:353, StepInDialog:74 | Missing confirm/reason | | **Fixed** |
| AC-35 | Low | No | AttendanceShortagePage.tsx:154 | Both school and college filters | | **Fixed** |
| IA-21 | Low | No | IA:4757-4778 | Archive modal buttons left | Modal footer | **Fixed** |
| IA-22 | Low | No | StudentSensitiveDetailsPanel.tsx:60 and others | 6+ class names with no CSS | Existing classes | **Fixed** |
| IA-23 | Low | Yes | LP:851-863 | Bare divs in kpi-grid | MetricCard | **Fixed** |
| IA-24 | Low | Yes | SR:1130,1184 | Staff filters need Apply; role=button on tr | Live filter; link | **Fixed** |
| IA-25 | Low | No | components/calendar/SchoolCalendar.css:96 | 0.65rem hard-coded | Token | **Fixed** |
| N31 | Low | No | StaffAttendanceRegisterPage.tsx:33,52 | "Today's" for any date; raw status | StatusBadge | **Fixed** |
| N32 | Low | No | StaffCheckInReviewPage.tsx:50; SessionDeviceCard.tsx:45 | Local badges | Shared | **Partly: check-in and session cards done** |
| N33 | Low | No | components.css:1661, 3936-4009 | 10px label; literal sizes | Tokens | **Fixed** |
| N34 | Low | No | fines tables; message history; SelfServicePage.tsx:205 | Money no currency; long bodies; spacing; spelling | Format | **Fixed** |
| N35 | Low | No | student-leave Cancel; layout/usePinnedNav.ts:25 | "Cancel" vs "Cancel request"; 9th pin drops first | Rename, tell | **Fixed** |
| N36 | Low | No | Rules page vs CheckInLocationSettingsPage | Location set in two places | One | **Left: needs a decision (two location forms)** |
| PL-39 | Low | No | Lifecycle/Activate labels | Typed asterisks | required only | **Fixed** |
| PL-40 | Low | No | modal footers | Hand-made footers | footer prop | **Left: clean-up only** |
| PL-41 | Low | No | several | px font sizes | tokens | **Fixed** |
| PL-42 | Low | No | LandingPage.css | Hex colours, undefined --elevation-flat | tokens | **Fixed** |
| PL-43 | Low | Yes | about 20 files | Mixed date formats | one helper | **Fixed** |
| PL-44 | Low | No | platform | Mixed terms and enum codes | plain words | **Partly: some "tenant" wording stays** |
| PL-45 | Low | No | LoginPage code step | No way back to another account | Back link | **Fixed** |
| PL-46 | Low | No | PlatformUsersView, TicketsView | Hidden duplicate select | delete | **Fixed** |
| SF-42 | Low | No | StudentDirectoryPage.tsx:983,1403 | Note loses line breaks; no confirm | pre-wrap | **Fixed** |
| SF-43 | Low | No | Grievance:422; documents.css | Long unbroken text may clip | overflow-wrap | **Fixed** |
| SF-44 | Low | No | FeePaymentPortalPage.tsx:254 | Parent picks Razorpay/Stripe | Hide | **Left: needs a decision** |
| SF-45 | Low | No | dataprotection/TenantDataProtectionPage.tsx:89,177 | UUID column, typo | Fix | **Fixed** |
| SF-46 | Low | Yes | PrintableFeeReceipt.tsx:34 | Indigo off brand | Brand colour | **Fixed** |
| DS-14 | Low | No | several | Classes with no CSS: app-muted, app-grid, app-inline-form, app-definition-list, app-form-section__title etc. | Define them | **Fixed** |
| DS-15 | Low | No | components.css:2440; LandingPage.css:412 | More undefined vars | Real tokens | **Fixed** |
| DS-16 | Low | No | features/staff/pages/StaffAttendancePages.css:18 | Camera box stays light grey in dark | --color-bg-subtle | **Fixed** |
| DS-17 | Low | No | design-system/components.css:114-186,1124 | Literal shadows and emerald focus glow | Tokens | **Fixed** |
| DS-18 | Low | No | InvoicesView.tsx:935; SecurityPolicyView.tsx:368; TenantsView.tsx:1105 etc | Inline 1fr 1fr grids never collapse | app-form-grid | **Fixed** |
| DS-19 | Low | No | design-system/components/ConfirmDialog.tsx:40 | Own footer wrapper; phone buttons not stacked | Use fragment | **Fixed** |
| DS-20 | Low | No | design-system/tokens.css | Some status border / lifecycle dot contrasts under 3:1 | Darken | **Fixed** |
| DS-21 | Low | No | design-system/components.css | Duplicate rules, ~58 unused classes, wrapper re-exports | Merge | **Left: risky clean-up, no visible change** |

---

## 11. Reference

### 11.1 Temporary permission codes

No action codes were added. These existing codes stand in until the action catalogue is updated:

| Chunk | What | Stand-in code used | Needed |
|---|---|---|---|
| C13 | Edit staff attendance policy | `STAFF_ATTENDANCE_CHECKIN_LOCATION_MANAGE` | `STAFF_ATTENDANCE_POLICY_MANAGE` |
| C13 | Staff attendance register and reports | `STAFF_ATTENDANCE_CHECKIN_REVIEW` | `STAFF_ATTENDANCE_REPORT_VIEW` |
| C16 | Library fine waiver approval | `CONCESSION_APPROVE` (PO-T04) | confirm concession approvers are right |
| C17 | Student/Parent read class notices | none, so notices are hidden | `NOTICE_VIEW_OWN` |
| C18 | Report a post or comment | `COMMUNITY_LIKE_COMMENT` | PO decision; replace later |
| C18 | Pin or unpin a post | `COMMUNITY_POST_APPROVE` | PO decision; replace later |
| C18 | Word filter, hide comments, report outcomes | `COMMUNITY_COMMENT_HIDE` | PO decision; replace later |
| C18 | Event attendance and gallery | `EVENT_PROPOSE` (organiser), `EVENT_APPROVE` (approver) | PO decision; replace later |
| C19 | Engagement settings switch | `STRUCTURE_MANAGE` | `ENGAGEMENT_SETTINGS_MANAGE` |
| C3 | Student create, documents, checklist | `USER_CREATE`, `USER_BULK_UPLOAD`, `STUDENT_STATUS_CHANGE`, `STUDENT_SEARCH` | check against the role workbook |

Photo-consent management (C18) has no action code. Only parent roles can use it, and a database
trigger checks the guardian link.

### 11.2 School results publishing: differences from the specification
Built 22 Dec 2026 (BLK-09, SQL 155). These are deliberate.

  - D5 `publishResults` publishes an `app.exam` (the `marks_submission` model). The UI and
    teachers use the T7 model (`exam_cycle` / `exam_mark`). Migration 155 lets a
    `result_publication` point to an `exam_cycle_id` instead of an `exam_id` (exactly one of
    the two). This is a conflict between D4/D5 and the T7 prompt, which neither source
    resolves.
  - The publish gate `fn_publish_gate()` now has an exam-cycle branch: every active enrolled
    student of each in-scope paper's class needs an APPROVED mark (absent counts, as a mark).
    The report-card gate `fn_publish_gate(uuid,uuid)` now checks only the papers of the
    student's own class. Fee holds are unchanged.
  - Report-card generation from approved marks (`POST /report-cards/generate`) and publishing a
    whole class (`POST /report-cards/publish-class`) are not in D5. They were added at the
    user's request (one yearly card per student, plus a per-exam publish).
  - `POST /v1/tenants/{id}/result-publications` does not enforce the `Idempotency-Key` header
    yet. A duplicate publish is refused by the unique index instead (409 ALREADY_PUBLISHED).
  - School grades on report cards need an ACTIVE grading scheme; without one the grade is blank.

### 11.3 Timetable
- **Conflict, needs a decision:** V4.0 §8.3 [MD-05] says a double-booked teacher or room is a warning. SQL 65 (`ex_timetable_teacher_no_overlap`, `ex_timetable_room_no_overlap`) blocks the save, and test `65t` expects that. Screens must not say a warning can be overridden. Check TPA-19 first.

### 11.4 Tenant data deletion
A design exists only in git history (`E5-S4_PURGE_DESIGN.md`). It is not approved. It waits for OD-06.

### 11.5 Where the decisions are
- Made: `docs/GOVERNANCE_DECISION_LOG.md`, the only file.
- Still needed: section 6 of this tracker.
- List of events to monitor: `docs/OPERATIONS_RUNBOOK.md`, appendix.

### 11.6 Other files that are not trackers

| File | Use |
|---|---|
| `docs/GOVERNANCE_DECISION_LOG.md` | All decisions already made |
| `docs/PLATFORM_COMPLETION_PLAN.md`, `docs/TENANT_COMPLETION_PLAN.md` | Scope and rules. Their percentages are old; use section 1 |
| `docs/LIFECYCLE_ACCEPTANCE_CHECKLIST.md`, `docs/RESTORE_DRILL_CHECKLIST.md` | Blank forms to fill in during a test |
| `docs/ENGINEERING_RULES.md` | Rules for CI, database changes, releases, sign-in and messages |
| `docs/user-manual/school/UI_RULES.md`, `TEST_DATA_LIST.md` | Screen rules, and the records made in the test school |
