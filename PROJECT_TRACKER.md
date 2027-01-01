# EDU 360 Project Tracker

**This is the only tracker.** Progress, features, open work, bugs, retests, decisions and go-live items are all here.
**Last updated:** 2026-12-31 | **Branch:** `manoj_feature`, batch 3 included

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

Checked feature by feature in the code on 2026-12-29, and updated on 2026-12-30. A feature counts as **built** only when both the
server part and the screen exist. Partly built counts as half.

| Phase | Features | Built | Partly | Not built | Score | **Ready** | Server only |
|---|---:|---:|---:|---:|---:|---:|---:|
| Phase 1: main school and college system | 238 | 178 | 20 | 40 | 188 | **79%** | 80% |
| Phase 2: payroll, library, admissions, placement | 32 | 12 | 10 | 10 | 17 | **53%** | 55% |
| Phase 3: transport, hostel, alumni, research, API and integrations | 12 | 0 | 3 | 9 | 1.5 | **12%** | 12% |
| **All 3 phases** | **282** | **190** | **33** | **59** | **206.5** | **73%** | **74%** |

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
| 1 | Fees | 31 | 9 | 3 | 19 | 34% |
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

1. **Finish the features: 92 left** (57 to build from the start, 35 to finish). Listed below. The reason for each one is in section 2.
   The table above says 59 not built because it also counts 2 features that have some server code but no screen.
2. **Fix the bugs:** section 3.2 first, then 3.3, 3.5 and the audit findings in section 10.
3. **Check on a live system and retest:** section 4.
4. **Run the remaining tests:** section 9.
5. **Take the open decisions:** section 6. Some features and the go-live wait for these.
6. **Complete the production setup:** section 8.
7. **Product Owner accepts each feature.** Accepted today: 0 of 282.

**Phase 1: 60 left** (38 to build, 22 to finish)

- [ ] **Platform** (1). Finish: Upload, test, deploy and roll back releases.
- [ ] **Complaints** (1). Finish: Review escalated complaints.
- [ ] **Student notes** (1). Build: Turn parents' view of health notes on or off.
- [ ] **Data and records** (4). Build: Correct many records at once. Finish: Import students, staff, parents, fee dues or past results from templates; See own student record; Request a certificate, TC or record correction.
- [ ] **Exams** (3). Build: Download a hall ticket; Track backlogs and run supplementary exam registration; See own backlogs and register for supplementary exams.
- [ ] **Communication** (8). Build: Handle messages sent to the office; Tick which optional notifications the institution sends; Set up SMS sender ID and templates (DLT), email and meeting tools; See SMS, email and meeting-tool settings and status (read-only). Finish: Publish a university notice; Send an emergency notice; Send a one-way broadcast to a class; See failed SMS / email and wrong numbers.
- [ ] **Governance and data protection** (9). Build: Record audit findings; Prepare compliance reports and statutory returns (AISHE, UDISE+ and the like); Upload accreditation documents and map evidence; Approve or reject items in own governance area; Ask for own personal data, a correction or deletion; Handle personal-data requests. Finish: See audit logs; Export audit logs; Record a parent's consent with its date.
- [ ] **Reports and dashboards** (5). Build: Export UDISE+, AISHE and affiliating-university files. Finish: See fixed reports with filters; See the buyer dashboard (fees, attendance, results); Export ID card data (photo + details); See every tenant area read-only (oversight).
- [ ] **Timetable** (1). Finish: Mark a period as online (meeting created automatically). Everything is built except the link to a real meeting app, which needs an account (UD-45).
- [ ] **Fees** (22). Build: Enter fee policy data for the Finance Director; Ask for an out-of-range fee; First approval of a fee exception; Principal approval of a fee exception; Create scholarship schemes and run eligibility; Set late-fee rules; Ask to waive a late fee; Approve a late-fee waiver; Mark an online payment as paid by hand; Ask to cancel a wrong receipt; Approve a receipt cancellation; Lock a financial month; Ask to unlock a locked month; Approve unlocking a month; Send a manual fee reminder; See whether a student has dues (yes / no only); Export the ledger as a Tally-format file. Finish: Approve the scholarship list; Ask for a one-off discount for a student; Set the fee policy (heads, ranges, schemes, penalty policy); Download a receipt; See student ledgers, collections and fee reports.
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

---

## 2. Features by phase

All 282 features. "Server" is the backend, "Screen" is what the user sees.

### 2.1 Phase 1: main school and college system (188 of 238, 79%)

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

**Fees: 10.5 of 31**

| Feature | Server | Screen | Note |
|---|---|---|---|
| Enter fee policy data for the Finance Director (`FEE_POLICY_DATA_ENTER`) | Not built | Not built | No separate data entry for Finance Director. |
| Ask for an out-of-range fee (`FEE_EXCEPTION_REQUEST`) | Not built | Not built | No fee exception code. |
| First approval of a fee exception (`FEE_EXCEPTION_APPROVE_FIRST`) | Not built | Not built | No exception approval chain. |
| Principal approval of a fee exception (`FEE_EXCEPTION_APPROVE_PRINCIPAL`) | Not built | Not built | No exception approval chain. |
| Create scholarship schemes and run eligibility (`SCHOLARSHIP_MANAGE`) | Not built | Not built | No scheme or eligibility endpoints. |
| Approve the scholarship list (`SCHOLARSHIP_LIST_APPROVE`) | Partly | Not built | Handler only; nothing creates lists, no action mapped. |
| Ask for a one-off discount for a student (`CONCESSION_REQUEST`) | Built | Not built | API only; no screen raises a concession. |
| Set late-fee rules (`LATE_FEE_RULES_SET`) | Not built | Not built | Nightly calculator reads rules; nothing writes them. |
| Ask to waive a late fee (`LATE_FEE_WAIVER_REQUEST`) | Not built | Not built | Only library fine waivers exist. |
| Approve a late-fee waiver (`LATE_FEE_WAIVER_APPROVE`) | Not built | Not built | No late fee waiver. |
| Mark an online payment as paid by hand (`PAYMENT_MARK_PAID_MANUAL`) | Not built | Not built | No manual mark-paid. |
| Ask to cancel a wrong receipt (`RECEIPT_CANCEL_REQUEST`) | Not built | Not built | No cancellation endpoint. |
| Approve a receipt cancellation (`RECEIPT_CANCEL_APPROVE`) | Not built | Not built | No cancellation approval. |
| Lock a financial month (`PERIOD_LOCK`) | Not built | Not built | No financial month lock. |
| Ask to unlock a locked month (`PERIOD_UNLOCK_REQUEST`) | Not built | Not built | Payroll month lock is separate. |
| Approve unlocking a month (`PERIOD_UNLOCK_APPROVE`) | Not built | Not built | No endpoint. |
| Send a manual fee reminder (`FEE_REMINDER_SEND`) | Not built | Not built | Interface only, never used. |
| See whether a student has dues (yes / no only) (`DUES_STATUS_VIEW`) | Not built | Not built | Dues flag used internally only. |
| Export the ledger as a Tally-format file (`TALLY_EXPORT`) | Not built | Not built | Only a generic collection CSV. |
| Set the fee policy (heads, ranges, schemes, penalty policy) (`FEE_POLICY_SET`) | Partly | Partly | Heads and ranges; no schemes, penalty is note only. |
| Download a receipt (`RECEIPT_DOWNLOAD`) | Built | Partly | Print view; guardian receipt list, lookup needs payment reference. |
| See student ledgers, collections and fee reports (`LEDGER_VIEW`) | Built | Partly | Dues and collections shown; no student ledger screen. |
| Build a fee structure (`FEE_STRUCTURE_CREATE`) | Built | Built | Wizard creates structures. |
| Approve a fee structure (`FEE_STRUCTURE_APPROVE`) | Built | Built | Submit then approve in inbox. |
| Define installments (`INSTALLMENT_SET`) | Built | Built | Done inside fee structure creation. |
| Approve a concession (`CONCESSION_APPROVE`) | Built | Built | Approval inbox. |
| Pay fees online (`FEE_PAY_ONLINE`) | Built | Built | Needs gateway keys configured. |
| Record a cash or cheque payment (`PAYMENT_OFFLINE_RECORD`) | Built | Built | Cash or cheque with receipt. |
| Override the no-dues check for a certificate or TC (`NO_DUES_OVERRIDE`) | Built | Built | Reason audited. |
| See the daily collection report (`DAILY_COLLECTION_REPORT_VIEW`) | Built | Built | Includes CSV download. |
| See own or own child's fees, dues and receipts (`FEE_VIEW_OWN`) | Built | Built | Dues and receipts. |

**Risk monitoring: 0.5 of 4**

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

### 3.1 Being built or next
- [ ] PERF-1 the 500 ID card test takes about 60 seconds (119 on a busy computer, 30 Dec), right at its limit, so it passes on some runs and fails on others. Make it faster or change the limit.
- [ ] COL-S5 college: 75% attendance per subject for exams, backlogs and supplementary exams, report-card withdraw. Mentor assignment exists.
- [ ] NOTIF-2 phone push alerts (installable app). Needs its own plan and approval.
- [ ] PART-1b (asked 31 Dec) **Batch 4, fees and scholarships: approved, being built.** 9 features: scholarship schemes and list approval, discount request, late fee rules, late fee waiver request and approval, fee policy, receipts, student account. Decisions UD-60 to UD-63. The edge cases must be tested too. NB-27 (UD-59) is built at the same time.
- [ ] PART-1 (asked by the user, 29 Dec) finish every half-built feature of Phase 1 and Phase 2, with screen, server and database, tested end to end. 55 features: 45 in Phase 1 (35 partly built, and 10 with server parts but no screen) and 10 in Phase 2. The first count of 52 missed 3 with no screen: submit an assignment, confirm loss of pay, ask for a discount. Overall plan approved on 29 Dec (UD-44, UD-45). Each batch needs its own yes. Principal approvals stay the same (UD-46). Batch 1 (learning, with homework status marking): approved on 29 Dec, **built and tested on 29 Dec** (SQL 170), waiting for live checks in section 4.1. 48 of the 55 left. Batch 2 (exams and results, 9 features, with NB-3 and COL-S3): approved on 29 Dec, college marks go to the HOD and then the Principal (UD-47). **Built and tested on 29 Dec** (SQL 172), waiting for live checks in section 4.1. All 9 are complete since 30 Dec. 39 of the 55 left. Next: batch 3 (attendance, leave, online periods, risk, 11 features): plan approved on 29 Dec (UD-52 to UD-57). **Built and tested on 30 Dec** (SQL 174 to 176), waiting for live checks in section 4.1. 10 of 11 are complete; the online period waits for a meeting account. 32 of the 55 left (3 of the 11 were not half-built before). Next: batch 4 (fees and scholarships), plan not sent yet.
- [ ] DOCS-1 clean-up of `docs/` done on 29 Dec: 69 files removed, useful rules moved to `docs/ENGINEERING_RULES.md`. Still open, waiting for the user: keep or remove `docs/E2E_FLOW/` (6 files), the Platform Owner manual (Word) and `docs/user-manual/school/TEST_DATA_LIST.md`.
- [ ] Features marked "Not built" in section 2.

### 3.2 Bugs found, not fixed
Status on 29 December. **Confirmed** means the fault was read in the code twice. None was tried on a live system. Each fix needs approval first.

**Serious**
- [ ] NB-24 (found 30 Dec, read in the code) **A result withdrawal can get stuck.** The approver is chosen by role, not by person. If the College Admin who asks is also the only Principal or Management person, nobody can decide it (`ResultPublicationService.java`). Not approved yet.
- [ ] NB-25 (found 30 Dec, read in the code) **A college code in capital letters shows wrongly on the detail page**, for example "NBC" shows as "Nbc" (`DetailPageFrame.tsx`). Small. Not approved yet.
- [ ] NB-26 (found 30 Dec, read in the code) **"Odd and even Saturdays" are counted by the week of the year in the daily activity job and the engagement page.** Everywhere else they mean the 1st, 3rd and 5th of the month (`EngagementDailyJob.java`, `EngagementService.java`). Not approved yet.
- [ ] NB-27 (found 30 Dec, read in the code) **Payroll and leave use different off days.** Payroll reads the staff attendance policy (Sunday by default), leave reads the weekly off rules. So "count the off days in between" takes leave days but does not cut pay. **Decided 31 Dec (UD-59): cut the pay for those off days too. Being built.**
- [ ] NB-28 (found 30 Dec, read in the code) **A prepared payroll is not worked out again** when a leave is cancelled. The screen names the month to check. Not approved yet.
- [ ] NB-29 (found 30 Dec, read in the code) **Unpaid leave approved after that month's payroll is approved never reaches the pay.** Not approved yet.
- [ ] NB-30 (found 30 Dec, read in the code) **The document link on the staff leave calendar probably does not open**, because it is a plain link without the sign-in (`StaffLeaveCalendarPage.tsx`). Small. Not approved yet.
- [ ] NB-31 (found 30 Dec, read in the code) **Opening a medical exemption paper is not recorded.** Student leave papers are recorded (UD-54); these are not. Not approved yet.
- [ ] NB-32 (found 30 Dec, read in the code) **The parent and student attendance pages can show a different percentage from staff**, because they ignore approved corrections and count registers not sent yet. Not approved yet.
- [ ] NB-33 (found 30 Dec, read in the code) **A teacher can save marks in a register another teacher opened**, before it is sent (`AttendanceService.java`, `recordEntries`). The same department and right are still needed. Not approved yet.
- [ ] NB-34 (found 30 Dec) **An HOD who opens the timetable without choosing a section gets an error.** Reported by the build, not tried live. Not approved yet.
- [ ] NB-10 old library fines already marked paid at the library may still show as unpaid on the student's fee account. Needs a decision on old records.
- [ ] DASH-8 Principals with only one role see no grievance cases. The database rule (SQL 143) needs a saved active role, and only switching roles saves one. Waiting for user.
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

**Do this first:** run `.\dev-up.ps1`. It applies the waiting database changes (167 to 176 and any earlier ones) and restarts the backend.
Never build `api/` while the backend runs from the same folder. That caused the TC-30 timetable error.

### 4.1 Live checks by the team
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
- [ ] **S-13 send back for correction:** you approved it on 16 Dec, but it conflicts with TPA-16 ("reject and submit again"). Keep TPA-16, allow it only for leave and marks, or replace the rule? (TPA-21)
- [ ] **MFA-SW-3** turn two-step login on before go-live? The specification says it is mandatory (D1 NF-09).
- [ ] **DASH-12** should the 3 office staff roles handle certificates and ID cards?
- [ ] **TPL-12** the parents' permission rule for children's photos, before go-live.
- [ ] **FN-19, FN-37, FN-38, FN-59, UX-31** from the 23 Dec bug chart. **FN-47** selfie screen: ask the developer.
- [ ] **Study material rights:** School Admin and College Admin have no study material right. Management can see the list but not open the files. An HOD can only list subject groups. This may conflict with "top post holds all authority". Give them the rights, or keep it so?
- [ ] **Homework compliance:** it counts only work handed in online, so a school that marks homework by hand shows 0%. Count the teacher's marks too?
- [ ] **University exams:** may college staff choose the invigilators?
- [ ] **Undo publish for exam dates** (asked 30 Dec): today nobody can change or take back published dates. Add an undo for the person who may publish, only until the first hall ticket or mark?
- [ ] **NB-24 to NB-34** (NB-24 and NB-25 asked 30 Dec): fix these small faults before batch 4?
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
- [ ] Fee receipts have no server PDF, only browser print. No late-fee screen.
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

All 240 entries were compared with today's code: **81 fixed, 114 open, 32 partly fixed, 13 not a bug.**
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
| FE-DATA-013 | Partly | `FeePaymentPortalPage.tsx:167` | Failed lookup clears the receipt; editing the reference still leaves the old one. |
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
| FE-STATE-012 | Partly | `StudentFeeInvoicesPage.tsx:66` | Payment page is guarded; own-invoices page can still show the previous student's invoices. |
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
| FE-UX-027 | Partly | `StudentFeeInvoicesPage.tsx:66` | Portal invoices guarded; own-invoice page and receipt lookup still accept late responses. |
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
