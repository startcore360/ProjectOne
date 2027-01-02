package com.edu360.api.attendance;

import java.math.BigDecimal;
import java.sql.Array;
import java.sql.Time;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.edu360.api.exception.BusinessRuleViolationException;

/** Institution attendance rules layered over the canonical C2 bell schedule and academic calendar. */
@Service
public class StaffAttendancePolicyService {
    private final JdbcTemplate jdbc;
    private final BellScheduleReadPort bellSchedule;
    private final AcademicCalendarReadPort calendar;
    private final ApprovedStaffLeaveReadPort leave;

    public StaffAttendancePolicyService(JdbcTemplate jdbc, BellScheduleReadPort bellSchedule,
            AcademicCalendarReadPort calendar, ApprovedStaffLeaveReadPort leave) {
        this.jdbc = jdbc; this.bellSchedule = bellSchedule; this.calendar = calendar; this.leave = leave;
    }

    /** Says which day has no work hours and the two places where it can be set up. */
    private static String missingWorkHoursMessage(LocalDate date) {
        String day = date.getDayOfWeek().getDisplayName(java.time.format.TextStyle.FULL, java.util.Locale.ENGLISH);
        String shown = date.format(java.time.format.DateTimeFormatter.ofPattern("d MMM yyyy", java.util.Locale.ENGLISH));
        return "No work hours are set for " + day + " (" + shown + "). If staff work on " + day
                + ", add it to the working days of the bell schedule for the current academic year "
                + "(Academic structure, bell schedule section). If " + day + " is a day off, add it as a weekly off "
                + "under Staff attendance, Attendance rules.";
    }

    @Transactional(readOnly = true)
    public Policy getCurrent(UUID tenantId, UUID institutionId, UUID staffUserId) {
        String zone = jdbc.query("""
            SELECT timezone FROM app.institution_attendance_location
             WHERE tenant_id=? AND institution_id=?
            """, rs -> rs.next() ? rs.getString(1) : null, tenantId, institutionId);
        if (zone == null || zone.isBlank()) return Policy.defaults();
        ZoneId localZone = ZoneId.of(zone);
        return get(tenantId,institutionId,staffUserId,LocalDate.now(localZone));
    }

    @Transactional(readOnly = true)
    public Policy get(UUID tenantId, UUID institutionId, UUID staffUserId, LocalDate date) {
        Policy stored = jdbc.query("""
            SELECT grace_minutes,late_after_minutes,half_day_minutes,minimum_full_day_minutes,
                   weekly_off_days,alternate_saturday_off,alternate_saturday_anchor,
                   shift_start_time,shift_end_time
              FROM app.staff_attendance_rule
             WHERE tenant_id=? AND institution_id=? AND effective_from<=?
               AND (effective_to IS NULL OR effective_to>=?)
             ORDER BY effective_from DESC LIMIT 1
            """, rs -> {
                if (!rs.next()) return null;
                Array days = rs.getArray("weekly_off_days");
                Object rawDays = days == null ? null : days.getArray();
                List<Integer> weeklyOff = rawDays == null ? List.of(7)
                        : Arrays.stream((Object[]) rawDays).map(value -> ((Number) value).intValue()).toList();
                Time start = rs.getTime("shift_start_time"), end = rs.getTime("shift_end_time");
                return new Policy(rs.getInt("grace_minutes"), rs.getInt("late_after_minutes"),
                        rs.getInt("half_day_minutes"), rs.getInt("minimum_full_day_minutes"), weeklyOff,
                        rs.getBoolean("alternate_saturday_off"), rs.getDate("alternate_saturday_anchor") == null
                            ? null : rs.getDate("alternate_saturday_anchor").toLocalDate(),
                        start == null ? null : start.toLocalTime(), end == null ? null : end.toLocalTime(),
                        null);
            }, tenantId, institutionId, date, date);
        if (stored == null) stored = Policy.defaults();
        LocalTime start = stored.shiftStart();
        LocalTime end = stored.shiftEnd();
        if (start == null || end == null) {
            var shift = bellSchedule.shiftFor(tenantId, institutionId, staffUserId, date);
            if (shift.isPresent()) {
                if (start == null) start = shift.get().start();
                if (end == null) end = shift.get().end();
            } else {
                boolean nonWorkingDay = calendar.isHoliday(tenantId,institutionId,date)
                        || StaffDailyAttendanceService.isWeeklyOff(stored.weeklyOffDays(),
                            stored.alternateSaturdayOff(),stored.alternateSaturdayAnchor(),date)
                        || (staffUserId != null && leave.hasApprovedLeave(tenantId,institutionId,staffUserId,date));
                if (!nonWorkingDay) throw new BusinessRuleViolationException("BELL_SCHEDULE_NOT_CONFIGURED",
                        missingWorkHoursMessage(date));
                if (start == null) start = LocalTime.MIDNIGHT;
                if (end == null) end = LocalTime.of(23,59);
            }
        }
        String zone = jdbc.query("""
            SELECT timezone FROM app.institution_attendance_location
             WHERE tenant_id=? AND institution_id=?
            """, rs -> rs.next() ? rs.getString(1) : null, tenantId, institutionId);
        if (zone == null || zone.isBlank()) {
            throw new BusinessRuleViolationException("INSTITUTION_TIMEZONE_REQUIRED",
                    "Configure the institution's time zone before using staff attendance.");
        }
        return stored.withShift(start, end, ZoneId.of(zone));
    }

    @Transactional
    public Policy save(UUID tenantId, UUID institutionId, UUID actorId, PolicyRequest request) {
        validate(request);
        String zone = jdbc.query("""
            SELECT timezone FROM app.institution_attendance_location
             WHERE tenant_id=? AND institution_id=?
            """,rs -> rs.next() ? rs.getString(1) : null,tenantId,institutionId);
        if (zone == null || zone.isBlank()) throw new BusinessRuleViolationException(
                "INSTITUTION_TIMEZONE_REQUIRED","Configure the institution time zone before saving attendance rules.");
        LocalDate effectiveDate = LocalDate.now(ZoneId.of(zone));
        Integer count = jdbc.queryForObject("""
            SELECT count(*) FROM app.staff_attendance_rule
             WHERE tenant_id=? AND institution_id=? AND effective_to IS NULL
            """, Integer.class, tenantId, institutionId);
        if (count != null && count > 0) {
            jdbc.update("""
                UPDATE app.staff_attendance_rule
                   SET grace_minutes=?,late_after_minutes=?,half_day_minutes=?,minimum_full_day_minutes=?,
                       weekly_off_days=?::smallint[],alternate_saturday_off=?,alternate_saturday_anchor=?,
                       shift_start_time=?,shift_end_time=?,updated_at=now(),updated_by=?,row_version=row_version+1
                 WHERE tenant_id=? AND institution_id=? AND effective_to IS NULL
                """, request.graceMinutes(), request.lateAfterMinutes(), request.halfDayMinutes(),
                    request.minimumFullDayMinutes(), toPgArray(request.weeklyOffDays()), request.alternateSaturdayOff(),
                    request.alternateSaturdayAnchor(), request.shiftStart(), request.shiftEnd(),
                    actorId, tenantId, institutionId);
        } else {
            jdbc.update("""
                INSERT INTO app.staff_attendance_rule
                  (tenant_id,staff_attendance_rule_id,institution_id,grace_minutes,late_after_minutes,
                   half_day_minutes,minimum_full_day_minutes,weekly_off_days,alternate_saturday_off,
                   alternate_saturday_anchor,shift_start_time,shift_end_time,effective_from,
                   created_by,updated_by)
                VALUES (?,?,?,?,?,?,?,?::smallint[],?,?,?,?,?,?,?)
                """, tenantId, UUID.randomUUID(), institutionId, request.graceMinutes(), request.lateAfterMinutes(),
                    request.halfDayMinutes(), request.minimumFullDayMinutes(),
                    toPgArray(request.weeklyOffDays()),
                    request.alternateSaturdayOff(), request.alternateSaturdayAnchor(), request.shiftStart(),
                    request.shiftEnd(), effectiveDate, actorId, actorId);
        }
        return getCurrent(tenantId,institutionId,null);
    }

    @Transactional(readOnly = true)
    public LocationSettings getLocation(UUID tenantId, UUID institutionId) {
        return jdbc.query("""
            SELECT latitude,longitude,radius_meters,gps_accuracy_threshold_meters,timezone,retention_days
              FROM app.institution_attendance_location
             WHERE tenant_id=? AND institution_id=?
            """, rs -> rs.next() ? new LocationSettings(rs.getBigDecimal("latitude"), rs.getBigDecimal("longitude"),
                rs.getInt("radius_meters"), rs.getInt("gps_accuracy_threshold_meters"),
                rs.getString("timezone"), rs.getInt("retention_days")) : null, tenantId, institutionId);
    }

    @Transactional
    public LocationSettings saveLocation(UUID tenantId, UUID institutionId, UUID actorId, LocationSettingsRequest request) {
        validateLocation(request);
        try { ZoneId.of(request.timezone()); }
        catch (java.time.DateTimeException ex) {
            throw new BusinessRuleViolationException("INVALID_ATTENDANCE_TIMEZONE", "Choose a valid IANA time zone.");
        }
        jdbc.update("""
            INSERT INTO app.institution_attendance_location
              (tenant_id,institution_attendance_location_id,institution_id,latitude,longitude,
               radius_meters,gps_accuracy_threshold_meters,timezone,retention_days,created_by,updated_by)
            VALUES (?,?,?,?,?,?,?,?,?,?,?)
            ON CONFLICT (tenant_id,institution_id) DO UPDATE SET
              latitude=EXCLUDED.latitude,longitude=EXCLUDED.longitude,
              radius_meters=EXCLUDED.radius_meters,
              gps_accuracy_threshold_meters=EXCLUDED.gps_accuracy_threshold_meters,
              timezone=EXCLUDED.timezone,retention_days=EXCLUDED.retention_days,
              updated_by=EXCLUDED.updated_by
            """, tenantId, UUID.randomUUID(), institutionId, request.latitude(), request.longitude(),
                request.radiusMeters(), request.gpsAccuracyThresholdMeters(), request.timezone(),
                request.retentionDays(), actorId, actorId);
        return getLocation(tenantId, institutionId);
    }

    static void validateLocation(LocationSettingsRequest request) {
        if (request == null || request.latitude() == null || request.longitude() == null
                || request.latitude().compareTo(BigDecimal.valueOf(-90)) < 0
                || request.latitude().compareTo(BigDecimal.valueOf(90)) > 0
                || request.longitude().compareTo(BigDecimal.valueOf(-180)) < 0
                || request.longitude().compareTo(BigDecimal.valueOf(180)) > 0
                || request.radiusMeters() < 1 || request.gpsAccuracyThresholdMeters() < 1
                || request.retentionDays() < 1 || request.timezone() == null || request.timezone().isBlank()) {
            throw new BusinessRuleViolationException("INVALID_ATTENDANCE_LOCATION",
                    "Enter valid coordinates, a positive geofence radius, GPS accuracy, retention period and time zone.");
        }
    }

    public boolean isHoliday(UUID tenantId, UUID institutionId, LocalDate date) {
        return calendar.isHoliday(tenantId, institutionId, date);
    }

    /** Shared working-day predicate for read-only consumers such as payroll. */
    public boolean isWeeklyOff(Policy policy, LocalDate date) {
        return StaffDailyAttendanceService.isWeeklyOff(policy.weeklyOffDays(),
                policy.alternateSaturdayOff(), policy.alternateSaturdayAnchor(), date);
    }

    public boolean hasApprovedLeave(UUID tenantId, UUID institutionId, UUID staffUserId, LocalDate date) {
        return leave.hasApprovedLeave(tenantId, institutionId, staffUserId, date);
    }

    private String toPgArray(List<Integer> values) {
        return "{" + String.join(",", values.stream().map(String::valueOf).toList()) + "}";
    }

    static void validate(PolicyRequest r) {
        if (r == null || r.graceMinutes() < 0 || r.graceMinutes() > 240
                || r.lateAfterMinutes() < 0 || r.lateAfterMinutes() > 720
                || r.halfDayMinutes() < 1 || r.halfDayMinutes() > 1440
                || r.minimumFullDayMinutes() < r.halfDayMinutes() || r.minimumFullDayMinutes() > 1440
                || r.weeklyOffDays() == null || r.weeklyOffDays().stream().anyMatch(d -> d == null || d < 1 || d > 7)
                || r.weeklyOffDays().stream().distinct().count() != r.weeklyOffDays().size()
                || (r.alternateSaturdayOff() && (r.alternateSaturdayAnchor() == null
                    || r.alternateSaturdayAnchor().getDayOfWeek() != java.time.DayOfWeek.SATURDAY))
                || r.shiftStart() == null || r.shiftEnd() == null || !r.shiftEnd().isAfter(r.shiftStart())) {
            throw new BusinessRuleViolationException("INVALID_ATTENDANCE_POLICY",
                    "Check shift times, minute thresholds, weekly offs and alternate Saturday anchor.");
        }
    }

    public record LocationSettingsRequest(BigDecimal latitude, BigDecimal longitude, int radiusMeters,
            int gpsAccuracyThresholdMeters, String timezone, int retentionDays) {}
    public record LocationSettings(BigDecimal latitude, BigDecimal longitude, int radiusMeters,
            int gpsAccuracyThresholdMeters, String timezone, int retentionDays) {}
    public record PolicyRequest(int graceMinutes, int lateAfterMinutes, int halfDayMinutes,
            int minimumFullDayMinutes, List<Integer> weeklyOffDays, boolean alternateSaturdayOff,
            LocalDate alternateSaturdayAnchor, LocalTime shiftStart, LocalTime shiftEnd) {}
    public record Policy(int graceMinutes, int lateAfterMinutes, int halfDayMinutes,
            int minimumFullDayMinutes, List<Integer> weeklyOffDays, boolean alternateSaturdayOff,
            LocalDate alternateSaturdayAnchor, LocalTime shiftStart, LocalTime shiftEnd, String timezone) {
        static Policy defaults() { return new Policy(0,0,180,360,List.of(7),false,null,null,null,null); }
        Policy withShift(LocalTime start, LocalTime end, ZoneId zone) {
            return new Policy(graceMinutes,lateAfterMinutes,halfDayMinutes,minimumFullDayMinutes,
                    weeklyOffDays,alternateSaturdayOff,alternateSaturdayAnchor,start,end,zone.getId());
        }
    }
}
