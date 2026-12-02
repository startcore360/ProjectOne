package com.edu360.api.academic;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

/** Cross-module database contracts for C14. Runs only against an explicitly configured disposable PostgreSQL database. */
@SpringBootTest
@ActiveProfiles("test")
@EnabledIfEnvironmentVariable(named = "SPRING_DATASOURCE_URL", matches = "jdbc:postgresql:.*")
class DailyModulesC14ContractIT {
    @Autowired JdbcTemplate jdbc;

    @Test
    void attendanceCorrectionIsAppendOnlyAndAppliedThroughApprovedViewOverlay() {
        assertTable("attendance_correction_request");
        assertTable("attendance_correction");
        assertColumn("attendance_correction_request","reason");
        assertColumn("attendance_correction_request","applied_at");
        assertColumn("attendance_correction","old_status");
        assertColumn("attendance_correction","new_status");
        assertRls("attendance_correction_request");
        assertRls("attendance_correction");
        String view=jdbc.queryForObject("SELECT pg_get_viewdef('app.v_attendance_percentage'::regclass,true)",String.class);
        assertThat(view).containsIgnoringCase("attendance_correction").containsIgnoringCase("applied_at").containsIgnoringCase("approved");
        assertAction("ATTENDANCE_CORRECTION_REQUEST");
        assertAction("ATTENDANCE_CORRECTION_APPROVE");
        assertProcess("ATTENDANCE_CORRECTION_SCHOOL");
        assertProcess("ATTENDANCE_CORRECTION_COLLEGE");
    }

    @Test
    void attendanceBulkUploadUsesSharedImportFrameworkAndExistingApproval() {
        assertTable("attendance_bulk_upload");
        assertTable("import_job");
        assertTable("import_row_error");
        assertColumn("attendance_bulk_upload","import_job_id");
        assertColumn("attendance_bulk_upload","row_count");
        assertColumn("attendance_bulk_upload","error_count");
        assertAction("ATTENDANCE_BULK_UPLOAD");
        assertAction("ATTENDANCE_BULK_UPLOAD_APPROVE");
        assertProcess("ATTENDANCE_BULK_UPLOAD_ADMIN");
    }

    @Test
    void attendanceShortageUsesConfiguredEligibilityAndDefaultThreshold() {
        assertTable("attendance_threshold_policy");
        Integer function=jdbc.queryForObject("SELECT count(*) FROM pg_proc WHERE oid='app.fn_attendance_exam_eligibility(uuid,uuid,uuid)'::regprocedure",Integer.class);
        assertThat(function).isEqualTo(1);
        String defaultValue=jdbc.queryForObject("""
                SELECT column_default FROM information_schema.columns
                 WHERE table_schema='app' AND table_name='attendance_threshold_policy'
                   AND column_name='minimum_attendance_percentage'
                """,String.class);
        assertThat(defaultValue).contains("75");
    }

    @Test
    void hallTicketPolicyAndOverrideAuditAreTenantAndInstitutionIsolated() {
        assertTable("hall_ticket");
        assertTable("hall_ticket_check_policy");
        assertTable("hall_ticket_override");
        assertRls("hall_ticket_check_policy");
        assertRls("hall_ticket_override");
        assertTrigger("hall_ticket_override","trg_hall_ticket_override_immutable");
        assertAction("HALL_TICKET_CHECKS_SET");
        assertAction("HALL_TICKET_GENERATE");
        assertAction("HALL_TICKET_OVERRIDE");
    }

    @Test
    void resultsKeepSchoolBandsCollegeGpaAndWithdrawalApprovalContracts() {
        assertTable("result_publication");
        assertTable("result_withdrawal_request");
        assertColumn("result_publication","status");
        assertColumn("result_publication","withdrawn_at");
        assertColumn("result_withdrawal_request","reason");
        assertColumn("result_withdrawal_request","approval_request_id");
        assertColumn("result_line","grade_label");
        assertColumn("result_line","grade_points");
        assertColumn("result","semester_gpa");
        assertColumn("result","cgpa");
        assertAction("RESULT_PUBLISH");
        assertAction("RESULT_WITHDRAW");
        assertAction("RESULT_WITHDRAW_APPROVE");
        assertProcess("RESULT_WITHDRAW_STANDALONE");
        Integer gate=jdbc.queryForObject("SELECT count(*) FROM pg_proc WHERE oid='app.fn_publish_gate(uuid,uuid)'::regprocedure",Integer.class);
        assertThat(gate).isEqualTo(1);
    }

    @Test
    void homeworkComplianceActionAndSubmissionReviewSchemaArePresent() {
        assertTable("assignment");
        assertTable("assignment_submission");
        assertAction("HOMEWORK_COMPLIANCE_VIEW");
        String status=jdbc.queryForObject("""
                SELECT pg_get_constraintdef(oid) FROM pg_constraint
                 WHERE conrelid='app.assignment_submission'::regclass AND conname='ck_assignment_submission_status'
                """,String.class);
        assertThat(status).contains("GRADED");
    }

    @Test
    void notesAndRecordCorrectionUseExistingActionCodesAndCertificateRequestPayload() {
        assertTable("student_note");
        assertTable("certificate_request");
        assertColumn("student_note","corrects_note_id");
        assertColumn("certificate_request","correction_payload");
        assertColumn("certificate_request","no_dues_override_by");
        assertAction("NOTE_ADD");
        assertAction("NOTE_CORRECT");
        assertAction("NOTE_VIEW_DISCIPLINE");
        assertAction("NOTE_VIEW_HEALTH");
        assertAction("CERTIFICATE_REQUEST");
        assertAction("CERTIFICATE_APPROVE");
        assertAction("RECORD_CORRECTION_APPLY");
        assertProcess("CERTIFICATE_REQUEST");
        assertRls("student_note");
        assertTrigger("student_note","trg_note_guard");
        assertRls("certificate_request");
    }

    private void assertTable(String table) {
        Boolean exists=jdbc.queryForObject("SELECT to_regclass(?) IS NOT NULL",Boolean.class,"app."+table);
        assertThat(exists).as("app.%s exists",table).isTrue();
    }

    private void assertColumn(String table,String column) {
        Integer count=jdbc.queryForObject("""
                SELECT count(*) FROM information_schema.columns
                 WHERE table_schema='app' AND table_name=? AND column_name=?
                """,Integer.class,table,column);
        assertThat(count).as("app.%s.%s exists",table,column).isEqualTo(1);
    }

    private void assertAction(String action) {
        Integer count=jdbc.queryForObject("SELECT count(*) FROM ref.action_catalog WHERE action_code=?",Integer.class,action);
        assertThat(count).as("action %s is seeded",action).isEqualTo(1);
    }

    private void assertProcess(String process) {
        Integer count=jdbc.queryForObject("SELECT count(*) FROM ref.approval_process WHERE process_code=?",Integer.class,process);
        assertThat(count).as("approval process %s is seeded",process).isEqualTo(1);
    }

    private void assertTrigger(String table,String trigger) {
        Integer count=jdbc.queryForObject("""
                SELECT count(*) FROM pg_trigger
                 WHERE tgrelid=to_regclass('app.'||?) AND tgname=? AND NOT tgisinternal
                """,Integer.class,table,trigger);
        assertThat(count).as("trigger %s protects app.%s",trigger,table).isEqualTo(1);
    }

    private void assertRls(String table) {
        Boolean enabled=jdbc.queryForObject("""
                SELECT relrowsecurity FROM pg_class WHERE oid=to_regclass(?)
                """,Boolean.class,"app."+table);
        assertThat(enabled).as("RLS enabled for app.%s",table).isTrue();
    }
}
