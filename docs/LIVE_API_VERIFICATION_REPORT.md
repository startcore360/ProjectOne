# Live API verification report (run of 2026-12-01)

- Date: 2026-12-01
- Branch: `manoj_feature`
- Tunnel: `https://wisdom-toolkit-toolbar-democracy.trycloudflare.com`
- College tenant: `qa-college-1201` (ID `9e290691-ec21-4254-b737-54aa25f4decc`), ACTIVE (activation returned 200).
- School tenant: `qa-school-1201` (ID `e085442a-085a-4326-af62-6204a5801898`). Not active. Owned by the school tester.
- Old tenant `agy-postman-check1` was not used by this run. Hard-coded tenant ID `97392262-...` in the collection was replaced with `{{tenantId}}` (4 places).
- Collection: `docs/EDU360_Master_Collection.postman_collection.json`.
- Coverage inventory: `scratch/run_2026-12-01/endpoint_coverage.csv`.
- Raw run output: `scratch/newman_report_2026-12-01.json` (college).

## 1. Summary

School results merged from `scratch/run_2026-12-01/school/newman_report_school.json` (38 requests in that file when this report was built; the school tester may still be running, so school counts can grow).

| Bucket | College | School | Total | Share of executed |
|---|---:|---:|---:|---:|
| REAL PASS | 133 | 22 | 155 | 17.5% |
| CORRECT REFUSAL | 86 | 9 | 95 | 10.7% |
| TEST MISTAKE | 329 | 2 | 331 | 37.3% |
| REAL FAILURE | 281 | 5 | 286 | 32.2% |
| BLOCKED BY BUG | 20 | 0 | 20 | 2.3% |
| BLOCKED: needs login | 0 | 0 | 0 | 0% |
| **Total executed** | **849** | **38** | **887** | 100% |

Checks: buckets add to 887, equal to the executed total (887). School-only requests skipped on the college run: 49 (not counted above).
"BLOCKED BY BUG" = needed data could not be created because of a bug (F2/F3/F4). It is not a pass and not a test mistake.
F4 is a REAL FAILURE, confirmed by the owner: the top post (college admin) must be able to add staff, set ID formats and create teachers. To fix.

## 2. Coverage of every endpoint in the code

| Item | Count |
|---|---:|
| Mapping annotations in `api/src/main/java` (Get/Post/Put/Patch/Delete) | 749 |
| Unique method + path endpoints (after treating `/v1` as `/api`, `{id}` as `{}`) | 819 |
| In the collection before this run | 586 |
| Probe added in this run (auth probe, no login) | 233 |
| In the collection but not found in code (stale) | 11 |
| Endpoints whose only college check is the auth probe (401 with no login, no body) | 233 |
| Endpoints with at least one request that got a body-level verdict (2xx, refusal, test mistake, bug) | 579 |

Endpoints with a verdict from the college run (tested): 812 of 819.

| Last verdict (per endpoint, worst result wins) | Endpoints |
|---|---:|
| TEST MISTAKE | 314 |
| REAL FAILURE | 278 |
| REAL PASS | 118 |
| CORRECT REFUSAL | 82 |
| BLOCKED BY BUG | 20 |
| SCHOOL - see school results | 7 |

### Endpoints not tested, with the reason

- 7: SCHOOL - see school results (school-only; school tester runs it)

Full list with method, path, controller file, original/probe flags and last bucket: `scratch/run_2026-12-01/endpoint_coverage.csv`.

Probe rule: a probe is a call with no login. It should get 401. It checks that the endpoint exists and refuses anonymous calls. It does NOT test the body or the role rules. Those endpoints still need real data and bodies (not written in this run).

## 3. College tenant set-up

1. Institution, department, academic session (AY2026-27, PLANNED), program BSCS, program year 1, semester 1, subject CS101, course offering, section: created with the college admin.
2. The academic session could not be set ACTIVE (422 UNIVERSITY_EVENT_REQUIRES_TENANT_SESSION). A tenant-wide ACTIVE session was created, and a section on it.
3. Manager user (MANAGEMENT) created. Governing-body user created (GOVERNING_BODY_APPROVER) and set as Principal leave approver (200).
4. Go-live readiness: ready = true. Activation with the current version: 200, state ACTIVE.
5. Not created: staff, teacher, student, guardian, parent. Blocked by F2, F3 and F4.

## 4. Results per folder

| Tenant | Folder | Executed | REAL PASS | CORRECT REFUSAL | TEST MISTAKE | REAL FAILURE | BLOCKED BY BUG | BLOCKED: needs login |
|---|---|---:|---:|---:|---:|---:|---:|---:|
| college | GradingScheme | 3 | 1 | 1 | 1 | 0 | 0 | 0 |
| college | ProgramRule | 4 | 0 | 2 | 2 | 0 | 0 | 0 |
| college | Promotion | 5 | 0 | 0 | 4 | 0 | 1 | 0 |
| college | StudentStatus | 2 | 0 | 0 | 2 | 0 | 0 | 0 |
| college | SubjectAllocation | 3 | 1 | 0 | 2 | 0 | 0 | 0 |
| college | ApprovalDelegation | 4 | 1 | 2 | 1 | 0 | 0 | 0 |
| college | ApprovalInbox | 3 | 1 | 0 | 2 | 0 | 0 | 0 |
| college | Auth | 9 | 0 | 7 | 0 | 2 | 0 | 0 |
| college | OtpLogin | 3 | 1 | 2 | 0 | 0 | 0 | 0 |
| college | SessionSettings | 1 | 0 | 1 | 0 | 0 | 0 | 0 |
| college | FileObject | 2 | 0 | 0 | 2 | 0 | 0 | 0 |
| college | GuardianLink | 5 | 0 | 1 | 4 | 0 | 0 | 0 |
| college | StudentCreation | 1 | 0 | 0 | 1 | 0 | 0 | 0 |
| college | TenantUserLimit | 1 | 1 | 0 | 0 | 0 | 0 | 0 |
| college | TopUser | 1 | 0 | 1 | 0 | 0 | 0 | 0 |
| college | UserBulkUpload | 5 | 0 | 1 | 4 | 0 | 0 | 0 |
| college | CalendarEvent | 2 | 1 | 0 | 1 | 0 | 0 | 0 |
| college | Department | 1 | 0 | 0 | 1 | 0 | 0 | 0 |
| college | Institution | 7 | 2 | 3 | 0 | 2 | 0 | 0 |
| college | InstitutionIdFormat | 2 | 0 | 0 | 0 | 2 | 0 | 0 |
| college | LeaveApprover | 9 | 3 | 4 | 2 | 0 | 0 | 0 |
| college | MasterCalendar | 5 | 2 | 1 | 2 | 0 | 0 | 0 |
| college | SchoolClass | 1 | 0 | 0 | 1 | 0 | 0 | 0 |
| college | Section | 2 | 0 | 0 | 2 | 0 | 0 | 0 |
| college | StaffDirectory | 9 | 1 | 0 | 0 | 1 | 7 | 0 |
| college | StaffDocument | 2 | 0 | 0 | 0 | 0 | 2 | 0 |
| college | StaffDocumentVerification | 1 | 0 | 0 | 1 | 0 | 0 | 0 |
| college | Structure | 17 | 9 | 3 | 5 | 0 | 0 | 0 |
| college | WeeklyOffRule | 2 | 1 | 0 | 1 | 0 | 0 | 0 |
| college | BackupStatus | 1 | 1 | 0 | 0 | 0 | 0 | 0 |
| college | BackupStatusIngest | 1 | 0 | 0 | 1 | 0 | 0 | 0 |
| college | PlatformBilling | 16 | 2 | 0 | 14 | 0 | 0 | 0 |
| college | PlatformBillingCycle | 1 | 0 | 0 | 1 | 0 | 0 | 0 |
| college | PlatformBillingSettings | 2 | 1 | 0 | 1 | 0 | 0 | 0 |
| college | PlatformDataProtection | 9 | 3 | 1 | 5 | 0 | 0 | 0 |
| college | PlatformDeletionRequest | 5 | 1 | 0 | 4 | 0 | 0 | 0 |
| college | PlatformExport | 2 | 1 | 0 | 1 | 0 | 0 | 0 |
| college | TenantDataProtection | 5 | 0 | 4 | 1 | 0 | 0 | 0 |
| college | PlatformDelegation | 2 | 0 | 1 | 1 | 0 | 0 | 0 |
| college | PlatformFeatureToggle | 6 | 3 | 0 | 3 | 0 | 0 | 0 |
| college | IntegrationType | 3 | 1 | 0 | 2 | 0 | 0 | 0 |
| college | PlatformAuditLog | 2 | 2 | 0 | 0 | 0 | 0 | 0 |
| college | PlatformNotification | 3 | 3 | 0 | 0 | 0 | 0 | 0 |
| college | PlatformTenantBranding | 3 | 1 | 0 | 2 | 0 | 0 | 0 |
| college | PlatformTenant | 14 | 5 | 2 | 7 | 0 | 0 | 0 |
| college | PlatformTenantPlanChange | 1 | 0 | 0 | 1 | 0 | 0 | 0 |
| college | PlatformUser | 3 | 1 | 0 | 2 | 0 | 0 | 0 |
| college | PlatformUserMfaReset | 1 | 0 | 0 | 1 | 0 | 0 | 0 |
| college | RbacMappingReport | 2 | 2 | 0 | 0 | 0 | 0 | 0 |
| college | PlatformRelease | 6 | 1 | 0 | 5 | 0 | 0 | 0 |
| college | PlatformReport | 2 | 1 | 0 | 1 | 0 | 0 | 0 |
| college | PlatformRole | 17 | 5 | 1 | 11 | 0 | 0 | 0 |
| college | PlatformSecurityPolicy | 11 | 4 | 2 | 4 | 1 | 0 | 0 |
| college | PlatformSupport | 7 | 2 | 0 | 5 | 0 | 0 | 0 |
| college | TenantSupport | 3 | 1 | 0 | 2 | 0 | 0 | 0 |
| college | TenantUpgradeRequest | 1 | 1 | 0 | 0 | 0 | 0 | 0 |
| college | TenantBackupStatus | 1 | 0 | 1 | 0 | 0 | 0 | 0 |
| college | TenantBrandingRead | 2 | 1 | 0 | 1 | 0 | 0 | 0 |
| college | TenantUsage | 1 | 1 | 0 | 0 | 0 | 0 | 0 |
| college | UsageCounts | 1 | 1 | 0 | 0 | 0 | 0 | 0 |
| college | RoleAssignment | 4 | 2 | 0 | 2 | 0 | 0 | 0 |
| college | RoleCustom | 5 | 0 | 0 | 5 | 0 | 0 | 0 |
| college | UserCreation | 2 | 1 | 0 | 1 | 0 | 0 | 0 |
| college | UserDeactivation | 1 | 0 | 0 | 1 | 0 | 0 | 0 |
| college | UserEdit | 1 | 0 | 0 | 1 | 0 | 0 | 0 |
| college | UserMfaReset | 1 | 0 | 0 | 1 | 0 | 0 | 0 |
| college | UserPasswordResetUnlock | 2 | 0 | 0 | 2 | 0 | 0 | 0 |
| college | UserView | 2 | 2 | 0 | 0 | 0 | 0 | 0 |
| college | Rolldown | 10 | 0 | 6 | 4 | 0 | 0 | 0 |
| college | Profile | 8 | 4 | 0 | 4 | 0 | 0 | 0 |
| college | SelfService | 7 | 5 | 0 | 2 | 0 | 0 | 0 |
| college | Session | 6 | 4 | 0 | 2 | 0 | 0 | 0 |
| college | UserMe | 8 | 6 | 0 | 2 | 0 | 0 | 0 |
| college | TermLock | 5 | 0 | 3 | 2 | 0 | 0 | 0 |
| college | AcademicStructureCRUD | 7 | 3 | 4 | 0 | 0 | 0 | 0 |
| college | ProgramCurriculumVersions | 3 | 2 | 0 | 1 | 0 | 0 | 0 |
| college | StudentInformationSystem | 8 | 1 | 0 | 0 | 0 | 7 | 0 |
| college | StaffAppraisalManagement | 8 | 0 | 2 | 6 | 0 | 0 | 0 |
| college | StaffLeaveManagement | 6 | 1 | 1 | 2 | 0 | 2 | 0 |
| college | AdmissionsIntakeAndMerit | 8 | 3 | 1 | 4 | 0 | 0 | 0 |
| college | Session Cleanup & Revocation | 8 | 0 | 0 | 2 | 6 | 0 | 0 |
| college | Library & Circulation | 14 | 0 | 4 | 10 | 0 | 0 | 0 |
| college | Institution setup | 4 | 1 | 0 | 2 | 1 | 0 | 0 |
| college | Department Clearance | 2 | 0 | 0 | 2 | 0 | 0 | 0 |
| college | ID Card Production | 11 | 0 | 0 | 9 | 2 | 0 | 0 |
| college | Timetable & Scheduling | 20 | 0 | 2 | 18 | 0 | 0 | 0 |
| college | Attendance Tracking | 20 | 0 | 2 | 18 | 0 | 0 | 0 |
| college | Academic Calendar | 2 | 0 | 0 | 2 | 0 | 0 | 0 |
| college | Platform Subscription Plans | 10 | 0 | 0 | 6 | 4 | 0 | 0 |
| college | platform-release-controller | 2 | 0 | 0 | 2 | 0 | 0 | 0 |
| college | Platform Landing CMS | 10 | 0 | 0 | 3 | 7 | 0 | 0 |
| college | Payment Webhooks | 2 | 0 | 2 | 0 | 0 | 0 | 0 |
| college | Transport Operations | 7 | 0 | 1 | 6 | 0 | 0 | 0 |
| college | Tenant Support | 3 | 1 | 0 | 2 | 0 | 0 | 0 |
| college | Tenant Subscriptions | 2 | 0 | 2 | 0 | 0 | 0 | 0 |
| college | Promotion Runs | 1 | 1 | 0 | 0 | 0 | 0 | 0 |
| college | Offline Payments | 1 | 0 | 1 | 0 | 0 | 0 | 0 |
| college | Fee Payment & Checkout | 2 | 0 | 1 | 1 | 0 | 0 | 0 |
| college | Notice Bulletins | 3 | 1 | 0 | 2 | 0 | 0 | 0 |
| college | Self-Service | 3 | 0 | 1 | 2 | 0 | 0 | 0 |
| college | Grievance Redressal | 12 | 0 | 1 | 11 | 0 | 0 | 0 |
| college | Disciplinary Incidents | 8 | 0 | 0 | 8 | 0 | 0 | 0 |
| college | Fee Structure Management | 2 | 0 | 0 | 2 | 0 | 0 | 0 |
| college | Fee Assignments | 1 | 0 | 0 | 1 | 0 | 0 | 0 |
| college | Fee Read & Catalog | 6 | 2 | 0 | 4 | 0 | 0 | 0 |
| college | Certificate Issuance & Templates | 12 | 0 | 0 | 10 | 1 | 1 | 0 |
| college | Fee Concessions | 1 | 0 | 0 | 1 | 0 | 0 | 0 |
| college | Communication Dispatch | 3 | 0 | 1 | 2 | 0 | 0 | 0 |
| college | Merit Lists & Allotments | 4 | 0 | 0 | 4 | 0 | 0 | 0 |
| college | Admissions Application Intake | 9 | 0 | 0 | 9 | 0 | 0 | 0 |
| college | Report Cards | 2 | 0 | 0 | 2 | 0 | 0 | 0 |
| college | Examinations & Invigilation | 7 | 0 | 1 | 6 | 0 | 0 | 0 |
| college | Attendance Medical Exemptions | 8 | 0 | 2 | 6 | 0 | 0 | 0 |
| college | Academic Assignments | 4 | 0 | 2 | 2 | 0 | 0 | 0 |
| college | Public Landing & Enquiries | 4 | 2 | 0 | 2 | 0 | 0 | 0 |
| college | Platform Tenants | 1 | 0 | 0 | 0 | 1 | 0 | 0 |
| college | Platform Users | 2 | 0 | 0 | 2 | 0 | 0 | 0 |
| college | platform-billing-controller | 1 | 0 | 0 | 1 | 0 | 0 | 0 |
| college | Self-service | 5 | 0 | 0 | 4 | 1 | 0 | 0 |
| college | Term Lock Management | 1 | 0 | 0 | 1 | 0 | 0 | 0 |
| college | Institutional Reports | 1 | 0 | 1 | 0 | 0 | 0 | 0 |
| college | Public Verification | 1 | 0 | 0 | 1 | 0 | 0 | 0 |
| college | R12 00 Platform and boundary checks (no tenant login) | 5 | 2 | 1 | 1 | 1 | 0 | 0 |
| college | R12 13 Core (institutions and profile, after login) | 1 | 1 | 0 | 0 | 0 | 0 | 0 |
| college | R12 14 Risk checks (TEST_HANDOFF section C) | 1 | 0 | 0 | 0 | 1 | 0 | 0 |
| college | R12 C00 College set-up, approver, staff and student checks | 7 | 1 | 2 | 0 | 4 | 0 | 0 |
| college | R12 C 01 Payroll and payslips | 3 | 1 | 0 | 0 | 2 | 0 | 0 |
| college | R12 C 02 Salary and staff bank accounts | 3 | 1 | 0 | 1 | 1 | 0 | 0 |
| college | R12 C 03 Community posts and events | 3 | 2 | 0 | 0 | 1 | 0 | 0 |
| college | R12 C 04 Engagement | 2 | 1 | 0 | 0 | 1 | 0 | 0 |
| college | R12 C 05 Timetable generation | 2 | 1 | 0 | 0 | 1 | 0 | 0 |
| college | R12 C 06 Promotion and year-end rollover | 2 | 1 | 0 | 0 | 1 | 0 | 0 |
| college | R12 C 07 ID cards and certificates | 3 | 1 | 0 | 0 | 2 | 0 | 0 |
| college | R12 C 08 Campus operations (notices, messages, library, transport) | 5 | 3 | 1 | 0 | 1 | 0 | 0 |
| college | R12 C 09 Staff attendance and corrections | 3 | 2 | 0 | 0 | 1 | 0 | 0 |
| college | R12 C 11 Student onboarding and staff onboarding checklist | 2 | 1 | 0 | 0 | 1 | 0 | 0 |
| college | R12 C 12 Fees and handover | 4 | 3 | 0 | 0 | 1 | 0 | 0 |
| college | R12 M AcademicYearRolloverController | 2 | 0 | 0 | 0 | 2 | 0 | 0 |
| college | R12 M AssignmentController | 3 | 0 | 0 | 0 | 3 | 0 | 0 |
| college | R12 M AttendanceBulkUploadController | 3 | 0 | 0 | 0 | 3 | 0 | 0 |
| college | R12 M AttendanceController | 10 | 0 | 0 | 0 | 10 | 0 | 0 |
| college | R12 M AttendanceCorrectionController | 1 | 0 | 0 | 0 | 1 | 0 | 0 |
| college | R12 M ExaminationController | 6 | 0 | 0 | 0 | 6 | 0 | 0 |
| college | R12 M ReportCardController | 1 | 0 | 0 | 0 | 1 | 0 | 0 |
| college | R12 M ResultPublicationController | 6 | 0 | 0 | 0 | 6 | 0 | 0 |
| college | R12 M TimetableGenerationController | 15 | 0 | 0 | 0 | 15 | 0 | 0 |
| college | R12 M PromotionController | 3 | 0 | 0 | 0 | 3 | 0 | 0 |
| college | R12 M AdmissionApplicationController | 6 | 0 | 0 | 0 | 6 | 0 | 0 |
| college | R12 M ApprovalDelegationController | 1 | 0 | 0 | 0 | 1 | 0 | 0 |
| college | R12 M StaffAttendanceCorrectionController | 2 | 0 | 0 | 0 | 2 | 0 | 0 |
| college | R12 M StaffAttendancePolicyController | 4 | 0 | 0 | 0 | 4 | 0 | 0 |
| college | R12 M StaffAttendanceQueryController | 5 | 0 | 0 | 0 | 5 | 0 | 0 |
| college | R12 M AttendanceLocationConfigController | 2 | 0 | 0 | 0 | 2 | 0 | 0 |
| college | R12 M StaffCheckInController | 4 | 0 | 0 | 0 | 4 | 0 | 0 |
| college | R12 M StaffCheckInReviewController | 3 | 0 | 0 | 0 | 3 | 0 | 0 |
| college | R12 M CommunicationDispatchController | 4 | 0 | 0 | 0 | 4 | 0 | 0 |
| college | R12 M LibraryController | 6 | 0 | 0 | 0 | 6 | 0 | 0 |
| college | R12 M NoticeBulletinController | 4 | 0 | 0 | 0 | 4 | 0 | 0 |
| college | R12 M TransportController | 1 | 0 | 0 | 0 | 1 | 0 | 0 |
| college | R12 M YearEndCertificateController | 2 | 0 | 0 | 0 | 2 | 0 | 0 |
| college | R12 M CommunityController | 28 | 0 | 0 | 0 | 28 | 0 | 0 |
| college | R12 M HealthController | 2 | 0 | 0 | 1 | 1 | 0 | 0 |
| college | R12 M IdCardController | 3 | 0 | 0 | 0 | 3 | 0 | 0 |
| college | R12 M PublicVerificationController | 1 | 0 | 0 | 1 | 0 | 0 | 0 |
| college | R12 M StudentDocumentController | 10 | 0 | 0 | 0 | 10 | 0 | 0 |
| college | R12 M EngagementController | 5 | 0 | 0 | 0 | 5 | 0 | 0 |
| college | R12 M FeeSetupController | 9 | 0 | 0 | 0 | 9 | 0 | 0 |
| college | R12 M FeeStructureController | 1 | 0 | 0 | 0 | 1 | 0 | 0 |
| college | R12 M DisciplinaryIncidentController | 1 | 0 | 0 | 0 | 1 | 0 | 0 |
| college | R12 M GrievanceCaseController | 2 | 0 | 0 | 0 | 2 | 0 | 0 |
| college | R12 M GuardianLinkController | 3 | 0 | 0 | 0 | 3 | 0 | 0 |
| college | R12 M StudentDetailsController | 3 | 0 | 0 | 0 | 3 | 0 | 0 |
| college | R12 M SignInSheetController | 1 | 0 | 0 | 0 | 1 | 0 | 0 |
| college | R12 M StaffCsvImportController | 4 | 0 | 0 | 0 | 4 | 0 | 0 |
| college | R12 M UserBulkUploadController | 1 | 0 | 0 | 0 | 1 | 0 | 0 |
| college | R12 M LeaveApproverController | 2 | 0 | 0 | 0 | 2 | 0 | 0 |
| college | R12 M PeriodStructureController | 10 | 0 | 0 | 0 | 10 | 0 | 0 |
| college | R12 M StaffLeaveController | 2 | 0 | 0 | 0 | 2 | 0 | 0 |
| college | R12 M StaffOnboardingChecklistController | 2 | 0 | 0 | 0 | 2 | 0 | 0 |
| college | R12 M StaffPeopleReadinessController | 1 | 0 | 0 | 0 | 1 | 0 | 0 |
| college | R12 M PayrollController | 18 | 0 | 0 | 0 | 18 | 0 | 0 |
| college | R12 M PayrollSelfServiceController | 1 | 0 | 0 | 0 | 1 | 0 | 0 |
| college | R12 M PlatformAuditLogController | 1 | 0 | 0 | 0 | 1 | 0 | 0 |
| college | R12 M PlatformTenantController | 1 | 0 | 0 | 0 | 1 | 0 | 0 |
| college | R12 M RolePortalReadController | 13 | 0 | 0 | 0 | 13 | 0 | 0 |
| college | R12 M TenantHandoverController | 3 | 0 | 0 | 0 | 3 | 0 | 0 |
| college | R12 M DashboardSummaryController | 2 | 0 | 0 | 0 | 2 | 0 | 0 |
| college | R12 M StaffLeaveCalendarController | 1 | 0 | 0 | 0 | 1 | 0 | 0 |
| college | R12 M StaffLeavePolicyController | 4 | 0 | 0 | 0 | 4 | 0 | 0 |
| college | R12 M StudentDirectoryController | 4 | 0 | 0 | 0 | 4 | 0 | 0 |
| school | 01 Payroll and payslips | 4 | 2 | 1 | 0 | 1 | 0 | 0 |
| school | 02 Salary and staff bank accounts | 1 | 0 | 0 | 1 | 0 | 0 | 0 |
| school | 03 Community posts and events | 4 | 2 | 2 | 0 | 0 | 0 | 0 |
| school | 04 Engagement | 3 | 2 | 0 | 1 | 0 | 0 | 0 |
| school | 06 Promotion and year-end rollover | 1 | 1 | 0 | 0 | 0 | 0 | 0 |
| school | 07 ID cards and certificates | 4 | 2 | 0 | 0 | 2 | 0 | 0 |
| school | 08 Campus operations | 10 | 5 | 4 | 0 | 1 | 0 | 0 |
| school | 09 Staff attendance and corrections | 2 | 1 | 1 | 0 | 0 | 0 | 0 |
| school | 10 Leave policy and accrual | 3 | 3 | 0 | 0 | 0 | 0 | 0 |
| school | 11 Student onboarding | 4 | 2 | 1 | 0 | 1 | 0 | 0 |
| school | 12 Fees and handover | 2 | 2 | 0 | 0 | 0 | 0 | 0 |
| **Total** | | **887** | **155** | **95** | **331** | **286** | **20** | **0** |

## 5. Risk checks (TEST_HANDOFF section C)

| Check | Result | Bucket |
|---|---|---|
| Cross-tenant: no token on college data | 401 with empty body (F1) | REAL FAILURE (F1) |
| Cross-tenant: school token on college data | Not run here (school login owned by school tester) | NOT RUN |
| Platform token on a tenant host | Earlier run (school host): 403 TENANT_HOST_MISMATCH | CORRECT REFUSAL (earlier run, not counted) |
| Parent reads another child | Not run: no parent exists (F2, F3) | BLOCKED BY BUG |
| Self-approval (fee concession, payroll, post, event, correction, bank change) | Not run: needs data first (F4 blocks staff) | BLOCKED BY BUG (F4) |
| Double posting (library fine or payment) | Not run: no fine exists | NOT RUN |

## 6. Full results

| # | Tenant | Method | Path | Status | Bucket | Note |
|---:|---|---|---|---:|---|---|
| 1 | college | GET | /api/tenants/{{tenantId}}/grading-schemes | 200 | REAL PASS | generic: 2xx |
| 2 | college | POST | /api/tenants/{{tenantId}}/grading-schemes | 409 | CORRECT REFUSAL | business rule DUPLICATE_RESOURCE |
| 3 | college | POST | /api/tenants/{{tenantId}}/grading-schemes/{{dummyUuid}}/activation | 400 | TEST MISTAKE | 400 TYPE_MISMATCH: placeholder ID, bad payload or wrong route/method (needs real data) |
| 4 | college | GET | /api/tenants/{{tenantId}}/program-rule-sets | 403 | CORRECT REFUSAL | action not granted: PROGRAM_RULES_SET |
| 5 | college | GET | /api/tenants/{{tenantId}}/program-rule-sets/{{dummyUuid}} | 400 | TEST MISTAKE | 400 TYPE_MISMATCH: placeholder ID, bad payload or wrong route/method (needs real data) |
| 6 | college | POST | /api/tenants/{{tenantId}}/program-rule-sets | 403 | CORRECT REFUSAL | action not granted: PROGRAM_RULES_SET |
| 7 | college | POST | /api/tenants/{{tenantId}}/program-rule-sets/{{dummyUuid}}/activation | 400 | TEST MISTAKE | 400 TYPE_MISMATCH: placeholder ID, bad payload or wrong route/method (needs real data) |
| 8 | college | POST | /api/tenants/{{tenantId}}/promotion-runs | 400 | TEST MISTAKE | unset variable(s): toSessionId |
| 9 | college | GET | /api/tenants/{{tenantId}}/promotion-runs/{{dummyUuid}} | 400 | TEST MISTAKE | 400 TYPE_MISMATCH: placeholder ID, bad payload or wrong route/method (needs real data) |
| 10 | college | POST | /api/tenants/{{tenantId}}/promotion-runs/{{dummyUuid}}/submission | 400 | TEST MISTAKE | 400 TYPE_MISMATCH: placeholder ID, bad payload or wrong route/method (needs real data) |
| 11 | college | POST | /api/tenants/{{tenantId}}/promotion-runs/{{dummyUuid}}/decisions | 400 | BLOCKED BY BUG | needs data blocked by F2 (students cannot be created: audit guard); unset studentId |
| 12 | college | POST | /api/tenants/{{tenantId}}/promotion-runs/{{dummyUuid}}/execution | 400 | TEST MISTAKE | 400 TYPE_MISMATCH: placeholder ID, bad payload or wrong route/method (needs real data) |
| 13 | college | GET | /api/tenants/{{tenantId}}/students/{{dummyUuid}} | 400 | TEST MISTAKE | 400 TYPE_MISMATCH: placeholder ID, bad payload or wrong route/method (needs real data) |
| 14 | college | POST | /api/tenants/{{tenantId}}/students/{{dummyUuid}}/status-changes | 400 | TEST MISTAKE | 400 TYPE_MISMATCH: placeholder ID, bad payload or wrong route/method (needs real data) |
| 15 | college | GET | /api/tenants/{{tenantId}}/subject-allocations | 200 | REAL PASS | generic: 2xx |
| 16 | college | POST | /api/tenants/{{tenantId}}/subject-allocations | 404 | TEST MISTAKE | 404 NOT_FOUND: placeholder ID, bad payload or wrong route/method (needs real data) |
| 17 | college | POST | /api/tenants/{{tenantId}}/subject-allocations/{{dummyUuid}}/end | 400 | TEST MISTAKE | 400 TYPE_MISMATCH: placeholder ID, bad payload or wrong route/method (needs real data) |
| 18 | college | GET | /api/tenants/{{tenantId}}/delegations | 200 | REAL PASS | generic: 2xx |
| 19 | college | POST | /api/tenants/{{tenantId}}/delegations | 403 | CORRECT REFUSAL | action not granted: APPROVAL_DELEGATE |
| 20 | college | POST | /api/tenants/{{tenantId}}/delegations/{{dummyUuid}}/cancellation | 400 | TEST MISTAKE | 400 TYPE_MISMATCH: placeholder ID, bad payload or wrong route/method (needs real data) |
| 21 | college | POST | /api/tenants/{{tenantId}}/approvals/bulk-decisions | 403 | CORRECT REFUSAL | action not granted: APPROVAL_BULK |
| 22 | college | GET | /api/tenants/{{tenantId}}/approvals/inbox | 200 | REAL PASS | generic: 2xx |
| 23 | college | GET | /api/tenants/{{tenantId}}/approval-requests/{{dummyUuid}} | 400 | TEST MISTAKE | 400 TYPE_MISMATCH: placeholder ID, bad payload or wrong route/method (needs real data) |
| 24 | college | POST | /api/tenants/{{tenantId}}/approval-requests/{{dummyUuid}}/decisions | 400 | TEST MISTAKE | 400 TYPE_MISMATCH: placeholder ID, bad payload or wrong route/method (needs real data) |
| 25 | college | POST | /api/auth/login | 401 | CORRECT REFUSAL | refused 401 INVALID_CREDENTIALS |
| 26 | college | POST | /api/auth/sign-in | 403 | CORRECT REFUSAL | refused 403 TENANT_HOST_MISMATCH |
| 27 | college | POST | /api/auth/mfa/enrol | 403 | CORRECT REFUSAL | refused 403 TENANT_HOST_MISMATCH |
| 28 | college | POST | /api/auth/mfa/recovery-codes | 403 | CORRECT REFUSAL | refused 403 TENANT_HOST_MISMATCH |
| 29 | college | POST | /api/auth/internal/identity-events | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 30 | college | POST | /api/auth/v1/internal/identity-events | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 31 | college | POST | /api/auth/refresh | 403 | CORRECT REFUSAL | refused 403 TENANT_HOST_MISMATCH |
| 32 | college | POST | /api/auth/change-password | 403 | CORRECT REFUSAL | refused 403 TENANT_HOST_MISMATCH |
| 33 | college | GET | /api/auth/me | 403 | CORRECT REFUSAL | refused 403 TENANT_HOST_MISMATCH |
| 34 | college | GET | /api/auth/otp/status | 200 | REAL PASS | generic: 2xx |
| 35 | college | POST | /api/auth/otp/request | 503 | CORRECT REFUSAL | deliberate 503 OTP_PROVIDER_NOT_CONFIGURED (provider not configured) |
| 36 | college | POST | /api/auth/otp/verify | 503 | CORRECT REFUSAL | deliberate 503 OTP_PROVIDER_NOT_CONFIGURED (provider not configured) |
| 37 | college | GET | /api/auth/session-settings | 403 | CORRECT REFUSAL | refused 403 TENANT_HOST_MISMATCH |
| 38 | college | POST | /api/tenants/{{tenantId}}/files | 415 | TEST MISTAKE | 415 UNSUPPORTED_MEDIA_TYPE: placeholder ID, bad payload or wrong route/method (needs real data) |
| 39 | college | GET | /api/tenants/{{tenantId}}/files/{{fileId}}/download | 400 | TEST MISTAKE | empty variable(s) fileId: needs real data (was 400) |
| 40 | college | GET | /api/tenants/{{tenantId}}/guardian/children | 403 | CORRECT REFUSAL | refused 403 FORBIDDEN |
| 41 | college | GET | /api/tenants/{{tenantId}}/students/{{dummyUuid}}/guardian-links | 400 | TEST MISTAKE | 400 TYPE_MISMATCH: placeholder ID, bad payload or wrong route/method (needs real data) |
| 42 | college | POST | /api/tenants/{{tenantId}}/students/{{dummyUuid}}/guardian-links | 400 | TEST MISTAKE | 400 TYPE_MISMATCH: placeholder ID, bad payload or wrong route/method (needs real data) |
| 43 | college | POST | /api/tenants/{{tenantId}}/guardian-links/{{dummyUuid}}/change-requests | 400 | TEST MISTAKE | 400 TYPE_MISMATCH: placeholder ID, bad payload or wrong route/method (needs real data) |
| 44 | college | POST | /api/tenants/{{tenantId}}/guardian-links/{{dummyUuid}}/change-approvals | 400 | TEST MISTAKE | 400 TYPE_MISMATCH: placeholder ID, bad payload or wrong route/method (needs real data) |
| 45 | college | POST | /api/tenants/{{tenantId}}/students | 404 | TEST MISTAKE | 404 NOT_FOUND: placeholder ID, bad payload or wrong route/method (needs real data) |
| 46 | college | GET | /api/tenants/{{tenantId}}/user-limit | 200 | REAL PASS | generic: 2xx |
| 47 | college | POST | /api/tenants/{{tenantId}}/top-users | 409 | CORRECT REFUSAL | business rule DUPLICATE_RESOURCE |
| 48 | college | GET | /api/tenants/{{tenantId}}/import-templates/{{kind}} | 200 | TEST MISTAKE | empty variable(s) kind: needs real data (was 200) |
| 49 | college | POST | /api/tenants/{{tenantId}}/user-imports | 409 | CORRECT REFUSAL | business rule DUPLICATE_RESOURCE |
| 50 | college | GET | /api/tenants/{{tenantId}}/imports/{{dummyUuid}} | 400 | TEST MISTAKE | 400 TYPE_MISMATCH: placeholder ID, bad payload or wrong route/method (needs real data) |
| 51 | college | GET | /api/tenants/{{tenantId}}/imports/{{dummyUuid}}/errors | 400 | TEST MISTAKE | 400 TYPE_MISMATCH: placeholder ID, bad payload or wrong route/method (needs real data) |
| 52 | college | POST | /api/tenants/{{tenantId}}/imports/{{dummyUuid}}/start | 400 | TEST MISTAKE | 400 TYPE_MISMATCH: placeholder ID, bad payload or wrong route/method (needs real data) |
| 53 | college | POST | /api/tenants/{{tenantId}}/calendar-events | 404 | TEST MISTAKE | 404 NOT_FOUND: placeholder ID, bad payload or wrong route/method (needs real data) |
| 54 | college | GET | /api/tenants/{{tenantId}}/calendar-events | 200 | REAL PASS | generic: 2xx |
| 55 | college | PUT | /api/tenants/{{tenantId}}/departments/{{departmentId}}/hod | 400 | TEST MISTAKE | 400 VALIDATION_FAILED: placeholder ID, bad payload or wrong route/method (needs real data) |
| 56 | college | POST | /api/tenants/{{tenantId}}/institutions | 403 | REAL FAILURE | F4: college admin lacks INSTITUTION_CREATE_DRAFT (owner: must be granted) |
| 57 | college | POST | /api/tenants/{{tenantId}}/institutions/{{institutionId}}/activation | 403 | CORRECT REFUSAL | action not granted: INSTITUTION_ACTIVATE |
| 58 | college | POST | /api/tenants/{{tenantId}}/institutions/{{institutionId}}/activation-requests | 403 | REAL FAILURE | F4: college admin lacks INSTITUTION_CREATE_DRAFT (owner: must be granted) |
| 59 | college | GET | /api/tenants/{{tenantId}}/institutions | 200 | REAL PASS | generic: 2xx |
| 60 | college | GET | /api/tenants/{{tenantId}}/institutions/{{institutionId}} | 200 | REAL PASS | generic: 2xx |
| 61 | college | POST | /api/tenants/{{tenantId}}/institutions/{{institutionId}}/block-requests | 403 | CORRECT REFUSAL | action not granted: INSTITUTION_BLOCK_REQUEST |
| 62 | college | POST | /api/tenants/{{tenantId}}/institutions/{{institutionId}}/block-decisions | 403 | CORRECT REFUSAL | action not granted: INSTITUTION_BLOCK_APPROVE |
| 63 | college | GET | /api/tenants/{{tenantId}}/institutions/{{institutionId}}/id-formats | 403 | REAL FAILURE | F4: college admin lacks INSTITUTION_CREATE_DRAFT (owner: must be granted) |
| 64 | college | PUT | /api/tenants/{{tenantId}}/institutions/{{institutionId}}/id-formats | 403 | REAL FAILURE | F4: college admin lacks INSTITUTION_CREATE_DRAFT (owner: must be granted) |
| 65 | college | PUT | /api/tenants/{{tenantId}}/institutions/{{institutionId}}/dpc-leave-approver | 422 | CORRECT REFUSAL | business rule APPROVER_KIND_MISMATCH |
| 66 | college | PUT | /api/tenants/{{tenantId}}/institutions/{{institutionId}}/principal-leave-approver | 422 | CORRECT REFUSAL | business rule APPROVER_KIND_MISMATCH |
| 67 | college | GET | /api/tenants/{{tenantId}}/institutions/{{institutionId}}/dpc-leave-approver | 200 | REAL PASS | generic: 2xx |
| 68 | college | GET | /api/tenants/{{tenantId}}/institutions/{{institutionId}}/principal-leave-approver | 200 | REAL PASS | generic: 2xx |
| 69 | college | PUT | /api/tenants/{{tenantId}}/dpc-leave-approver | 403 | CORRECT REFUSAL | action not granted: VC_LEAVE_APPROVER_SET |
| 70 | college | PUT | /api/tenants/{{tenantId}}/vc-leave-approver | 403 | CORRECT REFUSAL | action not granted: VC_LEAVE_APPROVER_SET |
| 71 | college | GET | /api/tenants/{{tenantId}}/dpc-leave-approver | 404 | TEST MISTAKE | 404 NOT_FOUND: placeholder ID, bad payload or wrong route/method (needs real data) |
| 72 | college | GET | /api/tenants/{{tenantId}}/vc-leave-approver | 404 | TEST MISTAKE | 404 NOT_FOUND: placeholder ID, bad payload or wrong route/method (needs real data) |
| 73 | college | GET | /api/tenants/{{tenantId}}/go-live-check | 200 | REAL PASS | generic: 2xx |
| 74 | college | POST | /api/tenants/{{tenantId}}/academic-sessions | 422 | CORRECT REFUSAL | business rule INVALID_STATUS |
| 75 | college | GET | /api/tenants/{{tenantId}}/academic-sessions | 200 | REAL PASS | generic: 2xx |
| 76 | college | GET | /api/tenants/{{tenantId}}/academic-sessions/{{{deviceSessionId}}} | 400 | TEST MISTAKE | empty variable(s) deviceSessionId: needs real data (was 400) |
| 77 | college | POST | /api/tenants/{{tenantId}}/master-calendar-events | 400 | TEST MISTAKE | 400 VALIDATION_FAILED: placeholder ID, bad payload or wrong route/method (needs real data) |
| 78 | college | GET | /api/tenants/{{tenantId}}/master-calendar-events | 200 | REAL PASS | generic: 2xx |
| 79 | college | PUT | /api/tenants/{{tenantId}}/classes/{{sectionId}}/student-login | 400 | TEST MISTAKE | 400 VALIDATION_FAILED: placeholder ID, bad payload or wrong route/method (needs real data) |
| 80 | college | PUT | /api/tenants/{{tenantId}}/sections/{{sectionId}}/mentor | 400 | TEST MISTAKE | 400 VALIDATION_FAILED: placeholder ID, bad payload or wrong route/method (needs real data) |
| 81 | college | PUT | /api/tenants/{{tenantId}}/sections/{{sectionId}}/class-teacher | 400 | TEST MISTAKE | 400 VALIDATION_FAILED: placeholder ID, bad payload or wrong route/method (needs real data) |
| 82 | college | GET | /api/tenants/{{tenantId}}/staff | 200 | REAL PASS | generic: 2xx |
| 83 | college | POST | /api/tenants/{{tenantId}}/staff | 403 | REAL FAILURE | F4: college admin lacks STAFF_RECORD_MANAGE (owner: must be granted) |
| 84 | college | GET | /api/tenants/{{tenantId}}/staff/{{staffId}} | 404 | BLOCKED BY BUG | needs staffId which a F4 (college admin cannot create staff) bug prevents (was 404) |
| 85 | college | PATCH | /api/tenants/{{tenantId}}/staff/{{staffId}} | 404 | BLOCKED BY BUG | needs staffId which a F4 (college admin cannot create staff) bug prevents (was 404) |
| 86 | college | GET | /api/tenants/{{tenantId}}/staff/{{staffId}}/assignments | 401 | BLOCKED BY BUG | needs staffId which a F4 (college admin cannot create staff) bug prevents (was 401) |
| 87 | college | POST | /api/tenants/{{tenantId}}/staff/{{staffId}}/assignments | 401 | BLOCKED BY BUG | needs staffId which a F4 (college admin cannot create staff) bug prevents (was 401) |
| 88 | college | PATCH | /api/tenants/{{tenantId}}/staff/{{staffId}}/assignments/{{assignmentId}} | 401 | BLOCKED BY BUG | needs staffId,assignmentId which a F4 (college admin cannot create staff) bug prevents (was 401) |
| 89 | college | POST | /api/tenants/{{tenantId}}/staff/{{staffId}}/service-records | 401 | BLOCKED BY BUG | needs staffId which a F4 (college admin cannot create staff) bug prevents (was 401) |
| 90 | college | GET | /api/tenants/{{tenantId}}/staff/{{staffId}}/service-records | 401 | BLOCKED BY BUG | needs staffId which a F4 (college admin cannot create staff) bug prevents (was 401) |
| 91 | college | GET | /api/tenants/{{tenantId}}/staff/{{staffId}}/documents | 401 | BLOCKED BY BUG | needs staffId which a F4 (college admin cannot create staff) bug prevents (was 401) |
| 92 | college | POST | /api/tenants/{{tenantId}}/staff/{{staffId}}/documents | 401 | BLOCKED BY BUG | needs staffId which a F4 (college admin cannot create staff) bug prevents (was 401) |
| 93 | college | POST | /api/tenants/{{tenantId}}/staff-documents/{{dummyUuid}}/verification | 400 | TEST MISTAKE | 400 TYPE_MISMATCH: placeholder ID, bad payload or wrong route/method (needs real data) |
| 94 | college | POST | /api/tenants/{{tenantId}}/institutions/{{institutionId}}/departments | 422 | CORRECT REFUSAL | business rule DUPLICATE_DEPARTMENT_CODE |
| 95 | college | GET | /api/tenants/{{tenantId}}/institutions/{{institutionId}}/departments | 200 | REAL PASS | generic: 2xx |
| 96 | college | POST | /api/tenants/{{tenantId}}/institutions/{{institutionId}}/programs | 404 | TEST MISTAKE | 404 NOT_FOUND: placeholder ID, bad payload or wrong route/method (needs real data) |
| 97 | college | GET | /api/tenants/{{tenantId}}/institutions/{{institutionId}}/programs | 200 | REAL PASS | generic: 2xx |
| 98 | college | POST | /api/tenants/{{tenantId}}/institutions/{{institutionId}}/programs/{{programId}}/years | 422 | CORRECT REFUSAL | business rule DUPLICATE_PROGRAM_YEAR |
| 99 | college | GET | /api/tenants/{{tenantId}}/institutions/{{institutionId}}/programs/{{programId}}/years | 200 | REAL PASS | generic: 2xx |
| 100 | college | POST | /api/tenants/{{tenantId}}/institutions/{{institutionId}}/program-years/{{programYearId}}/semesters | 400 | TEST MISTAKE | 400 VALIDATION_FAILED: placeholder ID, bad payload or wrong route/method (needs real data) |
| 101 | college | GET | /api/tenants/{{tenantId}}/institutions/{{institutionId}}/program-years/{{programYearId}}/semesters | 200 | REAL PASS | generic: 2xx |
| 102 | college | POST | /api/tenants/{{tenantId}}/institutions/{{institutionId}}/classes | 400 | TEST MISTAKE | 400 VALIDATION_FAILED: placeholder ID, bad payload or wrong route/method (needs real data) |
| 103 | college | POST | /api/tenants/{{tenantId}}/institutions/{{institutionId}}/sections | 404 | TEST MISTAKE | 404 REFERENCE_NOT_FOUND: placeholder ID, bad payload or wrong route/method (needs real data) |
| 104 | college | GET | /api/tenants/{{tenantId}}/institutions/{{institutionId}}/sections | 200 | REAL PASS | generic: 2xx |
| 105 | college | POST | /api/tenants/{{tenantId}}/institutions/{{institutionId}}/subjects | 422 | CORRECT REFUSAL | business rule DUPLICATE_SUBJECT_CODE |
| 106 | college | GET | /api/tenants/{{tenantId}}/institutions/{{institutionId}}/subjects | 200 | REAL PASS | generic: 2xx |
| 107 | college | POST | /api/tenants/{{tenantId}}/institutions/{{institutionId}}/course-offerings | 404 | TEST MISTAKE | 404 REFERENCE_NOT_FOUND: placeholder ID, bad payload or wrong route/method (needs real data) |
| 108 | college | GET | /api/tenants/{{tenantId}}/institutions/{{institutionId}}/course-offerings | 200 | REAL PASS | generic: 2xx |
| 109 | college | GET | /api/tenants/{{tenantId}}/institutions/{{institutionId}}/academic-sessions | 200 | REAL PASS | generic: 2xx |
| 110 | college | GET | /api/tenants/{{tenantId}}/institutions/{{institutionId}}/program-rule-sets | 200 | REAL PASS | generic: 2xx |
| 111 | college | POST | /api/tenants/{{tenantId}}/weekly-off-rules | 404 | TEST MISTAKE | 404 REFERENCE_NOT_FOUND: placeholder ID, bad payload or wrong route/method (needs real data) |
| 112 | college | GET | /api/tenants/{{tenantId}}/weekly-off-rules | 200 | REAL PASS | generic: 2xx |
| 113 | college | GET | /api/platform/backup-status | 200 | REAL PASS | generic: 2xx |
| 114 | college | POST | /api/platform/backup-status | 400 | TEST MISTAKE | 400 VALIDATION_FAILED: placeholder ID, bad payload or wrong route/method (needs real data) |
| 115 | college | GET | /api/platform/invoices | 200 | REAL PASS | generic: 2xx |
| 116 | college | GET | /api/platform/invoices/overdue | 200 | REAL PASS | generic: 2xx |
| 117 | college | GET | /api/platform/invoices/{invoiceId} | 400 | TEST MISTAKE | 400 TYPE_MISMATCH: placeholder ID, bad payload or wrong route/method (needs real data) |
| 118 | college | POST | /api/platform/invoices | 400 | TEST MISTAKE | 400 VALIDATION_FAILED: placeholder ID, bad payload or wrong route/method (needs real data) |
| 119 | college | GET | /api/platform/invoices/{invoiceId}/lines | 400 | TEST MISTAKE | 400 TYPE_MISMATCH: placeholder ID, bad payload or wrong route/method (needs real data) |
| 120 | college | POST | /api/platform/invoices/{invoiceId}/lines | 400 | TEST MISTAKE | 400 TYPE_MISMATCH: placeholder ID, bad payload or wrong route/method (needs real data) |
| 121 | college | DELETE | /api/platform/invoices/{invoiceId}/lines/{{dummyUuid}} | 400 | TEST MISTAKE | 400 TYPE_MISMATCH: placeholder ID, bad payload or wrong route/method (needs real data) |
| 122 | college | POST | /api/platform/invoices/{invoiceId}/discounts | 400 | TEST MISTAKE | 400 TYPE_MISMATCH: placeholder ID, bad payload or wrong route/method (needs real data) |
| 123 | college | POST | /api/platform/invoices/{invoiceId}/discount | 400 | TEST MISTAKE | 400 TYPE_MISMATCH: placeholder ID, bad payload or wrong route/method (needs real data) |
| 124 | college | POST | /api/platform/invoices/{invoiceId}/overdue-flags | 400 | TEST MISTAKE | 400 TYPE_MISMATCH: placeholder ID, bad payload or wrong route/method (needs real data) |
| 125 | college | POST | /api/platform/invoices/{invoiceId}/overdue-flag | 400 | TEST MISTAKE | 400 TYPE_MISMATCH: placeholder ID, bad payload or wrong route/method (needs real data) |
| 126 | college | POST | /api/platform/invoices/{invoiceId}/approval | 400 | TEST MISTAKE | 400 TYPE_MISMATCH: placeholder ID, bad payload or wrong route/method (needs real data) |
| 127 | college | POST | /api/platform/invoices/{invoiceId}/send | 400 | TEST MISTAKE | 400 TYPE_MISMATCH: placeholder ID, bad payload or wrong route/method (needs real data) |
| 128 | college | POST | /api/platform/invoices/{invoiceId}/sending | 400 | TEST MISTAKE | 400 TYPE_MISMATCH: placeholder ID, bad payload or wrong route/method (needs real data) |
| 129 | college | POST | /api/platform/invoices/{invoiceId}/record-payment | 400 | TEST MISTAKE | 400 TYPE_MISMATCH: placeholder ID, bad payload or wrong route/method (needs real data) |
| 130 | college | POST | /api/platform/invoices/{invoiceId}/payment | 400 | TEST MISTAKE | 400 TYPE_MISMATCH: placeholder ID, bad payload or wrong route/method (needs real data) |
| 131 | college | POST | /api/platform/billing-cycles | 400 | TEST MISTAKE | 400 VALIDATION_FAILED: placeholder ID, bad payload or wrong route/method (needs real data) |
| 132 | college | GET | /api/platform/billing/settings | 200 | REAL PASS | generic: 2xx |
| 133 | college | PUT | /api/platform/billing/settings | 400 | TEST MISTAKE | 400 VALIDATION_FAILED: placeholder ID, bad payload or wrong route/method (needs real data) |
| 134 | college | POST | /api/platform/tenants/{{tenantId}}/export | 400 | TEST MISTAKE | 400 VALIDATION_FAILED: placeholder ID, bad payload or wrong route/method (needs real data) |
| 135 | college | GET | /api/platform/tenants/{{tenantId}}/export | 200 | REAL PASS | generic: 2xx |
| 136 | college | GET | /api/platform/export-requests | 403 | CORRECT REFUSAL | refused 403 FORBIDDEN |
| 137 | college | GET | /api/platform/export-requests/{{dummyUuid}} | 400 | TEST MISTAKE | 400 TYPE_MISMATCH: placeholder ID, bad payload or wrong route/method (needs real data) |
| 138 | college | POST | /api/platform/export-requests/{{dummyUuid}}/decision | 400 | TEST MISTAKE | 400 TYPE_MISMATCH: placeholder ID, bad payload or wrong route/method (needs real data) |
| 139 | college | GET | /api/platform/tenants/{{tenantId}}/retention | 200 | REAL PASS | generic: 2xx |
| 140 | college | POST | /api/platform/tenants/{{tenantId}}/retention-change-requests | 404 | TEST MISTAKE | 404 REFERENCE_NOT_FOUND: placeholder ID, bad payload or wrong route/method (needs real data) |
| 141 | college | GET | /api/platform/retention-change-requests | 200 | REAL PASS | generic: 2xx |
| 142 | college | POST | /api/platform/retention-change-requests/{{dummyUuid}}/decision | 400 | TEST MISTAKE | 400 TYPE_MISMATCH: placeholder ID, bad payload or wrong route/method (needs real data) |
| 143 | college | POST | /api/platform/deletion-requests | 400 | TEST MISTAKE | 400 VALIDATION_FAILED: placeholder ID, bad payload or wrong route/method (needs real data) |
| 144 | college | GET | /api/platform/deletion-requests | 200 | REAL PASS | generic: 2xx |
| 145 | college | GET | /api/platform/deletion-requests/{deletionRequestId} | 400 | TEST MISTAKE | 400 TYPE_MISMATCH: placeholder ID, bad payload or wrong route/method (needs real data) |
| 146 | college | POST | /api/platform/deletion-requests/{deletionRequestId}/confirm | 400 | TEST MISTAKE | 400 TYPE_MISMATCH: placeholder ID, bad payload or wrong route/method (needs real data) |
| 147 | college | POST | /api/platform/deletion-requests/{deletionRequestId}/decision | 400 | TEST MISTAKE | 400 TYPE_MISMATCH: placeholder ID, bad payload or wrong route/method (needs real data) |
| 148 | college | GET | /api/platform/data-protection/pending-count | 200 | REAL PASS | generic: 2xx |
| 149 | college | GET | /api/platform/export-requests/{{dummyUuid}}/download | 400 | TEST MISTAKE | 400 TYPE_MISMATCH: placeholder ID, bad payload or wrong route/method (needs real data) |
| 150 | college | POST | /api/tenants/{{tenantId}}/tenant-export-requests | 422 | CORRECT REFUSAL | business rule BUSINESS_RULE_VIOLATION |
| 151 | college | GET | /api/tenants/{{tenantId}}/tenant-export-requests | 422 | CORRECT REFUSAL | business rule BUSINESS_RULE_VIOLATION |
| 152 | college | GET | /api/tenants/{{tenantId}}/tenant-export-requests/{{dummyUuid}}/download | 400 | TEST MISTAKE | 400 TYPE_MISMATCH: placeholder ID, bad payload or wrong route/method (needs real data) |
| 153 | college | POST | /api/tenants/{{tenantId}}/tenant-deletion-requests | 422 | CORRECT REFUSAL | business rule BUSINESS_RULE_VIOLATION |
| 154 | college | GET | /api/tenants/{{tenantId}}/tenant-deletion-requests | 422 | CORRECT REFUSAL | business rule BUSINESS_RULE_VIOLATION |
| 155 | college | GET | /api/platform/delegations/candidates | 403 | CORRECT REFUSAL | refused 403 FORBIDDEN |
| 156 | college | POST | /api/platform/delegations | 400 | TEST MISTAKE | 400 VALIDATION_FAILED: placeholder ID, bad payload or wrong route/method (needs real data) |
| 157 | college | GET | /api/platform/plans/{{planId}}/entitlement-editor | 400 | TEST MISTAKE | empty variable(s) planId: needs real data (was 400) |
| 158 | college | GET | /api/platform/tenants/{{tenantId}}/entitlement-editor | 200 | REAL PASS | generic: 2xx |
| 159 | college | GET | /api/platform/plans/{{planId}}/entitlements | 400 | TEST MISTAKE | empty variable(s) planId: needs real data (was 400) |
| 160 | college | GET | /api/platform/tenants/{{tenantId}}/entitlements | 200 | REAL PASS | generic: 2xx |
| 161 | college | PUT | /api/platform/plans/{{planId}}/entitlements | 400 | TEST MISTAKE | empty variable(s) planId: needs real data (was 400) |
| 162 | college | PUT | /api/platform/tenants/{{tenantId}}/entitlements | 200 | REAL PASS | generic: 2xx |
| 163 | college | GET | /api/platform/integration-types | 200 | REAL PASS | generic: 2xx |
| 164 | college | POST | /api/platform/integration-types | 400 | TEST MISTAKE | 400 VALIDATION_FAILED: placeholder ID, bad payload or wrong route/method (needs real data) |
| 165 | college | PATCH | /api/platform/integration-types/{{integrationTypeId}} | 400 | TEST MISTAKE | empty variable(s) integrationTypeId: needs real data (was 400) |
| 166 | college | GET | /api/platform/audit-logs | 200 | REAL PASS | generic: 2xx |
| 167 | college | GET | /api/platform/audit-logs/export | 200 | REAL PASS | generic: 2xx |
| 168 | college | GET | /api/platform/me/notifications | 200 | REAL PASS | generic: 2xx |
| 169 | college | POST | /api/platform/me/notifications/{{dummyUuid}}/read | 204 | REAL PASS | generic: 2xx |
| 170 | college | POST | /api/platform/me/notifications/read-all | 204 | REAL PASS | generic: 2xx |
| 171 | college | GET | /api/platform/tenants/{{tenantId}}/branding | 200 | REAL PASS | generic: 2xx |
| 172 | college | GET | /api/platform/tenants/{{tenantId}}/branding/logo | 404 | TEST MISTAKE | 404 NOT_FOUND: placeholder ID, bad payload or wrong route/method (needs real data) |
| 173 | college | PUT | /api/platform/tenants/{{tenantId}}/branding | 415 | TEST MISTAKE | 415 UNSUPPORTED_MEDIA_TYPE: placeholder ID, bad payload or wrong route/method (needs real data) |
| 174 | college | GET | /api/platform/plans | 200 | REAL PASS | generic: 2xx |
| 175 | college | POST | /api/platform/plans | 400 | TEST MISTAKE | 400 VALIDATION_FAILED: placeholder ID, bad payload or wrong route/method (needs real data) |
| 176 | college | GET | /api/platform/plans/{{planId}} | 400 | TEST MISTAKE | empty variable(s) planId: needs real data (was 400) |
| 177 | college | PUT | /api/platform/plans/{{planId}} | 400 | TEST MISTAKE | empty variable(s) planId: needs real data (was 400) |
| 178 | college | POST | /api/platform/tenants/{{tenantId}}/suspension | 400 | TEST MISTAKE | 400 VALIDATION_FAILED: placeholder ID, bad payload or wrong route/method (needs real data) |
| 179 | college | POST | /api/platform/tenants/{{tenantId}}/archive | 400 | TEST MISTAKE | 400 VALIDATION_FAILED: placeholder ID, bad payload or wrong route/method (needs real data) |
| 180 | college | POST | /api/platform/tenants/{{tenantId}}/reactivation | 422 | CORRECT REFUSAL | business rule INVALID_STATE_TRANSITION |
| 181 | college | GET | /api/platform/tenants/{{tenantId}}/settings | 200 | REAL PASS | generic: 2xx |
| 182 | college | PATCH | /api/platform/tenants/{{tenantId}}/settings | 200 | REAL PASS | generic: 2xx |
| 183 | college | POST | /api/platform/tenants | 400 | TEST MISTAKE | 400 VALIDATION_FAILED: placeholder ID, bad payload or wrong route/method (needs real data) |
| 184 | college | GET | /api/platform/tenants/{{tenantId}}/provisioning | 200 | REAL PASS | generic: 2xx |
| 185 | college | POST | /api/platform/tenants/{{tenantId}}/provisioning/retry | 409 | CORRECT REFUSAL | business rule TENANT_ALREADY_PROVISIONED |
| 186 | college | GET | /api/platform/tenants | 200 | REAL PASS | generic: 2xx |
| 187 | college | POST | /api/platform/tenants/{{tenantId}}/activation | 400 | TEST MISTAKE | 400 VALIDATION_FAILED: placeholder ID, bad payload or wrong route/method (needs real data) |
| 188 | college | POST | /api/platform/tenants/{{tenantId}}/plan-change | 400 | TEST MISTAKE | 400 VALIDATION_FAILED: placeholder ID, bad payload or wrong route/method (needs real data) |
| 189 | college | POST | /api/platform/platform-users | 400 | TEST MISTAKE | 400 VALIDATION_FAILED: placeholder ID, bad payload or wrong route/method (needs real data) |
| 190 | college | PATCH | /api/platform/platform-users/{{platformUserId}} | 400 | TEST MISTAKE | empty variable(s) platformUserId: needs real data (was 400) |
| 191 | college | GET | /api/platform/platform-users | 200 | REAL PASS | generic: 2xx |
| 192 | college | POST | /api/platform/platform-users/{{platformUserId}}/mfa-reset | 400 | TEST MISTAKE | empty variable(s) platformUserId: needs real data (was 400) |
| 193 | college | GET | /api/platform/rbac-mapping-report | 200 | REAL PASS | generic: 2xx |
| 194 | college | GET | /api/platform/rbac-mapping-report/export | 200 | REAL PASS | generic: 2xx |
| 195 | college | GET | /api/platform/releases | 200 | REAL PASS | generic: 2xx |
| 196 | college | GET | /api/platform/releases/{releaseId} | 400 | TEST MISTAKE | 400 TYPE_MISMATCH: placeholder ID, bad payload or wrong route/method (needs real data) |
| 197 | college | GET | /api/platform/releases/{releaseId}/health | 400 | TEST MISTAKE | 400 TYPE_MISMATCH: placeholder ID, bad payload or wrong route/method (needs real data) |
| 198 | college | POST | /api/platform/releases | 400 | TEST MISTAKE | 400 BAD_REQUEST: placeholder ID, bad payload or wrong route/method (needs real data) |
| 199 | college | POST | /api/platform/releases/{releaseId}/schedule | 400 | TEST MISTAKE | 400 TYPE_MISMATCH: placeholder ID, bad payload or wrong route/method (needs real data) |
| 200 | college | POST | /api/platform/releases/{releaseId}/transitions | 400 | TEST MISTAKE | 400 TYPE_MISMATCH: placeholder ID, bad payload or wrong route/method (needs real data) |
| 201 | college | GET | /api/platform/reports/{{reportCode}} | 200 | TEST MISTAKE | empty variable(s) reportCode: needs real data (was 200) |
| 202 | college | GET | /api/platform/tenants/{{tenantId}}/reports | 200 | REAL PASS | generic: 2xx |
| 203 | college | GET | /api/platform/me/permissions | 200 | REAL PASS | generic: 2xx |
| 204 | college | GET | /api/platform/role-actions | 200 | REAL PASS | generic: 2xx |
| 205 | college | GET | /api/platform/roles | 200 | REAL PASS | generic: 2xx |
| 206 | college | GET | /api/platform/roles/{{roleDefinitionId}} | 400 | TEST MISTAKE | empty variable(s) roleDefinitionId: needs real data (was 400) |
| 207 | college | POST | /api/platform/roles | 400 | TEST MISTAKE | 400 BAD_REQUEST: placeholder ID, bad payload or wrong route/method (needs real data) |
| 208 | college | PUT | /api/platform/roles/{{roleDefinitionId}} | 400 | TEST MISTAKE | empty variable(s) roleDefinitionId: needs real data (was 400) |
| 209 | college | POST | /api/platform/roles/{{roleDefinitionId}}/activation | 400 | TEST MISTAKE | empty variable(s) roleDefinitionId: needs real data (was 400) |
| 210 | college | POST | /api/platform/roles/{{roleDefinitionId}}/deactivation | 400 | TEST MISTAKE | empty variable(s) roleDefinitionId: needs real data (was 400) |
| 211 | college | POST | /api/platform/roles/{{roleDefinitionId}}/archive | 400 | TEST MISTAKE | empty variable(s) roleDefinitionId: needs real data (was 400) |
| 212 | college | POST | /api/platform/roles/{{roleDefinitionId}}/actions/{{actionCode}}/take-back | 400 | TEST MISTAKE | empty variable(s) roleDefinitionId, actionCode: needs real data (was 400) |
| 213 | college | GET | /api/platform/role-templates | 200 | REAL PASS | generic: 2xx |
| 214 | college | POST | /api/platform/role-templates | 400 | TEST MISTAKE | 400 BAD_REQUEST: placeholder ID, bad payload or wrong route/method (needs real data) |
| 215 | college | PUT | /api/platform/role-templates/{roleTemplateId} | 400 | TEST MISTAKE | 400 TYPE_MISMATCH: placeholder ID, bad payload or wrong route/method (needs real data) |
| 216 | college | POST | /api/platform/role-templates/{roleTemplateId}/reset | 400 | TEST MISTAKE | 400 TYPE_MISMATCH: placeholder ID, bad payload or wrong route/method (needs real data) |
| 217 | college | POST | /api/platform/role-templates/{roleTemplateId}/archive | 400 | TEST MISTAKE | 400 TYPE_MISMATCH: placeholder ID, bad payload or wrong route/method (needs real data) |
| 218 | college | POST | /api/platform/step-ins | 403 | CORRECT REFUSAL | refused 403 FORBIDDEN |
| 219 | college | GET | /api/platform/step-ins | 200 | REAL PASS | generic: 2xx |
| 220 | college | GET | /api/platform/security-policy | 200 | REAL PASS | generic: 2xx |
| 221 | college | PUT | /api/platform/security-policy | 0 | REAL FAILURE | no response within 30 s (timeout or connection error; re-check alone) |
| 222 | college | GET | /api/platform/security-policy/realm-sync/preview | 200 | REAL PASS | generic: 2xx |
| 223 | college | POST | /api/platform/security-policy/realm-sync | 422 | CORRECT REFUSAL | business rule REALM_SYNC_PREVIEW_REQUIRED |
| 224 | college | POST | /api/platform/security-policy/realm-sync/retry | 422 | CORRECT REFUSAL | business rule REALM_SYNC_RUN_REQUIRED |
| 225 | college | GET | /api/platform/incidents | 200 | REAL PASS | generic: 2xx |
| 226 | college | GET | /api/platform/security-incidents | 200 | REAL PASS | generic: 2xx |
| 227 | college | POST | /api/platform/incidents | 400 | TEST MISTAKE | 400 BAD_REQUEST: placeholder ID, bad payload or wrong route/method (needs real data) |
| 228 | college | POST | /api/platform/security-incidents | 400 | TEST MISTAKE | 400 BAD_REQUEST: placeholder ID, bad payload or wrong route/method (needs real data) |
| 229 | college | PATCH | /api/platform/incidents/{{incidentId}} | 400 | TEST MISTAKE | empty variable(s) incidentId: needs real data (was 400) |
| 230 | college | PATCH | /api/platform/security-incidents/{{dummyUuid}} | 400 | TEST MISTAKE | 400 TYPE_MISMATCH: placeholder ID, bad payload or wrong route/method (needs real data) |
| 231 | college | GET | /api/platform/support-tickets | 200 | REAL PASS | generic: 2xx |
| 232 | college | GET | /api/platform/support-tickets/{{ticketId}} | 400 | TEST MISTAKE | empty variable(s) ticketId: needs real data (was 400) |
| 233 | college | PATCH | /api/platform/support-tickets/{{ticketId}} | 400 | TEST MISTAKE | empty variable(s) ticketId: needs real data (was 400) |
| 234 | college | POST | /api/platform/support-tickets/{{ticketId}}/escalation | 400 | TEST MISTAKE | empty variable(s) ticketId: needs real data (was 400) |
| 235 | college | POST | /api/platform/support-sessions | 400 | TEST MISTAKE | unset variable(s): ticketId |
| 236 | college | DELETE | /api/platform/support-sessions/current | 404 | TEST MISTAKE | 404 NOT_FOUND: placeholder ID, bad payload or wrong route/method (needs real data) |
| 237 | college | GET | /api/platform/support-access-grants | 200 | REAL PASS | generic: 2xx |
| 238 | college | POST | /api/tenants/{{tenantId}}/support-tickets | 400 | TEST MISTAKE | 400 VALIDATION_FAILED: placeholder ID, bad payload or wrong route/method (needs real data) |
| 239 | college | GET | /api/tenants/{{tenantId}}/support-tickets | 200 | REAL PASS | generic: 2xx |
| 240 | college | POST | /api/tenants/{{tenantId}}/support-access-grants | 400 | TEST MISTAKE | 400 VALIDATION_FAILED: placeholder ID, bad payload or wrong route/method (needs real data) |
| 241 | college | POST | /api/tenants/{{tenantId}}/upgrade-requests | 201 | REAL PASS | generic: 2xx |
| 242 | college | GET | /api/tenants/{{tenantId}}/backup-status | 403 | CORRECT REFUSAL | action not granted: BACKUP_STATUS_VIEW |
| 243 | college | GET | /api/tenants/{{tenantId}}/branding | 200 | REAL PASS | generic: 2xx |
| 244 | college | GET | /api/tenants/{{tenantId}}/branding/logo | 404 | TEST MISTAKE | 404 NOT_FOUND: placeholder ID, bad payload or wrong route/method (needs real data) |
| 245 | college | GET | /api/platform/tenants/{{tenantId}}/usage | 200 | REAL PASS | generic: 2xx |
| 246 | college | GET | /api/platform/usage-counts | 200 | REAL PASS | generic: 2xx |
| 247 | college | GET | /api/tenants/{{tenantId}}/roles | 200 | REAL PASS | generic: 2xx |
| 248 | college | GET | /api/tenants/{{tenantId}}/users/{{userId}}/role-assignments | 200 | REAL PASS | generic: 2xx |
| 249 | college | POST | /api/tenants/{{tenantId}}/users/{{userId}}/role-assignments | 400 | TEST MISTAKE | 400 BAD_REQUEST: placeholder ID, bad payload or wrong route/method (needs real data) |
| 250 | college | POST | /api/tenants/{{tenantId}}/role-assignments/{{assignmentId}}/end | 400 | TEST MISTAKE | empty variable(s) assignmentId: needs real data (was 400) |
| 251 | college | GET | /api/tenants/{{tenantId}}/roles/{{roleDefinitionId}} | 400 | TEST MISTAKE | empty variable(s) roleDefinitionId: needs real data (was 400) |
| 252 | college | POST | /api/tenants/{{tenantId}}/roles | 400 | TEST MISTAKE | 400 BAD_REQUEST: placeholder ID, bad payload or wrong route/method (needs real data) |
| 253 | college | PATCH | /api/tenants/{{tenantId}}/roles/{{roleDefinitionId}} | 400 | TEST MISTAKE | empty variable(s) roleDefinitionId: needs real data (was 400) |
| 254 | college | POST | /api/tenants/{{tenantId}}/roles/{{roleDefinitionId}}/action-set | 400 | TEST MISTAKE | empty variable(s) roleDefinitionId: needs real data (was 400) |
| 255 | college | POST | /api/tenants/{{tenantId}}/roles/{{roleDefinitionId}}/retirement | 400 | TEST MISTAKE | empty variable(s) roleDefinitionId: needs real data (was 400) |
| 256 | college | POST | /api/tenants/{{tenantId}}/users | 404 | TEST MISTAKE | 404 NOT_FOUND: placeholder ID, bad payload or wrong route/method (needs real data) |
| 257 | college | POST | /api/tenants/{{tenantId}}/users/check | 200 | REAL PASS | generic: 2xx |
| 258 | college | POST | /api/tenants/{{tenantId}}/users/{{userId}}/deactivation | 400 | TEST MISTAKE | 400 VALIDATION_FAILED: placeholder ID, bad payload or wrong route/method (needs real data) |
| 259 | college | PATCH | /api/tenants/{{tenantId}}/users/{{userId}} | 400 | TEST MISTAKE | 400 VALIDATION_FAILED: placeholder ID, bad payload or wrong route/method (needs real data) |
| 260 | college | POST | /api/tenants/{{tenantId}}/users/{{userId}}/mfa-reset | 400 | TEST MISTAKE | 400 VALIDATION_FAILED: placeholder ID, bad payload or wrong route/method (needs real data) |
| 261 | college | POST | /api/tenants/{{tenantId}}/users/{{userId}}/password-reset | 400 | TEST MISTAKE | 400 VALIDATION_FAILED: placeholder ID, bad payload or wrong route/method (needs real data) |
| 262 | college | POST | /api/tenants/{{tenantId}}/users/{{userId}}/unlock | 400 | TEST MISTAKE | 400 VALIDATION_FAILED: placeholder ID, bad payload or wrong route/method (needs real data) |
| 263 | college | GET | /api/tenants/{{tenantId}}/users | 200 | REAL PASS | generic: 2xx |
| 264 | college | GET | /api/tenants/{{tenantId}}/users/{{userId}} | 200 | REAL PASS | generic: 2xx |
| 265 | college | GET | /api/tenants/{{tenantId}}/rolldown-map | 403 | CORRECT REFUSAL | action not granted: ROLLDOWN_VIEW |
| 266 | college | GET | /api/tenants/{{tenantId}}/rolldown/map | 403 | CORRECT REFUSAL | action not granted: ROLLDOWN_VIEW |
| 267 | college | GET | /api/tenants/{{tenantId}}/rolldown-overrides | 403 | CORRECT REFUSAL | action not granted: ROLLDOWN_VIEW |
| 268 | college | GET | /api/tenants/{{tenantId}}/rolldown/overrides | 403 | CORRECT REFUSAL | action not granted: ROLLDOWN_VIEW |
| 269 | college | POST | /api/tenants/{{tenantId}}/rolldown-overrides | 403 | CORRECT REFUSAL | action not granted: ROLLDOWN_OVERRIDE_SET |
| 270 | college | POST | /api/tenants/{{tenantId}}/rolldown/overrides | 403 | CORRECT REFUSAL | action not granted: ROLLDOWN_OVERRIDE_SET |
| 271 | college | POST | /api/tenants/{{tenantId}}/rolldown-overrides/{{dummyUuid}}/revoke | 400 | TEST MISTAKE | 400 TYPE_MISMATCH: placeholder ID, bad payload or wrong route/method (needs real data) |
| 272 | college | POST | /api/tenants/{{tenantId}}/rolldown-overrides/{{dummyUuid}}/revocation | 400 | TEST MISTAKE | 400 TYPE_MISMATCH: placeholder ID, bad payload or wrong route/method (needs real data) |
| 273 | college | POST | /api/tenants/{{tenantId}}/rolldown/overrides/{{dummyUuid}}/revocation | 400 | TEST MISTAKE | 400 TYPE_MISMATCH: placeholder ID, bad payload or wrong route/method (needs real data) |
| 274 | college | DELETE | /api/tenants/{{tenantId}}/rolldown-overrides/{{dummyUuid}} | 400 | TEST MISTAKE | 400 TYPE_MISMATCH: placeholder ID, bad payload or wrong route/method (needs real data) |
| 275 | college | GET | /api/me/profile | 200 | REAL PASS | generic: 2xx |
| 276 | college | GET | /api/tenants/{{tenantId}}/me/profile | 200 | REAL PASS | generic: 2xx |
| 277 | college | PATCH | /api/me/profile | 200 | REAL PASS | generic: 2xx |
| 278 | college | PATCH | /api/tenants/{{tenantId}}/me/profile | 200 | REAL PASS | generic: 2xx |
| 279 | college | POST | /api/me/profile/photo | 415 | TEST MISTAKE | 415 UNSUPPORTED_MEDIA_TYPE: placeholder ID, bad payload or wrong route/method (needs real data) |
| 280 | college | POST | /api/tenants/{{tenantId}}/me/profile/photo | 415 | TEST MISTAKE | 415 UNSUPPORTED_MEDIA_TYPE: placeholder ID, bad payload or wrong route/method (needs real data) |
| 281 | college | GET | /api/me/profile/photo | 404 | TEST MISTAKE | 404 NOT_FOUND: placeholder ID, bad payload or wrong route/method (needs real data) |
| 282 | college | GET | /api/tenants/{{tenantId}}/me/profile/photo | 404 | TEST MISTAKE | 404 NOT_FOUND: placeholder ID, bad payload or wrong route/method (needs real data) |
| 283 | college | GET | /api/tenants/{{tenantId}}/me/notifications | 200 | REAL PASS | generic: 2xx |
| 284 | college | GET | /api/tenants/{{tenantId}}/me/notifications/summary | 200 | REAL PASS | generic: 2xx |
| 285 | college | POST | /api/tenants/{{tenantId}}/me/notifications/{{dummyUuid}}/read | 404 | TEST MISTAKE | 404 NOT_FOUND: placeholder ID, bad payload or wrong route/method (needs real data) |
| 286 | college | POST | /api/tenants/{{tenantId}}/me/notifications/read-all | 204 | REAL PASS | generic: 2xx |
| 287 | college | GET | /api/tenants/{{tenantId}}/me/leave-balances | 404 | TEST MISTAKE | 404 NOT_FOUND: placeholder ID, bad payload or wrong route/method (needs real data) |
| 288 | college | GET | /api/tenants/{{tenantId}}/me/leave-requests | 200 | REAL PASS | generic: 2xx |
| 289 | college | GET | /api/tenants/{{tenantId}}/notices | 200 | REAL PASS | generic: 2xx |
| 290 | college | GET | /api/me/sessions | 200 | REAL PASS | generic: 2xx |
| 291 | college | GET | /api/tenants/{{tenantId}}/me/devices | 200 | REAL PASS | generic: 2xx |
| 292 | college | DELETE | /api/tenants/{{tenantId}}/me/devices/{{{deviceSessionId}}} | 404 | TEST MISTAKE | empty variable(s) deviceSessionId: needs real data (was 404) |
| 293 | college | POST | /api/tenants/{{tenantId}}/me/devices/{{{deviceSessionId}}}/revocation | 404 | TEST MISTAKE | empty variable(s) deviceSessionId: needs real data (was 404) |
| 294 | college | POST | /api/tenants/{{tenantId}}/me/devices/push-subscriptions | 204 | REAL PASS | generic: 2xx |
| 295 | college | POST | /api/tenants/{{tenantId}}/me/devices/me/push-subscriptions | 204 | REAL PASS | generic: 2xx |
| 296 | college | GET | /api/tenants/{{tenantId}}/me | 200 | REAL PASS | generic: 2xx |
| 297 | college | GET | /api/me | 200 | REAL PASS | generic: 2xx |
| 298 | college | GET | /api/tenants/{{tenantId}}/me/permissions | 200 | REAL PASS | generic: 2xx |
| 299 | college | GET | /api/me/permissions | 200 | REAL PASS | generic: 2xx |
| 300 | college | POST | /api/tenants/{{tenantId}}/me/active-role | 400 | TEST MISTAKE | 400 VALIDATION_FAILED: placeholder ID, bad payload or wrong route/method (needs real data) |
| 301 | college | POST | /api/me/active-role | 400 | TEST MISTAKE | 400 VALIDATION_FAILED: placeholder ID, bad payload or wrong route/method (needs real data) |
| 302 | college | PUT | /api/tenants/{{tenantId}}/me/dashboard-preferences | 200 | REAL PASS | generic: 2xx |
| 303 | college | PUT | /api/me/dashboard-preferences | 200 | REAL PASS | generic: 2xx |
| 304 | college | GET | /api/tenants/{{tenantId}}/institutions/{{institutionId}}/term-locks | 403 | CORRECT REFUSAL | action not granted: TERM_LOCK |
| 305 | college | GET | /api/tenants/{{tenantId}}/term-locks | 403 | CORRECT REFUSAL | action not granted: TERM_LOCK |
| 306 | college | POST | /api/tenants/{{tenantId}}/institutions/{{institutionId}}/term-locks | 403 | CORRECT REFUSAL | action not granted: TERM_LOCK |
| 307 | college | POST | /api/tenants/{{tenantId}}/institutions/{{institutionId}}/term-locks/{{dummyUuid}}/unlocks | 400 | TEST MISTAKE | 400 TYPE_MISMATCH: placeholder ID, bad payload or wrong route/method (needs real data) |
| 308 | college | POST | /api/tenants/{{tenantId}}/term-locks/{{dummyUuid}}/unlocks | 400 | TEST MISTAKE | 400 TYPE_MISMATCH: placeholder ID, bad payload or wrong route/method (needs real data) |
| 309 | college | GET | /api/tenants/{{tenantId}}/institutions/{{institutionId}}/departments/{{departmentId}} | 200 | REAL PASS | generic: 2xx |
| 310 | college | PUT | /api/tenants/{{tenantId}}/institutions/{{institutionId}}/departments/{{departmentId}} | 409 | CORRECT REFUSAL | business rule VERSION_CONFLICT |
| 311 | college | DELETE | /api/tenants/{{tenantId}}/institutions/{{institutionId}}/departments/{{departmentId}} | 409 | CORRECT REFUSAL | business rule VERSION_CONFLICT |
| 312 | college | GET | /api/tenants/{{tenantId}}/institutions/{{institutionId}}/programs/{{programId}} | 200 | REAL PASS | generic: 2xx |
| 313 | college | PUT | /api/tenants/{{tenantId}}/institutions/{{institutionId}}/programs/{{programId}} | 409 | CORRECT REFUSAL | business rule VERSION_CONFLICT |
| 314 | college | DELETE | /api/tenants/{{tenantId}}/institutions/{{institutionId}}/programs/{{programId}} | 409 | CORRECT REFUSAL | business rule VERSION_CONFLICT |
| 315 | college | GET | /api/tenants/{{tenantId}}/institutions/{{institutionId}}/academic-sessions/{{dummyUuid}} | 200 | REAL PASS | generic: 2xx |
| 316 | college | GET | /api/tenants/{{tenantId}}/institutions/{{institutionId}}/programs/{{programId}}/curriculum-versions | 200 | REAL PASS | generic: 2xx |
| 317 | college | POST | /api/tenants/{{tenantId}}/institutions/{{institutionId}}/programs/{{programId}}/curriculum-versions | 201 | REAL PASS | generic: 2xx |
| 318 | college | GET | /api/tenants/{{tenantId}}/institutions/{{institutionId}}/programs/{{programId}}/curriculum-versions/{{dummyUuid}} | 400 | TEST MISTAKE | 400 TYPE_MISMATCH: placeholder ID, bad payload or wrong route/method (needs real data) |
| 319 | college | GET | /api/tenants/{{tenantId}}/students | 200 | REAL PASS | generic: 2xx |
| 320 | college | GET | /api/tenants/{{tenantId}}/students/{{studentId}}/profile | 400 | BLOCKED BY BUG | needs studentId which a F2 (students cannot be created: audit guard) bug prevents (was 400) |
| 321 | college | PATCH | /api/tenants/{{tenantId}}/students/{{studentId}}/profile | 400 | BLOCKED BY BUG | needs studentId which a F2 (students cannot be created: audit guard) bug prevents (was 400) |
| 322 | college | GET | /api/tenants/{{tenantId}}/students/{{studentId}}/notes | 400 | BLOCKED BY BUG | needs studentId which a F2 (students cannot be created: audit guard) bug prevents (was 400) |
| 323 | college | POST | /api/tenants/{{tenantId}}/students/{{studentId}}/notes | 400 | BLOCKED BY BUG | needs studentId which a F2 (students cannot be created: audit guard) bug prevents (was 400) |
| 324 | college | GET | /api/tenants/{{tenantId}}/students/{{studentId}}/legal-holds | 400 | BLOCKED BY BUG | needs studentId which a F2 (students cannot be created: audit guard) bug prevents (was 400) |
| 325 | college | GET | /api/tenants/{{tenantId}}/students/{{studentId}}/guardian-preferences | 400 | BLOCKED BY BUG | needs studentId which a F2 (students cannot be created: audit guard) bug prevents (was 400) |
| 326 | college | PATCH | /api/tenants/{{tenantId}}/students/{{studentId}}/guardian-links/{{guardianLinkId}}/preferences | 400 | BLOCKED BY BUG | needs studentId,guardianLinkId which a F2 (students cannot be created: audit guard) bug prevents (was 400) |
| 327 | college | GET | /api/tenants/{{tenantId}}/institutions/{{institutionId}}/appraisals/cycles | 403 | CORRECT REFUSAL | action not granted: STAFF_APPRAISAL_VIEW |
| 328 | college | POST | /api/tenants/{{tenantId}}/institutions/{{institutionId}}/appraisals/cycles | 403 | CORRECT REFUSAL | action not granted: STAFF_APPRAISAL_CYCLE_MANAGE |
| 329 | college | PATCH | /api/tenants/{{tenantId}}/appraisals/cycles/{{dummyUuid}}/status | 400 | TEST MISTAKE | 400 TYPE_MISMATCH: placeholder ID, bad payload or wrong route/method (needs real data) |
| 330 | college | GET | /api/tenants/{{tenantId}}/appraisals/cycles/{{dummyUuid}}/submissions | 400 | TEST MISTAKE | 400 TYPE_MISMATCH: placeholder ID, bad payload or wrong route/method (needs real data) |
| 331 | college | POST | /api/tenants/{{tenantId}}/appraisals/cycles/{{dummyUuid}}/self-evaluation | 400 | TEST MISTAKE | 400 TYPE_MISMATCH: placeholder ID, bad payload or wrong route/method (needs real data) |
| 332 | college | POST | /api/tenants/{{tenantId}}/appraisals/submissions/{{dummyUuid}}/peer-reviews | 404 | TEST MISTAKE | 404 NOT_FOUND: placeholder ID, bad payload or wrong route/method (needs real data) |
| 333 | college | POST | /api/tenants/{{tenantId}}/appraisals/submissions/{{dummyUuid}}/hod-score | 404 | TEST MISTAKE | 404 NOT_FOUND: placeholder ID, bad payload or wrong route/method (needs real data) |
| 334 | college | POST | /api/tenants/{{tenantId}}/appraisals/submissions/{{dummyUuid}}/principal-review | 404 | TEST MISTAKE | 404 NOT_FOUND: placeholder ID, bad payload or wrong route/method (needs real data) |
| 335 | college | GET | /api/tenants/{{tenantId}}/institutions/{{institutionId}}/leave-types | 200 | REAL PASS | generic: 2xx |
| 336 | college | POST | /api/tenants/{{tenantId}}/institutions/{{institutionId}}/leave-types | 422 | CORRECT REFUSAL | business rule LEAVE_TYPE_CODE_EXISTS |
| 337 | college | GET | /api/tenants/{{tenantId}}/staff/{{staffId}}/leave-balances | 401 | BLOCKED BY BUG | needs staffId which a F4 (college admin cannot create staff) bug prevents (was 401) |
| 338 | college | POST | /api/tenants/{{tenantId}}/staff/{{staffId}}/leave-balances | 401 | BLOCKED BY BUG | needs staffId which a F4 (college admin cannot create staff) bug prevents (was 401) |
| 339 | college | POST | /api/tenants/{{tenantId}}/staff-leave/requests/{{dummyUuid}}/confirm-loss-of-pay | 404 | TEST MISTAKE | 404 NOT_FOUND: placeholder ID, bad payload or wrong route/method (needs real data) |
| 340 | college | POST | /api/tenants/{{tenantId}}/staff-leave/requests/{{dummyUuid}}/cancel-final | 404 | TEST MISTAKE | 404 NOT_FOUND: placeholder ID, bad payload or wrong route/method (needs real data) |
| 341 | college | GET | /api/tenants/{{tenantId}}/admissions/cycles | 200 | REAL PASS | generic: 2xx |
| 342 | college | POST | /api/tenants/{{tenantId}}/admissions/cycles | 201 | REAL PASS | generic: 2xx |
| 343 | college | PUT | /api/tenants/{{tenantId}}/admissions/cycles/{{dummyUuid}} | 400 | TEST MISTAKE | 400 TYPE_MISMATCH: placeholder ID, bad payload or wrong route/method (needs real data) |
| 344 | college | GET | /api/tenants/{{tenantId}}/admissions/applications/mine | 200 | REAL PASS | generic: 2xx |
| 345 | college | GET | /api/tenants/{{tenantId}}/admissions/scrutiny | 403 | CORRECT REFUSAL | action not granted: APPLICATION_VERIFY |
| 346 | college | GET | /api/tenants/{{tenantId}}/admissions/cycles/{{dummyUuid}}/merit-lists | 400 | TEST MISTAKE | 400 TYPE_MISMATCH: placeholder ID, bad payload or wrong route/method (needs real data) |
| 347 | college | POST | /api/tenants/{{tenantId}}/admissions/cycles/{{dummyUuid}}/merit-lists | 400 | TEST MISTAKE | 400 TYPE_MISMATCH: placeholder ID, bad payload or wrong route/method (needs real data) |
| 348 | college | GET | /api/tenants/{{tenantId}}/admissions/cycles/{{dummyUuid}}/seat-allotments | 400 | TEST MISTAKE | 400 TYPE_MISMATCH: placeholder ID, bad payload or wrong route/method (needs real data) |
| 349 | college | DELETE | /api/me/sessions/current | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 350 | college | DELETE | /api/tenants/{{tenantId}}/me/devices/current | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 351 | college | DELETE | /api/me/sessions/{{{deviceSessionId}}} | 401 | TEST MISTAKE | empty variable(s) deviceSessionId: needs real data (was 401) |
| 352 | college | POST | /api/me/sessions/{{{deviceSessionId}}}/revocation | 401 | TEST MISTAKE | empty variable(s) deviceSessionId: needs real data (was 401) |
| 353 | college | POST | /api/me/sessions/revocation | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 354 | college | POST | /api/tenants/{{tenantId}}/me/devices/revocation | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 355 | college | POST | /api/me/sessions/push-subscriptions | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 356 | college | POST | /api/auth/logout | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 357 | college | GET | /api/tenants/{{tenantId}}/library/fine-policy | 400 | TEST MISTAKE | 400 VALIDATION_FAILED: placeholder ID, bad payload or wrong route/method (needs real data) |
| 358 | college | PUT | /api/tenants/{{tenantId}}/library/fine-policy | 422 | CORRECT REFUSAL | business rule INVALID_FINE_POLICY |
| 359 | college | GET | /api/tenants/{{tenantId}}/library/reservations | 400 | TEST MISTAKE | 400 VALIDATION_FAILED: placeholder ID, bad payload or wrong route/method (needs real data) |
| 360 | college | POST | /api/tenants/{{tenantId}}/library/reservations | 403 | CORRECT REFUSAL | action not granted: RESERVATION_MANAGE |
| 361 | college | POST | /api/tenants/{{tenantId}}/library/fines/{{fineId}}/pay | 400 | TEST MISTAKE | empty variable(s) fineId: needs real data (was 400) |
| 362 | college | POST | /api/tenants/{{tenantId}}/library/copies/{{copyId}}/withdraw | 400 | TEST MISTAKE | empty variable(s) copyId: needs real data (was 400) |
| 363 | college | POST | /api/tenants/{{tenantId}}/library/circulations/{{id}}/return | 400 | TEST MISTAKE | empty variable(s) id: needs real data (was 400) |
| 364 | college | GET | /api/tenants/{{tenantId}}/library/circulations | 400 | TEST MISTAKE | 400 VALIDATION_FAILED: placeholder ID, bad payload or wrong route/method (needs real data) |
| 365 | college | POST | /api/tenants/{{tenantId}}/library/circulations | 403 | CORRECT REFUSAL | action not granted: BOOK_ISSUE_RETURN |
| 366 | college | GET | /api/tenants/{{tenantId}}/library/catalog/{{bookId}}/copies | 400 | TEST MISTAKE | empty variable(s) bookId: needs real data (was 400) |
| 367 | college | POST | /api/tenants/{{tenantId}}/library/catalog/{{bookId}}/copies | 400 | TEST MISTAKE | empty variable(s) bookId: needs real data (was 400) |
| 368 | college | GET | /api/tenants/{{tenantId}}/library/catalog | 400 | TEST MISTAKE | 400 VALIDATION_FAILED: placeholder ID, bad payload or wrong route/method (needs real data) |
| 369 | college | POST | /api/tenants/{{tenantId}}/library/catalog | 403 | CORRECT REFUSAL | action not granted: CATALOG_MANAGE |
| 370 | college | GET | /api/tenants/{{tenantId}}/library/fines | 400 | TEST MISTAKE | 400 VALIDATION_FAILED: placeholder ID, bad payload or wrong route/method (needs real data) |
| 371 | college | PUT | /api/tenants/{{tenantId}}/institutions/{{institutionId}} | 400 | TEST MISTAKE | 400 VALIDATION_FAILED: placeholder ID, bad payload or wrong route/method (needs real data) |
| 372 | college | POST | /api/tenants/{{tenantId}}/institutions/{{institutionId}}/academic-sessions/{{academicSessionId}}/current | 200 | REAL PASS | generic: 2xx |
| 373 | college | GET | /api/tenants/{{tenantId}}/institutions/hierarchy | 403 | REAL FAILURE | F4: college admin lacks INSTITUTION_CREATE_DRAFT (owner: must be granted) |
| 374 | college | GET | /api/tenants/{{tenantId}}/classes/{{classId}} | 400 | TEST MISTAKE | empty variable(s) classId: needs real data (was 400) |
| 375 | college | GET | /api/tenants/{{tenantId}}/governance/department-equipment-clearances | 400 | TEST MISTAKE | 400 VALIDATION_FAILED: placeholder ID, bad payload or wrong route/method (needs real data) |
| 376 | college | PUT | /api/tenants/{{tenantId}}/governance/department-equipment-clearances | 404 | TEST MISTAKE | 404 NOT_FOUND: placeholder ID, bad payload or wrong route/method (needs real data) |
| 377 | college | PUT | /api/tenants/{{tenantId}}/documents/id-cards/templates/{{templateId}} | 400 | TEST MISTAKE | empty variable(s) templateId: needs real data (was 400) |
| 378 | college | GET | /api/tenants/{{tenantId}}/documents/id-cards/templates | 400 | TEST MISTAKE | 400 VALIDATION_FAILED: placeholder ID, bad payload or wrong route/method (needs real data) |
| 379 | college | POST | /api/tenants/{{tenantId}}/documents/id-cards/templates | 400 | TEST MISTAKE | 400 VALIDATION_FAILED: placeholder ID, bad payload or wrong route/method (needs real data) |
| 380 | college | POST | /api/tenants/{{tenantId}}/documents/id-cards/replacements/{{replacementId}}/decision | 400 | TEST MISTAKE | empty variable(s) replacementId: needs real data (was 400) |
| 381 | college | POST | /api/tenants/{{tenantId}}/documents/id-cards/print/pdf | 500 | REAL FAILURE | 500 INTERNAL_ERROR on an empty/invalid request body (should be 400 validation, not 500) |
| 382 | college | POST | /api/tenants/{{tenantId}}/documents/id-cards/issuances/{{issuanceId}}/revoke | 400 | TEST MISTAKE | empty variable(s) issuanceId: needs real data (was 400) |
| 383 | college | POST | /api/tenants/{{tenantId}}/documents/id-cards/issuances/{{issuanceId}}/replacements | 400 | TEST MISTAKE | empty variable(s) issuanceId: needs real data (was 400) |
| 384 | college | GET | /api/tenants/{{tenantId}}/documents/id-cards/issuances | 400 | TEST MISTAKE | 400 VALIDATION_FAILED: placeholder ID, bad payload or wrong route/method (needs real data) |
| 385 | college | POST | /api/tenants/{{tenantId}}/documents/id-cards/issuances | 400 | TEST MISTAKE | 400 VALIDATION_FAILED: placeholder ID, bad payload or wrong route/method (needs real data) |
| 386 | college | GET | /api/tenants/{{tenantId}}/documents/id-cards/replacements | 400 | TEST MISTAKE | 400 VALIDATION_FAILED: placeholder ID, bad payload or wrong route/method (needs real data) |
| 387 | college | GET | /api/tenants/{{tenantId}}/documents/id-cards/issuances/{{issuanceId}}/print.svg | 500 | REAL FAILURE | 500 INTERNAL_ERROR when the path id is not a real UUID (should be 400/404, not 500) |
| 388 | college | PUT | /api/tenants/{{tenantId}}/academic/timetable/slots/{{slotId}} | 400 | TEST MISTAKE | empty variable(s) slotId: needs real data (was 400) |
| 389 | college | DELETE | /api/tenants/{{tenantId}}/academic/timetable/slots/{{slotId}} | 400 | TEST MISTAKE | empty variable(s) slotId: needs real data (was 400) |
| 390 | college | PUT | /api/tenants/{{tenantId}}/timetable/slots/{{slotId}} | 400 | TEST MISTAKE | empty variable(s) slotId: needs real data (was 400) |
| 391 | college | DELETE | /api/tenants/{{tenantId}}/timetable/slots/{{slotId}} | 400 | TEST MISTAKE | empty variable(s) slotId: needs real data (was 400) |
| 392 | college | POST | /api/tenants/{{tenantId}}/timetable/slots/{{slotId}}/publish | 400 | TEST MISTAKE | empty variable(s) slotId: needs real data (was 400) |
| 393 | college | POST | /api/tenants/{{tenantId}}/academic/timetable/slots/{{slotId}}/publish | 400 | TEST MISTAKE | empty variable(s) slotId: needs real data (was 400) |
| 394 | college | POST | /api/tenants/{{tenantId}}/timetable/slots/{{slotId}}/meeting-link | 400 | TEST MISTAKE | empty variable(s) slotId: needs real data (was 400) |
| 395 | college | POST | /api/tenants/{{tenantId}}/academic/timetable/slots/{{slotId}}/meeting-link | 400 | TEST MISTAKE | empty variable(s) slotId: needs real data (was 400) |
| 396 | college | GET | /api/tenants/{{tenantId}}/academic/timetable/slots | 400 | TEST MISTAKE | 400 VALIDATION_FAILED: placeholder ID, bad payload or wrong route/method (needs real data) |
| 397 | college | POST | /api/tenants/{{tenantId}}/academic/timetable/slots | 404 | TEST MISTAKE | 404 NOT_FOUND: placeholder ID, bad payload or wrong route/method (needs real data) |
| 398 | college | GET | /api/tenants/{{tenantId}}/timetable/slots | 400 | TEST MISTAKE | 400 VALIDATION_FAILED: placeholder ID, bad payload or wrong route/method (needs real data) |
| 399 | college | POST | /api/tenants/{{tenantId}}/timetable/slots | 404 | TEST MISTAKE | 404 NOT_FOUND: placeholder ID, bad payload or wrong route/method (needs real data) |
| 400 | college | GET | /api/tenants/{{tenantId}}/academic/timetable/rooms | 400 | TEST MISTAKE | 400 VALIDATION_FAILED: placeholder ID, bad payload or wrong route/method (needs real data) |
| 401 | college | POST | /api/tenants/{{tenantId}}/academic/timetable/rooms | 400 | TEST MISTAKE | 400 VALIDATION_FAILED: placeholder ID, bad payload or wrong route/method (needs real data) |
| 402 | college | GET | /api/tenants/{{tenantId}}/timetable/rooms | 400 | TEST MISTAKE | 400 VALIDATION_FAILED: placeholder ID, bad payload or wrong route/method (needs real data) |
| 403 | college | POST | /api/tenants/{{tenantId}}/timetable/rooms | 400 | TEST MISTAKE | 400 VALIDATION_FAILED: placeholder ID, bad payload or wrong route/method (needs real data) |
| 404 | college | POST | /api/tenants/{{tenantId}}/academic/timetable/meeting-link-access | 403 | CORRECT REFUSAL | refused 403 ONLINE_SESSION_ACCESS_DENIED |
| 405 | college | POST | /api/tenants/{{tenantId}}/timetable/meeting-link-access | 403 | CORRECT REFUSAL | refused 403 ONLINE_SESSION_ACCESS_DENIED |
| 406 | college | GET | /api/tenants/{{tenantId}}/timetable | 400 | TEST MISTAKE | 400 VALIDATION_FAILED: placeholder ID, bad payload or wrong route/method (needs real data) |
| 407 | college | GET | /api/tenants/{{tenantId}}/academic/timetable | 400 | TEST MISTAKE | 400 VALIDATION_FAILED: placeholder ID, bad payload or wrong route/method (needs real data) |
| 408 | college | GET | /api/tenants/{{tenantId}}/academic/attendance/thresholds | 400 | TEST MISTAKE | 400 VALIDATION_FAILED: placeholder ID, bad payload or wrong route/method (needs real data) |
| 409 | college | PUT | /api/tenants/{{tenantId}}/academic/attendance/thresholds | 422 | CORRECT REFUSAL | business rule BUSINESS_RULE_VIOLATION |
| 410 | college | GET | /api/tenants/{{tenantId}}/attendance/thresholds | 400 | TEST MISTAKE | 400 VALIDATION_FAILED: placeholder ID, bad payload or wrong route/method (needs real data) |
| 411 | college | PUT | /api/tenants/{{tenantId}}/attendance/thresholds | 422 | CORRECT REFUSAL | business rule BUSINESS_RULE_VIOLATION |
| 412 | college | POST | /api/tenants/{{tenantId}}/attendance/sessions | 400 | TEST MISTAKE | 400 VALIDATION_FAILED: placeholder ID, bad payload or wrong route/method (needs real data) |
| 413 | college | POST | /api/tenants/{{tenantId}}/academic/attendance/sessions | 400 | TEST MISTAKE | 400 VALIDATION_FAILED: placeholder ID, bad payload or wrong route/method (needs real data) |
| 414 | college | POST | /api/tenants/{{tenantId}}/academic/attendance/entries | 400 | TEST MISTAKE | 400 VALIDATION_FAILED: placeholder ID, bad payload or wrong route/method (needs real data) |
| 415 | college | POST | /api/tenants/{{tenantId}}/attendance/entries | 400 | TEST MISTAKE | 400 VALIDATION_FAILED: placeholder ID, bad payload or wrong route/method (needs real data) |
| 416 | college | GET | /api/tenants/{{tenantId}}/attendance/subject-groups/{{groupId}}/roster | 400 | TEST MISTAKE | empty variable(s) groupId: needs real data (was 400) |
| 417 | college | GET | /api/tenants/{{tenantId}}/academic/attendance/subject-groups/{{groupId}}/roster | 400 | TEST MISTAKE | empty variable(s) groupId: needs real data (was 400) |
| 418 | college | GET | /api/tenants/{{tenantId}}/attendance/sections/{{sectionId}}/roster | 400 | TEST MISTAKE | 400 VALIDATION_FAILED: placeholder ID, bad payload or wrong route/method (needs real data) |
| 419 | college | GET | /api/tenants/{{tenantId}}/academic/attendance/sections/{{sectionId}}/roster | 400 | TEST MISTAKE | 400 VALIDATION_FAILED: placeholder ID, bad payload or wrong route/method (needs real data) |
| 420 | college | GET | /api/tenants/{{tenantId}}/academic/attendance/register | 400 | TEST MISTAKE | 400 VALIDATION_FAILED: placeholder ID, bad payload or wrong route/method (needs real data) |
| 421 | college | GET | /api/tenants/{{tenantId}}/attendance/register | 400 | TEST MISTAKE | 400 VALIDATION_FAILED: placeholder ID, bad payload or wrong route/method (needs real data) |
| 422 | college | GET | /api/tenants/{{tenantId}}/attendance/enrollments/{{enrollmentId}}/percentage | 400 | TEST MISTAKE | empty variable(s) enrollmentId: needs real data (was 400) |
| 423 | college | GET | /api/tenants/{{tenantId}}/academic/attendance/enrollments/{{enrollmentId}}/percentage | 400 | TEST MISTAKE | empty variable(s) enrollmentId: needs real data (was 400) |
| 424 | college | GET | /api/tenants/{{tenantId}}/academic/attendance/enrollments/{{enrollmentId}}/eligibility | 400 | TEST MISTAKE | empty variable(s) enrollmentId: needs real data (was 400) |
| 425 | college | GET | /api/tenants/{{tenantId}}/attendance/enrollments/{{enrollmentId}}/eligibility | 400 | TEST MISTAKE | empty variable(s) enrollmentId: needs real data (was 400) |
| 426 | college | GET | /api/tenants/{{tenantId}}/attendance/eligibility/{{enrollmentId}} | 400 | TEST MISTAKE | empty variable(s) enrollmentId: needs real data (was 400) |
| 427 | college | GET | /api/tenants/{{tenantId}}/academic/attendance/eligibility/{{enrollmentId}} | 400 | TEST MISTAKE | empty variable(s) enrollmentId: needs real data (was 400) |
| 428 | college | GET | /api/tenants/{{tenantId}}/academic-sessions/{{sessionId}} | 400 | TEST MISTAKE | empty variable(s) sessionId: needs real data (was 400) |
| 429 | college | PUT | /api/tenants/{{tenantId}}/academic-sessions/{{sessionId}} | 400 | TEST MISTAKE | empty variable(s) sessionId: needs real data (was 400) |
| 430 | college | GET | /api/platform/subscriptions/plans/{{planId}}/components | 401 | TEST MISTAKE | empty variable(s) planId: needs real data (was 401) |
| 431 | college | PUT | /api/platform/subscriptions/plans/{{planId}}/components | 401 | TEST MISTAKE | empty variable(s) planId: needs real data (was 401) |
| 432 | college | PUT | /api/platform/subscriptions/catalog/{{itemId}} | 401 | TEST MISTAKE | empty variable(s) itemId: needs real data (was 401) |
| 433 | college | POST | /api/platform/subscriptions/quote | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 434 | college | GET | /api/platform/subscriptions/catalog | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 435 | college | POST | /api/platform/subscriptions/catalog | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 436 | college | POST | /api/platform/subscriptions/addon-requests/{{addonId}}/reject | 401 | TEST MISTAKE | empty variable(s) addonId: needs real data (was 401) |
| 437 | college | POST | /api/platform/subscriptions/addon-requests/{{addonId}}/invoice | 401 | TEST MISTAKE | empty variable(s) addonId: needs real data (was 401) |
| 438 | college | POST | /api/platform/subscriptions/addon-requests/{{addonId}}/approve | 401 | TEST MISTAKE | empty variable(s) addonId: needs real data (was 401) |
| 439 | college | GET | /api/platform/subscriptions/addon-requests | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 440 | college | PUT | /api/platform/releases/{{id}} | 401 | TEST MISTAKE | empty variable(s) id: needs real data (was 401) |
| 441 | college | PATCH | /api/platform/releases/{{id}} | 401 | TEST MISTAKE | empty variable(s) id: needs real data (was 401) |
| 442 | college | PUT | /api/platform/landing/testimonials/{{testimonialId}} | 401 | TEST MISTAKE | empty variable(s) testimonialId: needs real data (was 401) |
| 443 | college | DELETE | /api/platform/landing/testimonials/{{testimonialId}} | 401 | TEST MISTAKE | empty variable(s) testimonialId: needs real data (was 401) |
| 444 | college | PUT | /api/platform/landing/config | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 445 | college | POST | /api/platform/landing/testimonials/reorder | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 446 | college | POST | /api/platform/landing/testimonials | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 447 | college | POST | /api/platform/landing/media | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 448 | college | PATCH | /api/platform/landing/enquiries/{{enquiryId}} | 401 | TEST MISTAKE | empty variable(s) enquiryId: needs real data (was 401) |
| 449 | college | PATCH | /api/platform/landing/directory/{{tenantId}} | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 450 | college | GET | /api/platform/landing/enquiries | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 451 | college | GET | /api/platform/landing | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 452 | college | POST | /api/webhooks/payments/{{tenantId}}/stripe | 422 | CORRECT REFUSAL | business rule WEBHOOK_IDENTITY_INVALID |
| 453 | college | POST | /api/webhooks/payments/{{tenantId}}/razorpay | 422 | CORRECT REFUSAL | business rule WEBHOOK_IDENTITY_INVALID |
| 454 | college | POST | /api/tenants/{{tenantId}}/transport/routes/{{routeId}}/cancel | 400 | TEST MISTAKE | empty variable(s) routeId: needs real data (was 400) |
| 455 | college | GET | /api/tenants/{{tenantId}}/transport/routes | 400 | TEST MISTAKE | 400 VALIDATION_FAILED: placeholder ID, bad payload or wrong route/method (needs real data) |
| 456 | college | POST | /api/tenants/{{tenantId}}/transport/routes | 400 | TEST MISTAKE | 400 BAD_REQUEST: placeholder ID, bad payload or wrong route/method (needs real data) |
| 457 | college | POST | /api/tenants/{{tenantId}}/transport/allocations/{{allocationId}}/cancel | 400 | TEST MISTAKE | empty variable(s) allocationId: needs real data (was 400) |
| 458 | college | GET | /api/tenants/{{tenantId}}/transport/allocations | 400 | TEST MISTAKE | 400 VALIDATION_FAILED: placeholder ID, bad payload or wrong route/method (needs real data) |
| 459 | college | POST | /api/tenants/{{tenantId}}/transport/allocations | 422 | CORRECT REFUSAL | business rule TRANSPORT_STOP_OUT_OF_ROUTE |
| 460 | college | GET | /api/tenants/{{tenantId}}/transport/routes/{{routeId}}/stops | 400 | TEST MISTAKE | empty variable(s) routeId: needs real data (was 400) |
| 461 | college | POST | /api/tenants/{{tenantId}}/support-access-grants/{{grantId}}/withdrawal | 400 | TEST MISTAKE | empty variable(s) grantId: needs real data (was 400) |
| 462 | college | POST | /api/tenants/{{tenantId}}/support-access-grants/{{grantId}}/withdraw | 400 | TEST MISTAKE | empty variable(s) grantId: needs real data (was 400) |
| 463 | college | GET | /api/tenants/{{tenantId}}/support-access-grants | 200 | REAL PASS | generic: 2xx |
| 464 | college | GET | /api/tenants/{{tenantId}}/subscription/addon-requests | 403 | CORRECT REFUSAL | action not granted: SUBSCRIPTION_ADDON_REQUEST |
| 465 | college | POST | /api/tenants/{{tenantId}}/subscription/addon-requests | 403 | CORRECT REFUSAL | action not granted: SUBSCRIPTION_ADDON_REQUEST |
| 466 | college | GET | /api/tenants/{{tenantId}}/promotion-runs | 200 | REAL PASS | generic: 2xx |
| 467 | college | POST | /api/tenants/{{tenantId}}/payments/offline | 422 | CORRECT REFUSAL | business rule OFFLINE_PAYMENT_METHOD_INVALID |
| 468 | college | POST | /api/tenants/{{tenantId}}/payments/checkout | 422 | CORRECT REFUSAL | business rule PAYMENT_PROVIDER_UNSUPPORTED |
| 469 | college | GET | /api/tenants/{{tenantId}}/payments/{{paymentId}}/receipt | 400 | TEST MISTAKE | empty variable(s) paymentId: needs real data (was 400) |
| 470 | college | POST | /api/tenants/{{tenantId}}/notice-bulletins/{{noticeId}}/acknowledgment | 400 | TEST MISTAKE | empty variable(s) noticeId: needs real data (was 400) |
| 471 | college | GET | /api/tenants/{{tenantId}}/notice-bulletins | 200 | REAL PASS | generic: 2xx |
| 472 | college | POST | /api/tenants/{{tenantId}}/notice-bulletins | 400 | TEST MISTAKE | 400 BAD_REQUEST: placeholder ID, bad payload or wrong route/method (needs real data) |
| 473 | college | POST | /api/tenants/{{tenantId}}/me/leave-requests/{{leaveRequestId}}/cancel | 400 | TEST MISTAKE | empty variable(s) leaveRequestId: needs real data (was 400) |
| 474 | college | POST | /api/tenants/{{tenantId}}/me/leave-requests | 422 | CORRECT REFUSAL | business rule INVALID_LEAVE_UNIT |
| 475 | college | GET | /api/tenants/{{tenantId}}/me/leave-types | 404 | TEST MISTAKE | 404 NOT_FOUND: placeholder ID, bad payload or wrong route/method (needs real data) |
| 476 | college | POST | /api/tenants/{{tenantId}}/governance/grievances/submissions | 422 | CORRECT REFUSAL | business rule GRIEVANCE_INPUT_INVALID |
| 477 | college | POST | /api/tenants/{{tenantId}}/governance/grievances/cases/{{caseId}}/resolve | 400 | TEST MISTAKE | empty variable(s) caseId: needs real data (was 400) |
| 478 | college | POST | /api/tenants/{{tenantId}}/governance/grievances/cases/{{caseId}}/penalty | 400 | TEST MISTAKE | empty variable(s) caseId: needs real data (was 400) |
| 479 | college | POST | /api/tenants/{{tenantId}}/governance/grievances/cases/{{caseId}}/minutes | 400 | TEST MISTAKE | empty variable(s) caseId: needs real data (was 400) |
| 480 | college | POST | /api/tenants/{{tenantId}}/governance/grievances/cases/{{caseId}}/hearing | 400 | TEST MISTAKE | empty variable(s) caseId: needs real data (was 400) |
| 481 | college | GET | /api/tenants/{{tenantId}}/governance/grievances/cases/{{caseId}}/evidence | 400 | TEST MISTAKE | empty variable(s) caseId: needs real data (was 400) |
| 482 | college | POST | /api/tenants/{{tenantId}}/governance/grievances/cases/{{caseId}}/evidence | 415 | TEST MISTAKE | empty variable(s) caseId: needs real data (was 415) |
| 483 | college | POST | /api/tenants/{{tenantId}}/governance/grievances/cases/{{caseId}}/assign | 400 | TEST MISTAKE | empty variable(s) caseId: needs real data (was 400) |
| 484 | college | GET | /api/tenants/{{tenantId}}/governance/grievances/cases/{{caseId}}/hearings | 400 | TEST MISTAKE | empty variable(s) caseId: needs real data (was 400) |
| 485 | college | GET | /api/tenants/{{tenantId}}/governance/grievances/cases/{{caseId}}/actions | 400 | TEST MISTAKE | empty variable(s) caseId: needs real data (was 400) |
| 486 | college | GET | /api/tenants/{{tenantId}}/governance/grievances/cases/{{caseId}} | 400 | TEST MISTAKE | empty variable(s) caseId: needs real data (was 400) |
| 487 | college | GET | /api/tenants/{{tenantId}}/governance/grievances/cases | 400 | TEST MISTAKE | 400 VALIDATION_FAILED: placeholder ID, bad payload or wrong route/method (needs real data) |
| 488 | college | GET | /api/tenants/{{tenantId}}/governance/disciplinary-incidents/{{incidentId}}/evidence | 400 | TEST MISTAKE | empty variable(s) incidentId: needs real data (was 400) |
| 489 | college | POST | /api/tenants/{{tenantId}}/governance/disciplinary-incidents/{{incidentId}}/evidence | 415 | TEST MISTAKE | empty variable(s) incidentId: needs real data (was 415) |
| 490 | college | GET | /api/tenants/{{tenantId}}/governance/disciplinary-incidents/{{incidentId}}/actions | 400 | TEST MISTAKE | empty variable(s) incidentId: needs real data (was 400) |
| 491 | college | POST | /api/tenants/{{tenantId}}/governance/disciplinary-incidents/{{incidentId}}/actions | 400 | TEST MISTAKE | empty variable(s) incidentId: needs real data (was 400) |
| 492 | college | GET | /api/tenants/{{tenantId}}/governance/disciplinary-incidents | 400 | TEST MISTAKE | 400 VALIDATION_FAILED: placeholder ID, bad payload or wrong route/method (needs real data) |
| 493 | college | POST | /api/tenants/{{tenantId}}/governance/disciplinary-incidents | 404 | TEST MISTAKE | 404 NOT_FOUND: placeholder ID, bad payload or wrong route/method (needs real data) |
| 494 | college | GET | /api/tenants/{{tenantId}}/governance/disciplinary-incidents/{{incidentId}} | 400 | TEST MISTAKE | empty variable(s) incidentId: needs real data (was 400) |
| 495 | college | PATCH | /api/tenants/{{tenantId}}/governance/disciplinary-incidents/{{incidentId}} | 400 | TEST MISTAKE | empty variable(s) incidentId: needs real data (was 400) |
| 496 | college | POST | /api/tenants/{{tenantId}}/fee-structures/{{id}}/submit | 400 | TEST MISTAKE | empty variable(s) id: needs real data (was 400) |
| 497 | college | POST | /api/tenants/{{tenantId}}/fee-structures | 400 | TEST MISTAKE | 400 BAD_REQUEST: placeholder ID, bad payload or wrong route/method (needs real data) |
| 498 | college | POST | /api/tenants/{{tenantId}}/fee-structures/{{id}}/assignments | 400 | TEST MISTAKE | empty variable(s) id: needs real data (was 400) |
| 499 | college | GET | /api/tenants/{{tenantId}}/fee-structures | 400 | TEST MISTAKE | 400 BAD_REQUEST: placeholder ID, bad payload or wrong route/method (needs real data) |
| 500 | college | GET | /api/tenants/{{tenantId}}/student-fee-accounts/{{id}}/ledger | 400 | TEST MISTAKE | empty variable(s) id: needs real data (was 400) |
| 501 | college | GET | /api/tenants/{{tenantId}}/student-fee-accounts/{{id}}/invoices | 400 | TEST MISTAKE | empty variable(s) id: needs real data (was 400) |
| 502 | college | GET | /api/tenants/{{tenantId}}/me/student-fee-accounts | 200 | REAL PASS | generic: 2xx |
| 503 | college | GET | /api/tenants/{{tenantId}}/fee-heads/{{id}} | 400 | TEST MISTAKE | empty variable(s) id: needs real data (was 400) |
| 504 | college | GET | /api/tenants/{{tenantId}}/fee-heads | 200 | REAL PASS | generic: 2xx |
| 505 | college | GET | /api/tenants/{{tenantId}}/documents/certificates/templates | 400 | TEST MISTAKE | 400 VALIDATION_FAILED: placeholder ID, bad payload or wrong route/method (needs real data) |
| 506 | college | POST | /api/tenants/{{tenantId}}/documents/certificates/templates | 400 | TEST MISTAKE | 400 VALIDATION_FAILED: placeholder ID, bad payload or wrong route/method (needs real data) |
| 507 | college | POST | /api/tenants/{{tenantId}}/documents/certificates/requests/{{requestId}}/reject | 400 | TEST MISTAKE | empty variable(s) requestId: needs real data (was 400) |
| 508 | college | POST | /api/tenants/{{tenantId}}/documents/certificates/requests/{{requestId}}/prepare | 400 | TEST MISTAKE | empty variable(s) requestId: needs real data (was 400) |
| 509 | college | POST | /api/tenants/{{tenantId}}/documents/certificates/requests/{{requestId}}/no-dues-override | 400 | TEST MISTAKE | empty variable(s) requestId: needs real data (was 400) |
| 510 | college | POST | /api/tenants/{{tenantId}}/documents/certificates/requests/{{requestId}}/approve | 400 | TEST MISTAKE | empty variable(s) requestId: needs real data (was 400) |
| 511 | college | GET | /api/tenants/{{tenantId}}/documents/certificates/requests | 400 | TEST MISTAKE | 400 VALIDATION_FAILED: placeholder ID, bad payload or wrong route/method (needs real data) |
| 512 | college | POST | /api/tenants/{{tenantId}}/documents/certificates/requests | 400 | TEST MISTAKE | 400 VALIDATION_FAILED: placeholder ID, bad payload or wrong route/method (needs real data) |
| 513 | college | POST | /api/tenants/{{tenantId}}/documents/certificates/issuances/{{issuanceId}}/revoke | 400 | TEST MISTAKE | empty variable(s) issuanceId: needs real data (was 400) |
| 514 | college | GET | /api/tenants/{{tenantId}}/documents/certificates/students/{{studentId}}/no-dues | 400 | BLOCKED BY BUG | needs studentId which a F2 (students cannot be created: audit guard) bug prevents (was 400) |
| 515 | college | GET | /api/tenants/{{tenantId}}/documents/certificates/issuances/{{issuanceId}}/print | 500 | REAL FAILURE | 500 INTERNAL_ERROR when the path id is not a real UUID (should be 400/404, not 500) |
| 516 | college | GET | /api/tenants/{{tenantId}}/documents/certificates/issuances | 400 | TEST MISTAKE | 400 VALIDATION_FAILED: placeholder ID, bad payload or wrong route/method (needs real data) |
| 517 | college | POST | /api/tenants/{{tenantId}}/concessions | 404 | TEST MISTAKE | 404 NOT_FOUND: placeholder ID, bad payload or wrong route/method (needs real data) |
| 518 | college | POST | /api/tenants/{{tenantId}}/communications/dispatch/{{dispatchId}}/outcome | 400 | TEST MISTAKE | empty variable(s) dispatchId: needs real data (was 400) |
| 519 | college | GET | /api/tenants/{{tenantId}}/communications/dispatch | 400 | TEST MISTAKE | 400 VALIDATION_FAILED: placeholder ID, bad payload or wrong route/method (needs real data) |
| 520 | college | POST | /api/tenants/{{tenantId}}/communications/dispatch | 403 | CORRECT REFUSAL | action not granted: MESSAGE_SEND |
| 521 | college | POST | /api/tenants/{{tenantId}}/admissions/seat-allotments/{{id}}/decision | 400 | TEST MISTAKE | empty variable(s) id: needs real data (was 400) |
| 522 | college | POST | /api/tenants/{{tenantId}}/admissions/merit-lists/{{id}}/seat-allocation | 400 | TEST MISTAKE | empty variable(s) id: needs real data (was 400) |
| 523 | college | POST | /api/tenants/{{tenantId}}/admissions/merit-lists/{{id}}/approval | 400 | TEST MISTAKE | empty variable(s) id: needs real data (was 400) |
| 524 | college | GET | /api/tenants/{{tenantId}}/admissions/merit-lists/{{id}}/items | 400 | TEST MISTAKE | empty variable(s) id: needs real data (was 400) |
| 525 | college | POST | /api/tenants/{{tenantId}}/admissions/cycles/{{cycleId}}/applications | 400 | TEST MISTAKE | empty variable(s) cycleId: needs real data (was 400) |
| 526 | college | POST | /api/tenants/{{tenantId}}/admissions/applications/{{applicationId}}/scrutiny | 400 | TEST MISTAKE | empty variable(s) applicationId: needs real data (was 400) |
| 527 | college | POST | /api/tenants/{{tenantId}}/admissions/applications/{{applicationId}}/documents | 415 | TEST MISTAKE | empty variable(s) applicationId: needs real data (was 415) |
| 528 | college | POST | /api/tenants/{{tenantId}}/admissions/applications/{{applicationId}}/corrections/resubmit | 400 | TEST MISTAKE | empty variable(s) applicationId: needs real data (was 400) |
| 529 | college | POST | /api/tenants/{{tenantId}}/admissions/applications/{{applicationId}}/conversion | 400 | TEST MISTAKE | empty variable(s) applicationId: needs real data (was 400) |
| 530 | college | POST | /api/tenants/{{tenantId}}/admissions/applications/{{applicationId}}/application-fee-confirmation | 400 | TEST MISTAKE | empty variable(s) applicationId: needs real data (was 400) |
| 531 | college | POST | /api/tenants/{{tenantId}}/admissions/applications/{{applicationId}}/admission-fee-confirmation | 400 | TEST MISTAKE | empty variable(s) applicationId: needs real data (was 400) |
| 532 | college | GET | /api/tenants/{{tenantId}}/admissions/applications/{{applicationId}}/seat-allotments | 400 | TEST MISTAKE | empty variable(s) applicationId: needs real data (was 400) |
| 533 | college | GET | /api/tenants/{{tenantId}}/admissions/applications/{{applicationId}} | 400 | TEST MISTAKE | empty variable(s) applicationId: needs real data (was 400) |
| 534 | college | POST | /api/tenants/{{tenantId}}/academic/report-cards/{{reportCardId}}/publish | 400 | TEST MISTAKE | empty variable(s) reportCardId: needs real data (was 400) |
| 535 | college | GET | /api/tenants/{{tenantId}}/academic/report-cards/{{reportCardId}} | 400 | TEST MISTAKE | empty variable(s) reportCardId: needs real data (was 400) |
| 536 | college | POST | /api/tenants/{{tenantId}}/academic/exams/schedules/{{scheduleId}}/invigilators/{{staffUserId}} | 400 | TEST MISTAKE | empty variable(s) scheduleId, staffUserId: needs real data (was 400) |
| 537 | college | POST | /api/tenants/{{tenantId}}/academic/exams/schedules | 400 | TEST MISTAKE | 400 BAD_REQUEST: placeholder ID, bad payload or wrong route/method (needs real data) |
| 538 | college | POST | /api/tenants/{{tenantId}}/academic/exams/marks/{{markId}}/external-moderation | 400 | TEST MISTAKE | empty variable(s) markId: needs real data (was 400) |
| 539 | college | POST | /api/tenants/{{tenantId}}/academic/exams/marks/{{markId}}/course-teacher-approve | 400 | TEST MISTAKE | empty variable(s) markId: needs real data (was 400) |
| 540 | college | POST | /api/tenants/{{tenantId}}/academic/exams/marks | 404 | TEST MISTAKE | 404 NOT_FOUND: placeholder ID, bad payload or wrong route/method (needs real data) |
| 541 | college | POST | /api/tenants/{{tenantId}}/academic/exams/cycles | 422 | CORRECT REFUSAL | business rule BUSINESS_RULE_VIOLATION |
| 542 | college | GET | /api/tenants/{{tenantId}}/academic/exams/cycles/{{cycleId}}/schedules | 400 | TEST MISTAKE | empty variable(s) cycleId: needs real data (was 400) |
| 543 | college | POST | /api/tenants/{{tenantId}}/attendance/medical-exemptions/{{exemptionId}}/decision | 400 | TEST MISTAKE | empty variable(s) exemptionId: needs real data (was 400) |
| 544 | college | POST | /api/tenants/{{tenantId}}/academic/attendance/medical-exemptions/{{exemptionId}}/decision | 400 | TEST MISTAKE | empty variable(s) exemptionId: needs real data (was 400) |
| 545 | college | GET | /api/tenants/{{tenantId}}/attendance/medical-exemptions | 400 | TEST MISTAKE | 400 VALIDATION_FAILED: placeholder ID, bad payload or wrong route/method (needs real data) |
| 546 | college | POST | /api/tenants/{{tenantId}}/attendance/medical-exemptions | 400 | TEST MISTAKE | 400 VALIDATION_FAILED: placeholder ID, bad payload or wrong route/method (needs real data) |
| 547 | college | GET | /api/tenants/{{tenantId}}/academic/attendance/medical-exemptions | 400 | TEST MISTAKE | 400 VALIDATION_FAILED: placeholder ID, bad payload or wrong route/method (needs real data) |
| 548 | college | POST | /api/tenants/{{tenantId}}/academic/attendance/medical-exemptions | 400 | TEST MISTAKE | 400 VALIDATION_FAILED: placeholder ID, bad payload or wrong route/method (needs real data) |
| 549 | college | GET | /api/tenants/{{tenantId}}/academic/attendance/medical-exemptions/my-enrollments | 403 | CORRECT REFUSAL | action not granted: STUDENT_LEAVE_APPLY |
| 550 | college | GET | /api/tenants/{{tenantId}}/attendance/medical-exemptions/my-enrollments | 403 | CORRECT REFUSAL | action not granted: STUDENT_LEAVE_APPLY |
| 551 | college | POST | /api/tenants/{{tenantId}}/academic/assignments/{{assignmentId}}/submissions | 415 | TEST MISTAKE | empty variable(s) assignmentId: needs real data (was 415) |
| 552 | college | POST | /api/tenants/{{tenantId}}/academic/assignments/submissions/{{submissionId}}/grade | 400 | TEST MISTAKE | empty variable(s) submissionId: needs real data (was 400) |
| 553 | college | GET | /api/tenants/{{tenantId}}/academic/assignments | 403 | CORRECT REFUSAL | action not granted: ASSIGNMENT_CREATE |
| 554 | college | POST | /api/tenants/{{tenantId}}/academic/assignments | 403 | CORRECT REFUSAL | action not granted: ASSIGNMENT_CREATE |
| 555 | college | POST | /api/public/enquiries | 400 | TEST MISTAKE | 400 VALIDATION_FAILED: placeholder ID, bad payload or wrong route/method (needs real data) |
| 556 | college | GET | /api/public/landing/media/{{mediaId}} | 400 | TEST MISTAKE | empty variable(s) mediaId: needs real data (was 400) |
| 557 | college | GET | /api/public/landing | 200 | REAL PASS | generic: 2xx |
| 558 | college | GET | /api/public/institutions | 200 | REAL PASS | generic: 2xx |
| 559 | college | POST | /api/platform/tenants/{{tenantId}}/first-admin/password-reset | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 560 | college | POST | /api/platform/platform-users/{{platformUserId}}/unlock | 401 | TEST MISTAKE | empty variable(s) platformUserId: needs real data (was 401) |
| 561 | college | POST | /api/platform/platform-users/{{platformUserId}}/password-reset | 401 | TEST MISTAKE | empty variable(s) platformUserId: needs real data (was 401) |
| 562 | college | POST | /api/platform/invoices/{{id}}/payments | 401 | TEST MISTAKE | empty variable(s) id: needs real data (was 401) |
| 563 | college | POST | /api/me/sessions/{{sessionId}}/revocation | 401 | TEST MISTAKE | empty variable(s) sessionId: needs real data (was 401) |
| 564 | college | POST | /api/tenants/{{tenantId}}/me/devices/{{sessionId}}/revocation | 404 | TEST MISTAKE | empty variable(s) sessionId: needs real data (was 404) |
| 565 | college | POST | /api/me/sessions/me/push-subscriptions | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 566 | college | DELETE | /api/me/sessions/{{sessionId}} | 401 | TEST MISTAKE | empty variable(s) sessionId: needs real data (was 401) |
| 567 | college | DELETE | /api/tenants/{{tenantId}}/me/devices/{{sessionId}} | 404 | TEST MISTAKE | empty variable(s) sessionId: needs real data (was 404) |
| 568 | college | POST | /api/academic/terms/{{id}}/unlock | 401 | TEST MISTAKE | empty variable(s) id: needs real data (was 401) |
| 569 | college | GET | /api/tenants/{{tenantId}}/institutional-reports/executive-dashboard | 422 | CORRECT REFUSAL | business rule INSTITUTION_REQUIRED |
| 570 | college | GET | /api/public/certificates/verify/{{code}} | 404 | TEST MISTAKE | empty variable(s) code: needs real data (was 404) |
| 571 | college | GET | /api/me/profile | 200 | REAL PASS | expected 2xx |
| 572 | college | GET | /api/platform/tenants | 200 | REAL PASS | expected 2xx |
| 573 | college | GET | /api/me/profile | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 574 | college | GET | /api/tenants/{{collegeTenantId}}/institutions | 403 | CORRECT REFUSAL | refused 403 TENANT_HOST_MISMATCH |
| 575 | college | POST | /api/auth/login | 401 | TEST MISTAKE | unset variable(s): collegeTempPassword |
| 576 | college | GET | /api/tenants/{{collegeTenantId}}/institutions | 200 | REAL PASS | expected 2xx |
| 577 | college | GET | /api/tenants/{{collegeTenantId}}/fee-heads | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 578 | college | GET | /api/platform/tenants/{{collegeTenantId}}/activation-readiness | 200 | REAL PASS | expected 2xx |
| 579 | college | PUT | /api/tenants/{{collegeTenantId}}/institutions/{{collegeInstitutionId}}/principal-leave-approver | 409 | CORRECT REFUSAL | business rule DUPLICATE_RESOURCE |
| 580 | college | POST | /api/tenants/{{collegeTenantId}}/users | 422 | CORRECT REFUSAL | business rule STAFF_CODE_REQUIRED |
| 581 | college | POST | /api/tenants/{{collegeTenantId}}/staff | 403 | REAL FAILURE | F4: college admin lacks STAFF_RECORD_MANAGE (owner: must be granted) |
| 582 | college | POST | /api/tenants/{{collegeTenantId}}/students/with-guardian | 503 | REAL FAILURE | F2/F7 audit guard: 503 AUDIT_UNAVAILABLE |
| 583 | college | POST | /api/tenants/{{collegeTenantId}}/students/with-guardian | 404 | REAL FAILURE | F3: role code STUDENT does not exist |
| 584 | college | POST | /api/tenants/{{collegeTenantId}}/students/with-guardian | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 585 | college | GET | /api/tenants/{{collegeTenantId}}/institutions/{{collegeInstitutionId}}/payroll/salary-components | 400 | REAL FAILURE | F5: salary-view audit context required on a list |
| 586 | college | GET | /api/tenants/{{collegeTenantId}}/self-service/payslips | 200 | REAL PASS | expected 2xx |
| 587 | college | POST | /api/tenants/{{collegeTenantId}}/institutions/{{collegeInstitutionId}}/payroll/drafts | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 588 | college | GET | /api/tenants/{{collegeTenantId}}/institutions/{{collegeInstitutionId}}/payroll/bank-accounts | 200 | REAL PASS | expected 2xx |
| 589 | college | GET | /api/tenants/{{collegeTenantId}}/self-service/payslips/bank-account | 404 | TEST MISTAKE | 404 NOT_FOUND: placeholder ID, bad payload or wrong route/method (needs real data) |
| 590 | college | POST | /api/tenants/{{collegeTenantId}}/self-service/payslips/bank-account/{{collegeInstitutionId}}/change | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 591 | college | GET | /api/tenants/{{collegeTenantId}}/community/feed | 200 | REAL PASS | expected 2xx |
| 592 | college | GET | /api/tenants/{{collegeTenantId}}/community/events | 200 | REAL PASS | expected 2xx |
| 593 | college | POST | /api/tenants/{{collegeTenantId}}/community/posts | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 594 | college | GET | /api/tenants/{{collegeTenantId}}/engagement/overview | 204 | REAL PASS | generic: 2xx |
| 595 | college | PUT | /api/tenants/{{collegeTenantId}}/engagement/settings/{{collegeInstitutionId}} | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 596 | college | GET | /api/tenants/{{collegeTenantId}}/timetable/slots | 200 | REAL PASS | expected 2xx |
| 597 | college | POST | /api/tenants/{{collegeTenantId}}/timetable/slots | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 598 | college | GET | /api/tenants/{{collegeTenantId}}/promotion-runs | 200 | REAL PASS | expected 2xx |
| 599 | college | POST | /api/tenants/{{collegeTenantId}}/promotion-runs | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 600 | college | GET | /api/tenants/{{collegeTenantId}}/documents/id-cards/templates | 200 | REAL PASS | expected 2xx |
| 601 | college | GET | /api/tenants/{{collegeTenantId}}/documents/certificates/requests | 503 | REAL FAILURE | F2/F7 audit guard: 503 AUDIT_UNAVAILABLE |
| 602 | college | POST | /api/tenants/{{collegeTenantId}}/documents/certificates/requests | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 603 | college | GET | /api/tenants/{{collegeTenantId}}/notice-bulletins | 200 | REAL PASS | expected 2xx |
| 604 | college | GET | /api/tenants/{{collegeTenantId}}/communications/dispatch | 200 | REAL PASS | expected 2xx |
| 605 | college | GET | /api/tenants/{{collegeTenantId}}/library/catalog | 403 | CORRECT REFUSAL | action not granted: BOOK_SEARCH_RESERVE |
| 606 | college | GET | /api/tenants/{{collegeTenantId}}/transport/routes | 200 | REAL PASS | expected 2xx |
| 607 | college | POST | /api/tenants/{{collegeTenantId}}/notice-bulletins | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 608 | college | GET | /api/tenants/{{collegeTenantId}}/attendance-checkins/pending | 200 | REAL PASS | expected 2xx |
| 609 | college | GET | /api/tenants/{{collegeTenantId}}/me/attendance-checkins | 200 | REAL PASS | expected 2xx |
| 610 | college | POST | /api/tenants/{{collegeTenantId}}/me/attendance-checkins | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 611 | college | GET | /api/tenants/{{collegeTenantId}}/institutions/{{collegeInstitutionId}}/staff-onboarding-checklist/templates | 200 | REAL PASS | expected 2xx |
| 612 | college | PUT | /api/tenants/{{collegeTenantId}}/institutions/{{collegeInstitutionId}}/staff-onboarding-checklist/templates | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 613 | college | GET | /api/tenants/{{collegeTenantId}}/fee-heads | 200 | REAL PASS | expected 2xx |
| 614 | college | GET | /api/tenants/{{collegeTenantId}}/fee-structures | 200 | REAL PASS | expected 2xx |
| 615 | college | GET | /api/tenants/{{collegeTenantId}}/fee-reports/daily | 200 | REAL PASS | expected 2xx |
| 616 | college | POST | /api/tenants/{{collegeTenantId}}/fee-heads | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 617 | college | POST | /api/tenants/{{tenantId}}/academic-year-rollovers | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 618 | college | POST | /api/tenants/{{tenantId}}/academic-year-rollovers/preview | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 619 | college | GET | /api/tenants/{{tenantId}}/academic/assignments/00000000-0000-0000-0000-000000000000 | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 620 | college | GET | /api/tenants/{{tenantId}}/academic/assignments/00000000-0000-0000-0000-000000000000/submissions | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 621 | college | GET | /api/tenants/{{tenantId}}/academic/assignments/compliance | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 622 | college | POST | /api/tenants/{{tenantId}}/academic/attendance/uploads/00000000-0000-0000-0000-000000000000/apply | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 623 | college | GET | /api/tenants/{{tenantId}}/academic/attendance/uploads/template | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 624 | college | POST | /api/tenants/{{tenantId}}/academic/attendance/uploads/validate | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 625 | college | POST | /api/tenants/{{tenantId}}/academic/attendance/sessions/00000000-0000-0000-0000-000000000000/submit | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 626 | college | GET | /api/tenants/{{tenantId}}/academic/attendance/shortage | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 627 | college | GET | /api/tenants/{{tenantId}}/academic/attendance/shortage/export | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 628 | college | GET | /api/tenants/{{tenantId}}/academic/attendance/subject-groups | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 629 | college | GET | /api/tenants/{{tenantId}}/academic/attendance/subject-groups/00000000-0000-0000-0000-000000000000/register | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 630 | college | POST | /api/tenants/{{tenantId}}/attendance/sessions/00000000-0000-0000-0000-000000000000/submit | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 631 | college | GET | /api/tenants/{{tenantId}}/attendance/shortage | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 632 | college | GET | /api/tenants/{{tenantId}}/attendance/shortage/export | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 633 | college | GET | /api/tenants/{{tenantId}}/attendance/subject-groups | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 634 | college | GET | /api/tenants/{{tenantId}}/attendance/subject-groups/00000000-0000-0000-0000-000000000000/register | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 635 | college | POST | /api/tenants/{{tenantId}}/academic/attendance/corrections | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 636 | college | GET | /api/tenants/{{tenantId}}/academic/exams/cycles | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 637 | college | GET | /api/tenants/{{tenantId}}/academic/exams/cycles/00000000-0000-0000-0000-000000000000/hall-tickets | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 638 | college | POST | /api/tenants/{{tenantId}}/academic/exams/cycles/00000000-0000-0000-0000-000000000000/hall-tickets/generate | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 639 | college | GET | /api/tenants/{{tenantId}}/academic/exams/hall-ticket-checks | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 640 | college | PUT | /api/tenants/{{tenantId}}/academic/exams/hall-ticket-checks | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 641 | college | POST | /api/tenants/{{tenantId}}/academic/exams/hall-tickets/00000000-0000-0000-0000-000000000000/override | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 642 | college | GET | /api/tenants/{{tenantId}}/academic/report-cards/00000000-0000-0000-0000-000000000000/pdf | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 643 | college | GET | /api/tenants/{{tenantId}}/academic/results/exams | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 644 | college | GET | /api/tenants/{{tenantId}}/academic/results/marksheet | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 645 | college | GET | /api/tenants/{{tenantId}}/academic/results/marksheet/pdf | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 646 | college | GET | /api/tenants/{{tenantId}}/academic/results/publications | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 647 | college | POST | /api/tenants/{{tenantId}}/academic/results/publications/00000000-0000-0000-0000-000000000000/republish | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 648 | college | POST | /api/tenants/{{tenantId}}/academic/results/publications/00000000-0000-0000-0000-000000000000/withdraw | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 649 | college | GET | /api/tenants/{{tenantId}}/academic/timetable/generation/allocations | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 650 | college | GET | /api/tenants/{{tenantId}}/academic/timetable/generation/pins | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 651 | college | POST | /api/tenants/{{tenantId}}/academic/timetable/generation/pins | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 652 | college | DELETE | /api/tenants/{{tenantId}}/academic/timetable/generation/pins/00000000-0000-0000-0000-000000000000 | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 653 | college | GET | /api/tenants/{{tenantId}}/academic/timetable/generation/requirements | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 654 | college | PUT | /api/tenants/{{tenantId}}/academic/timetable/generation/requirements | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 655 | college | POST | /api/tenants/{{tenantId}}/academic/timetable/generation/runs | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 656 | college | GET | /api/tenants/{{tenantId}}/academic/timetable/generation/runs/00000000-0000-0000-0000-000000000000 | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 657 | college | POST | /api/tenants/{{tenantId}}/academic/timetable/generation/runs/00000000-0000-0000-0000-000000000000/publish | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 658 | college | PUT | /api/tenants/{{tenantId}}/academic/timetable/generation/runs/00000000-0000-0000-0000-000000000000/swap | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 659 | college | GET | /api/tenants/{{tenantId}}/academic/timetable/generation/sessions | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 660 | college | POST | /api/tenants/{{tenantId}}/academic/timetable/generation/substitute-suggestions | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 661 | college | GET | /api/tenants/{{tenantId}}/academic/timetable/generation/teacher-availability | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 662 | college | PUT | /api/tenants/{{tenantId}}/academic/timetable/generation/teacher-availability | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 663 | college | GET | /api/tenants/{{tenantId}}/academic/timetable/generation/teachers | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 664 | college | GET | /api/tenants/{{tenantId}}/promotion-runs/00000000-0000-0000-0000-000000000000/preview | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 665 | college | POST | /api/tenants/{{tenantId}}/promotion-runs/00000000-0000-0000-0000-000000000000/students/00000000-0000-0000-0000-000000000000/override | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 666 | college | POST | /api/tenants/{{tenantId}}/promotion-runs/00000000-0000-0000-0000-000000000000/undo | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 667 | college | GET | /api/tenants/{{tenantId}}/admissions/cycles/00000000-0000-0000-0000-000000000000/document-checklist | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 668 | college | PUT | /api/tenants/{{tenantId}}/admissions/cycles/00000000-0000-0000-0000-000000000000/document-checklist | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 669 | college | GET | /api/tenants/{{tenantId}}/admissions/enquiries | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 670 | college | POST | /api/tenants/{{tenantId}}/admissions/enquiries | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 671 | college | PATCH | /api/tenants/{{tenantId}}/admissions/enquiries/00000000-0000-0000-0000-000000000000 | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 672 | college | POST | /api/tenants/{{tenantId}}/admissionsmultipart/form-data | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 673 | college | GET | /api/tenants/{{tenantId}}/delegations/eligible-users | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 674 | college | GET | /api/tenants/{{tenantId}}/me/attendance-corrections | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 675 | college | POST | /api/tenants/{{tenantId}}/me/attendance-corrections | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 676 | college | GET | /api/tenants/{{tenantId}}/institutions/00000000-0000-0000-0000-000000000000/attendance-location | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 677 | college | PUT | /api/tenants/{{tenantId}}/institutions/00000000-0000-0000-0000-000000000000/attendance-location | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 678 | college | GET | /api/tenants/{{tenantId}}/institutions/00000000-0000-0000-0000-000000000000/attendance-policy | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 679 | college | PUT | /api/tenants/{{tenantId}}/institutions/00000000-0000-0000-0000-000000000000/attendance-policy | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 680 | college | GET | /api/tenants/{{tenantId}}/institutions/00000000-0000-0000-0000-000000000000/staff-attendance/dashboard | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 681 | college | GET | /api/tenants/{{tenantId}}/institutions/00000000-0000-0000-0000-000000000000/staff-attendance/register | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 682 | college | GET | /api/tenants/{{tenantId}}/institutions/00000000-0000-0000-0000-000000000000/staff-attendance/report | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 683 | college | GET | /api/tenants/{{tenantId}}/institutions/00000000-0000-0000-0000-000000000000/staff-attendance/report.csv | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 684 | college | GET | /api/tenants/{{tenantId}}/institutions/00000000-0000-0000-0000-000000000000/staff-attendance/substitute-needs | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 685 | college | GET | /api/tenants/{{tenantId}}/institutions/00000000-0000-0000-0000-000000000000/attendance-checkin-location | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 686 | college | PUT | /api/tenants/{{tenantId}}/institutions/00000000-0000-0000-0000-000000000000/attendance-checkin-location | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 687 | college | GET | /api/tenants/{{tenantId}}/me/attendance-checkins/00000000-0000-0000-0000-000000000000 | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 688 | college | GET | /api/tenants/{{tenantId}}/me/attendance-checkins/consent | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 689 | college | POST | /api/tenants/{{tenantId}}/me/attendance-checkins/consent | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 690 | college | POST | /api/tenants/{{tenantId}}/me/attendance-checkouts | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 691 | college | POST | /api/tenants/{{tenantId}}/attendance-checkins/00000000-0000-0000-0000-000000000000/approve | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 692 | college | POST | /api/tenants/{{tenantId}}/attendance-checkins/00000000-0000-0000-0000-000000000000/reject | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 693 | college | GET | /api/tenants/{{tenantId}}/attendance-checkins/reviewed | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 694 | college | POST | /api/tenants/{{tenantId}}/communications/dispatch/groups | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 695 | college | GET | /api/tenants/{{tenantId}}/communications/group-audiences | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 696 | college | GET | /api/tenants/{{tenantId}}/communications/templates | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 697 | college | POST | /api/tenants/{{tenantId}}/communications/templates | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 698 | college | POST | /api/tenants/{{tenantId}}/library/circulations/00000000-0000-0000-0000-000000000000/renew | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 699 | college | GET | /api/tenants/{{tenantId}}/library/fine-policy/member | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 700 | college | PUT | /api/tenants/{{tenantId}}/library/fine-policy/member | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 701 | college | GET | /api/tenants/{{tenantId}}/library/fine-waivers | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 702 | college | POST | /api/tenants/{{tenantId}}/library/fines/00000000-0000-0000-0000-000000000000/waiver | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 703 | college | GET | /api/tenants/{{tenantId}}/library/overdue | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 704 | college | POST | /api/tenants/{{tenantId}}/notice-bulletins/00000000-0000-0000-0000-000000000000/approve | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 705 | college | POST | /api/tenants/{{tenantId}}/notice-bulletins/00000000-0000-0000-0000-000000000000/publish | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 706 | college | GET | /api/tenants/{{tenantId}}/notice-bulletins/audiences | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 707 | college | POST | /api/tenants/{{tenantId}}/notice-bulletins/drafts | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 708 | college | GET | /api/tenants/{{tenantId}}/transport/routes/00000000-0000-0000-0000-000000000000/manifest | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 709 | college | POST | /api/tenants/{{tenantId}}/certificate-requests/00000000-0000-0000-0000-000000000000/year-end-withdrawal | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 710 | college | POST | /api/tenants/{{tenantId}}/students/00000000-0000-0000-0000-000000000000/year-end-transfer-certificate | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 711 | college | GET | /api/tenants/{{tenantId}}/community/audiences | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 712 | college | POST | /api/tenants/{{tenantId}}/community/comments/00000000-0000-0000-0000-000000000000/reports | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 713 | college | POST | /api/tenants/{{tenantId}}/community/comments/00000000-0000-0000-0000-000000000000/visibility | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 714 | college | POST | /api/tenants/{{tenantId}}/community/events | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 715 | college | POST | /api/tenants/{{tenantId}}/community/events/00000000-0000-0000-0000-000000000000/attendance | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 716 | college | GET | /api/tenants/{{tenantId}}/community/events/00000000-0000-0000-0000-000000000000/attendees | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 717 | college | POST | /api/tenants/{{tenantId}}/community/events/00000000-0000-0000-0000-000000000000/complete | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 718 | college | GET | /api/tenants/{{tenantId}}/community/events/00000000-0000-0000-0000-000000000000/gallery | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 719 | college | POST | /api/tenants/{{tenantId}}/community/events/00000000-0000-0000-0000-000000000000/gallery | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 720 | college | POST | /api/tenants/{{tenantId}}/community/events/00000000-0000-0000-0000-000000000000/reminders | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 721 | college | DELETE | /api/tenants/{{tenantId}}/community/events/00000000-0000-0000-0000-000000000000/rsvp | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 722 | college | POST | /api/tenants/{{tenantId}}/community/events/00000000-0000-0000-0000-000000000000/rsvp | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 723 | college | GET | /api/tenants/{{tenantId}}/community/events/00000000-0000-0000-0000-000000000000/student-tag-candidates | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 724 | college | POST | /api/tenants/{{tenantId}}/community/files | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 725 | college | POST | /api/tenants/{{tenantId}}/community/gallery/00000000-0000-0000-0000-000000000000/students | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 726 | college | GET | /api/tenants/{{tenantId}}/community/moderation | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 727 | college | GET | /api/tenants/{{tenantId}}/community/moderation/hidden-comments | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 728 | college | PUT | /api/tenants/{{tenantId}}/community/moderation/posts/00000000-0000-0000-0000-000000000000/reject | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 729 | college | PUT | /api/tenants/{{tenantId}}/community/moderation/reports/00000000-0000-0000-0000-000000000000 | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 730 | college | PUT | /api/tenants/{{tenantId}}/community/moderation/word-filter | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 731 | college | GET | /api/tenants/{{tenantId}}/community/photo-consents | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 732 | college | POST | /api/tenants/{{tenantId}}/community/photo-consents | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 733 | college | GET | /api/tenants/{{tenantId}}/community/posts/00000000-0000-0000-0000-000000000000/comments | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 734 | college | POST | /api/tenants/{{tenantId}}/community/posts/00000000-0000-0000-0000-000000000000/comments | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 735 | college | POST | /api/tenants/{{tenantId}}/community/posts/00000000-0000-0000-0000-000000000000/like | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 736 | college | POST | /api/tenants/{{tenantId}}/community/posts/00000000-0000-0000-0000-000000000000/pin | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 737 | college | POST | /api/tenants/{{tenantId}}/community/posts/00000000-0000-0000-0000-000000000000/reports | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 738 | college | GET | /api/tenants/{{tenantId}}/community/student-tag-candidates | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 739 | college | GET | /api/platform/health/readiness | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 740 | college | GET | /health/up | 404 | TEST MISTAKE | 404 : placeholder ID, bad payload or wrong route/method (needs real data) |
| 741 | college | GET | /api/tenants/{{tenantId}}/documents/id-cards/issuances/00000000-0000-0000-0000-000000000000/print.pdf | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 742 | college | POST | /api/tenants/{{tenantId}}/documents/id-cards/issuances/batch | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 743 | college | GET | /api/tenants/{{tenantId}}/documents/id-cards/scope-options | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 744 | college | GET | /api/public/id-cards/verify/00000000-0000-0000-0000-000000000000 | 404 | TEST MISTAKE | 404 NOT_FOUND: placeholder ID, bad payload or wrong route/method (needs real data) |
| 745 | college | GET | /api/tenants/{{tenantId}}/institutions/00000000-0000-0000-0000-000000000000/student-document-checklist | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 746 | college | POST | /api/tenants/{{tenantId}}/institutions/00000000-0000-0000-0000-000000000000/student-document-checklist | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 747 | college | PATCH | /api/tenants/{{tenantId}}/institutions/00000000-0000-0000-0000-000000000000/student-document-checklist/00000000-0000-0000-0000-000000000000 | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 748 | college | GET | /api/tenants/{{tenantId}}/institutions/00000000-0000-0000-0000-000000000000/student-documents/pending-count | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 749 | college | GET | /api/tenants/{{tenantId}}/students/00000000-0000-0000-0000-000000000000/documents | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 750 | college | POST | /api/tenants/{{tenantId}}/students/00000000-0000-0000-0000-000000000000/documents | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 751 | college | POST | /api/tenants/{{tenantId}}/students/00000000-0000-0000-0000-000000000000/documents/00000000-0000-0000-0000-000000000000/reject | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 752 | college | POST | /api/tenants/{{tenantId}}/students/00000000-0000-0000-0000-000000000000/documents/00000000-0000-0000-0000-000000000000/seen-in-person | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 753 | college | POST | /api/tenants/{{tenantId}}/students/00000000-0000-0000-0000-000000000000/documents/00000000-0000-0000-0000-000000000000/verify | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 754 | college | POST | /api/tenants/{{tenantId}}multipart/form-data | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 755 | college | PUT | /api/tenants/{{tenantId}}/engagement/programs/00000000-0000-0000-0000-000000000000/semesters/00000000-0000-0000-0000-000000000000/goal | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 756 | college | PUT | /api/tenants/{{tenantId}}/engagement/sections/00000000-0000-0000-0000-000000000000/goal | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 757 | college | GET | /api/tenants/{{tenantId}}/engagement/settings/00000000-0000-0000-0000-000000000000 | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 758 | college | GET | /api/tenants/{{tenantId}}/engagement/student | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 759 | college | GET | /api/tenants/{{tenantId}}/engagement/teacher | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 760 | college | POST | /api/tenants/{{tenantId}}/fee-policies | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 761 | college | PUT | /api/tenants/{{tenantId}}/fee-policies/00000000-0000-0000-0000-000000000000 | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 762 | college | POST | /api/tenants/{{tenantId}}/fee-policies/standard | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 763 | college | GET | /api/tenants/{{tenantId}}/fee-reports/daily.csv | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 764 | college | GET | /api/tenants/{{tenantId}}/fee-reports/dues | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 765 | college | GET | /api/tenants/{{tenantId}}/fee-setup/institutions | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 766 | college | GET | /api/tenants/{{tenantId}}/fee-setup/options | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 767 | college | POST | /api/tenants/{{tenantId}}/fee-structures/00000000-0000-0000-0000-000000000000/assign-all | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 768 | college | GET | /api/tenants/{{tenantId}}/fee-structures/00000000-0000-0000-0000-000000000000/assignment-preview | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 769 | college | GET | /api/tenants/{{tenantId}}/fee-structures/00000000-0000-0000-0000-000000000000/approval-readiness | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 770 | college | POST | /api/tenants/{{tenantId}}/governance/disciplinary-incidentsmultipart/form-data | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 771 | college | POST | /api/tenants/{{tenantId}}/governance/grievances/cases/escalate-overdue | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 772 | college | POST | /api/tenants/{{tenantId}}/governance/grievancesmultipart/form-data | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 773 | college | GET | /api/tenants/{{tenantId}}/portal/guardian/children/00000000-0000-0000-0000-000000000000/00000000-0000-0000-0000-000000000000 | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 774 | college | GET | /api/tenants/{{tenantId}}/portal/student/00000000-0000-0000-0000-000000000000 | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 775 | college | GET | /api/tenants/{{tenantId}}/portal/teacher/00000000-0000-0000-0000-000000000000 | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 776 | college | GET | /api/tenants/{{tenantId}}/institutions/00000000-0000-0000-0000-000000000000/students | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 777 | college | GET | /api/tenants/{{tenantId}}/students/00000000-0000-0000-0000-000000000000/sensitive-details | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 778 | college | GET | /api/tenants/{{tenantId}}/students/by-user/00000000-0000-0000-0000-000000000000 | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 779 | college | GET | /api/tenants/{{tenantId}}/imports/00000000-0000-0000-0000-000000000000/sign-in-sheet | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 780 | college | GET | /api/tenants/{{tenantId}}/staff-import-template | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 781 | college | GET | /api/tenants/{{tenantId}}/staff-imports/00000000-0000-0000-0000-000000000000/errors | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 782 | college | POST | /api/tenants/{{tenantId}}/staff-imports/00000000-0000-0000-0000-000000000000/start | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 783 | college | POST | /api/tenants/{{tenantId}}/staff-imports/check | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 784 | college | GET | /api/tenants/{{tenantId}}/institutions/00000000-0000-0000-0000-000000000000/student-import-template | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 785 | college | GET | /api/tenants/{{tenantId}}/institutions/00000000-0000-0000-0000-000000000000/principal-leave-approver/eligible-users | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 786 | college | GET | /api/tenants/{{tenantId}}/vc-leave-approver/eligible-users | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 787 | college | GET | /api/tenants/{{tenantId}}/institutions/00000000-0000-0000-0000-000000000000/period-structures | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 788 | college | POST | /api/tenants/{{tenantId}}/institutions/00000000-0000-0000-0000-000000000000/period-structures | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 789 | college | PUT | /api/tenants/{{tenantId}}/institutions/00000000-0000-0000-0000-000000000000/period-structures/00000000-0000-0000-0000-000000000000 | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 790 | college | GET | /api/tenants/{{tenantId}}/institutions/00000000-0000-0000-0000-000000000000/period-structures/00000000-0000-0000-0000-000000000000/published-impact | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 791 | college | POST | /api/tenants/{{tenantId}}/institutions/00000000-0000-0000-0000-000000000000/period-structures/copy | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 792 | college | GET | /api/tenants/{{tenantId}}/institutions/00000000-0000-0000-0000-000000000000/period-structures/copy-preview | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 793 | college | GET | /api/tenants/{{tenantId}}/institutions/00000000-0000-0000-0000-000000000000/period-structures/templates/00000000-0000-0000-0000-000000000000 | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 794 | college | GET | /api/tenants/{{tenantId}}/institutions/00000000-0000-0000-0000-000000000000/rooms | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 795 | college | POST | /api/tenants/{{tenantId}}/institutions/00000000-0000-0000-0000-000000000000/rooms | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 796 | college | PATCH | /api/tenants/{{tenantId}}/institutions/00000000-0000-0000-0000-000000000000/rooms/00000000-0000-0000-0000-000000000000/status | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 797 | college | PUT | /api/tenants/{{tenantId}}/institutions/00000000-0000-0000-0000-000000000000/leave-types/00000000-0000-0000-0000-000000000000 | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 798 | college | PATCH | /api/tenants/{{tenantId}}/institutions/00000000-0000-0000-0000-000000000000/leave-types/00000000-0000-0000-0000-000000000000/deactivation | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 799 | college | GET | /api/tenants/{{tenantId}}/institutions/00000000-0000-0000-0000-000000000000/staff/00000000-0000-0000-0000-000000000000/onboarding-checklist | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 800 | college | PATCH | /api/tenants/{{tenantId}}/institutions/00000000-0000-0000-0000-000000000000/staff/00000000-0000-0000-0000-000000000000/onboarding-checklist/00000000-0000-0000-0000-000000000000 | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 801 | college | GET | /api/tenants/{{tenantId}}/people-readiness | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 802 | college | GET | /api/tenants/{{tenantId}}/institutions/00000000-0000-0000-0000-000000000000/payroll/bank-accounts/missing | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 803 | college | GET | /api/tenants/{{tenantId}}/institutions/00000000-0000-0000-0000-000000000000/payroll/drafts/00000000-0000-0000-0000-000000000000 | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 804 | college | GET | /api/tenants/{{tenantId}}/institutions/00000000-0000-0000-0000-000000000000/payroll/drafts/00000000-0000-0000-0000-000000000000/bank-accounts | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 805 | college | GET | /api/tenants/{{tenantId}}/institutions/00000000-0000-0000-0000-000000000000/payroll/drafts/00000000-0000-0000-0000-000000000000/bank-export | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 806 | college | POST | /api/tenants/{{tenantId}}/institutions/00000000-0000-0000-0000-000000000000/payroll/drafts/00000000-0000-0000-0000-000000000000/lines/00000000-0000-0000-0000-000000000000/adjustments | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 807 | college | POST | /api/tenants/{{tenantId}}/institutions/00000000-0000-0000-0000-000000000000/payroll/drafts/00000000-0000-0000-0000-000000000000/lock | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 808 | college | GET | /api/tenants/{{tenantId}}/institutions/00000000-0000-0000-0000-000000000000/payroll/drafts/00000000-0000-0000-0000-000000000000/my-payslip | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 809 | college | POST | /api/tenants/{{tenantId}}/institutions/00000000-0000-0000-0000-000000000000/payroll/drafts/00000000-0000-0000-0000-000000000000/paid | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 810 | college | GET | /api/tenants/{{tenantId}}/institutions/00000000-0000-0000-0000-000000000000/payroll/drafts/00000000-0000-0000-0000-000000000000/payslips | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 811 | college | POST | /api/tenants/{{tenantId}}/institutions/00000000-0000-0000-0000-000000000000/payroll/drafts/00000000-0000-0000-0000-000000000000/payslips | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 812 | college | GET | /api/tenants/{{tenantId}}/institutions/00000000-0000-0000-0000-000000000000/payroll/drafts/00000000-0000-0000-0000-000000000000/payslips/00000000-0000-0000-0000-000000000000/file | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 813 | college | POST | /api/tenants/{{tenantId}}/institutions/00000000-0000-0000-0000-000000000000/payroll/drafts/00000000-0000-0000-0000-000000000000/submit | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 814 | college | POST | /api/tenants/{{tenantId}}/institutions/00000000-0000-0000-0000-000000000000/payroll/drafts/00000000-0000-0000-0000-000000000000/unlock-requests | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 815 | college | POST | /api/tenants/{{tenantId}}/institutions/00000000-0000-0000-0000-000000000000/payroll/salary-assignments | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 816 | college | GET | /api/tenants/{{tenantId}}/institutions/00000000-0000-0000-0000-000000000000/payroll/salary-assignments/00000000-0000-0000-0000-000000000000 | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 817 | college | POST | /api/tenants/{{tenantId}}/institutions/00000000-0000-0000-0000-000000000000/payroll/salary-components | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 818 | college | GET | /api/tenants/{{tenantId}}/institutions/00000000-0000-0000-0000-000000000000/payroll/salary-templates | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 819 | college | POST | /api/tenants/{{tenantId}}/institutions/00000000-0000-0000-0000-000000000000/payroll/salary-templates | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 820 | college | GET | /api/tenants/{{tenantId}}/self-service/payslips/00000000-0000-0000-0000-000000000000/file | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 821 | college | GET | /api/platform/audit-logs/actors | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 822 | college | GET | /api/platform/tenants/{{tenantId}}/activation-payments | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 823 | college | GET | /api/tenants/{{tenantId}}/portal/guardian/children/00000000-0000-0000-0000-000000000000/attendance | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 824 | college | GET | /api/tenants/{{tenantId}}/portal/guardian/children/00000000-0000-0000-0000-000000000000/fees | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 825 | college | GET | /api/tenants/{{tenantId}}/portal/guardian/children/00000000-0000-0000-0000-000000000000/receipts | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 826 | college | GET | /api/tenants/{{tenantId}}/portal/guardian/children/00000000-0000-0000-0000-000000000000/results | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 827 | college | GET | /api/tenants/{{tenantId}}/portal/student/attendance | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 828 | college | GET | /api/tenants/{{tenantId}}/portal/student/fees | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 829 | college | GET | /api/tenants/{{tenantId}}/portal/student/homework | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 830 | college | GET | /api/tenants/{{tenantId}}/portal/student/results | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 831 | college | GET | /api/tenants/{{tenantId}}/portal/student/timetable | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 832 | college | GET | /api/tenants/{{tenantId}}/portal/teacher/attendance-to-mark | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 833 | college | GET | /api/tenants/{{tenantId}}/portal/teacher/homework-to-check | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 834 | college | GET | /api/tenants/{{tenantId}}/portal/teacher/marks-due | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 835 | college | GET | /api/tenants/{{tenantId}}/portal/teacher/timetable | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 836 | college | GET | /api/tenants/{{tenantId}}/handovers | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 837 | college | POST | /api/tenants/{{tenantId}}/handovers/00000000-0000-0000-0000-000000000000 | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 838 | college | POST | /api/tenants/{{tenantId}}/handovers/step-ins | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 839 | college | GET | /api/tenants/{{tenantId}}/dashboard/metrics/00000000-0000-0000-0000-000000000000 | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 840 | college | GET | /api/tenants/{{tenantId}}/dashboard/summary | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 841 | college | GET | /api/tenants/{{tenantId}}/institutions/00000000-0000-0000-0000-000000000000/staff-leave/away | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 842 | college | GET | /api/tenants/{{tenantId}}/institutions/00000000-0000-0000-0000-000000000000/staff-leave-policies | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 843 | college | PUT | /api/tenants/{{tenantId}}/institutions/00000000-0000-0000-0000-000000000000/staff-leave-policies | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 844 | college | POST | /api/tenants/{{tenantId}}/institutions/00000000-0000-0000-0000-000000000000/staff-leave-policies/carry-forward | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 845 | college | POST | /api/tenants/{{tenantId}}/institutions/00000000-0000-0000-0000-000000000000/staff-leave-policies/carry-forward-preview | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 846 | college | GET | /api/tenants/{{tenantId}}/record-corrections | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 847 | college | POST | /api/tenants/{{tenantId}}/record-corrections/00000000-0000-0000-0000-000000000000/apply | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 848 | college | POST | /api/tenants/{{tenantId}}/students/00000000-0000-0000-0000-000000000000/notes/00000000-0000-0000-0000-000000000000/correction | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 849 | college | POST | /api/tenants/{{tenantId}}/students/00000000-0000-0000-0000-000000000000/record-corrections | 401 | REAL FAILURE | F1: refused with empty 401 body (no readable message) |
| 850 | school | GET | /api/tenants/e085442a-085a-4326-af62-6204a5801898/institutions/8da236f7-abfd-404a-ab76-aa5e2e522267/payroll/bank-accounts | 200 | REAL PASS | expected 2xx |
| 851 | school | POST | /api/tenants/e085442a-085a-4326-af62-6204a5801898/institutions/8da236f7-abfd-404a-ab76-aa5e2e522267/payroll/drafts | 422 | CORRECT REFUSAL | business rule INSTITUTION_TIMEZONE_REQUIRED |
| 852 | school | POST | /api/tenants/e085442a-085a-4326-af62-6204a5801898/institutions/8da236f7-abfd-404a-ab76-aa5e2e522267/payroll/salary-assignments | 503 | REAL FAILURE | server error 503 |
| 853 | school | GET | /api/tenants/e085442a-085a-4326-af62-6204a5801898/self-service/payslips | 200 | REAL PASS | expected 2xx |
| 854 | school | GET | /api/tenants/e085442a-085a-4326-af62-6204a5801898/self-service/payslips/bank-account | 404 | TEST MISTAKE | 404 NOT_FOUND: placeholder ID, bad payload or wrong route |
| 855 | school | GET | /api/tenants/e085442a-085a-4326-af62-6204a5801898/community/audiences | 200 | REAL PASS | expected 2xx |
| 856 | school | GET | /api/tenants/e085442a-085a-4326-af62-6204a5801898/community/feed | 200 | REAL PASS | expected 2xx |
| 857 | school | GET | /api/tenants/e085442a-085a-4326-af62-6204a5801898/community/photo-consents | 403 | CORRECT REFUSAL | refused 403 FORBIDDEN |
| 858 | school | POST | /api/tenants/e085442a-085a-4326-af62-6204a5801898/community/posts | 403 | CORRECT REFUSAL | action not granted: COMMUNITY_POST_SUBMIT |
| 859 | school | GET | /api/tenants/e085442a-085a-4326-af62-6204a5801898/engagement/settings/8da236f7-abfd-404a-ab76-aa5e2e522267 | 200 | REAL PASS | expected 2xx |
| 860 | school | PUT | /api/tenants/e085442a-085a-4326-af62-6204a5801898/engagement/settings/8da236f7-abfd-404a-ab76-aa5e2e522267 | 200 | REAL PASS | expected 2xx |
| 861 | school | GET | /api/tenants/e085442a-085a-4326-af62-6204a5801898/engagement/student | 404 | TEST MISTAKE | 404 NOT_FOUND: placeholder ID, bad payload or wrong route |
| 862 | school | GET | /api/tenants/e085442a-085a-4326-af62-6204a5801898/promotion-runs | 200 | REAL PASS | expected 2xx |
| 863 | school | GET | /api/tenants/e085442a-085a-4326-af62-6204a5801898/documents/id-cards/templates | 200 | REAL PASS | expected 2xx |
| 864 | school | GET | /api/tenants/e085442a-085a-4326-af62-6204a5801898/documents/id-cards/issuances | 503 | REAL FAILURE | F2/F7 audit guard: 503 AUDIT_UNAVAILABLE |
| 865 | school | GET | /api/tenants/e085442a-085a-4326-af62-6204a5801898/documents/certificates/templates | 200 | REAL PASS | expected 2xx |
| 866 | school | GET | /api/tenants/e085442a-085a-4326-af62-6204a5801898/documents/certificates/requests | 503 | REAL FAILURE | F2/F7 audit guard: 503 AUDIT_UNAVAILABLE |
| 867 | school | GET | /api/tenants/e085442a-085a-4326-af62-6204a5801898/notice-bulletins | 200 | REAL PASS | expected 2xx |
| 868 | school | POST | /api/tenants/e085442a-085a-4326-af62-6204a5801898/notice-bulletins/drafts | 503 | REAL FAILURE | server error 503 |
| 869 | school | GET | /api/tenants/e085442a-085a-4326-af62-6204a5801898/notice-bulletins/audiences | 422 | CORRECT REFUSAL | business rule BUSINESS_RULE_VIOLATION |
| 870 | school | GET | /api/tenants/e085442a-085a-4326-af62-6204a5801898/library/catalog | 403 | CORRECT REFUSAL | action not granted: BOOK_SEARCH_RESERVE |
| 871 | school | GET | /api/tenants/e085442a-085a-4326-af62-6204a5801898/library/fines | 200 | REAL PASS | expected 2xx |
| 872 | school | GET | /api/tenants/e085442a-085a-4326-af62-6204a5801898/library/fine-policy | 200 | REAL PASS | expected 2xx |
| 873 | school | GET | /api/tenants/e085442a-085a-4326-af62-6204a5801898/transport/routes | 200 | REAL PASS | expected 2xx |
| 874 | school | POST | /api/tenants/e085442a-085a-4326-af62-6204a5801898/transport/routes | 422 | CORRECT REFUSAL | business rule INVALID_ROUTE |
| 875 | school | POST | /api/tenants/e085442a-085a-4326-af62-6204a5801898/communications/dispatch | 403 | CORRECT REFUSAL | action not granted: MESSAGE_SEND |
| 876 | school | GET | /api/tenants/e085442a-085a-4326-af62-6204a5801898/communications/dispatch | 200 | REAL PASS | expected 2xx |
| 877 | school | GET | /api/tenants/e085442a-085a-4326-af62-6204a5801898/me/attendance-corrections | 200 | REAL PASS | expected 2xx |
| 878 | school | PUT | /api/tenants/e085442a-085a-4326-af62-6204a5801898/institutions/8da236f7-abfd-404a-ab76-aa5e2e522267/attendance-checkin-location | 403 | CORRECT REFUSAL | action not granted: STAFF_ATTENDANCE_CHECKIN_LOCATION_MANAGE |
| 879 | school | POST | /api/tenants/e085442a-085a-4326-af62-6204a5801898/institutions/8da236f7-abfd-404a-ab76-aa5e2e522267/leave-types | 201 | REAL PASS | expected 2xx |
| 880 | school | GET | /api/tenants/e085442a-085a-4326-af62-6204a5801898/institutions/8da236f7-abfd-404a-ab76-aa5e2e522267/leave-types | 200 | REAL PASS | expected 2xx |
| 881 | school | GET | /api/tenants/e085442a-085a-4326-af62-6204a5801898/institutions/8da236f7-abfd-404a-ab76-aa5e2e522267/staff-leave-policies | 200 | REAL PASS | expected 2xx |
| 882 | school | GET | /api/tenants/e085442a-085a-4326-af62-6204a5801898/students | 200 | REAL PASS | expected 2xx |
| 883 | school | POST | /api/tenants/e085442a-085a-4326-af62-6204a5801898/students/with-guardian | 201 | REAL PASS | expected 2xx |
| 884 | school | POST | /api/tenants/e085442a-085a-4326-af62-6204a5801898/students/with-guardian | 404 | REAL FAILURE | F3: role code STUDENT does not exist |
| 885 | school | POST | /api/tenants/e085442a-085a-4326-af62-6204a5801898/students/with-guardian | 409 | CORRECT REFUSAL | business rule DUPLICATE_RESOURCE |
| 886 | school | GET | /api/tenants/e085442a-085a-4326-af62-6204a5801898/fee-heads | 200 | REAL PASS | expected 2xx |
| 887 | school | GET | /api/tenants/e085442a-085a-4326-af62-6204a5801898/fee-structures | 200 | REAL PASS | expected 2xx |

## 7. REAL FAILURES

### F1. Calls with no login get a 401 with an empty body, and the header leaks an internal host (266 requests)

  - college POST `/api/auth/internal/identity-events` -> 401: 
  - college POST `/api/auth/v1/internal/identity-events` -> 401: 
  - college DELETE `/api/me/sessions/current` -> 401: 
  - college DELETE `/api/tenants/{{tenantId}}/me/devices/current` -> 401: 
  - college POST `/api/me/sessions/revocation` -> 401: 
  - college POST `/api/tenants/{{tenantId}}/me/devices/revocation` -> 401: 
  - college POST `/api/me/sessions/push-subscriptions` -> 401: 
  - college POST `/api/auth/logout` -> 401: 
  - college POST `/api/platform/subscriptions/quote` -> 401: 
  - college GET `/api/platform/subscriptions/catalog` -> 401: 
  - college POST `/api/platform/subscriptions/catalog` -> 401: 
  - college GET `/api/platform/subscriptions/addon-requests` -> 401: 
  - college PUT `/api/platform/landing/config` -> 401: 
  - college POST `/api/platform/landing/testimonials/reorder` -> 401: 
  - college POST `/api/platform/landing/testimonials` -> 401: 
  - college POST `/api/platform/landing/media` -> 401: 
  - college PATCH `/api/platform/landing/directory/{{tenantId}}` -> 401: 
  - college GET `/api/platform/landing/enquiries` -> 401: 
  - college GET `/api/platform/landing` -> 401: 
  - college POST `/api/platform/tenants/{{tenantId}}/first-admin/password-reset` -> 401: 
  - college POST `/api/me/sessions/me/push-subscriptions` -> 401: 
  - college GET `/api/me/profile` -> 401: 
  - college GET `/api/tenants/{{collegeTenantId}}/fee-heads` -> 401: 
  - college POST `/api/tenants/{{collegeTenantId}}/students/with-guardian` -> 401: 
  - college POST `/api/tenants/{{collegeTenantId}}/institutions/{{collegeInstitutionId}}/payroll/drafts` -> 401: 
  - college POST `/api/tenants/{{collegeTenantId}}/self-service/payslips/bank-account/{{collegeInstitutionId}}/change` -> 401: 
  - college POST `/api/tenants/{{collegeTenantId}}/community/posts` -> 401: 
  - college PUT `/api/tenants/{{collegeTenantId}}/engagement/settings/{{collegeInstitutionId}}` -> 401: 
  - college POST `/api/tenants/{{collegeTenantId}}/timetable/slots` -> 401: 
  - college POST `/api/tenants/{{collegeTenantId}}/promotion-runs` -> 401: 
  - college POST `/api/tenants/{{collegeTenantId}}/documents/certificates/requests` -> 401: 
  - college POST `/api/tenants/{{collegeTenantId}}/notice-bulletins` -> 401: 
  - college POST `/api/tenants/{{collegeTenantId}}/me/attendance-checkins` -> 401: 
  - college PUT `/api/tenants/{{collegeTenantId}}/institutions/{{collegeInstitutionId}}/staff-onboarding-checklist/templates` -> 401: 
  - college POST `/api/tenants/{{collegeTenantId}}/fee-heads` -> 401: 
  - college POST `/api/tenants/{{tenantId}}/academic-year-rollovers` -> 401: 
  - college POST `/api/tenants/{{tenantId}}/academic-year-rollovers/preview` -> 401: 
  - college GET `/api/tenants/{{tenantId}}/academic/assignments/00000000-0000-0000-0000-000000000000` -> 401: 
  - college GET `/api/tenants/{{tenantId}}/academic/assignments/00000000-0000-0000-0000-000000000000/submissions` -> 401: 
  - college GET `/api/tenants/{{tenantId}}/academic/assignments/compliance` -> 401: 
  - college POST `/api/tenants/{{tenantId}}/academic/attendance/uploads/00000000-0000-0000-0000-000000000000/apply` -> 401: 
  - college GET `/api/tenants/{{tenantId}}/academic/attendance/uploads/template` -> 401: 
  - college POST `/api/tenants/{{tenantId}}/academic/attendance/uploads/validate` -> 401: 
  - college POST `/api/tenants/{{tenantId}}/academic/attendance/sessions/00000000-0000-0000-0000-000000000000/submit` -> 401: 
  - college GET `/api/tenants/{{tenantId}}/academic/attendance/shortage` -> 401: 
  - college GET `/api/tenants/{{tenantId}}/academic/attendance/shortage/export` -> 401: 
  - college GET `/api/tenants/{{tenantId}}/academic/attendance/subject-groups` -> 401: 
  - college GET `/api/tenants/{{tenantId}}/academic/attendance/subject-groups/00000000-0000-0000-0000-000000000000/register` -> 401: 
  - college POST `/api/tenants/{{tenantId}}/attendance/sessions/00000000-0000-0000-0000-000000000000/submit` -> 401: 
  - college GET `/api/tenants/{{tenantId}}/attendance/shortage` -> 401: 
  - college GET `/api/tenants/{{tenantId}}/attendance/shortage/export` -> 401: 
  - college GET `/api/tenants/{{tenantId}}/attendance/subject-groups` -> 401: 
  - college GET `/api/tenants/{{tenantId}}/attendance/subject-groups/00000000-0000-0000-0000-000000000000/register` -> 401: 
  - college POST `/api/tenants/{{tenantId}}/academic/attendance/corrections` -> 401: 
  - college GET `/api/tenants/{{tenantId}}/academic/exams/cycles` -> 401: 
  - college GET `/api/tenants/{{tenantId}}/academic/exams/cycles/00000000-0000-0000-0000-000000000000/hall-tickets` -> 401: 
  - college POST `/api/tenants/{{tenantId}}/academic/exams/cycles/00000000-0000-0000-0000-000000000000/hall-tickets/generate` -> 401: 
  - college GET `/api/tenants/{{tenantId}}/academic/exams/hall-ticket-checks` -> 401: 
  - college PUT `/api/tenants/{{tenantId}}/academic/exams/hall-ticket-checks` -> 401: 
  - college POST `/api/tenants/{{tenantId}}/academic/exams/hall-tickets/00000000-0000-0000-0000-000000000000/override` -> 401: 
  - college GET `/api/tenants/{{tenantId}}/academic/report-cards/00000000-0000-0000-0000-000000000000/pdf` -> 401: 
  - college GET `/api/tenants/{{tenantId}}/academic/results/exams` -> 401: 
  - college GET `/api/tenants/{{tenantId}}/academic/results/marksheet` -> 401: 
  - college GET `/api/tenants/{{tenantId}}/academic/results/marksheet/pdf` -> 401: 
  - college GET `/api/tenants/{{tenantId}}/academic/results/publications` -> 401: 
  - college POST `/api/tenants/{{tenantId}}/academic/results/publications/00000000-0000-0000-0000-000000000000/republish` -> 401: 
  - college POST `/api/tenants/{{tenantId}}/academic/results/publications/00000000-0000-0000-0000-000000000000/withdraw` -> 401: 
  - college GET `/api/tenants/{{tenantId}}/academic/timetable/generation/allocations` -> 401: 
  - college GET `/api/tenants/{{tenantId}}/academic/timetable/generation/pins` -> 401: 
  - college POST `/api/tenants/{{tenantId}}/academic/timetable/generation/pins` -> 401: 
  - college DELETE `/api/tenants/{{tenantId}}/academic/timetable/generation/pins/00000000-0000-0000-0000-000000000000` -> 401: 
  - college GET `/api/tenants/{{tenantId}}/academic/timetable/generation/requirements` -> 401: 
  - college PUT `/api/tenants/{{tenantId}}/academic/timetable/generation/requirements` -> 401: 
  - college POST `/api/tenants/{{tenantId}}/academic/timetable/generation/runs` -> 401: 
  - college GET `/api/tenants/{{tenantId}}/academic/timetable/generation/runs/00000000-0000-0000-0000-000000000000` -> 401: 
  - college POST `/api/tenants/{{tenantId}}/academic/timetable/generation/runs/00000000-0000-0000-0000-000000000000/publish` -> 401: 
  - college PUT `/api/tenants/{{tenantId}}/academic/timetable/generation/runs/00000000-0000-0000-0000-000000000000/swap` -> 401: 
  - college GET `/api/tenants/{{tenantId}}/academic/timetable/generation/sessions` -> 401: 
  - college POST `/api/tenants/{{tenantId}}/academic/timetable/generation/substitute-suggestions` -> 401: 
  - college GET `/api/tenants/{{tenantId}}/academic/timetable/generation/teacher-availability` -> 401: 
  - college PUT `/api/tenants/{{tenantId}}/academic/timetable/generation/teacher-availability` -> 401: 
  - college GET `/api/tenants/{{tenantId}}/academic/timetable/generation/teachers` -> 401: 
  - college GET `/api/tenants/{{tenantId}}/promotion-runs/00000000-0000-0000-0000-000000000000/preview` -> 401: 
  - college POST `/api/tenants/{{tenantId}}/promotion-runs/00000000-0000-0000-0000-000000000000/students/00000000-0000-0000-0000-000000000000/override` -> 401: 
  - college POST `/api/tenants/{{tenantId}}/promotion-runs/00000000-0000-0000-0000-000000000000/undo` -> 401: 
  - college GET `/api/tenants/{{tenantId}}/admissions/cycles/00000000-0000-0000-0000-000000000000/document-checklist` -> 401: 
  - college PUT `/api/tenants/{{tenantId}}/admissions/cycles/00000000-0000-0000-0000-000000000000/document-checklist` -> 401: 
  - college GET `/api/tenants/{{tenantId}}/admissions/enquiries` -> 401: 
  - college POST `/api/tenants/{{tenantId}}/admissions/enquiries` -> 401: 
  - college PATCH `/api/tenants/{{tenantId}}/admissions/enquiries/00000000-0000-0000-0000-000000000000` -> 401: 
  - college POST `/api/tenants/{{tenantId}}/admissionsmultipart/form-data` -> 401: 
  - college GET `/api/tenants/{{tenantId}}/delegations/eligible-users` -> 401: 
  - college GET `/api/tenants/{{tenantId}}/me/attendance-corrections` -> 401: 
  - college POST `/api/tenants/{{tenantId}}/me/attendance-corrections` -> 401: 
  - college GET `/api/tenants/{{tenantId}}/institutions/00000000-0000-0000-0000-000000000000/attendance-location` -> 401: 
  - college PUT `/api/tenants/{{tenantId}}/institutions/00000000-0000-0000-0000-000000000000/attendance-location` -> 401: 
  - college GET `/api/tenants/{{tenantId}}/institutions/00000000-0000-0000-0000-000000000000/attendance-policy` -> 401: 
  - college PUT `/api/tenants/{{tenantId}}/institutions/00000000-0000-0000-0000-000000000000/attendance-policy` -> 401: 
  - college GET `/api/tenants/{{tenantId}}/institutions/00000000-0000-0000-0000-000000000000/staff-attendance/dashboard` -> 401: 
  - college GET `/api/tenants/{{tenantId}}/institutions/00000000-0000-0000-0000-000000000000/staff-attendance/register` -> 401: 
  - college GET `/api/tenants/{{tenantId}}/institutions/00000000-0000-0000-0000-000000000000/staff-attendance/report` -> 401: 
  - college GET `/api/tenants/{{tenantId}}/institutions/00000000-0000-0000-0000-000000000000/staff-attendance/report.csv` -> 401: 
  - college GET `/api/tenants/{{tenantId}}/institutions/00000000-0000-0000-0000-000000000000/staff-attendance/substitute-needs` -> 401: 
  - college GET `/api/tenants/{{tenantId}}/institutions/00000000-0000-0000-0000-000000000000/attendance-checkin-location` -> 401: 
  - college PUT `/api/tenants/{{tenantId}}/institutions/00000000-0000-0000-0000-000000000000/attendance-checkin-location` -> 401: 
  - college GET `/api/tenants/{{tenantId}}/me/attendance-checkins/00000000-0000-0000-0000-000000000000` -> 401: 
  - college GET `/api/tenants/{{tenantId}}/me/attendance-checkins/consent` -> 401: 
  - college POST `/api/tenants/{{tenantId}}/me/attendance-checkins/consent` -> 401: 
  - college POST `/api/tenants/{{tenantId}}/me/attendance-checkouts` -> 401: 
  - college POST `/api/tenants/{{tenantId}}/attendance-checkins/00000000-0000-0000-0000-000000000000/approve` -> 401: 
  - college POST `/api/tenants/{{tenantId}}/attendance-checkins/00000000-0000-0000-0000-000000000000/reject` -> 401: 
  - college GET `/api/tenants/{{tenantId}}/attendance-checkins/reviewed` -> 401: 
  - college POST `/api/tenants/{{tenantId}}/communications/dispatch/groups` -> 401: 
  - college GET `/api/tenants/{{tenantId}}/communications/group-audiences` -> 401: 
  - college GET `/api/tenants/{{tenantId}}/communications/templates` -> 401: 
  - college POST `/api/tenants/{{tenantId}}/communications/templates` -> 401: 
  - college POST `/api/tenants/{{tenantId}}/library/circulations/00000000-0000-0000-0000-000000000000/renew` -> 401: 
  - college GET `/api/tenants/{{tenantId}}/library/fine-policy/member` -> 401: 
  - college PUT `/api/tenants/{{tenantId}}/library/fine-policy/member` -> 401: 
  - college GET `/api/tenants/{{tenantId}}/library/fine-waivers` -> 401: 
  - college POST `/api/tenants/{{tenantId}}/library/fines/00000000-0000-0000-0000-000000000000/waiver` -> 401: 
  - college GET `/api/tenants/{{tenantId}}/library/overdue` -> 401: 
  - college POST `/api/tenants/{{tenantId}}/notice-bulletins/00000000-0000-0000-0000-000000000000/approve` -> 401: 
  - college POST `/api/tenants/{{tenantId}}/notice-bulletins/00000000-0000-0000-0000-000000000000/publish` -> 401: 
  - college GET `/api/tenants/{{tenantId}}/notice-bulletins/audiences` -> 401: 
  - college POST `/api/tenants/{{tenantId}}/notice-bulletins/drafts` -> 401: 
  - college GET `/api/tenants/{{tenantId}}/transport/routes/00000000-0000-0000-0000-000000000000/manifest` -> 401: 
  - college POST `/api/tenants/{{tenantId}}/certificate-requests/00000000-0000-0000-0000-000000000000/year-end-withdrawal` -> 401: 
  - college POST `/api/tenants/{{tenantId}}/students/00000000-0000-0000-0000-000000000000/year-end-transfer-certificate` -> 401: 
  - college GET `/api/tenants/{{tenantId}}/community/audiences` -> 401: 
  - college POST `/api/tenants/{{tenantId}}/community/comments/00000000-0000-0000-0000-000000000000/reports` -> 401: 
  - college POST `/api/tenants/{{tenantId}}/community/comments/00000000-0000-0000-0000-000000000000/visibility` -> 401: 
  - college POST `/api/tenants/{{tenantId}}/community/events` -> 401: 
  - college POST `/api/tenants/{{tenantId}}/community/events/00000000-0000-0000-0000-000000000000/attendance` -> 401: 
  - college GET `/api/tenants/{{tenantId}}/community/events/00000000-0000-0000-0000-000000000000/attendees` -> 401: 
  - college POST `/api/tenants/{{tenantId}}/community/events/00000000-0000-0000-0000-000000000000/complete` -> 401: 
  - college GET `/api/tenants/{{tenantId}}/community/events/00000000-0000-0000-0000-000000000000/gallery` -> 401: 
  - college POST `/api/tenants/{{tenantId}}/community/events/00000000-0000-0000-0000-000000000000/gallery` -> 401: 
  - college POST `/api/tenants/{{tenantId}}/community/events/00000000-0000-0000-0000-000000000000/reminders` -> 401: 
  - college DELETE `/api/tenants/{{tenantId}}/community/events/00000000-0000-0000-0000-000000000000/rsvp` -> 401: 
  - college POST `/api/tenants/{{tenantId}}/community/events/00000000-0000-0000-0000-000000000000/rsvp` -> 401: 
  - college GET `/api/tenants/{{tenantId}}/community/events/00000000-0000-0000-0000-000000000000/student-tag-candidates` -> 401: 
  - college POST `/api/tenants/{{tenantId}}/community/files` -> 401: 
  - college POST `/api/tenants/{{tenantId}}/community/gallery/00000000-0000-0000-0000-000000000000/students` -> 401: 
  - college GET `/api/tenants/{{tenantId}}/community/moderation` -> 401: 
  - college GET `/api/tenants/{{tenantId}}/community/moderation/hidden-comments` -> 401: 
  - college PUT `/api/tenants/{{tenantId}}/community/moderation/posts/00000000-0000-0000-0000-000000000000/reject` -> 401: 
  - college PUT `/api/tenants/{{tenantId}}/community/moderation/reports/00000000-0000-0000-0000-000000000000` -> 401: 
  - college PUT `/api/tenants/{{tenantId}}/community/moderation/word-filter` -> 401: 
  - college GET `/api/tenants/{{tenantId}}/community/photo-consents` -> 401: 
  - college POST `/api/tenants/{{tenantId}}/community/photo-consents` -> 401: 
  - college GET `/api/tenants/{{tenantId}}/community/posts/00000000-0000-0000-0000-000000000000/comments` -> 401: 
  - college POST `/api/tenants/{{tenantId}}/community/posts/00000000-0000-0000-0000-000000000000/comments` -> 401: 
  - college POST `/api/tenants/{{tenantId}}/community/posts/00000000-0000-0000-0000-000000000000/like` -> 401: 
  - college POST `/api/tenants/{{tenantId}}/community/posts/00000000-0000-0000-0000-000000000000/pin` -> 401: 
  - college POST `/api/tenants/{{tenantId}}/community/posts/00000000-0000-0000-0000-000000000000/reports` -> 401: 
  - college GET `/api/tenants/{{tenantId}}/community/student-tag-candidates` -> 401: 
  - college GET `/api/platform/health/readiness` -> 401: 
  - college GET `/api/tenants/{{tenantId}}/documents/id-cards/issuances/00000000-0000-0000-0000-000000000000/print.pdf` -> 401: 
  - college POST `/api/tenants/{{tenantId}}/documents/id-cards/issuances/batch` -> 401: 
  - college GET `/api/tenants/{{tenantId}}/documents/id-cards/scope-options` -> 401: 
  - college GET `/api/tenants/{{tenantId}}/institutions/00000000-0000-0000-0000-000000000000/student-document-checklist` -> 401: 
  - college POST `/api/tenants/{{tenantId}}/institutions/00000000-0000-0000-0000-000000000000/student-document-checklist` -> 401: 
  - college PATCH `/api/tenants/{{tenantId}}/institutions/00000000-0000-0000-0000-000000000000/student-document-checklist/00000000-0000-0000-0000-000000000000` -> 401: 
  - college GET `/api/tenants/{{tenantId}}/institutions/00000000-0000-0000-0000-000000000000/student-documents/pending-count` -> 401: 
  - college GET `/api/tenants/{{tenantId}}/students/00000000-0000-0000-0000-000000000000/documents` -> 401: 
  - college POST `/api/tenants/{{tenantId}}/students/00000000-0000-0000-0000-000000000000/documents` -> 401: 
  - college POST `/api/tenants/{{tenantId}}/students/00000000-0000-0000-0000-000000000000/documents/00000000-0000-0000-0000-000000000000/reject` -> 401: 
  - college POST `/api/tenants/{{tenantId}}/students/00000000-0000-0000-0000-000000000000/documents/00000000-0000-0000-0000-000000000000/seen-in-person` -> 401: 
  - college POST `/api/tenants/{{tenantId}}/students/00000000-0000-0000-0000-000000000000/documents/00000000-0000-0000-0000-000000000000/verify` -> 401: 
  - college POST `/api/tenants/{{tenantId}}multipart/form-data` -> 401: 
  - college PUT `/api/tenants/{{tenantId}}/engagement/programs/00000000-0000-0000-0000-000000000000/semesters/00000000-0000-0000-0000-000000000000/goal` -> 401: 
  - college PUT `/api/tenants/{{tenantId}}/engagement/sections/00000000-0000-0000-0000-000000000000/goal` -> 401: 
  - college GET `/api/tenants/{{tenantId}}/engagement/settings/00000000-0000-0000-0000-000000000000` -> 401: 
  - college GET `/api/tenants/{{tenantId}}/engagement/student` -> 401: 
  - college GET `/api/tenants/{{tenantId}}/engagement/teacher` -> 401: 
  - college POST `/api/tenants/{{tenantId}}/fee-policies` -> 401: 
  - college PUT `/api/tenants/{{tenantId}}/fee-policies/00000000-0000-0000-0000-000000000000` -> 401: 
  - college POST `/api/tenants/{{tenantId}}/fee-policies/standard` -> 401: 
  - college GET `/api/tenants/{{tenantId}}/fee-reports/daily.csv` -> 401: 
  - college GET `/api/tenants/{{tenantId}}/fee-reports/dues` -> 401: 
  - college GET `/api/tenants/{{tenantId}}/fee-setup/institutions` -> 401: 
  - college GET `/api/tenants/{{tenantId}}/fee-setup/options` -> 401: 
  - college POST `/api/tenants/{{tenantId}}/fee-structures/00000000-0000-0000-0000-000000000000/assign-all` -> 401: 
  - college GET `/api/tenants/{{tenantId}}/fee-structures/00000000-0000-0000-0000-000000000000/assignment-preview` -> 401: 
  - college GET `/api/tenants/{{tenantId}}/fee-structures/00000000-0000-0000-0000-000000000000/approval-readiness` -> 401: 
  - college POST `/api/tenants/{{tenantId}}/governance/disciplinary-incidentsmultipart/form-data` -> 401: 
  - college POST `/api/tenants/{{tenantId}}/governance/grievances/cases/escalate-overdue` -> 401: 
  - college POST `/api/tenants/{{tenantId}}/governance/grievancesmultipart/form-data` -> 401: 
  - college GET `/api/tenants/{{tenantId}}/portal/guardian/children/00000000-0000-0000-0000-000000000000/00000000-0000-0000-0000-000000000000` -> 401: 
  - college GET `/api/tenants/{{tenantId}}/portal/student/00000000-0000-0000-0000-000000000000` -> 401: 
  - college GET `/api/tenants/{{tenantId}}/portal/teacher/00000000-0000-0000-0000-000000000000` -> 401: 
  - college GET `/api/tenants/{{tenantId}}/institutions/00000000-0000-0000-0000-000000000000/students` -> 401: 
  - college GET `/api/tenants/{{tenantId}}/students/00000000-0000-0000-0000-000000000000/sensitive-details` -> 401: 
  - college GET `/api/tenants/{{tenantId}}/students/by-user/00000000-0000-0000-0000-000000000000` -> 401: 
  - college GET `/api/tenants/{{tenantId}}/imports/00000000-0000-0000-0000-000000000000/sign-in-sheet` -> 401: 
  - college GET `/api/tenants/{{tenantId}}/staff-import-template` -> 401: 
  - college GET `/api/tenants/{{tenantId}}/staff-imports/00000000-0000-0000-0000-000000000000/errors` -> 401: 
  - college POST `/api/tenants/{{tenantId}}/staff-imports/00000000-0000-0000-0000-000000000000/start` -> 401: 
  - college POST `/api/tenants/{{tenantId}}/staff-imports/check` -> 401: 
  - college GET `/api/tenants/{{tenantId}}/institutions/00000000-0000-0000-0000-000000000000/student-import-template` -> 401: 
  - college GET `/api/tenants/{{tenantId}}/institutions/00000000-0000-0000-0000-000000000000/principal-leave-approver/eligible-users` -> 401: 
  - college GET `/api/tenants/{{tenantId}}/vc-leave-approver/eligible-users` -> 401: 
  - college GET `/api/tenants/{{tenantId}}/institutions/00000000-0000-0000-0000-000000000000/period-structures` -> 401: 
  - college POST `/api/tenants/{{tenantId}}/institutions/00000000-0000-0000-0000-000000000000/period-structures` -> 401: 
  - college PUT `/api/tenants/{{tenantId}}/institutions/00000000-0000-0000-0000-000000000000/period-structures/00000000-0000-0000-0000-000000000000` -> 401: 
  - college GET `/api/tenants/{{tenantId}}/institutions/00000000-0000-0000-0000-000000000000/period-structures/00000000-0000-0000-0000-000000000000/published-impact` -> 401: 
  - college POST `/api/tenants/{{tenantId}}/institutions/00000000-0000-0000-0000-000000000000/period-structures/copy` -> 401: 
  - college GET `/api/tenants/{{tenantId}}/institutions/00000000-0000-0000-0000-000000000000/period-structures/copy-preview` -> 401: 
  - college GET `/api/tenants/{{tenantId}}/institutions/00000000-0000-0000-0000-000000000000/period-structures/templates/00000000-0000-0000-0000-000000000000` -> 401: 
  - college GET `/api/tenants/{{tenantId}}/institutions/00000000-0000-0000-0000-000000000000/rooms` -> 401: 
  - college POST `/api/tenants/{{tenantId}}/institutions/00000000-0000-0000-0000-000000000000/rooms` -> 401: 
  - college PATCH `/api/tenants/{{tenantId}}/institutions/00000000-0000-0000-0000-000000000000/rooms/00000000-0000-0000-0000-000000000000/status` -> 401: 
  - college PUT `/api/tenants/{{tenantId}}/institutions/00000000-0000-0000-0000-000000000000/leave-types/00000000-0000-0000-0000-000000000000` -> 401: 
  - college PATCH `/api/tenants/{{tenantId}}/institutions/00000000-0000-0000-0000-000000000000/leave-types/00000000-0000-0000-0000-000000000000/deactivation` -> 401: 
  - college GET `/api/tenants/{{tenantId}}/institutions/00000000-0000-0000-0000-000000000000/staff/00000000-0000-0000-0000-000000000000/onboarding-checklist` -> 401: 
  - college PATCH `/api/tenants/{{tenantId}}/institutions/00000000-0000-0000-0000-000000000000/staff/00000000-0000-0000-0000-000000000000/onboarding-checklist/00000000-0000-0000-0000-000000000000` -> 401: 
  - college GET `/api/tenants/{{tenantId}}/people-readiness` -> 401: 
  - college GET `/api/tenants/{{tenantId}}/institutions/00000000-0000-0000-0000-000000000000/payroll/bank-accounts/missing` -> 401: 
  - college GET `/api/tenants/{{tenantId}}/institutions/00000000-0000-0000-0000-000000000000/payroll/drafts/00000000-0000-0000-0000-000000000000` -> 401: 
  - college GET `/api/tenants/{{tenantId}}/institutions/00000000-0000-0000-0000-000000000000/payroll/drafts/00000000-0000-0000-0000-000000000000/bank-accounts` -> 401: 
  - college GET `/api/tenants/{{tenantId}}/institutions/00000000-0000-0000-0000-000000000000/payroll/drafts/00000000-0000-0000-0000-000000000000/bank-export` -> 401: 
  - college POST `/api/tenants/{{tenantId}}/institutions/00000000-0000-0000-0000-000000000000/payroll/drafts/00000000-0000-0000-0000-000000000000/lines/00000000-0000-0000-0000-000000000000/adjustments` -> 401: 
  - college POST `/api/tenants/{{tenantId}}/institutions/00000000-0000-0000-0000-000000000000/payroll/drafts/00000000-0000-0000-0000-000000000000/lock` -> 401: 
  - college GET `/api/tenants/{{tenantId}}/institutions/00000000-0000-0000-0000-000000000000/payroll/drafts/00000000-0000-0000-0000-000000000000/my-payslip` -> 401: 
  - college POST `/api/tenants/{{tenantId}}/institutions/00000000-0000-0000-0000-000000000000/payroll/drafts/00000000-0000-0000-0000-000000000000/paid` -> 401: 
  - college GET `/api/tenants/{{tenantId}}/institutions/00000000-0000-0000-0000-000000000000/payroll/drafts/00000000-0000-0000-0000-000000000000/payslips` -> 401: 
  - college POST `/api/tenants/{{tenantId}}/institutions/00000000-0000-0000-0000-000000000000/payroll/drafts/00000000-0000-0000-0000-000000000000/payslips` -> 401: 
  - college GET `/api/tenants/{{tenantId}}/institutions/00000000-0000-0000-0000-000000000000/payroll/drafts/00000000-0000-0000-0000-000000000000/payslips/00000000-0000-0000-0000-000000000000/file` -> 401: 
  - college POST `/api/tenants/{{tenantId}}/institutions/00000000-0000-0000-0000-000000000000/payroll/drafts/00000000-0000-0000-0000-000000000000/submit` -> 401: 
  - college POST `/api/tenants/{{tenantId}}/institutions/00000000-0000-0000-0000-000000000000/payroll/drafts/00000000-0000-0000-0000-000000000000/unlock-requests` -> 401: 
  - college POST `/api/tenants/{{tenantId}}/institutions/00000000-0000-0000-0000-000000000000/payroll/salary-assignments` -> 401: 
  - college GET `/api/tenants/{{tenantId}}/institutions/00000000-0000-0000-0000-000000000000/payroll/salary-assignments/00000000-0000-0000-0000-000000000000` -> 401: 
  - college POST `/api/tenants/{{tenantId}}/institutions/00000000-0000-0000-0000-000000000000/payroll/salary-components` -> 401: 
  - college GET `/api/tenants/{{tenantId}}/institutions/00000000-0000-0000-0000-000000000000/payroll/salary-templates` -> 401: 
  - college POST `/api/tenants/{{tenantId}}/institutions/00000000-0000-0000-0000-000000000000/payroll/salary-templates` -> 401: 
  - college GET `/api/tenants/{{tenantId}}/self-service/payslips/00000000-0000-0000-0000-000000000000/file` -> 401: 
  - college GET `/api/platform/audit-logs/actors` -> 401: 
  - college GET `/api/platform/tenants/{{tenantId}}/activation-payments` -> 401: 
  - college GET `/api/tenants/{{tenantId}}/portal/guardian/children/00000000-0000-0000-0000-000000000000/attendance` -> 401: 
  - college GET `/api/tenants/{{tenantId}}/portal/guardian/children/00000000-0000-0000-0000-000000000000/fees` -> 401: 
  - college GET `/api/tenants/{{tenantId}}/portal/guardian/children/00000000-0000-0000-0000-000000000000/receipts` -> 401: 
  - college GET `/api/tenants/{{tenantId}}/portal/guardian/children/00000000-0000-0000-0000-000000000000/results` -> 401: 
  - college GET `/api/tenants/{{tenantId}}/portal/student/attendance` -> 401: 
  - college GET `/api/tenants/{{tenantId}}/portal/student/fees` -> 401: 
  - college GET `/api/tenants/{{tenantId}}/portal/student/homework` -> 401: 
  - college GET `/api/tenants/{{tenantId}}/portal/student/results` -> 401: 
  - college GET `/api/tenants/{{tenantId}}/portal/student/timetable` -> 401: 
  - college GET `/api/tenants/{{tenantId}}/portal/teacher/attendance-to-mark` -> 401: 
  - college GET `/api/tenants/{{tenantId}}/portal/teacher/homework-to-check` -> 401: 
  - college GET `/api/tenants/{{tenantId}}/portal/teacher/marks-due` -> 401: 
  - college GET `/api/tenants/{{tenantId}}/portal/teacher/timetable` -> 401: 
  - college GET `/api/tenants/{{tenantId}}/handovers` -> 401: 
  - college POST `/api/tenants/{{tenantId}}/handovers/00000000-0000-0000-0000-000000000000` -> 401: 
  - college POST `/api/tenants/{{tenantId}}/handovers/step-ins` -> 401: 
  - college GET `/api/tenants/{{tenantId}}/dashboard/metrics/00000000-0000-0000-0000-000000000000` -> 401: 
  - college GET `/api/tenants/{{tenantId}}/dashboard/summary` -> 401: 
  - college GET `/api/tenants/{{tenantId}}/institutions/00000000-0000-0000-0000-000000000000/staff-leave/away` -> 401: 
  - college GET `/api/tenants/{{tenantId}}/institutions/00000000-0000-0000-0000-000000000000/staff-leave-policies` -> 401: 
  - college PUT `/api/tenants/{{tenantId}}/institutions/00000000-0000-0000-0000-000000000000/staff-leave-policies` -> 401: 
  - college POST `/api/tenants/{{tenantId}}/institutions/00000000-0000-0000-0000-000000000000/staff-leave-policies/carry-forward` -> 401: 
  - college POST `/api/tenants/{{tenantId}}/institutions/00000000-0000-0000-0000-000000000000/staff-leave-policies/carry-forward-preview` -> 401: 
  - college GET `/api/tenants/{{tenantId}}/record-corrections` -> 401: 
  - college POST `/api/tenants/{{tenantId}}/record-corrections/00000000-0000-0000-0000-000000000000/apply` -> 401: 
  - college POST `/api/tenants/{{tenantId}}/students/00000000-0000-0000-0000-000000000000/notes/00000000-0000-0000-0000-000000000000/correction` -> 401: 
  - college POST `/api/tenants/{{tenantId}}/students/00000000-0000-0000-0000-000000000000/record-corrections` -> 401: 

- Should: A 401 with the normal JSON error body and no internal host name in WWW-Authenticate.
- Suspected file: api/src/main/java/com/edu360/api/config/SecurityConfig.java lines 113-115
- Severity: Low (access is refused).

### F2. Creating a student with a guardian fails with 503 AUDIT_UNAVAILABLE (1 request)

  - college POST `/api/tenants/{{collegeTenantId}}/students/with-guardian` -> 503: {"path":"/api/tenants/9e290691-ec21-4254-b737-54aa25f4decc/students/with-guardian","code":"AUDIT_UNAVAILABLE","error":"The required audit record could not be st

- Should: A 201 with the student and guardian created and the audit row written.
- Suspected file: api/src/main/java/com/edu360/api/audit/AuditLogService.java lines 189-198 (validateSafeValues rejects digit/dash strings, e.g. dates and "2026-0001" codes); caller identity/StudentCreationService.java lines 179-183. Backend log 2026-12-01 23:36: "Links and contact details are not permitted in audit values."
- Severity: High. No student with a guardian can be created. Exact trigger value not confirmed.

### F3. Creating a student with a login fails: role code STUDENT does not exist (2 requests)

  - college POST `/api/tenants/{{collegeTenantId}}/students/with-guardian` -> 404: {"path":"/api/tenants/9e290691-ec21-4254-b737-54aa25f4decc/students/with-guardian","code":"NOT_FOUND","error":"Standard role code 'STUDENT' does not exist.","me
  - school POST `/api/tenants/e085442a-085a-4326-af62-6204a5801898/students/with-guardian` -> 404: {"path":"/api/tenants/e085442a-085a-4326-af62-6204a5801898/students/with-guardian","code":"NOT_FOUND","error":"Standard role code 'STUDENT' does not exist.","me

- Should: A 201 with the student login created, using the college student role (STUDENT_COLLEGE in ref.standard_role).
- Suspected file: api/src/main/java/com/edu360/api/identity/UserAccountService.java lines 344 and 350 (hard-coded "STUDENT")
- Severity: High for colleges.

### F4. College admin cannot add staff, set ID formats or create teachers (403 ACTION_NOT_GRANTED STAFF_RECORD_MANAGE / INSTITUTION_CREATE_DRAFT) (7 requests)

  - college POST `/api/tenants/{{tenantId}}/institutions` -> 403: {"path":"/api/tenants/9e290691-ec21-4254-b737-54aa25f4decc/institutions","code":"ACTION_NOT_GRANTED","actionCode":"INSTITUTION_CREATE_DRAFT","actionDescription"
  - college POST `/api/tenants/{{tenantId}}/institutions/{{institutionId}}/activation-requests` -> 403: {"path":"/api/tenants/9e290691-ec21-4254-b737-54aa25f4decc/institutions/51b156ff-91e5-4974-9c00-c6c388accfd6/activation-requests","code":"ACTION_NOT_GRANTED","a
  - college GET `/api/tenants/{{tenantId}}/institutions/{{institutionId}}/id-formats` -> 403: {"path":"/api/tenants/9e290691-ec21-4254-b737-54aa25f4decc/institutions/51b156ff-91e5-4974-9c00-c6c388accfd6/id-formats","code":"ACTION_NOT_GRANTED","actionCode
  - college PUT `/api/tenants/{{tenantId}}/institutions/{{institutionId}}/id-formats` -> 403: {"path":"/api/tenants/9e290691-ec21-4254-b737-54aa25f4decc/institutions/51b156ff-91e5-4974-9c00-c6c388accfd6/id-formats","code":"ACTION_NOT_GRANTED","actionCode
  - college POST `/api/tenants/{{tenantId}}/staff` -> 403: {"path":"/api/tenants/9e290691-ec21-4254-b737-54aa25f4decc/staff","code":"ACTION_NOT_GRANTED","actionCode":"STAFF_RECORD_MANAGE","actionDescription":"Create and
  - college GET `/api/tenants/{{tenantId}}/institutions/hierarchy` -> 403: {"path":"/api/tenants/9e290691-ec21-4254-b737-54aa25f4decc/institutions/hierarchy","code":"ACTION_NOT_GRANTED","actionCode":"INSTITUTION_CREATE_DRAFT","actionDe
  - college POST `/api/tenants/{{collegeTenantId}}/staff` -> 403: {"path":"/api/tenants/9e290691-ec21-4254-b737-54aa25f4decc/staff","code":"ACTION_NOT_GRANTED","actionCode":"STAFF_RECORD_MANAGE","actionDescription":"Create and

- Should: OWNER DECISION (confirmed): the top post (college admin) must be able to add staff, set ID formats and create teachers. To fix.
- Suspected file: sql/05_ref_data.sql (ref.standard_role_action: STAFF_RECORD_MANAGE granted only to HR_MANAGER, HR_EXECUTIVE, UNIVERSITY_HR_MANAGER, SCHOOL_ADMIN; INSTITUTION_CREATE_DRAFT only to UNIVERSITY_ADMIN)
- Severity: High for college set-up.

### F5. Payroll salary components list fails with 400 "A valid salary-view audit context is required" (1 request)

  - college GET `/api/tenants/{{collegeTenantId}}/institutions/{{collegeInstitutionId}}/payroll/salary-components` -> 400: {"path":"/api/tenants/9e290691-ec21-4254-b737-54aa25f4decc/institutions/51b156ff-91e5-4974-9c00-c6c388accfd6/payroll/salary-components","code":"BAD_REQUEST","er

- Should: A 200 with the list of components.
- Suspected file: api/src/main/java/com/edu360/api/payroll/PayrollSensitiveAccessAudit.java line 23 (throws when staffProfileId is null); caller in payroll/ not traced
- Severity: Medium.

### F6. Engagement overview returns 204 No Content instead of 200 with JSON (0 requests)

  - (no requests in this run)

- Should: A 200 with a JSON body, even when empty.
- Suspected file: api/src/main/java/com/edu360/api/engagement/EngagementController.java (GET /overview)
- Severity: Low.

### F8. Print endpoints return 500 INTERNAL_ERROR when the path id is not a real UUID (should be 400/404) (2 requests)

  - college GET `/api/tenants/{{tenantId}}/documents/id-cards/issuances/{{issuanceId}}/print.svg` -> 500: {"path":"/api/tenants/9e290691-ec21-4254-b737-54aa25f4decc/documents/id-cards/issuances/%7B%7BissuanceId%7D%7D/print.svg","code":"INTERNAL_ERROR","correlationId
  - college GET `/api/tenants/{{tenantId}}/documents/certificates/issuances/{{issuanceId}}/print` -> 500: {"path":"/api/tenants/9e290691-ec21-4254-b737-54aa25f4decc/documents/certificates/issuances/%7B%7BissuanceId%7D%7D/print","code":"INTERNAL_ERROR","correlationId

- Should: A 400 or 404 for a malformed id, with the normal error body.
- Suspected file: api/src/main/java/com/edu360/api/document/controller/IdCardController.java line 117 (GET issuances/{issuanceId}/print.svg); api/src/main/java/com/edu360/api/document/controller/CertificateController.java line 96 (GET issuances/{issuanceId}/print); the unexpected exception is mapped to 500 by api/src/main/java/com/edu360/api/exception/GlobalExceptionHandler.java
- Severity: Medium.

### F9. ID-card PDF print returns 500 INTERNAL_ERROR on an empty body (should be 400 validation) (1 request)

  - college POST `/api/tenants/{{tenantId}}/documents/id-cards/print/pdf` -> 500: {"path":"/api/tenants/9e290691-ec21-4254-b737-54aa25f4decc/documents/id-cards/print/pdf","code":"INTERNAL_ERROR","correlationId":"7e8d18ee-4bb5-415f-a4f3-263c44

- Should: A 400 with fieldErrors (the batch print needs institutionId and issuanceIds).
- Suspected file: api/src/main/java/com/edu360/api/document/controller/IdCardController.java lines 133-134 (POST print/pdf has @Valid, so the 500 is probably in how the validation error is mapped: api/src/main/java/com/edu360/api/exception/GlobalExceptionHandler.java). Not traced in the log yet.
- Severity: Medium.

### F7. Certificate requests list fails with 503 AUDIT_UNAVAILABLE (same audit guard as F2, not traced) (2 requests)

  - college GET `/api/tenants/{{collegeTenantId}}/documents/certificates/requests` -> 503: {"path":"/api/tenants/9e290691-ec21-4254-b737-54aa25f4decc/documents/certificates/requests","code":"AUDIT_UNAVAILABLE","error":"The required audit record could 
  - school GET `/api/tenants/e085442a-085a-4326-af62-6204a5801898/documents/certificates/requests` -> 503: {"path":"/api/tenants/e085442a-085a-4326-af62-6204a5801898/documents/certificates/requests","code":"AUDIT_UNAVAILABLE","error":"The required audit record could 

- Should: A 200 with the list.
- Suspected file: api/src/main/java/com/edu360/api/audit/AuditLogService.java (same guard as F2)
- Severity: Medium.

### Other REAL FAILURES found in this run (not yet in a class above)

- college PUT `/api/platform/security-policy` -> 0: 
- school POST `/api/tenants/e085442a-085a-4326-af62-6204a5801898/institutions/8da236f7-abfd-404a-ab76-aa5e2e522267/payroll/salary-assignments` -> 503: {"path":"/api/tenants/e085442a-085a-4326-af62-6204a5801898/institutions/8da236f7-abfd-404a-ab76-aa5e2e522267/payroll/salary-assignments","code":"DATABASE_UNAVAILABLE","error":"The database could not c
- school GET `/api/tenants/e085442a-085a-4326-af62-6204a5801898/documents/id-cards/issuances` -> 503: {"path":"/api/tenants/e085442a-085a-4326-af62-6204a5801898/documents/id-cards/issuances","code":"AUDIT_UNAVAILABLE","error":"The required audit record could not be stored; no change was committed.","m
- school POST `/api/tenants/e085442a-085a-4326-af62-6204a5801898/notice-bulletins/drafts` -> 503: {"path":"/api/tenants/e085442a-085a-4326-af62-6204a5801898/notice-bulletins/drafts","code":"DATABASE_UNAVAILABLE","error":"The database could not complete the operation.","message":"The database could

## 8. BLOCKED BY BUG (not a pass, not a test mistake)

- 1 request(s): needs data blocked by F2 (students cannot be created: audit guard)
- 2 request(s): needs staffId which a F4 (college admin cannot create staff) bug prevents (was 404)
- 8 request(s): needs staffId which a F4 (college admin cannot create staff) bug prevents (was 401)
- 1 request(s): needs staffId,assignmentId which a F4 (college admin cannot create staff) bug prevents (was 401)
- 7 request(s): needs studentId which a F2 (students cannot be created: audit guard) bug prevents (was 400)
- 1 request(s): needs studentId,guardianLinkId which a F2 (students cannot be created: audit guard) bug prevents (was 400)

## 9. TEST MISTAKES

- 1: 404 (placeholder IDs or bad payloads; needs real data)
- 63: 400 TYPE_MISMATCH (placeholder IDs or bad payloads; needs real data)
- 3: unset variable (placeholder IDs or bad payloads; needs real data)
- 30: 404 NOT_FOUND (placeholder IDs or bad payloads; needs real data)
- 4: 415 UNSUPPORTED_MEDIA_TYPE (placeholder IDs or bad payloads; needs real data)
- 138: empty variable (placeholder IDs or bad payloads; needs real data)
- 76: 400 VALIDATION_FAILED (placeholder IDs or bad payloads; needs real data)
- 4: 404 REFERENCE_NOT_FOUND (placeholder IDs or bad payloads; needs real data)
- 12: 400 BAD_REQUEST (placeholder IDs or bad payloads; needs real data)

## 10. Logins and data still needed

1. **School admin, qa-school-1201** (admin-school-1201@qa.test): the refresh token expired. The owner logs in again and sends a fresh token. The school tester owns this.
2. **Parent and teacher users** (college): none exist. Parent creation depends on F2 and F3. Teacher creation depends on F4.
3. **College governing-body approver** gb-college-1201@qa.test: created for the leave approver. Its temporary password is in `scratch/run_2026-12-01/college_logins.json`. Not needed to continue.

## 11. Not done, and why

- Create and approve calls with real data for every chunk (payroll runs, notices, library, transport, fee concessions, certificates, ID cards, timetable generation, promotion runs, rollover): the probes and existing requests run, but the full bodies and role-based approval flows were not written for all endpoints. The coverage section shows which endpoints have only a probe.
- Self-approval and double-posting checks: need students, staff and money data first (blocked by F2, F3, F4).
- School-only endpoints (classes, sections, school timetable and similar): skipped on the college run. The school tester covers them.

## 12. How to run again

1. Keep the session alive: `scratch/run_2026-12-01/keep_session.sh` (college).
2. `node scratch/run_2026-12-01/run_all.js` (whole collection, parallel, token read per folder).
3. `node scratch/run_2026-12-01/endpoint_inventory.js` (coverage).
4. `node scratch/run_2026-12-01/build_report.js` (this report).
