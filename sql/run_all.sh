#!/usr/bin/env bash
# EDU 360 V4.0 — build and verify the database in two throw-away PostgreSQL databases (never a production database).
# Usage: PSQL="psql -h localhost -U postgres" ./run_all.sh   (needs PostgreSQL 15+; validated on 16.15)
set -euo pipefail
PSQL=${PSQL:-psql}; D=$(cd "$(dirname "$0")" && pwd); OUT=${OUT:-$D/run_results.txt}
run(){ $PSQL -q -v ON_ERROR_STOP=1 -d "$1" -f "$D/$2"; }
: > "$OUT"
echo "# EDU 360 V4.0 database build and test run — $(date -u +%FT%TZ)" >> "$OUT"
$PSQL -d postgres -qc "DROP DATABASE IF EXISTS edu360_v4_test WITH (FORCE)" -qc "CREATE DATABASE edu360_v4_test"
$PSQL -d postgres -qc "DROP DATABASE IF EXISTS edu360_v4_ref WITH (FORCE)"  -qc "CREATE DATABASE edu360_v4_ref"
# A. acceptance tests (tests seed their own minimal reference rows). Files that need the full role/action
#    catalogue (109t 110t 111 116 122 126 146 147t 152 156t 161) are tested in B, D and E instead.
for f in 01_schema.sql 02_rules.sql 03_bindings.sql 03b_fk_indexes.sql 08_v40_rules.sql 10_v40_rolldown.sql 12_v41_platform_roles.sql 14_v41_audit_foundation.sql 15_v41_user_active_role.sql 16_v41_tenant_top_post_authority.sql 18_v41_user_sessions.sql 20_v41_never_allowed_guard.sql 22_v41_platform_audit_event_type.sql 24_v41_sign_in_security.sql 04_tests.sql; do run edu360_v4_test $f > /dev/null; done
$PSQL -q -d edu360_v4_test -f "$D/25t_seed_sprint2_refs.sql" > /dev/null  # Minimal reference fixture for Sprint 2 migration checks
run edu360_v4_test 25_sprint2_foundations.sql > /dev/null
run edu360_v4_test 26_v41_student_login_switch_guard.sql > /dev/null
run edu360_v4_test 27_v41_notification_read_state.sql > /dev/null
run edu360_v4_test 28_v41_study_material_view.sql > /dev/null
run edu360_v4_test 29_v41_institution_code_formats.sql > /dev/null
run edu360_v4_test 30_v41_exam_day_event_type.sql > /dev/null
run edu360_v4_test 32_v41_staff_login_aliases.sql > /dev/null
run edu360_v4_test 40_v41_support_session.sql > /dev/null
$PSQL -q -d edu360_v4_test -f "$D/40t_tests_support_session.sql" > /dev/null  # E4 support-session storage and OD-15 categories
run edu360_v4_test 36_v41_plan_commercial.sql > /dev/null
run edu360_v4_test 38_v41_invoice_approval_and_renewal.sql > /dev/null
run edu360_v4_test 39_v41_billing_settings.sql > /dev/null
$PSQL -q -d edu360_v4_test -f "$D/38t_tests_invoice_approval_and_renewal.sql" > /dev/null
$PSQL -q -d edu360_v4_test -f "$D/39t_tests_billing_settings.sql" > /dev/null
run edu360_v4_test 49_v41_platform_notification.sql > /dev/null
run edu360_v4_test 50_v41_platform_audit_payload_idempotency.sql > /dev/null
run edu360_v4_test 51_v41_mfa_recovery.sql > /dev/null  # MFA-01 two-step login recovery
run edu360_v4_test 52_v41_tenant_branding_logo.sql > /dev/null  # E1-S4 tenant logo storage
run edu360_v4_test 53_v41_platform_approval_delegation.sql > /dev/null
$PSQL -q -d edu360_v4_test -f "$D/53t_tests_platform_approval_delegation.sql" > /dev/null
run edu360_v4_test 44_v41_release_scheduling.sql > /dev/null  # E7-S1 release scheduling
$PSQL -q -d edu360_v4_test -f "$D/44t_tests_release_scheduling.sql" > /dev/null
run edu360_v4_test 45_v41_usage_rollup.sql > /dev/null  # E6-S1 usage rollup
$PSQL -q -d edu360_v4_test -f "$D/45t_tests_usage_rollup.sql" > /dev/null
run edu360_v4_test 54_v41_subscription_commercial_engine.sql > /dev/null
run edu360_v4_test 54t_tests_subscription_commercial_engine.sql > /dev/null
run edu360_v4_test 55_v41_term_lock_engine.sql > /dev/null
run edu360_v4_test 56_v41_rolldown_management_revocation.sql > /dev/null
run edu360_v4_test 57_v41_academic_hierarchy_constraints.sql > /dev/null
run edu360_v4_test 58_v41_department_program_section_schema.sql > /dev/null
run edu360_v4_test 61_v41_student_profile_and_guardians.sql > /dev/null
run edu360_v4_test 62_v41_student_notes_and_legal_holds.sql > /dev/null
$PSQL -q -d edu360_v4_test -f "$D/61t_tests_student_profile_guardians.sql" > /dev/null
$PSQL -q -d edu360_v4_test -f "$D/62t_tests_student_notes_legal_holds.sql" > /dev/null
run edu360_v4_test 63_v41_admission_cycles_and_applications.sql > /dev/null
run edu360_v4_test 64_v41_merit_list_and_seat_allocation.sql > /dev/null
run edu360_v4_test 65_v41_timetable_gist_constraints.sql > /dev/null
$PSQL -q -d edu360_v4_test -f "$D/65t_tests_timetable_gist_constraints.sql" > /dev/null
run edu360_v4_test 66_v41_attendance_and_medical_exemptions.sql > /dev/null
$PSQL -q -d edu360_v4_test -f "$D/66t_tests_attendance_and_medical_exemptions.sql" > /dev/null
run edu360_v4_test 67_v41_assignment_and_submission_schema.sql > /dev/null
$PSQL -q -d edu360_v4_test -f "$D/67t_tests_assignment_and_submission_schema.sql" > /dev/null
run edu360_v4_test 68_v41_exam_cycle_marks_and_report_cards.sql > /dev/null
run edu360_v4_test 69_v41_fee_read_models_and_dues.sql > /dev/null
$PSQL -q -d edu360_v4_test -f "$D/68t_tests_exam_cycle_marks_and_report_cards.sql" > /dev/null  # needs T8's app.fn_fee_balance (69), so runs after 69
$PSQL -q -d edu360_v4_test -f "$D/69t_tests_fee_read_models_and_dues.sql" > /dev/null
run edu360_v4_test 70_v41_fee_concession_and_payment_idempotency.sql > /dev/null
$PSQL -q -d edu360_v4_test -f "$D/70t_tests_fee_concession_and_payment_idempotency.sql" > /dev/null
run edu360_v4_test 93_v41_fee_setup_and_college_semester_scope.sql > /dev/null
$PSQL -q -d edu360_v4_test -f "$D/93t_tests_fee_setup_and_college_semester_scope.sql" > /dev/null
run edu360_v4_test 94_v41_fee_collection_and_dues_reports.sql > /dev/null
$PSQL -q -d edu360_v4_test -f "$D/94t_tests_fee_collection_and_dues_reports.sql" > /dev/null
run edu360_v4_test 94r_v41_fee_collection_and_dues_reports_rollback.sql > /dev/null
run edu360_v4_test 93r_v41_fee_setup_and_college_semester_scope_rollback.sql > /dev/null
run edu360_v4_test 93_v41_fee_setup_and_college_semester_scope.sql > /dev/null
run edu360_v4_test 94_v41_fee_collection_and_dues_reports.sql > /dev/null
$PSQL -q -d edu360_v4_test -f "$D/93t_tests_fee_setup_and_college_semester_scope.sql" > /dev/null
$PSQL -q -d edu360_v4_test -f "$D/94t_tests_fee_collection_and_dues_reports.sql" > /dev/null
run edu360_v4_test 71_v41_id_cards_and_certificates.sql > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_test -f "$D/71t_tests_id_cards_and_certificates.sql" > /dev/null
run edu360_v4_test 72_v41_disciplinary_and_grievance_guard.sql > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_test -f "$D/72t_tests_disciplinary_and_grievance_guard.sql" > /dev/null
run edu360_v4_test 73_v41_notices_and_communications.sql > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_test -f "$D/73t_tests_notices_and_communications.sql" > /dev/null
run edu360_v4_test 74_v41_library_and_transport_schema.sql > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_test -f "$D/74t_tests_library_and_transport_schema.sql" > /dev/null
run edu360_v4_test 75_v41_landing_cms_and_enquiries.sql > /dev/null
$PSQL -q -d edu360_v4_test -f "$D/75t_tests_landing_cms_and_enquiries.sql" > /dev/null
run edu360_v4_test 76_v41_staff_attendance_checkin.sql > /dev/null
run edu360_v4_test 99_v41_staff_attendance_rules.sql > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_test -f "$D/99t_tests_staff_attendance_rules.sql" > /dev/null
run edu360_v4_test 100_v41_staff_attendance_corrections.sql > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_test -f "$D/100t_tests_staff_attendance_corrections.sql" > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_test -f "$D/76t_tests_staff_attendance_checkin.sql" > /dev/null
run edu360_v4_test 113_v41_staff_checkin_consent_and_retention.sql > /dev/null  # check-in consent + selfie retention purge (renumbered from 78)
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_test -f "$D/113t_tests_staff_checkin_consent_and_retention.sql" > /dev/null
run edu360_v4_test 77_v41_import_sign_in_sheet.sql > /dev/null
run edu360_v4_test 78_v41_email_outbox.sql > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_test -f "$D/77t_tests_import_sign_in_sheet.sql" > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_test -f "$D/78t_tests_email_outbox.sql" > /dev/null
run edu360_v4_test 79_v41_academic_period_structures.sql > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_test -f "$D/79t_tests_academic_period_structures.sql" > /dev/null
run edu360_v4_test 80_v41_rooms_and_subject_categories.sql > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_test -f "$D/80t_tests_rooms_and_subject_categories.sql" > /dev/null
# Exercise C2 rollback ownership with migration 65 present, then reapply in numeric order.
run edu360_v4_test 80r_v41_rooms_and_subject_categories_rollback.sql > /dev/null
run edu360_v4_test 79r_v41_academic_period_structures_rollback.sql > /dev/null
run edu360_v4_test 79_v41_academic_period_structures.sql > /dev/null
run edu360_v4_test 80_v41_rooms_and_subject_categories.sql > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_test -f "$D/79t_tests_academic_period_structures.sql" > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_test -f "$D/80t_tests_rooms_and_subject_categories.sql" > /dev/null
run edu360_v4_test 81_v41_student_onboarding.sql > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_test -f "$D/81t_v41_student_onboarding.sql" > /dev/null
run edu360_v4_test 82_v41_student_documents.sql > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_test -f "$D/82t_v41_student_documents_test.sql" > /dev/null
# C16 communication, library, transport, certificates and case lifecycle (SQL 106/107 only).
run edu360_v4_test 106_v41_c16_communications_library_transport.sql > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_test -f "$D/106t_tests_c16_communications_library_transport.sql" > /dev/null
run edu360_v4_test 107_v41_c16_certificates_grievances_discipline.sql > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_test -f "$D/107t_tests_c16_certificates_grievances_discipline.sql" > /dev/null
run edu360_v4_test 109_v41_c18_community_posts.sql > /dev/null
run edu360_v4_test 110_v41_c18_community_events.sql > /dev/null
# C5 staff leave policy and idempotent accrual ledger (migrations 85/86).
run edu360_v4_test 85_v41_leave_policy.sql > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_test -f "$D/85t_tests_staff_leave_policy.sql" > /dev/null
run edu360_v4_test 86_v41_leave_accrual.sql > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_test -f "$D/86t_tests_staff_leave_accrual.sql" > /dev/null
# C6 salary structure, monthly payroll, independent approval, lock/unlock and payslip audit.
run edu360_v4_test 124_v41_payroll_approval_processes.sql > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_test -f "$D/124t_tests_payroll_approval_processes.sql" > /dev/null
run edu360_v4_test 87_v41_salary_structure.sql > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_test -f "$D/87t_tests_salary_structure.sql" > /dev/null
run edu360_v4_test 88_v41_payroll_run.sql > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_test -f "$D/88t_tests_payroll_run.sql" > /dev/null
run edu360_v4_test 89_v41_payroll_approval_lock_payslips.sql > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_test -f "$D/89t_tests_payroll_approval_lock_payslips.sql" > /dev/null
# 177 needs the tables of both 89 and 109. Only here are they present together (89 is rolled back below), so its round trip is
# here too: apply, rollback, re-apply twice (idempotent), test. Section E tests it again in the real setup order.
run edu360_v4_test 177_v41_shared_trigger_fixes.sql > /dev/null
run edu360_v4_test 177r_v41_shared_trigger_fixes_rollback.sql > /dev/null
$PSQL -At -d edu360_v4_test -c "SELECT 'RBCHECK | 177 rollback | '||CASE WHEN pg_get_functiondef('app.fn_community_flag_text()'::regprocedure) LIKE '%AND TG_TABLE_NAME=''community_post'' AND%' AND pg_get_functiondef('app.fn_payroll_line_lock_guard()'::regprocedure) LIKE '%AND TG_TABLE_NAME=''payroll_line''%' THEN 'OK' ELSE 'MISMATCH' END" >> "$OUT"
run edu360_v4_test 177_v41_shared_trigger_fixes.sql > /dev/null
run edu360_v4_test 177_v41_shared_trigger_fixes.sql > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_test -f "$D/177t_tests_v41_shared_trigger_fixes.sql" > /dev/null
# 180 also changes payroll_line, which exists only here (88r removes it below): apply, rollback, apply twice, test.
run edu360_v4_test 180_v41_unpaid_off_days.sql > /dev/null
run edu360_v4_test 180r_v41_unpaid_off_days_rollback.sql > /dev/null
run edu360_v4_test 180_v41_unpaid_off_days.sql > /dev/null
run edu360_v4_test 180_v41_unpaid_off_days.sql > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_test -f "$D/180t_tests_unpaid_off_days.sql" > /dev/null
# C7 deterministic timetable generation schema and rollback contracts.
run edu360_v4_test 90_v41_timetable_requirements_and_teacher_availability.sql > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_test -f "$D/90t_tests_timetable_requirements_and_teacher_availability.sql" > /dev/null
run edu360_v4_test 91_v41_timetable_generation_runs.sql > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_test -f "$D/91t_tests_timetable_generation_runs.sql" > /dev/null
run edu360_v4_test 92_v41_timetable_pins.sql > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_test -f "$D/92t_tests_timetable_pins.sql" > /dev/null
# C6 staff payout account revisions, shared-inbox decisions and full-number access audit.
run edu360_v4_test 95_v41_staff_payout_bank.sql > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_test -f "$D/95t_tests_staff_payout_bank.sql" > /dev/null
run edu360_v4_test 102_v41_staff_payout_bank_access_audit.sql > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_test -f "$D/102t_tests_staff_payout_bank_access_audit.sql" > /dev/null
# C12 SQL 97/98: shared rate-limit counters and staged bank field-encryption storage.
run edu360_v4_test 97_v41_c12_rate_limit_buckets.sql > /dev/null
run edu360_v4_test 166_v41_rate_limit_and_calendar_types.sql > /dev/null  # corrects the counter of 97 (and the event types of 110), so 97t can pass
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_test -f "$D/97t_tests_c12_rate_limit_buckets.sql" > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_test -f "$D/166t_tests_rate_limit_and_calendar_types.sql" > /dev/null
run edu360_v4_test 98_v41_c12_staff_bank_field_encryption.sql > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_test -f "$D/98t_tests_c12_staff_bank_field_encryption.sql" > /dev/null
# C12 rollback checks run before the C6 bank tables are removed.
run edu360_v4_test 98r_v41_c12_staff_bank_field_encryption_rollback.sql > /dev/null
run edu360_v4_test 97r_v41_c12_rate_limit_buckets_rollback.sql > /dev/null
run edu360_v4_test 92r_v41_timetable_pins_rollback.sql > /dev/null
run edu360_v4_test 91r_v41_timetable_generation_runs_rollback.sql > /dev/null
run edu360_v4_test 90r_v41_timetable_requirements_and_teacher_availability_rollback.sql > /dev/null
# C6 bank-detail and audit rollbacks precede the payroll schema rollback.
run edu360_v4_test 102r_v41_staff_payout_bank_access_audit_rollback.sql > /dev/null
run edu360_v4_test 95r_v41_staff_payout_bank_rollback.sql > /dev/null
# C6 rollback in reverse dependency order; schema tests create no payroll rows.
run edu360_v4_test 89r_v41_payroll_approval_lock_payslips_rollback.sql > /dev/null
run edu360_v4_test 88r_v41_payroll_run_rollback.sql > /dev/null
run edu360_v4_test 87r_v41_salary_structure_rollback.sql > /dev/null
# Exercise C5 rollback paths; no applied accrual runs are created by the schema tests.
run edu360_v4_test 86r_v41_leave_accrual_rollback.sql > /dev/null
run edu360_v4_test 85r_v41_leave_policy_rollback.sql > /dev/null
$PSQL -q -d edu360_v4_test -f "$D/57_58_migration_smoke_tests.sql" > /dev/null
run edu360_v4_test 59_v41_staff_qualification_and_leave_indexes.sql > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_test -f "$D/59t_tests_staff_qualification_and_leave.sql" > /dev/null
run edu360_v4_test 60_v41_leave_delegation.sql > /dev/null
$PSQL -q -d edu360_v4_test -f "$D/60t_tests_leave_delegation.sql" > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_test -f "$D/57_58_migration_smoke_tests.sql" > /dev/null
$PSQL -q -d edu360_v4_test -f "$D/55t_tests_term_lock_engine.sql" > /dev/null
$PSQL -q -d edu360_v4_test -f "$D/56t_tests_rolldown_management_revocation.sql" > /dev/null
run edu360_v4_test 42_v41_deletion_retention_waiver.sql > /dev/null  # E5-S2 deletion retention waiver
$PSQL -q -d edu360_v4_test -f "$D/42t_tests_deletion_retention_waiver.sql" > /dev/null
$PSQL -q -d edu360_v4_test -f "$D/52t_tests_tenant_branding_logo.sql" > /dev/null
$PSQL -q -d edu360_v4_test -f "$D/36t_tests_plan_commercial.sql" > /dev/null
$PSQL -q -d edu360_v4_test -f "$D/49t_tests_platform_notification.sql" > /dev/null
$PSQL -q -d edu360_v4_test -f "$D/50t_tests_platform_audit_payload_idempotency.sql" > /dev/null
$PSQL -q -d edu360_v4_test -f "$D/07_tests_extra.sql" > /dev/null      # new connection: settings never set (DB-55..59)
$PSQL -q -d edu360_v4_test -f "$D/09_tests_v40.sql"  > /dev/null      # V4.0 tests DB-60..79
$PSQL -q -d edu360_v4_test -f "$D/11_tests_rolldown.sql" > /dev/null  # V4.0 role roll-down tests DB-80..97
$PSQL -q -d edu360_v4_test -f "$D/13_tests_platform_roles.sql" > /dev/null  # V4.1 platform role tests DB-98..112
$PSQL -q -d edu360_v4_test -f "$D/17_tests_tenant_top_post.sql" > /dev/null  # V4.1 tenant top post tests DB-113..125
$PSQL -q -d edu360_v4_test -f "$D/19_tests_user_sessions.sql" > /dev/null  # V4.1 multi-device session tests DB-126..137 (SES-01)
$PSQL -q -d edu360_v4_test -f "$D/21_tests_audit_guard_v41.sql" > /dev/null  # V4.1 B6 tests DB-150..201 (Q-01 tenant audit, Q-04 never-allowed, Q-05 files 14-16)
$PSQL -q -d edu360_v4_test -f "$D/22t_tests_platform_b4.sql" > /dev/null  # V4.1 B4 tests DB-210..212 (file 22)
$PSQL -q -d edu360_v4_test -f "$D/25t_tests_sprint2_foundations.sql" > /dev/null  # Sprint 2 Chunk 1 SQL checks
$PSQL -q -d edu360_v4_test -f "$D/26t_tests_student_login_switch_guard.sql" > /dev/null  # Sprint 2 A8 login-switch guard
$PSQL -q -d edu360_v4_test -f "$D/27t_tests_notification_read_state.sql" > /dev/null  # B9 notification read-state checks
$PSQL -q -d edu360_v4_test -f "$D/28t_tests_study_material_view.sql" > /dev/null  # B5 student/guardian material access action
$PSQL -q -d edu360_v4_test -f "$D/29t_tests_institution_code_formats.sql" > /dev/null  # B3.0 code-format storage
$PSQL -q -d edu360_v4_test -f "$D/30t_tests_exam_day_event_type.sql" > /dev/null  # DEC-23 typed exam days
$PSQL -q -d edu360_v4_test -f "$D/32t_tests_staff_login_aliases.sql" > /dev/null  # Verified secondary staff login aliases
# Migrations that were missing from this runner (C4, C14, C15) plus the renumbered file-purpose reconcile (was 77).
run edu360_v4_test 83_v41_staff_onboarding_checklist.sql > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_test -f "$D/83t_tests_staff_onboarding_checklist.sql" > /dev/null
run edu360_v4_test 84_v41_staff_onboarding_bulk.sql > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_test -f "$D/84t_tests_staff_onboarding_bulk.sql" > /dev/null
run edu360_v4_test 101_v41_daily_modules_gaps.sql > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_test -f "$D/101t_v41_daily_modules_gaps.sql" > /dev/null
run edu360_v4_test 114_v41_daily_modules_gaps_2.sql > /dev/null  # renumbered from a second 102
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_test -f "$D/114t_v41_daily_modules_gaps_2.sql" > /dev/null
run edu360_v4_test 115_v41_platform_invoice_cancel_and_ticket_comments.sql > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_test -f "$D/115t_v41_platform_invoice_cancel_and_ticket_comments.sql" > /dev/null
run edu360_v4_test 117_v41_school_admin_setup_permissions.sql > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_test -f "$D/117t_tests_school_admin_setup_permissions.sql" > /dev/null
run edu360_v4_test 118_v41_room_legacy_columns_optional.sql > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_test -f "$D/118t_tests_room_legacy_columns_optional.sql" > /dev/null
run edu360_v4_test 119_v41_school_exam_cycles.sql > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_test -f "$D/119t_tests_school_exam_cycles.sql" > /dev/null
run edu360_v4_test 120_v41_attendance_step_in_marker.sql > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_test -f "$D/120t_tests_attendance_step_in_marker.sql" > /dev/null
run edu360_v4_test 121_v41_term_open_until_locked.sql > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_test -f "$D/121t_tests_term_open_until_locked.sql" > /dev/null
run edu360_v4_test 123_v41_attendance_session_draft.sql > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_test -f "$D/123t_tests_attendance_session_draft.sql" > /dev/null
run edu360_v4_test 103_v41_promotion_execution_and_undo.sql > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_test -f "$D/103t_tests_promotion_execution_and_undo.sql" > /dev/null
run edu360_v4_test 104_v41_academic_year_rollover.sql > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_test -f "$D/104t_tests_academic_year_rollover.sql" > /dev/null
run edu360_v4_test 105_v41_admission_enquiries_and_checklist.sql > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_test -f "$D/105t_tests_admission_enquiries_and_checklist.sql" > /dev/null
run edu360_v4_test 128_v41_admission_cycle_class.sql > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_test -f "$D/128t_tests_admission_cycle_class.sql" > /dev/null
run edu360_v4_test 130_v41_owner_staff_checkin_review.sql > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_test -f "$D/130t_tests_owner_staff_checkin_review.sql" > /dev/null
run edu360_v4_test 131_v41_staff_emergency_contact.sql > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_test -f "$D/131t_tests_staff_emergency_contact.sql" > /dev/null
run edu360_v4_test 132_v41_standalone_owner_actions.sql > /dev/null
run edu360_v4_test 133_v41_temporary_password_vault.sql > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_test -f "$D/133t_tests_temporary_password_vault.sql" > /dev/null
run edu360_v4_test 134_v41_platform_temporary_password_vault.sql > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_test -f "$D/134t_tests_platform_temporary_password_vault.sql" > /dev/null
run edu360_v4_test 135_v41_checkin_location_address.sql > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_test -f "$D/135t_tests_checkin_location_address.sql" > /dev/null
run edu360_v4_test 136_v41_guardian_contact_without_login.sql > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_test -f "$D/136t_tests_guardian_contact_without_login.sql" > /dev/null
run edu360_v4_test 137_v41_standalone_school_hierarchy.sql > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_test -f "$D/137t_tests_standalone_school_hierarchy.sql" > /dev/null
run edu360_v4_test 138_v41_standalone_management_visibility.sql > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_test -f "$D/138t_tests_standalone_management_visibility.sql" > /dev/null
run edu360_v4_test 139_v41_exam_timetable_approval.sql > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_test -f "$D/139t_tests_exam_timetable_approval.sql" > /dev/null
run edu360_v4_test 140_v41_weekly_off_half_day.sql > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_test -f "$D/140t_tests_weekly_off_half_day.sql" > /dev/null
run edu360_v4_test 141_v41_weekly_off_half_day_periods.sql > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_test -f "$D/141t_tests_weekly_off_half_day_periods.sql" > /dev/null
run edu360_v4_test 142_v41_notification_triggers.sql > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_test -f "$D/142t_tests_notification_triggers.sql" > /dev/null
run edu360_v4_test 143_v41_standalone_grievance_fallback.sql > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_test -f "$D/143t_tests_standalone_grievance_fallback.sql" > /dev/null
run edu360_v4_test 144_v41_staff_profile_full_details.sql > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_test -f "$D/144t_tests_staff_profile_full_details.sql" > /dev/null
run edu360_v4_test 145_v41_subject_allocation_reassign.sql > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_test -f "$D/145t_tests_subject_allocation_reassign.sql" > /dev/null
run edu360_v4_test 147_v41_standalone_school_admin_notice_submit.sql > /dev/null
run edu360_v4_test 148_v41_student_record_borrowers_passengers.sql > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_test -f "$D/148t_tests_student_record_borrowers_passengers.sql" > /dev/null
run edu360_v4_test 149_v41_exam_timetable_process.sql > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_test -f "$D/149t_tests_exam_timetable_process.sql" > /dev/null
run edu360_v4_test 151_v41_id_card_template_holder_type.sql > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_test -f "$D/151t_tests_id_card_template_holder_type.sql" > /dev/null
run edu360_v4_test 153_v41_qa_retest_repairs.sql > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_test -f "$D/153t_tests_qa_retest_repairs.sql" > /dev/null
run edu360_v4_test 154_v41_id_card_without_sign_in.sql > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_test -f "$D/154t_tests_id_card_without_sign_in.sql" > /dev/null
run edu360_v4_test 155_v41_exam_cycle_result_publication.sql > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_test -f "$D/155t_tests_exam_cycle_result_publication.sql" > /dev/null
run edu360_v4_test 156_v41_school_marks_paper_approval.sql > /dev/null
run edu360_v4_test 157_v41_notice_reject_withdraw.sql > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_test -f "$D/157t_tests_notice_reject_withdraw.sql" > /dev/null
run edu360_v4_test 158_v41_fee_balance_from_overdue_installments.sql > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_test -f "$D/158t_tests_fee_balance_from_overdue_installments.sql" > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_test -f "$D/132t_tests_standalone_owner_actions.sql" > /dev/null
run edu360_v4_test 112_v41_file_purpose_reconcile.sql > /dev/null  # last: it only adds purposes later migrations dropped
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_test -f "$D/112t_tests_file_purpose_reconcile.sql" > /dev/null
run edu360_v4_test 159_v41_file_purpose_reconcile_again.sql > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_test -f "$D/159t_tests_file_purpose_reconcile_again.sql" > /dev/null
run edu360_v4_test 160_v41_report_card_withdraw.sql > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_test -f "$D/160t_tests_report_card_withdraw.sql" > /dev/null
run edu360_v4_test 162_v41_exam_draft_delete.sql > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_test -f "$D/162t_tests_exam_draft_delete.sql" > /dev/null
run edu360_v4_test 163_v41_standalone_college_hierarchy.sql > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_test -f "$D/163t_tests_standalone_college_hierarchy.sql" > /dev/null
run edu360_v4_test 164_v41_student_leave.sql > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_test -f "$D/164t_tests_student_leave.sql" > /dev/null
run edu360_v4_test 165_v41_document_designs.sql > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_test -f "$D/165t_tests_document_designs.sql" > /dev/null
run edu360_v4_test 168_v41_homework_alert.sql > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_test -f "$D/168t_tests_homework_alert.sql" > /dev/null
run edu360_v4_test 169_v41_library_fee_type.sql > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_test -f "$D/169t_tests_library_fee_type.sql" > /dev/null
run edu360_v4_test 169b_v41_restore_learning_tables.sql > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_test -f "$D/169bt_tests_v41_restore_learning_tables.sql" > /dev/null
run edu360_v4_test 171_v41_library_fine_waiver_process.sql > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_test -f "$D/171t_tests_library_fine_waiver_process.sql" > /dev/null
run edu360_v4_test 170_v41_learning_features.sql > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_test -f "$D/170t_tests_learning_features.sql" > /dev/null
run edu360_v4_test 172_v41_exam_features.sql > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_test -f "$D/172t_tests_exam_features.sql" > /dev/null
run edu360_v4_test 173_v41_result_publisher.sql > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_test -f "$D/173t_tests_result_publisher.sql" > /dev/null
run edu360_v4_test 174_v41_leave_features.sql > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_test -f "$D/174t_tests_leave_features.sql" > /dev/null
run edu360_v4_test 175_v41_attendance_features.sql > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_test -f "$D/175t_tests_attendance_features.sql" > /dev/null
run edu360_v4_test 176_v41_risk_features.sql > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_test -f "$D/176t_tests_risk_features.sql" > /dev/null
run edu360_v4_test 178_v41_scholarships.sql > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_test -f "$D/178t_tests_scholarships.sql" > /dev/null
run edu360_v4_test 179_v41_late_fee_rules_and_waivers.sql > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_test -f "$D/179t_tests_late_fee_rules_and_waivers.sql" > /dev/null
run edu360_v4_test 180_v41_unpaid_off_days.sql > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_test -f "$D/180t_tests_unpaid_off_days.sql" > /dev/null
run edu360_v4_test 167_v41_tenant_logo_by_admin.sql > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_test -f "$D/167t_tests_tenant_logo_by_admin.sql" > /dev/null
$PSQL -At -d edu360_v4_test -c "SELECT test_id||' | '||outcome||' | '||rule||' | '||detail FROM public.test_result ORDER BY id" >> "$OUT"
$PSQL -At -d edu360_v4_test -c "SELECT 'SUMMARY | '||outcome||' | '||count(*) FROM public.test_result GROUP BY outcome" >> "$OUT"
# B. full V3.3 reference data and count checks (AC-S5), plus idempotent second load
for f in 01_schema.sql 02_rules.sql 03_bindings.sql 03b_fk_indexes.sql 08_v40_rules.sql 10_v40_rolldown.sql 05_ref_data.sql; do run edu360_v4_ref $f > /dev/null; done
$PSQL -At -d edu360_v4_ref -f "$D/06_ref_checks.sql" | sed 's/^/REFCHECK | /' >> "$OUT"   # V3.3 baseline counts
run edu360_v4_ref 10d_v40_rolldown_ref.sql > /dev/null
run edu360_v4_ref 29_v41_institution_code_formats.sql > /dev/null
run edu360_v4_ref 31_v41_staff_record_view_grants.sql > /dev/null
run edu360_v4_ref 32_v41_staff_login_aliases.sql > /dev/null
run edu360_v4_ref 33_v41_study_material_leadership_grants.sql > /dev/null
run edu360_v4_ref 40_v41_support_session.sql > /dev/null
$PSQL -q -d edu360_v4_ref -f "$D/40t_tests_support_session.sql" > /dev/null
run edu360_v4_ref 41_v41_support_readable.sql > /dev/null
$PSQL -q -d edu360_v4_ref -f "$D/41t_tests_support_readable.sql" > /dev/null
run edu360_v4_ref 49_v41_platform_notification.sql > /dev/null
run edu360_v4_ref 50_v41_platform_audit_payload_idempotency.sql > /dev/null
$PSQL -q -d edu360_v4_ref -f "$D/49t_tests_platform_notification.sql" > /dev/null
$PSQL -q -d edu360_v4_ref -f "$D/50t_tests_platform_audit_payload_idempotency.sql" > /dev/null
run edu360_v4_ref 36_v41_plan_commercial.sql > /dev/null
run edu360_v4_ref 54_v41_subscription_commercial_engine.sql > /dev/null
run edu360_v4_ref 55_v41_term_lock_engine.sql > /dev/null
run edu360_v4_ref 56_v41_rolldown_management_revocation.sql > /dev/null
run edu360_v4_ref 57_v41_academic_hierarchy_constraints.sql > /dev/null
run edu360_v4_ref 58_v41_department_program_section_schema.sql > /dev/null
run edu360_v4_ref 61_v41_student_profile_and_guardians.sql > /dev/null
run edu360_v4_ref 62_v41_student_notes_and_legal_holds.sql > /dev/null
$PSQL -q -d edu360_v4_ref -f "$D/61t_tests_student_profile_guardians.sql" > /dev/null
$PSQL -q -d edu360_v4_ref -f "$D/62t_tests_student_notes_legal_holds.sql" > /dev/null
run edu360_v4_ref 63_v41_admission_cycles_and_applications.sql > /dev/null
run edu360_v4_ref 64_v41_merit_list_and_seat_allocation.sql > /dev/null
run edu360_v4_ref 65_v41_timetable_gist_constraints.sql > /dev/null
$PSQL -q -d edu360_v4_ref -f "$D/65t_tests_timetable_gist_constraints.sql" > /dev/null
run edu360_v4_ref 66_v41_attendance_and_medical_exemptions.sql > /dev/null
$PSQL -q -d edu360_v4_ref -f "$D/66t_tests_attendance_and_medical_exemptions.sql" > /dev/null
run edu360_v4_ref 67_v41_assignment_and_submission_schema.sql > /dev/null
run edu360_v4_ref 68_v41_exam_cycle_marks_and_report_cards.sql > /dev/null
run edu360_v4_ref 69_v41_fee_read_models_and_dues.sql > /dev/null
run edu360_v4_ref 70_v41_fee_concession_and_payment_idempotency.sql > /dev/null
run edu360_v4_ref 93_v41_fee_setup_and_college_semester_scope.sql > /dev/null
run edu360_v4_ref 94_v41_fee_collection_and_dues_reports.sql > /dev/null
# Needed by 126, 143, 148, 151, 153, 154 157 and 166 below. 51 comes first: its fixed grant numbers (9200+) must still be free.
for f in 51_v41_mfa_recovery.sql 15_v41_user_active_role.sql 71_v41_id_cards_and_certificates.sql 72_v41_disciplinary_and_grievance_guard.sql 73_v41_notices_and_communications.sql 74_v41_library_and_transport_schema.sql 106_v41_c16_communications_library_transport.sql 107_v41_c16_certificates_grievances_discipline.sql 97_v41_c12_rate_limit_buckets.sql; do run edu360_v4_ref $f > /dev/null; done
run edu360_v4_ref 75_v41_landing_cms_and_enquiries.sql > /dev/null
$PSQL -q -d edu360_v4_ref -f "$D/75t_tests_landing_cms_and_enquiries.sql" > /dev/null
run edu360_v4_ref 76_v41_staff_attendance_checkin.sql > /dev/null
run edu360_v4_ref 99_v41_staff_attendance_rules.sql > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_ref -f "$D/99t_tests_staff_attendance_rules.sql" > /dev/null
run edu360_v4_ref 100_v41_staff_attendance_corrections.sql > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_ref -f "$D/100t_tests_staff_attendance_corrections.sql" > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_ref -f "$D/76t_tests_staff_attendance_checkin.sql" > /dev/null
run edu360_v4_ref 113_v41_staff_checkin_consent_and_retention.sql > /dev/null  # check-in consent + selfie retention purge (renumbered from 78)
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_ref -f "$D/113t_tests_staff_checkin_consent_and_retention.sql" > /dev/null
run edu360_v4_ref 77_v41_import_sign_in_sheet.sql > /dev/null
run edu360_v4_ref 78_v41_email_outbox.sql > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_ref -f "$D/77t_tests_import_sign_in_sheet.sql" > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_ref -f "$D/78t_tests_email_outbox.sql" > /dev/null
run edu360_v4_ref 79_v41_academic_period_structures.sql > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_ref -f "$D/79t_tests_academic_period_structures.sql" > /dev/null
run edu360_v4_ref 80_v41_rooms_and_subject_categories.sql > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_ref -f "$D/80t_tests_rooms_and_subject_categories.sql" > /dev/null
run edu360_v4_ref 90_v41_timetable_requirements_and_teacher_availability.sql > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_ref -f "$D/90t_tests_timetable_requirements_and_teacher_availability.sql" > /dev/null
run edu360_v4_ref 91_v41_timetable_generation_runs.sql > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_ref -f "$D/91t_tests_timetable_generation_runs.sql" > /dev/null
run edu360_v4_ref 92_v41_timetable_pins.sql > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_ref -f "$D/92t_tests_timetable_pins.sql" > /dev/null
run edu360_v4_ref 81_v41_student_onboarding.sql > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_ref -f "$D/81t_v41_student_onboarding.sql" > /dev/null
run edu360_v4_ref 82_v41_student_documents.sql > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_ref -f "$D/82t_v41_student_documents_test.sql" > /dev/null
# Migrations that were missing from this runner (C4, C14, C15) plus the renumbered file-purpose reconcile (was 77).
run edu360_v4_ref 83_v41_staff_onboarding_checklist.sql > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_ref -f "$D/83t_tests_staff_onboarding_checklist.sql" > /dev/null
run edu360_v4_ref 84_v41_staff_onboarding_bulk.sql > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_ref -f "$D/84t_tests_staff_onboarding_bulk.sql" > /dev/null
run edu360_v4_ref 101_v41_daily_modules_gaps.sql > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_ref -f "$D/101t_v41_daily_modules_gaps.sql" > /dev/null
run edu360_v4_ref 114_v41_daily_modules_gaps_2.sql > /dev/null  # renumbered from a second 102
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_ref -f "$D/114t_v41_daily_modules_gaps_2.sql" > /dev/null
run edu360_v4_ref 115_v41_platform_invoice_cancel_and_ticket_comments.sql > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_ref -f "$D/115t_v41_platform_invoice_cancel_and_ticket_comments.sql" > /dev/null
run edu360_v4_ref 116_v41_owner_post_grants.sql > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_ref -f "$D/116t_v41_owner_post_grants.sql" > /dev/null
run edu360_v4_ref 117_v41_school_admin_setup_permissions.sql > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_ref -f "$D/117t_tests_school_admin_setup_permissions.sql" > /dev/null
run edu360_v4_ref 118_v41_room_legacy_columns_optional.sql > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_ref -f "$D/118t_tests_room_legacy_columns_optional.sql" > /dev/null
run edu360_v4_ref 119_v41_school_exam_cycles.sql > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_ref -f "$D/119t_tests_school_exam_cycles.sql" > /dev/null
run edu360_v4_ref 120_v41_attendance_step_in_marker.sql > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_ref -f "$D/120t_tests_attendance_step_in_marker.sql" > /dev/null
run edu360_v4_ref 121_v41_term_open_until_locked.sql > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_ref -f "$D/121t_tests_term_open_until_locked.sql" > /dev/null
run edu360_v4_ref 122_v41_school_admin_term_lock.sql > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_ref -f "$D/122t_tests_school_admin_term_lock.sql" > /dev/null
run edu360_v4_ref 123_v41_attendance_session_draft.sql > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_ref -f "$D/123t_tests_attendance_session_draft.sql" > /dev/null
run edu360_v4_ref 124_v41_payroll_approval_processes.sql > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_ref -f "$D/124t_tests_payroll_approval_processes.sql" > /dev/null
run edu360_v4_ref 126_v41_school_admin_library_certificate_permissions.sql > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_ref -f "$D/126t_tests_school_admin_library_certificate_permissions.sql" > /dev/null
run edu360_v4_ref 103_v41_promotion_execution_and_undo.sql > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_ref -f "$D/103t_tests_promotion_execution_and_undo.sql" > /dev/null
run edu360_v4_ref 104_v41_academic_year_rollover.sql > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_ref -f "$D/104t_tests_academic_year_rollover.sql" > /dev/null
run edu360_v4_ref 105_v41_admission_enquiries_and_checklist.sql > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_ref -f "$D/105t_tests_admission_enquiries_and_checklist.sql" > /dev/null
run edu360_v4_ref 128_v41_admission_cycle_class.sql > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_ref -f "$D/128t_tests_admission_cycle_class.sql" > /dev/null
run edu360_v4_ref 130_v41_owner_staff_checkin_review.sql > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_ref -f "$D/130t_tests_owner_staff_checkin_review.sql" > /dev/null
run edu360_v4_ref 131_v41_staff_emergency_contact.sql > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_ref -f "$D/131t_tests_staff_emergency_contact.sql" > /dev/null
run edu360_v4_ref 132_v41_standalone_owner_actions.sql > /dev/null
run edu360_v4_ref 133_v41_temporary_password_vault.sql > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_ref -f "$D/133t_tests_temporary_password_vault.sql" > /dev/null
run edu360_v4_ref 134_v41_platform_temporary_password_vault.sql > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_ref -f "$D/134t_tests_platform_temporary_password_vault.sql" > /dev/null
run edu360_v4_ref 135_v41_checkin_location_address.sql > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_ref -f "$D/135t_tests_checkin_location_address.sql" > /dev/null
run edu360_v4_ref 136_v41_guardian_contact_without_login.sql > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_ref -f "$D/136t_tests_guardian_contact_without_login.sql" > /dev/null
run edu360_v4_ref 137_v41_standalone_school_hierarchy.sql > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_ref -f "$D/137t_tests_standalone_school_hierarchy.sql" > /dev/null
run edu360_v4_ref 138_v41_standalone_management_visibility.sql > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_ref -f "$D/138t_tests_standalone_management_visibility.sql" > /dev/null
run edu360_v4_ref 139_v41_exam_timetable_approval.sql > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_ref -f "$D/139t_tests_exam_timetable_approval.sql" > /dev/null
run edu360_v4_ref 140_v41_weekly_off_half_day.sql > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_ref -f "$D/140t_tests_weekly_off_half_day.sql" > /dev/null
run edu360_v4_ref 141_v41_weekly_off_half_day_periods.sql > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_ref -f "$D/141t_tests_weekly_off_half_day_periods.sql" > /dev/null
run edu360_v4_ref 142_v41_notification_triggers.sql > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_ref -f "$D/142t_tests_notification_triggers.sql" > /dev/null
run edu360_v4_ref 143_v41_standalone_grievance_fallback.sql > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_ref -f "$D/143t_tests_standalone_grievance_fallback.sql" > /dev/null
run edu360_v4_ref 144_v41_staff_profile_full_details.sql > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_ref -f "$D/144t_tests_staff_profile_full_details.sql" > /dev/null
run edu360_v4_ref 145_v41_subject_allocation_reassign.sql > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_ref -f "$D/145t_tests_subject_allocation_reassign.sql" > /dev/null
run edu360_v4_ref 146_v41_weekly_requirement_zero_periods.sql > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_ref -f "$D/146t_tests_subject_weekly_requirement_zero.sql" > /dev/null
run edu360_v4_ref 147_v41_standalone_school_admin_notice_submit.sql > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_ref -f "$D/147t_tests_standalone_school_admin_notice_submit.sql" > /dev/null
run edu360_v4_ref 148_v41_student_record_borrowers_passengers.sql > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_ref -f "$D/148t_tests_student_record_borrowers_passengers.sql" > /dev/null
run edu360_v4_ref 149_v41_exam_timetable_process.sql > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_ref -f "$D/149t_tests_exam_timetable_process.sql" > /dev/null
run edu360_v4_ref 151_v41_id_card_template_holder_type.sql > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_ref -f "$D/151t_tests_id_card_template_holder_type.sql" > /dev/null
run edu360_v4_ref 152_v41_qa_fee_payroll_permissions.sql > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_ref -f "$D/152t_tests_qa_fee_payroll_permissions.sql" > /dev/null
run edu360_v4_ref 153_v41_qa_retest_repairs.sql > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_ref -f "$D/153t_tests_qa_retest_repairs.sql" > /dev/null
run edu360_v4_ref 154_v41_id_card_without_sign_in.sql > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_ref -f "$D/154t_tests_id_card_without_sign_in.sql" > /dev/null
run edu360_v4_ref 155_v41_exam_cycle_result_publication.sql > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_ref -f "$D/155t_tests_exam_cycle_result_publication.sql" > /dev/null
run edu360_v4_ref 156_v41_school_marks_paper_approval.sql > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_ref -f "$D/156t_tests_school_marks_paper_approval.sql" > /dev/null
run edu360_v4_ref 157_v41_notice_reject_withdraw.sql > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_ref -f "$D/157t_tests_notice_reject_withdraw.sql" > /dev/null
run edu360_v4_ref 158_v41_fee_balance_from_overdue_installments.sql > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_ref -f "$D/158t_tests_fee_balance_from_overdue_installments.sql" > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_ref -f "$D/132t_tests_standalone_owner_actions.sql" > /dev/null
run edu360_v4_ref 112_v41_file_purpose_reconcile.sql > /dev/null  # last: it only adds purposes later migrations dropped
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_ref -f "$D/112t_tests_file_purpose_reconcile.sql" > /dev/null
run edu360_v4_ref 159_v41_file_purpose_reconcile_again.sql > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_ref -f "$D/159t_tests_file_purpose_reconcile_again.sql" > /dev/null
run edu360_v4_ref 160_v41_report_card_withdraw.sql > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_ref -f "$D/160t_tests_report_card_withdraw.sql" > /dev/null
run edu360_v4_ref 161_v41_school_admin_fee_policy.sql > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_ref -f "$D/161t_tests_school_admin_fee_policy.sql" > /dev/null
run edu360_v4_ref 162_v41_exam_draft_delete.sql > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_ref -f "$D/162t_tests_exam_draft_delete.sql" > /dev/null
run edu360_v4_ref 163_v41_standalone_college_hierarchy.sql > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_ref -f "$D/163t_tests_standalone_college_hierarchy.sql" > /dev/null
# 163 round trip: rollback, re-apply twice (idempotent), test again.
run edu360_v4_ref 163r_v41_standalone_college_hierarchy_rollback.sql > /dev/null
$PSQL -At -d edu360_v4_ref -c "SELECT 'RBCHECK | 163 rollback | '||CASE WHEN to_regprocedure('app.fn_is_standalone_college(uuid)') IS NULL AND NOT EXISTS (SELECT 1 FROM ref.role_rolldown_default WHERE context = 'STANDALONE_COLLEGE') AND pg_get_functiondef('app.fn_rolldown_resolve(uuid,text,text)'::regprocedure) NOT LIKE '%STANDALONE_COLLEGE%' AND pg_get_functiondef('app.fn_rolldown_resolve(uuid,text,text)'::regprocedure) LIKE '%STANDALONE_SCHOOL%' THEN 'OK' ELSE 'MISMATCH' END" >> "$OUT"
run edu360_v4_ref 163_v41_standalone_college_hierarchy.sql > /dev/null
run edu360_v4_ref 163_v41_standalone_college_hierarchy.sql > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_ref -f "$D/163t_tests_standalone_college_hierarchy.sql" > /dev/null
run edu360_v4_ref 164_v41_student_leave.sql > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_ref -f "$D/164t_tests_student_leave.sql" > /dev/null
# 164 round trip: rollback, re-apply twice (idempotent), test again.
run edu360_v4_ref 164r_v41_student_leave_rollback.sql > /dev/null
$PSQL -At -d edu360_v4_ref -c "SELECT 'RBCHECK | 164 rollback | '||CASE WHEN to_regprocedure('app.fn_student_leave_school_days(uuid,uuid,date,date)') IS NULL AND NOT EXISTS (SELECT 1 FROM pg_trigger WHERE tgname = 'trg_attendance_entry_student_leave') THEN 'OK' ELSE 'MISMATCH' END" >> "$OUT"
run edu360_v4_ref 164_v41_student_leave.sql > /dev/null
run edu360_v4_ref 164_v41_student_leave.sql > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_ref -f "$D/164t_tests_student_leave.sql" > /dev/null
run edu360_v4_ref 165_v41_document_designs.sql > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_ref -f "$D/165t_tests_document_designs.sql" > /dev/null
# 165 round trip: rollback, re-apply twice (idempotent), test again.
run edu360_v4_ref 165r_v41_document_designs_rollback.sql > /dev/null
$PSQL -At -d edu360_v4_ref -c "SELECT 'RBCHECK | 165 rollback | '||CASE WHEN to_regprocedure('app.fn_document_design_snapshot()') IS NULL AND NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema='app' AND column_name IN ('design_snapshot_json','design_json')) THEN 'OK' ELSE 'MISMATCH' END" >> "$OUT"
run edu360_v4_ref 165_v41_document_designs.sql > /dev/null
run edu360_v4_ref 165_v41_document_designs.sql > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_ref -f "$D/165t_tests_document_designs.sql" > /dev/null
run edu360_v4_ref 166_v41_rate_limit_and_calendar_types.sql > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_ref -f "$D/166t_tests_rate_limit_and_calendar_types.sql" > /dev/null
# 166 round trip: rollback, re-apply twice (idempotent), test again.
run edu360_v4_ref 166r_v41_rate_limit_and_calendar_types_rollback.sql > /dev/null
run edu360_v4_ref 166_v41_rate_limit_and_calendar_types.sql > /dev/null
run edu360_v4_ref 166_v41_rate_limit_and_calendar_types.sql > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_ref -f "$D/166t_tests_rate_limit_and_calendar_types.sql" > /dev/null
run edu360_v4_ref 59_v41_staff_qualification_and_leave_indexes.sql > /dev/null
run edu360_v4_ref 60_v41_leave_delegation.sql > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_ref -f "$D/59t_tests_staff_qualification_and_leave.sql" > /dev/null
$PSQL -q -d edu360_v4_ref -f "$D/60t_tests_leave_delegation.sql" > /dev/null
run edu360_v4_ref 37_v41_feature_catalog_and_provisioning.sql > /dev/null
$PSQL -q -d edu360_v4_ref -f "$D/37t_tests_feature_catalog_and_provisioning.sql" > /dev/null
run edu360_v4_ref 38_v41_invoice_approval_and_renewal.sql > /dev/null
run edu360_v4_ref 39_v41_billing_settings.sql > /dev/null
$PSQL -q -d edu360_v4_ref -f "$D/38t_tests_invoice_approval_and_renewal.sql" > /dev/null
$PSQL -q -d edu360_v4_ref -f "$D/39t_tests_billing_settings.sql" > /dev/null
$PSQL -q -d edu360_v4_ref -f "$D/36t_tests_plan_commercial.sql" > /dev/null
$PSQL -q -d edu360_v4_ref -f "$D/33t_tests_study_material_leadership_grants.sql" > /dev/null
$PSQL -q -d edu360_v4_ref -f "$D/34t_tests_staff_record_view_hr_grants.sql" > /dev/null                                          # V4.0 additions
$PSQL -At -d edu360_v4_ref >> "$OUT" <<'SQL'
-- Guards against lost or duplicated catalogue rows: the expected figure is 05_ref_data plus what each
-- grant-adding migration applied above inserts. A new migration that adds actions or grants and is
-- applied above this point must add its share here (counts measured per file on a real build).
SELECT 'REFCHECK | V4.0 actions (280 + 2 roll-down 10d + 1 add-on 54 + 17 cards, certificates and grievances 72 + 1 landing CMS 75 + 3 check-in 76 + 1 check-in retention purge 113 + 6 appraisal 59)|'||count(*)||'|311' FROM ref.action_catalog;
SELECT 'REFCHECK | role-action pairs (1857 in 05 + 6 roll-down 10d + 3 in 31 + 4 in 33 + 3 in 54 + 6 in 70 + 5 in 51 + 186 in 72 + 2 in 75 + 66 in 76 + 2 in 117 + 1 in 122 + 10 in 126 + 2 in 130 + 18 in 137 + 2 in 152 + 1 in 161 + 24 in 59)|'||count(*)||'|2198' FROM ref.standard_role_action;
SELECT 'REFCHECK | roll-down default rows (182 10d + 22 standalone school 137 + 97 standalone college 163)|'||count(*)||'|301' FROM ref.role_rolldown_default;
SELECT 'REFCHECK | roles with a roll-down (52 + OFFICE_ADMIN_MANAGER 137)|'||count(DISTINCT missing_role_code)||'|53' FROM ref.role_rolldown_default;
SELECT 'REFCHECK | roll-down stand-ins that are personal / platform / GBA roles|'||count(*)||'|0' FROM ref.role_rolldown_default d JOIN ref.standard_role r ON r.role_code = d.stand_in_role_code WHERE r.role_level IN ('PLATFORM','EXTERNAL') OR d.stand_in_role_code IN ('GOVERNING_BODY_APPROVER','STUDENT_COLLEGE','PARENT_COLLEGE','STUDENT_SCHOOL','PARENT_SCHOOL');
SQL
CNT="SELECT sum((xpath('/row/c/text()', query_to_xml(format('select count(*) as c from %I.%I', schemaname, tablename), false, true, '')))[1]::text::bigint) FROM pg_tables WHERE schemaname='ref'"
before=$($PSQL -At -d edu360_v4_ref -c "$CNT")
run edu360_v4_ref 05_ref_data.sql > /dev/null; run edu360_v4_ref 10d_v40_rolldown_ref.sql > /dev/null
after=$($PSQL -At -d edu360_v4_ref -c "$CNT")
echo "REFCHECK | reference rows after first load | $before" >> "$OUT"
echo "REFCHECK | second load of 05_ref_data.sql + 10d inserted rows | $((after-before)) | 0" >> "$OUT"
run edu360_v4_ref 25_sprint2_foundations.sql > /dev/null  # Sprint 2 foundation defaults and role grants
run edu360_v4_ref 30_v41_exam_day_event_type.sql > /dev/null  # DEC-23 typed exam days
run edu360_v4_ref 31_v41_staff_record_view_grants.sql > /dev/null  # STAFF_RECORD_VIEW for HR record managers
# C. catalogue counts
$PSQL -At -d edu360_v4_ref >> "$OUT" <<'SQL'
SELECT 'CATALOGUE | parent tables | '||count(*) FROM pg_class c JOIN pg_namespace n ON n.oid=c.relnamespace WHERE relkind IN ('r','p') AND NOT relispartition AND nspname IN ('app','platform','ref');
SELECT 'CATALOGUE | partitions | '||count(*) FROM pg_class c JOIN pg_namespace n ON n.oid=c.relnamespace WHERE relispartition AND nspname IN ('app','platform','ref');
SELECT 'CATALOGUE | columns on parent tables | '||count(*) FROM pg_attribute a JOIN pg_class c ON c.oid=a.attrelid JOIN pg_namespace n ON n.oid=c.relnamespace WHERE a.attnum>0 AND NOT a.attisdropped AND relkind IN ('r','p') AND NOT relispartition AND nspname IN ('app','platform','ref');
SELECT 'CATALOGUE | declared foreign keys (conparentid = 0) | '||count(*) FROM pg_constraint c JOIN pg_namespace n ON n.oid=c.connamespace WHERE contype='f' AND conparentid=0 AND nspname IN ('app','platform','ref');
SELECT 'CATALOGUE | all foreign-key rows incl. partition clones | '||count(*) FROM pg_constraint c JOIN pg_namespace n ON n.oid=c.connamespace WHERE contype='f' AND nspname IN ('app','platform','ref');
SELECT 'CATALOGUE | check constraints | '||count(*) FROM pg_constraint c JOIN pg_namespace n ON n.oid=c.connamespace WHERE contype='c' AND nspname IN ('app','platform','ref');
SELECT 'CATALOGUE | RLS policies | '||count(*) FROM pg_policies WHERE schemaname IN ('app','platform','ref');
SELECT 'CATALOGUE | user triggers | '||count(*) FROM pg_trigger t JOIN pg_class c ON c.oid=t.tgrelid JOIN pg_namespace n ON n.oid=c.relnamespace WHERE NOT tgisinternal AND nspname IN ('app','platform','ref');
SELECT 'CATALOGUE | app tables with RLS forced | '||count(*) FROM pg_class c JOIN pg_namespace n ON n.oid=c.relnamespace WHERE relforcerowsecurity AND nspname='app';
SELECT 'CATALOGUE | FKs without a covering index (AC-S4) | '||count(*) FROM pg_constraint c WHERE contype='f' AND conparentid=0 AND connamespace::regnamespace::text IN ('app','platform','ref') AND NOT EXISTS (SELECT 1 FROM pg_index i WHERE i.indrelid=c.conrelid AND (i.indkey::int2[])[0:array_length(c.conkey,1)-1] @> c.conkey AND (i.indkey::int2[])[0:array_length(c.conkey,1)-1] <@ c.conkey);
SELECT 'CATALOGUE | FKs with CASCADE / SET NULL (AC-R2) | '||count(*) FROM pg_constraint WHERE contype='f' AND confdeltype IN ('c','n','d') AND connamespace::regnamespace::text IN ('app','platform','ref');
SELECT 'CATALOGUE | edu_ roles with superuser or bypassrls (AC-I3) | '||count(*) FROM pg_roles WHERE rolname LIKE 'edu\_%' AND (rolsuper OR rolbypassrls);
SQL
# C. V4.1 platform roles on the full reference data, plus an idempotent second load of the templates
for f in 12_v41_platform_roles.sql 12d_v41_platform_role_templates.sql 14_v41_audit_foundation.sql 15_v41_user_active_role.sql 16_v41_tenant_top_post_authority.sql 18_v41_user_sessions.sql 20_v41_never_allowed_guard.sql 22_v41_platform_audit_event_type.sql 24_v41_sign_in_security.sql 24d_v41_action_module_map.sql 26_v41_student_login_switch_guard.sql 27_v41_notification_read_state.sql 28_v41_study_material_view.sql; do run edu360_v4_ref $f > /dev/null; done
$PSQL -At -d edu360_v4_ref -c "SELECT 'REFCHECK | platform role templates | '||count(*)||' | 5' FROM platform.platform_role_template" >> "$OUT"
$PSQL -At -d edu360_v4_ref -c "SELECT 'REFCHECK | platform template actions with a reserved action outside the locked template | '||count(*)||' | 0' FROM platform.platform_role_template_action a JOIN platform.platform_role_template t USING (platform_role_template_id) WHERE NOT t.is_locked AND a.action_code IN ('TENANT_EXPORT_APPROVE','TENANT_DELETION_APPROVE','RETENTION_CHANGE_APPROVE','APPROVAL_DELEGATE','PLATFORM_USER_MANAGE','TENANT_DELETION_CONFIRM')" >> "$OUT"
before=$($PSQL -At -d edu360_v4_ref -c "SELECT count(*) FROM platform.platform_role_template_action")
run edu360_v4_ref 12d_v41_platform_role_templates.sql > /dev/null
after=$($PSQL -At -d edu360_v4_ref -c "SELECT count(*) FROM platform.platform_role_template_action")
echo "REFCHECK | second load of 12d inserted rows | $((after-before)) | 0" >> "$OUT"
# Q-04: the never-allowed guard must not contradict the register (05_ref_data.sql).
$PSQL -At -d edu360_v4_ref -c "SELECT 'REFCHECK | tenant-level standard roles holding a DATA_PROTECTION action | '||count(*)||' | 0' FROM ref.standard_role_action s JOIN ref.standard_role r USING (role_code) WHERE r.role_level <> 'PLATFORM' AND app.fn_never_allowed_class(s.action_code) = 'DATA_PROTECTION'" >> "$OUT"
run edu360_v4_ref 51_v41_mfa_recovery.sql > /dev/null  # MFA-01: needs 05 grants and the 20 never-allowed function
$PSQL -q -d edu360_v4_ref -f "$D/51t_tests_mfa_recovery.sql" > /dev/null
run edu360_v4_ref 52_v41_tenant_branding_logo.sql > /dev/null  # E1-S4 tenant logo storage
# 167 round trip: apply, rollback, re-apply twice (idempotent), test.
run edu360_v4_ref 167_v41_tenant_logo_by_admin.sql > /dev/null
run edu360_v4_ref 167r_v41_tenant_logo_by_admin_rollback.sql > /dev/null
$PSQL -At -d edu360_v4_ref -c "SELECT 'RBCHECK | 167 rollback | '||CASE WHEN to_regprocedure('platform.fn_set_own_tenant_logo(uuid,uuid,text,text)') IS NULL THEN 'OK' ELSE 'MISMATCH' END" >> "$OUT"
run edu360_v4_ref 167_v41_tenant_logo_by_admin.sql > /dev/null
run edu360_v4_ref 167_v41_tenant_logo_by_admin.sql > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_ref -f "$D/167t_tests_tenant_logo_by_admin.sql" > /dev/null
# 168 round trip: apply, rollback, re-apply twice (idempotent), test.
run edu360_v4_ref 168_v41_homework_alert.sql > /dev/null
run edu360_v4_ref 168r_v41_homework_alert_rollback.sql > /dev/null
$PSQL -At -d edu360_v4_ref -c "SELECT 'RBCHECK | 168 rollback | '||CASE WHEN NOT EXISTS (SELECT 1 FROM ref.notification_template WHERE trigger_code = 'HOMEWORK_PUBLISHED') THEN 'OK' ELSE 'MISMATCH' END" >> "$OUT"
run edu360_v4_ref 168_v41_homework_alert.sql > /dev/null
run edu360_v4_ref 168_v41_homework_alert.sql > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_ref -f "$D/168t_tests_homework_alert.sql" > /dev/null
# 169 round trip: apply, refuse the rollback while a LIBRARY fee head exists, rollback, re-apply twice (idempotent), test.
run edu360_v4_ref 169_v41_library_fee_type.sql > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_ref > /dev/null <<'SQL'
INSERT INTO app.tenant_local (tenant_id, tenant_type) VALUES ('00000000-0000-0000-0000-000000001690', 'STANDALONE_SCHOOL');
INSERT INTO app.fee_head (tenant_id, fee_head_id, fee_head_code, fee_head_name, category, created_by, updated_by)
VALUES ('00000000-0000-0000-0000-000000001690', '00000000-0000-0000-0000-000000001691', 'T169_RB', 'Library fine', 'LIBRARY', '00000000-0000-0000-0000-000000001692', '00000000-0000-0000-0000-000000001692');
SQL
if run edu360_v4_ref 169r_v41_library_fee_type_rollback.sql > /dev/null 2>&1; then r=MISMATCH; else r=OK; fi
[ "$($PSQL -At -d edu360_v4_ref -c "SELECT count(*) FROM app.fee_head WHERE category = 'LIBRARY'")" = 1 ] || r=MISMATCH
echo "RBCHECK | 169r refuses while a LIBRARY fee head exists | $r" >> "$OUT"
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_ref -c "DELETE FROM app.fee_head WHERE tenant_id = '00000000-0000-0000-0000-000000001690'" -c "DELETE FROM app.tenant_local WHERE tenant_id = '00000000-0000-0000-0000-000000001690'" > /dev/null
run edu360_v4_ref 169r_v41_library_fee_type_rollback.sql > /dev/null
$PSQL -At -d edu360_v4_ref -c "SELECT 'RBCHECK | 169 rollback | '||CASE WHEN pg_get_constraintdef(oid) NOT LIKE '%LIBRARY%' THEN 'OK' ELSE 'MISMATCH' END FROM pg_constraint WHERE conname = 'ck_fee_head_category'" >> "$OUT"
run edu360_v4_ref 169_v41_library_fee_type.sql > /dev/null
run edu360_v4_ref 169_v41_library_fee_type.sql > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_ref -f "$D/169t_tests_library_fee_type.sql" > /dev/null
# 169b round trip: apply, refuse the rollback while a table holds a row, rollback, re-apply twice (idempotent), test.
run edu360_v4_ref 169b_v41_restore_learning_tables.sql > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_ref > /dev/null <<'SQL'
SET session_replication_role = replica;  -- one bare row, without the parents its foreign keys ask for
INSERT INTO app.homework_status (tenant_id, homework_status_id, institution_id, assignment_id, enrollment_id, status, marked_by, created_by, updated_by)
SELECT u, u, u, u, u, 'COMPLETED', u, u, u FROM (VALUES ('00000000-0000-0000-0000-0000000169b0'::uuid)) v(u);
SQL
if run edu360_v4_ref 169br_v41_restore_learning_tables_rollback.sql > /dev/null 2>&1; then r=MISMATCH; else r=OK; fi
[ "$($PSQL -At -d edu360_v4_ref -c "SELECT count(*) FROM app.homework_status")" = 1 ] || r=MISMATCH
echo "RBCHECK | 169br refuses while a table holds a row | $r" >> "$OUT"
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_ref -c "DELETE FROM app.homework_status WHERE tenant_id = '00000000-0000-0000-0000-0000000169b0'" > /dev/null
run edu360_v4_ref 169br_v41_restore_learning_tables_rollback.sql > /dev/null
$PSQL -At -d edu360_v4_ref -c "SELECT 'RBCHECK | 169b rollback | '||CASE WHEN to_regclass('app.homework_status') IS NULL AND to_regclass('app.assignment_feedback') IS NULL AND to_regclass('app.assignment_submission_file') IS NULL THEN 'OK' ELSE 'MISMATCH' END" >> "$OUT"
run edu360_v4_ref 169b_v41_restore_learning_tables.sql > /dev/null
run edu360_v4_ref 169b_v41_restore_learning_tables.sql > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_ref -f "$D/169bt_tests_v41_restore_learning_tables.sql" > /dev/null
# 171 round trip: apply, rollback, re-apply twice (idempotent), test.
run edu360_v4_ref 171_v41_library_fine_waiver_process.sql > /dev/null
run edu360_v4_ref 171r_v41_library_fine_waiver_process_rollback.sql > /dev/null
$PSQL -At -d edu360_v4_ref -c "SELECT 'RBCHECK | 171 rollback | '||CASE WHEN NOT EXISTS (SELECT 1 FROM ref.approval_process WHERE process_code = 'LIBRARY_FINE_WAIVER') THEN 'OK' ELSE 'MISMATCH' END" >> "$OUT"
run edu360_v4_ref 171_v41_library_fine_waiver_process.sql > /dev/null
run edu360_v4_ref 171_v41_library_fine_waiver_process.sql > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_ref -f "$D/171t_tests_library_fine_waiver_process.sql" > /dev/null
# 170 round trip: apply, rollback, re-apply twice (idempotent), test.
run edu360_v4_ref 170_v41_learning_features.sql > /dev/null
run edu360_v4_ref 170r_v41_learning_features_rollback.sql > /dev/null
$PSQL -At -d edu360_v4_ref -c "SELECT 'RBCHECK | 170 rollback | '||CASE WHEN to_regprocedure('app.fn_subject_group_member_guard()') IS NULL AND to_regclass('app.ux_syllabus_published') IS NULL THEN 'OK' ELSE 'MISMATCH' END" >> "$OUT"
run edu360_v4_ref 170_v41_learning_features.sql > /dev/null
run edu360_v4_ref 170_v41_learning_features.sql > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_ref -f "$D/170t_tests_learning_features.sql" > /dev/null
# 172 round trip: apply, rollback, re-apply twice (idempotent), test.
run edu360_v4_ref 172_v41_exam_features.sql > /dev/null
run edu360_v4_ref 172r_v41_exam_features_rollback.sql > /dev/null
$PSQL -At -d edu360_v4_ref -c "SELECT 'RBCHECK | 172 rollback | '||CASE WHEN to_regclass('app.exam_mark_component') IS NULL AND NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'app' AND column_name IN ('university_exam_id','source_file_name') AND table_name IN ('exam_cycle','exam_paper_submission')) THEN 'OK' ELSE 'MISMATCH' END" >> "$OUT"
run edu360_v4_ref 172_v41_exam_features.sql > /dev/null
run edu360_v4_ref 172_v41_exam_features.sql > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_ref -f "$D/172t_tests_exam_features.sql" > /dev/null
# 20 was applied again above and put the older payroll lock back; 163 restores its own version, as on a real upgrade.
run edu360_v4_ref 163_v41_standalone_college_hierarchy.sql > /dev/null
# 173 round trip: apply, rollback, re-apply twice (idempotent), test.
run edu360_v4_ref 173_v41_result_publisher.sql > /dev/null
run edu360_v4_ref 173r_v41_result_publisher_rollback.sql > /dev/null
$PSQL -At -d edu360_v4_ref -c "SELECT 'RBCHECK | 173 rollback | '||CASE WHEN NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'app' AND table_name = 'institution' AND column_name = 'result_publisher') AND pg_get_functiondef('app.fn_publish_gate()'::regprocedure) LIKE '%under_university%' AND NOT EXISTS (SELECT 1 FROM app.fn_standalone_college_grants() WHERE action_code = 'MARKS_APPROVE_PRINCIPAL') THEN 'OK' ELSE 'MISMATCH' END" >> "$OUT"
run edu360_v4_ref 173_v41_result_publisher.sql > /dev/null
run edu360_v4_ref 173_v41_result_publisher.sql > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_ref -f "$D/173t_tests_result_publisher.sql" > /dev/null
# 174 round trip: apply, rollback, re-apply twice (idempotent), test.
run edu360_v4_ref 174_v41_leave_features.sql > /dev/null
run edu360_v4_ref 174r_v41_leave_features_rollback.sql > /dev/null
$PSQL -At -d edu360_v4_ref -c "SELECT 'RBCHECK | 174 rollback | '||CASE WHEN to_regclass('app.staff_leave_rule') IS NULL AND to_regprocedure('app.fn_student_leave_undo_attendance(uuid,uuid,uuid)') IS NULL AND NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'app' AND table_name = 'leave_request' AND column_name IN ('loss_of_pay_confirm_required','cancel_reason')) THEN 'OK' ELSE 'MISMATCH' END" >> "$OUT"
run edu360_v4_ref 174_v41_leave_features.sql > /dev/null
run edu360_v4_ref 174_v41_leave_features.sql > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_ref -f "$D/174t_tests_leave_features.sql" > /dev/null
# 175 round trip: apply, rollback, re-apply twice (idempotent), test.
run edu360_v4_ref 175_v41_attendance_features.sql > /dev/null
run edu360_v4_ref 175r_v41_attendance_features_rollback.sql > /dev/null
$PSQL -At -d edu360_v4_ref -c "SELECT 'RBCHECK | 175 rollback | '||CASE WHEN NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'app' AND table_name = 'substitute_assignment' AND column_name IN ('section_id','ended_at','ended_by')) AND to_regclass('app.uq_attendance_threshold_scope_active') IS NOT NULL AND pg_get_viewdef('app.v_attendance_percentage'::regclass) NOT LIKE '%submitted_at%' THEN 'OK' ELSE 'MISMATCH' END" >> "$OUT"
run edu360_v4_ref 175_v41_attendance_features.sql > /dev/null
run edu360_v4_ref 175_v41_attendance_features.sql > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_ref -f "$D/175t_tests_attendance_features.sql" > /dev/null
# 176 round trip: apply, rollback, re-apply twice (idempotent), test.
run edu360_v4_ref 176_v41_risk_features.sql > /dev/null
run edu360_v4_ref 176r_v41_risk_features_rollback.sql > /dev/null
$PSQL -At -d edu360_v4_ref -c "SELECT 'RBCHECK | 176 rollback | '||CASE WHEN NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'app' AND table_name IN ('risk_flag','risk_remark') AND column_name IN ('absent_days_in_row','low_mark_subjects','level_alerted_at','shared_with_family')) AND NOT EXISTS (SELECT 1 FROM ref.notification_template WHERE trigger_code = 'RISK_LEVEL_CHANGED') THEN 'OK' ELSE 'MISMATCH' END" >> "$OUT"
run edu360_v4_ref 176_v41_risk_features.sql > /dev/null
run edu360_v4_ref 176_v41_risk_features.sql > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_ref -f "$D/176t_tests_risk_features.sql" > /dev/null
# 178 round trip: apply, rollback, re-apply twice (idempotent), test.
run edu360_v4_ref 178_v41_scholarships.sql > /dev/null
run edu360_v4_ref 178r_v41_scholarships_rollback.sql > /dev/null
$PSQL -At -d edu360_v4_ref -c "SELECT 'RBCHECK | 178 rollback | '||CASE WHEN to_regprocedure('app.fn_scholarship_award_guard()') IS NULL AND NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'app' AND table_name = 'scholarship_award' AND column_name IN ('pick_reason','applied_amount','unused_reason')) THEN 'OK' ELSE 'MISMATCH' END" >> "$OUT"
run edu360_v4_ref 178_v41_scholarships.sql > /dev/null
run edu360_v4_ref 178_v41_scholarships.sql > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_ref -f "$D/178t_tests_scholarships.sql" > /dev/null
# 179 round trip: apply, rollback, re-apply twice (idempotent), test.
run edu360_v4_ref 179_v41_late_fee_rules_and_waivers.sql > /dev/null
run edu360_v4_ref 179r_v41_late_fee_rules_and_waivers_rollback.sql > /dev/null
$PSQL -At -d edu360_v4_ref -c "SELECT 'RBCHECK | 179 rollback | '||CASE WHEN to_regclass('app.late_fee_waiver_request') IS NULL AND to_regclass('app.ux_late_fee_waiver_1') IS NOT NULL AND to_regprocedure('app.fn_late_fee_rule_guard()') IS NULL AND NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'app' AND table_name IN ('late_fee_rule','late_fee_waiver') AND column_name IN ('retired_on','late_fee_waiver_request_id')) THEN 'OK' ELSE 'MISMATCH' END" >> "$OUT"
run edu360_v4_ref 179_v41_late_fee_rules_and_waivers.sql > /dev/null
run edu360_v4_ref 179_v41_late_fee_rules_and_waivers.sql > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_ref -f "$D/179t_tests_late_fee_rules_and_waivers.sql" > /dev/null
# 180 round trip: apply, rollback, re-apply twice (idempotent), test.
run edu360_v4_ref 180_v41_unpaid_off_days.sql > /dev/null
run edu360_v4_ref 180r_v41_unpaid_off_days_rollback.sql > /dev/null
$PSQL -At -d edu360_v4_ref -c "SELECT 'RBCHECK | 180 rollback | '||CASE WHEN NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'app' AND column_name IN ('off_days_between','unpaid_off_days')) THEN 'OK' ELSE 'MISMATCH' END" >> "$OUT"
run edu360_v4_ref 180_v41_unpaid_off_days.sql > /dev/null
run edu360_v4_ref 180_v41_unpaid_off_days.sql > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_ref -f "$D/180t_tests_unpaid_off_days.sql" > /dev/null
run edu360_v4_ref 53_v41_platform_approval_delegation.sql > /dev/null
$PSQL -q -d edu360_v4_ref -f "$D/53t_tests_platform_approval_delegation.sql" > /dev/null
run edu360_v4_ref 44_v41_release_scheduling.sql > /dev/null  # E7-S1 release scheduling
$PSQL -q -d edu360_v4_ref -f "$D/44t_tests_release_scheduling.sql" > /dev/null
run edu360_v4_ref 45_v41_usage_rollup.sql > /dev/null  # E6-S1 usage rollup
$PSQL -q -d edu360_v4_ref -f "$D/45t_tests_usage_rollup.sql" > /dev/null
run edu360_v4_ref 42_v41_deletion_retention_waiver.sql > /dev/null  # E5-S2 deletion retention waiver
$PSQL -q -d edu360_v4_ref -f "$D/42t_tests_deletion_retention_waiver.sql" > /dev/null
$PSQL -q -d edu360_v4_ref -f "$D/52t_tests_tenant_branding_logo.sql" > /dev/null
# D. Q-03 / Q-06: V4.1 migrations are idempotent and their rollbacks round-trip (third throw-away database).
$PSQL -d postgres -qc "DROP DATABASE IF EXISTS edu360_v4_rb WITH (FORCE)" -qc "CREATE DATABASE edu360_v4_rb"
# Files below 76 must be safe to apply again (the setup script re-runs them); 76 and up are one-shot.
V41="14_v41_audit_foundation.sql 15_v41_user_active_role.sql 16_v41_tenant_top_post_authority.sql 18_v41_user_sessions.sql 20_v41_never_allowed_guard.sql 22_v41_platform_audit_event_type.sql 25_sprint2_foundations.sql 26_v41_student_login_switch_guard.sql 27_v41_notification_read_state.sql 28_v41_study_material_view.sql 29_v41_institution_code_formats.sql 30_v41_exam_day_event_type.sql 31_v41_staff_record_view_grants.sql 32_v41_staff_login_aliases.sql 33_v41_study_material_leadership_grants.sql 36_v41_plan_commercial.sql 37_v41_feature_catalog_and_provisioning.sql 38_v41_invoice_approval_and_renewal.sql 39_v41_billing_settings.sql 40_v41_support_session.sql 41_v41_support_readable.sql 49_v41_platform_notification.sql 50_v41_platform_audit_payload_idempotency.sql 51_v41_mfa_recovery.sql 52_v41_tenant_branding_logo.sql 44_v41_release_scheduling.sql 45_v41_usage_rollup.sql 42_v41_deletion_retention_waiver.sql 53_v41_platform_approval_delegation.sql 55_v41_term_lock_engine.sql 56_v41_rolldown_management_revocation.sql 57_v41_academic_hierarchy_constraints.sql 58_v41_department_program_section_schema.sql 59_v41_staff_qualification_and_leave_indexes.sql 60_v41_leave_delegation.sql 61_v41_student_profile_and_guardians.sql 62_v41_student_notes_and_legal_holds.sql 63_v41_admission_cycles_and_applications.sql 64_v41_merit_list_and_seat_allocation.sql 65_v41_timetable_gist_constraints.sql 66_v41_attendance_and_medical_exemptions.sql 75_v41_landing_cms_and_enquiries.sql 73_v41_notices_and_communications.sql 74_v41_library_and_transport_schema.sql"
ONCE="76_v41_staff_attendance_checkin.sql 77_v41_import_sign_in_sheet.sql 99_v41_staff_attendance_rules.sql 100_v41_staff_attendance_corrections.sql 78_v41_email_outbox.sql 79_v41_academic_period_structures.sql 80_v41_rooms_and_subject_categories.sql 90_v41_timetable_requirements_and_teacher_availability.sql 91_v41_timetable_generation_runs.sql 92_v41_timetable_pins.sql 103_v41_promotion_execution_and_undo.sql 104_v41_academic_year_rollover.sql 105_v41_admission_enquiries_and_checklist.sql"
for f in 01_schema.sql 02_rules.sql 03_bindings.sql 03b_fk_indexes.sql 08_v40_rules.sql 10_v40_rolldown.sql 12_v41_platform_roles.sql 05_ref_data.sql $V41; do run edu360_v4_rb $f > /dev/null; done
# 107 reads the fee views of 69, so the 67-70 group comes first.
for f in 67_v41_assignment_and_submission_schema.sql 68_v41_exam_cycle_marks_and_report_cards.sql 69_v41_fee_read_models_and_dues.sql 70_v41_fee_concession_and_payment_idempotency.sql; do run edu360_v4_rb $f > /dev/null; done
run edu360_v4_rb 71_v41_id_cards_and_certificates.sql > /dev/null
run edu360_v4_rb 72_v41_disciplinary_and_grievance_guard.sql > /dev/null
# As in the real setup order, 76 and up follow 72 (105 extends a table of 71; 76 extends the list 72 rebuilds).
for f in $ONCE; do run edu360_v4_rb $f > /dev/null; done
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_rb -f "$D/71t_tests_id_cards_and_certificates.sql" > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_rb -f "$D/72t_tests_disciplinary_and_grievance_guard.sql" > /dev/null
run edu360_v4_rb 106_v41_c16_communications_library_transport.sql > /dev/null
run edu360_v4_rb 107_v41_c16_certificates_grievances_discipline.sql > /dev/null
run edu360_v4_rb 109_v41_c18_community_posts.sql > /dev/null
run edu360_v4_rb 110_v41_c18_community_events.sql > /dev/null
run edu360_v4_rb 111_v41_c19_engagement.sql > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_rb -f "$D/111t_tests_c19_engagement.sql" > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_rb -f "$D/109t_tests_c18_community_posts.sql" > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_rb -f "$D/110t_tests_c18_community_events.sql" > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_rb -f "$D/106t_tests_c16_communications_library_transport.sql" > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_rb -f "$D/107t_tests_c16_certificates_grievances_discipline.sql" > /dev/null
run edu360_v4_rb 81_v41_student_onboarding.sql > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_rb -f "$D/81t_v41_student_onboarding.sql" > /dev/null
run edu360_v4_rb 82_v41_student_documents.sql > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_rb -f "$D/82t_v41_student_documents_test.sql" > /dev/null
for f in $V41; do run edu360_v4_rb $f > /dev/null; done                      # second apply: idempotent
# The setup script skips 30 and 63 once applied, because they restate lists that later files extend. This loop does
# not skip them (to prove they can be applied twice), so 166 and 112 put the later values back, as they are built to do.
for f in 166_v41_rate_limit_and_calendar_types.sql 112_v41_file_purpose_reconcile.sql; do run edu360_v4_rb $f > /dev/null; done
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_rb -f "$D/111t_tests_c19_engagement.sql" > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_rb -f "$D/109t_tests_c18_community_posts.sql" > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_rb -f "$D/110t_tests_c18_community_events.sql" > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_rb -f "$D/103t_tests_promotion_execution_and_undo.sql" > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_rb -f "$D/104t_tests_academic_year_rollover.sql" > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_rb -f "$D/105t_tests_admission_enquiries_and_checklist.sql" > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_rb -f "$D/73t_tests_notices_and_communications.sql" > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_rb -f "$D/74t_tests_library_and_transport_schema.sql" > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_rb -f "$D/76t_tests_staff_attendance_checkin.sql" > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_rb -f "$D/99t_tests_staff_attendance_rules.sql" > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_rb -f "$D/100t_tests_staff_attendance_corrections.sql" > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_rb -f "$D/77t_tests_import_sign_in_sheet.sql" > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_rb -f "$D/78t_tests_email_outbox.sql" > /dev/null
echo "RBCHECK | apply V4.1 files twice | OK" >> "$OUT"
# Step-in evidence must stop the 16 rollback (DB-A12) until the operator confirms the export.
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_rb > /dev/null <<'SQL'
INSERT INTO app.tenant_local (tenant_id, tenant_type) VALUES ('00000000-0000-0000-0000-00000000c601', 'STANDALONE_SCHOOL');
INSERT INTO app.user_account (tenant_id, user_account_id, user_type, display_name, email, status, created_by, updated_by)
VALUES ('00000000-0000-0000-0000-00000000c601', '00000000-0000-0000-0000-00000000c611', 'STAFF', 'Rollback Tester', 'rb@example.test', 'ACTIVE', '00000000-0000-0000-0000-00000000c611', '00000000-0000-0000-0000-00000000c611');
INSERT INTO ref.action_catalog (action_code, action_no, module_name, phase, description) VALUES ('B6_RB_ACTION', 950, 'Academic', 1, 'Rollback test action');
INSERT INTO app.tenant_step_in (tenant_id, step_in_id, actor_user_id, action_code, reason, expires_at)
VALUES ('00000000-0000-0000-0000-00000000c601', '00000000-0000-0000-0000-00000000c621', '00000000-0000-0000-0000-00000000c611', 'B6_RB_ACTION', 'Rollback evidence row', now() + interval '5 minutes');
SQL
for f in 111r_v41_c19_engagement_rollback.sql 110r_v41_c18_community_events_rollback.sql 109r_v41_c18_community_posts_rollback.sql 105r_v41_admission_enquiries_and_checklist_rollback.sql 104r_v41_academic_year_rollover_rollback.sql 103r_v41_promotion_execution_and_undo_rollback.sql 82r_v41_student_documents.sql 81r_v41_student_onboarding.sql 78r_v41_email_outbox_rollback.sql 77r_v41_import_sign_in_sheet_rollback.sql 100r_v41_staff_attendance_corrections_rollback.sql 99r_v41_staff_attendance_rules_rollback.sql 76r_v41_staff_attendance_checkin_rollback.sql 107r_v41_c16_certificates_grievances_discipline_rollback.sql 106r_v41_c16_communications_library_transport_rollback.sql 72r_v41_disciplinary_and_grievance_guard_rollback.sql 71r_v41_id_cards_and_certificates_rollback.sql 74r_v41_library_and_transport_schema_rollback.sql 73r_v41_notices_and_communications_rollback.sql 75r_v41_landing_cms_and_enquiries_rollback.sql 66r_v41_attendance_and_medical_exemptions_rollback.sql 92r_v41_timetable_pins_rollback.sql 91r_v41_timetable_generation_runs_rollback.sql 90r_v41_timetable_requirements_and_teacher_availability_rollback.sql 80r_v41_rooms_and_subject_categories_rollback.sql 79r_v41_academic_period_structures_rollback.sql 65r_v41_timetable_gist_constraints_rollback.sql 60r_v41_leave_delegation_rollback.sql 59_v41_staff_qualification_and_leave_rollback.sql 58_rollback.sql 57_rollback.sql 56r_v41_rolldown_management_revocation_rollback.sql 55r_v41_term_lock_engine_rollback.sql 53r_v41_platform_approval_delegation_rollback.sql 42r_v41_deletion_retention_waiver_rollback.sql 44r_v41_release_scheduling_rollback.sql 52r_v41_tenant_branding_logo_rollback.sql 51r_v41_mfa_recovery_rollback.sql 50r_v41_platform_audit_payload_idempotency_rollback.sql 49r_v41_platform_notification_rollback.sql 45r_v41_usage_rollup_rollback.sql 41r_v41_support_readable_rollback.sql 40r_v41_support_session_rollback.sql 39r_v41_billing_settings_rollback.sql 38r_v41_invoice_approval_and_renewal_rollback.sql 37r_v41_feature_catalog_and_provisioning_rollback.sql 36r_v41_plan_commercial_rollback.sql 33r_v41_study_material_leadership_grants_rollback.sql 32r_v41_staff_login_aliases_rollback.sql 31r_v41_staff_record_view_grants_rollback.sql 30r_v41_exam_day_event_type_rollback.sql 29r_v41_institution_code_formats_rollback.sql 28r_v41_study_material_view_rollback.sql 27r_v41_notification_read_state_rollback.sql 26r_v41_student_login_switch_guard_rollback.sql 25r_sprint2_foundations_rollback.sql 22r_v41_platform_audit_event_type_rollback.sql 20r_v41_never_allowed_guard_rollback.sql 18r_v41_user_sessions_rollback.sql; do run edu360_v4_rb $f > /dev/null; done
$PSQL -At -d edu360_v4_rb -c "SELECT 'RBCHECK | C19 rollback | '||CASE WHEN to_regclass('app.engagement_daily_activity') IS NULL AND to_regclass('app.engagement_badge_award') IS NULL AND to_regclass('app.engagement_class_goal') IS NULL THEN 'OK' ELSE 'MISMATCH' END" >> "$OUT"
$PSQL -At -d edu360_v4_rb -c "SELECT 'RBCHECK | C18 rollback | '||CASE WHEN to_regclass('app.community_event') IS NULL AND to_regclass('app.community_event_rsvp') IS NULL AND to_regclass('app.community_post_attachment') IS NULL AND to_regclass('app.community_post_student_tag') IS NULL AND to_regclass('app.community_comment') IS NULL AND to_regclass('app.community_event_notification') IS NULL AND to_regclass('app.community_event_attendance') IS NULL AND to_regclass('app.community_event_gallery_item') IS NULL AND NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema='app' AND table_name='community_post' AND column_name IN ('community_post_id','post_text','audience_kind','approved_by_user_id')) AND NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema='app' AND table_name='event' AND column_name IN ('community_event_id','place','audience_kind','capacity','fee_amount','registration_form','approved_by_user_id','calendar_event_id')) AND NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema='app' AND table_name='event_rsvp' AND column_name IN ('community_event_id','user_id','waitlist_position','cancelled_at')) AND NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conrelid='app.academic_calendar_event'::regclass AND conname='ck_academic_calendar_event_event_type' AND pg_get_constraintdef(oid) LIKE '%COMMUNITY_EVENT%') THEN 'OK' ELSE 'MISMATCH' END" >> "$OUT"
if run edu360_v4_rb 16r_v41_tenant_top_post_authority_rollback.sql > /dev/null 2>&1; then r=MISMATCH; else r=OK; fi
echo "RBCHECK | 16r refuses while step-in rows exist (DB-A12) | $r" >> "$OUT"
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_rb -c "SET edu360.rollback_discard_step_ins = 'on'" -f "$D/16r_v41_tenant_top_post_authority_rollback.sql" > /dev/null
for f in 15r_v41_user_active_role_rollback.sql 14r_v41_audit_foundation_rollback.sql; do run edu360_v4_rb $f > /dev/null; done
$PSQL -At -d edu360_v4_rb -c "SELECT 'RBCHECK | rolled back: V4.1 objects left | '||CASE WHEN count(*) = 0 THEN 'OK' ELSE 'MISMATCH '||string_agg(o, ',') END FROM (VALUES (to_regclass('app.tenant_step_in')::text), (to_regclass('app.tenant_role_template')::text), (to_regclass('app.user_active_role')::text), (to_regprocedure('app.fn_never_allowed_class(text)')::text), (to_regprocedure('public.fn_audit_logs_guard()')::text), (to_regclass('platform.support_session')::text), ((SELECT CASE WHEN EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema='ref' AND table_name='action_catalog' AND column_name='support_readable') THEN 'ref.action_catalog.support_readable' END))) v(o) WHERE o IS NOT NULL" >> "$OUT"
$PSQL -At -d edu360_v4_rb -c "SELECT 'RBCHECK | rolled back: role_definition status CHECK restored | '||CASE WHEN pg_get_constraintdef(oid) LIKE '%RETIRED%' AND pg_get_constraintdef(oid) NOT LIKE '%DRAFT%' THEN 'OK' ELSE 'MISMATCH' END FROM pg_constraint WHERE conname = 'ck_role_definition_status'" >> "$OUT"
$PSQL -At -d edu360_v4_rb -c "SELECT 'RBCHECK | migration 37 rollback | '||CASE WHEN NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema='platform' AND table_name='tenant_provision_step' AND column_name IN ('started_at','finished_at')) AND NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema='ref' AND table_name='feature_catalog' AND column_name='provisional') AND position('P09_RETENTION' IN (SELECT pg_get_constraintdef(oid) FROM pg_constraint WHERE conrelid='platform.tenant_provision_step'::regclass AND conname='ck_tenant_provision_step_step_code'))=0 AND NOT EXISTS (SELECT 1 FROM ref.feature_catalog WHERE feature_code IN ('USERS_ACCESS_BULK_UPLOAD','PLATFORM_BACKUP_STATUS')) THEN 'OK' ELSE 'MISMATCH' END" >> "$OUT"
$PSQL -At -d edu360_v4_rb -c "SELECT 'RBCHECK | migration 76 rollback | '||CASE WHEN to_regclass('app.staff_attendance_checkin') IS NULL AND position('STAFF_ATTENDANCE_SELFIE' IN (SELECT pg_get_constraintdef(oid) FROM pg_constraint WHERE conrelid='app.file_object'::regclass AND conname='ck_file_object_purpose'))=0 AND NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname='ck_file_object_staff_attendance_selfie_type') AND NOT EXISTS (SELECT 1 FROM ref.approval_process WHERE process_code='STAFF_ATTENDANCE_REVIEW') AND NOT EXISTS (SELECT 1 FROM ref.action_catalog WHERE action_code LIKE 'STAFF_ATTENDANCE_CHECKIN_%') THEN 'OK' ELSE 'MISMATCH' END" >> "$OUT"
for f in $V41 71_v41_id_cards_and_certificates.sql 72_v41_disciplinary_and_grievance_guard.sql $ONCE; do run edu360_v4_rb $f > /dev/null; done  # re-apply after rollback
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_rb -f "$D/71t_tests_id_cards_and_certificates.sql" > /dev/null
$PSQL -q -v ON_ERROR_STOP=1 -d edu360_v4_rb -f "$D/72t_tests_disciplinary_and_grievance_guard.sql" > /dev/null
$PSQL -At -d edu360_v4_rb -c "SELECT 'RBCHECK | re-applied: V4.1 objects present | '||CASE WHEN count(*) = 7 THEN 'OK' ELSE 'MISMATCH '||count(*) END FROM (VALUES (to_regclass('app.tenant_step_in')::text), (to_regclass('app.tenant_role_template')::text), (to_regclass('app.user_active_role')::text), (to_regprocedure('app.fn_never_allowed_class(text)')::text), (to_regprocedure('public.fn_audit_logs_guard()')::text), (to_regclass('platform.support_session')::text), ((SELECT CASE WHEN EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema='ref' AND table_name='action_catalog' AND column_name='support_readable') THEN 'ref.action_catalog.support_readable' END))) v(o) WHERE o IS NOT NULL" >> "$OUT"
$PSQL -d postgres -qc "DROP DATABASE IF EXISTS edu360_v4_rb WITH (FORCE)"
# E. The real setup order: one database built exactly as docker/postgres/provision-edu-app.ps1 builds it (the order is
#    read from that script, so the two cannot drift apart), then every self-contained NNt test against the result.
$PSQL -d postgres -qc "DROP DATABASE IF EXISTS edu360_v4_setup WITH (FORCE)" -qc "CREATE DATABASE edu360_v4_setup"
SETUP="$D/../docker/postgres/provision-edu-app.ps1"
LIST=$(tr -d '\r' < "$SETUP" | sed -n '/^foreach (\$f in @("12d_/,/)) {/p' | grep -oE '"[0-9]+[a-z]?_[A-Za-z0-9_]+\.sql"' | tr -d '"')
[ "$(echo "$LIST" | wc -l)" -ge 130 ] || { echo "Could not read the migration order from $SETUP"; exit 1; }
for f in 01_schema.sql 02_rules.sql 03_bindings.sql 03b_fk_indexes.sql 08_v40_rules.sql 10_v40_rolldown.sql 05_ref_data.sql 10d_v40_rolldown_ref.sql 12_v41_platform_roles.sql $LIST; do run edu360_v4_setup $f > /dev/null; done
for p in $(cd "$D" && ls *t_*.sql | sort -V); do  # number order: some tests leave committed rows behind
  p="$D/$p"
  f=$(basename "$p")
  [[ "$f" =~ ^[0-9]+[a-z]?t_ ]] || continue                      # the pattern also matches e.g. 67_v41_assignment_...
  case "$f" in 25t_seed_*) continue;; esac                       # a fixture for section A, not a test
  grep -q 'public\.expect_' "$p" && continue                     # needs the seed of 04_tests.sql: runs in section A
  run edu360_v4_setup "$f" > /dev/null || { echo "SETUP ORDER TEST FAILED: $f"; exit 1; }
  echo "SETUPCHECK | $f | OK" >> "$OUT"
done
$PSQL -d postgres -qc "DROP DATABASE IF EXISTS edu360_v4_setup WITH (FORCE)"
grep -q "SUMMARY | FAIL" "$OUT" && { echo "TESTS FAILED — see $OUT"; cat "$OUT"; exit 1; } || true
grep -q "^RBCHECK | .* | MISMATCH" "$OUT" && { echo "ROLLBACK CHECKS FAILED — see $OUT"; cat "$OUT"; exit 1; } || echo "All tests passed — see $OUT"
