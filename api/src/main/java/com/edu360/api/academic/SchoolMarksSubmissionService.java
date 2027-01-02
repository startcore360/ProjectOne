package com.edu360.api.academic;

import com.edu360.api.approval.ApprovalInboxService;
import com.edu360.api.approval.ApprovalNotifier;
import com.edu360.api.approval.ApprovalRouting;
import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.exception.BusinessRuleViolationException;
import com.edu360.api.exception.ResourceNotFoundException;
import com.edu360.api.rbac.PermissionEvaluatorService;
import com.edu360.api.rbac.RbacPrincipal;
import com.edu360.api.rbac.RbacScope;
import com.edu360.api.rbac.RbacTarget;
import com.edu360.api.selfservice.InAppNotifier;
import com.edu360.api.tenant.TenantContext;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * WHAT: the school marks approval chain (D1 Part II §7, AP-15/AP-16; process MARKS_SCHOOL, migration 156).
 * A teacher who teaches a paper submits it; one submission is made per section of the class. Each goes to the
 * section's Class Teacher (step 1, skipped when the Class Teacher is the one submitting - "own subject skipped")
 * and then to the School Principal (step 2), in the normal Approvals inbox.
 *
 * HOW: the submission row (app.exam_paper_submission) is the approval subject. The final decision is applied by
 * {@link SchoolMarksApprovalOutcomeHandler}: approved marks become APPROVED (read by the exam-cycle publish gate of
 * migration 155), a sent-back paper's marks become REJECTED with the reason, so the teacher can correct them.
 *
 * WHY: before this, a school's marks were approved one by one on the marks page and the Class Teacher review the
 * spec requires did not exist; the Principal's inbox also never showed marks (retest 22 Dec, NEW-07).
 */
@Service
public class SchoolMarksSubmissionService {
    static final String STEP_CLASS_TEACHER = "CLASS_TEACHER";
    static final String STEP_PRINCIPAL = "SCHOOL_PRINCIPAL";
    static final String SUBJECT_TYPE = "EXAM_PAPER_SUBMISSION";

    private final JdbcTemplate jdbc;
    private final PermissionEvaluatorService permissions;
    private ApprovalRouting routing;
    private ApprovalNotifier approvalNotifier;
    private InAppNotifier inAppNotifier;

    public SchoolMarksSubmissionService(JdbcTemplate jdbc, PermissionEvaluatorService permissions) {
        this.jdbc = jdbc;
        this.permissions = permissions;
    }

    @Autowired(required = false)
    public void setRouting(ApprovalRouting routing) { this.routing = routing; }

    @Autowired(required = false)
    public void setApprovalNotifier(ApprovalNotifier approvalNotifier) { this.approvalNotifier = approvalNotifier; }

    @Autowired(required = false)
    public void setInAppNotifier(InAppNotifier inAppNotifier) { this.inAppNotifier = inAppNotifier; }

    private CollegeMarksSubmissionService college;

    /** A college paper follows its own chain (UD-47); everything below is for schools only. */
    @Autowired(required = false)
    public void setCollege(CollegeMarksSubmissionService college) { this.college = college; }

    private boolean collegePaper(Map<String, Object> paper) {
        return college != null && "COLLEGE".equals(paper.get("institution_type"));
    }

    /** Paper facts needed by every call: institution, class, subject and cycle names. */
    private Map<String, Object> paper(UUID tenantId, UUID scheduleId) {
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT es.exam_schedule_id, es.exam_cycle_id, co.institution_id, co.course_offering_id, co.class_id,
                       co.academic_session_id, i.institution_type, sub.subject_name, sc.class_name, ec.cycle_name
                  FROM app.exam_schedule es
                  JOIN app.exam_cycle ec ON ec.tenant_id = es.tenant_id AND ec.exam_cycle_id = es.exam_cycle_id
                  JOIN app.course_offering co ON co.tenant_id = es.tenant_id AND co.course_offering_id = es.course_offering_id
                  JOIN app.institution i ON i.tenant_id = co.tenant_id AND i.institution_id = co.institution_id
                  LEFT JOIN app.subject sub ON sub.tenant_id = co.tenant_id AND sub.subject_id = co.subject_id
                  LEFT JOIN app.school_class sc ON sc.tenant_id = co.tenant_id AND sc.class_id = co.class_id
                 WHERE es.tenant_id = ? AND es.exam_schedule_id = ?
                """, tenantId, scheduleId);
        if (rows.isEmpty()) throw new ResourceNotFoundException("Exam paper not found.");
        return rows.get(0);
    }

    /** Sections of the paper's class with at least one current student, and how many have no mark yet. */
    private List<Map<String, Object>> sections(UUID tenantId, Map<String, Object> paper) {
        return jdbc.queryForList("""
                SELECT s.section_id, s.section_name,
                       count(*) AS students,
                       count(*) FILTER (WHERE em.exam_mark_id IS NULL) AS missing,
                       count(*) FILTER (WHERE em.status = 'APPROVED') AS approved
                  FROM app.section s
                  JOIN app.student_enrollment e ON e.tenant_id = s.tenant_id AND e.institution_id = s.institution_id
                   AND e.section_id = s.section_id AND e.academic_session_id = ?
                   AND e.outcome = 'IN_PROGRESS' AND e.ended_on IS NULL
                  JOIN app.student_profile sp ON sp.tenant_id = e.tenant_id AND sp.institution_id = e.institution_id
                   AND sp.student_profile_id = e.student_profile_id AND sp.status = 'ACTIVE'
                  LEFT JOIN app.exam_mark em ON em.tenant_id = e.tenant_id AND em.exam_schedule_id = ?
                   AND em.student_profile_id = e.student_profile_id
                 WHERE s.tenant_id = ? AND s.institution_id = ? AND s.class_id = ?
                 GROUP BY s.section_id, s.section_name
                 ORDER BY s.section_name
                """, paper.get("academic_session_id"), paper.get("exam_schedule_id"), tenantId,
                paper.get("institution_id"), paper.get("class_id"));
    }

    /** The latest submission of a paper for a section (any status), or null. */
    private Map<String, Object> latest(UUID tenantId, UUID scheduleId, UUID sectionId) {
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT ps.exam_paper_submission_id, ps.status, ps.decision_remark, ps.decided_at, ps.created_at,
                       ar.current_step_no,
                       (SELECT st.approver_role_code FROM app.approval_step st
                         WHERE st.tenant_id = ar.tenant_id AND st.approval_request_id = ar.approval_request_id
                           AND st.step_no = ar.current_step_no) AS waiting_role
                  FROM app.exam_paper_submission ps
                  JOIN app.approval_request ar ON ar.tenant_id = ps.tenant_id AND ar.approval_request_id = ps.approval_request_id
                 WHERE ps.tenant_id = ? AND ps.exam_schedule_id = ? AND ps.section_id = ?
                 ORDER BY ps.created_at DESC LIMIT 1
                """, tenantId, scheduleId, sectionId);
        return rows.isEmpty() ? null : rows.get(0);
    }

    /** The active class teacher (sign-in account) of a section, or null. */
    UUID classTeacherOf(UUID tenantId, UUID sectionId) {
        List<UUID> rows = jdbc.query("""
                SELECT sp.user_account_id
                  FROM app.class_teacher_assignment cta
                  JOIN app.staff_assignment sa ON sa.tenant_id = cta.tenant_id AND sa.staff_assignment_id = cta.staff_assignment_id
                  JOIN app.staff_profile sp ON sp.tenant_id = sa.tenant_id AND sp.staff_profile_id = sa.staff_profile_id
                 WHERE cta.tenant_id = ? AND cta.section_id = ?
                   AND cta.effective_from <= CURRENT_DATE AND (cta.effective_to IS NULL OR cta.effective_to >= CURRENT_DATE)
                   AND sp.user_account_id IS NOT NULL AND sp.employment_status = 'ACTIVE'
                 ORDER BY (cta.effective_to IS NULL) DESC, cta.effective_from DESC, cta.created_at DESC LIMIT 1
                """, (rs, i) -> rs.getObject(1, UUID.class), tenantId, sectionId);
        return rows.isEmpty() ? null : rows.get(0);
    }

    /** The teacher must teach this paper's subject (same rule as entering marks); Admins cannot submit (R2-18). */
    private void assertCanSubmit(UUID tenantId, TenantPrincipal actor, Map<String, Object> paper) {
        UUID institutionId = (UUID) paper.get("institution_id");
        permissions.authorize(new RbacPrincipal(tenantId, actor.userAccountId()), "MARKS_SUBMIT",
                RbacScope.institution(institutionId), RbacTarget.NONE);
        Integer allocated = jdbc.queryForObject("""
                SELECT count(*) FROM app.subject_allocation sa
                  JOIN app.staff_assignment st ON st.tenant_id = sa.tenant_id AND st.staff_assignment_id = sa.staff_assignment_id
                  JOIN app.staff_profile sp ON sp.tenant_id = st.tenant_id AND sp.staff_profile_id = st.staff_profile_id
                 WHERE sa.tenant_id = ? AND sa.course_offering_id = ? AND sa.status = 'ACTIVE' AND sp.user_account_id = ?
                """, Integer.class, tenantId, paper.get("course_offering_id"), actor.userAccountId());
        if (allocated == null || allocated == 0) {
            throw new BusinessRuleViolationException("MARKS_SUBJECT_NOT_ALLOCATED",
                    "You can only submit marks for a subject you are allocated to teach.");
        }
    }

    private static String sectionLabel(Map<String, Object> paper, Map<String, Object> section) {
        Object cls = paper.get("class_name");
        return (cls == null ? "" : cls + "-") + section.get("section_name");
    }

    /**
     * Where each section of a paper stands, for the marks page: not submitted (with missing marks), waiting
     * (and for whom), approved, or sent back with the reason.
     */
    @Transactional(readOnly = true)
    public Map<String, Object> status(UUID tenantId, TenantPrincipal actor, UUID scheduleId) {
        Map<String, Object> paper = paper(tenantId, scheduleId);
        if (collegePaper(paper)) return college.status(tenantId, actor, scheduleId);
        permissions.authorize(new RbacPrincipal(tenantId, actor.userAccountId()), "MARKS_ENTER",
                RbacScope.institution((UUID) paper.get("institution_id")), RbacTarget.NONE);
        boolean school = "SCHOOL".equals(paper.get("institution_type"));
        List<Map<String, Object>> out = new ArrayList<>();
        if (school) {
            var examController = permissions.can(new RbacPrincipal(tenantId, actor.userAccountId()), "EXAM_SCHEDULE_INTERNAL",
                    RbacScope.institution((UUID) paper.get("institution_id")), RbacTarget.NONE);
            java.util.Set<UUID> taught = examController != null && !examController.allowed()
                    ? TaughtSections.of(jdbc, tenantId, actor.userAccountId(), (UUID) paper.get("course_offering_id")) : null;
            for (Map<String, Object> section : sections(tenantId, paper)) {
                if (taught != null && !taught.contains(section.get("section_id"))) continue; // CT-21
                Map<String, Object> row = new LinkedHashMap<>();
                UUID sectionId = (UUID) section.get("section_id");
                row.put("sectionId", sectionId);
                row.put("sectionLabel", sectionLabel(paper, section));
                row.put("students", ((Number) section.get("students")).intValue());
                row.put("missingMarks", ((Number) section.get("missing")).intValue());
                Map<String, Object> last = latest(tenantId, scheduleId, sectionId);
                String status = last == null ? "NOT_SUBMITTED" : String.valueOf(last.get("status"));
                if ("CANCELLED".equals(status)) status = "NOT_SUBMITTED";
                row.put("status", status);
                row.put("waitingFor", last != null && "SUBMITTED".equals(last.get("status"))
                        ? roleWords(String.valueOf(last.get("waiting_role"))) : null);
                row.put("reason", last != null && "REJECTED".equals(last.get("status")) ? last.get("decision_remark") : null);
                out.add(row);
            }
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("examScheduleId", scheduleId);
        result.put("school", school);
        result.put("sections", out);
        return result;
    }

    /** Submit a paper: one MARKS_SCHOOL request per section that is complete and not already waiting or approved. */
    @Transactional
    public Map<String, Object> submit(UUID tenantId, TenantPrincipal actor, UUID scheduleId) {
        Map<String, Object> paper = paper(tenantId, scheduleId);
        if (collegePaper(paper)) return college.submit(tenantId, actor, scheduleId);
        if (!"SCHOOL".equals(paper.get("institution_type"))) {
            throw new BusinessRuleViolationException("MARKS_SUBMIT_SCHOOL_ONLY",
                    "Sending a paper for approval is for schools and colleges only.");
        }
        assertCanSubmit(tenantId, actor, paper);
        String role = TenantContext.isSet() ? TenantContext.currentActiveRoleCode() : null;
        if (role == null || role.isBlank()) {
            throw new BusinessRuleViolationException("ACTIVE_ROLE_REQUIRED",
                    "Select your active role before sending marks for approval.");
        }
        UUID institutionId = (UUID) paper.get("institution_id");
        if (routing != null && !routing.anyHolder(tenantId, STEP_PRINCIPAL, institutionId)) {
            throw new BusinessRuleViolationException("NO_APPROVER_AVAILABLE",
                    "Nobody is set up as Principal to approve marks yet. Ask the Admin to add a Principal, then try again.");
        }
        List<Map<String, Object>> sections = sections(tenantId, paper);
        if (sections.isEmpty()) {
            throw new BusinessRuleViolationException("MARKS_NO_STUDENTS",
                    "This class has no current students, so there are no marks to send.");
        }
        // CT-21: a teacher sends only the sections they teach, never another teacher's section of the same paper.
        java.util.Set<UUID> taught = TaughtSections.of(jdbc, tenantId, actor.userAccountId(), (UUID) paper.get("course_offering_id"));
        sections = sections.stream().filter(section -> taught.contains(section.get("section_id"))).toList();
        if (sections.isEmpty()) {
            throw new BusinessRuleViolationException("MARKS_SECTION_NOT_TAUGHT",
                    "You do not teach this subject to any section with current students, so there are no marks to send.");
        }
        List<String> sent = new ArrayList<>();
        List<String> problems = new ArrayList<>();
        UUID me = actor.userAccountId();
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        for (Map<String, Object> section : sections) {
            UUID sectionId = (UUID) section.get("section_id");
            String label = sectionLabel(paper, section);
            Map<String, Object> last = latest(tenantId, scheduleId, sectionId);
            if (last != null && List.of("SUBMITTED", "APPROVED").contains(String.valueOf(last.get("status")))) {
                continue; // already waiting or approved: nothing to send for this section
            }
            int missing = ((Number) section.get("missing")).intValue();
            if (missing > 0) {
                problems.add(label + ": " + missing + (missing == 1 ? " student has" : " students have") + " no mark yet");
                continue;
            }
            UUID classTeacher = classTeacherOf(tenantId, sectionId);
            if (classTeacher == null) {
                problems.add(label + ": no class teacher is assigned, so nobody can review it. Ask the Admin to assign one");
                continue;
            }
            UUID requestId = UUID.randomUUID();
            UUID submissionId = UUID.randomUUID();
            boolean ownClass = classTeacher.equals(me);
            jdbc.update("""
                    INSERT INTO app.approval_request
                      (tenant_id,approval_request_id,institution_id,process_code,subject_type,subject_id,
                       requested_by_user_id,requester_active_role,status,current_step_no,created_at,created_by,
                       updated_at,updated_by,row_version)
                    VALUES (?,?,?,?,?,?,?,?,'PENDING',?,?,?,?,?,1)
                    """, tenantId, requestId, institutionId, ApprovalInboxService.SCHOOL_MARKS_PROCESS, SUBJECT_TYPE,
                    submissionId, me, role, ownClass ? 2 : 1, now, me, now, me);
            // Step 1: the section's Class Teacher, by name; skipped (and recorded) when they submit their own subject.
            if (ownClass) {
                jdbc.update("""
                        INSERT INTO app.approval_step (tenant_id,approval_step_id,approval_request_id,step_no,
                          approver_role_code,approver_user_id,decision,skip_reason,decided_at,created_at,created_by,
                          updated_at,updated_by,row_version)
                        VALUES (?,?,?,1,?,?,'SKIPPED',?,?,?,?,?,?,1)
                        """, tenantId, UUID.randomUUID(), requestId, STEP_CLASS_TEACHER, classTeacher,
                        "The class teacher submitted their own subject, so the class teacher review is skipped.",
                        now, now, me, now, me);
            } else {
                jdbc.update("""
                        INSERT INTO app.approval_step (tenant_id,approval_step_id,approval_request_id,step_no,
                          approver_role_code,approver_user_id,decision,created_at,created_by,updated_at,updated_by,row_version)
                        VALUES (?,?,?,1,?,?,'PENDING',?,?,?,?,1)
                        """, tenantId, UUID.randomUUID(), requestId, STEP_CLASS_TEACHER, classTeacher, now, me, now, me);
            }
            jdbc.update("""
                    INSERT INTO app.approval_step (tenant_id,approval_step_id,approval_request_id,step_no,
                      approver_role_code,decision,created_at,created_by,updated_at,updated_by,row_version)
                    VALUES (?,?,?,2,?,'PENDING',?,?,?,?,1)
                    """, tenantId, UUID.randomUUID(), requestId, STEP_PRINCIPAL, now, me, now, me);
            jdbc.update("""
                    INSERT INTO app.exam_paper_submission (tenant_id,exam_paper_submission_id,institution_id,
                      exam_schedule_id,section_id,approval_request_id,submitted_by_user_id,status,
                      created_at,created_by,updated_at,updated_by,row_version)
                    VALUES (?,?,?,?,?,?,?,'SUBMITTED',?,?,?,?,1)
                    """, tenantId, submissionId, institutionId, scheduleId, sectionId, requestId, me, now, me, now, me);
            notifyFirst(tenantId, institutionId, requestId, ownClass, classTeacher, me, paper, label);
            sent.add(label + (ownClass ? " (to the Principal)" : " (to the class teacher, then the Principal)"));
        }
        if (sent.isEmpty() && problems.isEmpty()) {
            throw new BusinessRuleViolationException("MARKS_ALREADY_SUBMITTED",
                    "This paper is already waiting for approval or approved for every section.");
        }
        if (sent.isEmpty()) {
            throw new BusinessRuleViolationException("MARKS_NOT_READY",
                    "Nothing was sent. " + String.join("; ", problems) + ".");
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("sent", sent);
        result.put("notSent", problems);
        result.put("message", "Sent for approval: " + String.join(", ", sent) + "."
                + (problems.isEmpty() ? "" : " Not sent: " + String.join("; ", problems) + "."));
        return result;
    }

    private void notifyFirst(UUID tenantId, UUID institutionId, UUID requestId, boolean ownClass, UUID classTeacher,
            UUID submitter, Map<String, Object> paper, String label) {
        String what = paper.get("subject_name") + " marks for " + label + " (" + paper.get("cycle_name") + ")";
        if (ownClass) {
            if (approvalNotifier != null) {
                approvalNotifier.notifyApprovers(tenantId, institutionId, STEP_PRINCIPAL, requestId,
                        ApprovalInboxService.SCHOOL_MARKS_PROCESS, 2, submitter);
            }
        } else if (inAppNotifier != null) {
            inAppNotifier.notify(tenantId, classTeacher, institutionId, "APPROVAL_WAITING",
                    "Marks to review: " + what,
                    "A teacher sent " + what + " for your review. Open Approvals to approve or send them back.",
                    "APPROVAL_REQUEST", requestId, submitter, "NORMAL", "approval-waiting-" + requestId + "-1-" + classTeacher);
        }
    }

    /** Papers the caller submitted that were sent back and not yet submitted again, newest first. */
    @Transactional(readOnly = true)
    public List<Map<String, Object>> sentBackToMe(UUID tenantId, TenantPrincipal actor) {
        return jdbc.queryForList("""
                SELECT ps.exam_paper_submission_id, ps.exam_schedule_id, es.exam_cycle_id, ec.cycle_name,
                       sub.subject_name, COALESCE(sc.class_name, sem.label) AS class_name, s.section_name,
                       ps.source, ps.decision_remark AS reason,
                       ps.decided_at, ua.display_name AS decided_by
                  FROM app.exam_paper_submission ps
                  JOIN app.exam_schedule es ON es.tenant_id = ps.tenant_id AND es.exam_schedule_id = ps.exam_schedule_id
                  JOIN app.exam_cycle ec ON ec.tenant_id = es.tenant_id AND ec.exam_cycle_id = es.exam_cycle_id
                  JOIN app.course_offering co ON co.tenant_id = es.tenant_id AND co.course_offering_id = es.course_offering_id
                  LEFT JOIN app.subject sub ON sub.tenant_id = co.tenant_id AND sub.subject_id = co.subject_id
                  JOIN app.section s ON s.tenant_id = ps.tenant_id AND s.section_id = ps.section_id
                  LEFT JOIN app.school_class sc ON sc.tenant_id = s.tenant_id AND sc.class_id = s.class_id
                  LEFT JOIN app.semester sem ON sem.tenant_id = s.tenant_id AND sem.semester_id = s.semester_id
                  LEFT JOIN app.user_account ua ON ua.tenant_id = ps.tenant_id AND ua.user_account_id = ps.decided_by_user_id
                 WHERE ps.tenant_id = ? AND ps.submitted_by_user_id = ? AND ps.status = 'REJECTED'
                   AND NOT EXISTS (SELECT 1 FROM app.exam_paper_submission newer
                                    WHERE newer.tenant_id = ps.tenant_id AND newer.exam_schedule_id = ps.exam_schedule_id
                                      AND newer.section_id = ps.section_id AND newer.created_at > ps.created_at)
                 ORDER BY ps.decided_at DESC
                """, tenantId, actor.userAccountId());
    }

    static String roleWords(String role) {
        return switch (role == null ? "" : role) {
            case STEP_CLASS_TEACHER -> "the class teacher";
            case STEP_PRINCIPAL -> "the Principal";
            default -> "an approver";
        };
    }
}
