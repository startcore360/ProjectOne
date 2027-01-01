package com.edu360.api.attendance;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.sql.Connection;
import java.sql.DriverManager;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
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
import com.edu360.api.approval.ApprovalStepRepository;
import com.edu360.api.attendance.staffcheckin.StaffAttendanceCheckin;
import com.edu360.api.attendance.staffcheckin.StaffAttendanceCheckinRepository;
import com.edu360.api.attendance.staffcheckin.StaffCheckinApprovalOutcomeHandler;
import com.edu360.api.audit.AuditLogService;
import com.edu360.api.exception.BusinessRuleViolationException;
import com.edu360.api.payroll.StaffPayoutBankApprovalOutcomeHandler;

/**
 * Deciding a staff attendance correction and a staff bank account change on a real Postgres, with the rights of the
 * application role edu_app (NB-13). Both failed there, because the handlers locked an append-only row. Rolled back.
 * Also the daily attendance row written by a check-in approval and by the end-of-day job: both failed there, because
 * the driver cannot bind a java.time.Instant.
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

    @Test
    void anApprovedCheckInWritesTheDailyAttendanceWithItsTime() {
        Instant capturedAt = Instant.parse("2026-12-01T03:25:07Z");
        location();
        approvalRow("STAFF_ATTENDANCE_REVIEW", "STAFF_ATTENDANCE_CHECKIN");
        checkIn("PROVISIONAL", capturedAt);
        StaffAttendanceCheckinRepository checkins = mock(StaffAttendanceCheckinRepository.class);
        when(checkins.findForUpdate(tenant, subject)).thenReturn(Optional.of(StaffAttendanceCheckin.builder()
                .tenantId(tenant).staffAttendanceCheckinId(subject).institutionId(school).staffUserId(staff)
                .capturedAt(capturedAt).attendanceDate(day).status("PROVISIONAL").build()));
        jdbc.execute("SET LOCAL ROLE edu_app");
        ApprovalRequest request = request("STAFF_ATTENDANCE_REVIEW", "STAFF_ATTENDANCE_CHECKIN");
        request.setCurrentStepNo((short) 1);
        new StaffCheckinApprovalOutcomeHandler(checkins, mock(ApprovalStepRepository.class), mock(AuditLogService.class),
                new StaffDailyAttendanceService(jdbc, policies())).apply(tenant, request, true, approver);
        assertThat(checkInTime(staff)).isEqualTo(capturedAt);
        assertThat(dailyStatus(staff)).isEqualTo("PRESENT");
        assertThat(jdbc.queryForObject("SELECT source_checkin_id FROM app.staff_daily_attendance WHERE staff_user_id=?", UUID.class, staff)).isEqualTo(subject);
    }

    @Test
    void theEndOfDayJobSavesStaffWithAndWithoutACheckIn() {
        Instant capturedAt = Instant.parse("2026-12-01T03:25:07Z");
        for (UUID account : List.of(staff, approver)) {
            UUID staffProfile = UUID.randomUUID();
            jdbc.update("INSERT INTO app.staff_profile(tenant_id,staff_profile_id,user_account_id,staff_code,full_name,created_by,updated_by) VALUES (?,?,?,?,'Staff',?,?)",
                    tenant, staffProfile, account, account.equals(staff) ? "E1" : "E2", staff, staff);
            jdbc.update("INSERT INTO app.staff_assignment(tenant_id,staff_assignment_id,staff_profile_id,institution_id,designation,effective_from,created_by,updated_by) VALUES (?,?,?,?,'Staff',?,?,?)",
                    tenant, UUID.randomUUID(), staffProfile, school, day.minusMonths(1), staff, staff);
        }
        checkIn("PRESENT", capturedAt);
        jdbc.execute("SET LOCAL ROLE edu_app");
        ZoneId zone = ZoneId.of("Asia/Kolkata");
        var job = new StaffAttendanceEndOfDayJob(jdbc, policies());
        var institution = new StaffAttendanceEndOfDayJob.InstitutionZone(tenant, school, zone.getId());
        Instant evening = day.atTime(18, 0).atZone(zone).toInstant();
        assertThat(job.materializeInstitutionDay(institution, day, evening, zone, approver)).containsExactly(2, 0, 0);
        assertThat(checkInTime(staff)).isEqualTo(capturedAt);
        assertThat(dailyStatus(staff)).isEqualTo("PRESENT");
        assertThat(checkInTime(approver)).isNull();
        assertThat(dailyStatus(approver)).isEqualTo("ABSENT");
        assertThat(job.materializeInstitutionDay(institution, day, evening, zone, approver)).containsExactly(0, 0, 2);
    }

    private void location() {
        jdbc.update("INSERT INTO app.institution_attendance_location(tenant_id,institution_attendance_location_id,institution_id,latitude,longitude,timezone,created_by,updated_by) VALUES (?,?,?,12.9716,77.5946,'Asia/Kolkata',?,?)",
                tenant, UUID.randomUUID(), school, staff, staff);
    }

    private void checkIn(String status, Instant capturedAt) {
        UUID photo = UUID.randomUUID();
        jdbc.update("INSERT INTO app.file_object(tenant_id,file_id,institution_id,purpose,storage_key,original_filename,content_type,size_bytes,sha256,uploaded_by,created_by,updated_by) VALUES (?,?,?,'STAFF_ATTENDANCE_SELFIE',?,'a.jpg','image/jpeg',1024,repeat('0',64),?,?,?)",
                tenant, photo, school, "checkin/" + photo, staff, staff, staff);
        jdbc.update("INSERT INTO app.staff_attendance_checkin(tenant_id,staff_attendance_checkin_id,institution_id,staff_user_id,photo_file_id,captured_at,attendance_date,latitude,longitude,gps_accuracy_meters,distance_from_institution_m,liveness_confidence,status,created_by,updated_by) VALUES (?,?,?,?,?,?::timestamptz,?,12.9716,77.5946,12.5,30,0.2,?,?,?)",
                tenant, subject, school, staff, photo, capturedAt.toString(), day, status, staff, staff);
    }

    private Instant checkInTime(UUID account) {
        OffsetDateTime at = jdbc.queryForObject("SELECT check_in_at FROM app.staff_daily_attendance WHERE staff_user_id=?", OffsetDateTime.class, account);
        return at == null ? null : at.toInstant();
    }

    private String dailyStatus(UUID account) {
        return jdbc.queryForObject("SELECT status FROM app.staff_daily_attendance WHERE staff_user_id=?", String.class, account);
    }

    private void attendanceCorrection() {
        approvalRow("ATTENDANCE_CORRECTION_SCHOOL", "ATTENDANCE_CORRECTION_REQUEST");
        jdbc.update("INSERT INTO app.staff_attendance_correction_request(tenant_id,correction_request_id,institution_id,staff_user_id,attendance_date,requested_check_in_at,requested_check_out_at,reason,approval_request_id,requested_by) VALUES (?,?,?,?,?,'2026-12-01 09:00+05:30','2026-12-01 17:00+05:30','The machine was not working',?,?)",
                tenant, subject, school, staff, day, approval, staff);
        jdbc.execute("SET LOCAL ROLE edu_app");
    }

    private ApprovalOutcomeHandler attendance() {
        return new StaffAttendanceCorrectionOutcomeHandler(jdbc, policies());
    }

    private StaffAttendancePolicyService policies() {
        StaffAttendancePolicyService policies = mock(StaffAttendancePolicyService.class);
        when(policies.get(any(), any(), any(), any())).thenReturn(StaffAttendancePolicyService.Policy.defaults()
                .withShift(LocalTime.of(9, 0), LocalTime.of(17, 0), ZoneId.of("Asia/Kolkata")));
        return policies;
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
