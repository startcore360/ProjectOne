package com.edu360.api.academic;

import com.edu360.api.approval.ApprovalInboxService;
import com.edu360.api.approval.ApprovalNotifier;
import com.edu360.api.approval.StandaloneCollegeApprovalChain;
import com.edu360.api.approval.StandaloneSchoolApprovalChain.Holders;
import com.edu360.api.approval.StandaloneSchoolApprovalChain.Kind;
import com.edu360.api.approval.StandaloneSchoolApprovals;
import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.exception.BusinessRuleViolationException;
import com.edu360.api.exception.ResourceNotFoundException;
import com.edu360.api.exception.UnauthorizedException;
import com.edu360.api.rbac.PermissionEvaluatorService;
import com.edu360.api.rbac.RbacPrincipal;
import com.edu360.api.rbac.RbacScope;
import com.edu360.api.rbac.RbacTarget;
import com.edu360.api.rbac.ScopeType;
import com.edu360.api.selfservice.InAppNotifier;
import com.edu360.api.tenant.StandaloneCollegePolicy;
import com.edu360.api.tenant.TenantContext;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * WHAT: the college marks approval chain (UD-47, D1 Part II §7.1, AP-04): Faculty sends a paper, the Head of
 * Department approves it, then the Principal (College), or in a standalone college with no active Principal the next
 * post of its ladder: Management, else the Governing Body Approver (NB-17). One request per section, process MARKS_COLLEGE. Outside marks
 * uploaded by the Examination Clerk (MARKS_EXTERNAL, EX-01) use the same two steps.
 *
 * HOW: the department is the one that owns the paper: semester -> program year -> program -> department. The HOD step
 * is recorded as SKIPPED, with the reason, when the sender is that HOD, when the department has no HOD, or when the
 * only HOD is also the only Principal (one person never decides two steps). The final decision is applied by
 * {@link CollegeMarksApprovalOutcomeHandler}.
 *
 * WHY separate from {@link SchoolMarksSubmissionService}: the school chain must stay exactly as it is.
 * Marks already with an outside examiner (MODERATION_PENDING) finish the old way first; a section with such marks
 * cannot be sent, because an approved section is closed for good.
 */
@Service
public class CollegeMarksSubmissionService {
    static final String STEP_HOD = "HEAD_OF_DEPARTMENT";
    static final String STEP_PRINCIPAL = "PRINCIPAL_COLLEGE";
    static final String SKIP_SENT_BY_HOD = "The Head of Department sent these marks, so the Head of Department step is skipped.";
    static final String SKIP_NO_HOD = "This department has no Head of Department, so the Head of Department step is skipped.";
    static final String SKIP_SAME_PERSON =
            "The Head of Department is also the only Principal, so the Head of Department step is skipped.";
    static final String SKIP_SAME_PERSON_NO_PRINCIPAL =
            "The Head of Department is also the only person who can give the final approval, so the Head of Department step is skipped.";

    private final JdbcTemplate jdbc;
    private final PermissionEvaluatorService permissions;
    private ApprovalNotifier approvalNotifier;
    private InAppNotifier inAppNotifier;
    private StandaloneCollegePolicy standaloneCollege;

    public CollegeMarksSubmissionService(JdbcTemplate jdbc, PermissionEvaluatorService permissions) {
        this.jdbc = jdbc;
        this.permissions = permissions;
    }

    @Autowired(required = false)
    public void setApprovalNotifier(ApprovalNotifier approvalNotifier) { this.approvalNotifier = approvalNotifier; }

    @Autowired(required = false)
    public void setInAppNotifier(InAppNotifier inAppNotifier) { this.inAppNotifier = inAppNotifier; }

    @Autowired(required = false)
    public void setStandaloneCollegePolicy(StandaloneCollegePolicy policy) { this.standaloneCollege = policy; }

    /** One college exam paper and the department that owns it. */
    record Paper(UUID scheduleId, UUID institutionId, String institutionType, UUID offeringId, UUID semesterId,
                 UUID sessionId, UUID departmentId, UUID patternId, java.time.LocalDate examDate,
                 java.math.BigDecimal maxMarks, String subject, String semester, String cycle) {
        String label(String sectionName) { return (semester == null ? "" : semester + "-") + sectionName; }
    }

    /** One section of the paper's semester that has current students. */
    record Section(UUID id, String name, int students, int missing, int approved, int withExaminer, int rejected) {}

    Paper paper(UUID tenantId, UUID scheduleId) {
        List<Paper> rows = jdbc.query("""
                SELECT es.exam_schedule_id, co.institution_id, i.institution_type, co.course_offering_id, co.semester_id,
                       co.academic_session_id, pr.department_id, es.exam_pattern_id, es.exam_date, es.max_marks,
                       sub.subject_name, sem.label, ec.cycle_name
                  FROM app.exam_schedule es
                  JOIN app.exam_cycle ec ON ec.tenant_id = es.tenant_id AND ec.exam_cycle_id = es.exam_cycle_id
                  JOIN app.course_offering co ON co.tenant_id = es.tenant_id AND co.course_offering_id = es.course_offering_id
                  JOIN app.institution i ON i.tenant_id = co.tenant_id AND i.institution_id = co.institution_id
                  LEFT JOIN app.subject sub ON sub.tenant_id = co.tenant_id AND sub.subject_id = co.subject_id
                  LEFT JOIN app.semester sem ON sem.tenant_id = co.tenant_id AND sem.semester_id = co.semester_id
                  LEFT JOIN app.program_year py ON py.tenant_id = sem.tenant_id AND py.program_year_id = sem.program_year_id
                  LEFT JOIN app.program pr ON pr.tenant_id = py.tenant_id AND pr.program_id = py.program_id
                 WHERE es.tenant_id = ? AND es.exam_schedule_id = ?
                """, (rs, n) -> new Paper(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3),
                rs.getObject(4, UUID.class), rs.getObject(5, UUID.class), rs.getObject(6, UUID.class),
                rs.getObject(7, UUID.class), rs.getObject(8, UUID.class), rs.getObject(9, java.time.LocalDate.class),
                rs.getBigDecimal(10), rs.getString(11), rs.getString(12), rs.getString(13)), tenantId, scheduleId);
        if (rows.isEmpty()) throw new ResourceNotFoundException("Exam paper not found.");
        return rows.get(0);
    }

    List<Section> sections(UUID tenantId, Paper paper) {
        return jdbc.query("""
                SELECT s.section_id, s.section_name, count(*) AS students,
                       count(*) FILTER (WHERE em.exam_mark_id IS NULL) AS missing,
                       count(*) FILTER (WHERE em.status = 'APPROVED') AS approved,
                       count(*) FILTER (WHERE em.status NOT IN ('ENTERED','REJECTED','APPROVED')) AS with_examiner,
                       count(*) FILTER (WHERE em.status = 'REJECTED') AS rejected
                  FROM app.section s
                  JOIN app.student_enrollment e ON e.tenant_id = s.tenant_id AND e.institution_id = s.institution_id
                   AND e.section_id = s.section_id AND e.academic_session_id = ?
                   AND e.outcome = 'IN_PROGRESS' AND e.ended_on IS NULL
                  JOIN app.student_profile sp ON sp.tenant_id = e.tenant_id AND sp.institution_id = e.institution_id
                   AND sp.student_profile_id = e.student_profile_id AND sp.status = 'ACTIVE'
                  LEFT JOIN app.exam_mark em ON em.tenant_id = e.tenant_id AND em.exam_schedule_id = ?
                   AND em.student_profile_id = e.student_profile_id
                 WHERE s.tenant_id = ? AND s.institution_id = ? AND s.semester_id = ?
                 GROUP BY s.section_id, s.section_name
                 ORDER BY s.section_name
                """, (rs, n) -> new Section(rs.getObject(1, UUID.class), rs.getString(2), rs.getInt(3), rs.getInt(4),
                rs.getInt(5), rs.getInt(6), rs.getInt(7)), paper.sessionId(), paper.scheduleId(), tenantId,
                paper.institutionId(), paper.semesterId());
    }

    /** The latest submission of a paper for a section (any status), or null. */
    Map<String, Object> latest(UUID tenantId, UUID scheduleId, UUID sectionId) {
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT ps.status, ps.source, ps.decision_remark,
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

    /**
     * The scope of the caller's own role in this institution. A department role (HOD, Faculty) is checked at its own
     * department; which papers they may send is decided by their subject allocation, not by the paper's department.
     */
    RbacScope callerScope(RbacPrincipal caller, UUID institutionId) {
        RbacScope own = permissions.ownScope(caller);
        return own != null && own.scopeType() == ScopeType.DEPARTMENT && institutionId.equals(own.institutionId())
                ? own : permissions.targetScope(caller, institutionId, null);
    }

    private boolean can(RbacPrincipal caller, String action, RbacScope scope) {
        return permissions.can(caller, action, scope, RbacTarget.NONE).allowed();
    }

    /** Where each section stands. A teacher sees the sections they teach; the exam office and the Principal see them all. */
    @Transactional(readOnly = true)
    public Map<String, Object> status(UUID tenantId, TenantPrincipal actor, UUID scheduleId) {
        Paper paper = paper(tenantId, scheduleId);
        RbacPrincipal caller = new RbacPrincipal(tenantId, actor.userAccountId());
        RbacScope scope = callerScope(caller, paper.institutionId());
        boolean examOffice = can(caller, "MARKS_EXTERNAL_UPLOAD", scope) || can(caller, "EXAM_SCHEDULE_INTERNAL", scope)
                || can(caller, "MARKS_APPROVE_PRINCIPAL", scope);
        if (!examOffice) permissions.authorize(caller, "MARKS_ENTER", scope, RbacTarget.NONE);
        Set<UUID> taught = examOffice ? null
                : TaughtSections.of(jdbc, tenantId, actor.userAccountId(), paper.offeringId());
        List<Map<String, Object>> out = new ArrayList<>();
        for (Section section : sections(tenantId, paper)) {
            if (taught != null && !taught.contains(section.id())) continue;
            Map<String, Object> last = latest(tenantId, scheduleId, section.id());
            String status = last == null || "CANCELLED".equals(last.get("status")) ? "NOT_SUBMITTED" : String.valueOf(last.get("status"));
            if (section.approved() == section.students()) status = "APPROVED"; // finished the old way
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("sectionId", section.id());
            row.put("sectionLabel", paper.label(section.name()));
            row.put("students", section.students());
            row.put("missingMarks", section.missing());
            row.put("withExaminer", section.withExaminer());
            row.put("status", status);
            row.put("source", last == null ? null : last.get("source"));
            row.put("waitingFor", "SUBMITTED".equals(status) ? roleWords(String.valueOf(last.get("waiting_role"))) : null);
            row.put("reason", "REJECTED".equals(status) ? last.get("decision_remark") : null);
            out.add(row);
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("examScheduleId", scheduleId);
        result.put("school", false);
        result.put("sections", out);
        return result;
    }

    /** Send a paper: one MARKS_COLLEGE request per complete section the caller teaches. */
    @Transactional
    public Map<String, Object> submit(UUID tenantId, TenantPrincipal actor, UUID scheduleId) {
        Paper paper = paper(tenantId, scheduleId);
        requireCollege(paper);
        UUID me = actor.userAccountId();
        RbacPrincipal caller = new RbacPrincipal(tenantId, me);
        permissions.authorize(caller, "MARKS_SUBMIT", callerScope(caller, paper.institutionId()), RbacTarget.NONE);
        Set<UUID> taught = TaughtSections.of(jdbc, tenantId, me, paper.offeringId());
        if (taught.isEmpty()) {
            throw new BusinessRuleViolationException("MARKS_SUBJECT_NOT_ALLOCATED",
                    "You can only submit marks for a subject you are allocated to teach.");
        }
        String role = activeRole();
        lock(tenantId, scheduleId);
        Chain chain = chain(tenantId, paper, me);
        List<Section> sections = sections(tenantId, paper).stream().filter(s -> taught.contains(s.id())).toList();
        if (sections.isEmpty()) {
            throw new BusinessRuleViolationException("MARKS_SECTION_NOT_TAUGHT",
                    "You do not teach this subject to any section with current students, so there are no marks to send.");
        }
        List<String> sent = new ArrayList<>();
        List<String> problems = new ArrayList<>();
        for (Section section : sections) {
            Map<String, Object> last = latest(tenantId, scheduleId, section.id());
            if (closed(last) || section.approved() == section.students()) continue;
            String label = paper.label(section.name());
            if (section.missing() > 0) {
                problems.add(label + ": " + section.missing() + (section.missing() == 1 ? " student has" : " students have") + " no mark yet");
            } else if (section.withExaminer() > 0) {
                problems.add(label + ": " + section.withExaminer() + (section.withExaminer() == 1 ? " mark is" : " marks are")
                        + " still with the external examiner. Send this section when the examiner has finished");
            } else if (last != null && "EXTERNAL".equals(last.get("source")) && "REJECTED".equals(last.get("status")) && section.rejected() > 0) {
                problems.add(label + ": the outside marks were sent back. The Examination Clerk must upload them again, or enter every mark here first");
            } else {
                create(tenantId, paper, section, me, role, chain, ApprovalInboxService.COLLEGE_MARKS_PROCESS, null);
                sent.add(label + " (" + chain.route() + ")");
            }
        }
        if (sent.isEmpty() && problems.isEmpty()) {
            throw new BusinessRuleViolationException("MARKS_ALREADY_SUBMITTED",
                    "This paper is already waiting for approval or approved for every section.");
        }
        if (sent.isEmpty()) {
            throw new BusinessRuleViolationException("MARKS_NOT_READY", "Nothing was sent. " + String.join("; ", problems) + ".");
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("sent", sent);
        result.put("notSent", problems);
        result.put("message", "Sent for approval: " + String.join(", ", sent) + "."
                + (problems.isEmpty() ? "" : " Not sent: " + String.join("; ", problems) + "."));
        return result;
    }

    static boolean closed(Map<String, Object> last) {
        return last != null && List.of("SUBMITTED", "APPROVED").contains(String.valueOf(last.get("status")));
    }

    static void requireCollege(Paper paper) {
        if (!"COLLEGE".equals(paper.institutionType()) || paper.semesterId() == null) {
            throw new BusinessRuleViolationException("MARKS_COLLEGE_ONLY", "This is only for a college paper.");
        }
    }

    static String activeRole() {
        String role = TenantContext.isSet() ? TenantContext.currentActiveRoleCode() : null;
        if (role == null || role.isBlank()) {
            throw new BusinessRuleViolationException("ACTIVE_ROLE_REQUIRED", "Select your active role before sending marks for approval.");
        }
        return role;
    }

    /** Two people sending the same paper at once: the second waits, then sees it is already sent. */
    void lock(UUID tenantId, UUID scheduleId) {
        jdbc.queryForList("SELECT exam_schedule_id FROM app.exam_schedule WHERE tenant_id = ? AND exam_schedule_id = ? FOR UPDATE",
                tenantId, scheduleId);
    }

    /** Who approves: the department's HODs (empty with a reason when that step is skipped), then the final approver's role. */
    record Chain(List<UUID> hods, String skipReason, String finalRole) {
        /** "to the Head of Department, then the Principal" */
        String route() {
            return "to " + (skipReason == null ? roleWords(STEP_HOD) + ", then " : "") + roleWords(finalRole);
        }
    }

    Chain chain(UUID tenantId, Paper paper, UUID sender) {
        String finalRole = STEP_PRINCIPAL;
        List<UUID> principals = holders(tenantId, STEP_PRINCIPAL, paper.institutionId(), null);
        List<UUID> deciders = without(sender, principals);
        if (principals.isEmpty() && standaloneCollege != null && standaloneCollege.isStandaloneCollege(tenantId)) {
            List<UUID> management = without(sender, holders(tenantId, StandaloneCollegeApprovalChain.MANAGEMENT, paper.institutionId(), null));
            List<UUID> governingBody = without(sender, holders(tenantId, StandaloneCollegeApprovalChain.GOVERNING_BODY, paper.institutionId(), null));
            List<String> ladder = StandaloneCollegeApprovalChain.steps(Kind.RECORDS,
                    TenantContext.isSet() ? TenantContext.currentActiveRoleCode() : null,
                    new Holders(false, false, !management.isEmpty(), !governingBody.isEmpty()));
            if (ladder.isEmpty()) {
                throw new BusinessRuleViolationException("NO_APPROVER_AVAILABLE",
                        "Nobody is set up to approve these marks yet. Ask the Admin to add a Principal or a Management person, then try again.");
            }
            finalRole = ladder.get(0);
            deciders = StandaloneCollegeApprovalChain.MANAGEMENT.equals(finalRole) ? management : governingBody;
        }
        if (deciders.isEmpty()) {
            throw new BusinessRuleViolationException("NO_APPROVER_AVAILABLE",
                    "Nobody is set up as Principal to approve marks yet. Ask the Admin to add a Principal, then try again.");
        }
        List<UUID> hods = paper.departmentId() == null ? List.of()
                : holders(tenantId, STEP_HOD, paper.institutionId(), paper.departmentId());
        if (hods.isEmpty()) return new Chain(List.of(), SKIP_NO_HOD, finalRole);
        if (hods.contains(sender)) return new Chain(List.of(), SKIP_SENT_BY_HOD, finalRole);
        if (hods.size() == 1 && hods.equals(deciders)) {
            return new Chain(List.of(), STEP_PRINCIPAL.equals(finalRole) ? SKIP_SAME_PERSON : SKIP_SAME_PERSON_NO_PRINCIPAL, finalRole);
        }
        return new Chain(hods, null, finalRole);
    }

    /** Nobody approves marks they sent. */
    private static List<UUID> without(UUID sender, List<UUID> people) {
        return people.stream().filter(id -> !id.equals(sender)).toList();
    }

    /** Active holders of a role: of one department, or of the whole institution (or tenant) when department is null. */
    private List<UUID> holders(UUID tenantId, String roleCode, UUID institutionId, UUID departmentId) {
        return jdbc.query("""
                SELECT DISTINCT ura.user_account_id
                  FROM app.user_role_assignment ura
                  JOIN app.role_definition rd ON rd.tenant_id = ura.tenant_id AND rd.role_definition_id = ura.role_definition_id
                  JOIN app.user_account ua ON ua.tenant_id = ura.tenant_id AND ua.user_account_id = ura.user_account_id
                 WHERE ura.tenant_id = ? AND rd.role_code = ? AND ura.status = 'ACTIVE' AND rd.status = 'ACTIVE' AND ua.status = 'ACTIVE'
                   AND ura.effective_from <= now() AND (ura.effective_to IS NULL OR ura.effective_to > now())
                   AND CASE WHEN ?::uuid IS NULL THEN ura.scope_type = 'TENANT' OR (ura.scope_type = 'INSTITUTION' AND ura.institution_id = ?)
                            ELSE ura.scope_type = 'DEPARTMENT' AND ura.institution_id = ? AND ura.department_id = ?::uuid END
                """, (rs, n) -> rs.getObject(1, UUID.class), tenantId, roleCode, departmentId, institutionId, institutionId, departmentId);
    }

    /** Writes the request, its two steps and the submission, then tells the first approver. */
    void create(UUID tenantId, Paper paper, Section section, UUID sender, String role, Chain chain, String process, String sourceFile) {
        UUID requestId = UUID.randomUUID();
        UUID submissionId = UUID.randomUUID();
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        boolean skipHod = chain.skipReason() != null;
        jdbc.update("""
                INSERT INTO app.approval_request
                  (tenant_id,approval_request_id,institution_id,process_code,subject_type,subject_id,
                   requested_by_user_id,requester_active_role,status,current_step_no,created_at,created_by,
                   updated_at,updated_by,row_version)
                VALUES (?,?,?,?,?,?,?,?,'PENDING',?,?,?,?,?,1)
                """, tenantId, requestId, paper.institutionId(), process, SchoolMarksSubmissionService.SUBJECT_TYPE,
                submissionId, sender, role, skipHod ? 2 : 1, now, sender, now, sender);
        jdbc.update("""
                INSERT INTO app.approval_step (tenant_id,approval_step_id,approval_request_id,step_no,approver_role_code,
                  decision,skip_reason,decided_at,created_at,created_by,updated_at,updated_by,row_version)
                VALUES (?,?,?,1,?,?,?,?,?,?,?,?,1)
                """, tenantId, UUID.randomUUID(), requestId, STEP_HOD, skipHod ? "SKIPPED" : "PENDING", chain.skipReason(),
                skipHod ? now : null, now, sender, now, sender);
        jdbc.update("""
                INSERT INTO app.approval_step (tenant_id,approval_step_id,approval_request_id,step_no,approver_role_code,
                  decision,created_at,created_by,updated_at,updated_by,row_version)
                VALUES (?,?,?,2,?,'PENDING',?,?,?,?,1)
                """, tenantId, UUID.randomUUID(), requestId, chain.finalRole(), now, sender, now, sender);
        jdbc.update("""
                INSERT INTO app.exam_paper_submission (tenant_id,exam_paper_submission_id,institution_id,exam_schedule_id,
                  section_id,approval_request_id,submitted_by_user_id,status,source,source_file_name,
                  created_at,created_by,updated_at,updated_by,row_version)
                VALUES (?,?,?,?,?,?,?,'SUBMITTED',?,?,?,?,?,?,1)
                """, tenantId, submissionId, paper.institutionId(), paper.scheduleId(), section.id(), requestId, sender,
                sourceFile == null ? "TEACHER" : "EXTERNAL", sourceFile, now, sender, now, sender);
        if (skipHod) {
            if (approvalNotifier != null) {
                approvalNotifier.notifyApprovers(tenantId, paper.institutionId(), chain.finalRole(), requestId, process, 2, sender);
            }
        } else if (inAppNotifier != null) {
            String what = paper.subject() + " marks for " + paper.label(section.name()) + " (" + paper.cycle() + ")";
            for (UUID hod : chain.hods()) {
                inAppNotifier.notify(tenantId, hod, paper.institutionId(), "APPROVAL_WAITING", "Marks to approve: " + what,
                        what + " need your decision. Open Approvals to approve or send them back.",
                        "APPROVAL_REQUEST", requestId, sender, "HIGH", "approval-waiting-" + requestId + "-1-" + hod);
            }
        }
    }

    /** UD-47: new college marks go to the HOD and the final approver, so the old first step to an examiner is closed. */
    @Transactional(readOnly = true)
    public void requireOldPathAllowed(UUID tenantId, UUID markId) {
        Integer college = jdbc.queryForObject("""
                SELECT count(*) FROM app.exam_mark em
                  JOIN app.exam_schedule es ON es.tenant_id = em.tenant_id AND es.exam_schedule_id = em.exam_schedule_id
                  JOIN app.course_offering co ON co.tenant_id = es.tenant_id AND co.course_offering_id = es.course_offering_id
                  JOIN app.institution i ON i.tenant_id = co.tenant_id AND i.institution_id = co.institution_id
                 WHERE em.tenant_id = ? AND em.exam_mark_id = ? AND i.institution_type = 'COLLEGE'
                """, Integer.class, tenantId, markId);
        if (college != null && college > 0) {
            throw new BusinessRuleViolationException("MARKS_APPROVE_IN_APPROVALS",
                    "College marks are now approved paper by paper. Send the paper for approval. It goes to the Head of Department, then the Principal or the person who approves when there is no Principal.");
        }
    }

    /** Marks sent to the caller as external examiner before the new chain, still waiting for their check. */
    @Transactional(readOnly = true)
    public List<Map<String, Object>> waitingForMyCheck(UUID tenantId, TenantPrincipal actor) {
        if (actor.userType() == com.edu360.api.identity.UserType.STUDENT || actor.userType() == com.edu360.api.identity.UserType.GUARDIAN) {
            throw new UnauthorizedException("This page is for staff.");
        }
        return jdbc.queryForList("""
                SELECT em.exam_mark_id, em.marks_obtained, em.is_absent, es.max_marks, sub.subject_name, ec.cycle_name,
                       sp.full_name AS student_name, sp.student_code
                  FROM app.exam_mark em
                  JOIN app.exam_schedule es ON es.tenant_id = em.tenant_id AND es.exam_schedule_id = em.exam_schedule_id
                  JOIN app.exam_cycle ec ON ec.tenant_id = es.tenant_id AND ec.exam_cycle_id = es.exam_cycle_id
                  JOIN app.course_offering co ON co.tenant_id = es.tenant_id AND co.course_offering_id = es.course_offering_id
                  LEFT JOIN app.subject sub ON sub.tenant_id = co.tenant_id AND sub.subject_id = co.subject_id
                  JOIN app.student_profile sp ON sp.tenant_id = em.tenant_id AND sp.student_profile_id = em.student_profile_id
                 WHERE em.tenant_id = ? AND em.external_examiner_user_id = ? AND em.status = 'MODERATION_PENDING'
                 ORDER BY ec.start_date, sub.subject_name, sp.full_name LIMIT 500
                """, tenantId, actor.userAccountId());
    }

    static String roleWords(String role) {
        return STEP_HOD.equals(role) ? "the Head of Department" : StandaloneSchoolApprovals.roleWords(role);
    }
}
