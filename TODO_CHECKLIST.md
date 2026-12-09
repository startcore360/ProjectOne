# TODO checklist

Every request goes here first. An item is removed only when it is finished **and checked** (tests plus a look in the browser where the item is visible). Nothing is committed or pushed.

## Platform: detail pages like the school admin (same layout as staff and student pages)
- [ ] Invoices: confirm in browser the rebuilt page (stacked panels, empty fields hidden, first admin shown, buttons in the Amount panel)
- [ ] Support tickets: confirm in browser (page built, tests pass, not seen)
- [ ] Support access: row opens a detail page
- [ ] Plans: row opens a detail page
- [ ] Releases, integration types, role templates, platform roles: row opens a detail page
- [ ] Audit log, data protection requests, backup status, security policy, reports, landing CMS: row opens a detail page
- [ ] Institution page: refresh and confirm First admin (name, email, mobile) now shows the owner admin, plus branding (logo top right), modules, plan, usage
- [ ] Check that creating an institution saves the first admin name, email and mobile (database shows they are saved for existing ones)
- [ ] Platform user page: check in browser (credentials block, unlock, reset, change role, deactivate, reset two-step login)
- [ ] Institution page: check in browser the new Edit buttons on Address and region (time zone, region, domain) and Limits (users, storage, SMS, API). Web address and sign-in realm stay fixed
- [ ] Edit options on other platform detail pages (invoice amounts, tickets, plans) as each page is built

## Temporary passwords (visible until the person signs in and sets their own)
- [ ] Check in browser: school student / staff / user pages show the password with Copy and Share
- [ ] Check in browser: platform user and institution first admin show the password with Copy and Share
- [ ] Parent accounts: card on the parent record (not built)
- [ ] Old temporary passwords made before this feature cannot be shown. Tell users to reset once

## Fees: simple setup (built 2026-12-08, tests pass, not seen in browser)
- [ ] Check in browser: "Set up fees" form (fee item ticks, one table for all classes, "Same fees for all classes", number of instalments + first date + how often, "Save and send for approval")
- [ ] Check in browser: class fees list (plain status words, "Create invoices for N students", "Create invoices for all approved")
- [ ] Check on a narrow screen and in dark theme: the fee table scrolls sideways with the class name fixed

## Notices: School Admin sends to Principal (built 2026-12-08, migration 147 applied to dev DB, tests pass, not seen in browser)
- [ ] Restart backend, sign out and in as School Admin: "New notice" shows, only button is "Send to Principal for approval"
- [ ] Sign in as Principal: the notice is under "Waiting for approval" and "Approve and publish" works
- [ ] Decide: should an urgent alert from School Admin skip the Principal? (today it also waits for approval)

## Roles and permissions
- [ ] Check in browser: standard role edit (tick and untick, Reset to default, own role locked)
- [ ] Check in browser: Roles card and Sign-in account card at the bottom of staff, student and user pages

## School admin screens (earlier batches)
- [ ] Replace typed IDs with dropdowns: marks entry, assignments, report card, medical exemption, transport fee code, timetable allocation, fee account reference
- [ ] Auto-make short codes: salary component, leave type, subject, department
- [ ] Batch 2 left: institutions list, classes and structure, class teachers, mentors, student login, term lock, delegations (window.prompt), academic governance, year-end
- [ ] Batches 3 to 7 from the consistency task
- [ ] Account popups and guardian panel inline styles from batch 1
- [ ] Menu links for pages that have no menu entry
- [ ] Setup guide uses tick and circle symbols (design system says avoid)
- [ ] Student remarks and activities (needs a design)

## Open problems
- [ ] StepInHistoryPanel test fails (file is not mine, not in git)
- [ ] Full backend `mvnw verify` had failures in ApprovalDelegationControllerTest and ApprovalDepartmentScopeTest, never investigated
- [ ] CertificateService.request does not check the student is the caller or their child
- [ ] Visual check of every changed page at 1440, 1366, 1024, 768 and 390 wide, light and dark

## Menu and search (agreed 4 Dec)
- [ ] Check in browser, desktop and phone: simplified top bar (search left, icons right; phone shows the page name and a search icon that opens full width)
- [ ] Check in browser: pin pages with the star in the menu (nothing pinned by default, saved per browser)
- [ ] Check in browser: search finds pages and actions (for example add student, reset password) and shows only what the role can open
- [ ] Check in browser: regrouped menu (Classes & teaching, Exams & results, Money, Documents, Communication, Campus, Setup, Governance, Reports & help). Approvals is now at the top
- [ ] Dark and light theme check of the search dropdown and pin star
- [ ] Search people and records by name (not built, only if wanted)

## Tabs, headers and phone (4 Dec)
- [ ] Check in browser, phone and laptop: tab bar fade + "+N" arrow does not touch the last visible tab; click scrolls; left arrow shows after scrolling
- [ ] Check in browser: Staff header has Add staff member, Export and More (Add from a file, Add management user, People readiness)
- [ ] Same one-main-button plus menus pattern on other pages with 4+ header buttons (find them)
- [ ] Check in browser, phone: top bar shows the area (School admin) not the page name; smaller page title; compact action button

## Standalone school: hierarchy, approvals, notifications (plan approved 2026-12-05)
Plan file: C:\Users\manoj.gowda\.claude\plans\pasted-content-id-3e45-unders-valiant-neumann-of-528ac6b9-cfa3-47d8-94dc-9aa885bff902.md
- [x] Phase 0: StandaloneSchoolPolicy gate + decision log entry + baseline tests green
- [x] Phase 1: database (guard, grants, Office/Admin Manager role, fallback overrides)
- [x] Phase 2 (done): payroll, salary, bank, fee structure, concession, promotion, bulk attendance, attendance fix, guardian, certificate, community posts/events, exam timetable (migration 139). LEFT: scholarship list (blocked by open decision OD-30), notices (own status flow, School Admin loses direct publish only through the database trigger)
- [x] Phase 3 (done): notifications to approvers and requester, My requests list, cancel a request, readable labels in the inbox. LEFT: BLOCKED status (today the request is refused with a clear message)
- [x] Phase 4 (done): bell shows waiting-approval row, My requests tab and cancel in the inbox, ApprovalInboxPage tests. LEFT: BLOCKED badge
- [x] Management and Governing Body Approver can see their screens (migration 138; sign out and in again)
- [ ] Phase 5: build receipt cancel, late fine cancel, fee month unlock, school result withdrawal (own brief first)
- [ ] Check in browser: each flow end to end on a standalone school tenant

## Easy school setup (plan: guided setup, bulk entry, simple bell schedule, grid, copy last year, timetable fix)
- [ ] Stage 1 Setup guide (/admin/setup/guide): built, tests pass; check in browser (after dev-restart), light and dark, phone width
- [ ] Stage 2 Simple bell schedule (5 questions, live preview, edit one period)
- [ ] Stage 3 Bulk classes and sections (single add/edit stays)
- [ ] Stage 4 Subjects and teachers grid; subject edit and archive
- [ ] Stage 5 Copy last year
- [ ] Stage 6 Timetable: plain pre-check, instant red clashes, undo move

## Timetable "Extra rules" screen (approved 2026-12-08)
- [x] Teacher change and fixed period open in a side drawer (Cancel / Esc / X closes); blocked periods removable
- [x] Start/end dates limited to the chosen school year; error names the year's dates
- [x] Even spacing between the panels and a tidy step bar
- [x] Result is one card: "160 of 180 placed" + short grouped fix list with buttons; long lists removed; swap folded
- [x] Fixed: draft save (report as JSON, period times as time) and real class names in warnings
- [ ] Check in the browser (light + dark, laptop height) after `.\dev-restart.ps1`

## Timetable production fix (approved 2026-12-08, TPA-19)
- [x] Clear clash messages for class, teacher and room; swap or choose another time on the grid
- [x] Result fix list: teachers over 30 periods, classes needing more periods than the week, periods a week not set, "Check:" warnings; every failure has a fix button or Try again
- [x] Publish a made timetable only as a whole; "Make it again" replaces the old draft
- [x] Edit after publishing: edit copy + "Changes start from" day; old periods end the day before
- [x] Grid shows today's timetable by default (no old + new period side by side)
- [x] "Problems to fix" box on the grid: class/teacher/room clashes, a period published on its own, unplaced periods; buttons Show, Remove (asks first), Put back into the draft, Go to Make timetable
- [x] Clash reason written on the card itself; made periods show a "Made" badge instead of Publish
- [x] Add a period: start date inside the school year; plain message if not
- [x] Dashboard "Set up your school" lists every step again (all 17), with "Show only the next step" to fold it
- [x] Timetable redesign (approved 2026-12-08, "Full 3-step redesign"): 1 Subjects per week (+ Rules drawer), 2 Make, 3 Check and publish; one class at a time (class tabs); "Change" opens a side panel (no Move box on every card); "+" in every cell; Publish / Published / Change timetable bar on the grid
- [ ] Check the 3-step timetable in the browser (light + dark, laptop height, phone) after `.\dev-restart.ps1`
- [ ] Your data, needs your OK: remove the Wednesday period 1 double lesson in UKG A and the one Hindi period published on its own
- [ ] Your data: set periods a week for LKG; remove duplicate teachers (e.g. UKG A Maths has three); Rahul Verma and Sanjay Patil have 40 periods (limit 30)
- [ ] Check in the browser after `.\dev-restart.ps1`: make, publish, edit from a date, move a period onto a busy class/teacher

## Principal "no permission" fixes (approved 2026-12-06, TPA-18)
- [x] Read-only lists (academic years, weekly offs, local events) open to timetable viewers; student search uses own institution
- [ ] Walk the Principal menu in a browser after `.\dev-restart.ps1` and report any page still saying no permission

## Notifications everywhere + desktop alerts (approved 2026-12-05, option 1 "everything")
- [x] Root cause found: the database table only knew the trigger code WELCOME, so every notification was refused and swallowed (migration 142 registers all codes; priority "HIGH" is now sent as NORMAL)
- [x] One background job (EventNotificationJob, every minute, all tenant types, no double sends): approvals waiting and decided, notices, results, fees due and overdue, payments, grievances (no details), new accounts, admission applications
- [x] Desktop alerts: button in the bell asks permission, on/off switch, alert opens the right screen (only when the tab is in the background)
- [ ] Restart the backend (.\dev-restart.ps1) and check in the browser: notices, fee overdue, grievance, approval each reach the right person and a desktop alert shows
- [x] Grievances: Management and Governing Body Approver can handle them in a standalone school (migration 143, decision TPA-17); check in browser with a Management login
- [ ] Later: real push when the app is closed (needs a background worker and push key), email and SMS

## Classes, sections and subjects (school setup)
- [ ] Check in browser: "Classes and sections" tab (add class with N sections as A,B,C or 1,2,3; ↑ ↓ order; Edit class screen with sections; archive asks first)
- [ ] Check in browser: subjects and classes multi-select (chips inside field, type to search, Backspace removes, list shrinks, closes on outside click)
- [ ] Check in browser: subject list grouped by class, Edit per class (add/remove subjects, asks "Save these changes?"); removal refused once exams/teachers use it
- [ ] Check in browser: "More" menu closes on outside click (staff page)
- [ ] Old failing test: RazorpayCheckoutModal has no modal description (consistency test), not from this work

## Import templates with every field (staff, students, parents, anyone)
Decided 2026-12-07: salary and bank are NOT in the import (entered per staff page with approval); template is Excel .xlsx (text columns, dropdowns, instructions sheet); staff first, then students and parents.
- [ ] Staff: new fields in database (gender, blood group, address, etc.), .xlsx template, checks, import, add/edit form
- [ ] Students: same pattern
- [ ] Parents / family import: same pattern

## API request limit (built 2026-12-08, 9 unit tests pass, not checked live)
- [ ] Restart backend, then check live: a loop of requests gets 429 with `Retry-After`, a second user still gets through
- [ ] Decide real limits (OD-77) and the shared-school-IP problem (OPEN_ITEMS §6 item 18)
- [ ] Make `RateLimitService` use the real client IP (`ApiRateLimitFilter.clientIp`)
- [ ] Before go-live: Cloudflare rate-limit rule + Turnstile on login, nginx `limit_req`

## QA defects found 2026-12-08 (fixed in code, tests pass, NOT yet seen in browser)
- [ ] Restart the backend. Then as School Admin: Step in, then save attendance (was HTTP 403: dev start-up re-ran migration 66 and undid migration 120; start-up script now skips 66, dev DB repaired)
- [ ] Class teacher chosen in Setup now fills the section (sections list shows the teacher). Dev data back-filled (17 sections)
- [ ] Standalone School Admin: Create role works. Scope now offers "This school" only
- [ ] Student Edit profile: gender is a dropdown, address / state / PIN / country now save (form was sending snake_case names)
- [ ] User page: Reset password shows the password dialog, and the new password also shows in the Sign-in account card
- [ ] Staff CSV import now sets staff category (Teaching roles = Teaching, others = Non-teaching). Confirm this rule or add a category column to the sheet
- [ ] Add staff with a role: the confirmation no longer says "No role was assigned"
- [ ] Users page: More > "Add management or governance user" (Management, trustee, Vice Chancellor)
- [ ] Set up fees: calendar loads (was asking 24 months, server allows 400 days)
- [ ] Add a student with a guardian gives the guardian a sign-in (already built; the QA run did not fill the guardian box)
- [ ] Minor, not done: attendance "O" vs "L" copy, sticky footer over first row, "University-wide" copy on /admin/missing-roles, roles page subtitle, nested main on fees and notices, hidden Sign-in & roles tab, Teachers dropdown over Save, Export menu roles
- [ ] Failing backend tests not from this work (not checked against HEAD): StudentCreationIdFormatGuardTest, StudentEnrollmentServiceTest, ExportManifestDriftTest (temp_credential table missing from export list)

## QA bug report round 2 (2026-12-09; fixed in code and dev DB, tests pass, NOT yet seen in browser)
Run .\dev-restart.ps1 first (Reports needs the new edu_report login; backend has new code).
- [ ] QA-013 Merit list Approve works for School Admin (dev start-up was re-running migration 64 over 132; now skipped, DB repaired). A refusal now shows 403 with a sentence, not 503
- [ ] QA-022 Messages: recipient list loads; sending to a staff member who has not signed in yet works
- [ ] QA-023 Library: issue a book to a school teacher (was refused: only college Professor roles counted as staff)
- [ ] QA-024 Transport: allocate a staff member who has not signed in yet
- [ ] QA-025 Reports show numbers (edu_report password now created by provision script and passed by dev-up)
- [ ] QA-010 Exam "Send for approval": retest. The 401 was a sign-in token that had run out; the exam endpoint never returns 401
- [ ] QA-011 Admission cycles show real dates
- [ ] QA-015 Certificates: wrong code shows "No certificate has this code" in the Verify tab; Templates tab lists saved templates
- [ ] QA-016 ID cards: issued cards show without pressing Load records
- [ ] QA-021 Attendance: after reload, saved marks show again (day and half-day; not period)
- [ ] QA-014 Missing roles shows only standalone-school rules
- [ ] QA-017 Nested <main> removed on 13 pages; O vs L copy; Roles page subtitle
- [ ] QA-026 "EDU 360 System" gone from delegation list
- [ ] QA-012 no change: one school means the picker hides itself and picks it
- [x] DECIDED 2026-12-09: Library, Transport and Messages use the student record (built, see below)
- [ ] Not done (visual): sticky footer over first attendance row, hidden Sign-in & roles tab at 90%, Teachers dropdown over Save, Export menu ARIA roles
- [ ] QA-005 / QA-009 were already fixed earlier; the report still lists them as open

## Students by student record in Library, Transport, Messages (migration 148, built 2026-12-09; tests pass, NOT seen in browser)
Restart the backend first (.\dev-restart.ps1). Migration 148 is already applied to the dev DB.
- [ ] Library: issue a book to a student who has no sign-in account (picker lists students with class and code)
- [ ] Library: return it late; the fine goes to that student's fee account
- [ ] Library: reserve a book for a student without an account
- [ ] Transport: give a student without an account a seat; the driver manifest shows their name
- [ ] Transport: a second seat for the same student is refused with a clear sentence
- [ ] Messages: send to a student without an account who has email/mobile (SMS/email only); one with neither gets the "send a Parent group message" sentence
- [ ] Certificates: No-Dues for a student without an account no longer says "no linked library borrower account"
- [ ] A student who has a sign-in account still works (both ids stored)
- [ ] Also fixed: dev start-up re-ran migration 74 (old library dues view) and 66 had left the old attendance % view (ignored approved corrections); both repaired, 74 now skipped
- [ ] Test-bundle gaps found, not fixed: sql/run_all.sh stops at 109t (C18_109_COLLEGE_STUDENT_COMMUNITY_ACTIONS_MISSING); 107t had two wrong checks (fixed)
- [x] (fixed 2026-12-09, see below) Backend tests failing, not from this work: ImportRowErrorTest (new "This row has N problems" wording), StudentCreationIdFormatGuardTest, StudentEnrollmentServiceTest, ExportManifestDriftTest (temp_credential)

## QA report "Complete QA Report (1)" fixes (2026-12-09; tests pass, NOT seen in browser)
The tester was on an OLD build for Messages, Library, Transport and Delegation (the quoted messages no longer exist in the code). Restart (.\dev-restart.ps1) and retest.
Root causes found and fixed:
- [ ] QA-010 Exam "Send for approval": process EXAM_TIMETABLE was never registered (migration 149, same bug as payroll in 124). Retest: send a draft timetable with at least one paper.
- [ ] QA-033 Exam invigilator: the page sent a staff PROFILE id, the table needs the sign-in account. The server now resolves it; a teacher with no sign-in account gets a clear sentence. Retest: assign an invigilator.
- [ ] QA-025 Executive reports: dev-up crashed before creating the edu_report password (a matching line "DEV_EDU_REPORT_PASSWORD" fooled the check). Fixed; message no longer names edu_report. Retest: open Reports.
- [ ] QA-032 Attendance re-save: a submitted register cannot be changed (by design, needs a correction). The page now says so and Save is off; the server gives a clear sentence instead of "record already exists". Retest: reopen a saved class/date.
- [ ] QA-012 Scrutiny: the queue now loads by itself (button is "Refresh applications"). Same for merit lists (UX-12).
- [ ] QA-027 Duplicate subject name is refused (server and form). The stray MATH2 in the test school is still there; there is no archive action for subjects yet.
- [ ] QA-028 Blank admission date = today (kept inside the academic year); hint text now says so.
- [ ] QA-029 Admission number shows the student code when no separate one is stored.
- [ ] QA-030 Staff CSV may leave out department, qualification, experienceYears columns.
- [ ] QA-005 New staff get TEACHING or NON_TEACHING from their role when the category is blank. The 4 existing staff with "Not set" were NOT changed (set them by hand).
- [ ] QA-022/023/024/031 Messages/Library/Transport student lists: done by migration 148 (see above). Needs the restart.
- [ ] QA-026 Delegation: SYSTEM account excluded (already coded). If the list is empty the page now says colleagues appear after they activate their sign-in.
- [ ] QA-013 Merit approval: business decision still open. Code keeps Principal-only. Needs a Principal login to retest.
- [ ] UX fixed: UX-01 false "0 classes", UX-05 role name, UX-06 channels default to In-app only, UX-08 edu_report hidden, UX-09 step-in prompt is no longer red, UX-12/13 merit page, UX-16 add-book form clears.
- [ ] UX NOT done: UX-02 clipped import errors, UX-03 10 rows per page, UX-10 date formats, UX-11 exam paper validation wording, UX-14 fee approval title, UX-15 timetable Draft+Published banner, OBS-05/07/08/09.
- [x] Also fixed: ExportManifest now excludes temp_credential (temporary passwords must never be exported); 4 stale backend tests; RazorpayCheckoutModal missing description (design test).
- [ ] Still open: sql/run_all.sh stops at 109t (reduced test reference data); LandingPage test is flaky (passes alone).
