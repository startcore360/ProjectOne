package com.edu360.api.studentleave;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.edu360.api.approval.ApprovalNotifier;
import com.edu360.api.approval.ApprovalRequest;
import com.edu360.api.approval.ApprovalRequestId;
import com.edu360.api.approval.ApprovalRequestRepository;
import com.edu360.api.approval.ApprovalStep;
import com.edu360.api.approval.ApprovalStepId;
import com.edu360.api.approval.ApprovalStepRepository;
import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.exception.BusinessRuleViolationException;
import com.edu360.api.exception.ResourceNotFoundException;
import com.edu360.api.rbac.PermissionEvaluatorService;
import com.edu360.api.rbac.RbacPrincipal;
import com.edu360.api.rbac.RbacScope;
import com.edu360.api.rbac.RbacTarget;
import com.edu360.api.studentleave.dto.LeaveApplicantResponse;
import com.edu360.api.studentleave.dto.StudentLeaveCancelRequest;
import com.edu360.api.studentleave.dto.StudentLeaveCreateRequest;
import com.edu360.api.studentleave.dto.StudentLeaveResponse;
import com.edu360.api.tenant.TenantContext;

/**
 * WHAT: student leave for colleges and schools - who may apply, applying, the requester's list and cancel.
 *
 * HOW: a college student applies for themself; a parent who is the PRIMARY guardian (ACTIVE link) applies for
 * a child with an IN_PROGRESS enrolment, college or school. A school student applies for nobody: the school
 * student role does not hold STUDENT_LEAVE_APPLY (D3). The request is one app.leave_request row (audience
 * STUDENT leave type) plus one approval request whose steps come from {@link StudentLeaveChain}, counted in
 * school days (app.fn_student_leave_school_days: weekly-off days and holidays are not counted). The final
 * decision is applied by {@link StudentLeaveApprovalOutcomeHandler}.
 *
 * WHY the student/guardian check is done here and not by the evaluator alone: STUDENT_LEAVE_APPLY says the
 * caller may apply at all; whether this enrolment is theirs is a data question the evaluator cannot answer.
 */
@Service
public class StudentLeaveService {

    static final String APPLY_ACTION = "STUDENT_LEAVE_APPLY";
    static final String CANCEL_ACTION = "LEAVE_CANCEL_OWN";

    private final JdbcTemplate jdbc;
    private final PermissionEvaluatorService permissions;
    private final ApprovalRequestRepository approvalRequests;
    private final ApprovalStepRepository approvalSteps;

    @Autowired(required = false)
    private ApprovalNotifier notifier;

    public StudentLeaveService(JdbcTemplate jdbc, PermissionEvaluatorService permissions,
            ApprovalRequestRepository approvalRequests, ApprovalStepRepository approvalSteps) {
        this.jdbc = Objects.requireNonNull(jdbc);
        this.permissions = Objects.requireNonNull(permissions);
        this.approvalRequests = Objects.requireNonNull(approvalRequests);
        this.approvalSteps = Objects.requireNonNull(approvalSteps);
    }

    void setNotifier(ApprovalNotifier notifier) {
        this.notifier = notifier;
    }

    // ------------------------------------------------------------------ applicants

    /** The students this caller may apply for; empty when the caller's active role cannot apply. */
    @Transactional(readOnly = true)
    public List<LeaveApplicantResponse> applicants(UUID tenantId, TenantPrincipal principal) {
        RbacPrincipal rbac = new RbacPrincipal(tenantId, principal.userAccountId());
        RbacScope own = permissions.ownScope(rbac);
        if (!permissions.can(rbac, APPLY_ACTION, own, RbacTarget.NONE).allowed()) {
            return List.of();
        }
        UUID onlyInstitution = own.institutionId();
        return jdbc.query(APPLICANTS_SQL, APPLICANT_MAPPER,
                        tenantId, principal.userAccountId(), tenantId, principal.userAccountId(), tenantId)
                .stream()
                .filter(a -> onlyInstitution == null || onlyInstitution.equals(a.institutionId()))
                .toList();
    }

    static final String SECTION_LABEL = """
            COALESCE(sc.class_name || '-' || sec.section_name,
                     NULLIF(concat_ws(' · ', pr.program_name, sm.label, sec.section_name), ''), 'Section')""";

    static final String SECTION_JOINS = """
              LEFT JOIN app.section sec ON sec.tenant_id=e.tenant_id AND sec.section_id=e.section_id
              LEFT JOIN app.school_class sc ON sc.tenant_id=sec.tenant_id AND sc.class_id=sec.class_id
              LEFT JOIN app.semester sm ON sm.tenant_id=sec.tenant_id AND sm.semester_id=sec.semester_id
              LEFT JOIN app.program_year py ON py.tenant_id=sm.tenant_id AND py.program_year_id=sm.program_year_id
              LEFT JOIN app.program pr ON pr.tenant_id=py.tenant_id AND pr.program_id=py.program_id
            """;

    /**
     * Self rows only for a college student; child rows for a PRIMARY guardian with an ACTIVE link. Only an
     * ACTIVE student with an IN_PROGRESS, not ended enrolment is listed.
     */
    static final String APPLICANTS_SQL = """
            WITH who AS (
              SELECT sp.student_profile_id, true AS self
                FROM app.student_profile sp WHERE sp.tenant_id=? AND sp.user_account_id=?
              UNION
              SELECT l.student_profile_id, false
                FROM app.student_guardian_link l
                JOIN app.guardian_profile g ON g.tenant_id=l.tenant_id AND g.guardian_profile_id=l.guardian_profile_id
               WHERE l.tenant_id=? AND g.user_account_id=? AND l.status='ACTIVE' AND l.is_primary
            )
            SELECT * FROM (
            SELECT DISTINCT ON (e.enrollment_id)
                   sp.student_profile_id, e.enrollment_id, sp.full_name, %s AS section_label,
                   e.institution_id, i.institution_type
              FROM who
              JOIN app.student_profile sp ON sp.tenant_id=? AND sp.student_profile_id=who.student_profile_id
                   AND sp.status='ACTIVE'
              JOIN app.student_enrollment e ON e.tenant_id=sp.tenant_id AND e.student_profile_id=sp.student_profile_id
                   AND e.outcome='IN_PROGRESS' AND e.ended_on IS NULL
              JOIN app.institution i ON i.tenant_id=e.tenant_id AND i.institution_id=e.institution_id
            %s
             WHERE (NOT who.self OR i.institution_type='COLLEGE')
             ORDER BY e.enrollment_id, who.self DESC
            ) applicants ORDER BY full_name, enrollment_id
            """.formatted(SECTION_LABEL, SECTION_JOINS);

    private static final RowMapper<LeaveApplicantResponse> APPLICANT_MAPPER = (rs, n) -> new LeaveApplicantResponse(
            rs.getObject("student_profile_id", UUID.class), rs.getObject("enrollment_id", UUID.class),
            rs.getString("full_name"), rs.getString("section_label"), rs.getObject("institution_id", UUID.class),
            rs.getString("institution_type"));

    // ------------------------------------------------------------------ apply

    @Transactional
    public StudentLeaveResponse apply(UUID tenantId, TenantPrincipal principal, StudentLeaveCreateRequest request) {
        return apply(tenantId, principal, request, LocalDate.now());
    }

    StudentLeaveResponse apply(UUID tenantId, TenantPrincipal principal, StudentLeaveCreateRequest request, LocalDate today) {
        Objects.requireNonNull(request, "request");
        UUID userId = principal.userAccountId();
        String unit = request.unit() == null ? "FULL_DAY" : request.unit().trim().toUpperCase(java.util.Locale.ROOT);
        String reason = request.reason() == null ? "" : request.reason().trim();
        validate(request, unit, reason, today);

        RbacPrincipal rbac = new RbacPrincipal(tenantId, userId);
        permissions.authorize(rbac, APPLY_ACTION, permissions.ownScope(rbac), RbacTarget.NONE);
        LeaveApplicantResponse applicant = applicantFor(tenantId, principal, request.enrollmentId());
        UUID institutionId = applicant.institutionId();
        String activeRole = TenantContext.isSet() ? TenantContext.currentActiveRoleCode() : null;
        if (activeRole == null || activeRole.isBlank()) {
            throw new BusinessRuleViolationException("ACTIVE_ROLE_REQUIRED", "Choose your role before applying for leave.");
        }

        Integer schoolDays = jdbc.queryForObject("SELECT app.fn_student_leave_school_days(?,?,?,?)", Integer.class,
                tenantId, institutionId, request.fromDate(), request.toDate());
        if (schoolDays == null || schoolDays == 0) {
            throw new BusinessRuleViolationException("NO_SCHOOL_DAYS",
                    "These dates are all holidays or weekly off days. Choose at least one working day.", "fromDate");
        }
        BigDecimal days = "HALF_DAY".equals(unit) ? new BigDecimal("0.5") : BigDecimal.valueOf(schoolDays);
        String halfDayPart = "HALF_DAY".equals(unit)
                ? (request.halfDayPart() == null ? "FIRST_HALF" : request.halfDayPart()) : null;
        assertNoOverlap(tenantId, request.enrollmentId(), request.fromDate(), request.toDate(), unit, halfDayPart);
        if (request.documentFileId() != null) {
            assertDocument(tenantId, userId, institutionId, request.documentFileId());
        }
        UUID leaveTypeId = studentLeaveType(tenantId, institutionId, userId);

        String process = StudentLeaveChain.processFor(applicant.institutionType());
        List<StudentLeaveChain.Step> steps = StudentLeaveChain.build(applicant.institutionType(), days,
                posts(tenantId, institutionId, request.enrollmentId(), applicant.institutionType()), userId);

        UUID leaveId = UUID.randomUUID();
        UUID approvalId = UUID.randomUUID();
        ApprovalRequest approval = ApprovalRequest.builder()
                .id(new ApprovalRequestId(tenantId, approvalId))
                .institutionId(institutionId)
                .processCode(process)
                .subjectType("LEAVE_REQUEST")
                .subjectId(leaveId)
                .requestedByUserId(userId)
                .requesterActiveRole(activeRole)
                .status("PENDING")
                .currentStepNo((short) 1)
                .createdBy(userId).updatedBy(userId).build();
        approvalRequests.saveAndFlush(approval);
        short stepNo = 1;
        ApprovalStep first = null;
        for (StudentLeaveChain.Step spec : steps) {
            ApprovalStep step = ApprovalStep.builder()
                    .id(new ApprovalStepId(tenantId, UUID.randomUUID()))
                    .approvalRequestId(approvalId).stepNo(stepNo++)
                    .approverRoleCode(spec.roleCode()).approverUserId(spec.userId())
                    .decision("PENDING").createdBy(userId).updatedBy(userId).build();
            approvalSteps.saveAndFlush(step);
            if (first == null) first = step;
        }
        try {
            jdbc.update("""
                    INSERT INTO app.leave_request
                      (tenant_id,leave_request_id,institution_id,requested_by_user_id,for_enrollment_id,
                       leave_type_id,unit,half_day_part,start_date,end_date,reason,document_file_id,days_counted,
                       process_code,approval_request_id,status,submitted_at,created_by,updated_by)
                    VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,'PENDING',now(),?,?)
                    """, tenantId, leaveId, institutionId, userId, request.enrollmentId(), leaveTypeId, unit, halfDayPart,
                    request.fromDate(), request.toDate(), reason, request.documentFileId(), days, process, approvalId,
                    userId, userId);
        } catch (DataIntegrityViolationException ex) {
            if (String.valueOf(ex.getMessage()).contains("ex_leave_full_day_overlap")) {
                throw overlap();
            }
            throw ex;
        }
        if (notifier != null && first != null) {
            notifier.notifyStep(tenantId, approval, first);
        }
        return read(tenantId, leaveId);
    }

    static void validate(StudentLeaveCreateRequest request, String unit, String reason, LocalDate today) {
        if (request.enrollmentId() == null) {
            throw new BusinessRuleViolationException("STUDENT_REQUIRED", "Choose the student.", "enrollmentId");
        }
        if (request.fromDate() == null) {
            throw new BusinessRuleViolationException("FROM_DATE_REQUIRED", "Choose the first day of leave.", "fromDate");
        }
        if (request.toDate() == null) {
            throw new BusinessRuleViolationException("TO_DATE_REQUIRED", "Choose the last day of leave.", "toDate");
        }
        if (!"FULL_DAY".equals(unit) && !"HALF_DAY".equals(unit)) {
            throw new BusinessRuleViolationException("INVALID_LEAVE_UNIT", "Choose full day or half day.", "unit");
        }
        if (request.toDate().isBefore(request.fromDate())) {
            throw new BusinessRuleViolationException("INVALID_LEAVE_DATES",
                    "The last day cannot be before the first day.", "toDate");
        }
        if ("HALF_DAY".equals(unit) && !request.fromDate().equals(request.toDate())) {
            throw new BusinessRuleViolationException("HALF_DAY_SINGLE_DATE",
                    "A half day leave must be for one date. Make the first and last day the same.", "toDate");
        }
        if (request.toDate().isBefore(today)) {
            throw new BusinessRuleViolationException("LEAVE_IN_PAST",
                    "Leave cannot be applied only for past dates. The last day must be today or later.", "toDate");
        }
        if (reason.length() < 5 || reason.length() > 500) {
            throw new BusinessRuleViolationException("INVALID_LEAVE_REASON", "Write a reason of 5 to 500 characters.", "reason");
        }
    }

    private LeaveApplicantResponse applicantFor(UUID tenantId, TenantPrincipal principal, UUID enrollmentId) {
        return applicants(tenantId, principal).stream()
                .filter(a -> a.enrollmentId().equals(enrollmentId))
                .findFirst()
                .orElseThrow(() -> new ResourceNotFoundException(
                        "This student is not linked to your account, or is not currently enrolled."));
    }

    private void assertNoOverlap(UUID tenantId, UUID enrollmentId, LocalDate from, LocalDate to, String unit, String part) {
        Integer overlaps = jdbc.queryForObject("""
                SELECT count(*) FROM app.leave_request
                 WHERE tenant_id=? AND for_enrollment_id=? AND status IN ('PENDING','APPROVED','BLOCKED')
                   AND start_date<=? AND end_date>=?
                   AND NOT (unit='HALF_DAY' AND ?::text='HALF_DAY' AND start_date=? AND half_day_part IS DISTINCT FROM ?::text)
                """, Integer.class, tenantId, enrollmentId, to, from, unit, from, part);
        if (overlaps != null && overlaps > 0) {
            throw overlap();
        }
    }

    private static BusinessRuleViolationException overlap() {
        return new BusinessRuleViolationException("LEAVE_DATE_OVERLAP",
                "A leave request for some of these dates is already pending or approved. Change the dates or cancel the other request.",
                "fromDate");
    }

    private void assertDocument(UUID tenantId, UUID userId, UUID institutionId, UUID fileId) {
        Map<String, Object> file;
        try {
            file = jdbc.queryForMap("""
                    SELECT institution_id,purpose,uploaded_by,scan_status,status FROM app.file_object
                     WHERE tenant_id=? AND file_id=?
                    """, tenantId, fileId);
        } catch (EmptyResultDataAccessException ex) {
            throw new BusinessRuleViolationException("LEAVE_DOCUMENT_NOT_FOUND",
                    "The attached document could not be found. Upload it again.", "documentFileId");
        }
        Object fileInstitution = file.get("institution_id");
        if (!userId.equals(file.get("uploaded_by"))
                || (fileInstitution != null && !institutionId.equals(fileInstitution))
                || !List.of("LEAVE_DOCUMENT", "ATTENDANCE_MEDICAL_EXEMPTION").contains(file.get("purpose"))) {
            throw new BusinessRuleViolationException("LEAVE_DOCUMENT_SCOPE_INVALID",
                    "Attach a document you uploaded for this leave.", "documentFileId");
        }
        if (!"ACTIVE".equals(file.get("status")) || !List.of("CLEAN", "PENDING").contains(file.get("scan_status"))) {
            throw new BusinessRuleViolationException("LEAVE_DOCUMENT_SCAN_UNAVAILABLE",
                    "The attached document did not pass the safety check. Upload another file.", "documentFileId");
        }
        Boolean used = jdbc.queryForObject(
                """
                SELECT EXISTS (SELECT 1 FROM app.leave_request WHERE tenant_id=? AND document_file_id=?)
                    OR EXISTS (SELECT 1 FROM app.attendance_medical_exemption WHERE tenant_id=? AND document_ref=?)
                """, Boolean.class, tenantId, fileId, tenantId, fileId);
        if (Boolean.TRUE.equals(used)) {
            throw new BusinessRuleViolationException("LEAVE_DOCUMENT_ALREADY_ATTACHED",
                    "This document is already used for another request. Upload a new copy.", "documentFileId");
        }
    }

    /** The institution's STUDENT_LEAVE type, created on first use (migration 164 seeds existing institutions). */
    private UUID studentLeaveType(UUID tenantId, UUID institutionId, UUID actor) {
        jdbc.update("""
                INSERT INTO app.leave_type (tenant_id,leave_type_id,institution_id,audience,leave_code,leave_name,
                                            tracks_balance,is_loss_of_pay,is_default,status,created_by,updated_by)
                VALUES (?,?,?,'STUDENT','STUDENT_LEAVE','Student leave',false,false,true,'ACTIVE',?,?)
                ON CONFLICT DO NOTHING
                """, tenantId, UUID.randomUUID(), institutionId, actor, actor);
        List<UUID> ids = jdbc.query("""
                SELECT leave_type_id FROM app.leave_type
                 WHERE tenant_id=? AND institution_id=? AND audience='STUDENT' AND leave_code='STUDENT_LEAVE'
                   AND status='ACTIVE'
                """, (rs, n) -> rs.getObject(1, UUID.class), tenantId, institutionId);
        if (ids.isEmpty()) {
            throw new BusinessRuleViolationException("STUDENT_LEAVE_TYPE_RETIRED",
                    "Student leave is switched off for this institution. Contact the institution office.");
        }
        return ids.get(0);
    }

    /** The current mentor / HOD (college) or class teacher (school) of the student's section, by user account. */
    StudentLeaveChain.Posts posts(UUID tenantId, UUID institutionId, UUID enrollmentId, String institutionType) {
        if ("SCHOOL".equalsIgnoreCase(institutionType)) {
            return new StudentLeaveChain.Posts(null, null, firstUser("""
                    SELECT sp.user_account_id
                      FROM app.student_enrollment e
                      JOIN app.class_teacher_assignment cta ON cta.tenant_id=e.tenant_id AND cta.section_id=e.section_id
                       AND cta.effective_from<=current_date AND (cta.effective_to IS NULL OR cta.effective_to>=current_date)
                      JOIN app.staff_assignment sa ON sa.tenant_id=cta.tenant_id AND sa.staff_assignment_id=cta.staff_assignment_id
                       AND sa.status='ACTIVE'
                      JOIN app.staff_profile sp ON sp.tenant_id=sa.tenant_id AND sp.staff_profile_id=sa.staff_profile_id
                       AND sp.employment_status='ACTIVE' AND sp.user_account_id IS NOT NULL
                     WHERE e.tenant_id=? AND e.institution_id=? AND e.enrollment_id=?
                     ORDER BY cta.effective_from DESC LIMIT 1
                    """, tenantId, institutionId, enrollmentId));
        }
        UUID mentor = firstUser("""
                SELECT sp.user_account_id
                  FROM app.student_enrollment e
                  JOIN app.mentor_assignment ma ON ma.tenant_id=e.tenant_id AND ma.section_id=e.section_id
                   AND ma.effective_from<=current_date AND (ma.effective_to IS NULL OR ma.effective_to>=current_date)
                  JOIN app.staff_assignment sa ON sa.tenant_id=ma.tenant_id AND sa.staff_assignment_id=ma.staff_assignment_id
                   AND sa.status='ACTIVE'
                  JOIN app.staff_profile sp ON sp.tenant_id=sa.tenant_id AND sp.staff_profile_id=sa.staff_profile_id
                   AND sp.employment_status='ACTIVE' AND sp.user_account_id IS NOT NULL
                 WHERE e.tenant_id=? AND e.institution_id=? AND e.enrollment_id=?
                 ORDER BY ma.effective_from DESC LIMIT 1
                """, tenantId, institutionId, enrollmentId);
        UUID hod = firstUser("""
                SELECT sp.user_account_id
                  FROM app.student_enrollment e
                  JOIN app.section sec ON sec.tenant_id=e.tenant_id AND sec.section_id=e.section_id
                  JOIN app.semester sm ON sm.tenant_id=sec.tenant_id AND sm.semester_id=sec.semester_id
                  JOIN app.program_year py ON py.tenant_id=sm.tenant_id AND py.program_year_id=sm.program_year_id
                  JOIN app.program pr ON pr.tenant_id=py.tenant_id AND pr.program_id=py.program_id
                  JOIN app.department d ON d.tenant_id=pr.tenant_id AND d.department_id=pr.department_id AND d.status='ACTIVE'
                  JOIN app.staff_assignment sa ON sa.tenant_id=d.tenant_id AND sa.staff_assignment_id=d.hod_staff_assignment_id
                   AND sa.status='ACTIVE'
                  JOIN app.staff_profile sp ON sp.tenant_id=sa.tenant_id AND sp.staff_profile_id=sa.staff_profile_id
                   AND sp.employment_status='ACTIVE' AND sp.user_account_id IS NOT NULL
                 WHERE e.tenant_id=? AND e.institution_id=? AND e.enrollment_id=?
                 LIMIT 1
                """, tenantId, institutionId, enrollmentId);
        return new StudentLeaveChain.Posts(mentor, hod, null);
    }

    private UUID firstUser(String sql, Object... args) {
        List<UUID> rows = jdbc.query(sql, (rs, n) -> rs.getObject(1, UUID.class), args);
        return rows.isEmpty() ? null : rows.get(0);
    }

    // ------------------------------------------------------------------ mine / read

    private static final String LEAVE_SELECT = """
            SELECT lr.leave_request_id, sp.student_profile_id, sp.full_name, %s AS section_label,
                   lr.start_date, lr.end_date, lr.unit, lr.days_counted, lr.reason, lr.status, lr.created_at,
                   lr.requested_by_user_id, lr.approval_request_id, lr.for_enrollment_id,
                   (SELECT st.approver_role_code FROM app.approval_step st
                     JOIN app.approval_request ar ON ar.tenant_id=st.tenant_id AND ar.approval_request_id=st.approval_request_id
                    WHERE st.tenant_id=lr.tenant_id AND st.approval_request_id=lr.approval_request_id
                      AND ar.status='PENDING' AND st.step_no=ar.current_step_no AND st.decision='PENDING') AS waiting_role,
                   (SELECT COALESCE(st.remark, st.skip_reason) FROM app.approval_step st
                    WHERE st.tenant_id=lr.tenant_id AND st.approval_request_id=lr.approval_request_id
                      AND st.decision IN ('APPROVED','REJECTED','SKIPPED') AND COALESCE(st.remark, st.skip_reason) IS NOT NULL
                    ORDER BY st.step_no DESC LIMIT 1) AS decision_remark
              FROM app.leave_request lr
              JOIN app.student_enrollment e ON e.tenant_id=lr.tenant_id AND e.enrollment_id=lr.for_enrollment_id
              JOIN app.student_profile sp ON sp.tenant_id=e.tenant_id AND sp.student_profile_id=e.student_profile_id
            %s
            """.formatted(SECTION_LABEL, SECTION_JOINS);

    private static final RowMapper<StudentLeaveResponse> LEAVE_MAPPER = (rs, n) -> {
        Timestamp created = rs.getTimestamp("created_at");
        String status = rs.getString("status");
        return new StudentLeaveResponse(
                rs.getObject("leave_request_id", UUID.class), rs.getObject("student_profile_id", UUID.class),
                rs.getString("full_name"), rs.getString("section_label"),
                rs.getDate("start_date").toLocalDate(), rs.getDate("end_date").toLocalDate(), rs.getString("unit"),
                rs.getBigDecimal("days_counted"), rs.getString("reason"), status,
                "PENDING".equals(status) ? StudentLeaveChain.stepLabel(rs.getString("waiting_role")) : null,
                rs.getString("decision_remark"), created == null ? null : created.toInstant());
    };

    /** The caller's own requests and every leave of the students they may apply for, newest first. */
    @Transactional(readOnly = true)
    public List<StudentLeaveResponse> mine(UUID tenantId, TenantPrincipal principal) {
        RbacPrincipal rbac = new RbacPrincipal(tenantId, principal.userAccountId());
        permissions.authorize(rbac, APPLY_ACTION, permissions.ownScope(rbac), RbacTarget.NONE);
        List<UUID> students = applicants(tenantId, principal).stream().map(LeaveApplicantResponse::studentId)
                .distinct().toList();
        String studentFilter = students.isEmpty() ? "false"
                : "sp.student_profile_id IN (" + String.join(",", java.util.Collections.nCopies(students.size(), "?")) + ")";
        List<Object> args = new java.util.ArrayList<>();
        args.add(tenantId);
        args.add(principal.userAccountId());
        args.addAll(students);
        return jdbc.query(LEAVE_SELECT + """
                 WHERE lr.tenant_id=? AND lr.process_code IN ('STUDENT_LEAVE_COLLEGE','STUDENT_LEAVE_SCHOOL')
                   AND (lr.requested_by_user_id=? OR %s)
                 ORDER BY lr.created_at DESC
                """.formatted(studentFilter), LEAVE_MAPPER, args.toArray());
    }

    StudentLeaveResponse read(UUID tenantId, UUID leaveRequestId) {
        List<StudentLeaveResponse> rows = jdbc.query(LEAVE_SELECT
                + " WHERE lr.tenant_id=? AND lr.leave_request_id=?", LEAVE_MAPPER, tenantId, leaveRequestId);
        if (rows.isEmpty()) {
            throw new ResourceNotFoundException("Leave request not found");
        }
        return rows.get(0);
    }

    // ------------------------------------------------------------------ cancel

    /** Withdraw a PENDING request of your own, or of a student you may apply for; its approval request is cancelled. */
    @Transactional
    public StudentLeaveResponse cancel(UUID tenantId, TenantPrincipal principal, UUID leaveRequestId,
            StudentLeaveCancelRequest body) {
        UUID userId = principal.userAccountId();
        RbacPrincipal rbac = new RbacPrincipal(tenantId, userId);
        permissions.authorize(rbac, CANCEL_ACTION, permissions.ownScope(rbac), RbacTarget.NONE);
        Map<String, Object> row;
        try {
            row = jdbc.queryForMap("""
                    SELECT lr.status, lr.requested_by_user_id, lr.approval_request_id, lr.process_code, e.student_profile_id
                      FROM app.leave_request lr
                      JOIN app.student_enrollment e ON e.tenant_id=lr.tenant_id AND e.enrollment_id=lr.for_enrollment_id
                     WHERE lr.tenant_id=? AND lr.leave_request_id=? FOR UPDATE OF lr
                    """, tenantId, leaveRequestId);
        } catch (EmptyResultDataAccessException ex) {
            throw new ResourceNotFoundException("Leave request not found");
        }
        if (!StudentLeaveChain.isStudentLeaveProcess((String) row.get("process_code"))) {
            throw new ResourceNotFoundException("Leave request not found");
        }
        boolean own = userId.equals(row.get("requested_by_user_id"));
        boolean forMyStudent = own || applicants(tenantId, principal).stream()
                .anyMatch(a -> a.studentId().equals(row.get("student_profile_id")));
        if (!forMyStudent) {
            // Someone else's request looks missing, never "forbidden" (no existence leak).
            throw new ResourceNotFoundException("Leave request not found");
        }
        if (!"PENDING".equals(row.get("status"))) {
            throw new BusinessRuleViolationException("LEAVE_NOT_CANCELLABLE",
                    "Only a leave that is still waiting for approval can be cancelled.");
        }
        String reason = body == null || body.reason() == null || body.reason().isBlank()
                ? "Cancelled by the student or parent" : "Cancelled: " + body.reason().trim();
        if (reason.length() > 300) reason = reason.substring(0, 300);
        UUID approvalId = (UUID) row.get("approval_request_id");
        jdbc.update("""
                UPDATE app.leave_request SET status='CANCELLED',cancelled_at=now(),cancelled_by=?,updated_by=?
                 WHERE tenant_id=? AND leave_request_id=? AND status='PENDING'
                """, userId, userId, tenantId, leaveRequestId);
        jdbc.update("""
                UPDATE app.approval_step SET decision='SKIPPED',skip_reason=?,decided_at=now(),updated_by=?
                 WHERE tenant_id=? AND approval_request_id=? AND decision='PENDING'
                """, reason, userId, tenantId, approvalId);
        jdbc.update("""
                UPDATE app.approval_request SET status='CANCELLED',final_decided_at=now(),updated_by=?
                 WHERE tenant_id=? AND approval_request_id=? AND status='PENDING'
                """, userId, tenantId, approvalId);
        return read(tenantId, leaveRequestId);
    }
}
