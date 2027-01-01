package com.edu360.api.attendance;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.edu360.api.exception.BusinessRuleViolationException;

/** Owns the mutable daily result row; never updates the immutable migration-76 capture ledger. */
@Service
public class StaffDailyAttendanceService {
    private final JdbcTemplate jdbc;
    private final StaffAttendancePolicyService policyService;

    public StaffDailyAttendanceService(JdbcTemplate jdbc, StaffAttendancePolicyService policyService) {
        this.jdbc = jdbc; this.policyService = policyService;
    }

    @Transactional
    public void recordCheckIn(UUID tenantId, UUID institutionId, UUID staffUserId,
            UUID captureId, Instant capturedAt, UUID actorId) {
        String zoneName = jdbc.query("""
            SELECT timezone FROM app.institution_attendance_location
             WHERE tenant_id=? AND institution_id=?
            """, rs -> rs.next() ? rs.getString(1) : null, tenantId, institutionId);
        if (zoneName == null || zoneName.isBlank()) {
            throw new BusinessRuleViolationException("INSTITUTION_TIMEZONE_REQUIRED",
                    "The institution time zone must be configured before check-in.");
        }
        ZoneId zone = ZoneId.of(zoneName);
        LocalDate day = capturedAt.atZone(zone).toLocalDate();
        Boolean corrected = jdbc.queryForObject("""
            SELECT EXISTS (
              SELECT 1 FROM app.staff_daily_attendance_revision revision
              JOIN app.staff_daily_attendance daily ON daily.tenant_id=revision.tenant_id
                AND daily.staff_daily_attendance_id=revision.daily_attendance_id
             WHERE revision.tenant_id=? AND daily.institution_id=? AND daily.staff_user_id=?
               AND daily.attendance_date=?
            )
            """,Boolean.class,tenantId,institutionId,staffUserId,day);
        if (Boolean.TRUE.equals(corrected)) return;
        var policy = policyService.get(tenantId, institutionId, staffUserId, day);
        LocalDateTime shiftStart = day.atTime(policy.shiftStart());
        LocalDateTime shiftEnd = day.atTime(policy.shiftEnd());
        LocalDateTime localCheckIn = LocalDateTime.ofInstant(capturedAt, zone);
        boolean holiday = policyService.isHoliday(tenantId, institutionId, day);
        boolean leave = policyService.hasApprovedLeave(tenantId, institutionId, staffUserId, day);
        boolean weeklyOff = isWeeklyOff(policy.weeklyOffDays(), policy.alternateSaturdayOff(),
                policy.alternateSaturdayAnchor(), day);
        Instant now = Instant.now();
        Instant shiftEndInstant = shiftEnd.atZone(zone).toInstant();
        boolean dayEnded = !now.isBefore(shiftEndInstant);
        int workedMinutes = dayEnded ? (int)Math.min(1440,Math.max(0,
                Duration.between(capturedAt,shiftEndInstant).toMinutes())) : 0;
        boolean late = localCheckIn.isAfter(shiftStart.plusMinutes(
                (long) policy.graceMinutes() + policy.lateAfterMinutes()));
        String status;
        if (holiday) status = "HOLIDAY";
        else if (weeklyOff) status = "WEEKLY_OFF";
        else if (leave) status = "ON_LEAVE";
        else if (dayEnded && workedMinutes < policy.halfDayMinutes()) status = "ABSENT";
        else if (dayEnded && workedMinutes < policy.minimumFullDayMinutes()) status = "HALF_DAY";
        else status = late ? "LATE" : "PRESENT";

        int inserted = jdbc.update("""
            INSERT INTO app.staff_daily_attendance
              (tenant_id,staff_daily_attendance_id,institution_id,staff_user_id,attendance_date,
               check_in_at,source_checkin_id,worked_minutes,shift_start_at,shift_end_at,status,is_finalized,created_by,updated_by)
            VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?)
            ON CONFLICT (tenant_id,staff_user_id,attendance_date) DO UPDATE
               SET check_in_at=EXCLUDED.check_in_at,source_checkin_id=EXCLUDED.source_checkin_id,
                   worked_minutes=EXCLUDED.worked_minutes,shift_start_at=EXCLUDED.shift_start_at,
                   shift_end_at=EXCLUDED.shift_end_at,status=EXCLUDED.status,
                   is_finalized=app.staff_daily_attendance.is_finalized OR EXCLUDED.is_finalized,
                   updated_at=now(),updated_by=EXCLUDED.updated_by,
                   calculated_at=now(),row_version=app.staff_daily_attendance.row_version+1
             WHERE app.staff_daily_attendance.institution_id=EXCLUDED.institution_id
               AND app.staff_daily_attendance.check_in_at IS NULL
               AND app.staff_daily_attendance.source_checkin_id IS NULL
               AND NOT EXISTS (SELECT 1 FROM app.staff_daily_attendance_revision revision
                                WHERE revision.tenant_id=app.staff_daily_attendance.tenant_id
                                  AND revision.daily_attendance_id=app.staff_daily_attendance.staff_daily_attendance_id)
            """, tenantId, UUID.randomUUID(), institutionId, staffUserId, day, com.edu360.api.time.SqlTime.utc(capturedAt), captureId,
                workedMinutes,shiftStart.atZone(zone).toOffsetDateTime(),shiftEnd.atZone(zone).toOffsetDateTime(),
                status,dayEnded,actorId,actorId);
        if (inserted == 0) {
            throw new BusinessRuleViolationException("DAILY_ATTENDANCE_ALREADY_RECORDED",
                    "A daily attendance result already exists for this attendance day. Contact your institution Admin for a correction.");
        }
    }

    @Transactional
    public CheckOutResult checkOut(UUID tenantId, UUID institutionId, UUID staffUserId, UUID actorId) {
        String zoneName = jdbc.query("""
            SELECT timezone FROM app.institution_attendance_location
             WHERE tenant_id=? AND institution_id=?
            """, rs -> rs.next() ? rs.getString(1) : null, tenantId, institutionId);
        if (zoneName == null || zoneName.isBlank()) {
            throw new BusinessRuleViolationException("INSTITUTION_TIMEZONE_REQUIRED",
                    "The institution time zone must be configured before check-out.");
        }
        ZoneId zone = ZoneId.of(zoneName);
        Instant now = Instant.now();
        LocalDate day = now.atZone(zone).toLocalDate();
        var policy = policyService.get(tenantId, institutionId, staffUserId, day);
        List<DailyRow> rows = jdbc.query("""
            SELECT check_in_at,check_out_at,shift_start_at,shift_end_at,status,
                   EXISTS (SELECT 1 FROM app.staff_daily_attendance_revision revision
                            WHERE revision.tenant_id=staff_daily_attendance.tenant_id
                              AND revision.daily_attendance_id=staff_daily_attendance.staff_daily_attendance_id) AS has_correction
              FROM app.staff_daily_attendance
             WHERE tenant_id=? AND institution_id=? AND staff_user_id=? AND attendance_date=?
             FOR UPDATE
            """, (rs, n) -> new DailyRow(
                rs.getObject("check_in_at", java.time.OffsetDateTime.class) == null ? null
                    : rs.getObject("check_in_at", java.time.OffsetDateTime.class).toInstant(),
                rs.getObject("check_out_at", java.time.OffsetDateTime.class) == null ? null
                    : rs.getObject("check_out_at", java.time.OffsetDateTime.class).toInstant(),
                rs.getObject("shift_start_at", java.time.OffsetDateTime.class) == null ? null
                    : rs.getObject("shift_start_at", java.time.OffsetDateTime.class).toLocalDateTime(),
                rs.getObject("shift_end_at", java.time.OffsetDateTime.class) == null ? null
                    : rs.getObject("shift_end_at", java.time.OffsetDateTime.class).toLocalDateTime(),
                rs.getString("status"),rs.getBoolean("has_correction")), tenantId, institutionId, staffUserId, day);
        if (rows.isEmpty() || rows.get(0).checkInAt() == null) {
            throw new BusinessRuleViolationException("CHECKOUT_WITHOUT_CHECKIN",
                    "You do not have a check-in recorded for this attendance day. Please contact your institution Admin.");
        }
        DailyRow row = rows.get(0);
        if (row.hasCorrection()) {
            throw new BusinessRuleViolationException("ATTENDANCE_CORRECTED_USE_CORRECTION_REQUEST",
                    "This attendance day has an approved correction. Submit another correction request for further changes.");
        }
        if (row.checkOutAt() != null) {
            throw new BusinessRuleViolationException("ALREADY_CHECKED_OUT",
                    "You have already checked out for this attendance day.");
        }
        long worked = Math.min(1440, Math.max(0, Duration.between(row.checkInAt(), now).toMinutes()));
        LocalDateTime localNow = LocalDateTime.ofInstant(now, zone);
        LocalDateTime localIn = LocalDateTime.ofInstant(row.checkInAt(), zone);
        boolean holiday = policyService.isHoliday(tenantId, institutionId, day);
        boolean leave = policyService.hasApprovedLeave(tenantId, institutionId, staffUserId, day);
        boolean weeklyOff = isWeeklyOff(policy.weeklyOffDays(), policy.alternateSaturdayOff(),
                policy.alternateSaturdayAnchor(), day);
        var rules = new StaffAttendanceStatusCalculator.Rules(policy.graceMinutes(), policy.lateAfterMinutes(),
                policy.halfDayMinutes(), policy.minimumFullDayMinutes());
        var calculated = StaffAttendanceStatusCalculator.calculate(localNow,
                day.atTime(policy.shiftStart()), day.atTime(policy.shiftEnd()), localIn, localNow,
                holiday, weeklyOff, leave, rules).orElse(StaffAttendanceStatusCalculator.Status.PRESENT);
        int changed = jdbc.update("""
            UPDATE app.staff_daily_attendance
               SET check_out_at=?,worked_minutes=?,status=?,is_finalized=true,calculated_at=now(),
                   updated_at=now(),updated_by=?,row_version=row_version+1
             WHERE tenant_id=? AND institution_id=? AND staff_user_id=? AND attendance_date=?
               AND check_out_at IS NULL
               AND NOT EXISTS (SELECT 1 FROM app.staff_daily_attendance_revision revision
                                WHERE revision.tenant_id=staff_daily_attendance.tenant_id
                                  AND revision.daily_attendance_id=staff_daily_attendance.staff_daily_attendance_id)
            """, com.edu360.api.time.SqlTime.utc(now), worked, calculated.name(), actorId, tenantId, institutionId, staffUserId, day);
        if (changed != 1) {
            throw new BusinessRuleViolationException("ALREADY_CHECKED_OUT",
                    "You have already checked out for this School day.");
        }
        return new CheckOutResult(now, (int) worked, calculated.name());
    }

    static boolean isWeeklyOff(List<Integer> days, boolean alternateSaturday,
            LocalDate anchor, LocalDate date) {
        int isoDay = date.getDayOfWeek().getValue();
        if (days.contains(isoDay)) return true;
        return alternateSaturday && isoDay == 6 && anchor != null
                && Math.floorMod((int) Duration.between(anchor.atStartOfDay(), date.atStartOfDay()).toDays() / 7, 2) == 1;
    }

    record DailyRow(Instant checkInAt, Instant checkOutAt,
            LocalDateTime shiftStart, LocalDateTime shiftEnd, String status, boolean hasCorrection) {}
    public record CheckOutResult(Instant checkedOutAt, int workedMinutes, String status) {}
}
