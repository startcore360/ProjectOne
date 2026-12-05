package com.edu360.api.engagement;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.exception.ResourceNotFoundException;
import com.edu360.api.exception.UnauthorizedException;
import com.edu360.api.guardian.GuardianLinkService;
import com.edu360.api.identity.StudentProfile;
import com.edu360.api.identity.StudentProfileRepository;
import com.edu360.api.identity.UserType;
import com.edu360.api.rbac.PermissionEvaluatorService;
import com.edu360.api.rbac.RbacPrincipal;
import com.edu360.api.rbac.RbacScope;
import com.edu360.api.rbac.RbacTarget;
import com.edu360.api.rbac.ScopeType;
import com.edu360.api.tenant.TenantContext;

@Service
public class EngagementService {
    private static final String SETTING_KEY = "engagement.enabled";
    private final JdbcTemplate jdbc;
    private final PermissionEvaluatorService permissions;
    private final StudentProfileRepository students;
    private final GuardianLinkService guardians;

    public EngagementService(JdbcTemplate jdbc, PermissionEvaluatorService permissions,
            StudentProfileRepository students, GuardianLinkService guardians) {
        this.jdbc = jdbc;
        this.permissions = permissions;
        this.students = students;
        this.guardians = guardians;
    }

    public record Badge(String code, LocalDate earnedOn, String reason) {}
    public record Streak(String current, int currentDays, int bestDays) {}
    public record WeeklyGoal(int progress, int target) {}
    public record ClassProgress(BigDecimal attendancePercent, BigDecimal targetPercent) {}
    public record StudentView(Streak attendance, Streak homework, Streak library,
            WeeklyGoal weeklyGoal, ClassProgress classProgress, List<Badge> badges) {}
    public record TeacherView(Streak marking, boolean allHomeworkCheckedThisWeek,
            int classesTakenThisWeek, int homeworkCheckedThisWeek, int homeworkSubmittedThisWeek, UUID classSectionRef,
            BigDecimal classGoalPercent, List<Badge> badges) {}
    public record ClassSummary(String institutionLabel, String classOrProgram, String sectionOrSemester,
            BigDecimal progressPercent, BigDecimal targetPercent, UUID sectionRef, UUID programRef, UUID semesterRef) {}
    public record LeadershipSummary(BigDecimal activeAttendanceStreakPercent,
            BigDecimal homeworkOnTimeRateThisWeek, long badgesEarnedThisWeek,
            long teachersOnMarkingStreak, List<ClassSummary> classes) {}
    public record FeatureSetting(boolean enabled) {}
    public record ClassGoalRequest(BigDecimal targetPercent, LocalDate month) {}

    public boolean isEnabled(UUID tenantId, UUID institutionId) {
        Boolean enabled = jdbc.query("""
            SELECT COALESCE((
                SELECT (value #>> '{}')::boolean
                  FROM app.setting_value
                 WHERE tenant_id=? AND setting_key=? AND scope_level='INSTITUTION'
                   AND institution_id=? AND status='ACTIVE' AND effective_from<=now()
                 ORDER BY version_no DESC LIMIT 1
            ),false)
            """, rs -> rs.next() && rs.getBoolean(1), tenantId, SETTING_KEY, institutionId);
        return Boolean.TRUE.equals(enabled);
    }

    @Transactional(readOnly = true)
    public FeatureSetting featureSetting(UUID tenantId, TenantPrincipal actor, UUID institutionId) {
        requireTenant(tenantId, actor);
        authorize(actor, tenantId, "STRUCTURE_MANAGE", institutionId);
        return new FeatureSetting(isEnabled(tenantId, institutionId));
    }

    @Transactional
    public FeatureSetting updateFeatureSetting(UUID tenantId, TenantPrincipal actor,
            UUID institutionId, boolean enabled) {
        requireTenant(tenantId, actor);
        authorize(actor, tenantId, "STRUCTURE_MANAGE", institutionId);
        Integer currentVersion = jdbc.query("""
            SELECT version_no FROM app.setting_value
             WHERE tenant_id=? AND setting_key=? AND scope_level='INSTITUTION'
               AND institution_id=? AND status='ACTIVE' AND effective_from<=now()
             ORDER BY version_no DESC LIMIT 1 FOR UPDATE
            """, rs -> rs.next() ? rs.getInt(1) : null, tenantId, SETTING_KEY, institutionId);
        if (currentVersion != null) {
            Boolean current = jdbc.query("""
                SELECT (value #>> '{}')::boolean FROM app.setting_value
                 WHERE tenant_id=? AND setting_key=? AND scope_level='INSTITUTION'
                   AND institution_id=? AND status='ACTIVE' AND version_no=?
                """, rs -> rs.next() && rs.getBoolean(1), tenantId, SETTING_KEY, institutionId, currentVersion);
            if (Boolean.valueOf(enabled).equals(current)) return new FeatureSetting(enabled);
            jdbc.update("""
                UPDATE app.setting_value SET status='SUPERSEDED',updated_at=now(),
                       updated_by=?,row_version=row_version+1
                 WHERE tenant_id=? AND setting_key=? AND scope_level='INSTITUTION'
                   AND institution_id=? AND status='ACTIVE' AND version_no=?
                """, actor.userAccountId(), tenantId, SETTING_KEY, institutionId, currentVersion);
        }
        int nextVersion = currentVersion == null ? 1 : currentVersion + 1;
        jdbc.update("""
            INSERT INTO app.setting_value
              (tenant_id,setting_value_id,setting_key,scope_level,institution_id,value,version_no,
               status,effective_from,change_reason,created_by,updated_by)
            VALUES (?,?,?,'INSTITUTION',?,?::jsonb,?,'ACTIVE',now(),?,?,?)
            """, tenantId, UUID.randomUUID(), SETTING_KEY, institutionId,
                Boolean.toString(enabled), nextVersion, "C19 engagement feature switch", actor.userAccountId(), actor.userAccountId());
        return new FeatureSetting(enabled);
    }

    @Transactional(readOnly = true)
    public StudentView student(UUID tenantId, TenantPrincipal actor) {
        requireTenant(tenantId, actor);
        StudentProfile profile = students.findByTenantIdAndUserAccountId(tenantId, actor.userAccountId())
                .filter(p -> "ACTIVE".equals(p.getStatus()))
                .orElseThrow(() -> new ResourceNotFoundException("Your active student profile was not found."));
        return studentForProfile(tenantId, actor, profile);
    }

    @Transactional(readOnly = true)
    public StudentView guardianChild(UUID tenantId, TenantPrincipal actor, UUID requestedStudentProfileId) {
        requireTenant(tenantId, actor);
        StudentProfile child = guardians.requireActiveGuardianChild(tenantId, actor, requestedStudentProfileId);
        return studentForProfile(tenantId, actor, child);
    }

    private StudentView studentForProfile(UUID tenantId, TenantPrincipal actor, StudentProfile profile) {
        Map<String,Object> enrollment;
        try {
            enrollment = jdbc.queryForMap("""
                SELECT e.enrollment_id,e.institution_id,e.section_id,sec.semester_id,ins.institution_type,
                       COALESCE(sc.student_login_enabled,false) AS student_login_enabled
                  FROM app.student_enrollment e
                  JOIN app.section sec ON sec.tenant_id=e.tenant_id AND sec.institution_id=e.institution_id
                   AND sec.section_id=e.section_id
                  JOIN app.institution ins ON ins.tenant_id=sec.tenant_id AND ins.institution_id=sec.institution_id
              LEFT JOIN app.school_class sc ON sc.tenant_id=sec.tenant_id AND sc.institution_id=sec.institution_id
                   AND sc.class_id=sec.class_id
                 WHERE e.tenant_id=? AND e.student_profile_id=? AND e.outcome='IN_PROGRESS'
                   AND e.ended_on IS NULL AND sec.status='ACTIVE'
                 ORDER BY e.started_on DESC LIMIT 1
                """, tenantId, profile.getStudentProfileId());
        } catch (org.springframework.dao.EmptyResultDataAccessException ex) {
            throw new ResourceNotFoundException("Your current active enrollment was not found.");
        }
        UUID enrollmentId=(UUID)enrollment.get("enrollment_id");
        UUID institutionId=(UUID)enrollment.get("institution_id");
        UUID sectionId=(UUID)enrollment.get("section_id");
        UUID semesterId=(UUID)enrollment.get("semester_id");
        String institutionType=(String)enrollment.get("institution_type");
        if (!studentLoginAllows(actor,(String)enrollment.get("institution_type"),
                (Boolean)enrollment.get("student_login_enabled"))) return null;
        if (!isEnabled(tenantId,institutionId)) return null;
        permissions.authorize(new RbacPrincipal(tenantId,actor.userAccountId()),"ATTENDANCE_VIEW_OWN",
                RbacScope.institution(institutionId),RbacTarget.NONE);

        ZoneId zone=institutionZone(tenantId,institutionId);
        LocalDate today=LocalDate.now(zone);
        LocalDate weekStart=today.with(TemporalAdjusters.previousOrSame(java.time.DayOfWeek.MONDAY));
        LocalDate monthStart=today.withDayOfMonth(1);
        int weekProgress=jdbc.queryForObject("""
            SELECT count(*) FILTER (WHERE qualifies)::integer
              FROM app.engagement_daily_activity
             WHERE tenant_id=? AND institution_id=? AND subject_kind='STUDENT'
               AND subject_id=? AND activity_kind='ATTENDANCE' AND activity_date BETWEEN ? AND ?
            """,Integer.class,tenantId,institutionId,profile.getStudentProfileId(),weekStart,today);
        int weekTarget=jdbc.queryForObject("""
            SELECT count(*)::integer
              FROM generate_series(?::date,(?::date+interval '6 days')::date,interval '1 day') AS days(day)
             WHERE EXISTS (
               SELECT 1 FROM app.timetable_slot ts
               JOIN app.subject_allocation sa ON sa.tenant_id=ts.tenant_id
                AND sa.institution_id=ts.institution_id AND sa.subject_allocation_id=ts.subject_allocation_id
                AND sa.status='ACTIVE'
               WHERE ts.tenant_id=? AND ts.institution_id=? AND ts.status='PUBLISHED'
                 AND ts.day_of_week=extract(isodow FROM days.day)
                 AND ts.valid_from<=days.day::date AND (ts.valid_to IS NULL OR ts.valid_to>=days.day::date)
                 AND (ts.section_id=? OR (ts.subject_group_id IS NOT NULL AND EXISTS (
                   SELECT 1 FROM app.subject_group_member gm
                    WHERE gm.tenant_id=ts.tenant_id AND gm.institution_id=ts.institution_id
                      AND gm.enrollment_id=? AND gm.subject_group_id=ts.subject_group_id)))
             )
               AND NOT EXISTS (SELECT 1 FROM app.academic_calendar_event h
                 WHERE h.tenant_id=? AND (h.institution_id=? OR (h.institution_id IS NULL AND h.source_level='UNIVERSITY'))
                   AND h.event_type IN ('LOCAL_HOLIDAY','UNIVERSITY_HOLIDAY')
                   AND h.start_date<=days.day::date AND h.end_date>=days.day::date)
               AND NOT EXISTS (SELECT 1 FROM app.weekly_off_rule w
                 WHERE w.day_type='OFF' AND w.tenant_id=? AND w.institution_id=? AND w.day_of_week=extract(isodow FROM days.day)
                   AND days.day::date BETWEEN w.effective_from AND COALESCE(w.effective_to,days.day::date)
                   AND (w.occurrence='ALL'
                     OR (w.occurrence='ODD' AND mod(extract(week FROM days.day)::integer,2)=1)
                     OR (w.occurrence='EVEN' AND mod(extract(week FROM days.day)::integer,2)=0)))
               AND NOT EXISTS (SELECT 1 FROM app.attendance_entry ae
                 JOIN app.attendance_session ats ON ats.tenant_id=ae.tenant_id AND ats.institution_id=ae.institution_id
                  AND ats.attendance_session_id=ae.attendance_session_id
                 WHERE ae.tenant_id=? AND ae.enrollment_id=? AND ats.attendance_date=days.day::date
                   AND ae.status='ON_APPROVED_LEAVE')
               AND NOT EXISTS (SELECT 1 FROM app.attendance_medical_exemption m
                 WHERE m.tenant_id=? AND m.institution_id=? AND m.student_profile_id=?
                   AND m.status='APPROVED' AND m.start_date<=days.day::date AND m.end_date>=days.day::date)
            """,Integer.class,weekStart,weekStart,tenantId,institutionId,sectionId,enrollmentId,
                tenantId,institutionId,tenantId,institutionId,tenantId,enrollmentId,tenantId,institutionId,profile.getStudentProfileId());
        BigDecimal classPercent=jdbc.queryForObject("""
            SELECT COALESCE(round(100.0*count(d.engagement_daily_activity_id) FILTER (WHERE d.qualifies)/NULLIF(count(d.engagement_daily_activity_id),0),2),0)
              FROM app.engagement_daily_activity d
              JOIN app.student_enrollment e ON e.tenant_id=d.tenant_id
               AND e.student_profile_id=d.subject_id AND e.institution_id=d.institution_id
              JOIN app.section sec ON sec.tenant_id=e.tenant_id AND sec.institution_id=e.institution_id
               AND sec.section_id=e.section_id
             WHERE d.tenant_id=? AND d.institution_id=? AND d.subject_kind='STUDENT'
               AND d.activity_kind='ATTENDANCE' AND d.activity_date>=? AND d.activity_date<=?
               AND e.outcome='IN_PROGRESS' AND e.ended_on IS NULL
               AND ((?='SCHOOL' AND e.section_id=?) OR (?='COLLEGE' AND sec.semester_id=?))
            """,BigDecimal.class,tenantId,institutionId,monthStart,today,institutionType,sectionId,institutionType,semesterId);
        BigDecimal target;
        if("SCHOOL".equals(institutionType)) {
            target=jdbc.query("""
                SELECT target_attendance_percent FROM app.engagement_class_goal
                 WHERE tenant_id=? AND institution_id=? AND section_id=?
                   AND goal_month=?
                """,rs -> rs.next()?rs.getBigDecimal(1):null,tenantId,institutionId,sectionId,monthStart);
        } else {
            target=jdbc.query("""
                SELECT g.target_attendance_percent FROM app.engagement_class_goal g
                  JOIN app.semester sem ON sem.tenant_id=g.tenant_id AND sem.institution_id=g.institution_id
                   AND sem.semester_id=g.semester_id
                  JOIN app.program_year py ON py.tenant_id=sem.tenant_id AND py.institution_id=sem.institution_id
                   AND py.program_year_id=sem.program_year_id AND py.program_id=g.program_id
                 WHERE g.tenant_id=? AND g.institution_id=? AND g.semester_id=?
                   AND g.goal_month=?
                """,rs -> rs.next()?rs.getBigDecimal(1):null,tenantId,institutionId,semesterId,monthStart);
        }
        return new StudentView(streak(tenantId,institutionId,"STUDENT",profile.getStudentProfileId(),"ATTENDANCE"),
                streak(tenantId,institutionId,"STUDENT",profile.getStudentProfileId(),"HOMEWORK_ON_TIME"),
                streak(tenantId,institutionId,"STUDENT",profile.getStudentProfileId(),"LIBRARY_ON_TIME"),
                new WeeklyGoal(weekProgress,weekTarget),new ClassProgress(classPercent,target),
                badges(tenantId,institutionId,"STUDENT",profile.getStudentProfileId()));
    }

    @Transactional(readOnly = true)
    public TeacherView teacher(UUID tenantId, TenantPrincipal actor) {
        requireTenant(tenantId,actor);
        UUID institutionId=jdbc.query("""
            SELECT a.institution_id FROM app.staff_assignment a
              JOIN app.staff_profile p ON p.tenant_id=a.tenant_id AND p.staff_profile_id=a.staff_profile_id
             WHERE a.tenant_id=? AND p.user_account_id=? AND a.status='ACTIVE'
               AND a.effective_from<=current_date AND (a.effective_to IS NULL OR a.effective_to>=current_date)
               AND p.employment_status='ACTIVE'
             ORDER BY a.effective_from DESC LIMIT 1
            """,rs -> rs.next()?rs.getObject(1,UUID.class):null,tenantId,actor.userAccountId());
        if(institutionId==null) throw new ResourceNotFoundException("Your active teaching assignment was not found.");
        if(!isEnabled(tenantId,institutionId)) return null;
        authorize(actor,tenantId,"ATTENDANCE_MARK",institutionId);
        ZoneId zone=institutionZone(tenantId,institutionId);
        LocalDate today=LocalDate.now(zone);
        LocalDate weekStart=today.with(TemporalAdjusters.previousOrSame(java.time.DayOfWeek.MONDAY));
        LocalDate monthStart=today.withDayOfMonth(1);
        int classesTaken=jdbc.queryForObject("""
            SELECT count(*)::integer FROM app.attendance_session
             WHERE tenant_id=? AND institution_id=? AND marked_by_user_id=?
               AND attendance_date BETWEEN ? AND ? AND held_status='HELD'
            """,Integer.class,tenantId,institutionId,actor.userAccountId(),weekStart,today);
        int homeworkChecked=jdbc.queryForObject("""
            SELECT count(*)::integer FROM app.assignment_submission sub
              JOIN app.assignment a ON a.tenant_id=sub.tenant_id AND a.assignment_id=sub.assignment_id
             WHERE sub.tenant_id=? AND a.institution_id=? AND a.assignment_kind='HOMEWORK'
               AND sub.graded_by_user_id=? AND sub.status='GRADED'
               AND (sub.graded_at AT TIME ZONE ?) >= ?::timestamp
               AND (sub.graded_at AT TIME ZONE ?) < (?::date+interval '7 days')::timestamp
            """,Integer.class,tenantId,institutionId,actor.userAccountId(),zone.getId(),weekStart,zone.getId(),weekStart);
        long submitted=jdbc.queryForObject("""
            SELECT count(*) FROM app.assignment_submission sub
              JOIN app.assignment a ON a.tenant_id=sub.tenant_id AND a.assignment_id=sub.assignment_id
             WHERE sub.tenant_id=? AND a.institution_id=? AND a.assignment_kind='HOMEWORK' AND a.created_by_user_id=?
               AND (sub.submitted_at AT TIME ZONE ?) >= ?::timestamp
               AND (sub.submitted_at AT TIME ZONE ?) < (?::date+interval '7 days')::timestamp
            """,Long.class,tenantId,institutionId,actor.userAccountId(),zone.getId(),weekStart,zone.getId(),weekStart);
        long graded=jdbc.queryForObject("""
            SELECT count(*) FROM app.assignment_submission sub
              JOIN app.assignment a ON a.tenant_id=sub.tenant_id AND a.assignment_id=sub.assignment_id
             WHERE sub.tenant_id=? AND a.institution_id=? AND a.assignment_kind='HOMEWORK' AND a.created_by_user_id=?
               AND sub.status='GRADED' AND (sub.submitted_at AT TIME ZONE ?) >= ?::timestamp
               AND (sub.submitted_at AT TIME ZONE ?) < (?::date+interval '7 days')::timestamp
            """,Long.class,tenantId,institutionId,actor.userAccountId(),zone.getId(),weekStart,zone.getId(),weekStart);
        UUID classSectionRef=jdbc.query("""
            SELECT cta.section_id FROM app.class_teacher_assignment cta
              JOIN app.staff_assignment sa ON sa.tenant_id=cta.tenant_id AND sa.staff_assignment_id=cta.staff_assignment_id
              JOIN app.staff_profile sp ON sp.tenant_id=sa.tenant_id AND sp.staff_profile_id=sa.staff_profile_id
             WHERE cta.tenant_id=? AND cta.institution_id=? AND sp.user_account_id=?
               AND cta.effective_from<=? AND (cta.effective_to IS NULL OR cta.effective_to>=?)
               AND sa.status='ACTIVE'
             ORDER BY cta.effective_from DESC LIMIT 1
            """,rs->rs.next()?rs.getObject(1,UUID.class):null,tenantId,institutionId,actor.userAccountId(),today,today);
        BigDecimal classGoal=classSectionRef==null?null:jdbc.query("""
            SELECT target_attendance_percent FROM app.engagement_class_goal
             WHERE tenant_id=? AND institution_id=? AND section_id=?
               AND goal_month=?
            """,rs->rs.next()?rs.getBigDecimal(1):null,tenantId,institutionId,classSectionRef,monthStart);
        return new TeacherView(streak(tenantId,institutionId,"STAFF",actor.userAccountId(),"TEACHER_MARKING"),
                submitted>0 && graded>=submitted,classesTaken,homeworkChecked,Math.toIntExact(submitted),classSectionRef,classGoal,
                badges(tenantId,institutionId,"STAFF",actor.userAccountId()));
    }

    @Transactional(readOnly = true)
    public LeadershipSummary overview(UUID tenantId,TenantPrincipal actor) {
        requireTenant(tenantId,actor);
        String scope=TenantContext.currentInstitutionScope();
        List<UUID> institutionIds=new ArrayList<>();
        if("ALL".equals(scope)) {
            institutionIds=jdbc.query("SELECT institution_id FROM app.institution WHERE tenant_id=? AND status='ACTIVE' ORDER BY institution_name",
                    (rs,n)->rs.getObject(1,UUID.class),tenantId);
        } else if("LIST".equals(scope)) {
            institutionIds.addAll(TenantContext.currentInstitutionIds());
        } else {
            throw new UnauthorizedException("Choose an active institution scope before viewing engagement.");
        }
        if(institutionIds.isEmpty()) throw new UnauthorizedException("No institution is available in your active scope.");
        List<UUID> enabledInstitutions=new ArrayList<>();
        for(UUID institutionId:institutionIds) {
            authorize(actor,tenantId,"ATTENDANCE_VIEW",institutionId);
            authorize(actor,tenantId,"REPORTS_VIEW",institutionId);
            authorize(actor,tenantId,"STAFF_RECORD_VIEW",institutionId);
            if(isEnabled(tenantId,institutionId)) enabledInstitutions.add(institutionId);
        }
        if(enabledInstitutions.isEmpty()) return null;
        String idCsv=String.join(",",enabledInstitutions.stream().map(UUID::toString).toList());
        BigDecimal streakPercent=jdbc.query("""
            WITH enrolled AS (
              SELECT DISTINCT e.student_profile_id,e.institution_id
                FROM app.student_enrollment e
               WHERE e.tenant_id=? AND e.institution_id=ANY(string_to_array(?,',')::uuid[])
                 AND e.outcome='IN_PROGRESS' AND e.ended_on IS NULL
            ), latest AS (
              SELECT DISTINCT ON (d.tenant_id,d.institution_id,d.subject_id)
                     d.institution_id,d.subject_id,d.current_streak
                FROM app.engagement_daily_activity d
               WHERE d.tenant_id=? AND d.subject_kind='STUDENT' AND d.activity_kind='ATTENDANCE'
                 AND d.institution_id=ANY(string_to_array(?,',')::uuid[])
               ORDER BY d.tenant_id,d.institution_id,d.subject_id,d.activity_date DESC
            )
            SELECT COALESCE(round(100.0*count(*) FILTER(WHERE COALESCE(l.current_streak,0)>0)/NULLIF(count(*),0),2),0)
              FROM enrolled e LEFT JOIN latest l ON l.institution_id=e.institution_id AND l.subject_id=e.student_profile_id
            """,rs->rs.next()?rs.getBigDecimal(1):BigDecimal.ZERO,tenantId,idCsv,tenantId,idCsv);
        BigDecimal homeworkRate=jdbc.query("""
            SELECT COALESCE(round(100.0*sum(d.success_count)/NULLIF(sum(d.quantity),0),2),0)
              FROM app.engagement_daily_activity d
              JOIN LATERAL (SELECT l.timezone FROM app.institution_attendance_location l
                 WHERE l.tenant_id=d.tenant_id AND l.institution_id=d.institution_id
                 ORDER BY l.timezone LIMIT 1) tz ON true
             WHERE d.tenant_id=? AND d.institution_id=ANY(string_to_array(?,',')::uuid[])
               AND d.subject_kind='STUDENT' AND d.activity_kind='HOMEWORK_ON_TIME'
               AND d.activity_date>=date_trunc('week',now() AT TIME ZONE tz.timezone)::date
               AND d.activity_date<=(now() AT TIME ZONE tz.timezone)::date
            """,rs->rs.next()?rs.getBigDecimal(1):BigDecimal.ZERO,tenantId,idCsv);
        long badges=jdbc.queryForObject("""
            SELECT count(*) FROM app.engagement_badge_award b
              JOIN LATERAL (SELECT l.timezone FROM app.institution_attendance_location l
                 WHERE l.tenant_id=b.tenant_id AND l.institution_id=b.institution_id
                 ORDER BY l.timezone LIMIT 1) tz ON true
             WHERE b.tenant_id=? AND b.institution_id=ANY(string_to_array(?,',')::uuid[])
               AND b.earned_on>=date_trunc('week',now() AT TIME ZONE tz.timezone)::date
               AND b.earned_on<=(now() AT TIME ZONE tz.timezone)::date
            """,Long.class,tenantId,idCsv);
        long teachers=jdbc.queryForObject("""
            SELECT count(*) FROM (
              SELECT DISTINCT ON (institution_id,subject_id) institution_id,subject_id,current_streak
                FROM app.engagement_daily_activity
               WHERE tenant_id=? AND institution_id=ANY(string_to_array(?,',')::uuid[])
                 AND subject_kind='STAFF' AND activity_kind='TEACHER_MARKING'
               ORDER BY institution_id,subject_id,activity_date DESC
            ) latest WHERE current_streak>0
            """,Long.class,tenantId,idCsv);
        List<ClassSummary> classes=jdbc.query("""
            SELECT ins.institution_name AS institution_label,
                   CASE WHEN ins.institution_type='SCHOOL' THEN sc.class_name ELSE pr.program_name END AS class_or_program,
                   CASE WHEN ins.institution_type='SCHOOL' THEN sec.section_name ELSE sem.label END AS section_or_semester,
                   CASE WHEN ins.institution_type='SCHOOL' THEN sec.section_id END AS section_ref,
                   CASE WHEN ins.institution_type='COLLEGE' THEN pr.program_id END AS program_ref,
                   CASE WHEN ins.institution_type='COLLEGE' THEN sem.semester_id END AS semester_ref,
                   COALESCE(round(100.0*count(*) FILTER(WHERE d.qualifies)/NULLIF(count(d.engagement_daily_activity_id),0),2),0) AS progress_percent,
                   goal.target_attendance_percent AS target_percent
              FROM app.section sec
              JOIN app.institution ins ON ins.tenant_id=sec.tenant_id AND ins.institution_id=sec.institution_id
              JOIN LATERAL (SELECT l.timezone FROM app.institution_attendance_location l
                 WHERE l.tenant_id=sec.tenant_id AND l.institution_id=sec.institution_id
                 ORDER BY l.timezone LIMIT 1) tz ON true
              LEFT JOIN app.school_class sc ON sc.tenant_id=sec.tenant_id AND sc.institution_id=sec.institution_id AND sc.class_id=sec.class_id
              LEFT JOIN app.semester sem ON sem.tenant_id=sec.tenant_id AND sem.institution_id=sec.institution_id AND sem.semester_id=sec.semester_id
              LEFT JOIN app.program_year py ON py.tenant_id=sem.tenant_id AND py.institution_id=sem.institution_id AND py.program_year_id=sem.program_year_id
              LEFT JOIN app.program pr ON pr.tenant_id=py.tenant_id AND pr.institution_id=py.institution_id AND pr.program_id=py.program_id
              LEFT JOIN app.engagement_class_goal goal ON goal.tenant_id=sec.tenant_id AND goal.institution_id=sec.institution_id
               AND goal.goal_month=date_trunc('month',now() AT TIME ZONE tz.timezone)::date
               AND ((ins.institution_type='SCHOOL' AND goal.section_id=sec.section_id)
                 OR (ins.institution_type='COLLEGE' AND goal.program_id=pr.program_id AND goal.semester_id=sem.semester_id))
              LEFT JOIN app.student_enrollment e ON e.tenant_id=sec.tenant_id AND e.institution_id=sec.institution_id
               AND e.section_id=sec.section_id AND e.outcome='IN_PROGRESS' AND e.ended_on IS NULL
              LEFT JOIN app.engagement_daily_activity d ON d.tenant_id=e.tenant_id AND d.institution_id=e.institution_id
               AND d.subject_kind='STUDENT' AND d.subject_id=e.student_profile_id AND d.activity_kind='ATTENDANCE'
               AND d.activity_date>=date_trunc('month',now() AT TIME ZONE tz.timezone)::date
               AND d.activity_date<=(now() AT TIME ZONE tz.timezone)::date
             WHERE sec.tenant_id=? AND sec.institution_id=ANY(string_to_array(?,',')::uuid[]) AND sec.status='ACTIVE'
             GROUP BY ins.institution_name,ins.institution_type,
               CASE WHEN ins.institution_type='SCHOOL' THEN sc.class_name ELSE pr.program_name END,
               CASE WHEN ins.institution_type='SCHOOL' THEN sec.section_name ELSE sem.label END,
               CASE WHEN ins.institution_type='SCHOOL' THEN sec.section_id END,
               CASE WHEN ins.institution_type='COLLEGE' THEN pr.program_id END,
               CASE WHEN ins.institution_type='COLLEGE' THEN sem.semester_id END,goal.target_attendance_percent
             ORDER BY class_or_program,section_or_semester,institution_label
            """,(rs,n)->new ClassSummary(rs.getString(1),rs.getString(2),rs.getString(3),rs.getBigDecimal(7),
                rs.getBigDecimal(8),rs.getObject(4,UUID.class),rs.getObject(5,UUID.class),rs.getObject(6,UUID.class)),tenantId,idCsv);
        return new LeadershipSummary(streakPercent,homeworkRate,badges,teachers,classes);
    }

    @Transactional
    public void saveClassGoal(UUID tenantId,TenantPrincipal actor,UUID sectionId,ClassGoalRequest request) {
        requireTenant(tenantId,actor);
        if(request==null || request.targetPercent()==null || request.targetPercent().compareTo(BigDecimal.ZERO)<0
                || request.targetPercent().compareTo(new BigDecimal("100"))>0 || request.month()==null
                || request.month().getDayOfMonth()!=1) {
            throw new IllegalArgumentException("Choose a monthly attendance target from 0 to 100 percent.");
        }
        Map<String,Object> section=jdbc.queryForMap("""
            SELECT sec.institution_id,ins.institution_type FROM app.section sec
              JOIN app.institution ins ON ins.tenant_id=sec.tenant_id AND ins.institution_id=sec.institution_id
             WHERE sec.tenant_id=? AND sec.section_id=? AND sec.status='ACTIVE'
            """,tenantId,sectionId);
        UUID institutionId=(UUID)section.get("institution_id");
        LocalDate today=LocalDate.now(institutionZone(tenantId,institutionId));
        if(!"SCHOOL".equals(section.get("institution_type")))
            throw new IllegalArgumentException("College goals are set by Program and Semester.");
        RbacPrincipal principal=new RbacPrincipal(tenantId,actor.userAccountId());
        boolean admin=permissions.can(principal,"STRUCTURE_MANAGE",scopeFor(institutionId),RbacTarget.NONE).allowed();
        boolean assignedClassTeacher=jdbc.query("""
            SELECT EXISTS (
              SELECT 1 FROM app.class_teacher_assignment cta
              JOIN app.staff_assignment sa ON sa.tenant_id=cta.tenant_id AND sa.staff_assignment_id=cta.staff_assignment_id
              JOIN app.staff_profile sp ON sp.tenant_id=sa.tenant_id AND sp.staff_profile_id=sa.staff_profile_id
             WHERE cta.tenant_id=? AND cta.institution_id=? AND cta.section_id=? AND sp.user_account_id=?
               AND cta.effective_from<=? AND (cta.effective_to IS NULL OR cta.effective_to>=?)
               AND sa.status='ACTIVE'
            )
            """,rs->rs.next()&&rs.getBoolean(1),tenantId,institutionId,sectionId,actor.userAccountId(),today,today);
        boolean classTeacher=assignedClassTeacher
                && permissions.can(principal,"ATTENDANCE_MARK",scopeFor(institutionId),RbacTarget.NONE).allowed();
        if(!admin && !classTeacher) throw new UnauthorizedException("Only the institution Admin or assigned Class Teacher can set this shared class goal.");
        jdbc.update("""
            INSERT INTO app.engagement_class_goal
              (tenant_id,engagement_class_goal_id,institution_id,section_id,program_id,semester_id,
               goal_month,target_attendance_percent,created_by,updated_by)
            VALUES (?,?,?,?,NULL,NULL,?,?,?,?)
            ON CONFLICT (tenant_id,institution_id,section_id,goal_month) WHERE section_id IS NOT NULL
            DO UPDATE SET target_attendance_percent=EXCLUDED.target_attendance_percent,
                          updated_at=now(),updated_by=EXCLUDED.updated_by,
                          row_version=app.engagement_class_goal.row_version+1
            """,tenantId,UUID.randomUUID(),institutionId,sectionId,request.month(),request.targetPercent(),
                actor.userAccountId(),actor.userAccountId());
    }

    @Transactional
    public void saveProgramSemesterGoal(UUID tenantId,TenantPrincipal actor,UUID programId,UUID semesterId,ClassGoalRequest request) {
        requireTenant(tenantId,actor);
        validateGoalRequest(request);
        Map<String,Object> scope=jdbc.queryForMap("""
            SELECT p.institution_id,ins.institution_type
              FROM app.program p
              JOIN app.program_year py ON py.tenant_id=p.tenant_id AND py.institution_id=p.institution_id AND py.program_id=p.program_id
              JOIN app.semester sem ON sem.tenant_id=py.tenant_id AND sem.institution_id=py.institution_id
               AND sem.program_year_id=py.program_year_id AND sem.semester_id=?
              JOIN app.institution ins ON ins.tenant_id=p.tenant_id AND ins.institution_id=p.institution_id
             WHERE p.tenant_id=? AND p.program_id=?
            """,semesterId,tenantId,programId);
        UUID institutionId=(UUID)scope.get("institution_id");
        if(!"COLLEGE".equals(scope.get("institution_type")))
            throw new IllegalArgumentException("Program and Semester goals are only available for colleges.");
        authorize(actor,tenantId,"STRUCTURE_MANAGE",institutionId);
        jdbc.update("""
            INSERT INTO app.engagement_class_goal
              (tenant_id,engagement_class_goal_id,institution_id,section_id,program_id,semester_id,
               goal_month,target_attendance_percent,created_by,updated_by)
            VALUES (?,?,?,NULL,?,?,?,?,?,?)
            ON CONFLICT (tenant_id,institution_id,program_id,semester_id,goal_month) WHERE program_id IS NOT NULL
            DO UPDATE SET target_attendance_percent=EXCLUDED.target_attendance_percent,
                          updated_at=now(),updated_by=EXCLUDED.updated_by,
                          row_version=app.engagement_class_goal.row_version+1
            """,tenantId,UUID.randomUUID(),institutionId,programId,semesterId,request.month(),request.targetPercent(),
                actor.userAccountId(),actor.userAccountId());
    }

    private static void validateGoalRequest(ClassGoalRequest request) {
        if(request==null || request.targetPercent()==null || request.targetPercent().compareTo(BigDecimal.ZERO)<0
                || request.targetPercent().compareTo(new BigDecimal("100"))>0 || request.month()==null
                || request.month().getDayOfMonth()!=1) {
            throw new IllegalArgumentException("Choose a monthly attendance target from 0 to 100 percent.");
        }
    }

    static boolean studentLoginAllows(TenantPrincipal actor,String institutionType,Boolean enabled) {
        return actor.userType()!=UserType.STUDENT || !"SCHOOL".equals(institutionType) || Boolean.TRUE.equals(enabled);
    }

    private Streak streak(UUID tenantId,UUID institutionId,String subjectKind,UUID subjectId,String activityKind) {
        return jdbc.query("""
            SELECT current_streak,best_streak FROM app.engagement_daily_activity
             WHERE tenant_id=? AND institution_id=? AND subject_kind=? AND subject_id=? AND activity_kind=?
             ORDER BY activity_date DESC LIMIT 1
            """,rs->rs.next()?new Streak(activityKind,rs.getInt(1),rs.getInt(2)):new Streak(activityKind,0,0),
                tenantId,institutionId,subjectKind,subjectId,activityKind);
    }

    private List<Badge> badges(UUID tenantId,UUID institutionId,String subjectKind,UUID subjectId) {
        return jdbc.query("""
            SELECT badge_code,earned_on,reason FROM app.engagement_badge_award
             WHERE tenant_id=? AND institution_id=? AND subject_kind=? AND subject_id=?
             ORDER BY earned_on DESC,badge_code LIMIT 12
            """,(rs,n)->new Badge(rs.getString(1),rs.getObject(2,LocalDate.class),rs.getString(3)),
                tenantId,institutionId,subjectKind,subjectId);
    }

    private void authorize(TenantPrincipal actor,UUID tenantId,String action,UUID institutionId) {
        permissions.authorize(new RbacPrincipal(tenantId,actor.userAccountId()),action,
                scopeFor(institutionId),RbacTarget.NONE);
    }

    private static RbacScope scopeFor(UUID institutionId) {
        return TenantContext.currentActiveScopeType()==ScopeType.TENANT
                ? RbacScope.tenant() : RbacScope.institution(institutionId);
    }

    private ZoneId institutionZone(UUID tenantId,UUID institutionId) {
        String timezone=jdbc.query("""
            SELECT timezone FROM app.institution_attendance_location
             WHERE tenant_id=? AND institution_id=? ORDER BY timezone LIMIT 1
            """,rs->rs.next()?rs.getString(1):null,tenantId,institutionId);
        if(timezone==null || timezone.isBlank())
            throw new IllegalStateException("Institution timezone is not configured.");
        return ZoneId.of(timezone);
    }

    private static void requireTenant(UUID tenantId,TenantPrincipal actor) {
        if(actor==null || !tenantId.equals(actor.tenantId()))
            throw new UnauthorizedException("A signed-in account for this institution is required.");
    }
}
