package com.edu360.api.academic;

import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.exception.BusinessRuleViolationException;
import com.edu360.api.exception.UnauthorizedException;
import com.edu360.api.exception.ResourceNotFoundException;
import com.edu360.api.rbac.PermissionEvaluatorService;
import com.edu360.api.rbac.RbacPrincipal;
import com.edu360.api.rbac.RbacScope;
import com.edu360.api.rbac.RbacTarget;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.time.Instant;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ExaminationService {
    private final JdbcTemplate jdbc;
    private final PermissionEvaluatorService permissions;

    public ExaminationService(JdbcTemplate jdbc, PermissionEvaluatorService permissions) {
        this.jdbc = jdbc;
        this.permissions = permissions;
    }

    @Transactional
    public Map<String, Object> createCycle(UUID tenantId, TenantPrincipal actor, ExamCycleRequest request) {
        authorize(tenantId, actor, "EXAM_SCHEDULE_INTERNAL", request.institutionId());
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO app.exam_cycle
                (tenant_id, exam_cycle_id, institution_id, academic_session_id, semester_id,
                 cycle_name, cycle_type, start_date, end_date, status, created_by, updated_by)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, 'DRAFT', ?, ?)
                """, tenantId, id, request.institutionId(), request.academicSessionId(), request.semesterId(),
                request.name(), request.cycleType(), request.startDate(), request.endDate(),
                actor.userAccountId(), actor.userAccountId());
        return jdbc.queryForMap("SELECT * FROM app.exam_cycle WHERE tenant_id = ? AND exam_cycle_id = ?", tenantId, id);
    }

    @Transactional
    public Map<String, Object> schedule(UUID tenantId, TenantPrincipal actor, ExamScheduleRequest request) {
        UUID institutionId = jdbc.query("""
                SELECT institution_id FROM app.exam_cycle WHERE tenant_id = ? AND exam_cycle_id = ? AND status IN ('DRAFT','SCHEDULED')
                """, rs -> rs.next() ? rs.getObject(1, UUID.class) : null, tenantId, request.examCycleId());
        if (institutionId == null) throw new ResourceNotFoundException("Exam cycle not found or no longer editable.");
        authorize(tenantId, actor, "EXAM_SCHEDULE_INTERNAL", institutionId);
        // CI-019: two papers for the same class must not clash in time on the same day. (Two time ranges
        // overlap when each starts before the other ends.) College/semester papers carry no class_id, so
        // this guard applies only to school classes and never blocks a semester exam by mistake.
        Integer clash = jdbc.queryForObject("""
                SELECT count(*)
                  FROM app.exam_schedule es
                  JOIN app.course_offering co ON co.tenant_id = es.tenant_id AND co.course_offering_id = es.course_offering_id
                  JOIN app.course_offering target ON target.tenant_id = es.tenant_id AND target.course_offering_id = ?
                 WHERE es.tenant_id = ? AND es.exam_date = ?
                   AND co.class_id IS NOT NULL AND co.class_id = target.class_id
                   AND es.start_time < ? AND es.end_time > ?
                """, Integer.class, request.courseOfferingId(), tenantId, request.examDate(),
                request.endTime(), request.startTime());
        if (clash != null && clash > 0) {
            throw new BusinessRuleViolationException("EXAM_SCHEDULE_OVERLAP",
                    "This class already has an exam at an overlapping time on that day. Choose a different time or day.");
        }
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO app.exam_schedule
                (tenant_id, exam_schedule_id, exam_cycle_id, course_offering_id, exam_date,
                 start_time, end_time, max_marks, pass_marks, room_id, created_by, updated_by)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, tenantId, id, request.examCycleId(), request.courseOfferingId(), request.examDate(),
                request.startTime(), request.endTime(), request.maxMarks(), request.passMarks(),
                request.roomId(), actor.userAccountId(), actor.userAccountId());
        return jdbc.queryForMap("SELECT * FROM app.exam_schedule WHERE tenant_id = ? AND exam_schedule_id = ?", tenantId, id);
    }

    private com.edu360.api.approval.StandaloneSchoolApprovals standaloneApprovals;

    /** Standalone-school approval chain (decision TPA-16). Optional so existing construction is unchanged. */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setStandaloneSchoolApprovals(com.edu360.api.approval.StandaloneSchoolApprovals approvals) {
        this.standaloneApprovals = approvals;
    }

    /**
     * A standalone school sends a draft exam timetable for approval: the Vice Principal, or the Principal when
     * there is no Vice Principal (Management when the Principal asks). The cycle is locked while it waits and
     * becomes SCHEDULED only when approved; a rejection returns it to DRAFT with the reason sent to the requester.
     */
    @Transactional
    public Map<String, Object> submitForApproval(UUID tenantId, TenantPrincipal actor, UUID cycleId) {
        Map<String, Object> cycle = jdbc.query("""
                SELECT institution_id, status, cycle_name FROM app.exam_cycle WHERE tenant_id = ? AND exam_cycle_id = ?
                """, rs -> rs.next() ? Map.<String, Object>of("institutionId", rs.getObject(1, UUID.class),
                        "status", rs.getString(2), "name", rs.getString(3)) : null, tenantId, cycleId);
        if (cycle == null) throw new ResourceNotFoundException("Exam cycle not found.");
        UUID institutionId = (UUID) cycle.get("institutionId");
        authorize(tenantId, actor, "EXAM_SCHEDULE_INTERNAL", institutionId);
        if (standaloneApprovals == null || !standaloneApprovals.isStandaloneSchool(tenantId)) {
            throw new BusinessRuleViolationException("EXAM_APPROVAL_NOT_REQUIRED",
                    "This institution does not send exam timetables for approval.");
        }
        if (!"DRAFT".equals(cycle.get("status"))) {
            throw new BusinessRuleViolationException("EXAM_CYCLE_NOT_DRAFT",
                    "Only a draft exam timetable can be sent for approval. Refresh to see its current status.");
        }
        Integer papers = jdbc.queryForObject(
                "SELECT count(*) FROM app.exam_schedule WHERE tenant_id = ? AND exam_cycle_id = ?",
                Integer.class, tenantId, cycleId);
        if (papers == null || papers == 0) {
            throw new BusinessRuleViolationException("EXAM_TIMETABLE_EMPTY",
                    "Add at least one exam paper before sending the timetable for approval.");
        }
        String role = com.edu360.api.tenant.TenantContext.currentActiveRoleCode();
        if (role == null || role.isBlank()) {
            throw new BusinessRuleViolationException("ACTIVE_ROLE_REQUIRED",
                    "Select your active role before sending the timetable for approval.");
        }
        java.util.List<String> roles = standaloneApprovals.stepRoles(tenantId, institutionId,
                com.edu360.api.approval.StandaloneSchoolApprovalChain.Kind.RECORDS, role);
        UUID approvalId = UUID.randomUUID();
        java.time.OffsetDateTime now = com.edu360.api.time.SqlTime.nowUtc();
        jdbc.update("""
                INSERT INTO app.approval_request
                  (tenant_id,approval_request_id,institution_id,process_code,subject_type,subject_id,
                   requested_by_user_id,requester_active_role,status,current_step_no,created_at,created_by,
                   updated_at,updated_by,row_version)
                VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,1)
                """, tenantId, approvalId, institutionId, "EXAM_TIMETABLE", "EXAM_CYCLE", cycleId,
                actor.userAccountId(), role, "PENDING", 1, now, actor.userAccountId(), now, actor.userAccountId());
        jdbc.update("""
                UPDATE app.exam_cycle SET status='PENDING_APPROVAL', approval_request_id=?, updated_by=?
                 WHERE tenant_id=? AND exam_cycle_id=? AND status='DRAFT'
                """, approvalId, actor.userAccountId(), tenantId, cycleId);
        standaloneApprovals.insertSteps(tenantId, approvalId, roles, actor.userAccountId(), now);
        return Map.of("examCycleId", cycleId, "status", "PENDING_APPROVAL", "approvalRequestId", approvalId,
                "message", "The exam timetable was sent for approval to "
                        + com.edu360.api.approval.StandaloneSchoolApprovals.chainWords(roles)
                        + ". It is locked until they decide.");
    }

    @Transactional
    public void assignInvigilator(UUID tenantId, TenantPrincipal actor, UUID scheduleId, UUID staffUserId) {
        UUID institutionId = institutionForSchedule(tenantId, scheduleId);
        authorize(tenantId, actor, "EXAM_SCHEDULE_INTERNAL", institutionId);
        UUID invigilatorAccount = resolveInvigilatorAccount(tenantId, institutionId, staffUserId);
        Integer already = jdbc.queryForObject(
                "SELECT count(*) FROM app.exam_invigilator WHERE tenant_id=? AND exam_schedule_id=? AND staff_user_id=?",
                Integer.class, tenantId, scheduleId, invigilatorAccount);
        if (already != null && already > 0) {
            throw new BusinessRuleViolationException("INVIGILATOR_ALREADY_ASSIGNED",
                    "This teacher is already an invigilator for this paper.");
        }
        jdbc.update("""
                INSERT INTO app.exam_invigilator
                (tenant_id, exam_invigilator_id, exam_schedule_id, staff_user_id, assigned_by)
                VALUES (?, ?, ?, ?, ?)
                """, tenantId, UUID.randomUUID(), scheduleId, invigilatorAccount, actor.userAccountId());
    }

    /**
     * The teacher list returns staff PROFILE ids, but exam_invigilator.staff_user_id points at the sign-in account.
     * Accept either id and resolve the account here, so a profile id no longer fails the foreign key (shown to the
     * user as "We couldn't find that record"). The teacher must work at the exam's institution and have an account.
     */
    private UUID resolveInvigilatorAccount(UUID tenantId, UUID institutionId, UUID staffId) {
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT sp.user_account_id, sp.full_name
                  FROM app.staff_profile sp
                 WHERE sp.tenant_id = ? AND (sp.staff_profile_id = ? OR sp.user_account_id = ?)
                   AND EXISTS (SELECT 1 FROM app.staff_assignment sa
                                WHERE sa.tenant_id = sp.tenant_id AND sa.staff_profile_id = sp.staff_profile_id
                                  AND sa.institution_id = ? AND sa.status = 'ACTIVE')
                """, tenantId, staffId, staffId, institutionId);
        if (rows.isEmpty()) {
            throw new BusinessRuleViolationException("INVIGILATOR_NOT_IN_INSTITUTION",
                    "Choose a teacher who works at this school.");
        }
        Object account = rows.get(0).get("user_account_id");
        if (account == null) {
            throw new BusinessRuleViolationException("INVIGILATOR_HAS_NO_ACCOUNT",
                    rows.get(0).get("full_name") + " has no sign-in account yet. Create their account first, then assign them.");
        }
        return (UUID) account;
    }

    @Transactional(readOnly = true)
    public List<Map<String,Object>> cycles(UUID tenantId,TenantPrincipal actor,UUID institutionId) {
        authorizeAny(tenantId,actor,institutionId,"EXAM_SCHEDULE_INTERNAL","HALL_TICKET_GENERATE","HALL_TICKET_OVERRIDE","EXAM_VIEW","MARKS_ENTER");
        List<Map<String,Object>> rows = jdbc.queryForList("""
                SELECT exam_cycle_id,cycle_name,cycle_type,start_date,end_date,status,academic_session_id,semester_id
                  FROM app.exam_cycle
                 WHERE tenant_id=? AND institution_id=?
                 ORDER BY start_date DESC,cycle_name
                """,tenantId,institutionId);
        boolean approvalRequired = standaloneApprovals != null && standaloneApprovals.isStandaloneSchool(tenantId);
        if (approvalRequired) {
            rows = rows.stream().map(r -> { Map<String,Object> m = new java.util.HashMap<>(r); m.put("approval_required", true); return m; })
                    .collect(java.util.stream.Collectors.toList());
        }
        return rows;
    }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> schedules(UUID tenantId, TenantPrincipal actor, UUID cycleId) {
        UUID institutionId = jdbc.query("""
                SELECT institution_id FROM app.exam_cycle WHERE tenant_id = ? AND exam_cycle_id = ?
                """, rs -> rs.next() ? rs.getObject(1, UUID.class) : null, tenantId, cycleId);
        if (institutionId == null) throw new ResourceNotFoundException("Exam cycle not found.");
        authorizeAny(tenantId, actor, institutionId, "EXAM_SCHEDULE_INTERNAL", "EXAM_VIEW", "MARKS_ENTER");
        // RT-02d: can_enter_marks mirrors assertCanEnterMarksForOffering (MARKS_ENTER, and an exam controller
        // or a teacher allocated to the paper's subject), so the marks page can grey out papers the caller
        // would be refused on. A display hint only: enterMarks still checks on every save.
        RbacPrincipal principal = new RbacPrincipal(tenantId, actor.userAccountId());
        boolean marksEnter = permissions.can(principal, "MARKS_ENTER", RbacScope.institution(institutionId), RbacTarget.NONE).allowed();
        boolean examController = permissions.can(principal, "EXAM_SCHEDULE_INTERNAL", RbacScope.institution(institutionId), RbacTarget.NONE).allowed();
        return jdbc.queryForList("""
                SELECT es.*, ec.cycle_name, ec.cycle_type, sub.subject_name AS subject_name, sc.class_name AS class_name,
                       (?::boolean AND (?::boolean OR EXISTS (
                            SELECT 1 FROM app.subject_allocation sa
                              JOIN app.staff_assignment st ON st.tenant_id = sa.tenant_id AND st.staff_assignment_id = sa.staff_assignment_id
                              JOIN app.staff_profile sp ON sp.tenant_id = st.tenant_id AND sp.staff_profile_id = st.staff_profile_id
                             WHERE sa.tenant_id = es.tenant_id AND sa.course_offering_id = es.course_offering_id
                               AND sa.status = 'ACTIVE' AND sp.user_account_id = ?))) AS can_enter_marks
                  FROM app.exam_schedule es JOIN app.exam_cycle ec
                    ON ec.tenant_id = es.tenant_id AND ec.exam_cycle_id = es.exam_cycle_id
                  LEFT JOIN app.course_offering co ON co.tenant_id = es.tenant_id AND co.course_offering_id = es.course_offering_id
                  LEFT JOIN app.subject sub ON sub.tenant_id = co.tenant_id AND sub.subject_id = co.subject_id
                  LEFT JOIN app.school_class sc ON sc.tenant_id = co.tenant_id AND sc.class_id = co.class_id
                 WHERE es.tenant_id = ? AND es.exam_cycle_id = ?
                 ORDER BY es.exam_date, es.start_time
                """, marksEnter, examController, actor.userAccountId(), tenantId, cycleId);
    }

    @Transactional
    public Map<String, Object> enterMarks(UUID tenantId, TenantPrincipal actor, MarksEntryRequest request) {
        Map<String, Object> offering = jdbc.queryForMap("""
                SELECT co.institution_id, co.course_offering_id, co.class_id, co.semester_id, co.academic_session_id
                  FROM app.exam_schedule es
                  JOIN app.course_offering co ON co.tenant_id = es.tenant_id AND co.course_offering_id = es.course_offering_id
                 WHERE es.tenant_id = ? AND es.exam_schedule_id = ?
                """, tenantId, request.examScheduleId());
        UUID institutionId = (UUID) offering.get("institution_id");
        assertCanEnterMarksForOffering(tenantId, actor, institutionId, (UUID) offering.get("course_offering_id"));
        // BLK-05: the student must belong to this paper's class (school) or semester (college).
        Integer enrolled = jdbc.queryForObject("""
                SELECT count(*) FROM app.student_enrollment e
                  JOIN app.section s ON s.tenant_id = e.tenant_id AND s.institution_id = e.institution_id AND s.section_id = e.section_id
                 WHERE e.tenant_id = ? AND e.institution_id = ? AND e.student_profile_id = ?
                   AND e.academic_session_id = ? AND e.outcome = 'IN_PROGRESS' AND e.ended_on IS NULL
                   AND ( (?::uuid IS NOT NULL AND s.class_id = ?::uuid) OR (?::uuid IS NOT NULL AND s.semester_id = ?::uuid) )
                """, Integer.class, tenantId, institutionId, request.studentProfileId(),
                offering.get("academic_session_id"), offering.get("class_id"), offering.get("class_id"),
                offering.get("semester_id"), offering.get("semester_id"));
        if (enrolled == null || enrolled == 0) {
            throw new BusinessRuleViolationException("MARKS_STUDENT_NOT_IN_CLASS",
                    "This student is not in the class for this paper, so marks cannot be entered.");
        }
        // School marks chain (migration 156): once a section's paper is sent for approval or approved, its marks
        // are frozen; a sent-back paper (REJECTED) opens them again for correction.
        Integer frozen = jdbc.queryForObject("""
                SELECT count(*) FROM app.exam_paper_submission ps
                  JOIN app.student_enrollment e ON e.tenant_id = ps.tenant_id AND e.section_id = ps.section_id
                 WHERE ps.tenant_id = ? AND ps.exam_schedule_id = ? AND e.student_profile_id = ?
                   AND e.academic_session_id = ? AND ps.status IN ('SUBMITTED','APPROVED')
                """, Integer.class, tenantId, request.examScheduleId(), request.studentProfileId(),
                offering.get("academic_session_id"));
        if (frozen != null && frozen > 0) {
            throw new BusinessRuleViolationException("MARKS_SENT_FOR_APPROVAL",
                    "This paper has been sent for approval for this student's section, so its marks cannot be changed now. "
                            + "If the approver sends it back, you can correct it.");
        }
        if (request.isAbsent() && request.marksObtained() != null) {
            throw new BusinessRuleViolationException("ABSENT_MARKS_CONFLICT", "An absent student cannot also have a marks value.");
        }
        if (!request.isAbsent() && request.marksObtained() == null) {
            throw new BusinessRuleViolationException("MARKS_REQUIRED", "Marks are required unless the student is absent.");
        }
        BigDecimal max = jdbc.queryForObject("SELECT max_marks FROM app.exam_schedule WHERE tenant_id = ? AND exam_schedule_id = ?",
                BigDecimal.class, tenantId, request.examScheduleId());
        if (request.marksObtained() != null && (request.marksObtained().signum() < 0 || request.marksObtained().compareTo(max) > 0)) {
            throw new BusinessRuleViolationException("INVALID_MARKS", "Marks must be within the exam's maximum marks.");
        }
        String existingStatus = jdbc.query("""
                SELECT status FROM app.exam_mark
                 WHERE tenant_id = ? AND exam_schedule_id = ? AND student_profile_id = ?
                """, rs -> rs.next() ? rs.getString(1) : null, tenantId, request.examScheduleId(), request.studentProfileId());
        if (existingStatus != null && !List.of("ENTERED", "REJECTED").contains(existingStatus)) {
            throw new BusinessRuleViolationException("MARKS_ALREADY_SUBMITTED", "Marks cannot be edited after course-teacher submission or moderation has started.");
        }
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO app.exam_mark
                (tenant_id, exam_mark_id, exam_schedule_id, student_profile_id, marks_obtained, is_absent,
                 course_teacher_user_id, external_examiner_user_id, status, created_by, updated_by)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, 'ENTERED', ?, ?)
                ON CONFLICT (tenant_id, exam_schedule_id, student_profile_id)
                DO UPDATE SET marks_obtained = EXCLUDED.marks_obtained, is_absent = EXCLUDED.is_absent,
                              status = 'ENTERED', course_teacher_decision = 'PENDING',
                              external_examiner_user_id = EXCLUDED.external_examiner_user_id, external_examiner_decision = 'PENDING', moderated_marks = NULL,
                              updated_at = now(), updated_by = EXCLUDED.updated_by,
                              row_version = app.exam_mark.row_version + 1
                """, tenantId, id, request.examScheduleId(), request.studentProfileId(), request.marksObtained(),
                request.isAbsent(), actor.userAccountId(), request.externalExaminerUserId(),
                actor.userAccountId(), actor.userAccountId());
        return jdbc.queryForMap("""
                SELECT * FROM app.exam_mark WHERE tenant_id = ? AND exam_schedule_id = ? AND student_profile_id = ?
                """, tenantId, request.examScheduleId(), request.studentProfileId());
    }

    /**
     * BLK-05 guard, shared by enterMarks and the marks sheet: the caller must hold MARKS_ENTER for the
     * institution, and - unless they are an exam controller (EXAM_SCHEDULE_INTERNAL) - be allocated to the
     * paper's subject. A teacher who is not allocated is denied, so they never see another class's roster either.
     */
    private void assertCanEnterMarksForOffering(UUID tenantId, TenantPrincipal actor, UUID institutionId, UUID courseOfferingId) {
        authorize(tenantId, actor, "MARKS_ENTER", institutionId);
        RbacPrincipal principal = new RbacPrincipal(tenantId, actor.userAccountId());
        boolean examController = permissions.can(principal, "EXAM_SCHEDULE_INTERNAL",
                RbacScope.institution(institutionId), RbacTarget.NONE).allowed();
        if (!examController) {
            Integer allocated = jdbc.queryForObject("""
                    SELECT count(*) FROM app.subject_allocation sa
                      JOIN app.staff_assignment st ON st.tenant_id = sa.tenant_id AND st.staff_assignment_id = sa.staff_assignment_id
                      JOIN app.staff_profile sp ON sp.tenant_id = st.tenant_id AND sp.staff_profile_id = st.staff_profile_id
                     WHERE sa.tenant_id = ? AND sa.course_offering_id = ? AND sa.status = 'ACTIVE' AND sp.user_account_id = ?
                    """, Integer.class, tenantId, courseOfferingId, actor.userAccountId());
            if (allocated == null || allocated == 0) {
                throw new BusinessRuleViolationException("MARKS_SUBJECT_NOT_ALLOCATED",
                        "You can only enter marks for a subject you are allocated to teach.");
            }
        }
    }

    /**
     * UX-28: the whole class roster for one exam paper, each student with their current mark (if any), so the
     * teacher can fill a grid instead of searching one student at a time. Same guard as entering a single mark.
     */
    public Map<String, Object> marksSheet(UUID tenantId, TenantPrincipal actor, UUID examScheduleId) {
        Map<String, Object> offering = jdbc.queryForMap("""
                SELECT co.institution_id, co.course_offering_id, co.class_id, co.semester_id, co.academic_session_id
                  FROM app.exam_schedule es
                  JOIN app.course_offering co ON co.tenant_id = es.tenant_id AND co.course_offering_id = es.course_offering_id
                 WHERE es.tenant_id = ? AND es.exam_schedule_id = ?
                """, tenantId, examScheduleId);
        UUID institutionId = (UUID) offering.get("institution_id");
        assertCanEnterMarksForOffering(tenantId, actor, institutionId, (UUID) offering.get("course_offering_id"));
        BigDecimal max = jdbc.queryForObject("SELECT max_marks FROM app.exam_schedule WHERE tenant_id = ? AND exam_schedule_id = ?",
                BigDecimal.class, tenantId, examScheduleId);
        List<Map<String, Object>> students = jdbc.queryForList("""
                SELECT sp.student_profile_id, sp.full_name AS student_name, sp.student_code,
                       em.marks_obtained, em.is_absent, em.status
                  FROM app.student_enrollment e
                  JOIN app.section s ON s.tenant_id = e.tenant_id AND s.institution_id = e.institution_id AND s.section_id = e.section_id
                  JOIN app.student_profile sp ON sp.tenant_id = e.tenant_id AND sp.institution_id = e.institution_id
                    AND sp.student_profile_id = e.student_profile_id AND sp.status = 'ACTIVE'
                  LEFT JOIN app.exam_mark em ON em.tenant_id = e.tenant_id AND em.exam_schedule_id = ?
                    AND em.student_profile_id = e.student_profile_id
                 WHERE e.tenant_id = ? AND e.institution_id = ? AND e.academic_session_id = ?
                   AND e.outcome = 'IN_PROGRESS' AND e.ended_on IS NULL
                   AND ( (?::uuid IS NOT NULL AND s.class_id = ?::uuid) OR (?::uuid IS NOT NULL AND s.semester_id = ?::uuid) )
                 ORDER BY sp.full_name
                """, examScheduleId, tenantId, institutionId, offering.get("academic_session_id"),
                offering.get("class_id"), offering.get("class_id"), offering.get("semester_id"), offering.get("semester_id"));
        Map<String, Object> body = new java.util.LinkedHashMap<>();
        body.put("maxMarks", max);
        body.put("students", students);
        return body;
    }

    @Transactional
    public Map<String, Object> courseTeacherApprove(UUID tenantId, TenantPrincipal actor, UUID markId) {
        Map<String, Object> mark = mark(tenantId, markId);
        if (!actor.userAccountId().equals(mark.get("course_teacher_user_id"))) {
            throw new BusinessRuleViolationException("COURSE_TEACHER_REQUIRED", "Only the assigned course teacher may complete the first moderation tier.");
        }
        UUID markInstitutionId = institutionForSchedule(tenantId, (UUID) mark.get("exam_schedule_id"));
        // BLK-06 (retest 22 Dec): a school has no external examiner. The screen already hides this college step
        // for a school, but the server accepted it, and the mark then sat at MODERATION_PENDING where nobody could
        // decide it. A school's marks go straight to the Principal, so the college tier is refused here.
        if (isSchoolInstitution(tenantId, markInstitutionId)) {
            throw new BusinessRuleViolationException("MARKS_SINGLE_TIER_SCHOOL_ONLY",
                    "A school's marks go straight to the Principal for approval. There is no course-teacher step.");
        }
        authorize(tenantId, actor, "MARKS_SUBMIT", markInstitutionId);
        jdbc.update("""
                UPDATE app.exam_mark SET course_teacher_decision = 'APPROVED', status = 'MODERATION_PENDING',
                       updated_at = now(), updated_by = ?, row_version = row_version + 1
                 WHERE tenant_id = ? AND exam_mark_id = ? AND status = 'ENTERED'
                """, actor.userAccountId(), tenantId, markId);
        return mark(tenantId, markId);
    }

    @Transactional
    public Map<String, Object> externalModerate(UUID tenantId, TenantPrincipal actor, UUID markId,
            BigDecimal moderatedMarks, String decision, String comment) {
        Map<String, Object> mark = mark(tenantId, markId);
        UUID examiner = (UUID) mark.get("external_examiner_user_id");
        if (examiner == null || !examiner.equals(actor.userAccountId())) {
            throw new BusinessRuleViolationException("EXTERNAL_EXAMINER_REQUIRED", "Only the assigned external examiner may complete the second moderation tier.");
        }
        if (examiner.equals(mark.get("course_teacher_user_id"))) {
            throw new BusinessRuleViolationException("MODERATOR_INDEPENDENCE_REQUIRED", "The course teacher cannot moderate their own marks.");
        }
        if (!"APPROVED".equals(mark.get("course_teacher_decision"))) {
            throw new BusinessRuleViolationException("FIRST_TIER_PENDING", "Course-teacher approval is required before external moderation.");
        }
        if (!List.of("APPROVED", "REJECTED").contains(decision)) {
            throw new BusinessRuleViolationException("INVALID_MODERATION_DECISION", "Decision must be APPROVED or REJECTED.");
        }
        authorize(tenantId, actor, "MARKS_EXTERNAL_UPLOAD", institutionForSchedule(tenantId, (UUID) mark.get("exam_schedule_id")));
        BigDecimal max = jdbc.queryForObject("SELECT max_marks FROM app.exam_schedule WHERE tenant_id = ? AND exam_schedule_id = ?",
                BigDecimal.class, tenantId, mark.get("exam_schedule_id"));
        if ("APPROVED".equals(decision) && !Boolean.TRUE.equals(mark.get("is_absent"))
                && (moderatedMarks == null || moderatedMarks.signum() < 0 || moderatedMarks.compareTo(max) > 0)) {
            throw new BusinessRuleViolationException("INVALID_MODERATED_MARKS", "Moderated marks must be within the maximum marks.");
        }
        jdbc.update("""
                UPDATE app.exam_mark SET external_examiner_decision = ?, external_examiner_comment = ?,
                       moderated_marks = ?, status = ?, updated_at = now(), updated_by = ?,
                       row_version = row_version + 1
                 WHERE tenant_id = ? AND exam_mark_id = ? AND status = 'MODERATION_PENDING'
                """, decision, comment, moderatedMarks, "APPROVED".equals(decision) ? "APPROVED" : "REJECTED",
                actor.userAccountId(), tenantId, markId);
        return mark(tenantId, markId);
    }

    /**
     * BLK-06 (single-tier school marks approval). A school has no external examiner, so the two-tier
     * college flow (course-teacher submit -> external moderation) leaves its marks stuck at ENTERED and
     * results never publish. For a school, the subject teacher enters marks and the Principal (or anyone
     * holding MARKS_APPROVE_PRINCIPAL, e.g. an exam in-charge) approves them directly. This lists the marks
     * a Principal still has to decide, newest cycle first, so there is a queue instead of a dead end.
     */
    @Transactional(readOnly = true)
    public List<Map<String,Object>> marksAwaitingApproval(UUID tenantId, TenantPrincipal actor, UUID institutionId) {
        authorize(tenantId, actor, "MARKS_APPROVE_PRINCIPAL", institutionId);
        return jdbc.queryForList("""
                SELECT em.exam_mark_id, em.status, em.marks_obtained, em.is_absent,
                       em.course_teacher_user_id, es.exam_schedule_id, es.exam_date, es.max_marks,
                       ec.cycle_name, sub.subject_name AS subject_name, sc.class_name AS class_name,
                       sp.full_name AS student_name, sp.student_code
                  FROM app.exam_mark em
                  JOIN app.exam_schedule es ON es.tenant_id = em.tenant_id AND es.exam_schedule_id = em.exam_schedule_id
                  JOIN app.exam_cycle ec ON ec.tenant_id = es.tenant_id AND ec.exam_cycle_id = es.exam_cycle_id
                  LEFT JOIN app.course_offering co ON co.tenant_id = es.tenant_id AND co.course_offering_id = es.course_offering_id
                  LEFT JOIN app.subject sub ON sub.tenant_id = co.tenant_id AND sub.subject_id = co.subject_id
                  LEFT JOIN app.school_class sc ON sc.tenant_id = co.tenant_id AND sc.class_id = co.class_id
                  JOIN app.student_profile sp ON sp.tenant_id = em.tenant_id AND sp.student_profile_id = em.student_profile_id
                 WHERE em.tenant_id = ? AND ec.institution_id = ?
                   AND (em.status = 'ENTERED' OR (em.status = 'MODERATION_PENDING' AND ?))
                 ORDER BY ec.start_date DESC, sub.subject_name, sp.full_name
                 LIMIT 500
                """, tenantId, institutionId, isSchoolInstitution(tenantId, institutionId));
    }

    /**
     * BLK-06 (closed on the retest of 22 Dec). Schools used to approve marks one at a time here. A school's marks now
     * follow the spec chain (D1 Part II §7, MARKS_SCHOOL): the teacher sends the paper for approval, the section's
     * Class Teacher reviews it, then the Principal approves it in Approvals. Approving one mark at a time skipped the
     * Class Teacher, so this path only explains where approval now happens. Colleges keep their two-tier moderation.
     */
    @Transactional(readOnly = true)
    public Map<String, Object> principalApproveMarks(UUID tenantId, TenantPrincipal actor, UUID markId,
            String decision, String comment) {
        Map<String, Object> mark = mark(tenantId, markId);
        UUID institutionId = institutionForSchedule(tenantId, (UUID) mark.get("exam_schedule_id"));
        if (!isSchoolInstitution(tenantId, institutionId)) {
            throw new BusinessRuleViolationException("MARKS_SINGLE_TIER_SCHOOL_ONLY",
                    "Direct Principal approval is for schools. This institution uses course-teacher and external moderation.");
        }
        throw new BusinessRuleViolationException("MARKS_APPROVE_IN_APPROVALS",
                "Marks are now approved paper by paper. The teacher sends the paper for approval, "
                        + "the Class Teacher reviews it, and it then reaches the Principal in Approvals.");
    }

    private boolean isSchoolInstitution(UUID tenantId, UUID institutionId) {
        String type = jdbc.query("SELECT institution_type FROM app.institution WHERE tenant_id = ? AND institution_id = ?",
                rs -> rs.next() ? rs.getString(1) : null, tenantId, institutionId);
        return "SCHOOL".equalsIgnoreCase(type);
    }

    @Transactional(readOnly = true)
    public Map<String,Object> hallTicketPolicy(UUID tenantId,TenantPrincipal actor,UUID institutionId) {
        authorizeAny(tenantId,actor,institutionId,"HALL_TICKET_CHECKS_SET","HALL_TICKET_GENERATE","HALL_TICKET_OVERRIDE");
        List<Map<String,Object>> rows=jdbc.queryForList("SELECT attendance_check_enabled,fee_check_enabled,row_version FROM app.hall_ticket_check_policy WHERE tenant_id=? AND institution_id=?",tenantId,institutionId);
        return rows.isEmpty()?Map.of("attendance_check_enabled",true,"fee_check_enabled",true,"row_version",0):rows.get(0);
    }

    @Transactional
    public Map<String,Object> updateHallTicketPolicy(UUID tenantId,TenantPrincipal actor,UUID institutionId,
            boolean attendanceEnabled,boolean feeEnabled) {
        authorize(tenantId,actor,"HALL_TICKET_CHECKS_SET",institutionId);
        jdbc.update("""
                INSERT INTO app.hall_ticket_check_policy
                (tenant_id,hall_ticket_check_policy_id,institution_id,attendance_check_enabled,fee_check_enabled,created_by,updated_by)
                VALUES (?,?,?,?,?,?,?)
                ON CONFLICT (tenant_id,institution_id)
                DO UPDATE SET attendance_check_enabled=EXCLUDED.attendance_check_enabled,
                              fee_check_enabled=EXCLUDED.fee_check_enabled,updated_by=EXCLUDED.updated_by,
                              row_version=app.hall_ticket_check_policy.row_version+1
                """,tenantId,UUID.randomUUID(),institutionId,attendanceEnabled,feeEnabled,actor.userAccountId(),actor.userAccountId());
        return hallTicketPolicy(tenantId,actor,institutionId);
    }

    @Transactional
    public Map<String,Object> generateHallTickets(UUID tenantId,TenantPrincipal actor,UUID cycleId) {
        UUID institutionId=jdbc.query("SELECT institution_id FROM app.exam_cycle WHERE tenant_id=? AND exam_cycle_id=?",
                rs->rs.next()?rs.getObject(1,UUID.class):null,tenantId,cycleId);
        if(institutionId==null) throw new ResourceNotFoundException("Exam cycle not found.");
        authorize(tenantId,actor,"HALL_TICKET_GENERATE",institutionId);
        Map<String,Object> cycle=jdbc.queryForMap("SELECT academic_session_id,semester_id FROM app.exam_cycle WHERE tenant_id=? AND exam_cycle_id=?",tenantId,cycleId);
        Map<String,Object> policy=jdbc.queryForMap("""
                SELECT COALESCE((SELECT attendance_check_enabled FROM app.hall_ticket_check_policy WHERE tenant_id=? AND institution_id=?),true) attendance_check_enabled,
                       COALESCE((SELECT fee_check_enabled FROM app.hall_ticket_check_policy WHERE tenant_id=? AND institution_id=?),true) fee_check_enabled
                """,tenantId,institutionId,tenantId,institutionId);
        List<Map<String,Object>> students=jdbc.queryForList("""
                SELECT DISTINCT p.student_profile_id,p.student_code
                  FROM app.student_enrollment e
                  JOIN app.student_profile p ON p.tenant_id=e.tenant_id AND p.institution_id=e.institution_id AND p.student_profile_id=e.student_profile_id
                  JOIN app.section s ON s.tenant_id=e.tenant_id AND s.institution_id=e.institution_id AND s.section_id=e.section_id
                 WHERE e.tenant_id=? AND e.institution_id=? AND e.academic_session_id=?
                   AND e.outcome='IN_PROGRESS' AND e.ended_on IS NULL AND p.status='ACTIVE'
                   AND (?::uuid IS NULL OR s.semester_id=?::uuid)
                 ORDER BY p.student_code
                """,tenantId,institutionId,cycle.get("academic_session_id"),cycle.get("semester_id"),cycle.get("semester_id"));
        int issued=0,withheld=0;
        for(Map<String,Object> student:students) {
            UUID studentId=(UUID)student.get("student_profile_id");
            Boolean exists=jdbc.queryForObject("SELECT EXISTS(SELECT 1 FROM app.hall_ticket WHERE tenant_id=? AND exam_cycle_id=? AND student_profile_id=?)",Boolean.class,tenantId,cycleId,studentId);
            if(Boolean.TRUE.equals(exists)) continue;
            boolean eligible=true; String reason="ELIGIBLE";
            if(Boolean.TRUE.equals(policy.get("attendance_check_enabled"))) {
                try {
                    Map<String,Object> attendance=jdbc.queryForMap("SELECT eligible FROM app.fn_attendance_exam_eligibility(?,?,(SELECT enrollment_id FROM app.student_enrollment WHERE tenant_id=? AND institution_id=? AND student_profile_id=? AND academic_session_id=? AND outcome='IN_PROGRESS' LIMIT 1))",
                            tenantId,institutionId,tenantId,institutionId,studentId,cycle.get("academic_session_id"));
                    if(!Boolean.TRUE.equals(attendance.get("eligible"))) {eligible=false;reason="ATTENDANCE_SHORTAGE";}
                } catch(Exception ex) { eligible=false;reason="ATTENDANCE_DATA_UNAVAILABLE"; }
            }
            if(eligible && Boolean.TRUE.equals(policy.get("fee_check_enabled"))) {
                try {
                    Boolean hasDues=jdbc.queryForObject("SELECT has_dues FROM app.v_student_dues_flag WHERE tenant_id=? AND student_profile_id=?",Boolean.class,tenantId,studentId);
                    if(hasDues==null) {eligible=false;reason="FEE_BALANCE_UNAVAILABLE";}
                    else if(hasDues) {eligible=false;reason="FEE_DUES";}
                } catch(org.springframework.dao.EmptyResultDataAccessException ex) {
                    eligible=false;reason="FEE_BALANCE_UNAVAILABLE";
                } catch(DataAccessException ex) {
                    eligible=false;reason="FEE_BALANCE_UNAVAILABLE";
                }
            }
            UUID ticketId=UUID.randomUUID();
            String hash=sha256(tenantId+":"+cycleId+":"+studentId+":"+UUID.randomUUID());
            String number="HT-"+UUID.randomUUID().toString().replace("-","").substring(0,16).toUpperCase();
            jdbc.update("""
                    INSERT INTO app.hall_ticket
                    (tenant_id,hall_ticket_id,exam_cycle_id,student_profile_id,ticket_number,is_eligible,ineligible_reason,qr_code_hash,issued_at,created_by)
                    VALUES (?,?,?,?,?,?,?,?,?,?)
                    """,tenantId,ticketId,cycleId,studentId,number,eligible,reason,hash,eligible?java.sql.Timestamp.from(Instant.now()):null,actor.userAccountId());
            if(eligible) issued++; else withheld++;
        }
        return Map.of("generated",issued+withheld,"issued",issued,"withheld",withheld);
    }

    @Transactional(readOnly = true)
    public List<Map<String,Object>> hallTickets(UUID tenantId,TenantPrincipal actor,UUID cycleId) {
        UUID institutionId=jdbc.query("SELECT institution_id FROM app.exam_cycle WHERE tenant_id=? AND exam_cycle_id=?",
                rs->rs.next()?rs.getObject(1,UUID.class):null,tenantId,cycleId);
        if(institutionId==null) throw new ResourceNotFoundException("Exam cycle not found.");
        authorizeAny(tenantId,actor,institutionId,"HALL_TICKET_GENERATE","HALL_TICKET_OVERRIDE");
        return jdbc.queryForList("""
                SELECT h.hall_ticket_id,h.ticket_number,h.is_eligible,h.ineligible_reason,
                       CASE h.ineligible_reason
                         WHEN 'ATTENDANCE_SHORTAGE' THEN 'Attendance is below the required threshold'
                         WHEN 'FEE_DUES' THEN 'Outstanding fee balance'
                         WHEN 'ATTENDANCE_DATA_UNAVAILABLE' THEN 'Attendance records could not be verified'
                         WHEN 'FEE_BALANCE_UNAVAILABLE' THEN 'Fee balance could not be verified'
                         WHEN 'ELIGIBLE' THEN 'Eligibility checks passed'
                         ELSE 'Eligibility checks require review'
                       END AS ineligible_reason_label,h.issued_at,
                       p.full_name,p.student_code,p.admission_id
                  FROM app.hall_ticket h JOIN app.student_profile p
                    ON p.tenant_id=h.tenant_id AND p.student_profile_id=h.student_profile_id
                 WHERE h.tenant_id=? AND h.exam_cycle_id=?
                 ORDER BY p.full_name,p.student_code
                """,tenantId,cycleId);
    }

    @Transactional
    public Map<String,Object> overrideHallTicket(UUID tenantId,TenantPrincipal actor,UUID ticketId,String reason) {
        if(reason==null||reason.isBlank()) throw new BusinessRuleViolationException("HALL_TICKET_OVERRIDE_REASON_REQUIRED","Enter a reason before releasing this withheld hall ticket.");
        Map<String,Object> ticket;
        try { ticket=jdbc.queryForMap("""
                SELECT h.is_eligible,h.exam_cycle_id,ec.institution_id
                  FROM app.hall_ticket h JOIN app.exam_cycle ec
                    ON ec.tenant_id=h.tenant_id AND ec.exam_cycle_id=h.exam_cycle_id
                 WHERE h.tenant_id=? AND h.hall_ticket_id=?
                """,tenantId,ticketId); }
        catch(org.springframework.dao.EmptyResultDataAccessException ex){throw new ResourceNotFoundException("Hall ticket not found.");}
        UUID institutionId=(UUID)ticket.get("institution_id");
        authorize(tenantId,actor,"HALL_TICKET_OVERRIDE",institutionId);
        if(Boolean.TRUE.equals(ticket.get("is_eligible"))) throw new BusinessRuleViolationException("HALL_TICKET_ALREADY_ELIGIBLE","This hall ticket is already released.");
        jdbc.update("UPDATE app.hall_ticket SET is_eligible=true,ineligible_reason='ELIGIBLE',issued_at=now() WHERE tenant_id=? AND hall_ticket_id=? AND is_eligible=false",tenantId,ticketId);
        jdbc.update("""
                INSERT INTO app.hall_ticket_override
                (tenant_id,hall_ticket_override_id,institution_id,hall_ticket_id,reason,overridden_by_user_id,created_by)
                VALUES (?,?,?,?,?,?,?)
                """,tenantId,UUID.randomUUID(),institutionId,ticketId,reason.trim(),actor.userAccountId(),actor.userAccountId());
        return jdbc.queryForMap("SELECT hall_ticket_id,ticket_number,is_eligible,ineligible_reason,issued_at FROM app.hall_ticket WHERE tenant_id=? AND hall_ticket_id=?",tenantId,ticketId);
    }

    private static String sha256(String value) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(java.nio.charset.StandardCharsets.UTF_8))); }
        catch(Exception ex) { throw new IllegalStateException("Secure ticket fingerprint could not be generated.",ex); }
    }

    private Map<String, Object> mark(UUID tenantId, UUID markId) {
        try {
            return jdbc.queryForMap("SELECT * FROM app.exam_mark WHERE tenant_id = ? AND exam_mark_id = ?", tenantId, markId);
        } catch (org.springframework.dao.EmptyResultDataAccessException ex) {
            throw new ResourceNotFoundException("Exam mark not found.");
        }
    }

    private UUID institutionForSchedule(UUID tenantId, UUID scheduleId) {
        UUID institutionId = jdbc.query("""
                SELECT ec.institution_id FROM app.exam_schedule es JOIN app.exam_cycle ec
                  ON ec.tenant_id = es.tenant_id AND ec.exam_cycle_id = es.exam_cycle_id
                 WHERE es.tenant_id = ? AND es.exam_schedule_id = ?
                """, rs -> rs.next() ? rs.getObject(1, UUID.class) : null, tenantId, scheduleId);
        if (institutionId == null) throw new ResourceNotFoundException("Exam schedule not found.");
        return institutionId;
    }

    private void authorizeAny(UUID tenantId,TenantPrincipal actor,UUID institutionId,String... actions) {
        RbacPrincipal principal=new RbacPrincipal(tenantId,actor.userAccountId());
        for(String action:actions) if(permissions.can(principal,action,RbacScope.institution(institutionId),RbacTarget.NONE).allowed()) return;
        throw new UnauthorizedException("You do not have permission to view hall tickets for this institution.");
    }

    private void authorize(UUID tenantId, TenantPrincipal actor, String action, UUID institutionId) {
        permissions.authorize(new RbacPrincipal(tenantId, actor.userAccountId()), action,
                RbacScope.institution(institutionId), RbacTarget.NONE);
    }

    public record ExamCycleRequest(UUID institutionId, UUID academicSessionId, UUID semesterId,
            String name, String cycleType, java.time.LocalDate startDate, java.time.LocalDate endDate) {}
    public record ExamScheduleRequest(UUID examCycleId, UUID courseOfferingId, java.time.LocalDate examDate,
            java.time.LocalTime startTime, java.time.LocalTime endTime, BigDecimal maxMarks,
            BigDecimal passMarks, UUID roomId) {}
    public record MarksEntryRequest(UUID examScheduleId, UUID studentProfileId, BigDecimal marksObtained,
            boolean isAbsent, UUID externalExaminerUserId) {}
}
