package com.edu360.api.attendance;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.sql.Connection;
import java.sql.DriverManager;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;

import com.edu360.api.approval.ApprovalOutcomeHandler;
import com.edu360.api.approval.ApprovalRequest;
import com.edu360.api.approval.ApprovalRequestId;
import com.edu360.api.exception.BusinessRuleViolationException;
import com.edu360.api.payroll.StaffPayoutBankApprovalOutcomeHandler;

/**
 * Deciding a staff attendance correction and a staff bank account change on a real Postgres, with the rights of the
 * application role edu_app (NB-13). Both failed there, because the handlers locked an append-only row. Rolled back.
 * Run: set EDU360_T10_JDBC_URL, _USER and _PASSWORD (a superuser of a database with all migrations), then
 * mvnw -Dtest=StaffApprovalDecisionIT test
 */
@EnabledIfEnvironmentVariable(named = "EDU360_T10_JDBC_URL", matches = ".+")
class StaffApprovalDecisionIT {
    private final UUID tenant = UUID.randomUUID(), school = UUID.randomUUID(), staff = UUID.randomUUID(), approver = UUID.randomUUID();
    private final UUID profile = UUID.randomUUID(), subject = UUID.randomUUID(), approval = UUID.randomUUID();
    private final LocalDate day = LocalDate.of(2026, 12, 1);
    private Connection connection;
    private JdbcTemplate jdbc;

    @BeforeEach
    void setUp() throws Exception {
        connection = DriverManager.getConnection(System.getenv("EDU360_T10_JDBC_URL"),
                System.getenv("EDU360_T10_JDBC_USER"), System.getenv("EDU360_T10_JDBC_PASSWORD"));
        connection.setAutoCommit(false);
        jdbc = new JdbcTemplate(new SingleConnectionDataSource(connection, true));
        jdbc.queryForList("SELECT set_config('app.tenant_id',?,true),set_config('app.institution_scope','LIST',true),set_config('app.institution_ids',?,true)",
                tenant.toString(), school.toString());
        jdbc.update("INSERT INTO app.tenant_local(tenant_id,tenant_type) VALUES (?,'STANDALONE_SCHOOL')", tenant);
        for (UUID account : List.of(staff, approver)) {
            jdbc.update("INSERT INTO app.user_account(tenant_id,user_account_id,user_type,display_name,email,status,created_by,updated_by) VALUES (?,?,'STAFF','Staff',?,'ACTIVE',?,?)",
                    tenant, account, account + "@example.test", staff, staff);
        }
        jdbc.update("INSERT INTO app.institution(tenant_id,institution_id,institution_type,institution_code,institution_name,status,created_by,updated_by) VALUES (?,?,'SCHOOL','SCH01','School','DRAFT',?,?)",
                tenant, school, staff, staff);
    }

    @AfterEach
    void undoEverything() throws Exception {
        connection.rollback();
        connection.close();
    }

    @Test
    void anApprovedAttendanceCorrectionIsSavedOnce() {
        attendanceCorrection();
        ApprovalRequest request = request("ATTENDANCE_CORRECTION_SCHOOL", "ATTENDANCE_CORRECTION_REQUEST");
        attendance().apply(tenant, request, true, approver);
        assertThat(jdbc.queryForObject("SELECT decision FROM app.staff_attendance_correction_decision WHERE correction_request_id=?", String.class, subject)).isEqualTo("APPROVED");
        assertThat(jdbc.queryForObject("SELECT status FROM app.staff_daily_attendance_revision WHERE correction_request_id=?", String.class, subject)).isEqualTo("PRESENT");
        assertThatThrownBy(() -> attendance().apply(tenant, request, true, approver))
                .isInstanceOf(BusinessRuleViolationException.class).hasMessageContaining("already has a decision");
    }

    @Test
    void aRejectedAttendanceCorrectionChangesNoAttendance() {
        attendanceCorrection();
        attendance().apply(tenant, request("ATTENDANCE_CORRECTION_SCHOOL", "ATTENDANCE_CORRECTION_REQUEST"), false, approver);
        assertThat(jdbc.queryForObject("SELECT decision FROM app.staff_attendance_correction_decision WHERE correction_request_id=?", String.class, subject)).isEqualTo("REJECTED");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM app.staff_daily_attendance_revision", Integer.class)).isZero();
    }

    @Test
    void aBankAccountChangeIsDecidedOnceAndNeverByItsRequester() {
        jdbc.update("INSERT INTO app.staff_profile(tenant_id,staff_profile_id,user_account_id,staff_code,full_name,created_by,updated_by) VALUES (?,?,?,'E1','Staff',?,?)",
                tenant, profile, staff, staff, staff);
        approvalRow("STAFF_BANK_CHANGE", "STAFF_BANK_ACCOUNT_CHANGE");
        jdbc.update("INSERT INTO app.staff_payout_bank_revision(tenant_id,staff_payout_bank_revision_id,institution_id,staff_profile_id,revision_no,account_holder_name,bank_name,account_number_ciphertext,account_number_key_id,account_number_last4,ifsc_code,effective_from,approval_request_id,created_by) VALUES (?,?,?,?,1,'Test Person','Test Bank',?,'test','0000','TEST0000000',?,?,?)",
                tenant, subject, school, profile, new byte[40], day, approval, staff);
        jdbc.execute("SET LOCAL ROLE edu_app");
        ApprovalOutcomeHandler bank = new StaffPayoutBankApprovalOutcomeHandler(jdbc);
        ApprovalRequest request = request("STAFF_BANK_CHANGE", "STAFF_BANK_ACCOUNT_CHANGE");
        assertThatThrownBy(() -> bank.apply(tenant, request, true, staff)).hasMessageContaining("your own bank account change");
        bank.apply(tenant, request, true, approver);
        assertThat(jdbc.queryForObject("SELECT decision FROM app.staff_payout_bank_decision WHERE staff_payout_bank_revision_id=?", String.class, subject)).isEqualTo("APPROVED");
        assertThatThrownBy(() -> bank.apply(tenant, request, false, approver)).hasMessageContaining("already has a final decision");
    }

    private void attendanceCorrection() {
        approvalRow("ATTENDANCE_CORRECTION_SCHOOL", "ATTENDANCE_CORRECTION_REQUEST");
        jdbc.update("INSERT INTO app.staff_attendance_correction_request(tenant_id,correction_request_id,institution_id,staff_user_id,attendance_date,requested_check_in_at,requested_check_out_at,reason,approval_request_id,requested_by) VALUES (?,?,?,?,?,'2026-12-01 09:00+05:30','2026-12-01 17:00+05:30','The machine was not working',?,?)",
                tenant, subject, school, staff, day, approval, staff);
        jdbc.execute("SET LOCAL ROLE edu_app");
    }

    private ApprovalOutcomeHandler attendance() {
        StaffAttendancePolicyService policies = mock(StaffAttendancePolicyService.class);
        when(policies.get(any(), any(), any(), any())).thenReturn(StaffAttendancePolicyService.Policy.defaults()
                .withShift(LocalTime.of(9, 0), LocalTime.of(17, 0), ZoneId.of("Asia/Kolkata")));
        return new StaffAttendanceCorrectionOutcomeHandler(jdbc, policies);
    }

    private void approvalRow(String process, String subjectType) {
        jdbc.update("INSERT INTO app.approval_request(tenant_id,approval_request_id,institution_id,process_code,subject_type,subject_id,requested_by_user_id,requester_active_role,created_by,updated_by) VALUES (?,?,?,?,?,?,?,'CLASS_TEACHER',?,?)",
                tenant, approval, school, process, subjectType, subject, staff, staff, staff);
    }

    private ApprovalRequest request(String process, String subjectType) {
        return ApprovalRequest.builder().id(new ApprovalRequestId(tenant, approval)).institutionId(school)
                .processCode(process).subjectType(subjectType).subjectId(subject).build();
    }
}
