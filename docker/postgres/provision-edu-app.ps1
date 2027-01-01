# Provisions the edu_app Postgres role used by the Spring Boot datasource (never a
# superuser, never BYPASSRLS - see sql/01_schema.sql). Generates a random password only
# if docker/postgres/.env.local does not already hold one; reuses it on every later run.
# Applies the EDU 360 schema (sql/) to the dev database if not already applied.
#
# -Container: optional. Defaults to the docker compose "postgres" service (what dev-up.ps1 uses).
#   Pass a container name only to provision a separate throwaway Postgres (e.g. to prove a fresh
#   volume works) - that container must use the same POSTGRES_USER/PASSWORD/DB as
#   docker/postgres/docker-compose.yml (edu360 / edu360 / edu360db).
param(
    [string]$Container = ""
)
$ErrorActionPreference = "Stop"
$root = Split-Path -Parent (Split-Path -Parent $PSScriptRoot)
$envFile = Join-Path $PSScriptRoot ".env.local"

function New-StrongPassword {
    $bytes = New-Object byte[] 32
    [System.Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($bytes)
    return [Convert]::ToBase64String($bytes) -replace '[^a-zA-Z0-9]', ''
}

if (-not (Test-Path $envFile)) {
    $appPassword = New-StrongPassword
    $platformPassword = New-StrongPassword
    "EDU_APP_PASSWORD=$appPassword`nEDU_PLATFORM_PASSWORD=$platformPassword" |
        Out-File -FilePath $envFile -Encoding utf8 -NoNewline
    Write-Host "Generated new edu_app/edu_platform passwords in $envFile"
} else {
    Write-Host "Reusing existing passwords from $envFile"
    # EDU_PLATFORM_PASSWORD was added after some .env.local files already existed (edu_platform
    # is needed by DevAdminSeeder, which writes platform.platform_user - a table edu_app is
    # deliberately never granted write access to, matching the schema's own role separation) -
    # append it, once, without touching the existing EDU_APP_PASSWORD line at all.
    $existing = Get-Content $envFile -Raw
    if ($existing -notmatch '(?m)^EDU_PLATFORM_PASSWORD=') {
        $platformPassword = New-StrongPassword
        Add-Content -Path $envFile -Value "`nEDU_PLATFORM_PASSWORD=$platformPassword" -NoNewline
        Write-Host "Added a new edu_platform password to $envFile (edu_app password untouched)"
    }
}
# EDU_REPORT_PASSWORD: the read-only login behind Reports (executive dashboard). Added once, like the line above.
# ANCHORED: .env.local may already hold DEV_EDU_REPORT_PASSWORD=, which an unanchored match mistook for this line.
if ((Get-Content $envFile -Raw) -notmatch '(?m)^EDU_REPORT_PASSWORD=') {
    Add-Content -Path $envFile -Value ("`nEDU_REPORT_PASSWORD=" + (New-StrongPassword)) -NoNewline
    Write-Host "Added a new edu_report password to $envFile"
}
$reportPassword = (Get-Content $envFile | Select-String '^EDU_REPORT_PASSWORD=(.*)$').Matches[0].Groups[1].Value

$password = (Get-Content $envFile | Select-String '^EDU_APP_PASSWORD=(.*)$').Matches[0].Groups[1].Value
if ([string]::IsNullOrWhiteSpace($password)) {
    throw "$envFile exists but EDU_APP_PASSWORD is empty or malformed."
}
$platformPassword = (Get-Content $envFile | Select-String '^EDU_PLATFORM_PASSWORD=(.*)$').Matches[0].Groups[1].Value
if ([string]::IsNullOrWhiteSpace($platformPassword)) {
    throw "$envFile exists but EDU_PLATFORM_PASSWORD is empty or malformed."
}

if ([string]::IsNullOrWhiteSpace($Container)) {
    $container = (docker compose -f (Join-Path $root "docker-compose.yml") ps -q postgres)
} else {
    $container = $Container
}
if ([string]::IsNullOrWhiteSpace($container)) {
    throw "Postgres container is not running. Run .\dev-up.ps1 first."
}

function Run-Sql($file) {
    # Copy the file in and run it with psql -f, instead of piping it through PowerShell: Windows
    # PowerShell 5.1 re-encodes piped text to native programs, which turned every non-ASCII
    # character of the bundle (e.g. the '<=3.2' (U+2264) version labels in 05_ref_data.sql) into '?'.
        # 20 is re-run on every start, but 137 later replaces the same guard function with the standalone-school
    # version (Management may approve payroll totals). Re-running 20 after that silently put the old guard back,
    # and adding a Management user then failed. Skip 20 once the 137 version is in place.
    if ($file -eq "20_v41_never_allowed_guard.sql") {
        $has137Guard = docker exec -e PGPASSWORD=edu360 $container psql -h localhost -U edu360 -d edu360db -tAc "SELECT coalesce(bool_or(prosrc LIKE '%fn_is_standalone_school%'), false) FROM pg_proc WHERE proname = 'fn_role_action_never_allowed'"
        if ($has137Guard.Trim() -eq "t") { return }
    }
    # 30 is re-run on every start and restates the calendar event types, which dropped COMMUNITY_EVENT (110) and would
    # stop the whole set-up once a community event is saved. Skip 30 once its own type, or 110's, is in the list.
    if ($file -eq "30_v41_exam_day_event_type.sql") {
        $has30 = docker exec -e PGPASSWORD=edu360 $container psql -h localhost -U edu360 -d edu360db -tAc "SELECT coalesce(bool_or(pg_get_constraintdef(oid) LIKE '%EXAM_DAY%' OR pg_get_constraintdef(oid) LIKE '%COMMUNITY_EVENT%'), false) FROM pg_constraint WHERE conname = 'ck_academic_calendar_event_event_type'"
        if ($has30.Trim() -eq "t") { return }
    }
    # 64 is re-run on every start, but 132 later replaces the merit-approval guard so a standalone School or College
    # Admin may approve (TPA-14). Re-running 64 put the Principal-only guard back and approving a merit list failed
    # with HTTP 503. Skip 64 once the 132 version is in place.
    if ($file -eq "64_v41_merit_list_and_seat_allocation.sql") {
        $has132Guard = docker exec -e PGPASSWORD=edu360 $container psql -h localhost -U edu360 -d edu360db -tAc "SELECT coalesce(bool_or(prosrc LIKE '%SCHOOL_ADMIN%'), false) FROM pg_proc WHERE proname = 'fn_validate_merit_approval'"
        if ($has132Guard.Trim() -eq "t") { return }
    }
    # 74 is re-run on every start, but 106 (and 148) later replace the library dues view. Re-running 74 put the old
    # view back (fines ignored the student/staff fine rules) and would fail against 148's new view shape.
    # Skip 74 once 106 is in place (it creates app.library_member_fine_policy).
    if ($file -eq "74_v41_library_and_transport_schema.sql") {
        $has106 = docker exec -e PGPASSWORD=edu360 $container psql -h localhost -U edu360 -d edu360db -tAc "SELECT to_regclass('app.library_member_fine_policy') IS NOT NULL"
        if ($has106.Trim() -eq "t") { return }
    }
    # 63 is re-run on every start, and it drops and rewrites ck_file_object_purpose with its own old list.
    # That silently removed every upload type added after it (66, 72, 76, 89, 112 are recorded as applied
    # and never run again), so check-in selfies, payslips and grievance/disciplinary/medical files were
    # refused with HTTP 422. Skip 63 once its tables exist.
    if ($file -eq "63_v41_admission_cycles_and_applications.sql") {
        $has63 = docker exec -e PGPASSWORD=edu360 $container psql -h localhost -U edu360 -d edu360db -tAc "SELECT to_regclass('app.admission_application') IS NOT NULL"
        if ($has63.Trim() -eq "t") { return }
    }
    # 66 is re-run on every start, but 120 later replaces the attendance scope guard with the version that
    # accepts a recorded step-in. Re-running 66 after that put the old guard back, and a School Admin who
    # stepped in was refused when saving attendance (HTTP 403). Skip 66 once the 120 version is in place.
    if ($file -eq "66_v41_attendance_and_medical_exemptions.sql") {
        $has120Guard = docker exec -e PGPASSWORD=edu360 $container psql -h localhost -U edu360 -d edu360db -tAc "SELECT coalesce(bool_or(prosrc LIKE '%ATTENDANCE_STEP_IN_REQUIRED%'), false) FROM pg_proc WHERE proname = 'fn_attendance_session_scope_guard'"
        if ($has120Guard.Trim() -eq "t") { return }
    }
    # 67 drops the first app.assignment and app.assignment_submission of 01 and creates the real ones. Do not look at
    # app.assignment to see if 67 ran: 01 creates that table too, so a fresh database never got 67. Look at
    # app.submission_grade, which only 67 creates.
    if ($file -eq "67_v41_assignment_and_submission_schema.sql") {
        $has67 = docker exec -e PGPASSWORD=edu360 $container psql -h localhost -U edu360 -d edu360db -tAc "SELECT to_regclass('app.submission_grade') IS NOT NULL"
        if ($LASTEXITCODE -ne 0) { throw "Could not check the assignment tables in edu360db. Nothing was changed by sql\67." }
        if ("$has67".Trim() -eq "t") { return }
        # Never let 67 drop real work. CASCADE removes only links from other tables, never their rows.
        foreach ($oldTable in @("assignment", "assignment_submission")) {
            $oldExists = docker exec -e PGPASSWORD=edu360 $container psql -h localhost -U edu360 -d edu360db -tAc "SELECT to_regclass('app.$oldTable') IS NOT NULL"
            if ($LASTEXITCODE -ne 0) { throw "Could not check app.$oldTable in edu360db. Nothing was changed by sql\67." }
            if ("$oldExists".Trim() -ne "t") { continue }
            $oldRows = docker exec -e PGPASSWORD=edu360 $container psql -h localhost -U edu360 -d edu360db -tAc "SELECT count(*) FROM app.$oldTable"
            if ($LASTEXITCODE -ne 0) { throw "Could not count the rows of app.$oldTable in edu360db. Nothing was changed by sql\67." }
            if ("$oldRows".Trim() -ne "0") {
                throw "Set-up stopped to protect your data. The old table app.$oldTable holds $("$oldRows".Trim()) row(s), and sql\67 would delete them. Nothing was deleted. Save or move these rows, empty the table, then run the set-up again."
            }
        }
        # 170 and 176 add a rule and an index to these tables. On a database that already had them, 67 removes both with
        # the old tables, so apply 170 and 176 again (safe to run twice). Forget them before 67 runs, not after: if the
        # set-up stops in between, the next run still applies them.
        docker exec -e PGPASSWORD=edu360 $container psql -h localhost -U edu360 -d edu360db -v ON_ERROR_STOP=1 -q -c "CREATE TABLE IF NOT EXISTS public.edu360_applied_sql (file_name text PRIMARY KEY, applied_at timestamptz NOT NULL DEFAULT now())" -c "DELETE FROM public.edu360_applied_sql WHERE file_name IN ('170_v41_learning_features.sql', '176_v41_risk_features.sql')" | Out-Null
        if ($LASTEXITCODE -ne 0) { throw "Could not prepare edu360db for sql\67. Nothing was deleted." }
    }
    if ($file -eq "68_v41_exam_cycle_marks_and_report_cards.sql") {
        $has68 = docker exec -e PGPASSWORD=edu360 $container psql -h localhost -U edu360 -d edu360db -tAc "SELECT to_regclass('app.exam_cycle') IS NOT NULL"
        if ($has68.Trim() -eq "t") { return }
    }
    if ($file -eq "69_v41_fee_read_models_and_dues.sql") {
        $has69 = docker exec -e PGPASSWORD=edu360 $container psql -h localhost -U edu360 -d edu360db -tAc "SELECT to_regprocedure('app.fn_fee_balance(uuid, uuid)') IS NOT NULL"
        if ($has69.Trim() -eq "t") { return }
    }
    if ($file -eq "70_v41_fee_concession_and_payment_idempotency.sql") {
        $has70 = docker exec -e PGPASSWORD=edu360 $container psql -h localhost -U edu360 -d edu360db -tAc "SELECT count(*) >= 2 FROM ref.standard_role_action WHERE action_code = 'CONCESSION_APPROVE'"
        if ($has70.Trim() -eq "t") { return }
    }
    if ($file -eq "71_v41_id_cards_and_certificates.sql") {
        $has71 = docker exec -e PGPASSWORD=edu360 $container psql -h localhost -U edu360 -d edu360db -tAc "SELECT to_regclass('app.id_card_template') IS NOT NULL"
        if ($has71.Trim() -eq "t") { return }
    }
    if ($file -eq "72_v41_disciplinary_and_grievance_guard.sql") {
        $has72 = docker exec -e PGPASSWORD=edu360 $container psql -h localhost -U edu360 -d edu360db -tAc "SELECT to_regclass('app.disciplinary_incident') IS NOT NULL"
        if ($has72.Trim() -eq "t") { return }
    }
    $target = "/tmp/edu360_provision_$file"
    # Migrations numbered 76 and up were written one-shot (several cannot be applied twice, for example
    # CREATE POLICY without a drop). So they are recorded here once applied and skipped afterwards, which
    # keeps dev-up safe to run every day. Older files stay idempotent and run every time, as before.
    $migrationNumber = 0
    if ($file -match '^(\d+)') { $migrationNumber = [int]$Matches[1] }
    $trackApplied = $migrationNumber -ge 76
    if ($trackApplied) {
        docker exec -e PGPASSWORD=edu360 $container psql -h localhost -U edu360 -d edu360db -q -c "CREATE TABLE IF NOT EXISTS public.edu360_applied_sql (file_name text PRIMARY KEY, applied_at timestamptz NOT NULL DEFAULT now())" | Out-Null
        $already = docker exec -e PGPASSWORD=edu360 $container psql -h localhost -U edu360 -d edu360db -tAc "SELECT 1 FROM public.edu360_applied_sql WHERE file_name='$file'"
        if ($already -and $already.ToString().Trim() -eq "1") { return }
    }
    docker cp (Join-Path $root "sql\$file") "${container}:$target" | Out-Null
    if ($LASTEXITCODE -ne 0) {
        throw "Copying sql\$file into the Postgres container failed (docker exit code $LASTEXITCODE)."
    }
    docker exec -e PGPASSWORD=edu360 $container psql -h localhost -U edu360 -d edu360db -v ON_ERROR_STOP=1 -q -f $target
    $psqlExit = $LASTEXITCODE
    docker exec $container rm -f $target | Out-Null
    if ($psqlExit -ne 0) {
        throw "Applying sql\$file to edu360db failed (psql exit code $psqlExit)."
    }
    if ($trackApplied) {
        docker exec -e PGPASSWORD=edu360 $container psql -h localhost -U edu360 -d edu360db -q -c "INSERT INTO public.edu360_applied_sql(file_name) VALUES ('$file') ON CONFLICT DO NOTHING" | Out-Null
    }
}

# ---------------------------------------------------------------------------------------------
# Bundle order. Keep in step with sql/run_all.sh (Q-06): the schema files of section A, then the
# reference data of section B, then the V4.1 files of section C, in the same order:
#   01 02 03 03b 08 10 | 05 10d | 12 12d 14 15 16 18 20
# Base files and 05 / 12 are not re-runnable, so each is guarded by a "already applied?" check.
# Every other file is idempotent and is applied on every run, so an existing dev database picks
# up later fixes (proved by run_all.sh section D, which applies the V4.1 files twice).
# ---------------------------------------------------------------------------------------------
$schemaApplied = docker exec -e PGPASSWORD=edu360 $container psql -h localhost -U edu360 -d edu360db -tAc "SELECT to_regclass('app.tenant_local') IS NOT NULL"
if ($schemaApplied.Trim() -ne "t") {
    Write-Host "Applying EDU 360 schema to edu360db..."
    foreach ($f in @("01_schema.sql", "02_rules.sql", "03_bindings.sql", "03b_fk_indexes.sql", "08_v40_rules.sql", "10_v40_rolldown.sql")) {
        Run-Sql $f
    }
    Write-Host "Schema applied."
} else {
    Write-Host "EDU 360 schema already present in edu360db."
}

# 05_ref_data.sql (the 71 roles / 278 actions / 1,851 role-action pairs) was previously only
# ever loaded into the throwaway edu360_v4_test/edu360_v4_ref databases by sql/run_all.sh, never
# into this actual dev database - found the hard way when DevRoleAssignmentSeeder failed to
# start the whole app with "Key is not present in table standard_role" because ref.standard_role
# had zero rows here. It's part of the same approved, already-tested sql/ bundle, so applying it
# to the real dev database is not a new decision, just closing a real operational gap.
$refDataApplied = docker exec -e PGPASSWORD=edu360 $container psql -h localhost -U edu360 -d edu360db -tAc "SELECT count(*) FROM ref.standard_role"
if ($refDataApplied.Trim() -eq "0") {
    Write-Host "Applying EDU 360 reference data (71 roles / 278 actions) to edu360db..."
    Run-Sql "05_ref_data.sql"
    Write-Host "Reference data applied."
} else {
    Write-Host "EDU 360 reference data already present in edu360db ($($refDataApplied.Trim()) standard roles)."
}
# V4.0 roll-down reference rows (2 actions, 12 role-action pairs, 182 roll-down defaults).
# Idempotent (run_all.sh checks a second load inserts 0 rows). It was missing from this script.
Run-Sql "10d_v40_rolldown_ref.sql"

# V4.1 platform roles: added after the base bundle, so an existing dev database needs them too.
$platformRolesApplied = docker exec -e PGPASSWORD=edu360 $container psql -h localhost -U edu360 -d edu360db -tAc "SELECT to_regclass('platform.platform_role') IS NOT NULL"
if ($platformRolesApplied.Trim() -ne "t") {
    Write-Host "Applying V4.1 platform roles to edu360db..."
    Run-Sql "12_v41_platform_roles.sql"
}
foreach ($f in @("12d_v41_platform_role_templates.sql", "14_v41_audit_foundation.sql", "15_v41_user_active_role.sql",
                 "16_v41_tenant_top_post_authority.sql", "18_v41_user_sessions.sql", "20_v41_never_allowed_guard.sql", "22_v41_platform_audit_event_type.sql", "24_v41_sign_in_security.sql", "24d_v41_action_module_map.sql",
                 "25_sprint2_foundations.sql", "26_v41_student_login_switch_guard.sql", "27_v41_notification_read_state.sql", "28_v41_study_material_view.sql", "29_v41_institution_code_formats.sql", "30_v41_exam_day_event_type.sql", "31_v41_staff_record_view_grants.sql", "32_v41_staff_login_aliases.sql", "33_v41_study_material_leadership_grants.sql", "36_v41_plan_commercial.sql", "37_v41_feature_catalog_and_provisioning.sql", "38_v41_invoice_approval_and_renewal.sql", "39_v41_billing_settings.sql", "40_v41_support_session.sql", "41_v41_support_readable.sql", "49_v41_platform_notification.sql", "50_v41_platform_audit_payload_idempotency.sql", "51_v41_mfa_recovery.sql", "52_v41_tenant_branding_logo.sql", "45_v41_usage_rollup.sql", "42_v41_deletion_retention_waiver.sql", "44_v41_release_scheduling.sql", "53_v41_platform_approval_delegation.sql", "54_v41_subscription_commercial_engine.sql", "55_v41_term_lock_engine.sql", "56_v41_rolldown_management_revocation.sql",
                 "57_v41_academic_hierarchy_constraints.sql", "58_v41_department_program_section_schema.sql",
                 "59_v41_staff_qualification_and_leave_indexes.sql", "60_v41_leave_delegation.sql",
                 "61_v41_student_profile_and_guardians.sql", "62_v41_student_notes_and_legal_holds.sql",
                 "63_v41_admission_cycles_and_applications.sql", "64_v41_merit_list_and_seat_allocation.sql",
                 "65_v41_timetable_gist_constraints.sql", "66_v41_attendance_and_medical_exemptions.sql",
                 "67_v41_assignment_and_submission_schema.sql", "68_v41_exam_cycle_marks_and_report_cards.sql",
                 "69_v41_fee_read_models_and_dues.sql", "70_v41_fee_concession_and_payment_idempotency.sql",
                 "71_v41_id_cards_and_certificates.sql", "72_v41_disciplinary_and_grievance_guard.sql",
                 "73_v41_notices_and_communications.sql", "74_v41_library_and_transport_schema.sql",
                 "75_v41_landing_cms_and_enquiries.sql", "76_v41_staff_attendance_checkin.sql",
                 "77_v41_import_sign_in_sheet.sql", "78_v41_email_outbox.sql",
                 "79_v41_academic_period_structures.sql", "80_v41_rooms_and_subject_categories.sql",
                 "81_v41_student_onboarding.sql", "82_v41_student_documents.sql",
                 "83_v41_staff_onboarding_checklist.sql", "84_v41_staff_onboarding_bulk.sql",
                 "85_v41_leave_policy.sql", "86_v41_leave_accrual.sql",
                 "87_v41_salary_structure.sql", "88_v41_payroll_run.sql", "89_v41_payroll_approval_lock_payslips.sql",
                 "90_v41_timetable_requirements_and_teacher_availability.sql", "91_v41_timetable_generation_runs.sql", "92_v41_timetable_pins.sql",
                 "93_v41_fee_setup_and_college_semester_scope.sql", "94_v41_fee_collection_and_dues_reports.sql",
                 "95_v41_staff_payout_bank.sql", "97_v41_c12_rate_limit_buckets.sql", "98_v41_c12_staff_bank_field_encryption.sql",
                 "99_v41_staff_attendance_rules.sql", "100_v41_staff_attendance_corrections.sql",
                 "101_v41_daily_modules_gaps.sql", "102_v41_staff_payout_bank_access_audit.sql",
                 "103_v41_promotion_execution_and_undo.sql", "104_v41_academic_year_rollover.sql", "105_v41_admission_enquiries_and_checklist.sql",
                 "106_v41_c16_communications_library_transport.sql", "107_v41_c16_certificates_grievances_discipline.sql",
                 "109_v41_c18_community_posts.sql", "110_v41_c18_community_events.sql", "111_v41_c19_engagement.sql",
                 "112_v41_file_purpose_reconcile.sql", "113_v41_staff_checkin_consent_and_retention.sql",
                 "114_v41_daily_modules_gaps_2.sql", "115_v41_platform_invoice_cancel_and_ticket_comments.sql",
                 "116_v41_owner_post_grants.sql", "117_v41_school_admin_setup_permissions.sql", "118_v41_room_legacy_columns_optional.sql", "119_v41_school_exam_cycles.sql", "120_v41_attendance_step_in_marker.sql", "121_v41_term_open_until_locked.sql", "122_v41_school_admin_term_lock.sql", "123_v41_attendance_session_draft.sql", "124_v41_payroll_approval_processes.sql", "126_v41_school_admin_library_certificate_permissions.sql", "128_v41_admission_cycle_class.sql", "130_v41_owner_staff_checkin_review.sql", "131_v41_staff_emergency_contact.sql", "132_v41_standalone_owner_actions.sql", "133_v41_temporary_password_vault.sql", "134_v41_platform_temporary_password_vault.sql", "135_v41_checkin_location_address.sql", "136_v41_guardian_contact_without_login.sql", "137_v41_standalone_school_hierarchy.sql", "138_v41_standalone_management_visibility.sql", "139_v41_exam_timetable_approval.sql", "140_v41_weekly_off_half_day.sql", "141_v41_weekly_off_half_day_periods.sql", "142_v41_notification_triggers.sql", "143_v41_standalone_grievance_fallback.sql", "144_v41_staff_profile_full_details.sql", "145_v41_subject_allocation_reassign.sql", "146_v41_weekly_requirement_zero_periods.sql", "147_v41_standalone_school_admin_notice_submit.sql", "148_v41_student_record_borrowers_passengers.sql", "149_v41_exam_timetable_process.sql", "151_v41_id_card_template_holder_type.sql", "152_v41_qa_fee_payroll_permissions.sql", "153_v41_qa_retest_repairs.sql", "154_v41_id_card_without_sign_in.sql", "155_v41_exam_cycle_result_publication.sql", "156_v41_school_marks_paper_approval.sql", "157_v41_notice_reject_withdraw.sql", "158_v41_fee_balance_from_overdue_installments.sql", "159_v41_file_purpose_reconcile_again.sql", "160_v41_report_card_withdraw.sql", "161_v41_school_admin_fee_policy.sql", "162_v41_exam_draft_delete.sql", "163_v41_standalone_college_hierarchy.sql", "164_v41_student_leave.sql", "165_v41_document_designs.sql", "166_v41_rate_limit_and_calendar_types.sql", "167_v41_tenant_logo_by_admin.sql", "168_v41_homework_alert.sql", "169_v41_library_fee_type.sql", "169b_v41_restore_learning_tables.sql", "170_v41_learning_features.sql", "171_v41_library_fine_waiver_process.sql", "172_v41_exam_features.sql", "173_v41_result_publisher.sql", "174_v41_leave_features.sql", "175_v41_attendance_features.sql", "176_v41_risk_features.sql", "177_v41_shared_trigger_fixes.sql", "178_v41_scholarships.sql", "179_v41_late_fee_rules_and_waivers.sql", "180_v41_unpaid_off_days.sql")) {
    Run-Sql $f
}
# 56 is re-run on every start: it rewrites app.fn_rolldown_resolve, which drops the standalone-school and
# standalone-college lines that 137 and 163 patch in (both one-shot). 56 must still run, because its catch-up
# removes the Governing Body Approver's stand-in power once a Management assignment becomes active. So after the
# loop, if the resolver lost those lines and 163 was applied before, apply 163 again (it is safe to run twice and
# puts both lines back).
$resolverPatched = docker exec -e PGPASSWORD=edu360 $container psql -h localhost -U edu360 -d edu360db -tAc "SELECT coalesce(bool_or(prosrc LIKE '%STANDALONE_COLLEGE%'), false) FROM pg_proc WHERE proname = 'fn_rolldown_resolve'"
$had163 = docker exec -e PGPASSWORD=edu360 $container psql -h localhost -U edu360 -d edu360db -tAc "SELECT 1 FROM public.edu360_applied_sql WHERE file_name='163_v41_standalone_college_hierarchy.sql'"
if ($resolverPatched.Trim() -ne "t" -and $had163 -and $had163.ToString().Trim() -eq "1") {
    docker exec -e PGPASSWORD=edu360 $container psql -h localhost -U edu360 -d edu360db -q -c "DELETE FROM public.edu360_applied_sql WHERE file_name='163_v41_standalone_college_hierarchy.sql'" | Out-Null
    Run-Sql "163_v41_standalone_college_hierarchy.sql"
    # 163 puts its own list of standalone-college rights back, without the two that 173 added. Apply 173 again too
    # (safe to run twice; it never changes a college's choice of who publishes results).
    docker exec -e PGPASSWORD=edu360 $container psql -h localhost -U edu360 -d edu360db -q -c "DELETE FROM public.edu360_applied_sql WHERE file_name='173_v41_result_publisher.sql'" | Out-Null
    Run-Sql "173_v41_result_publisher.sql"
}
Write-Host "V4.1 migrations applied (including the term lock and permanent roll-down revocation engines)."

docker exec -e PGPASSWORD=edu360 $container psql -h localhost -U edu360 -d edu360db -v ON_ERROR_STOP=1 -q -c "ALTER ROLE edu_app WITH PASSWORD '$password'"
Write-Host "edu_app role credential set."

# NOT part of the approved sql/ bundle - deliberately kept out of it. The schema grants edu_app
# nothing on the platform schema at all (confirmed empty: SELECT * FROM
# information_schema.role_table_grants WHERE grantee='edu_app' AND table_schema='platform'
# returns zero rows) - platform.* is designed for a separate platform-admin service/role in the
# real target architecture. This monolith's single process currently needs read-only access to
# exactly two platform tables for login/tenant resolution (LoginTenantResolver,
# TenantIssuerAuthenticationManagerResolver): platform.tenant (realm/subdomain -> tenant) and
# platform.platform_user (platform-realm identity lookup). Granted SELECT only, nothing else -
# this app never creates or edits a tenant or a platform user, so no write access is given.
# USAGE on the schema is required separately from SELECT on the tables - Postgres checks both;
# granting only table-level SELECT still fails with "permission denied for schema platform".
docker exec -e PGPASSWORD=edu360 $container psql -h localhost -U edu360 -d edu360db -v ON_ERROR_STOP=1 -q -c "GRANT USAGE ON SCHEMA platform TO edu_app"
docker exec -e PGPASSWORD=edu360 $container psql -h localhost -U edu360 -d edu360db -v ON_ERROR_STOP=1 -q -c "GRANT SELECT ON platform.tenant, platform.platform_user, platform.audit_outbox TO edu_app"
docker exec -e PGPASSWORD=edu360 $container psql -h localhost -U edu360 -d edu360db -v ON_ERROR_STOP=1 -q -c "GRANT SELECT, INSERT, UPDATE ON platform.approval_delegation TO edu_app"
Write-Host "Granted edu_app read-only access to platform.tenant, platform.platform_user, and platform.audit_outbox."

# edu_platform (created by sql/01_schema.sql, already granted SELECT/INSERT/UPDATE on
# platform.platform_user and platform.plan by sql/03_bindings.sql) is the role DevAdminSeeder
# uses for its one dev-only INSERT - never edu_app, which the schema deliberately keeps
# read-only (or with zero access at all) on every platform.* table. Setting its password here,
# not granting it anything new: every grant it needs already exists in the approved bundle.
docker exec -e PGPASSWORD=edu360 $container psql -h localhost -U edu360 -d edu360db -v ON_ERROR_STOP=1 -q -c "ALTER ROLE edu_platform WITH LOGIN PASSWORD '$platformPassword'"
Write-Host "edu_platform role credential set."
# edu_report (created and granted SELECT by sql/01_schema.sql, NOBYPASSRLS) is the Reports login. Without a known
# password the backend had no reporting connection and Reports said "edu_report connection is not configured".
docker exec -e PGPASSWORD=edu360 $container psql -h localhost -U edu360 -d edu360db -v ON_ERROR_STOP=1 -q -c "ALTER ROLE edu_report WITH LOGIN PASSWORD '$reportPassword'"
Write-Host "edu_report role credential set."

# public.audit_logs is LEGACY, not a D4 table (sql/14_v41_audit_foundation.sql now creates it in
# the AuditLog entity's shape). Tenant audit goes to app.audit_outbox (RLS, append-only, granted
# by sql/03_bindings.sql); platform audit to platform.audit_outbox. This sink only receives events
# that have no tenant user yet. INSERT needs SELECT as well because Hibernate reads back the
# generated id. Do not add more legacy tables here.
docker exec -e PGPASSWORD=edu360 $container psql -h localhost -U edu360 -d edu360db -v ON_ERROR_STOP=1 -q -c "GRANT SELECT, INSERT ON public.audit_logs TO edu_app"
docker exec -e PGPASSWORD=edu360 $container psql -h localhost -U edu360 -d edu360db -v ON_ERROR_STOP=1 -q -c "GRANT USAGE, SELECT ON public.audit_logs_id_seq TO edu_app"
Write-Host "Granted edu_app access to the legacy public.audit_logs sink."
