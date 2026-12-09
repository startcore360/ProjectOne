package com.edu360.api.engagement;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.identity.UserType;
import com.edu360.api.rbac.ScopeType;
import com.edu360.api.tenant.Tenant;
import com.edu360.api.tenant.TenantContext;
import com.edu360.api.tenant.TenantRepository;
import com.edu360.api.tenant.TenantState;

/**
 * Institution-local C19 materializer. It reads existing academic records only and uses
 * ON CONFLICT DO NOTHING so a repeat run for the same local date is idempotent.
 */
@Component
public class EngagementDailyJob {
    private static final Logger log=LoggerFactory.getLogger(EngagementDailyJob.class);
    private final TenantRepository tenants;
    private final JdbcTemplate jdbc;
    private final EngagementService engagement;
    private final TransactionTemplate transactions;

    @Autowired
    public EngagementDailyJob(TenantRepository tenants,JdbcTemplate jdbc,EngagementService engagement,
            PlatformTransactionManager transactionManager) {
        this.tenants=tenants;
        this.jdbc=jdbc;
        this.engagement=engagement;
        this.transactions=new TransactionTemplate(transactionManager);
    }

    @Scheduled(cron="0 20 2 * * *",zone="UTC")
    public void materializeYesterdayForEnabledInstitutions() {
        long startedAt=System.nanoTime();
        int institutions=0,disabled=0,failed=0,skippedSystem=0;
        for(Tenant tenant:tenants.findAllByOrderByTenantNameAsc()) {
            if(tenant.getState()!=TenantState.ACTIVE && tenant.getState()!=TenantState.TRIAL) continue;
            SecurityContext previous=SecurityContextHolder.getContext();
            try {
                TenantContext.set(tenant.getTenantId(),tenant.getIsolationMode(),tenant.getDbConnectionRef(),
                        "ALL",java.util.Set.of(),"SYSTEM",ScopeType.TENANT);
                UUID systemActor=jdbc.query("""
                    SELECT user_account_id FROM app.user_account
                     WHERE tenant_id=? AND user_type='SYSTEM' AND status='ACTIVE'
                     ORDER BY created_at LIMIT 1
                    """,rs->rs.next()?rs.getObject(1,UUID.class):null,tenant.getTenantId());
                if(systemActor==null) {
                    skippedSystem++;
                    log.warn("C19 badge materialization skipped tenant: missing SYSTEM actor; skipped=1.");
                    continue;
                }
                var auth=SecurityContextHolder.createEmptyContext();
                auth.setAuthentication(new UsernamePasswordAuthenticationToken(
                        new TenantPrincipal(tenant.getTenantId(),systemActor,UserType.SYSTEM,
                                "Engagement daily job",false),null,List.of()));
                SecurityContextHolder.setContext(auth);
                List<InstitutionZone> zones=jdbc.query("""
                    SELECT l.institution_id,l.timezone
                      FROM app.institution_attendance_location l
                      JOIN app.institution i ON i.tenant_id=l.tenant_id AND i.institution_id=l.institution_id
                     WHERE l.tenant_id=? AND i.status='ACTIVE'
                     ORDER BY l.institution_id
                    """,(rs,n)->new InstitutionZone(tenant.getTenantId(),
                        rs.getObject("institution_id",UUID.class),rs.getString("timezone")),tenant.getTenantId());
                for(InstitutionZone institution:zones) {
                    try {
                        ZoneId zone=ZoneId.of(institution.timezone());
                        LocalDate day=LocalDate.now(zone).minusDays(1);
                        if(!materializeIfEnabled(institution,day,zone,systemActor)) {
                            disabled++;
                            continue;
                        }
                        institutions++;
                    } catch(RuntimeException ex) {
                        failed++;
                        log.warn("C19 daily materialization failed for one institution; failed=1.");
                    }
                }
            } catch(RuntimeException ex) {
                failed++;
                log.warn("C19 tenant materialization failed; failed=1.");
            } finally {
                SecurityContextHolder.setContext(previous);
                TenantContext.clear();
            }
        }
        log.info("event=scheduled_job_run job=engagement_daily_badges institutions={} disabled={} failed={} skipped_system={} duration_ms={}",
                institutions,disabled,failed,skippedSystem,(System.nanoTime()-startedAt)/1_000_000);
    }

    boolean materializeIfEnabled(InstitutionZone institution,LocalDate day,ZoneId zone,UUID systemActor) {
        if(!engagement.isEnabled(institution.tenantId(),institution.institutionId())) return false;
        transactions.executeWithoutResult(status ->
                materializeInstitutionDay(institution,day,zone,systemActor));
        return true;
    }

    void materializeInstitutionDay(InstitutionZone institution,LocalDate day,ZoneId zone,UUID systemActor) {
        UUID tenantId=institution.tenantId(),institutionId=institution.institutionId();
        String timezone=zone.getId();
        materializeStudentAttendance(tenantId,institutionId,day,systemActor);
        materializeStudentHomework(tenantId,institutionId,day,timezone,systemActor);
        materializeStudentLibrary(tenantId,institutionId,day,timezone,systemActor);
        materializeTeacherMarking(tenantId,institutionId,day,timezone,systemActor);
        materializeTeacherHomeworkCheck(tenantId,institutionId,day,timezone,systemActor);
        awardStreakBadges(tenantId,institutionId,day,systemActor);
        awardTeacherWeeklyHomeworkBadge(tenantId,institutionId,day,timezone,systemActor);
    }

    private void materializeStudentAttendance(UUID tenant,UUID institution,LocalDate day,UUID actor) {
        jdbc.update("""
            WITH daily AS (
              SELECT e.student_profile_id,
                     count(*)::integer AS expected_count,
                     count(*) FILTER(WHERE ae.status='PRESENT')::integer AS present_count,
                     bool_or(ae.status='ON_APPROVED_LEAVE') AS has_approved_leave
                FROM app.attendance_session s
                JOIN app.student_enrollment e ON e.tenant_id=s.tenant_id
                 AND e.institution_id=s.institution_id
                 AND ((s.section_id IS NOT NULL AND e.section_id=s.section_id)
                   OR (s.subject_group_id IS NOT NULL AND EXISTS (
                     SELECT 1 FROM app.subject_group_member gm
                      WHERE gm.tenant_id=e.tenant_id AND gm.institution_id=e.institution_id
                        AND gm.enrollment_id=e.enrollment_id AND gm.subject_group_id=s.subject_group_id)))
                 AND e.outcome='IN_PROGRESS' AND e.ended_on IS NULL
                 AND e.started_on<=s.attendance_date
                LEFT JOIN app.attendance_entry ae ON ae.tenant_id=s.tenant_id
                 AND ae.institution_id=s.institution_id AND ae.attendance_session_id=s.attendance_session_id
                 AND ae.enrollment_id=e.enrollment_id AND ae.academic_year=s.academic_year
               WHERE s.tenant_id=? AND s.institution_id=? AND s.attendance_date=?
                 AND s.held_status='HELD'
                 AND NOT EXISTS (
                   SELECT 1 FROM app.academic_calendar_event h
                    WHERE h.tenant_id=s.tenant_id
                      AND (h.institution_id=s.institution_id OR (h.institution_id IS NULL AND h.source_level='UNIVERSITY'))
                      AND h.event_type IN ('LOCAL_HOLIDAY','UNIVERSITY_HOLIDAY')
                      AND h.start_date<=s.attendance_date AND h.end_date>=s.attendance_date)
                 AND NOT EXISTS (
                   SELECT 1 FROM app.weekly_off_rule w
                    WHERE w.day_type='OFF' AND w.tenant_id=s.tenant_id AND w.institution_id=s.institution_id
                      AND w.day_of_week=extract(isodow FROM s.attendance_date)
                      AND s.attendance_date BETWEEN w.effective_from AND COALESCE(w.effective_to,s.attendance_date)
                      AND (w.occurrence='ALL'
                        OR (w.occurrence='ODD' AND mod(extract(week FROM s.attendance_date)::integer,2)=1)
                        OR (w.occurrence='EVEN' AND mod(extract(week FROM s.attendance_date)::integer,2)=0)))
               GROUP BY e.student_profile_id
              HAVING NOT COALESCE(bool_or(ae.status='ON_APPROVED_LEAVE'),false)
                 AND NOT EXISTS (
                   SELECT 1 FROM app.attendance_medical_exemption m
                    WHERE m.tenant_id=? AND m.institution_id=? AND m.student_profile_id=e.student_profile_id
                      AND m.status='APPROVED' AND m.start_date<=? AND m.end_date>=?)
            ), calculated AS (
              SELECT d.student_profile_id,d.expected_count,d.present_count,
                     (d.expected_count>0 AND d.present_count=d.expected_count) AS qualifies,
                     COALESCE(prev.current_streak,0) AS previous_streak,
                     COALESCE(prev.best_streak,0) AS previous_best
                FROM daily d
                LEFT JOIN LATERAL (
                  SELECT current_streak,best_streak FROM app.engagement_daily_activity p
                   WHERE p.tenant_id=? AND p.institution_id=? AND p.subject_kind='STUDENT'
                     AND p.subject_id=d.student_profile_id AND p.activity_kind='ATTENDANCE'
                     AND p.activity_date<?
                   ORDER BY p.activity_date DESC LIMIT 1
                ) prev ON true
            )
            INSERT INTO app.engagement_daily_activity
              (tenant_id,engagement_daily_activity_id,institution_id,subject_kind,subject_id,
               activity_kind,activity_date,qualifies,excused,quantity,success_count,current_streak,best_streak)
            SELECT ?,gen_random_uuid(),?,'STUDENT',student_profile_id,'ATTENDANCE',?,qualifies,false,
                   expected_count,present_count,
                   CASE WHEN qualifies THEN previous_streak+1 ELSE 0 END,
                   greatest(previous_best,CASE WHEN qualifies THEN previous_streak+1 ELSE 0 END)
              FROM calculated
            ON CONFLICT (tenant_id,institution_id,subject_kind,subject_id,activity_kind,activity_date) DO NOTHING
            """,tenant,institution,day,tenant,institution,day,day,tenant,institution,day,
                tenant,institution,day);
    }

    private void materializeStudentHomework(UUID tenant,UUID institution,LocalDate day,String timezone,UUID actor) {
        jdbc.update("""
            WITH due AS (
              SELECT e.student_profile_id,count(*)::integer AS due_count,
                     count(*) FILTER(WHERE sub.submission_id IS NOT NULL AND sub.is_late=false
                                      AND sub.submitted_at<=a.due_at)::integer AS on_time_count
                FROM app.assignment a
                JOIN app.student_enrollment e ON e.tenant_id=a.tenant_id AND e.institution_id=a.institution_id
                 AND ((a.section_id IS NOT NULL AND e.section_id=a.section_id)
                   OR (a.subject_group_id IS NOT NULL AND EXISTS (
                     SELECT 1 FROM app.subject_group_member gm
                      WHERE gm.tenant_id=e.tenant_id AND gm.institution_id=e.institution_id
                        AND gm.enrollment_id=e.enrollment_id AND gm.subject_group_id=a.subject_group_id)))
                 AND e.outcome='IN_PROGRESS' AND e.ended_on IS NULL
                 AND e.started_on<=? 
                LEFT JOIN app.assignment_submission sub ON sub.tenant_id=a.tenant_id
                 AND sub.assignment_id=a.assignment_id AND sub.student_profile_id=e.student_profile_id
               WHERE a.tenant_id=? AND a.institution_id=? AND a.status IN ('PUBLISHED','CLOSED')
                 AND a.assignment_kind='HOMEWORK'
                 AND (a.due_at AT TIME ZONE ? )::date=?
                 AND NOT EXISTS (SELECT 1 FROM app.academic_calendar_event h
                    WHERE h.tenant_id=a.tenant_id
                      AND (h.institution_id=a.institution_id OR (h.institution_id IS NULL AND h.source_level='UNIVERSITY'))
                      AND h.event_type IN ('LOCAL_HOLIDAY','UNIVERSITY_HOLIDAY')
                      AND h.start_date<=? AND h.end_date>=?)
                 AND NOT EXISTS (SELECT 1 FROM app.weekly_off_rule w
                    WHERE w.day_type='OFF' AND w.tenant_id=a.tenant_id AND w.institution_id=a.institution_id
                      AND w.day_of_week=extract(isodow FROM ?::date)
                      AND ?::date BETWEEN w.effective_from AND COALESCE(w.effective_to,?::date)
                      AND (w.occurrence='ALL'
                        OR (w.occurrence='ODD' AND mod(extract(week FROM ?::date)::integer,2)=1)
                        OR (w.occurrence='EVEN' AND mod(extract(week FROM ?::date)::integer,2)=0)))
                 AND NOT EXISTS (SELECT 1 FROM app.attendance_entry ae
                    JOIN app.attendance_session ats ON ats.tenant_id=ae.tenant_id
                     AND ats.institution_id=ae.institution_id AND ats.attendance_session_id=ae.attendance_session_id
                    WHERE ae.tenant_id=e.tenant_id AND ae.enrollment_id=e.enrollment_id
                      AND ats.attendance_date=? AND ae.status='ON_APPROVED_LEAVE')
                 AND NOT EXISTS (SELECT 1 FROM app.attendance_medical_exemption m
                    WHERE m.tenant_id=e.tenant_id AND m.institution_id=e.institution_id
                      AND m.student_profile_id=e.student_profile_id AND m.status='APPROVED'
                      AND m.start_date<=? AND m.end_date>=?)
               GROUP BY e.student_profile_id
            ), calculated AS (
              SELECT d.*,COALESCE(prev.current_streak,0) AS previous_streak,
                     COALESCE(prev.best_streak,0) AS previous_best
                FROM due d LEFT JOIN LATERAL (
                  SELECT current_streak,best_streak FROM app.engagement_daily_activity p
                   WHERE p.tenant_id=? AND p.institution_id=? AND p.subject_kind='STUDENT'
                     AND p.subject_id=d.student_profile_id AND p.activity_kind='HOMEWORK_ON_TIME'
                     AND p.activity_date<?
                   ORDER BY p.activity_date DESC LIMIT 1
                ) prev ON true
            )
            INSERT INTO app.engagement_daily_activity
              (tenant_id,engagement_daily_activity_id,institution_id,subject_kind,subject_id,
               activity_kind,activity_date,qualifies,quantity,success_count,current_streak,best_streak)
            SELECT ?,gen_random_uuid(),?,'STUDENT',student_profile_id,'HOMEWORK_ON_TIME',?,
                   due_count=on_time_count,due_count,on_time_count,
                   CASE WHEN due_count=on_time_count THEN previous_streak+1 ELSE 0 END,
                   greatest(previous_best,CASE WHEN due_count=on_time_count THEN previous_streak+1 ELSE 0 END)
              FROM calculated
            ON CONFLICT (tenant_id,institution_id,subject_kind,subject_id,activity_kind,activity_date) DO NOTHING
            """,day,tenant,institution,timezone,day,day,day,day,day,day,day,day,day,day,day,
                tenant,institution,day,tenant,institution,day);
    }

    private void materializeStudentLibrary(UUID tenant,UUID institution,LocalDate day,String timezone,UUID actor) {
        jdbc.update("""
            WITH returns AS (
              SELECT p.student_profile_id,count(*)::integer AS return_count,
                     count(*) FILTER(WHERE due.effective_due_date IS NOT NULL
                       AND c.returned_at<=((due.effective_due_date+1)::timestamp AT TIME ZONE ?))::integer AS on_time_count
                FROM app.book_circulation c
                JOIN app.student_profile p ON p.tenant_id=c.tenant_id AND p.student_profile_id=c.borrower_student_profile_id
                LEFT JOIN LATERAL (
                  SELECT candidate_day::date AS effective_due_date
                    FROM generate_series(c.due_date::timestamp,(c.due_date+30)::timestamp,interval '1 day') AS days(candidate_day)
                   WHERE NOT EXISTS (SELECT 1 FROM app.academic_calendar_event h
                      WHERE h.tenant_id=c.tenant_id
                        AND (h.institution_id=c.institution_id OR (h.institution_id IS NULL AND h.source_level='UNIVERSITY'))
                        AND h.event_type IN ('LOCAL_HOLIDAY','UNIVERSITY_HOLIDAY')
                        AND h.start_date<=candidate_day::date AND h.end_date>=candidate_day::date)
                     AND NOT EXISTS (SELECT 1 FROM app.weekly_off_rule w
                      WHERE w.day_type='OFF' AND w.tenant_id=c.tenant_id AND w.institution_id=c.institution_id
                        AND w.day_of_week=extract(isodow FROM candidate_day::date)
                        AND candidate_day::date BETWEEN w.effective_from AND COALESCE(w.effective_to,candidate_day::date)
                        AND (w.occurrence='ALL'
                          OR (w.occurrence='ODD' AND mod(extract(week FROM candidate_day::date)::integer,2)=1)
                          OR (w.occurrence='EVEN' AND mod(extract(week FROM candidate_day::date)::integer,2)=0)))
                     AND NOT EXISTS (SELECT 1 FROM app.student_enrollment e
                      JOIN app.attendance_entry ae ON ae.tenant_id=e.tenant_id AND ae.enrollment_id=e.enrollment_id
                      JOIN app.attendance_session ats ON ats.tenant_id=ae.tenant_id AND ats.institution_id=ae.institution_id
                       AND ats.attendance_session_id=ae.attendance_session_id
                      WHERE e.tenant_id=p.tenant_id AND e.student_profile_id=p.student_profile_id
                        AND ats.attendance_date=candidate_day::date AND ae.status='ON_APPROVED_LEAVE')
                     AND NOT EXISTS (SELECT 1 FROM app.attendance_medical_exemption m
                      WHERE m.tenant_id=p.tenant_id AND m.institution_id=c.institution_id
                        AND m.student_profile_id=p.student_profile_id AND m.status='APPROVED'
                        AND m.start_date<=candidate_day::date AND m.end_date>=candidate_day::date)
                   ORDER BY candidate_day LIMIT 1
                ) due ON true
               WHERE c.tenant_id=? AND c.institution_id=? AND c.status='RETURNED' AND c.returned_at IS NOT NULL
                 AND (c.returned_at AT TIME ZONE ?)::date=?
                 AND NOT EXISTS (SELECT 1 FROM app.academic_calendar_event h
                    WHERE h.tenant_id=c.tenant_id
                      AND (h.institution_id=c.institution_id OR (h.institution_id IS NULL AND h.source_level='UNIVERSITY'))
                      AND h.event_type IN ('LOCAL_HOLIDAY','UNIVERSITY_HOLIDAY')
                      AND h.start_date<=? AND h.end_date>=?)
                 AND NOT EXISTS (SELECT 1 FROM app.weekly_off_rule w
                    WHERE w.day_type='OFF' AND w.tenant_id=c.tenant_id AND w.institution_id=c.institution_id
                      AND w.day_of_week=extract(isodow FROM ?::date)
                      AND ?::date BETWEEN w.effective_from AND COALESCE(w.effective_to,?::date)
                      AND (w.occurrence='ALL'
                        OR (w.occurrence='ODD' AND mod(extract(week FROM ?::date)::integer,2)=1)
                        OR (w.occurrence='EVEN' AND mod(extract(week FROM ?::date)::integer,2)=0)))
                 AND NOT EXISTS (SELECT 1 FROM app.student_enrollment e
                    JOIN app.attendance_entry ae ON ae.tenant_id=e.tenant_id AND ae.enrollment_id=e.enrollment_id
                    JOIN app.attendance_session ats ON ats.tenant_id=ae.tenant_id AND ats.institution_id=ae.institution_id
                     AND ats.attendance_session_id=ae.attendance_session_id
                    WHERE e.tenant_id=p.tenant_id AND e.student_profile_id=p.student_profile_id
                      AND ats.attendance_date=? AND ae.status='ON_APPROVED_LEAVE')
                 AND NOT EXISTS (SELECT 1 FROM app.attendance_medical_exemption m
                    WHERE m.tenant_id=p.tenant_id AND m.institution_id=c.institution_id
                      AND m.student_profile_id=p.student_profile_id AND m.status='APPROVED'
                      AND m.start_date<=? AND m.end_date>=?)
               GROUP BY p.student_profile_id
            ), calculated AS (
              SELECT r.*,COALESCE(prev.current_streak,0) AS previous_streak,
                     COALESCE(prev.best_streak,0) AS previous_best
                FROM returns r LEFT JOIN LATERAL (
                  SELECT current_streak,best_streak FROM app.engagement_daily_activity p
                   WHERE p.tenant_id=? AND p.institution_id=? AND p.subject_kind='STUDENT'
                     AND p.subject_id=r.student_profile_id AND p.activity_kind='LIBRARY_ON_TIME'
                     AND p.activity_date<?
                   ORDER BY p.activity_date DESC LIMIT 1
                ) prev ON true
            )
            INSERT INTO app.engagement_daily_activity
              (tenant_id,engagement_daily_activity_id,institution_id,subject_kind,subject_id,
               activity_kind,activity_date,qualifies,quantity,success_count,current_streak,best_streak)
            SELECT ?,gen_random_uuid(),?,'STUDENT',student_profile_id,'LIBRARY_ON_TIME',?,
                   return_count=on_time_count,return_count,on_time_count,
                   CASE WHEN return_count=on_time_count THEN previous_streak+1 ELSE 0 END,
                   greatest(previous_best,CASE WHEN return_count=on_time_count THEN previous_streak+1 ELSE 0 END)
              FROM calculated
            ON CONFLICT (tenant_id,institution_id,subject_kind,subject_id,activity_kind,activity_date) DO NOTHING
            """,timezone,tenant,institution,timezone,day,day,day,day,day,day,day,day,day,day,day,
                tenant,institution,day,tenant,institution,day);
    }

    private void materializeTeacherMarking(UUID tenant,UUID institution,LocalDate day,String timezone,UUID actor) {
        jdbc.update("""
            WITH expected_slots AS (
              SELECT ts.tenant_id,ts.institution_id,ts.timetable_slot_id,ts.end_time,sp.user_account_id
                FROM app.timetable_slot ts
                JOIN app.subject_allocation sa ON sa.tenant_id=ts.tenant_id
                 AND sa.institution_id=ts.institution_id AND sa.subject_allocation_id=ts.subject_allocation_id
                LEFT JOIN app.substitute_assignment suba ON suba.tenant_id=sa.tenant_id
                 AND suba.institution_id=sa.institution_id AND suba.subject_allocation_id=sa.subject_allocation_id
                 AND suba.start_date<=? AND suba.end_date>=?
                JOIN app.staff_assignment st ON st.tenant_id=sa.tenant_id
                 AND st.staff_assignment_id=COALESCE(suba.substitute_staff_assignment_id,sa.staff_assignment_id)
                JOIN app.staff_profile sp ON sp.tenant_id=st.tenant_id AND sp.staff_profile_id=st.staff_profile_id
               WHERE ts.tenant_id=? AND ts.institution_id=? AND ts.status='PUBLISHED'
                 AND ts.day_of_week=extract(isodow FROM ?::date)
                 AND ts.valid_from<=? AND (ts.valid_to IS NULL OR ts.valid_to>=?)
                 AND sa.status='ACTIVE' AND st.status='ACTIVE'
                 AND st.effective_from<=? AND (st.effective_to IS NULL OR st.effective_to>=?)
                 AND sp.employment_status='ACTIVE' AND sp.user_account_id IS NOT NULL
                 AND NOT EXISTS (SELECT 1 FROM app.academic_calendar_event h
                    WHERE h.tenant_id=ts.tenant_id
                      AND (h.institution_id=ts.institution_id OR (h.institution_id IS NULL AND h.source_level='UNIVERSITY'))
                      AND h.event_type IN ('LOCAL_HOLIDAY','UNIVERSITY_HOLIDAY')
                      AND h.start_date<=? AND h.end_date>=?)
                 AND NOT EXISTS (SELECT 1 FROM app.weekly_off_rule w
                    WHERE w.day_type='OFF' AND w.tenant_id=ts.tenant_id AND w.institution_id=ts.institution_id
                      AND w.day_of_week=extract(isodow FROM ?::date)
                      AND ?::date BETWEEN w.effective_from AND COALESCE(w.effective_to,?::date)
                      AND (w.occurrence='ALL'
                        OR (w.occurrence='ODD' AND mod(extract(week FROM ?::date)::integer,2)=1)
                        OR (w.occurrence='EVEN' AND mod(extract(week FROM ?::date)::integer,2)=0)))
                 AND NOT EXISTS (SELECT 1 FROM app.staff_daily_attendance d
                    WHERE d.tenant_id=ts.tenant_id AND d.institution_id=ts.institution_id
                      AND d.staff_user_id=sp.user_account_id AND d.attendance_date=? AND d.status='ON_LEAVE')
            ), marked AS (
              SELECT e.user_account_id,
                     count(*) FILTER(WHERE s.held_status IS DISTINCT FROM 'NOT_HELD')::integer AS class_count,
                     count(s.attendance_session_id) FILTER(WHERE s.held_status='HELD'
                       AND s.marked_by_user_id=e.user_account_id
                       AND s.submitted_at<=((s.attendance_date+e.end_time) AT TIME ZONE ?))::integer AS on_time_count
                FROM expected_slots e
                LEFT JOIN app.attendance_session s ON s.tenant_id=e.tenant_id AND s.institution_id=e.institution_id
                 AND s.timetable_slot_id=e.timetable_slot_id AND s.attendance_date=?
               GROUP BY e.user_account_id
              HAVING count(*) FILTER(WHERE s.held_status IS DISTINCT FROM 'NOT_HELD')>0
            ), calculated AS (
              SELECT m.*,COALESCE(prev.current_streak,0) AS previous_streak,
                     COALESCE(prev.best_streak,0) AS previous_best
                FROM marked m LEFT JOIN LATERAL (
                  SELECT current_streak,best_streak FROM app.engagement_daily_activity p
                   WHERE p.tenant_id=? AND p.institution_id=? AND p.subject_kind='STAFF'
                     AND p.subject_id=m.user_account_id AND p.activity_kind='TEACHER_MARKING'
                     AND p.activity_date<?
                   ORDER BY p.activity_date DESC LIMIT 1
                ) prev ON true
            )
            INSERT INTO app.engagement_daily_activity
              (tenant_id,engagement_daily_activity_id,institution_id,subject_kind,subject_id,
               activity_kind,activity_date,qualifies,quantity,success_count,current_streak,best_streak)
            SELECT ?,gen_random_uuid(),?,'STAFF',user_account_id,'TEACHER_MARKING',?,
                   class_count>0 AND class_count=on_time_count,class_count,on_time_count,
                   CASE WHEN class_count>0 AND class_count=on_time_count THEN previous_streak+1 ELSE 0 END,
                   greatest(previous_best,CASE WHEN class_count>0 AND class_count=on_time_count THEN previous_streak+1 ELSE 0 END)
              FROM calculated
            ON CONFLICT (tenant_id,institution_id,subject_kind,subject_id,activity_kind,activity_date) DO NOTHING
            """,tenant,institution,day,day,day,day,day,day,day,day,day,day,day,day,day,day,day,timezone,day,
                tenant,institution,day,tenant,institution,day);
    }

    private void materializeTeacherHomeworkCheck(UUID tenant,UUID institution,LocalDate day,String timezone,UUID actor) {
        jdbc.update("""
            INSERT INTO app.engagement_daily_activity
              (tenant_id,engagement_daily_activity_id,institution_id,subject_kind,subject_id,
               activity_kind,activity_date,qualifies,quantity,success_count,current_streak,best_streak)
            SELECT ?,gen_random_uuid(),?,'STAFF',sub.graded_by_user_id,'TEACHER_HOMEWORK_CHECK',?,
                   true,count(*),count(*),0,0
              FROM app.assignment_submission sub
              JOIN app.assignment a ON a.tenant_id=sub.tenant_id AND a.assignment_id=sub.assignment_id
             WHERE sub.tenant_id=? AND a.institution_id=? AND a.assignment_kind='HOMEWORK' AND sub.status='GRADED'
               AND (sub.graded_at AT TIME ZONE ?)::date=?
             GROUP BY sub.graded_by_user_id
            ON CONFLICT (tenant_id,institution_id,subject_kind,subject_id,activity_kind,activity_date) DO NOTHING
            """,tenant,institution,day,tenant,institution,timezone,day);
    }

    private void awardStreakBadges(UUID tenant,UUID institution,LocalDate day,UUID actor) {
        jdbc.update("""
            INSERT INTO app.engagement_badge_award
              (tenant_id,engagement_badge_award_id,institution_id,subject_kind,subject_id,
               badge_code,earned_on,reason,created_by)
            SELECT ?,gen_random_uuid(),?,subject_kind,subject_id,
                   activity_kind||'_'||threshold||'_DAY',?, 
                   'Reached a '||threshold||'-day '||replace(lower(activity_kind),'_',' ')||' streak',?
              FROM app.engagement_daily_activity d
              CROSS JOIN (VALUES (5),(10),(20)) t(threshold)
             WHERE d.tenant_id=? AND d.institution_id=? AND d.activity_date=?
               AND d.activity_kind IN ('ATTENDANCE','HOMEWORK_ON_TIME','LIBRARY_ON_TIME','TEACHER_MARKING')
               AND d.current_streak>=t.threshold
            ON CONFLICT (tenant_id,institution_id,subject_kind,subject_id,badge_code) DO NOTHING
            """,tenant,institution,day,actor,tenant,institution,day);
    }

    private void awardTeacherWeeklyHomeworkBadge(UUID tenant,UUID institution,LocalDate day,String timezone,UUID actor) {
        jdbc.update("""
            WITH checked AS (
              SELECT a.created_by_user_id,count(sub.submission_id)::integer AS submitted,
                     count(sub.submission_id) FILTER(WHERE sub.status='GRADED')::integer AS graded
                FROM app.assignment a
                JOIN app.assignment_submission sub ON sub.tenant_id=a.tenant_id AND sub.assignment_id=a.assignment_id
               WHERE a.tenant_id=? AND a.institution_id=? AND a.assignment_kind='HOMEWORK' AND a.status IN ('PUBLISHED','CLOSED')
                 AND (sub.submitted_at AT TIME ZONE ?)::date>=date_trunc('week',?::date)::date
                 AND (sub.submitted_at AT TIME ZONE ?)::date<=?
               GROUP BY a.created_by_user_id
              HAVING count(sub.submission_id)>0
                 AND count(sub.submission_id)=count(sub.submission_id) FILTER(WHERE sub.status='GRADED')
            )
            INSERT INTO app.engagement_badge_award
              (tenant_id,engagement_badge_award_id,institution_id,subject_kind,subject_id,
               badge_code,earned_on,reason,created_by)
            SELECT ?,gen_random_uuid(),?,'STAFF',teacher_user_id,
                   'TEACHER_HOMEWORK_ALL_CHECKED_'||to_char(?::date,'IYYY_IW'),?,
                   'All submitted homework was checked this week',?
              FROM checked
            ON CONFLICT (tenant_id,institution_id,subject_kind,subject_id,badge_code) DO NOTHING
            """,tenant,institution,timezone,day,timezone,day,day,tenant,institution,day,actor);
    }

    record InstitutionZone(UUID tenantId,UUID institutionId,String timezone) {}
}
