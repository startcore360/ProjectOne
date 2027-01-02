package com.edu360.api.attendance;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import com.edu360.api.approval.ApprovalOutcomeHandler;
import com.edu360.api.approval.ApprovalRequest;
import com.edu360.api.exception.BusinessRuleViolationException;

/** Applies approval outcomes as append-only daily revisions; never edits the base daily row. */
@Component
public class StaffAttendanceCorrectionOutcomeHandler implements ApprovalOutcomeHandler {
    private static final String PROCESS_SCHOOL = "ATTENDANCE_CORRECTION_SCHOOL";
    private static final String PROCESS_COLLEGE = "ATTENDANCE_CORRECTION_COLLEGE";
    private final JdbcTemplate jdbc;
    private final StaffAttendancePolicyService policies;

    public StaffAttendanceCorrectionOutcomeHandler(JdbcTemplate jdbc, StaffAttendancePolicyService policies) {
        this.jdbc = jdbc; this.policies = policies;
    }

    @Override
    public boolean supports(ApprovalRequest request) {
        return request != null && "ATTENDANCE_CORRECTION_REQUEST".equalsIgnoreCase(request.getSubjectType())
                && (PROCESS_SCHOOL.equalsIgnoreCase(request.getProcessCode())
                    || PROCESS_COLLEGE.equalsIgnoreCase(request.getProcessCode()));
    }

    @Override
    @Transactional
    public void apply(UUID tenantId, ApprovalRequest approval, boolean approved, UUID actorUserId) {
        // The request row is append-only and the application may not lock it (FOR UPDATE needs the UPDATE right), so two
        // decisions at the same moment wait on this lock instead. The unique decision per request is the last guard.
        jdbc.queryForList("SELECT pg_advisory_xact_lock(hashtextextended(?, 0))::text", "STAFF_ATTENDANCE_CORRECTION:" + tenantId + ":" + approval.getSubjectId());
        Correction request = jdbc.query("""
            SELECT correction_request_id,institution_id,staff_user_id,attendance_date,
                   requested_check_in_at,requested_check_out_at,requested_by,approval_request_id
              FROM app.staff_attendance_correction_request
             WHERE tenant_id=? AND correction_request_id=?
            """, rs -> rs.next() ? new Correction(rs.getObject("correction_request_id", UUID.class),
                    rs.getObject("institution_id", UUID.class), rs.getObject("staff_user_id", UUID.class),
                    rs.getDate("attendance_date").toLocalDate(),
                    rs.getObject("requested_check_in_at", java.time.OffsetDateTime.class) == null ? null
                        : rs.getObject("requested_check_in_at", java.time.OffsetDateTime.class).toInstant(),
                    rs.getObject("requested_check_out_at", java.time.OffsetDateTime.class) == null ? null
                        : rs.getObject("requested_check_out_at", java.time.OffsetDateTime.class).toInstant(),
                    rs.getObject("requested_by", UUID.class), rs.getObject("approval_request_id", UUID.class)) : null,
                tenantId, approval.getSubjectId());
        if (request == null) throw new BusinessRuleViolationException("ATTENDANCE_CORRECTION_NOT_FOUND",
                "The attendance correction request no longer exists.");
        if (!approval.getId().getApprovalRequestId().equals(request.approvalRequestId())
                || !approval.getInstitutionId().equals(request.institutionId())) {
            throw new BusinessRuleViolationException("ATTENDANCE_CORRECTION_APPROVAL_SCOPE_MISMATCH",
                    "The approval request does not match the attendance correction institution and reference.");
        }
        assertNotSelfApprover(request.requestedBy(), actorUserId);
        if (Boolean.TRUE.equals(jdbc.queryForObject("""
                SELECT EXISTS (SELECT 1 FROM app.staff_attendance_correction_decision WHERE tenant_id=? AND correction_request_id=?)
                """, Boolean.class, tenantId, request.id()))) {
            throw new BusinessRuleViolationException("ATTENDANCE_CORRECTION_ALREADY_DECIDED",
                    "This attendance correction already has a decision. Refresh the page to see it.");
        }
        String decision = approved ? "APPROVED" : "REJECTED";
        jdbc.update("""
            INSERT INTO app.staff_attendance_correction_decision
              (tenant_id,correction_decision_id,correction_request_id,institution_id,decision,decided_by,decision_note)
            VALUES (?,?,?,?,?,?,?)
            """, tenantId, UUID.randomUUID(), request.id(), request.institutionId(), decision, actorUserId,
                "APPROVED".equals(decision) ? "Approved through the shared approval inbox." : "Rejected through the shared approval inbox.");
        if (!approved) return;

        var policy = policies.get(tenantId, request.institutionId(), request.staffUserId(), request.day());
        ZoneId zone = ZoneId.of(policy.timezone());
        LocalDateTime shiftStart = request.day().atTime(policy.shiftStart());
        LocalDateTime shiftEnd = request.day().atTime(policy.shiftEnd());
        DailyBase base = jdbc.query("""
            SELECT staff_daily_attendance_id,check_in_at,check_out_at,worked_minutes
              FROM app.staff_daily_attendance
             WHERE tenant_id=? AND institution_id=? AND staff_user_id=? AND attendance_date=?
             FOR UPDATE
            """, rs -> rs.next() ? new DailyBase(rs.getObject(1, UUID.class),
                    rs.getObject(2, java.time.OffsetDateTime.class) == null ? null : rs.getObject(2, java.time.OffsetDateTime.class).toInstant(),
                    rs.getObject(3, java.time.OffsetDateTime.class) == null ? null : rs.getObject(3, java.time.OffsetDateTime.class).toInstant(),
                    rs.getInt(4)) : null, tenantId, request.institutionId(), request.staffUserId(), request.day());
        if (base == null) {
            UUID dailyId = UUID.randomUUID();
            jdbc.update("""
                INSERT INTO app.staff_daily_attendance
                  (tenant_id,staff_daily_attendance_id,institution_id,staff_user_id,attendance_date,
                   shift_start_at,shift_end_at,status,created_by,updated_by)
                VALUES (?,?,?,?,?,?,?,?,?,?)
                ON CONFLICT (tenant_id,staff_user_id,attendance_date) DO NOTHING
                """, tenantId, dailyId, request.institutionId(), request.staffUserId(), request.day(),
                    shiftStart.atZone(zone).toOffsetDateTime(), shiftEnd.atZone(zone).toOffsetDateTime(),
                    "ABSENT", actorUserId, actorUserId);
            base = jdbc.query("""
                SELECT staff_daily_attendance_id,check_in_at,check_out_at,worked_minutes
                  FROM app.staff_daily_attendance
                 WHERE tenant_id=? AND institution_id=? AND staff_user_id=? AND attendance_date=?
                 FOR UPDATE
                """, rs -> rs.next() ? new DailyBase(rs.getObject(1, UUID.class),
                    rs.getObject(2, java.time.OffsetDateTime.class) == null ? null : rs.getObject(2, java.time.OffsetDateTime.class).toInstant(),
                    rs.getObject(3, java.time.OffsetDateTime.class) == null ? null : rs.getObject(3, java.time.OffsetDateTime.class).toInstant(),
                    rs.getInt(4)) : null, tenantId, request.institutionId(), request.staffUserId(), request.day());
        }
        if (base == null) throw new BusinessRuleViolationException(
                "STAFF_ATTENDANCE_DAY_ALREADY_RECORDED_IN_ANOTHER_INSTITUTION",
                "This staff member already has an attendance record for another institution on this day.");
        Instant checkIn = request.checkIn() == null ? base.checkInAt() : request.checkIn();
        Instant checkOut = request.checkOut() == null ? base.checkOutAt() : request.checkOut();
        if (checkIn == null || (checkOut != null && checkOut.isBefore(checkIn))) {
            throw new BusinessRuleViolationException("ATTENDANCE_CORRECTION_TIME_INVALID",
                    "An approved correction must leave a valid check-in and check-out sequence.");
        }
        LocalDateTime localNow = LocalDateTime.now(zone);
        LocalDateTime localIn = LocalDateTime.ofInstant(checkIn, zone);
        LocalDateTime localOut = checkOut == null ? null : LocalDateTime.ofInstant(checkOut, zone);
        boolean holiday = policies.isHoliday(tenantId, request.institutionId(), request.day());
        boolean leave = policies.hasApprovedLeave(tenantId, request.institutionId(), request.staffUserId(), request.day());
        boolean weeklyOff = StaffDailyAttendanceService.isWeeklyOff(policy.weeklyOffDays(),
                policy.alternateSaturdayOff(), policy.alternateSaturdayAnchor(), request.day());
        var calculated = StaffAttendanceStatusCalculator.calculate(localNow, shiftStart, shiftEnd,
                localIn, localOut, holiday, weeklyOff, leave,
                new StaffAttendanceStatusCalculator.Rules(policy.graceMinutes(), policy.lateAfterMinutes(),
                        policy.halfDayMinutes(), policy.minimumFullDayMinutes()))
                .orElse(StaffAttendanceStatusCalculator.Status.PRESENT);
        Instant effectiveOut = checkOut == null
                ? (Instant.now().isBefore(shiftEnd.atZone(zone).toInstant()) ? Instant.now() : shiftEnd.atZone(zone).toInstant())
                : checkOut;
        int minutes = (int) Math.min(1440, Math.max(0, Duration.between(checkIn,effectiveOut).toMinutes()));
        Integer revision = jdbc.queryForObject("""
            SELECT COALESCE(max(revision_no),0)+1 FROM app.staff_daily_attendance_revision
             WHERE tenant_id=? AND daily_attendance_id=?
            """, Integer.class, tenantId, base.dailyId());
        jdbc.update("""
            INSERT INTO app.staff_daily_attendance_revision
              (tenant_id,revision_id,daily_attendance_id,correction_request_id,institution_id,
               staff_user_id,attendance_date,revision_no,check_in_at,check_out_at,worked_minutes,status,created_by)
            VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?)
            """, tenantId, UUID.randomUUID(), base.dailyId(), request.id(), request.institutionId(),
                request.staffUserId(), request.day(), revision, com.edu360.api.time.SqlTime.utc(checkIn), com.edu360.api.time.SqlTime.utc(checkOut), minutes, calculated.name(), actorUserId);
    }

    static void assertNotSelfApprover(UUID requester, UUID approver) {
        if (requester != null && requester.equals(approver)) {
            throw new BusinessRuleViolationException("ATTENDANCE_CORRECTION_SELF_APPROVAL_FORBIDDEN",
                    "You cannot approve your own attendance correction.");
        }
    }

    private record Correction(UUID id, UUID institutionId, UUID staffUserId, LocalDate day,
            Instant checkIn, Instant checkOut, UUID requestedBy, UUID approvalRequestId) {}
    private record DailyBase(UUID dailyId, Instant checkInAt, Instant checkOutAt, int workedMinutes) {}
}
