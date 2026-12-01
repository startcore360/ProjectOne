# C12 Audit Coverage Review

**Status: source review and small fixes written, not verified.** This is a source-level inventory, not proof from executed tests or production logs.

## Append-only foundations found

| Store | Evidence on this branch | Review |
|---|---|---|
| Tenant audit outbox | `sql/03_bindings.sql` installs `app.fn_audit_guard()` on `app.audit_outbox`; tenant RLS is enabled. The shipper has column-limited status updates. | Append-only payload with controlled shipping metadata updates |
| Platform audit outbox | `sql/03_bindings.sql` installs `platform.fn_audit_guard()` on `platform.audit_outbox`; `edu_platform` has an UPDATE grant. | Payload append-only only if the guard rejects payload edits; runtime verification remains OPEN |
| Legacy audit sink | `sql/14_v41_audit_foundation.sql` installs `public.fn_audit_logs_guard()` for UPDATE/DELETE. | Append-only |
| Payroll sensitive-view audit | `sql/89_v41_payroll_approval_lock_payslips.sql` installs an UPDATE/DELETE guard on `app.payroll_salary_view_audit`. | Append-only |
| Staff payout bank access audit | `sql/102_v41_staff_payout_bank_access_audit.sql` installs an UPDATE/DELETE guard and tenant/institution RLS. | Append-only |
| C18 photo consent | `sql/109_v41_c18_community_posts.sql` installs an append-only trigger on `app.community_photo_consent_event`. | Consent evidence is append-only |
| Student notes | `sql/62_v41_student_notes_and_legal_holds.sql` installs `app.fn_note_guard()`; corrections are new linked notes and deletion is restricted to the retention role after the retention date and only when no active student legal hold exists. | Immutable note history; legal hold blocks deletion |

## Sensitive action coverage

| Action | Source evidence | Status |
|---|---|---|
| Salary assignment views | `PayrollSensitiveAccessService.salaryAssignments` calls `PayrollSensitiveAccessAudit` with `SALARY_ASSIGNMENT`. | Audited in code |
| Admin payslip lists | `PayrollSensitiveAccessService.adminPayslips` records `PAYSLIP` for each returned staff record. | Audited in code |
| Staff's own payslip views/download path | Own payslip lookup and self-service payslip reads record `PAYSLIP`; the controller routes the download through the sensitive-access service. | Audited in code; verify with integration test |
| Bank account disclosure/export | `StaffPayoutBankAccountService.ownAccounts` writes `StaffPayoutBankAccessAudit`; payroll bank export writes both the payroll sensitive-view audit and payout bank access audit. | Audited in code |
| Student note creation/correction | Added `STUDENT_NOTE_CREATE` and `STUDENT_NOTE_CORRECT` audit events to `StudentDirectoryService`. Audit metadata contains note type/linkage only, never note body. | Small gap closed in code |
| Student note reads | Added `STUDENT_NOTE_VIEW` audit after permission-filtered results are assembled; logs count only, never note text. | Small gap closed in code |
| Student legal-hold reads | Added `STUDENT_LEGAL_HOLD_VIEW` audit after the tenant-scoped read; logs count only. | Small gap closed in code |
| Grievance submission, list/detail, resolution, evidence, hearing and action views/changes | `GrievanceService` calls `AuditLogService` for create, sensitive views, resolution, evidence upload/view, hearing/action views, and case actions. | Audited in code |
| Tenant export/deletion/retention workflow | `PlatformDataProtectionService` writes named events through `PlatformAuditWriter` for export request/approval, deletion request/confirmation/decision, and retention changes. | Audited in code |
| Platform step-in initiation | `PlatformStepInService.stepIn` writes a platform audit event after the step-in row is saved. | Initiation audited; see OPEN for per-action use audit |

## OPEN

1. Add an integration test that exercises student note create, correction, read, and legal-hold read through `StudentDirectoryService`, then asserts the corresponding audit outbox events. The code changes are written; this coverage test has not been written or run.
2. Confirm whether each action executed under a platform step-in emits an audit event that links the step-in session, acting Product Owner, tenant, action, reason, and outcome. The inspected code confirms step-in creation audit only; do not assume every delegated action is linked.
3. Legal-hold placement/release is deliberately not exposed to `edu_app` by migration 62. Confirm the separate DPO workflow and its audit evidence before claiming full legal-hold lifecycle coverage.
4. Verify the audit outbox shipper's permitted metadata updates cannot alter payload fields, and verify the `edu_platform` UPDATE grant cannot alter platform audit payloads; the existing guards need integration tests in the target database.
5. No permission evaluator or action catalog changes were made. `STUDENT_NOTE_CREATE`, `STUDENT_NOTE_CORRECT`, `STUDENT_NOTE_VIEW`, and `STUDENT_LEGAL_HOLD_VIEW` above are audit event action labels, not newly registered permission actions. Any missing permission/action-catalog codes found by the reviewer remain OPEN and are not changed by C12.

## Test evidence status

Existing SQL tests cover student-note immutability/legal-hold privileges, payroll audit immutability, and payout-bank access audit immutability. C12 has not executed them. All new audit calls and required integration coverage are **written, not verified**.

## C12 follow-up — student-note view audit test

A service-level test was added at api/src/test/java/com/edu360/api/student/StudentDirectoryServiceAuditTest.java. It asserts that student-note and student legal-hold views emit their corresponding audit action codes and that the note body is not copied into audit values. The test is written, not run; this does not replace tenant-database integration verification of audit persistence, append-only triggers or grants.
