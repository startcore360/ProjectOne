# Test and fix handoff (written 2026-12-01)

Branch: `manoj_feature` (local). It contains everything from `sprint-3-development` plus the fixes below.
Nothing has been pushed. Do not push until the owner says so.

## 1. State of the code

| Area | Result |
|---|---|
| Backend compile (`clean`) | passes |
| Backend unit tests (`mvnw clean verify`) | 1,807 run, about 73 problems, application context loads |
| Frontend type-check, lint (0 errors), build | pass |
| Frontend tests (`vitest`) | 861 run, 44 failures in 25 files |
| SQL migrations 75 to 114 on the real dev database | all apply (`provision-edu-app.ps1`) |
| Backend start against the migrated database | starts in about 25 seconds, `/health/up` returns 200 |
| SQL test files (`*t_*.sql`), `*IT` tests, lifecycle tests, browser checks | NOT RUN YET |

## 2. How to run things (Windows)

- Node is installed under fnm and is not on the default PATH. Before any npm command:
  `$env:PATH = "$env:APPDATA\fnm\node-versions\v22.23.5\installation;$env:PATH"`
- Backend: `cd api; .\mvnw.cmd clean verify`. Always use `clean`. Incremental builds hide errors.
  Do not run it from a shell whose current folder is inside `api\target`.
- Frontend: `cd app; npm run lint; npx tsc -b; npm run build; npx vitest run`
- Stack: `.\dev-up.ps1` (restart: `.\dev-restart.ps1`). Logs in `logs\backend.log`, `logs\frontend.log`.
  If `npm ci` fails with a permission error, run `.\dev-down.ps1` first (a running dev server locks files).
- Database provisioning on its own: run `docker\postgres\provision-edu-app.ps1` as a child process
  (`cmd /c "powershell -NoProfile -ExecutionPolicy Bypass -File ..."`), otherwise PowerShell turns
  harmless database notices into errors. It now records applied migrations (76 and up) in
  `public.edu360_applied_sql`, so it can be re-run safely.
- Browser addresses: `http://abc.edu360.localhost:5273`, `http://xyz.edu360.localhost:5273`,
  `http://platform.edu360.localhost:5273`.
- SQL tests: `sql/run_all.sh` needs bash and a PostgreSQL 15+ server. It is badly out of step (parallel
  agents each edited different spots). Safer: apply all migrations to a throwaway database, then run
  each `*t_*.sql` file on its own and read the result.

## 3. What to test, in this order

### A. The platform-owner-to-school journey (most important)
The C11 tests are `api/src/test/java/com/edu360/api/lifecycle/SchoolLifecycleIT` and `CollegeLifecycleIT`
(24 steps each, evidence is written to `docs/lifecycle-evidence/`). Run one at a time with
`.\mvnw.cmd "-Dtest=SchoolLifecycleIT" test` after the stack is up.
**Blocker:** they need a platform Product Owner login, and the owner account requires a 6-digit
authenticator code, which the test cannot supply (it sends a password straight to Keycloak). The database
requires every platform user to have the authenticator step, so a no-authenticator account is not
possible. A decision is needed from the owner:
  - give the test its own platform owner that enrols its own authenticator (the old
    `api-check@edu360-platform.local` pattern) and teach `LifecycleApiScenario.token()` to add a `totp`
    parameter computed from a stored secret, or
  - run the same 24 steps by hand through the browser using `docs/LIFECYCLE_ACCEPTANCE_CHECKLIST.md`.
Whatever is done, any test-only account must be removed before production.

### B. Failing unit tests (fix the code or the test, decide per case)
Backend, by class (F = failure, E = error):
academic.AcademicYearRolloverServiceTest (E), identity.StudentCreationServiceTest (E),
imports.StaffImportRoleHierarchyTest (E), imports.UserBulkUploadServiceStudentImportTest (E),
imports.UserBulkUploadServiceStudentFamilyImportTest (F+10E), imports.UserBulkImportRowServiceTest,
imports.UserBulkUploadFileScanTest, imports.UserBulkUploadControllerTest,
institution.InstitutionSetupActionTest (E), payroll.PayrollSensitiveAccessAuditTest (E),
payroll.PayrollSensitiveAccessServiceTest (E), payroll.StaffPayoutBankAccountServiceTest (E),
payroll.StaffPayoutBankApprovalOutcomeHandlerTest, certificate.CertificateRequestAdapterTest (E),
documents.StudentDocumentServiceTest (E, mostly unnecessary stubbing),
academic.PromotionPreviewServiceSavedPreviewTest, academic.PromotionStudentTransactionServiceTest,
approval.GuardianLinkControllerTest, attendance.StaffAttendanceEndOfDayJobTest,
attendance.staffcheckin.StaffCheckInServiceTest, engagement.EngagementControllerTest,
finance.FeeAssignmentServiceExtraChargeTest, finance.FeeAssignmentServiceReversalTest,
governance.GrievanceEscalationTest, governance.service.GrievanceEscalationJobTest,
platformops.TenantProvisioningRetryTest, platformops.dataprotection.ExportManifestDriftTest,
selfservice.DashboardSummaryControllerTest, selfservice.OwnerSummaryServiceMetricCalculationTest,
selfservice.OwnerSummaryServiceTest, selfservice.StaffLeaveTypeLifecycleTest,
campusops (was t10).CommunicationGroupTargetingTest, GroupDispatchOptOutTest,
LibraryFineWaiverApprovalOutcomeHandlerTest, community.CommunityServiceTest,
community.CommunityAudienceResolverTest, community.CommunityApprovalOutcomeHandlerTest,
rbac.ReferenceCodeArchitectureTest (re-check after the role code fix).
Most are tests written against code that changed afterwards (wording, constructor arguments, mock set-up).
Check each one: if the code is right and the test is stale, update the test. If the test describes a rule
that matters (money, permissions, privacy) and the code does not meet it, fix the code.

Frontend (vitest) files with failures: landing/LandingPage, academic/TimetableGenerationPanel,
TimetableGenerationReview, TimetableGridView(was fixed in part), AttendanceRegisterPage,
community/CommunityPage, dashboard/EngagementPanels, RoleWorkspace, SetupGuideCard, StudentDashboard,
finance/FeeStructureManagementPage, institution-admin/InstitutionSetupPages, StaffLeaveCalendarPage,
StaffLeavePolicyPage, governance/GrievanceCaseManagementPage, payroll/MyPayslipsPage, PayrollPage,
self-service/SelfServicePage, StaffLeaveApplicationPanel, staff/StaffAttendancePages,
campus-operations (was t10)/LibraryCatalogPage, MessageComposerPage, C16ScreenCopyAndStateContract,
platform/StepInModal, user-management/GuardianChildSwitcher, StudentFamilyImportModal.
Mostly "found multiple elements", changed labels and changed wording.

### C. Risk checks to run by hand or with an IT (these matter more than the counts)
1. Tenant isolation: a user of tenant A must get nothing from tenant B on every new endpoint (RLS).
   Run the existing `*IT` classes against the live stack (`-Dtest=...IT`), especially tenant routing.
2. Parents: a parent of Class 5-A cannot reach another child, another class's notices, posts or events,
   even by calling the API with another student ID. Same for community posts and photos without consent.
3. Money: a library fine posts once to the fee account and a repeat posts nothing; an approved waiver
   should reverse it (check: a gap was noted). Payroll maths (half-day, loss of pay, mid-month joiner),
   and a locked month refuses changes. Payslips and bank accounts are visible only to their owner;
   platform staff see nothing; every view lands in the audit table.
4. Self-approval: nobody approves their own fee, payroll, post, event, correction or bank change.
5. Migrations: apply the whole bundle to a copy of real data; run 65 then 80 on a database that already
   has 65; run each rollback (`NNr_*.sql`) then re-apply. Compare with the `RBCHECK` lines in `run_all.sh`.
6. Scheduled jobs (attendance end of day, leave accrual, grievance escalation, badge job, event reminders):
   run twice, change nothing the second time; use the institution time zone, not the server's.
   They need an active `SYSTEM` user in each tenant. Check tenant creation provisions it.

### D. Browser check, per role (light and dark theme, phone width, short laptop height)
Owner/Admin, Principal, Teacher, Student, Parent, Accountant, Platform owner. For each: sign in, read the
first screen with no scrolling, open every menu item, look at loading, empty, error and denied states, and
check wording is plain (no IDs or internal codes on screen) and uses Class/Section for school and
Program/Semester for college. Known areas to look at closely: the menu groups (one duplicate "People" group
was fixed), the setup guide, dashboards, timetable wizard, payroll pages, community feed, ID cards.

## 4. Things fixed already (do not redo)
Six startup blockers (missing email sender bean, two competing working-day adapters, unregistered payroll
calculator, duplicate payslip and salary-assignment controllers); corrupted migrations 95, 105, 109, 110
and lost `$$` markers in 109, 84t, 85r; migration number clashes (local check-in files renumbered to
112/113, C14's second 102 became 114); ID card PDF colours; Indian rupee grouping; legacy rooms without a
name; duplicate "People" menu group; four frontend screens with syntax errors; Keycloak sign-in redirect
ports (5273 added); parent streaks panel was never shown.

## 5. Decisions still open for the owner
- End-of-day attendance: what status at exactly the late cutoff (the test says present, the code says late).
- Platform-owner login for the automated lifecycle tests (see A).
- Payroll approval by the owner post: keep "nobody approves their own payroll" (recommended).
- Per-college figures for a university owner need the institution-scope foundation work (not built).
- Student leave (C20) is not built. C12 (hardening) is partial: bank account number encryption, scanner
  choice, backups and hosting decisions are open.
- Missing action codes mapped to the closest existing ones (waiver approval, notices for parents and
  students, attendance rules) need governance.
