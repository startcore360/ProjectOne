package com.edu360.api.attendance;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.exception.BusinessRuleViolationException;
import com.edu360.api.identity.UserType;
import com.edu360.api.rbac.ScopeType;
import com.edu360.api.tenant.Tenant;
import com.edu360.api.tenant.TenantContext;
import com.edu360.api.tenant.TenantRepository;
import com.edu360.api.tenant.TenantState;

/**
 * Institution-local EOD materializer. Inserts once per tenant/staff/day; existing results are
 * immutable to reruns. Corrections are represented separately and never rewritten by this job.
 */
@Component
public class StaffAttendanceEndOfDayJob {
    private static final Logger log = LoggerFactory.getLogger(StaffAttendanceEndOfDayJob.class);
    private final TenantRepository tenants;
    private final JdbcTemplate jdbc;
    private final StaffAttendancePolicyService policies;
    private final TransactionTemplate transactions;

    @Autowired
    public StaffAttendanceEndOfDayJob(TenantRepository tenants, JdbcTemplate jdbc, StaffAttendancePolicyService policies,
            PlatformTransactionManager transactionManager) {
        this.tenants = tenants; this.jdbc = jdbc; this.policies = policies;
        this.transactions = new TransactionTemplate(transactionManager);
    }

    StaffAttendanceEndOfDayJob(JdbcTemplate jdbc, StaffAttendancePolicyService policies) {
        this.tenants = null; this.jdbc = jdbc; this.policies = policies; this.transactions = null;
    }

    /** Poll frequently so institutions in different time zones are evaluated on their own day. */
    @Scheduled(cron = "0 */5 * * * *", zone = "UTC")
    public void runInstitutionLocalDays() {
        long startedAt = System.nanoTime();
        int created = 0, finalized = 0, unchanged = 0, failed = 0, tenantCount = 0;
        for (Tenant tenant : tenants.findAllByOrderByTenantNameAsc()) {
            if (tenant.getState() != TenantState.ACTIVE && tenant.getState() != TenantState.TRIAL) continue;
            SecurityContext previous = SecurityContextHolder.getContext();
            try {
                TenantContext.set(tenant.getTenantId(),tenant.getIsolationMode(),tenant.getDbConnectionRef(),
                        "ALL",java.util.Set.of(),"SYSTEM",ScopeType.TENANT);
                UUID systemActor = jdbc.query("""
                    SELECT user_account_id FROM app.user_account
                     WHERE tenant_id=? AND user_type='SYSTEM' AND status='ACTIVE'
                     ORDER BY created_at LIMIT 1
                    """,rs -> rs.next() ? rs.getObject(1,UUID.class) : null,tenant.getTenantId());
                if (systemActor == null) {
                    failed++;
                    log.warn("C13 EOD skipped tenant: missing SYSTEM actor; skipped=1.");
                    continue;
                }
                var context = SecurityContextHolder.createEmptyContext();
                context.setAuthentication(new UsernamePasswordAuthenticationToken(
                        new TenantPrincipal(tenant.getTenantId(),systemActor,UserType.SYSTEM,
                                "Staff attendance end-of-day job",false),null,java.util.List.of()));
                SecurityContextHolder.setContext(context);
                tenantCount++;
                List<InstitutionZone> institutions = jdbc.query("""
                    SELECT institution_id,timezone
                      FROM app.institution_attendance_location
                     WHERE tenant_id=?
                     ORDER BY institution_id
                    """,(rs,n) -> new InstitutionZone(tenant.getTenantId(),
                        rs.getObject("institution_id",UUID.class),rs.getString("timezone")),tenant.getTenantId());
                for (InstitutionZone institution : institutions) {
                    try {
                        ZoneId zone = ZoneId.of(institution.timezone());
                        LocalDate localDay = LocalDate.now(zone);
                        int[] result = transactions.execute(status ->
                                materializeInstitutionDay(institution,localDay,Instant.now(),zone,systemActor));
                        if (result != null) { created += result[0]; finalized += result[1]; unchanged += result[2]; }
                    } catch (RuntimeException ex) {
                        failed++;
                        log.warn("C13 EOD institution processing failed; failed=1.");
                    }
                }
            } catch (RuntimeException ex) {
                failed++;
                log.warn("C13 EOD tenant processing failed; failed=1.");
            } finally {
                SecurityContextHolder.setContext(previous);
                TenantContext.clear();
            }
        }
        log.info("event=scheduled_job_run job=staff_attendance_eod tenants={} created={} finalized={} unchanged={} failed={} duration_ms={}",
                tenantCount,created,finalized,unchanged,failed,(System.nanoTime()-startedAt)/1_000_000);
    }

    public int[] materializeInstitutionDay(InstitutionZone institution, LocalDate day, Instant now, ZoneId zone, UUID systemActor) {
        List<UUID> staffIds = jdbc.query("""
            SELECT DISTINCT profile.user_account_id
              FROM app.staff_profile profile
              JOIN app.staff_assignment assignment
                ON assignment.tenant_id=profile.tenant_id
               AND assignment.staff_profile_id=profile.staff_profile_id
             WHERE profile.tenant_id=? AND assignment.institution_id=?
               AND assignment.status='ACTIVE' AND profile.employment_status='ACTIVE'
               AND profile.user_account_id IS NOT NULL
               AND (profile.joined_on IS NULL OR profile.joined_on<=?)
               AND (profile.left_on IS NULL OR profile.left_on>=?)
            """, (rs, n) -> rs.getObject(1, UUID.class),
                institution.tenantId(), institution.institutionId(), day, day);
        int created = 0, finalized = 0, unchanged = 0;
        for (UUID staffId : staffIds) {
            var policy = policies.get(institution.tenantId(), institution.institutionId(), staffId, day);
            LocalDateTime shiftStart = day.atTime(policy.shiftStart());
            LocalDateTime shiftEnd = day.atTime(policy.shiftEnd());
            boolean holiday = policies.isHoliday(institution.tenantId(), institution.institutionId(), day);
            boolean weeklyOff = StaffDailyAttendanceService.isWeeklyOff(policy.weeklyOffDays(),
                    policy.alternateSaturdayOff(), policy.alternateSaturdayAnchor(), day);
            boolean leave = policies.hasApprovedLeave(institution.tenantId(), institution.institutionId(), staffId, day);

            Capture capture = jdbc.query("""
                SELECT staff_attendance_checkin_id,captured_at
                  FROM app.staff_attendance_checkin
                 WHERE tenant_id=? AND institution_id=? AND staff_user_id=?
                   AND attendance_date=? AND status='PRESENT'
                 ORDER BY captured_at LIMIT 1
                """, rs -> rs.next() ? new Capture(rs.getObject(1, UUID.class), rs.getObject(2, java.time.OffsetDateTime.class).toInstant()) : null,
                    institution.tenantId(), institution.institutionId(), staffId, day);

            Instant checkIn = capture == null ? null : capture.capturedAt();
            var calculated = calculateFinalStatus(policy, day, now, zone, checkIn, holiday, weeklyOff, leave);
            if (calculated.isEmpty()) { unchanged++; continue; }
            String status = calculated.get().status();
            int workedMinutes = calculated.get().workedMinutes();
            int updated = jdbc.update("""
                UPDATE app.staff_daily_attendance
                   SET worked_minutes=?,status=?,is_finalized=true,calculated_at=now(),
                       updated_at=now(),updated_by=?,row_version=row_version+1
                 WHERE tenant_id=? AND institution_id=? AND staff_user_id=? AND attendance_date=?
                   AND is_finalized=false
                   AND NOT EXISTS (SELECT 1 FROM app.staff_daily_attendance_revision revision
                                    WHERE revision.tenant_id=staff_daily_attendance.tenant_id
                                      AND revision.daily_attendance_id=staff_daily_attendance.staff_daily_attendance_id)
                """, workedMinutes,status,systemActor,institution.tenantId(),institution.institutionId(),staffId,day);
            if (updated == 1) { finalized++; continue; }
            UUID dailyId = UUID.randomUUID();
            int inserted = jdbc.update("""
                INSERT INTO app.staff_daily_attendance
                  (tenant_id,staff_daily_attendance_id,institution_id,staff_user_id,attendance_date,
                   check_in_at,source_checkin_id,worked_minutes,shift_start_at,shift_end_at,status,
                   is_finalized,created_by,updated_by,calculated_at)
                VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,now())
                ON CONFLICT (tenant_id,staff_user_id,attendance_date) DO NOTHING
                """, institution.tenantId(), dailyId, institution.institutionId(), staffId, day,
                    com.edu360.api.time.SqlTime.utc(checkIn), capture == null ? null : capture.checkinId(), workedMinutes,
                    shiftStart.atZone(zone).toOffsetDateTime(), shiftEnd.atZone(zone).toOffsetDateTime(),
                    status,true,systemActor,systemActor);
            if (inserted == 1) created++;
            else {
                UUID existingInstitution = jdbc.query("""
                    SELECT institution_id FROM app.staff_daily_attendance
                     WHERE tenant_id=? AND staff_user_id=? AND attendance_date=?
                    """,rs -> rs.next() ? rs.getObject(1,UUID.class) : null,
                        institution.tenantId(),staffId,day);
                if (existingInstitution != null && !institution.institutionId().equals(existingInstitution)) {
                    throw new BusinessRuleViolationException("STAFF_ATTENDANCE_DAY_ALREADY_RECORDED_IN_ANOTHER_INSTITUTION",
                            "This staff member already has an attendance record for the selected institution day.");
                }
                unchanged++;
            }
        }
        return new int[] {created, finalized, unchanged};
    }

    static java.util.Optional<FinalizedDay> calculateFinalStatus(
            StaffAttendancePolicyService.Policy policy, LocalDate day, Instant now, ZoneId zone,
            Instant checkIn, boolean holiday, boolean weeklyOff, boolean approvedLeave) {
        Instant shiftEnd = day.atTime(policy.shiftEnd()).atZone(zone).toInstant();
        if (holiday) return java.util.Optional.of(new FinalizedDay("HOLIDAY",0));
        if (weeklyOff) return java.util.Optional.of(new FinalizedDay("WEEKLY_OFF",0));
        if (approvedLeave) return java.util.Optional.of(new FinalizedDay("ON_LEAVE",0));
        if (now.isBefore(shiftEnd)) return java.util.Optional.empty();
        if (checkIn == null) return java.util.Optional.of(new FinalizedDay("ABSENT",0));
        LocalDateTime shiftStart = day.atTime(policy.shiftStart());
        LocalDateTime localCheckIn = LocalDateTime.ofInstant(checkIn,zone);
        int minutes = (int)Math.min(1440,Math.max(0,Duration.between(checkIn,shiftEnd).toMinutes()));
        if (minutes < policy.halfDayMinutes()) return java.util.Optional.of(new FinalizedDay("ABSENT",minutes));
        if (minutes < policy.minimumFullDayMinutes()) return java.util.Optional.of(new FinalizedDay("HALF_DAY",minutes));
        boolean late = localCheckIn.isAfter(shiftStart.plusMinutes((long)policy.graceMinutes()+policy.lateAfterMinutes()));
        return java.util.Optional.of(new FinalizedDay(late ? "LATE" : "PRESENT",minutes));
    }

    record FinalizedDay(String status, int workedMinutes) {}
    public record InstitutionZone(UUID tenantId, UUID institutionId, String timezone) {}
    private record Capture(UUID checkinId, Instant capturedAt) {}
}
