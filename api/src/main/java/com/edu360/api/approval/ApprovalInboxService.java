package com.edu360.api.approval;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import javax.sql.DataSource;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

import com.edu360.api.academic.PromotionRunRepository;
import com.edu360.api.approval.dto.ApprovalInboxResponseDto;
import com.edu360.api.approval.dto.ApprovalInboxItemDto;
import com.edu360.api.approval.dto.ApprovalStepDto;
import com.edu360.api.approval.dto.ApprovalSummaryDto;
import com.edu360.api.approval.dto.DecideApprovalRequestDto;
import com.edu360.api.approval.dto.DecideApprovalResponseDto;
import com.edu360.api.audit.AuditEventType;
import com.edu360.api.audit.AuditEntry;
import com.edu360.api.audit.AuditLogService;
import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.exception.BusinessRuleViolationException;
import com.edu360.api.exception.ResourceNotFoundException;
import com.edu360.api.exception.SelfApprovalForbiddenException;
import com.edu360.api.exception.UnauthorizedException;
import com.edu360.api.guardian.StudentGuardianLinkRepository;
import com.edu360.api.institution.InstitutionRepository;
import com.edu360.api.institution.LeaveApproverSettingRepository;
import com.edu360.api.rbac.PermissionEvaluatorService;
import com.edu360.api.rbac.RbacPrincipal;
import com.edu360.api.rbac.RbacScope;
import com.edu360.api.rbac.RbacTarget;
import com.edu360.api.tenant.TenantContext;

/**
 * WHAT: the shared approvals inbox, the request read and the one place a step is decided.
 *
 * HOW (P-01): a decision needs, in order: the request exists in this tenant and in the caller's
 * institution scope (else 404); the request is PENDING; the caller is not the requester (403);
 * the step is the current one and the caller did not act at an earlier step (rule 12); the caller
 * has an active role; the process resolves to an approval action (else deny); the caller is the
 * step's approver by role, named user, delegation or roll-down ({@link ApprovalRouting}); and the
 * evaluator allows the action at the target's scope - for the caller, or for the delegator when
 * acting by delegation. That scope is the request's institution, or the request's department when
 * the checked caller's active role is department-scoped (HOD), see {@link ApprovalScopeResolver}. "Acting for" (delegation or roll-down) is written into the audit detail.
 *
 * WHY every repository is required: a missing repository used to skip a rule silently (P-03).
 */
@Service
public class ApprovalInboxService {
    /** D1 Part II §7 / AP-15: school marks, Class Teacher review then School Principal (migration 156). */
    public static final String SCHOOL_MARKS_PROCESS = "MARKS_SCHOOL";
    /** UD-47: college marks and outside marks, Head of Department then Principal (College), or its stand-in post (NB-17). */
    public static final String COLLEGE_MARKS_PROCESS = "MARKS_COLLEGE";
    public static final String EXTERNAL_MARKS_PROCESS = "MARKS_EXTERNAL";

    public static boolean isCollegeMarks(ApprovalRequest request) {
        return request != null && (COLLEGE_MARKS_PROCESS.equalsIgnoreCase(request.getProcessCode())
                || EXTERNAL_MARKS_PROCESS.equalsIgnoreCase(request.getProcessCode()));
    }


    private static final Logger log = LoggerFactory.getLogger(ApprovalInboxService.class);

    private final ApprovalRequestRepository approvalRequestRepository;
    private final ApprovalStepRepository approvalStepRepository;
    private final AuditLogService auditLogService;
    private final StudentGuardianLinkRepository studentGuardianLinkRepository;
    private final InstitutionRepository institutionRepository;
    private final PromotionRunRepository promotionRunRepository;
    private final PermissionEvaluatorService permissionEvaluatorService;
    private final ApprovalRouting approvalRouting;
    private final LeaveApproverSettingRepository leaveApproverSettingRepository;
    private final ApprovalScopeResolver approvalScopeResolver;
    private List<ApprovalOutcomeHandler> outcomeHandlers = List.of();
    private JdbcTemplate jdbcTemplate;

    @Autowired(required = false)
    private ApprovalCountPublisher approvalCountPublisher;

    /** Standalone-school notifications (decision TPA-16); both optional so existing construction is unchanged. */
    @Autowired(required = false)
    private ApprovalNotifier approvalNotifier;
    /** UD-54: decides who may see the medical paper of a student leave. Missing = the paper is not shown. */
    @Autowired(required = false)
    private com.edu360.api.studentleave.StudentLeavePaperAccess studentLeavePapers;
    @Autowired(required = false)
    private com.edu360.api.tenant.StandaloneSchoolPolicy standaloneSchoolPolicy;
    @Autowired(required = false)
    private com.edu360.api.tenant.StandaloneCollegePolicy standaloneCollegePolicy;

    public ApprovalInboxService(
            ApprovalRequestRepository approvalRequestRepository,
            ApprovalStepRepository approvalStepRepository,
            AuditLogService auditLogService,
            StudentGuardianLinkRepository studentGuardianLinkRepository,
            InstitutionRepository institutionRepository,
            PromotionRunRepository promotionRunRepository,
            PermissionEvaluatorService permissionEvaluatorService,
            ApprovalRouting approvalRouting,
            LeaveApproverSettingRepository leaveApproverSettingRepository,
            ApprovalScopeResolver approvalScopeResolver) {
        this.approvalRequestRepository = Objects.requireNonNull(approvalRequestRepository);
        this.approvalStepRepository = Objects.requireNonNull(approvalStepRepository);
        this.auditLogService = Objects.requireNonNull(auditLogService);
        this.studentGuardianLinkRepository = Objects.requireNonNull(studentGuardianLinkRepository);
        this.institutionRepository = Objects.requireNonNull(institutionRepository);
        this.promotionRunRepository = Objects.requireNonNull(promotionRunRepository);
        this.permissionEvaluatorService = Objects.requireNonNull(permissionEvaluatorService);
        this.approvalRouting = Objects.requireNonNull(approvalRouting);
        this.leaveApproverSettingRepository = Objects.requireNonNull(leaveApproverSettingRepository);
        this.approvalScopeResolver = Objects.requireNonNull(approvalScopeResolver);
    }

    /**
     * The scope the approval action is checked at for this caller: the request's institution, or -
     * only for a DEPARTMENT-scoped active role (HOD) - the request's own department, so an HOD
     * decides their department's requests and never another's ({@link ApprovalScopeResolver}).
     */
    public RbacScope approvalScope(RbacPrincipal checked, ApprovalRequest request) {
        return approvalScopeResolver.scopeFor(checked, request);
    }

    @Autowired(required = false)
    public void setOutcomeHandlers(List<ApprovalOutcomeHandler> handlers) {
        this.outcomeHandlers = handlers == null ? List.of() : List.copyOf(handlers);
    }

    @Autowired(required = false)
    public void setDataSource(DataSource dataSource) { this.jdbcTemplate = new JdbcTemplate(dataSource); }

    /** P-05: tenant-wide callers see every institution, others only their own, no context sees nothing. */
    public static boolean inCallerScope(UUID institutionId) {
        String scope = TenantContext.isSet() ? TenantContext.currentInstitutionScope() : null;
        if ("ALL".equalsIgnoreCase(scope)) {
            return true;
        }
        if ("LIST".equalsIgnoreCase(scope)) {
            Set<UUID> ids = TenantContext.currentInstitutionIds();
            return institutionId != null && ids != null && ids.contains(institutionId);
        }
        return false;
    }

    @Transactional(readOnly = true)
    public ApprovalInboxResponseDto listPendingApprovals(UUID tenantId, TenantPrincipal principal) {
        Objects.requireNonNull(tenantId, "tenantId is required");
        Objects.requireNonNull(principal, "principal is required");

        String activeRole = TenantContext.isSet() ? TenantContext.currentActiveRoleCode() : null;
        UUID userId = principal.userAccountId();
        Map<UUID, ApprovalRequest> requests = new HashMap<>();
        List<ApprovalInboxItemDto> items = new ArrayList<>();

        for (ApprovalStep step : approvalStepRepository.findByIdTenantIdAndDecision(tenantId, "PENDING")) {
            ApprovalRequest req = requests.computeIfAbsent(step.getApprovalRequestId(), id ->
                    approvalRequestRepository.findByIdTenantIdAndIdApprovalRequestId(tenantId, id).orElse(null));
            if (req == null || !"PENDING".equals(req.getStatus()) || step.getStepNo() != req.getCurrentStepNo()) {
                continue;
            }
            if (req.getRequestedByUserId().equals(userId) || !inCallerScope(req.getInstitutionId())) {
                continue;
            }
            Optional<ApprovalRouting.Route> route = approvalRouting.route(tenantId, userId, activeRole, req, step);
            if (route.isEmpty()) {
                continue;
            }
            // P-07: while a delegation is running the items sit with the delegate, and come back
            // to the delegator when it ends or is cancelled.
            if (!route.get().actingFor() && approvalRouting.handedOver(tenantId, userId, req)) {
                continue;
            }
            String action = resolveApprovalAction(req, step);
            UUID checkedUser = route.get().via() == ApprovalRouting.Via.DELEGATION
                    ? route.get().delegatorUserId() : userId;
            if (action == null || checkedUser == null) {
                continue;
            }
            RbacPrincipal rbac = new RbacPrincipal(tenantId, checkedUser);
            if (!isAssignedClassTeacher(tenantId, userId, req, step, route.get())
                    && !permissionEvaluatorService.can(rbac, action, approvalScope(rbac, req),
                    RbacTarget.of(req.getRequestedByUserId())).allowed()) {
                continue;
            }
            items.add(toInboxItemDto(step, req));
        }
        return new ApprovalInboxResponseDto(items, new ApprovalInboxResponseDto.PageInfoDto(items.size(), 1, 1, items.size()));
    }

    @Transactional(readOnly = true)
    public ApprovalSummaryDto getApprovalRequest(UUID tenantId, UUID approvalRequestId, TenantPrincipal principal) {
        Objects.requireNonNull(tenantId, "tenantId is required");
        Objects.requireNonNull(approvalRequestId, "approvalRequestId is required");

        ApprovalRequest request = approvalRequestRepository
                .findByIdTenantIdAndIdApprovalRequestId(tenantId, approvalRequestId)
                .orElseThrow(() -> notFound(approvalRequestId));
        List<ApprovalStep> steps = approvalStepRepository
                .findByIdTenantIdAndApprovalRequestIdOrderByStepNoAsc(tenantId, approvalRequestId);

        // BS-13: the requester, an approver of one of the steps, or an in-scope holder of the action.
        UUID userId = principal.userAccountId();
        String activeRole = TenantContext.isSet() ? TenantContext.currentActiveRoleCode() : null;
        boolean allowed = request.getRequestedByUserId().equals(userId)
                || steps.stream().anyMatch(s -> approvalRouting.route(tenantId, userId, activeRole, request, s)
                        .filter(route -> !isCollegeMarks(request) || mayDecideCollegeMarks(tenantId, userId, request, s, route)).isPresent());
        if (!allowed && inCallerScope(request.getInstitutionId())) {
            String action = resolveApprovalAction(request);
            if (action != null) {
                RbacPrincipal rbac = new RbacPrincipal(tenantId, userId);
                RbacScope scope = approvalScope(rbac, request);
                allowed = permissionEvaluatorService.can(rbac, action, scope, RbacTarget.of(request.getRequestedByUserId())).allowed();
            }
        }
        if (!allowed) {
            throw notFound(approvalRequestId);
        }
        return toSummaryDto(request, steps, userId);
    }

    /** College marks are read by the HOD of the paper's own department, never by another department's HOD. */
    private boolean mayDecideCollegeMarks(UUID tenantId, UUID userId, ApprovalRequest request, ApprovalStep step,
            ApprovalRouting.Route route) {
        String action = resolveApprovalAction(request, step);
        UUID checked = route.via() == ApprovalRouting.Via.DELEGATION ? route.delegatorUserId() : userId;
        if (action == null || checked == null) return false;
        RbacPrincipal rbac = new RbacPrincipal(tenantId, checked);
        return permissionEvaluatorService.can(rbac, action, approvalScope(rbac, request),
                RbacTarget.of(request.getRequestedByUserId())).allowed();
    }

    /**
     * May this user decide this step now? The same rule as {@link #decideApproval}: the request is in the caller's
     * institutions, it is not their own, the routing names them, and they (or the person they act for) hold the
     * step's action - or the named post that needs no grant.
     */
    public boolean mayDecideStep(UUID tenantId, UUID userId, ApprovalRequest request, ApprovalStep step) {
        if (userId == null || request == null || step == null || userId.equals(request.getRequestedByUserId())
                || !inCallerScope(request.getInstitutionId())) {
            return false;
        }
        String activeRole = TenantContext.isSet() ? TenantContext.currentActiveRoleCode() : null;
        String action = resolveApprovalAction(request, step);
        ApprovalRouting.Route route = action == null ? null
                : approvalRouting.route(tenantId, userId, activeRole, request, step).orElse(null);
        if (route == null) return false;
        if (isAssignedClassTeacher(tenantId, userId, request, step, route)) return true;
        UUID checked = route.via() == ApprovalRouting.Via.DELEGATION ? route.delegatorUserId() : userId;
        if (checked == null) return false;
        RbacPrincipal rbac = new RbacPrincipal(tenantId, checked);
        return permissionEvaluatorService.can(rbac, action, approvalScope(rbac, request),
                RbacTarget.of(request.getRequestedByUserId())).allowed();
    }

    /**
     * Is this user the final approver of the request? True for the last step only, and while the request is still
     * waiting only when it has reached that step.
     */
    public boolean isFinalApprover(UUID tenantId, UUID userId, ApprovalRequest request) {
        List<ApprovalStep> steps = approvalStepRepository
                .findByIdTenantIdAndApprovalRequestIdOrderByStepNoAsc(tenantId, request.getId().getApprovalRequestId());
        if (steps.isEmpty()) return false;
        ApprovalStep last = steps.get(steps.size() - 1);
        if ("PENDING".equals(request.getStatus()) && last.getStepNo() != request.getCurrentStepNo()) return false;
        return mayDecideStep(tenantId, userId, request, last);
    }

    /**
     * EX-28 (decided 25 Dec 2026): being assigned as class teacher is enough to review that section's marks; the
     * CLASS_TEACHER role is not needed as well. This covers one step only: the class teacher step of a school marks
     * request that names this caller, who must still be that section's class teacher and not the person who sent it.
     */
    private boolean isAssignedClassTeacher(UUID tenantId, UUID userId, ApprovalRequest request, ApprovalStep step,
            ApprovalRouting.Route route) {
        if (isAssignedStudentLeavePost(tenantId, userId, request, step, route)) {
            return true;
        }
        if (jdbcTemplate == null || route.via() != ApprovalRouting.Via.USER || !userId.equals(step.getApproverUserId())
                || userId.equals(request.getRequestedByUserId())
                || !SCHOOL_MARKS_PROCESS.equalsIgnoreCase(request.getProcessCode())
                || !"CLASS_TEACHER".equalsIgnoreCase(step.getApproverRoleCode())) {
            return false;
        }
        return Boolean.TRUE.equals(jdbcTemplate.queryForObject("""
                SELECT EXISTS (
                  SELECT 1 FROM app.exam_paper_submission ps
                    JOIN app.class_teacher_assignment cta ON cta.tenant_id=ps.tenant_id AND cta.section_id=ps.section_id
                     AND cta.effective_to IS NULL
                    JOIN app.staff_assignment sa ON sa.tenant_id=cta.tenant_id AND sa.staff_assignment_id=cta.staff_assignment_id
                     AND sa.status='ACTIVE'
                    JOIN app.staff_profile sp ON sp.tenant_id=sa.tenant_id AND sp.staff_profile_id=sa.staff_profile_id
                     AND sp.employment_status='ACTIVE'
                   WHERE ps.tenant_id=? AND ps.exam_paper_submission_id=? AND sp.user_account_id=?)
                """, Boolean.class, tenantId, request.getSubjectId(), userId));
    }

    /**
     * Student leave (migration 164): the mentor step (college) and the class teacher step (school) name one person.
     * As with EX-28, holding that post for the student's section is enough - no role grant is needed as well - but
     * only for the named person, who must still hold the post today and must not be the person who applied.
     */
    private boolean isAssignedStudentLeavePost(UUID tenantId, UUID userId, ApprovalRequest request, ApprovalStep step,
            ApprovalRouting.Route route) {
        if (jdbcTemplate == null || route.via() != ApprovalRouting.Via.USER || !userId.equals(step.getApproverUserId())
                || userId.equals(request.getRequestedByUserId())
                || !com.edu360.api.studentleave.StudentLeaveChain.isStudentLeaveProcess(request.getProcessCode())) {
            return false;
        }
        String table;
        if (com.edu360.api.studentleave.StudentLeaveChain.MENTOR.equalsIgnoreCase(step.getApproverRoleCode())) {
            table = "app.mentor_assignment";
        } else if (com.edu360.api.studentleave.StudentLeaveChain.CLASS_TEACHER.equalsIgnoreCase(step.getApproverRoleCode())) {
            table = "app.class_teacher_assignment";
        } else {
            return false;
        }
        return Boolean.TRUE.equals(jdbcTemplate.queryForObject("""
                SELECT EXISTS (
                  SELECT 1 FROM app.leave_request lr
                    JOIN app.student_enrollment e ON e.tenant_id=lr.tenant_id AND e.enrollment_id=lr.for_enrollment_id
                    JOIN %s pa ON pa.tenant_id=e.tenant_id AND pa.section_id=e.section_id
                     AND pa.effective_from<=current_date AND (pa.effective_to IS NULL OR pa.effective_to>=current_date)
                    JOIN app.staff_assignment sa ON sa.tenant_id=pa.tenant_id AND sa.staff_assignment_id=pa.staff_assignment_id
                     AND sa.status='ACTIVE'
                    JOIN app.staff_profile sp ON sp.tenant_id=sa.tenant_id AND sp.staff_profile_id=sa.staff_profile_id
                     AND sp.employment_status='ACTIVE'
                   WHERE lr.tenant_id=? AND lr.leave_request_id=? AND sp.user_account_id=?)
                """.formatted(table), Boolean.class, tenantId, request.getSubjectId(), userId));
    }

    /** The one pending request of a process for a subject, if any. */
    @Transactional(readOnly = true)
    public Optional<ApprovalRequest> pendingRequestFor(UUID tenantId, String subjectType, UUID subjectId, String processCode) {
        return approvalRequestRepository
                .findByIdTenantIdAndSubjectTypeAndSubjectIdAndStatus(tenantId, subjectType, subjectId, "PENDING").stream()
                .filter(r -> processCode == null || processCode.equalsIgnoreCase(r.getProcessCode()))
                .findFirst();
    }

    @Transactional
    public DecideApprovalResponseDto decideApproval(UUID tenantId, UUID approvalRequestId,
            DecideApprovalRequestDto requestDto, TenantPrincipal principal) {
        Objects.requireNonNull(principal, "principal is required");
        return decideApproval(tenantId, approvalRequestId, requestDto, principal.userAccountId());
    }

    @Transactional
    public DecideApprovalResponseDto decideApproval(
            UUID tenantId,
            UUID approvalRequestId,
            DecideApprovalRequestDto requestDto,
            UUID userId) {

        Objects.requireNonNull(tenantId, "tenantId is required");
        Objects.requireNonNull(approvalRequestId, "approvalRequestId is required");
        Objects.requireNonNull(requestDto, "requestDto is required");


        ApprovalRequest request = approvalRequestRepository
                .findByIdTenantIdAndIdApprovalRequestId(tenantId, approvalRequestId)
                .orElseThrow(() -> notFound(approvalRequestId));
        // P-01 test 8: another institution's request looks missing to this caller.
        if (!inCallerScope(request.getInstitutionId())) {
            throw notFound(approvalRequestId);
        }

        if (!"PENDING".equals(request.getStatus())) {
            throw new BusinessRuleViolationException("REQUEST_NOT_PENDING",
                    "Approval request is not in PENDING state (status=" + request.getStatus() + ")");
        }

        // No approval request may be self-approved; C14 closes the former HOD-marked attendance exception.
        String activeRole = TenantContext.isSet() ? TenantContext.currentActiveRoleCode() : null;
        String decision = requestDto.decision().trim().toUpperCase();
        if (request.getRequestedByUserId().equals(userId)) {
            log.warn("Security violation: user {} attempted to decide their own approval request {}", userId, approvalRequestId);
            throw new SelfApprovalForbiddenException("A principal may not approve or decide their own request (Addendum rule 11).");
        }

        // C2 / BS-02: strictly sequential steps
        short stepNo = request.getCurrentStepNo();
        if (requestDto.stepNo() != null && requestDto.stepNo() != stepNo) {
            throw new BusinessRuleViolationException("OUT_OF_SEQUENCE_STEP",
                    "Cannot decide step " + requestDto.stepNo() + " while step " + stepNo + " is pending.");
        }
        ApprovalStep step = approvalStepRepository
                .findByIdTenantIdAndApprovalRequestIdAndStepNo(tenantId, approvalRequestId, stepNo)
                .orElseThrow(() -> new ResourceNotFoundException("Approval step " + stepNo + " not found for request " + approvalRequestId));
        if (!"PENDING".equals(step.getDecision())) {
            throw new BusinessRuleViolationException("STEP_ALREADY_DECIDED",
                    "Step " + stepNo + " has already been decided (decision=" + step.getDecision() + ")");
        }

        // Addendum rule 12: nobody acts at two steps of one request
        boolean actedEarlier = approvalStepRepository
                .findByIdTenantIdAndApprovalRequestIdOrderByStepNoAsc(tenantId, approvalRequestId).stream()
                .filter(s -> s.getStepNo() < stepNo)
                .anyMatch(s -> userId.equals(s.getActedByUserId()));
        if (actedEarlier) {
            throw new UnauthorizedException("Separation of duties: A user cannot act at multiple steps of the same approval request (Addendum rule 12).");
        }

        if ("REJECTED".equals(decision) && (requestDto.remark() == null || requestDto.remark().isBlank())) {
            throw new BusinessRuleViolationException("REJECTION_REMARK_REQUIRED",
                    "A remark is mandatory when rejecting an approval request.");
        }

        // P-01 / P-04: the audit and the step record the real active role, never a fallback.
        if (activeRole == null) {
            throw new UnauthorizedException("No active role: choose an active role before deciding an approval.");
        }
        String action = resolveApprovalAction(request, step);
        if (action == null) {
            throw new UnauthorizedException("Approval process " + request.getProcessCode() + " cannot be resolved to an action; denied.");
        }
        ApprovalRouting.Route route = approvalRouting.route(tenantId, userId, activeRole, request, step)
                .orElseThrow(() -> new UnauthorizedException(
                        "NOT_CURRENT_APPROVER: your active role is not authorized by the current approval hierarchy for step " + stepNo + "."));

        // The action and scope check: the delegator's rights when acting by delegation. The scope is
        // the request's institution, or its department for a department-scoped (HOD) active role -
        // exact matching still applies, so an HOD of another department is denied.
        UUID checked = route.via() == ApprovalRouting.Via.DELEGATION ? route.delegatorUserId() : userId;
        RbacPrincipal rbac = new RbacPrincipal(tenantId, checked);
        if (!isAssignedClassTeacher(tenantId, userId, request, step, route)) {
            permissionEvaluatorService.authorize(rbac, action, approvalScope(rbac, request),
                    RbacTarget.of(request.getRequestedByUserId()));
        }

        Instant now = Instant.now();
        step.setDecision(decision);
        step.setActedByUserId(userId);
        step.setActedActiveRole(activeRole);
        if (route.via() == ApprovalRouting.Via.DELEGATION) {
            step.setActingViaDelegationId(route.delegationId());
        }
        step.setRemark(requestDto.remark());
        step.setDecidedAt(now);
        step.setUpdatedAt(now);
        step.setUpdatedBy(userId);
        // RT-02c: written to the database now, not at commit. Outcome handlers read this step back with
        // plain SQL in the same transaction (the marks handler reads the rejection remark); without the
        // flush they saw the old PENDING row and the teacher got "Sent back without a reason."
        approvalStepRepository.saveAndFlush(step);

        String subjectNewStatus;
        if ("APPROVED".equals(decision)) {
            short nextStepNo = (short) (stepNo + 1);
            boolean hasNext = approvalStepRepository
                    .findByIdTenantIdAndApprovalRequestIdAndStepNo(tenantId, approvalRequestId, nextStepNo).isPresent();
            if (hasNext) {
                request.setCurrentStepNo(nextStepNo);
                subjectNewStatus = "IN_PROGRESS";
            } else {
                request.setStatus("APPROVED");
                request.setFinalDecidedAt(now);
                subjectNewStatus = "APPROVED";
            }
        } else if ("REJECTED".equals(decision)) {
            request.setStatus("REJECTED");
            request.setFinalDecidedAt(now);
            subjectNewStatus = "REJECTED";
        } else {
            subjectNewStatus = "FORWARDED";
        }
        request.setUpdatedAt(now);
        request.setUpdatedBy(userId);
        approvalRequestRepository.save(request);
        if ("APPROVED".equals(subjectNewStatus) || "REJECTED".equals(subjectNewStatus)) {
            applyProcessSideEffect(tenantId, request, "APPROVED".equals(subjectNewStatus), userId);
        }

        // OD-09 / P-09: who acted, in which role and - when it applies - for whom.
        String actingFor = switch (route.via()) {
            case DELEGATION -> " (acting for " + route.actingForRole() + " by delegation " + route.delegationId() + ")";
            case ROLLDOWN -> " (acting for " + route.actingForRole() + " by roll-down, no holder)";
            default -> "";
        };
        if (isAttendanceCorrectionRequest(request) && request.getRequestedByUserId().equals(userId)
                && "APPROVED".equals(decision)) {
            auditLogService.record(new AuditEntry(AuditEventType.ATTENDANCE_CORRECTION_SELF_APPROVED,
                    "ATTENDANCE_CORRECTION_APPROVE", "ATTENDANCE_CORRECTION_REQUEST", request.getSubjectId(),
                    request.getInstitutionId(), Map.of("approval_status", "PENDING"), Map.of("approval_status", "APPROVED"),
                    1, "P", "SUCCESS"));
        } else {
            auditLogService.record(AuditEventType.APPROVAL, null, request.getSubjectId().toString(), null,
                    "Approval request " + approvalRequestId + " step " + stepNo + " decided as " + decision
                            + " by " + activeRole + actingFor);
        }

        List<ApprovalStep> allSteps = approvalStepRepository
                .findByIdTenantIdAndApprovalRequestIdOrderByStepNoAsc(tenantId, approvalRequestId);
        if (approvalCountPublisher != null) {
            approvalCountPublisher.publishForRole(tenantId, request.getInstitutionId(), step.getApproverRoleCode());
            if ("PENDING".equals(request.getStatus())) {
                approvalStepRepository.findByIdTenantIdAndApprovalRequestIdAndStepNo(
                        tenantId, approvalRequestId, request.getCurrentStepNo())
                        .ifPresent(next -> approvalCountPublisher.publishForRole(
                                tenantId, request.getInstitutionId(), next.getApproverRoleCode()));
            }
            approvalCountPublisher.publishForUser(tenantId, userId);
        }
        notifyStandaloneSchool(tenantId, request, subjectNewStatus, userId, requestDto.remark());
        return new DecideApprovalResponseDto(toSummaryDto(request, allSteps, userId), subjectNewStatus, List.of());
    }

    /** The caller's own requests, newest first, each with the step it is waiting at. */
    @Transactional(readOnly = true)
    public ApprovalInboxResponseDto listMyRequests(UUID tenantId, TenantPrincipal principal) {
        List<ApprovalRequest> mine = new java.util.ArrayList<>(
                approvalRequestRepository.findByIdTenantIdAndRequestedByUserId(tenantId, principal.userAccountId()));
        mine.sort(java.util.Comparator.comparing(ApprovalRequest::getCreatedAt,
                java.util.Comparator.nullsLast(java.util.Comparator.reverseOrder())));
        List<ApprovalInboxItemDto> items = new java.util.ArrayList<>();
        for (ApprovalRequest request : mine) {
            List<ApprovalStep> steps = approvalStepRepository.findByIdTenantIdAndApprovalRequestIdOrderByStepNoAsc(
                    tenantId, request.getId().getApprovalRequestId());
            ApprovalStep shown = steps.stream().filter(s -> s.getStepNo() == request.getCurrentStepNo()).findFirst()
                    .orElse(steps.isEmpty() ? null : steps.get(steps.size() - 1));
            if (shown != null) items.add(toInboxItemDto(shown, request));
        }
        return new ApprovalInboxResponseDto(items,
                new ApprovalInboxResponseDto.PageInfoDto(items.size(), 1, 1, items.size()));
    }

    /**
     * The requester withdraws their own request while nobody has approved any step yet. The subject is put back
     * exactly as a rejection would put it (so a payroll run or a fee structure is editable again).
     */
    @Transactional
    public ApprovalSummaryDto cancelRequest(UUID tenantId, UUID approvalRequestId, TenantPrincipal principal) {
        ApprovalRequest request = approvalRequestRepository
                .findByIdTenantIdAndIdApprovalRequestId(tenantId, approvalRequestId)
                .orElseThrow(() -> notFound(approvalRequestId));
        UUID userId = principal.userAccountId();
        if (!request.getRequestedByUserId().equals(userId)) {
            throw new com.edu360.api.exception.UnauthorizedException("Only the person who raised this request can cancel it.");
        }
        List<ApprovalStep> steps = approvalStepRepository
                .findByIdTenantIdAndApprovalRequestIdOrderByStepNoAsc(tenantId, approvalRequestId);
        if (!"PENDING".equals(request.getStatus()) || steps.stream().anyMatch(s -> !"PENDING".equals(s.getDecision()))) {
            throw new BusinessRuleViolationException("APPROVAL_CANNOT_CANCEL",
                    "This request can no longer be cancelled because an approver has already acted on it or it is closed.");
        }
        Instant now = Instant.now();
        for (ApprovalStep step : steps) {
            step.setDecision("SKIPPED");
            step.setSkipReason("Cancelled by the requester");
            step.setDecidedAt(now); // ck_approval_step_r3: only a pending step has no decision time
            step.setUpdatedAt(now);
            step.setUpdatedBy(userId);
            approvalStepRepository.save(step);
        }
        request.setStatus("CANCELLED");
        request.setFinalDecidedAt(now);
        request.setUpdatedAt(now);
        request.setUpdatedBy(userId);
        approvalRequestRepository.save(request);
        applyProcessSideEffect(tenantId, request, false, userId);
        auditLogService.record(AuditEventType.APPROVAL, null, request.getSubjectId().toString(), null,
                "Approval request " + approvalRequestId + " cancelled by the requester.");
        if (approvalCountPublisher != null) {
            for (ApprovalStep step : steps) {
                approvalCountPublisher.publishForRole(tenantId, request.getInstitutionId(), step.getApproverRoleCode());
            }
        }
        return toSummaryDto(request, approvalStepRepository
                .findByIdTenantIdAndApprovalRequestIdOrderByStepNoAsc(tenantId, approvalRequestId), userId);
    }

    /** Standalone school or standalone college only: tell the next approver, or the requester when it is finally decided. */
    private void notifyStandaloneSchool(UUID tenantId, ApprovalRequest request, String outcome, UUID decidedBy,
            String remark) {
        if (isCollegeMarks(request)
                || com.edu360.api.studentleave.StudentLeaveChain.isStudentLeaveProcess(request.getProcessCode())) {
            notifyStudentLeave(tenantId, request, outcome, decidedBy, remark);
            return;
        }
        boolean school = standaloneSchoolPolicy != null && standaloneSchoolPolicy.isStandaloneSchool(tenantId);
        boolean college = !school && standaloneCollegePolicy != null
                && standaloneCollegePolicy.isStandaloneCollege(tenantId);
        if (approvalNotifier == null || (!school && !college)) {
            return;
        }
        UUID requestId = request.getId().getApprovalRequestId();
        if ("IN_PROGRESS".equals(outcome)) {
            approvalStepRepository.findByIdTenantIdAndApprovalRequestIdAndStepNo(
                    tenantId, requestId, request.getCurrentStepNo())
                    .ifPresent(next -> approvalNotifier.notifyApprovers(tenantId, request.getInstitutionId(),
                            next.getApproverRoleCode(), requestId, request.getProcessCode(),
                            next.getStepNo(), request.getRequestedByUserId()));
        } else if ("APPROVED".equals(outcome) || "REJECTED".equals(outcome)) {
            approvalNotifier.notifyRequester(tenantId, request.getInstitutionId(), requestId,
                    request.getProcessCode(), request.getRequestedByUserId(), decidedBy,
                    "APPROVED".equals(outcome), remark);
        }
    }

    /**
     * Student leave and college marks, every tenant type: the next approver (the named mentor / HOD / class teacher, or the
     * final approver's role) when it moves on, the student or parent who applied when it is decided.
     */
    private void notifyStudentLeave(UUID tenantId, ApprovalRequest request, String outcome, UUID decidedBy, String remark) {
        if (approvalNotifier == null) {
            return;
        }
        UUID requestId = request.getId().getApprovalRequestId();
        if ("IN_PROGRESS".equals(outcome)) {
            approvalStepRepository.findByIdTenantIdAndApprovalRequestIdAndStepNo(tenantId, requestId, request.getCurrentStepNo())
                    .ifPresent(next -> approvalNotifier.notifyStep(tenantId, request, next));
        } else if ("APPROVED".equals(outcome) || "REJECTED".equals(outcome)) {
            approvalNotifier.notifyRequester(tenantId, request.getInstitutionId(), requestId, request.getProcessCode(),
                    request.getRequestedByUserId(), decidedBy, "APPROVED".equals(outcome), remark);
        }
    }

    /** DEC-10: only a HOD requester correcting the attendance session they personally marked may self-approve. */
    /** Which action an approval process needs; null when the process is unknown (deny). */
    public static String resolveApprovalAction(ApprovalRequest request) {
        String subjectType = request.getSubjectType();
        String processCode = request.getProcessCode();
        if ("INSTITUTION".equalsIgnoreCase(subjectType)) {
            if ("INSTITUTION_ACTIVATION".equalsIgnoreCase(processCode) || "INSTITUTION_ACTIVATE".equalsIgnoreCase(processCode) || "ACTIVATION".equalsIgnoreCase(processCode)) {
                return "INSTITUTION_ACTIVATE";
            }
            if ("INSTITUTION_BLOCK".equalsIgnoreCase(processCode)) {
                return "INSTITUTION_BLOCK_APPROVE";
            }
            return null;
        }
        if ("PROMOTION_RUN".equalsIgnoreCase(subjectType) || "PROMOTION".equalsIgnoreCase(processCode)) {
            return "PROMOTION_APPROVE";
        }
        if ("STUDENT_GUARDIAN_LINK".equalsIgnoreCase(subjectType) || "GUARDIAN_CHANGE".equalsIgnoreCase(processCode)) {
            return "GUARDIAN_CHANGE_APPROVE";
        }
        if ("ATTENDANCE_CORRECTION_REQUEST".equalsIgnoreCase(subjectType)
                || "ATTENDANCE_CORRECTION".equalsIgnoreCase(subjectType)
                || "ATTENDANCE_CORRECTION".equalsIgnoreCase(processCode)
                || (processCode != null && processCode.toUpperCase(java.util.Locale.ROOT).startsWith("ATTENDANCE_CORRECTION_"))) {
            return "ATTENDANCE_CORRECTION_APPROVE";
        }
        if ("EXAM_TIMETABLE".equalsIgnoreCase(processCode)) {
            return "EXAM_SCHEDULE_APPROVE";
        }
        if (com.edu360.api.studentleave.StudentLeaveChain.isStudentLeaveProcess(processCode)) {
            // Read access / bulk eligibility for the request as a whole: the Principal's approval right. Each
            // step is resolved to its own action below (mentor, HOD, class teacher, Principal).
            return "STUDENT_LEAVE_APPROVE_PRINCIPAL";
        }
        if (SCHOOL_MARKS_PROCESS.equalsIgnoreCase(processCode) || isCollegeMarks(request)) {
            // The request as a whole (bulk eligibility, read access) needs the Principal's approval right;
            // the Class Teacher and Head of Department steps are resolved per step below.
            return "MARKS_APPROVE_PRINCIPAL";
        }
        if ("FEE_STRUCTURE".equalsIgnoreCase(processCode) || "FEE_STRUCTURE".equalsIgnoreCase(subjectType)) {
            // QA-072: without this the fee-structure step had no action, so it never reached anyone's inbox.
            return "FEE_STRUCTURE_APPROVE";
        }
        if ("ATTENDANCE_BULK_UPLOAD".equalsIgnoreCase(subjectType)
                || (processCode != null && processCode.toUpperCase(java.util.Locale.ROOT).startsWith("ATTENDANCE_BULK_UPLOAD_"))) {
            return "ATTENDANCE_BULK_UPLOAD_APPROVE";
        }
        if ("RESULT_WITHDRAWAL_REQUEST".equalsIgnoreCase(subjectType)
                || "RESULT_WITHDRAW_STANDALONE".equalsIgnoreCase(processCode)) {
            return "RESULT_WITHDRAW_APPROVE";
        }
        if ("CONCESSION".equalsIgnoreCase(subjectType) || "CONCESSION".equalsIgnoreCase(processCode)
                || "LIBRARY_FINE_WAIVER".equalsIgnoreCase(subjectType)
                || "LIBRARY_FINE_WAIVER".equalsIgnoreCase(processCode)) {
            // C16 library fine waivers reuse PO-T04's existing fee concession approval authority.
            return "CONCESSION_APPROVE";
        }
        if ("LATE_FEE_WAIVER".equalsIgnoreCase(subjectType) || "LATE_FEE_WAIVER".equalsIgnoreCase(processCode)) {
            return "LATE_FEE_WAIVER_APPROVE";
        }
        if ("SCHOLARSHIP_AWARD_LIST".equalsIgnoreCase(subjectType) || "SCHOLARSHIP_LIST".equalsIgnoreCase(processCode)) {
            return "SCHOLARSHIP_LIST_APPROVE";
        }
        if ("CERTIFICATE_REQUEST".equalsIgnoreCase(subjectType) || "CERTIFICATE_REQUEST".equalsIgnoreCase(processCode)) {
            return "CERTIFICATE_APPROVE";
        }
        if ("SALARY_CHANGE_REQUEST".equalsIgnoreCase(subjectType)
                && (processCode != null && processCode.toUpperCase(java.util.Locale.ROOT).startsWith("SALARY_CHANGE_"))) {
            // Closest existing Action Register permission; no new action code is introduced by C6.
            return "PAYROLL_APPROVE_TOTALS";
        }
        if ("PAYROLL_RUN".equalsIgnoreCase(subjectType)
                || "PAYROLL_UNLOCK_REQUEST".equalsIgnoreCase(subjectType)) {
            return "PAYROLL_APPROVE_TOTALS";
        }
        if ("STAFF_BANK_ACCOUNT_CHANGE".equalsIgnoreCase(subjectType)
                && "STAFF_BANK_CHANGE".equalsIgnoreCase(processCode)) {
            return "PAYROLL_APPROVE_TOTALS";
        }
        if (isStaffAttendanceCheckinReview(request)) {
            return "STAFF_ATTENDANCE_CHECKIN_REVIEW";
        }
        return null;
    }

    private static boolean isStaffLeaveApproval(ApprovalRequest request) {
        if (request == null || !("LEAVE_REQUEST".equalsIgnoreCase(request.getSubjectType())
                || "STAFF_LEAVE_REQUEST".equalsIgnoreCase(request.getSubjectType()))) return false;
        return java.util.Set.of("FACULTY_LEAVE_COLLEGE", "HOD_LEAVE", "VICE_PRINCIPAL_LEAVE",
                "ADMIN_ACCOUNTANT_LEAVE_COLLEGE", "NON_TEACHING_LEAVE_COLLEGE",
                "TEACHER_LEAVE_SCHOOL", "SCHOOL_STAFF_LEAVE", "UNIVERSITY_STAFF_LEAVE",
                "REGISTRAR_LEAVE", "VC_LEAVE", "DPC_LEAVE", "PRINCIPAL_LEAVE")
                .contains(request.getProcessCode());
    }

    /** Resolves each staff-leave step to its own Action Register permission. */
    public static String resolveApprovalAction(ApprovalRequest request, ApprovalStep step) {
        if (request != null && step != null && SCHOOL_MARKS_PROCESS.equalsIgnoreCase(request.getProcessCode())) {
            // D1 §7 school marks: step 1 the Class Teacher reviews, step 2 the School Principal approves.
            return "CLASS_TEACHER".equalsIgnoreCase(step.getApproverRoleCode())
                    ? "MARKS_REVIEW_CLASS_TEACHER" : "MARKS_APPROVE_PRINCIPAL";
        }
        if (step != null && isCollegeMarks(request)) {
            // UD-47: step 1 the Head of Department, step 2 the Principal. NB-17: Management or the Governing Body Approver
            // takes step 2 in a standalone college with no Principal (only there do they hold the action, sql/173).
            // An unknown step role denies (null).
            if ("HEAD_OF_DEPARTMENT".equalsIgnoreCase(step.getApproverRoleCode())) return "MARKS_APPROVE_HOD";
            return "PRINCIPAL_COLLEGE".equalsIgnoreCase(step.getApproverRoleCode())
                    || StandaloneCollegeApprovalChain.MANAGEMENT.equalsIgnoreCase(step.getApproverRoleCode())
                    || StandaloneCollegeApprovalChain.GOVERNING_BODY.equalsIgnoreCase(step.getApproverRoleCode())
                    ? "MARKS_APPROVE_PRINCIPAL" : null;
        }
        if (request != null && step != null
                && com.edu360.api.studentleave.StudentLeaveChain.isStudentLeaveProcess(request.getProcessCode())) {
            // D2 actions 120-123: mentor, HOD, class teacher, Principal; an unknown step role denies (null).
            return com.edu360.api.studentleave.StudentLeaveChain.actionFor(step.getApproverRoleCode());
        }
        if (request == null || step == null || !isStaffLeaveApproval(request)) {
            return resolveApprovalAction(request);
        }
        String role = step.getApproverRoleCode();
        String requesterRole = request.getRequesterActiveRole();
        if ("PRINCIPAL_COLLEGE".equalsIgnoreCase(requesterRole)
                || "SCHOOL_PRINCIPAL".equalsIgnoreCase(requesterRole)) {
            return "PRINCIPAL_LEAVE_APPROVE";
        }
        if ("VICE_CHANCELLOR".equalsIgnoreCase(requesterRole)) return "SENIOR_LEAVE_APPROVE";
        if ("REGISTRAR".equalsIgnoreCase(requesterRole)
                && ("HR_MANAGER".equalsIgnoreCase(role) || "UNIVERSITY_HR_MANAGER".equalsIgnoreCase(role))) {
            return "STAFF_LEAVE_VERIFY_HR";
        }
        if ("REGISTRAR".equalsIgnoreCase(requesterRole)) return "SENIOR_LEAVE_APPROVE";
        if ("HEAD_OF_DEPARTMENT".equalsIgnoreCase(role)) return "STAFF_LEAVE_RECOMMEND_HOD";
        if ("HR_MANAGER".equalsIgnoreCase(role) || "UNIVERSITY_HR_MANAGER".equalsIgnoreCase(role)) {
            return "STAFF_LEAVE_VERIFY_HR";
        }
        if ("PRINCIPAL_COLLEGE".equalsIgnoreCase(role) || "SCHOOL_PRINCIPAL".equalsIgnoreCase(role)) {
            return "STAFF_LEAVE_APPROVE_PRINCIPAL";
        }
        if ("REGISTRAR".equalsIgnoreCase(role)) return "STAFF_LEAVE_APPROVE_REGISTRAR";
        return null;
    }

    private void applyProcessSideEffect(UUID tenantId, ApprovalRequest request, boolean approved, UUID actor) {
        Instant now = Instant.now();
        if ("STUDENT_GUARDIAN_LINK".equals(request.getSubjectType())) {
            studentGuardianLinkRepository.findByIdTenantIdAndIdStudentGuardianLinkId(tenantId, request.getSubjectId())
                    .ifPresent(link -> {
                        if (approved) {
                            link.setStatus("BLOCKED");
                            link.setBlockedAt(now);
                        } else {
                            link.setChangeApprovalRequestId(null);
                            link.setBlockReason(null);
                        }
                        link.setUpdatedAt(now);
                        link.setUpdatedBy(actor);
                        studentGuardianLinkRepository.save(link);
                    });
        } else if ("INSTITUTION".equals(request.getSubjectType())) {
            boolean activation = "INSTITUTION_ACTIVATION".equalsIgnoreCase(request.getProcessCode()) || "INSTITUTION_ACTIVATE".equalsIgnoreCase(request.getProcessCode());
            institutionRepository.findByIdTenantIdAndIdInstitutionId(tenantId, request.getSubjectId()).ifPresent(inst -> {
                if (approved && activation) {
                    // Rule C7: the Principal's-leave approver must be set before an institution goes live.
                    if (!leaveApproverSettingRepository.existsByIdTenantIdAndSubjectRoleAndInstitutionIdAndStatus(
                            tenantId, "PRINCIPAL", inst.getInstitutionId(), "ACTIVE")) {
                        throw new BusinessRuleViolationException("GO_LIVE_BLOCKED",
                                "Principal's-leave approver not set for institution " + inst.getInstitutionId() + " [C7]");
                    }
                    inst.setStatus("ACTIVE");
                    inst.setActivatedAt(now);
                    inst.setBlockedAt(null);
                } else if (approved) {
                    inst.setStatus("BLOCKED");
                    inst.setBlockedAt(now);
                } else {
                    return;
                }
                inst.setUpdatedAt(now);
                inst.setUpdatedBy(actor);
                inst.setRowVersion(inst.getRowVersion() == null ? 1 : inst.getRowVersion() + 1);
                institutionRepository.save(inst);
                auditLogService.record(activation ? AuditEventType.INSTITUTION_ACTIVATED : AuditEventType.INSTITUTION_BLOCKED,
                        null, actor.toString(), null,
                        "Institution " + inst.getInstitutionName() + " (" + inst.getInstitutionId() + ") "
                                + (activation ? "activated" : "blocked") + " by approval request " + request.getId().getApprovalRequestId());
            });
        } else if ("PROMOTION_RUN".equals(request.getSubjectType())) {
            promotionRunRepository.findByIdTenantIdAndIdPromotionRunId(tenantId, request.getSubjectId()).ifPresent(run -> {
                run.setStatus(approved ? "APPROVED" : "REJECTED");
                run.setUpdatedAt(now);
                run.setUpdatedBy(actor);
                promotionRunRepository.save(run);
            });
        } else {
            // NEW-02: an outcome handler used to run only when its process was on the list below, so the
            // exam timetable handler (EXAM_TIMETABLE) was never called: the approval said APPROVED while the
            // exam cycle stayed PENDING_APPROVAL for ever. Now any registered handler that supports the request
            // runs; the list only says which processes MUST have a handler (fail loudly if none is registered).
            ApprovalOutcomeHandler handler = outcomeHandlers.stream().filter(candidate -> candidate.supports(request))
                    .findFirst().orElse(null);
            if (handler != null) {
                handler.apply(tenantId, request, approved, actor);
            } else if (requiresOutcomeHandler(request)) {
                throw new BusinessRuleViolationException("APPROVAL_HANDLER_NOT_REGISTERED",
                        "No outcome handler is registered for approval process " + request.getProcessCode() + ".");
            }
        }
    }

    private boolean requiresOutcomeHandler(ApprovalRequest request) {
        return "EXAM_TIMETABLE".equalsIgnoreCase(request.getProcessCode())
                || SCHOOL_MARKS_PROCESS.equalsIgnoreCase(request.getProcessCode())
                || isCollegeMarks(request)
                || isAttendanceProcess(request) || isStaffLeaveApproval(request)
                || com.edu360.api.studentleave.StudentLeaveChain.isStudentLeaveProcess(request.getProcessCode())
                || isStaffAttendanceCheckinReview(request)
                || ("CONCESSION".equalsIgnoreCase(request.getProcessCode()) && "CONCESSION".equalsIgnoreCase(request.getSubjectType()))
                || ("LIBRARY_FINE_WAIVER".equalsIgnoreCase(request.getProcessCode()) && "LIBRARY_FINE_WAIVER".equalsIgnoreCase(request.getSubjectType()))
                || "LATE_FEE_WAIVER".equalsIgnoreCase(request.getProcessCode())
                || "SCHOLARSHIP_LIST".equalsIgnoreCase(request.getProcessCode())
                || "FEE_STRUCTURE".equalsIgnoreCase(request.getProcessCode())
                || "RESULT_WITHDRAWAL_REQUEST".equalsIgnoreCase(request.getSubjectType())
                || "CERTIFICATE_REQUEST".equalsIgnoreCase(request.getSubjectType())
                || "SALARY_CHANGE_REQUEST".equalsIgnoreCase(request.getSubjectType())
                || "PAYROLL_RUN".equalsIgnoreCase(request.getSubjectType())
                || "PAYROLL_UNLOCK_REQUEST".equalsIgnoreCase(request.getSubjectType())
                || "STAFF_BANK_ACCOUNT_CHANGE".equalsIgnoreCase(request.getSubjectType())
                || "COMMUNITY_POST".equalsIgnoreCase(request.getProcessCode())
                || "EVENT".equalsIgnoreCase(request.getProcessCode());
    }

    private static boolean isAttendanceCorrectionRequest(ApprovalRequest request) {
        String subject = request.getSubjectType();
        String process = request.getProcessCode();
        return "ATTENDANCE_CORRECTION_REQUEST".equalsIgnoreCase(subject) || "ATTENDANCE_CORRECTION".equalsIgnoreCase(subject)
                || "ATTENDANCE_CORRECTION_COLLEGE".equalsIgnoreCase(process) || "ATTENDANCE_CORRECTION_SCHOOL".equalsIgnoreCase(process);
    }

    /** V4.1 staff self-attendance check-in review (sql/76); side effect in StaffCheckinApprovalOutcomeHandler. */
    private static boolean isStaffAttendanceCheckinReview(ApprovalRequest request) {
        return "STAFF_ATTENDANCE_REVIEW".equalsIgnoreCase(request.getProcessCode())
                && "STAFF_ATTENDANCE_CHECKIN".equalsIgnoreCase(request.getSubjectType());
    }

    private static boolean isAttendanceProcess(ApprovalRequest request) {
        String subject = request.getSubjectType();
        String process = request.getProcessCode();
        return isAttendanceCorrectionRequest(request)
                || "ATTENDANCE_BULK_UPLOAD".equalsIgnoreCase(subject)
                || (process != null && process.toUpperCase(java.util.Locale.ROOT).startsWith("ATTENDANCE_BULK_UPLOAD_"));
    }

    private static ResourceNotFoundException notFound(UUID approvalRequestId) {
        return new ResourceNotFoundException("Approval request " + approvalRequestId + " not found");
    }

    private String subjectDisplay(ApprovalRequest request) {
        if (jdbcTemplate == null || request == null || request.getSubjectId() == null) return null;
        UUID tenantId=request.getId().getTenantId();
        try {
            if (FeeStructureApprovalReader.SUBJECT_TYPE.equalsIgnoreCase(request.getSubjectType())) {
                return FeeStructureApprovalReader.display(jdbcTemplate, tenantId, request.getSubjectId());
            }
            if ("SCHOLARSHIP_AWARD_LIST".equalsIgnoreCase(request.getSubjectType())) {
                List<String> scholarship = jdbcTemplate.query("""
                    SELECT CONCAT('Scholarship · ',s.scheme_name,' · ',count(a.scholarship_award_id),
                                  CASE WHEN count(a.scholarship_award_id)=1 THEN ' student' ELSE ' students' END,
                                  ' · ₹',to_char(COALESCE(sum(a.computed_amount),0),'FM999,999,999,990.00'))
                      FROM app.scholarship_award_list l
                      JOIN app.scholarship_scheme s ON s.tenant_id=l.tenant_id AND s.scholarship_scheme_id=l.scholarship_scheme_id
                      LEFT JOIN app.scholarship_award a ON a.tenant_id=l.tenant_id AND a.list_id=l.list_id
                     WHERE l.tenant_id=? AND l.list_id=?
                     GROUP BY s.scheme_name
                    """,(rs,n)->rs.getString(1),tenantId,request.getSubjectId());
                if (!scholarship.isEmpty()) return scholarship.get(0);
            }
            if (isCollegeMarks(request)) {
                return ExamApprovalReader.collegeMarksTitle(jdbcTemplate, tenantId, request.getSubjectId());
            }
            if ("EXAM_PAPER_SUBMISSION".equalsIgnoreCase(request.getSubjectType())) {
                List<String> paper = jdbcTemplate.query("""
                    SELECT CONCAT('Marks · ',COALESCE(sub.subject_name,'Subject'),' · ',
                                  COALESCE(sc.class_name,'Class'),'-',sec.section_name,' · ',ec.cycle_name)
                      FROM app.exam_paper_submission ps
                      JOIN app.exam_schedule es ON es.tenant_id=ps.tenant_id AND es.exam_schedule_id=ps.exam_schedule_id
                      JOIN app.exam_cycle ec ON ec.tenant_id=es.tenant_id AND ec.exam_cycle_id=es.exam_cycle_id
                      JOIN app.course_offering co ON co.tenant_id=es.tenant_id AND co.course_offering_id=es.course_offering_id
                      LEFT JOIN app.subject sub ON sub.tenant_id=co.tenant_id AND sub.subject_id=co.subject_id
                      JOIN app.section sec ON sec.tenant_id=ps.tenant_id AND sec.section_id=ps.section_id
                      LEFT JOIN app.school_class sc ON sc.tenant_id=sec.tenant_id AND sc.class_id=sec.class_id
                     WHERE ps.tenant_id=? AND ps.exam_paper_submission_id=?
                    """,(rs,n)->rs.getString(1),tenantId,request.getSubjectId());
                if (!paper.isEmpty()) return paper.get(0);
            }
            if ("ATTENDANCE_CORRECTION_REQUEST".equalsIgnoreCase(request.getSubjectType())) {
                List<String> staffCorrectionLabels = jdbcTemplate.query("""
                    SELECT CONCAT('Staff attendance correction · ',sp.full_name,' · ',
                                  to_char(cr.attendance_date,'YYYY-MM-DD'),
                                  ' · Check-in: ',COALESCE(to_char(cr.requested_check_in_at,'HH24:MI'),'unchanged'),
                                  ' · Check-out: ',COALESCE(to_char(cr.requested_check_out_at,'HH24:MI'),'unchanged'),
                                  ' · Reason: ',cr.reason)
                      FROM app.staff_attendance_correction_request cr
                      JOIN app.staff_profile sp ON sp.tenant_id=cr.tenant_id
                        AND sp.user_account_id=cr.staff_user_id
                     WHERE cr.tenant_id=? AND cr.correction_request_id=?
                    """,(rs,n)->rs.getString(1),tenantId,request.getSubjectId());
                if (!staffCorrectionLabels.isEmpty()) return staffCorrectionLabels.get(0);
                // FN-44: the approver sees the change and the reason, not only who and when.
                // FN-22: a request covering the whole session with every line NOT_HELD is a session cancel.
                return jdbcTemplate.queryForObject("""
                    WITH lines AS (
                      SELECT ac.old_status, ac.new_status, p.full_name,
                             COALESCE(sc.class_name,pr.program_name,'Class or program') AS class_name,
                             COALESCE(sec.section_name,sm.label,'Section or semester') AS section_name
                        FROM app.attendance_correction ac
                        JOIN app.attendance_entry ae ON ae.tenant_id=ac.tenant_id AND ae.institution_id=ac.institution_id
                          AND ae.attendance_entry_id=ac.attendance_entry_id AND ae.academic_year=ac.academic_year
                        JOIN app.student_enrollment se ON se.tenant_id=ae.tenant_id AND se.institution_id=ae.institution_id
                          AND se.enrollment_id=ae.enrollment_id
                        JOIN app.student_profile p ON p.tenant_id=se.tenant_id AND p.institution_id=se.institution_id
                          AND p.student_profile_id=se.student_profile_id
                        LEFT JOIN app.section sec ON sec.tenant_id=se.tenant_id AND sec.institution_id=se.institution_id AND sec.section_id=se.section_id
                        LEFT JOIN app.school_class sc ON sc.tenant_id=sec.tenant_id AND sc.institution_id=sec.institution_id AND sc.class_id=sec.class_id
                        LEFT JOIN app.semester sm ON sm.tenant_id=sec.tenant_id AND sm.institution_id=sec.institution_id AND sm.semester_id=sec.semester_id
                        LEFT JOIN app.program_year py ON py.tenant_id=sm.tenant_id AND py.institution_id=sm.institution_id AND py.program_year_id=sm.program_year_id
                        LEFT JOIN app.program pr ON pr.tenant_id=py.tenant_id AND pr.institution_id=py.institution_id AND pr.program_id=py.program_id
                       WHERE ac.tenant_id=? AND ac.attendance_correction_request_id=?
                    )
                    SELECT CASE
                             WHEN (SELECT bool_and(new_status='NOT_HELD') FROM lines) THEN
                               CONCAT('Cancel session (not held) · ',(SELECT min(class_name) FROM lines),' / ',
                                      (SELECT min(section_name) FROM lines),' · ',to_char(s.attendance_date,'DD Mon YYYY'),
                                      ' · ',(SELECT count(*) FROM lines),' students · Reason: ',acr.reason)
                             ELSE
                               CONCAT('Attendance correction · ',l.full_name,' · ',l.class_name,' / ',l.section_name,' · ',
                                      to_char(s.attendance_date,'DD Mon YYYY'),' · ',
                                      initcap(replace(l.old_status,'_',' ')),' → ',initcap(replace(l.new_status,'_',' ')),
                                      ' · Reason: ',acr.reason)
                           END
                      FROM app.attendance_correction_request acr
                      JOIN app.attendance_session s ON s.tenant_id=acr.tenant_id AND s.institution_id=acr.institution_id
                        AND s.attendance_session_id=acr.attendance_session_id
                      JOIN LATERAL (SELECT * FROM lines LIMIT 1) l ON true
                     WHERE acr.tenant_id=? AND acr.attendance_correction_request_id=?
                    """,String.class,tenantId,request.getSubjectId(),tenantId,request.getSubjectId());
            }
            if ("LEAVE_REQUEST".equalsIgnoreCase(request.getSubjectType())
                    && com.edu360.api.studentleave.StudentLeaveChain.isStudentLeaveProcess(request.getProcessCode())) {
                // Student leave: who, which class or semester, the dates, the school days and the reason.
                return jdbcTemplate.queryForObject("""
                    SELECT CONCAT('Student leave · ', sp.full_name, ' · ',
                           COALESCE(sc.class_name || '-' || sec.section_name,
                                    NULLIF(concat_ws(' · ', pr.program_name, sm.label, sec.section_name), ''), 'Section'),
                           ' · ', to_char(lr.start_date,'DD Mon YYYY'),
                           CASE WHEN lr.end_date <> lr.start_date
                                THEN CONCAT(' to ', to_char(lr.end_date,'DD Mon YYYY')) ELSE '' END,
                           ' · ', lr.days_counted, ' day(s)',
                           CASE WHEN lr.unit='HALF_DAY' THEN ' (half day)' ELSE '' END,
                           ' · Reason: ', left(lr.reason, 300))
                      FROM app.leave_request lr
                      JOIN app.student_enrollment e ON e.tenant_id=lr.tenant_id AND e.enrollment_id=lr.for_enrollment_id
                      JOIN app.student_profile sp ON sp.tenant_id=e.tenant_id AND sp.student_profile_id=e.student_profile_id
                      LEFT JOIN app.section sec ON sec.tenant_id=e.tenant_id AND sec.section_id=e.section_id
                      LEFT JOIN app.school_class sc ON sc.tenant_id=sec.tenant_id AND sc.class_id=sec.class_id
                      LEFT JOIN app.semester sm ON sm.tenant_id=sec.tenant_id AND sm.semester_id=sec.semester_id
                      LEFT JOIN app.program_year py ON py.tenant_id=sm.tenant_id AND py.program_year_id=sm.program_year_id
                      LEFT JOIN app.program pr ON pr.tenant_id=py.tenant_id AND pr.program_id=py.program_id
                     WHERE lr.tenant_id=? AND lr.leave_request_id=?
                    """,String.class,tenantId,request.getSubjectId());
            }
            if ("LEAVE_REQUEST".equalsIgnoreCase(request.getSubjectType())
                    || "STAFF_LEAVE_REQUEST".equalsIgnoreCase(request.getSubjectType())) {
                // UX-22: show what is being approved - who, which leave, the dates, the days and the reason.
                return jdbcTemplate.queryForObject("""
                    SELECT CONCAT('Leave · ', COALESCE(sp.full_name, 'Staff'), ' · ', lt.leave_name, ' · ',
                           to_char(lr.start_date,'DD Mon YYYY'),
                           CASE WHEN lr.end_date <> lr.start_date
                                THEN CONCAT(' to ', to_char(lr.end_date,'DD Mon YYYY')) ELSE '' END,
                           ' · ', lr.days_counted, ' day(s)',
                           CASE WHEN lr.unit='HALF_DAY' THEN ' (half day)' ELSE '' END,
                           ' · Reason: ', left(lr.reason, 300))
                      FROM app.leave_request lr
                      JOIN app.leave_type lt ON lt.tenant_id=lr.tenant_id AND lt.leave_type_id=lr.leave_type_id
                      LEFT JOIN app.staff_profile sp ON sp.tenant_id=lr.tenant_id
                        AND sp.staff_profile_id=lr.for_staff_profile_id
                     WHERE lr.tenant_id=? AND lr.leave_request_id=?
                    """,String.class,tenantId,request.getSubjectId());
            }
            if ("ATTENDANCE_BULK_UPLOAD".equalsIgnoreCase(request.getSubjectType())) {
                return jdbcTemplate.queryForObject("""
                    SELECT CONCAT('Attendance upload · ',row_count,' rows')
                    FROM app.attendance_bulk_upload WHERE tenant_id=? AND attendance_bulk_upload_id=?
                    """,String.class,tenantId,request.getSubjectId());
            }
            if ("RESULT_WITHDRAWAL_REQUEST".equalsIgnoreCase(request.getSubjectType())) {
                return jdbcTemplate.queryForObject("""
                    SELECT CONCAT('Result withdrawal · ',COALESCE(e.exam_name,ec.cycle_name),' · Reason: ',w.reason)
                    FROM app.result_withdrawal_request w
                    JOIN app.result_publication rp ON rp.tenant_id=w.tenant_id
                      AND rp.result_publication_id=w.result_publication_id
                    LEFT JOIN app.exam e ON e.tenant_id=rp.tenant_id AND e.exam_id=rp.exam_id
                    LEFT JOIN app.exam_cycle ec ON ec.tenant_id=rp.tenant_id AND ec.exam_cycle_id=rp.exam_cycle_id
                    WHERE w.tenant_id=? AND w.result_withdrawal_request_id=?
                    """,String.class,tenantId,request.getSubjectId());
            }
            if ("LATE_FEE_WAIVER".equalsIgnoreCase(request.getSubjectType())) {
                return jdbcTemplate.queryForObject("""
                    SELECT CONCAT('Late fee waiver · ',sp.full_name,' (',sp.student_code,') · Instalment ',si.installment_no,
                           ' due ',to_char(si.due_date,'DD Mon YYYY'),' · Rs ',lines.amount,' late fee up to ',
                           to_char(lines.fined_until,'DD Mon YYYY'),' · Reason: ',r.reason,
                           CASE WHEN r.status='REQUESTED' AND si.status<>'UNPAID'
                                THEN ' · This fee is no longer unpaid, so it can only be rejected' ELSE '' END)
                      FROM app.late_fee_waiver_request r
                      JOIN app.student_installment si ON si.tenant_id=r.tenant_id
                        AND si.student_installment_id=r.student_installment_id
                      JOIN app.student_fee_account a ON a.tenant_id=si.tenant_id
                        AND a.student_fee_account_id=si.student_fee_account_id
                      JOIN app.student_profile sp ON sp.tenant_id=a.tenant_id
                        AND sp.student_profile_id=a.student_profile_id
                      JOIN LATERAL (SELECT sum(f.amount) AS amount,max(f.posting_date) AS fined_until
                                      FROM app.late_fee_waiver w
                                      JOIN app.ledger_entry f ON f.tenant_id=w.tenant_id
                                        AND f.ledger_entry_id=w.late_fee_ledger_entry_id
                                     WHERE w.tenant_id=r.tenant_id
                                       AND w.late_fee_waiver_request_id=r.late_fee_waiver_request_id) lines ON true
                     WHERE r.tenant_id=? AND r.late_fee_waiver_request_id=?
                    """,String.class,tenantId,request.getSubjectId());
            }
            if ("LIBRARY_FINE_WAIVER".equalsIgnoreCase(request.getSubjectType())) {
                return jdbcTemplate.queryForObject("""
                    SELECT CONCAT('Library fine waiver · ',b.title,' · ',w.reason)
                      FROM app.library_fine_waiver w
                      JOIN app.library_fine f ON f.id=w.fine_id AND f.tenant_id=w.tenant_id
                      JOIN app.book_circulation c ON c.id=f.circulation_id AND c.tenant_id=f.tenant_id
                      JOIN app.library_catalog b ON b.id=c.book_id AND b.tenant_id=c.tenant_id
                     WHERE w.tenant_id=? AND w.id=?
                    """,String.class,tenantId,request.getSubjectId());
            }
            if ("CERTIFICATE_REQUEST".equalsIgnoreCase(request.getSubjectType())) {
                return jdbcTemplate.queryForObject("""
                    SELECT CONCAT('Student record correction · ',p.full_name)
                    FROM app.certificate_request cr
                    JOIN app.student_profile p ON p.tenant_id=cr.tenant_id
                      AND p.student_profile_id=cr.student_profile_id
                    WHERE cr.tenant_id=? AND cr.certificate_request_id=?
                      AND cr.request_type='RECORD_CORRECTION'
                    """,String.class,tenantId,request.getSubjectId());
            }
            if ("EXAM_CYCLE".equalsIgnoreCase(request.getSubjectType())) {
                return jdbcTemplate.queryForObject("""
                    SELECT CONCAT('Exam timetable · ',c.cycle_name,' · ',to_char(c.start_date,'DD Mon'),' to ',
                           to_char(c.end_date,'DD Mon YYYY'),' · ',
                           (SELECT CONCAT(count(*),CASE WHEN count(*)=1 THEN ' paper' ELSE ' papers' END)
                              FROM app.exam_schedule s WHERE s.tenant_id=c.tenant_id
                              AND s.exam_cycle_id=c.exam_cycle_id))
                      FROM app.exam_cycle c WHERE c.tenant_id=? AND c.exam_cycle_id=?
                    """,String.class,tenantId,request.getSubjectId());
            }
            if ("SALARY_CHANGE_REQUEST".equalsIgnoreCase(request.getSubjectType())) {
                return jdbcTemplate.queryForObject("""
                    SELECT CONCAT('Salary change · ',sp.full_name,' · new basic ',a.basic_amount,
                           COALESCE(' (was '||prev.basic_amount||')',''),
                           -- FN-49: the approver sees the whole monthly pay before deductions, not only the basic.
                           ' · monthly earnings ',a.basic_amount+COALESCE((SELECT sum(COALESCE(ac.amount,
                                  round(a.basic_amount*ac.percentage/100,2)))
                              FROM app.staff_salary_assignment_component ac
                              JOIN app.salary_component c ON c.tenant_id=ac.tenant_id AND c.institution_id=ac.institution_id
                                   AND c.salary_component_id=ac.salary_component_id AND c.component_kind='EARNING'
                             WHERE ac.tenant_id=a.tenant_id AND ac.staff_salary_assignment_id=a.staff_salary_assignment_id),0),
                           ' · from ',a.effective_from,
                           ' · Reason: ',a.change_reason)
                      FROM app.staff_salary_assignment a
                      JOIN app.staff_profile sp ON sp.tenant_id=a.tenant_id AND sp.staff_profile_id=a.staff_profile_id
                      LEFT JOIN app.staff_salary_assignment prev ON prev.tenant_id=a.tenant_id
                        AND prev.institution_id=a.institution_id AND prev.staff_profile_id=a.staff_profile_id
                        AND prev.revision_no=a.revision_no-1
                     WHERE a.tenant_id=? AND a.staff_salary_assignment_id=?
                    """,String.class,tenantId,request.getSubjectId());
            }
            if ("PAYROLL_RUN".equalsIgnoreCase(request.getSubjectType())) {
                return jdbcTemplate.queryForObject("""
                    SELECT CONCAT('Monthly payroll · ',to_char(r.payroll_month,'Mon YYYY'),' · ',
                           (SELECT count(*) FROM app.payroll_line l WHERE l.tenant_id=r.tenant_id
                              AND l.payroll_run_id=r.payroll_run_id),' staff')
                      FROM app.payroll_run r WHERE r.tenant_id=? AND r.payroll_run_id=?
                    """,String.class,tenantId,request.getSubjectId());
            }
            if ("PAYROLL_UNLOCK_REQUEST".equalsIgnoreCase(request.getSubjectType())) {
                return jdbcTemplate.queryForObject("""
                    SELECT CONCAT('Payroll unlock · ',to_char(r.payroll_month,'Mon YYYY'),' · Reason: ',u.reason)
                      FROM app.payroll_unlock_request u
                      JOIN app.payroll_run r ON r.tenant_id=u.tenant_id AND r.payroll_run_id=u.payroll_run_id
                     WHERE u.tenant_id=? AND u.payroll_unlock_request_id=?
                    """,String.class,tenantId,request.getSubjectId());
            }
            if ("STAFF_BANK_ACCOUNT_CHANGE".equalsIgnoreCase(request.getSubjectType())) {
                return jdbcTemplate.queryForObject("""
                    SELECT CONCAT('Bank account change · ',sp.full_name,' · ',b.bank_name,' ending ',
                           COALESCE(b.account_number_last4,''),' · from ',b.effective_from)
                      FROM app.staff_payout_bank_revision b
                      JOIN app.staff_profile sp ON sp.tenant_id=b.tenant_id AND sp.staff_profile_id=b.staff_profile_id
                     WHERE b.tenant_id=? AND b.staff_payout_bank_revision_id=?
                    """,String.class,tenantId,request.getSubjectId());
            }
        } catch (EmptyResultDataAccessException ignored) {
            return null;
        } catch (org.springframework.dao.DataAccessException ignored) {
            return null;
        }
        return null;
    }

    private ApprovalInboxItemDto toInboxItemDto(ApprovalStep step, ApprovalRequest request) {
        return new ApprovalInboxItemDto(
                request.getId().getApprovalRequestId(), step.getStepNo(), step.getApproverRoleCode(),
                step.getDecision(), request.getProcessCode(), request.getSubjectType(), request.getSubjectId(),
                subjectDisplay(request), request.getInstitutionId(), request.getRequesterActiveRole(), request.getCreatedAt(),
                request.getCurrentStepNo(), request.getStatus());
    }

    private ApprovalStepDto toStepDto(ApprovalStep step) {
        return new ApprovalStepDto(step.getStepNo(), step.getApproverRoleCode(), step.getDecision(),
                step.getActedByUserId(), step.getActedActiveRole(), step.getRemark(), step.getSkipReason(), step.getDecidedAt());
    }

    /** UD-54: a student leave paper is mentioned only to a person who may open it. */
    private boolean mayKnowDocument(ApprovalRequest request, UUID userId, UUID fileId) {
        if (fileId == null) return false;
        if (!com.edu360.api.studentleave.StudentLeaveChain.isStudentLeaveProcess(request.getProcessCode())) return true;
        UUID tenantId = request.getId().getTenantId();
        return studentLeavePapers != null
                && studentLeavePapers.mayOpen(tenantId, userId, studentLeavePapers.paperOf(tenantId, fileId));
    }

    private ApprovalSummaryDto.SubjectRef subjectRef(ApprovalRequest request, UUID userId) {
        UUID documentFileId = null;
        String documentScanStatus = null;
        if (jdbcTemplate != null && "LEAVE_REQUEST".equalsIgnoreCase(request.getSubjectType())) {
            List<Map<String, Object>> documents = jdbcTemplate.queryForList("""
                    SELECT lr.document_file_id,fo.scan_status
                      FROM app.leave_request lr
                      LEFT JOIN app.file_object fo
                        ON fo.tenant_id=lr.tenant_id AND fo.file_id=lr.document_file_id
                     WHERE lr.tenant_id=? AND lr.leave_request_id=?
                    """, request.getId().getTenantId(), request.getSubjectId());
            if (!documents.isEmpty()
                    && mayKnowDocument(request, userId, (UUID) documents.get(0).get("document_file_id"))) {
                documentFileId = (UUID) documents.get(0).get("document_file_id");
                documentScanStatus = (String) documents.get(0).get("scan_status");
            }
        }
        return new ApprovalSummaryDto.SubjectRef(request.getSubjectType(), request.getSubjectId(),
                subjectDisplay(request), documentFileId, documentScanStatus, feeStructure(request),
                examDetail(request, ExamApprovalReader.TIMETABLE_SUBJECT, ExamApprovalReader::timetable),
                examDetail(request, ExamApprovalReader.MARKS_SUBJECT,
                        isCollegeMarks(request) ? ExamApprovalReader::collegeMarks : ExamApprovalReader::marks));
    }

    /** BUG-05: the charges behind a fee request; null when it is another kind of request or cannot be read. */
    private ApprovalSummaryDto.FeeStructureDetail feeStructure(ApprovalRequest request) {
        if (jdbcTemplate == null || request.getSubjectId() == null
                || !FeeStructureApprovalReader.SUBJECT_TYPE.equalsIgnoreCase(request.getSubjectType())) return null;
        try {
            return FeeStructureApprovalReader.detail(jdbcTemplate, request.getId().getTenantId(), request.getSubjectId());
        } catch (org.springframework.dao.DataAccessException e) {
            log.warn("Fee details could not be read for approval request {}", request.getId().getApprovalRequestId(), e);
            return null;
        }
    }

    private interface DetailReader<T> { T read(JdbcTemplate jdbc, UUID tenantId, UUID subjectId); }

    /** EX-11 / EX-17: the papers or marks behind an exam request; null when it is another kind or cannot be read. */
    private <T> T examDetail(ApprovalRequest request, String subjectType, DetailReader<T> reader) {
        if (jdbcTemplate == null || request.getSubjectId() == null || !subjectType.equalsIgnoreCase(request.getSubjectType())) return null;
        try {
            return reader.read(jdbcTemplate, request.getId().getTenantId(), request.getSubjectId());
        } catch (org.springframework.dao.DataAccessException e) {
            log.warn("Exam details could not be read for approval request {}", request.getId().getApprovalRequestId(), e);
            return null;
        }
    }

    private ApprovalSummaryDto toSummaryDto(ApprovalRequest request, List<ApprovalStep> steps, UUID userId) {
        return new ApprovalSummaryDto(
                request.getId().getApprovalRequestId(), request.getProcessCode(), request.getStatus(),
                request.getCurrentStepNo(), subjectRef(request, userId),
                steps.stream().map(this::toStepDto).toList());
    }
}
