# EDU 360 — QA Fix Checklist

Source: `EDU360_MASTER_QA_Report.md` + Shalzzz School PDF. Plan approved 2026-12-15.
Branch: `manoj_feature` (continuing existing in-progress work; do not push).

## Blockers (P0/P1)
- [x] BLK-01 Student sign-in account — in-progress code verified, 3 tests pass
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
- [ ] Remaining polish: internal codes · school terminology (University/Degree/external examiner for schools) · parent menu · seed defaults · DD-MM-YYYY dates · perf — broad sweep, do with specific targets/screenshots

## Build gates
- [x] Frontend: `npm run build` 0, `eslint` 0, `vitest` 1283/1283
- [x] Backend: `./mvnw clean verify` GREEN — 2099 tests, 0 failures, 0 errors
  - Fixed my CI-001 regression (StructureControllerTest stub now uses the IgnoreCase repo method)
  - Fixed 4 pre-existing failures (committed red before this QA work, confirmed by stashing):
    InstitutionIdFormatServiceTest (stale message), StaffJoiningAndStatusTest (rule removed per QA S4a — rewrote to future-only + added prior-year-accepted),
    InstitutionIdFormatChangeTest (setStudentFormat authorizes on write + read-back → atLeastOnce),
    RoomUpdateTest (Mockito varargs stub → any(Object[].class))

## Cleanup
- [ ] Delete BLK-02 bad sessions + BLK-05 bad marks in Claude Institution tenant
