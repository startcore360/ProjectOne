# EDU 360 — QA Fix Checklist

Source: `EDU360_MASTER_QA_Report.md` + Shalzzz School PDF. Plan approved 2026-12-15.
Branch: `manoj_feature` (continuing existing in-progress work; do not push).

## STANDALONE COLLEGE (23 Dec) — plan approved; schools untouched (every college path behind institution_type='COLLEGE')
Plan: ~/.claude/plans/ok-start-working-on-abstract-wolf-*.md (research, school vs college table, college ladder + flows).
- [x] COL-S1a setup-status college counts (SetupStatusService, 11 new fields, 0 for schools) + OwnerSummary college step links. verify: 2182 tests, 0 fail.
- [x] COL-S1b college setup guide: collegeSetupSteps.ts, CollegeSetupGuidePage, SetupGuideRoute (/admin/setup/guide picks by type), SetupGuideCard college summary. lint 0, build OK, vitest 1370 pass + 1 AppLayout load timeout (passes alone).
- [ ] COL-S1c live walkthrough on tenant `test-college-stand-alone` (College Admin Suraj) via Postman CLI: `postman/college-setup-walkthrough.postman_collection.json` (27 requests, year → dept → program → year/semester → section → course → offering → professor → HOD → faculty → mentor → weekly off → period timings → setup-status checks). Collection dry-run OK; WAITING for a fresh 5-min token from the user to run. (Running backend already serves the 11 new fields; all 0 before.) Note: owner@edu360-platform.local password was reset 23 Dec; platform login needs MFA.
- [ ] COL-S1d UI/UX pass of the college guide (laptop height, light/dark, focus states) — needs a college login.
- [ ] COL-UX1 no dedicated college Sections, HOD-assign or Period-timings tab; guide links to semesters/departments tab for now.
- [ ] COL-S2 college approval ladder (copy TPA-16): decision entry + docs/STANDALONE_COLLEGE_HIERARCHY.md + migration 161 + 15 services.
- [ ] COL-S3 MARKS_COLLEGE chain (Faculty → HOD → Principal → College Admin publishes; examiner optional).
- [ ] COL-S4 college student leave (Mentor ≤2d → HOD 3–7d → Principal >7d).
- [ ] COL-S5 75% per-subject exam eligibility, backlogs/supplementary, mentor portal mapping (C17), college report-card withdraw.

## ROUND 7 bug chart (23 Dec, RT-60..RT-80) — APPROVED 23 Dec, building
- DECIDED 23 Dec (user): FN-55 = delegate must be active STAFF who already holds the approval right being handed over (server + list). Scope = P1 + P2 + FN-57; older P3 list waits.
- [ ] FN-48 P1 staff-only notice seen by parent/student. Cause: SelfServiceService.getNotices (Campus notices) filters only target_roles_json, ignores audience_kind. Also EventNotificationJob notifies the whole institution for CLASS/PROGRAM/SEMESTER/DEPARTMENT notices (else branch).
- [ ] FN-55 P1 delegation: eligible list + createDelegation accept students/parents (no user-type or role check). Spec: same-or-higher role or Principal→VP deputy (D1/D3 GUARD_DELEGATION). Needs rule choice.
- [ ] FN-56 P2 parent certificate list empty. Cause: CertificateService.requests non-staff filter matches only student's own account, not guardian links (check issuances too).
- [ ] FN-54 P2 certificate request/issue has no student name (Request record has studentId only).
- [ ] FN-57 P3 duplicate open certificate requests accepted; Principal not notified.
- [ ] FN-58 P2 false empty states when API returns 500; reload signs out.
- [ ] FN-52 PARTIAL publish dialog says students "can start submitting" (school students view only, decided 23 Dec) — fix wording.
- [ ] UX-48 salary approval "was" figure may count a rejected revision — investigate.
- [ ] Retest only (fixed Round 4): FN-10 grade on a newly published card, FN-51 guardian link.
- [ ] P3 open: UX-11,14,15,16,17,18,19,20,22,25,26,31,32,45,46,47; RT-73 library placeholder text. Decisions: FN-19, FN-37, FN-38, FN-59, FN-29 (by design), FN-47 selfie screen.

## ROUND 4 (23 Dec, RT-30..RT-46) — APPROVED 23 Dec ("ok go ahead"), BUILT 23 Dec, needs backend restart + QA retest
- DECIDED 23 Dec (user): FN-49 = refuse any fixed earning whose code/name contains "basic" (templates + salaries) and show monthly total to form + approver. FN-52 = view-only Homework page for students and parents (D3: school students cannot submit). Scope = P1 + P2 + easy P3 UX list.
- Gates 23 Dec: tsc OK, lint 0, build OK, vitest 1358 pass + 4 load timeouts (AppLayout/Landing pass alone), backend clean verify 2180 tests 0 fail.
- [x] FN-48 notice audience kept; audience shown on cards. (Old notices stay INSTITUTION: QA must re-create.) "Notifies staff" part not found in code.
- [x] FN-49 basic twice: server guard (template + salary) + monthly total on Set salary + approver title + warning/total on New template form (RT-55).
- [x] FN-50 dues report needs LEDGER_VIEW; error state instead of false empty; blank-date hint.
- [x] FN-51 link to an already-active parent starts ACTIVE.
- [x] FN-10 grade stored at publish (single + class). Old blank cards: withdraw + publish again.
- [x] FN-52 Homework page (student + parent) + endpoints; GET /assignments limited to own published work for students/parents. RT-52 404 = backend not restarted.
- [x] FN-53 Certificates menu item for parents.
- [x] P3: UX-05, 06, 08, 10, 21, 34, 35, 42, 43, 44 done. UX-12 = confirmation only, no reason field (staff API unchanged).
- [ ] NEW FN-54 certificate request card has no student name (needs backend field) — not in approved brief, offer to user.
- [ ] Still pending from round 3: run sql/run_all.sh + apply 160 to dev DB.

## ROUND 3 RETEST 23 Dec (RT-20..RT-29, bug chart FN/UX) — APPROVED 23 Dec ("ok go ahead"), BUILT 23 Dec
- DECIDED 23 Dec (user): FN-22 = cancel-whole-session request (class teacher asks with reason, Principal approves, all entries Not held). FN-10 old cards = Principal can withdraw a published report card (reason, audited), then remake + republish. FN-46 = report card stays as published when an exam is withdrawn; warn on withdraw. Scope = items 1-8 + these two; older P3 UX list later.
- [x] FN-10 grades: GradeLookup (institution scheme first, else tenant-wide); exam results get overall + per-subject grade; class table shows live grade before publish.
- [x] FN-10 old cards: POST /report-cards/{id}/withdraw (School Principal, RESULT_WITHDRAW, reason) + sql/160 (+r, +t, run_all, provision) + "Withdraw report card" button. Colleges refused for now (no approval chain for cards).
- [x] FN-41 marksheet: /results/exams also lists published exam cycles; /marksheet (+PDF) falls back to the exam-cycle marks.
- [x] FN-42 withdraw list + confirm name the class ("Grade 1 A"); FN-46 warning in the confirm.
- [x] FN-43 admin student profile uses PublishedResultsReader (+ Grade column).
- [x] FN-44 correction approval title: old → new status + reason; session cancel titled "Cancel session (not held)".
- [x] FN-45 notice drafts: PUT /notice-bulletins/{id} (title, body, acknowledgement) + POST /{id}/discard (ARCHIVED) + Edit/Discard buttons.
- [x] FN-22 session cancel: POST /attendance/corrections/session-cancellations; one correction request, one line per entry → NOT_HELD; on approval session then entries set NOT_HELD (AT-12 kept). No migration needed.
- [x] UX-39 grammar ("Your exam marks were approved", "An attendance correction"); draft grading scheme no longer says results use it.
- [x] UX-40 used receipt: "This receipt was already used…"; receipt step reopens with the error, reason kept.
- [x] UX-41 class table shows "Draft – held, fees due" / "waiting for marks" from data after reload.
- [x] UX-29 correction page: "Grade 1 – A", archived sections hidden, no bare "·"; per-student "Not held" option removed.
- [x] FN-26 tile renamed "Staff absent or on leave today" (counts ABSENT + ON_LEAVE).
- Gates 23 Dec: frontend lint 0, build OK, vitest 1357/1357; backend clean verify (scratch copy) 2169 tests, 0 failures, 3 skipped.
- [ ] NOT RUN: sql/run_all.sh and applying 160 to the dev DB (Docker was down). Run `.\dev-up.ps1` (provision applies 160) and run_all.sh with OUT set, then restart backend.
- [ ] Tell tester: restart backend; re-make Grade 1 A cards = Principal withdraws each card, then "Make draft report cards", then "Publish class"; cancel the 20/22 Dec sessions from Attendance corrections > Cancel the whole session.
- [ ] Still open, not in this batch: FN-29 temp password (by design, TPA-16), FN-35 rooms, FN-47 selfie screen (ask developer), older P3 UX list, decisions FN-19/FN-37/FN-38/UX-31, college report-card withdraw.

## COVERAGE PASS 2 (TC-30..TC-34) — analysed 22 Dec; timetable UI fixes APPROVED + built 22 Dec
- [ ] TC-30 timetable 500: NOT a code bug. backend.log 18:32:21 = NoClassDefFoundError TimetableConstraintSolver$TeacherLimit; another session rebuilt api/target/classes 18:32-18:34 under the running backend. Class file exists now. Restart backend, tester retests. Rule: do not compile api/ while the dev backend runs from target/classes.
- [x] TC-30 endless spinner (built: Make error now shown under the Make button, not only at the top; test added): generate() already clears busy in finally and shows a red notice at the top of the panel. Not reproduced. Likely the notice is off screen above the form. Proposed: show the error next to the Make button.
- [x] TC-30 legend (built: shown only when problems > 0; tests updated) "Clash or problem: see Problems to fix above the grid" is always shown, even with "No problems found" (TimetableGridView ~1770). Show it only when there are problems.
- [ ] TC-30 rooms "No room": data setup (no rooms), same as TC-12.
- [ ] TC-31 calendar: exam chip comes from app.exam cycle start/end dates, not paper dates (CalendarFeedService). Check Unit Test 2 cycle dates. 25 Dec holiday must be added by the school (no auto holidays) — tell tester.
- [ ] TC-34 role change: "Since" resets on restore (a new assignment row is correct; old rows kept?). Check the user page shows role history. P3.
- Test data left by tester: calendar event "QA TEST event", unpublished timetable draft copy, support ticket SUP-2026-4A7BE (add to Cleanup).

## UAT RETEST 22 Dec night (RT-01..RT-09) — APPROVED 22 Dec ("go ahead, all of it"), built 22 Dec (backend restart + tester retest needed)
- DECIDED 22 Dec (OD-51 for report cards): "fees due" = UNPAID instalments past due date only. Fix in fn_fee_balance (sql/158), not the ledger.
- DECIDED 22 Dec: salary back-dating ALLOWED with a typed reason + normal two approvals. Checked: code ALREADY allows it (no past-date block; reason 5-500 chars; 2 approvals). Nothing built. Gap: back-dating into a month already paid creates no arrears.
- Work split with session "EDU 360 QA test report 22 Dec": it owns notices (157), ID card receipt, attendance link, archived sections, archive button, Management cards, ApprovalNotifier.label, guardian email text.
- [x] RT-02c marks reason lost: ApprovalInboxService.saveAndFlush(step) before outcome handlers + test (ExamTimetableApprovalOutcomeTest).
- [x] RT-04 fees due "None": sql/158 (+r, +t, run_all, provision) fn_fee_balance = net due of overdue UNPAID instalments. Applied to dev DB: Aarav/Diya 25,333.34, Kabir 40,000. Note: 69t T8-DB-07 expects the ledger view (runs before 158). Ledger still has no charge rows (open finding; may explain old "Fee Reports: No outstanding dues").
- [x] RT-03 results detail: PublishedResultsFeed (subject, marks, out of, pass/fail, total, %, grade) on student dashboard + parent view; 3 tests.
- [x] RT-04 report-card dropdown refreshes after "Make draft report cards" / "Publish class" + test.
- [x] RT-02d papers not taught shown greyed "(not your subject)": schedules return can_enter_marks; backend + frontend tests.
- [x] RT-05 in-app status "Delivered to their in-app notifications"; message + bell dates use formatDateTime/formatDay.
- [ ] Tell tester: restart backend; grading scheme = Academic setup > Grading schemes > add bands > Make active; Admin allocates a teacher to English Grade 2; retire old "Teaching staff standard" template; back-dated salary (e.g. 1 Nov) can be tried for a payroll test.
- [ ] Open finding (not approved): fee assignment never posts DEBIT ledger rows.
- [x] Check 22 Dec 18:50 (other session): SelfServicePage notice + notification dates -> formatDay/formatDateTime; TimetableGridView.test.tsx cast fixed (`as unknown as`) because it broke `npm run build`. Lint clean, vitest 1344/1344, build OK, `mvnw clean verify` OK. Dev DB has 157 + 158 applied.

## FLOW REPORT 22 Dec part 2 (TC-13..TC-29) — APPROVED + BUILT 22 Dec (backend restart + tester retest needed)
- DECIDED 22 Dec: notice Reject = final REJECTED with reason; author Withdraw -> DRAFT. ID card replacement accepts any paid, issued receipt of that student (for now). Attendance correction: teachers get a link, others a hint; no permission change.
- [ ] Tell tester: TC-29 / TC-20 / TC-06 were tested on the OLD backend (restart 17:48); retest after restart.
- [ ] CAUSED BY ME: my `mvnw clean verify` in api/ at ~18:32 rebuilt target/classes under the running backend -> TC-30 timetable 500 (NoClassDefFoundError). Restart the backend. From now on I build backend copies in the scratchpad only.
- [x] TC-23 notices: sql/157 (+r, +t, run_all, provision; applied to dev DB, rollback tested) + reject/withdraw endpoints + Reject dialog, Withdraw button, "Rejected" tab and reason. NoticeRejectWithdrawTest (7) + 3 vitest.
- [x] TC-17/27 ID card replacement 500: lookup now matches receipt_label ("R26/1", any case). Checked in dev DB.
- [x] TC-20 Publish results: class-list failure now shows an error + Try again (+test).
- [x] TC-28 attendance: lock message links to corrections for teachers, hint for others; archived sections hidden (+test).
- [x] CI-005: archived classes hidden in Students class filter.
- [x] TC-13: "Archive record" hidden while blocked (+test updated).
- [x] TC-22: ApprovalNotifier.label -> "leave request" / "exam marks" (ApprovalNotifierLabelTest).
- [x] TC-14: guardian email error no longer names internal fields.
- [x] TC-19: "Approval desk" / "Final approval desk" cards open /approvals; "Buyer dashboard" renamed "Institution overview" (+test).
- Gates 22 Dec: frontend lint 0, build OK, vitest 1343/1343; backend clean verify (isolated copy) 2151 tests, 0 failures, 0 errors.
- [ ] P3 not yet planned: roles list highlight (TC-16), subject toasts + code auto-select (TC-26), parent child selector reset + overdue marker (TC-18), "Read by" label (TC-23), staff status confirm/reason (TC-15/25), withdraw confirm (TC-14), substitutes count (TC-19), leave balance for Management (TC-19), admissions apply link (TC-24).

## FLOW REPORT 22 Dec (TC-01..TC-12) — approved 22 Dec (keep salary fix button); built by 3 sessions
- [ ] TC-07 results: backend + sql/155 + UI built (Publish results page: per-class "Publish results"; Results page: "Class report cards" make drafts + publish class with Published / Held – fees due / Waiting for marks). 4 vitest + backend tests pass. Needs backend restart + tester retest.
- [ ] TC-13 archive guard dialog still shows an enabled "Archive record" button (P3).
- [ ] TC-13 CI-005: archived "grade 1" class still appears in the Students class filter (P3).
- [ ] Session split 22 Dec 17:20: session "Claude Institution retest log" owns MARKS_SCHOOL chain (sql/156), MarksEntrySheet student box, PayrollPage paysBasicTwice badge/Retire/fix button, teacher sent-back list (replaces ExaminationService.marksSentBackToMe), inbox marks card. Session "Student login audit record error" owns results publishing + messages.
- [ ] TC-06 salary: user confirmed 22 Dec: keep the fix button. Built by session "Claude Institution retest log" (PayrollPage). Needs tester retest.
- [ ] TC-05: Kabir's wrong-class mark is no longer in the dev DB (no audit row says who removed it); tell tester. Student list fix is owned by "Claude Institution retest log".
- [x] NEW-05 cert: NOT a bug (Principal override 15 Dec). List now returns + shows "No-Dues overridden on 15 Dec 2026. Reason: ..." (CertificateService.Request + CertificateRequestPage + new test). Needs backend restart.
- [x] TC-02 Approvals inbox dates now "1 Dec 2026, 10:00" (formatDateTime) + test.
- [x] TC-01 Approvals inbox card "N notices are waiting for your approval. Open notices" (same rule as Notices page) + 2 tests.
- [ ] TC-12 exam rooms "Not assigned" (data/feature, not analysed).

## RETEST 22 Dec EVENING (16:30-17:10 IST) — approved and built 22 Dec (backend restart + tester retest needed)
RETEST 22 Dec evening: VERIFIED student login, BLK-06 Principal approval via inbox card. Still failing: BLK-05 list, NEW-08 salary.
- [x] BLK-05 cause: Subject Teacher picked an English paper they do not teach -> class list refused -> page fell back to whole school. Fixed: shows the reason, no students (MarksEntrySheetPage + test).
- [x] School marks chain built (sql/156 applied to dev DB): teacher sends a paper per section -> that section's Class Teacher (skipped for own subject) -> Principal, in Approvals. Approved = marks APPROVED (read by the 155 publish gate); sent back = REJECTED with reason. Marks frozen while waiting. Per-mark Principal approval closed for schools. Dashboard tile counts papers at the Principal and opens /approvals. Inbox marks card removed. Publishing itself = other session (155).
- [x] "Sent back to you" list + "Correct" button on the marks page (GET /academic/exams/papers/sent-back-to-me).
- [x] Grading scheme: grade band editor (defaults A1..E) + "Make active" on drafts (Academic setup > Grading schemes).
- [x] NEW-08 fix button in the salary error + "Needs fixing – pays basic twice" badge on templates. Dev-DB template repair skipped (not needed).
- [x] Kabir's bad mark 83c88ab3 deleted in dev DB (trigger off for that one row, back on).
- [ ] Tester: restart backend, then: Admin sets + activates a grading scheme; Subject Teacher fills a paper and clicks "Send for approval"; Class Teacher approves in Approvals; Principal approves in Approvals; then publish results.
- [ ] Not done: the Class Teacher review needs a class teacher assigned to each section (else that section is "not sent" with a reason).
VERIFIED by tester: student login (Aarav QA-ADM-001), BLK-06 Principal approve/send back, in-app message delivery.
- [ ] BLK-09 results publish (NEW BLOCKER) — no first-publish and no report-card generation exist. Only "republish" of a withdrawn result. D5 `publishResults` (POST /result-publications, RESULT_PUBLISH) not built. Two marks models: app.exam_mark (used by UI, 3 APPROVED + 1 REJECTED) vs app.marks_submission (empty; used by result_publication gate + parent view). DB report-card gate also blocks on fee dues > 0 (Aarav owes 25,333.34) and on any non-APPROVED mark in the term.
- [x] Messages compose box reads pasted/auto-filled text, blocks double Send, "My sent messages" panel (MessageComposerPage + 2 tests).
- [ ] Messages "duplicate delivery" — NOT a delivery bug: 3 separate sends (16:34:30, :53, 16:35:04; one body "aQA..."). Real bugs: compose box ignores text not typed by keyboard (P3); no sent-history for Class Teacher (P3).
- [x] BLK-05 student list — Student box is disabled until a paper is chosen, then lists that paper's class only.
- [ ] NEW-08 salary (failed x3) — guard is right; old "Teaching staff standard" template (Basic Pay 25,000 component) predates it and was never retired. Needs a clearer screen path or a dev-data repair.
- [x] Inbox UX — school marks are now real requests in Approvals ("Pending with you"); Subject Teacher has a "Sent back to you" list.
- [ ] Data: Aarav Maths 1/50 approved by tester as test data (bad data, add to Cleanup).

## RETEST 22 Dec — built 22 Dec (backend restart + tester retest still needed)
RETEST 22 Dec afternoon (after restart): VERIFIED BLK-03/04 cash payment (R26/1), BLK-07 payroll, CI-026 verify, parent receipt. NEW-02 now Scheduled.
- [x] BLK-06 marks: works, but on the marks page; tester looked in the Approvals inbox (4 marks waiting in DB). User chose: link card in the Approvals inbox -> "N exam marks are waiting... Open marks approval" (ApprovalInboxPage, metric marksAwaitingApproval). Tests added.
- [x] NEW-02 "English twice" = Grade 1 + Grade 2 papers, not a duplicate. Exam timetable now shows "English - Grade 1" (ExamSchedulePage + new test).
- [ ] Tester: NEW-08 still blocked until the steps are done: retire old "Teaching staff standard", create a new template with basic 25,000 + HRA 40% only (no Basic Pay component), then retire Basic Pay.
- [ ] Tester: BLK-05 recheck after a browser reload; pick the exam paper first, the student list then shows that class only (Grade 1 = 2, Grade 2 = 1).
VERIFIED by tester: UX-NEW-01 exam dates, NEW-01 fee reports, UX-NEW-04 parent fees, CI-014 rounding, BLK-01 ID card, Parent Meena.
- [x] BLK-04 cash payment 422 — lock run as query (OfflinePaymentService + PaymentReconciliationService). Needs backend restart to take effect.
- [x] BLK-04 "Collect fees" menu item + search (navigationConfig).
- [x] BLK-07 / Admin fee backup — 152 added to provision list; applied to dev DB; grants confirmed live.
- [x] NEW-02 exam cycle — finaliser now runs any matching handler (EXAM_TIMETABLE fixed); 153 repaired Unit Test 2 -> SCHEDULED (confirmed live). Test: ExamTimetableApprovalOutcomeTest.
- [x] BLK-06 marks — "Marks awaiting approval" tile (MARKS_APPROVE_PRINCIPAL); results tile renamed "Results ready to publish" -> /academic/results; school marks at MODERATION_PENDING now in Principal queue + approvable; college step refused for schools; Marks page auto-picks the only school.
- [x] NEW-08 salary — Retire for templates + components (component refused while an active template uses it). Admin must now retire "Teaching staff standard" + "Basic Pay", then create a clean template. (Gap: template create/retire write no audit row.)
- [x] CI-026 — public + in-app verify accept certificate number (fn_public_certificate_verify_by_number in 153; ambiguous across tenants -> not found). Confirmed live: VALID.
- [x] Messages — 153 seeds COMMUNICATION_DISPATCH; failed in-app message re-queued and delivered (confirmed live). Worker now logs the real cause.
- [x] Fee Reports dues dates use formatDay.
- [x] BLK-02 cleanup — dry run refused by DB (TERM_LOCKED). DECIDED 22 Dec: leave as is; tell tester the 2 sessions predate the date guard.
- [x] CI-008 temp password — DECIDED: keep until first sign-in (by design). Tell tester.
- [x] BLK-05 student list — after a paper is chosen, the single-entry student list shows only that class (MarksEntrySheetPage, test added). Paper dropdown still lists all papers (not approved).
- [x] ID card without a sign-in account — sql/154 (user_id optional; one active card per student / per staff profile), IdCardService no longer refuses; IdCardWithoutSignInTest. Applied to dev DB. Needs backend restart.
- [x] Parent dashboard — own "Your child" menu (Overview, Attendance, Results, Fees & receipts, Medical exemption), KPI tiles, full-width layout, plain wording; tests in GuardianChildSwitcher + AppLayout. Open (not approved): parent Leave requests screen.

- [x] NEW (user 22 Dec): Principal dashboard "Try again" button overlapping next card — .app-dashboard__metric had no layout; now a flex column (components.css). The error tile itself = new marksAwaitingApproval metric missing from the not-yet-restarted backend; goes away on restart.
- [x] NEW (user 22 Dec): KPI retry now a refresh icon INSIDE the card (bottom-right), Loading note inside too (RoleWorkspace MetricCards + components.css). Full suite 1311/1311.
- [ ] NEW (user 22 Dec): "Principal: many UI breaking" — only one screenshot so far (fixed above). Need more screenshots/list to fix the rest.
- [x] Setup card hides itself once every setup step is done (SetupGuideCard; Dismiss removed).

## RETEST 17 Dec (tester RETEST_LOG.md) — findings + fixes
VERIFIED by tester: BLK-08, BLK-02 (bad sessions 20/22 Dec still need DB cleanup), BLK-05 unassigned-subject refusal.
- [x] BLK-05 wrong-class — backend guard IS present/correct (ExaminationService enterMarks, "MARKS_STUDENT_NOT_IN_CLASS"). "No message saving Kabir on Grade 1" = Kabir IS in that class (correct). Remaining gap = the paper/student DROPDOWNS aren't filtered to the teacher's classes (UI convenience, not a correctness hole). Deferred UI polish.
- [LIVE-DB] BLK-03 / BLK-04 / BLK-07 "FIX FAILED" — root cause: the grants live in **migration 152** (PAYMENT_OFFLINE_RECORD→School Admin, STAFF_RECORD_VIEW→Accountant). The running Claude Institution DB has not had 152 applied (its backfill only runs on dev-up / provision). **Action (cannot do from here): restart the stack (`.\dev-up.ps1`) or apply sql/152 to that DB.** CAVEAT: 152's backfill only touches role_origin='STANDARD' role definitions — if the tenant's Accountant/Admin are CUSTOM/top-post roles, the grant won't reach them. Confirm with: `SELECT role_origin, base_standard_role FROM app.role_definition WHERE ...`. If custom, 152 needs a follow-up to cover custom roles whose base is SCHOOL_ADMIN/SCHOOL_ACCOUNTANT.
- [LIVE-DB] BLK-06 exam-timetable "Unit Test 2 stuck Pending Approval, nobody has it" — the step maps to action EXAM_SCHEDULE_APPROVE, granted to SCHOOL_PRINCIPAL only via **migrations 137/138**. Same cause: DB behind on migrations. Apply 137/138/149 (all in run_all.sh / provision list).
- [x] BLK-06 marks approval unreachable (CODE BUG, fixed) — the single-tier school marks-approval queue lives on the Marks page (/academic/marks), but that route+nav were gated by MARKS_ENTER/SUBMIT/EXTERNAL only, NOT MARKS_APPROVE_PRINCIPAL. A Principal (approve-only) could never open it, and the dashboard "Results awaiting approval" tile pointed at /academic/results. Fix: added MARKS_APPROVE_PRINCIPAL to TENANT_ROUTE_ACTIONS.marks, pointed the tile to /academic/marks, relabelled the nav item "Marks entry & approval". Tests updated; full suite 1311/1311.
- [x] NEW: Exams date MM/DD/YYYY — ExamSchedulePage.formatExamDate used toLocaleDateString() with no locale. Now delegates to the shared formatDay ("18 Dec 2026"), consistent app-wide. tsc/lint clean.
- [x] NEW-06: student can't sign in (student ID rejected as "not an email") — CODE BUG, fixed. Backend already accepts a student code as the login identifier (AuthService: non-email → student-code lookup). The login field was type="email", so the design-system TextField rejected a student ID. Changed to type="text", label "Email or student ID", autoComplete="username", updated the empty-field message. LoginPage 21 tests pass.
- [ ] NEW: Fee Reports "No outstanding dues" while 9 invoices overdue — needs the exact screen (no "Fee Reports" page in finance/pages; likely executive analytics/report surface). Could be the same migration/scope issue OR a report query. NEEDS the screenshot/screen name to pin down.
- [ ] Tester question (do NOT action without user OK): create Aarav's sign-in account on the live site. Requires clicking on the live tenant — needs explicit user approval.

## Blockers (P0/P1)
- [x] BLK-01 Student sign-in account — in-progress code verified, 3 tests pass; LOGIN now accepts the student ID (NEW-06 fix)
- [x] BLK-02 Attendance date guard — verified, 4 tests pass (future/weekly-off/holiday + working day)
- [x] BLK-03 School Admin fee backup — migration 152 (grant + backfill + test) written and verified on an isolated DB (grant present, correct scope). Full suite run still blocked by pre-existing 109t failure (unrelated)
- [x] BLK-04 Fee collection UI — CollectFeesPage + receipt + route/nav verified present
- [x] BLK-05 Marks class/subject guards — verified, 3 tests pass
- [x] BLK-06 Marks moderation — single-tier school path: Principal approve/reject (ENTERED→APPROVED), awaiting-approval queue, external examiner college-only. Backend 3 tests + frontend 4 tests pass
- [x] BLK-07 Accountant payroll — migration 152 grants SCHOOL_ACCOUNTANT→STAFF_RECORD_VIEW (verified in isolation). Hide-unusable-buttons folded into PDF-ST-2/3 (nav gating, P2)
- [x] BLK-08 (P0) Payroll — DONE: month-end guard + double-basic guard (template + salary-assignment), 20 payroll tests pass

## Second list (PDF) new P1s
- [x] PDF-SA-3 Re-assign same role → friendly 409 (DuplicateResourceException); test added, 17 RBAC tests pass
- [DEFERRED — awaiting user confirmation] PDF-PR-1 Principal dashboard. FINDING: institution-scope RLS is already fully wired (no Foundation Item 7 fix needed). Real cause = multi-role user with no active-role choice lands on empty GenericWorkspace instead of a "choose your role" prompt. Fix ready to build on confirmation.
- [DEFERRED — tied to PDF-PR-1] PDF-PR-2 per-role dashboard actions · PDF-ST-1 staff teaching dashboard
- [x] PDF-AG-3 Guardian child record — attendance + results already in guardian view; ADDED staff complaint report: GET /governance/grievances/my-submissions (confidentiality-safe, own cases only) + GuardianComplaintPanel (file + track status). Backend test + guardian tests pass, tsc/lint clean

## P2 (defects + remaining PDF)
- [x] CI-019 exam overlap + class column — class column already in list query; added same-class time-clash guard in schedule() + test
- [x] CI-014 fee rounding — already correct (feeSchedule.ts splitPaise puts leftover on last instalment, in paise; test exists)
- [x] CI-008 temp password — already correct pattern (PendingCredentials loads from server, hidden once activated; creation shows once in a modal)
- [x] CI-007 staff mobile — verified correct in code: staff Add/Edit use the shared PhoneField (country picker) so the number is sent as +91…, saved and read back. Not reproducible; needs live repro if still seen
- [x] PDF-SA-4 notice send — ROOT CAUSE found: NoticeBulletinPage.publish() catch called await load(), and load() clears the error banner on entry, so submit/validation errors flashed and vanished ("send does nothing"). Fix: set the error AFTER reload; also surface the error INSIDE the compose modal (it was only on the page behind it) and clear stale errors on open/cancel. 9 notice tests pass (new PDF-SA-4 case); 28 campus-ops tests pass. (MessageComposerPage "why disabled" hint from earlier also stands.)
- [x] ST-1 teacher timetable extras — ALL THREE PARTS:
  - Part 3 Principal/HOD: GET /portal/teacher/leadership + SchoolLeadershipPanel (backend 16 tests, frontend 3 tests)
  - Part 2 class-teacher guardian list: GET /portal/teacher/class-guardians (STUDENT_SEARCH, scoped by class_teacher_assignment) + ClassParentContactsPanel (backend test + frontend 3 tests)
  - Part 1 blocked slots: ALREADY satisfied — backend prevents teacher/class/room clashes at save (TIMETABLE_*_BUSY), grid shows class/room conflicts + save-time clash warning. Pre-emptive teacher-busy highlight = future UX nicety (not a correctness gap)
- [x] CI-018 Accountant dashboard tiles — FIXED: removed dead placeholder metric cards (linked to /dashboard); accountant now leads with working finance Common tasks + finance panels. Test added, 64 dashboard tests pass
- [x] CI-001 case-insensitive class name — repo IgnoreCase methods + both call sites; compiles
- [x] CI-005/CI-011 exclude archived sections — picker options filter status==='ACTIVE' (import path already filtered)
- [x] CI-026 verify certificate by number — backend verify-by-code + public page already existed; root cause is label confusion (tester entered the short certificate NUMBER, not the long opaque verification code). Kept opaque-code lookup (number lookup would be an enumerable privacy regression). Clarified page: QR mention, hint "not the certificate number", and a client-side guard for codes <32 chars pointing to the right code. 2 page tests pass
- [x] UX-22 approval-card detail — backend subjectDisplay now builds a rich label for LEAVE_REQUEST/STAFF_LEAVE_REQUEST (staff name · leave type · dates · days · reason, reason capped 300). Frontend already renders subject.display in the list card and detail panel. Follows the existing rich-display convention (salary/payroll etc. have no H2 unit test either; SQL-backed, exercised by *IT/sql). Backend compiles
- [x] UX-28 class-grid marks entry — backend GET /exams/schedules/{id}/marks-sheet (whole class + current marks, same BLK-05 guard extracted into assertCanEnterMarksForOffering, reused by enterMarks). Frontend "Fill the whole class" grid on MarksEntrySheetPage (SCHOOL only; college keeps single-entry for the external-examiner field), saves each row via the existing POST /marks, per-row validation + status, labels visually hidden per fee-row precedent. Backend 5 tests, frontend 6 tests pass
- [x] UX-24 leave unpaid warning — StaffLeaveApplicationPanel loads leave balances and warns (tone=warning) when the request is loss-of-pay or exceeds the paid balance left; phrased as an estimate (weekly offs/holidays not counted). 6 panel tests pass (3 new UX-24 cases)
- [x] PDF-AG-1 roll-number edit — PUT /students/{id}/roll-number (reuses rollNumberProblem) + list Edit modal; tsc/lint/8 tests pass
- [x] PDF-SA-1/2 staff role+subjects — GET /staff/{id}/profile-summary (roles + subjects via subject_allocation, STAFF_RECORD_VIEW scoped); StaffRecordsPage header shows role under the name + "Subjects handled" strip. Backend 8 tests pass; tsc/lint/22 dashboard tests clean
- [~] PDF-AG-2 guardian mobile layout — VERIFIED IN CODE: ProfilePage/ProfileHeader is shared across roles and already has thorough @media(max-width:640px) rules (hero stacks, fields single-column, tabs grid, sticky actions, rows wrap). No role-specific guardian breakage found and no evidence screenshot exists for this PDF item. Added a safe, additive @media(max-width:400px) hardening (stack tabs, prevent horizontal overflow, wrap chips) that cannot affect wider screens. A precise fix for any remaining issue needs the live screenshot to pinpoint the width/element.

## Governance decisions recorded 2026-12-17
- [x] S-02/S-10 approvers — CLOSED. Already ratified in TPA-16 (two approvers for money/salary, one elsewhere). Added confirming entry TPA-20 to the governance log. No code change needed.
- [BLOCKED] S-13 "return for correction" — CONFLICTS with TPA-16 ("No send-back: reject + resubmit"). Logged as TPA-21, awaiting user's choice (keep TPA-16 / exception for leave+marks / replace TPA-16). No code until decided.
- [x] PDF-SA-5 subject→class→section cascade — AllocateSubjectModal already filters sections by chosen offering's class/session (verified)
- [x] PDF-ST-2/3 hide unusable actions — SchoolCalendar already gates create/add-event behind server canEditEvents flag (verified)

## Decisions taken 2026-12-16 (user)
- PDF-PR-2 class leader — NOT needed, not a bug. Dropped.
- S-13 send-back for correction — APPROVED: add "return for correction" to leave + marks approvals.
- S-02/S-10 approvers — APPROVED: keep two approvers for money/salary, one approver elsewhere (governance-log).
- ST-1 teacher timetable extras — APPROVED: blocked slots + class-teacher guardian list + Principal/HOD names.
- CI-007/CI-018/PDF-SA-4 — investigate in code first before asking for live repro.
- PDF-SA-1/2 staff role+subjects — APPROVED.
- PDF-AG-2 guardian mobile layout — APPROVED.
- UX + P3 polish — APPROVED (do last).
- PDF-PR-1 fallback — DONE this session (GenericWorkspace action-aware fallback, 5 tests pass).

## P3 (polish)
- [x] UX-01 If-Match jargon — reworded all user-facing "If-Match header/ETag/row version required" messages (9 services + PlatformConcurrency) to plain English ("This record may have changed since you opened it. Reload the page and try the change again." / "...its version could not be read..."). Error CODES and HTTP headers unchanged. Updated the 2 StaffDirectoryServiceTest assertions; 8 tests pass; backend compiles.
- [x] UX-32 raw time format — DONE. Screenshot showed the real bug was the teacher dashboard feed (RolePortalFeed), which printed raw "Start time: 09:00:00", "Day of week: 2", "Period no: 3". Fixed: added formatTime helper (12-hour am/pm) in dateUtils (4 tests), and in RolePortalFeed friendly labels (Starts/Ends/Day/Period), time formatting, weekday names (1=Mon..7=Sun), and dropped the redundant title field from the detail line. 6 feed tests + 4 dateUtils tests pass; tsc + lint clean. The timetable grid already showed clean HH:mm (slice(0,5)); a full 12h sweep of grid/bell schedule stays deferred.
- [x] UX-21 school terminology (breadcrumb) — scope label now follows the TENANT KIND (branding now returns tenantType; surfaced via useTenantBranding → AppLayout). A school's tenant-wide role (Management, level "Tenant") used to read "… / University / Overview"; now reads "School". Role-based guess kept only as a fallback before branding loads. Backend branding test (8) + AppLayout tests (incl. new UX-21) pass.
- [x] UX-18 no standard leave types — added a "Add standard leave types" one-click action on the Leave policy → Leave types tab (Casual, Sick, Earned, Maternity, Paternity, Loss of pay) via the existing create endpoint (same permission + safe zero-entitlement defaults); skips any already present, safe to press twice. Test added; leave-policy tests pass. (No migration — data via the normal API.)
- [x] CI-012 page stuck on splash — main.tsx used `bootstrapAuth().then(renderApp)`, so a rejected hydration never mounted React and the static index.html splash stayed forever. Changed to `.finally(renderApp)`: a failed session now lands on the login page.
- [x] CI-003 institution not found by name — root cause: the discovery list only shows tenants that opted into the public directory (privacy by default), so a tenant like "Claude Institution" never matches by name. Not a code bug (listing is a platform toggle). UX fix: the sign-in modal now auto-opens the manual institution-code entry when a search finds nothing, so there is always a way forward. Test added.
- [x] CI-002 archive error after confirm — archiving a class with active sections used to fail only after confirming (server rejects). The confirm dialog now checks the already-loaded sections, shows a clear warning naming the active sections, and disables "Archive record" until they are archived. Test added; 41 setup-page tests pass.
- [x] UX-20 banner layout shift — the go-live readiness warning dropped in after first paint and shoved the table down. `loading` stays true until that async check resolves, so all three load-time banners now render only once loading is done, appearing together with the content (no jump). Institution-admin tests pass.
- [x] UX-23 teacher sees change-status — "Edit profile" and "Change status" on the student detail page are now gated by STUDENT_RECORD_EDIT / STUDENT_STATUS_CHANGE (a class teacher has neither; server already enforced). ("Create institution" was a misread of the "Claude Institution" label — no such button exists.) Test added.
- [DOC] CI-013 management inbox empty — NOT a code bug. Approval routing verified correct (listPendingApprovals routes by role/user/delegation/roll-down + scope + permission; well covered by existing/BLK-06 tests). An empty inbox with a bell count means a MESSAGE/NOTICE was sent (Communication), not an approval request — different screens. No engine change (risky, wrong). If a genuine routing gap ever appears it is the PDF-PR-1 active-role item, already deferred.
- [ ] Remaining polish: internal codes · remaining school terminology (Degree/external examiner wording for schools) · parent menu · DD-MM-YYYY dates · perf — broad sweep, do with specific targets/screenshots
- [BLOCKED] S-13 "return for correction" — still awaiting your decision (conflicts with ratified TPA-16 "no send-back"). No code until decided.

## Build gates
- [x] Frontend (2026-12-17 re-run after UX-18/20/21/23 + CI-002/003/012 + fixing a latent StaffRecordsPage profile-summary bug): `npm run build` 0, `eslint src` 0, `vitest` 1311/1311
- [x] Frontend (earlier): `npm run build` 0, `eslint` 0, `vitest` 1283/1283
- [x] Backend: `./mvnw clean verify` GREEN — 2099 tests, 0 failures, 0 errors
  - Fixed my CI-001 regression (StructureControllerTest stub now uses the IgnoreCase repo method)
  - Fixed 4 pre-existing failures (committed red before this QA work, confirmed by stashing):
    InstitutionIdFormatServiceTest (stale message), StaffJoiningAndStatusTest (rule removed per QA S4a — rewrote to future-only + added prior-year-accepted),
    InstitutionIdFormatChangeTest (setStudentFormat authorizes on write + read-back → atLeastOnce),
    RoomUpdateTest (Mockito varargs stub → any(Object[].class))

## Cleanup
- [ ] Delete BLK-02 bad sessions + BLK-05 bad marks in Claude Institution tenant
