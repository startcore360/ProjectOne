package com.edu360.api.academic;

import com.edu360.api.approval.ApprovalRequest;
import com.edu360.api.approval.ApprovalRequestId;
import com.edu360.api.approval.ApprovalRequestRepository;
import com.edu360.api.approval.ApprovalStep;
import com.edu360.api.approval.ApprovalStepId;
import com.edu360.api.approval.ApprovalStepRepository;
import com.edu360.api.audit.AuditEventType;
import com.edu360.api.audit.AuditLogService;
import com.edu360.api.institution.AcademicSession;
import com.edu360.api.institution.AcademicSessionRepository;
import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.exception.BusinessRuleViolationException;
import com.edu360.api.exception.UnauthorizedException;
import com.edu360.api.institution.Institution;
import com.edu360.api.institution.InstitutionId;
import com.edu360.api.institution.InstitutionRepository;
import com.edu360.api.rbac.PermissionEvaluatorService;
import com.edu360.api.rbac.RbacPrincipal;
import com.edu360.api.rbac.RbacScope;
import com.edu360.api.rbac.RbacTarget;
import com.edu360.api.rbac.ScopeType;
import com.edu360.api.tenant.TenantContext;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Slf4j
public class PromotionService {

    private final PromotionRunRepository repository;
    private final PermissionEvaluatorService permissionEvaluatorService;
    private final AuditLogService auditLogService;
    private final ApprovalRequestRepository approvalRequestRepository;
    private final ApprovalStepRepository approvalStepRepository;
    private final InstitutionRepository institutionRepository;

    @Autowired(required = false)
    private com.edu360.api.approval.ApprovalCountPublisher approvalCountPublisher;

    /** Standalone-school approval chain (decision TPA-16); null-safe so existing construction is unchanged. */
    @Autowired(required = false)
    private com.edu360.api.approval.StandaloneSchoolApprovals standaloneApprovals;

    private com.edu360.api.approval.StandaloneCollegeApprovals collegeApprovals;

    /** Standalone-college approval ladder (decision TPA-16). Optional so existing callers and tests are unchanged. */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setStandaloneCollegeApprovals(com.edu360.api.approval.StandaloneCollegeApprovals approvals) {
        this.collegeApprovals = approvals;
    }

    /** Standalone school ladder, else standalone college ladder, else null (the existing path for every other tenant). */
    private java.util.List<String> ladderStepRoles(UUID tenantId, UUID institutionId,
            com.edu360.api.approval.StandaloneSchoolApprovalChain.Kind kind, String requesterRole) {
        java.util.List<String> roles = standaloneApprovals == null ? null
                : standaloneApprovals.stepRoles(tenantId, institutionId, kind, requesterRole);
        if (roles == null && collegeApprovals != null) {
            roles = collegeApprovals.stepRoles(tenantId, institutionId, kind, requesterRole);
        }
        return roles;
    }

    private void insertLadderSteps(UUID tenantId, UUID approvalRequestId, java.util.List<String> roles, UUID actor,
            java.time.OffsetDateTime now) {
        if (standaloneApprovals != null) {
            standaloneApprovals.insertSteps(tenantId, approvalRequestId, roles, actor, now);
        } else {
            collegeApprovals.insertSteps(tenantId, approvalRequestId, roles, actor, now);
        }
    }

    @Autowired(required = false)
    private PromotionRunItemRepository promotionItems;

    @Autowired(required = false)
    private PromotionStudentTransactionService studentTransactions;

    @Autowired(required = false)
    private AcademicSessionRepository academicSessionRepository;

    @Autowired
    public PromotionService(
            PromotionRunRepository repository,
            PermissionEvaluatorService permissionEvaluatorService,
            AuditLogService auditLogService,
            @Autowired(required = false) ApprovalRequestRepository approvalRequestRepository,
            @Autowired(required = false) ApprovalStepRepository approvalStepRepository,
            @Autowired(required = false) InstitutionRepository institutionRepository) {
        this.repository = repository;
        this.permissionEvaluatorService = permissionEvaluatorService;
        this.auditLogService = auditLogService;
        this.approvalRequestRepository = approvalRequestRepository;
        this.approvalStepRepository = approvalStepRepository;
        this.institutionRepository = institutionRepository;
    }

    public PromotionService(
            PromotionRunRepository repository,
            PermissionEvaluatorService permissionEvaluatorService,
            AuditLogService auditLogService,
            ApprovalRequestRepository approvalRequestRepository,
            ApprovalStepRepository approvalStepRepository) {
        this(repository, permissionEvaluatorService, auditLogService, approvalRequestRepository, approvalStepRepository, null);
    }

    public PromotionService(
            PromotionRunRepository repository,
            PermissionEvaluatorService permissionEvaluatorService,
            AuditLogService auditLogService) {
        this(repository, permissionEvaluatorService, auditLogService, null, null, null);
    }

    @Transactional
    public PromotionRunResponse createPromotionRun(UUID tenantId, TenantPrincipal principal, CreatePromotionRunRequest request) {
        permissionEvaluatorService.authorize(
                new RbacPrincipal(tenantId, principal.userAccountId()),
                "PROMOTION_RUN",
                RbacScope.institution(request.institutionId()),
                RbacTarget.NONE
        );

        if (request.fromSessionId().equals(request.toSessionId())) {
            throw new BusinessRuleViolationException("INVALID_SESSION_RANGE",
                    "From session and To session must be distinct [Rule R1].");
        }
        if(academicSessionRepository!=null) {
            AcademicSession from=academicSessionRepository.findByTenantIdAndAcademicSessionId(tenantId,request.fromSessionId())
                    .orElseThrow(()->new BusinessRuleViolationException("SOURCE_SESSION_NOT_FOUND","The previous academic year was not found in this institution."));
            AcademicSession to=academicSessionRepository.findByTenantIdAndAcademicSessionId(tenantId,request.toSessionId())
                    .orElseThrow(()->new BusinessRuleViolationException("TARGET_SESSION_NOT_FOUND","The next academic year was not found in this institution."));
            if((from.getInstitutionId()!=null&&!request.institutionId().equals(from.getInstitutionId()))
                    ||(to.getInstitutionId()!=null&&!request.institutionId().equals(to.getInstitutionId())))
                throw new BusinessRuleViolationException("SESSION_INSTITUTION_MISMATCH","Both academic years must belong to this institution or be tenant-wide master years.");
            if(to.getAcademicYear()<=from.getAcademicYear()||!to.getStartDate().isAfter(from.getStartDate()))
                throw new BusinessRuleViolationException("INVALID_SESSION_RANGE","Choose a later academic year with a later start date. Contact the institution administrator if the year is incorrect.");
        }

        UUID runId = UUID.randomUUID();
        PromotionRun run = PromotionRun.builder()
                .id(new PromotionRunId(tenantId, runId))
                .institutionId(request.institutionId())
                .fromSessionId(request.fromSessionId())
                .toSessionId(request.toSessionId())
                .status("DRAFT")
                .createdAt(Instant.now())
                .createdBy(principal.userAccountId())
                .updatedAt(Instant.now())
                .updatedBy(principal.userAccountId())
                .rowVersion(1)
                .build();

        run = repository.save(run);

        auditLogService.record(
                AuditEventType.ACADEMIC_SESSION_CREATED,
                null,
                principal.userAccountId().toString(),
                tenantId.toString(),
                "Promotion run " + runId + " created in draft"
        );

        return PromotionRunResponse.from(run);
    }

    @Transactional(readOnly = true)
    public List<PromotionRunResponse> listPromotionRuns(UUID tenantId, TenantPrincipal principal, UUID institutionId) {
        RbacPrincipal rbac = new RbacPrincipal(tenantId, principal.userAccountId());
        RbacScope scope = scopeFor(rbac, institutionId);

        boolean canRun = permissionEvaluatorService.can(rbac, "PROMOTION_RUN", scope, RbacTarget.NONE).allowed();
        boolean canApprove = permissionEvaluatorService.can(rbac, "PROMOTION_APPROVE", scope, RbacTarget.NONE).allowed();
        if (!canRun && !canApprove) {
            permissionEvaluatorService.authorize(rbac, "PROMOTION_RUN", scope, RbacTarget.NONE);
        }

        List<PromotionRun> runs = (scope.scopeType() == ScopeType.INSTITUTION && scope.institutionId() != null)
                ? repository.findByIdTenantIdAndInstitutionId(tenantId, scope.institutionId())
                : (institutionId != null
                        ? repository.findByIdTenantIdAndInstitutionId(tenantId, institutionId)
                        : repository.findByIdTenantId(tenantId));

        return runs.stream().map(PromotionRunResponse::from).toList();
    }

    private RbacScope scopeFor(RbacPrincipal rbac, UUID institutionId) {
        RbacScope fallback = institutionId != null ? RbacScope.institution(institutionId) : RbacScope.tenant();
        return Objects.requireNonNullElse(permissionEvaluatorService.targetScope(rbac, institutionId, null), fallback);
    }

    @Transactional(readOnly = true)
    public PromotionRunResponse getPromotionRun(UUID tenantId, TenantPrincipal principal, UUID runId) {
        PromotionRun run = repository.findByIdTenantIdAndIdPromotionRunId(tenantId, runId)
                .orElseThrow(() -> new BusinessRuleViolationException("PROMOTION_RUN_NOT_FOUND", "Promotion run not found"));

        permissionEvaluatorService.authorize(
                new RbacPrincipal(tenantId, principal.userAccountId()),
                "PROMOTION_RUN",
                RbacScope.institution(run.getInstitutionId()),
                RbacTarget.NONE
        );

        return PromotionRunResponse.from(run);
    }

    @Transactional
    public PromotionRunResponse submitPromotionRun(UUID tenantId, TenantPrincipal principal, UUID runId) {
        PromotionRun run = repository.findByIdTenantIdAndIdPromotionRunId(tenantId, runId)
                .orElseThrow(() -> new BusinessRuleViolationException("PROMOTION_RUN_NOT_FOUND", "Promotion run not found"));

        if (!"DRAFT".equalsIgnoreCase(run.getStatus())) {
            throw new BusinessRuleViolationException("INVALID_STATUS", "Only DRAFT promotion runs can be submitted.");
        }

        permissionEvaluatorService.authorize(
                new RbacPrincipal(tenantId, principal.userAccountId()),
                "PROMOTION_RUN",
                RbacScope.institution(run.getInstitutionId()),
                RbacTarget.NONE
        );

        if (promotionItems == null || !promotionItems.existsByIdTenantIdAndPromotionRunId(tenantId,runId)) {
            throw new BusinessRuleViolationException("PROMOTION_PREVIEW_REQUIRED",
                    "Preview the student outcomes before submitting this promotion run for approval.");
        }
        run.setStatus("PENDING_APPROVAL");
        UUID approvalRequestId = UUID.randomUUID();
        run.setApprovalRequestId(approvalRequestId);
        run.setUpdatedAt(Instant.now());
        run.setUpdatedBy(principal.userAccountId());
        run = repository.save(run);

        if (approvalRequestRepository != null && approvalStepRepository != null) {
            String activeRole = TenantContext.currentActiveRoleCode() != null ? TenantContext.currentActiveRoleCode() : "EXAM_REGISTRAR";
            String approverRole = "PRINCIPAL_COLLEGE";
            if (institutionRepository != null && run.getInstitutionId() != null) {
                approverRole = institutionRepository.findById(new InstitutionId(tenantId, run.getInstitutionId()))
                        .map(inst -> "SCHOOL".equalsIgnoreCase(inst.getInstitutionType()) ? "SCHOOL_PRINCIPAL" : "PRINCIPAL_COLLEGE")
                        .orElse("PRINCIPAL_COLLEGE");
            }

            java.util.List<String> standaloneRoles = ladderStepRoles(tenantId, run.getInstitutionId(),
                            com.edu360.api.approval.StandaloneSchoolApprovalChain.Kind.RECORDS, activeRole);
            if (standaloneRoles != null) approverRole = standaloneRoles.get(0);

            ApprovalRequest approvalReq = ApprovalRequest.builder()
                    .id(new ApprovalRequestId(tenantId, approvalRequestId))
                    .institutionId(run.getInstitutionId())
                    .processCode("PROMOTION")
                    .status("PENDING")
                    .subjectType("PROMOTION_RUN")
                    .subjectId(runId)
                    .requestedByUserId(principal.userAccountId())
                    .requesterActiveRole(activeRole)
                    .currentStepNo((short) 1)
                    .createdAt(Instant.now())
                    .createdBy(principal.userAccountId())
                    .updatedAt(Instant.now())
                    .updatedBy(principal.userAccountId())
                    .rowVersion(1)
                    .build();
            approvalRequestRepository.saveAndFlush(approvalReq);

            if (standaloneRoles != null) {
                insertLadderSteps(tenantId, approvalRequestId, standaloneRoles, principal.userAccountId(),
                        java.time.OffsetDateTime.now(java.time.ZoneOffset.UTC));
            } else {
            ApprovalStep step = ApprovalStep.builder()
                    .id(new ApprovalStepId(tenantId, UUID.randomUUID()))
                    .approvalRequestId(approvalRequestId)
                    .stepNo((short) 1)
                    .approverRoleCode(approverRole)
                    .decision("PENDING")
                    .createdAt(Instant.now())
                    .createdBy(principal.userAccountId())
                    .updatedAt(Instant.now())
                    .updatedBy(principal.userAccountId())
                    .rowVersion(1)
                    .build();
            approvalStepRepository.save(step);
            }
            if (approvalCountPublisher != null) {
                approvalCountPublisher.publishForRole(tenantId, run.getInstitutionId(), approverRole);
            }
        }

        auditLogService.record(
                AuditEventType.ACADEMIC_SESSION_CREATED,
                null,
                principal.userAccountId().toString(),
                tenantId.toString(),
                "Promotion run " + runId + " submitted for Principal approval"
        );

        return PromotionRunResponse.from(run);
    }

    @Transactional
    public PromotionRunResponse decidePromotionRun(UUID tenantId, TenantPrincipal principal, UUID runId, PromotionDecisionRequest request) {
        PromotionRun run = repository.findByIdTenantIdAndIdPromotionRunId(tenantId, runId)
                .orElseThrow(() -> new BusinessRuleViolationException("PROMOTION_RUN_NOT_FOUND", "Promotion run not found"));

        if (!"PENDING_APPROVAL".equalsIgnoreCase(run.getStatus()) && !"SUBMITTED".equalsIgnoreCase(run.getStatus())) {
            throw new BusinessRuleViolationException("INVALID_STATUS", "Only pending promotion runs can be decided.");
        }

        if (run.getCreatedBy() != null && principal.userAccountId().equals(run.getCreatedBy())) {
            throw new UnauthorizedException("Self-approval forbidden: the requester cannot approve their own promotion run.");
        }

        // P-04: the step and the audit record the real active role; with none the decision is denied.
        final String decidingRole = TenantContext.currentActiveRoleCode();
        if (decidingRole == null) {
            throw new UnauthorizedException("No active role: choose an active role before deciding a promotion run.");
        }

        permissionEvaluatorService.authorize(
                new RbacPrincipal(tenantId, principal.userAccountId()),
                "PROMOTION_APPROVE",
                RbacScope.institution(run.getInstitutionId()),
                RbacTarget.of(run.getCreatedBy())
        );

        if (!"APPROVED".equalsIgnoreCase(request.decision()) && (request.comment() == null || request.comment().isBlank())) {
            throw new BusinessRuleViolationException("REMARK_REQUIRED", "Rejection remark is mandatory");
        }

        boolean approved = "APPROVED".equalsIgnoreCase(request.decision());
        if (approved) {
            run.setStatus("APPROVED");
            run.setApprovedBy(principal.userAccountId());
        } else {
            run.setStatus("REJECTED");
        }
        run.setUpdatedAt(Instant.now());
        run.setUpdatedBy(principal.userAccountId());
        run = repository.save(run);

        if (approvalRequestRepository != null && run.getApprovalRequestId() != null) {
            approvalRequestRepository.findByIdTenantIdAndIdApprovalRequestId(tenantId, run.getApprovalRequestId())
                    .ifPresent(req -> {
                        req.setStatus(approved ? "APPROVED" : "REJECTED");
                        req.setFinalDecidedAt(Instant.now());
                        req.setUpdatedAt(Instant.now());
                        req.setUpdatedBy(principal.userAccountId());
                        approvalRequestRepository.save(req);

                        if (approvalStepRepository != null) {
                            approvalStepRepository.findByIdTenantIdAndApprovalRequestIdAndStepNo(
                                    tenantId, req.getId().getApprovalRequestId(), req.getCurrentStepNo())
                                    .ifPresent(st -> {
                                        st.setDecision(approved ? "APPROVED" : "REJECTED");
                                        st.setActedByUserId(principal.userAccountId());
                                        String activeRole = decidingRole;
                                        st.setActedActiveRole(activeRole);
                                        st.setDecidedAt(Instant.now());
                                        st.setRemark(request.comment());
                                        approvalStepRepository.save(st);
                                    });
                        }
                    });
        }

        auditLogService.record(
                AuditEventType.APPROVAL_BULK_DECIDED,
                null,
                principal.userAccountId().toString(),
                tenantId.toString(),
                "Promotion run " + runId + " decided: " + run.getStatus()
        );

        return PromotionRunResponse.from(run);
    }

    @Transactional
    public PromotionRunResponse executePromotionRun(UUID tenantId, TenantPrincipal principal, UUID runId) {
        PromotionRun run = repository.findByIdTenantIdAndIdPromotionRunId(tenantId, runId)
                .orElseThrow(() -> new BusinessRuleViolationException("PROMOTION_RUN_NOT_FOUND", "Promotion run not found"));

        permissionEvaluatorService.authorize(
                new RbacPrincipal(tenantId, principal.userAccountId()),
                "PROMOTION_RUN",
                RbacScope.institution(run.getInstitutionId()),
                RbacTarget.NONE
        );

        if (!"APPROVED".equals(run.getStatus())) {
            throw new BusinessRuleViolationException("RUN_NOT_APPROVED",
                    "Promotion run must be approved by Principal before execution.");
        }

        if (promotionItems == null || studentTransactions == null) {
            throw new BusinessRuleViolationException("PROMOTION_EXECUTION_UNAVAILABLE",
                    "Student-by-student promotion processing is not configured. Contact the application administrator.");
        }
        if (run.getApprovedBy() == null || run.getApprovedBy().equals(run.getCreatedBy())) {
            throw new UnauthorizedException("A promotion run must be approved by a different person before it can be applied.");
        }
        List<PromotionRunItem> pending = promotionItems.findByIdTenantIdAndPromotionRunIdOrderByCreatedAt(tenantId, runId)
                .stream().filter(item -> "PENDING".equals(item.getExecutionStatus())).toList();
        if (pending.isEmpty()) {
            throw new BusinessRuleViolationException("PROMOTION_PREVIEW_REQUIRED",
                    "No pending student decisions were found. Preview the run again before applying it.");
        }
        int succeeded = 0;
        int failed = 0;
        int unrecordedFailures = 0;
        for (PromotionRunItem item : pending) {
            try {
                studentTransactions.applyOne(tenantId, runId, item.getId().getPromotionRunItemId(), principal.userAccountId());
                succeeded++;
            } catch (RuntimeException failure) {
                failed++;
                try {
                    studentTransactions.markFailed(tenantId, runId, item.getId().getPromotionRunItemId(),
                            principal.userAccountId(), "This student's placement could not be completed. Check the section and enrollment, correct the issue, and contact the institution administrator if it continues.");
                } catch(RuntimeException statusFailure) {
                    unrecordedFailures++;
                }
            }
        }
        run.setStatus(failed == 0 ? "EXECUTED" : "PARTIAL_EXECUTED");
        run.setExecutedAt(Instant.now());
        run.setUndoUntil(Instant.now().plus(java.time.Duration.ofDays(7)));
        run.setExecutionSummary(Map.of("succeeded",succeeded,"failed",failed,"unrecordedFailures",unrecordedFailures));
        run.setUpdatedAt(Instant.now());
        run.setUpdatedBy(principal.userAccountId());
        run = repository.save(run);
        String summary = succeeded + " student decision(s) applied; " + failed
                + " could not be completed. " + (unrecordedFailures > 0 ? unrecordedFailures + " failure status record(s) could not be saved; do not retry until an administrator reconciles the run. " : "") + (failed == 0
                ? "You can undo this run for seven days if no attendance, marks or invoices are recorded in the new year."
                : "Review the failed student placements and correct the listed issues. Contact the institution administrator for help.");
        auditLogService.record(AuditEventType.ACADEMIC_SESSION_CREATED, null,
                principal.userAccountId().toString(), tenantId.toString(),
                "Promotion run " + runId + " applied; success=" + succeeded + ", failed=" + failed);
        return PromotionRunResponse.from(run, summary);
    }

    @Transactional
    public PromotionRunResponse undoPromotionRun(UUID tenantId, TenantPrincipal principal, UUID runId) {
        PromotionRun run=repository.findByIdTenantIdAndIdPromotionRunId(tenantId,runId)
                .orElseThrow(()->new BusinessRuleViolationException("PROMOTION_RUN_NOT_FOUND","Promotion run not found."));
        permissionEvaluatorService.authorize(new RbacPrincipal(tenantId,principal.userAccountId()),
                "PROMOTION_RUN",RbacScope.institution(run.getInstitutionId()),RbacTarget.NONE);
        if(promotionItems==null || studentTransactions==null)
            throw new BusinessRuleViolationException("PROMOTION_UNDO_UNAVAILABLE","Undo processing is not configured. Contact the application administrator.");
        if(run.getUndoUntil()==null || Instant.now().isAfter(run.getUndoUntil()))
            throw new BusinessRuleViolationException("PROMOTION_UNDO_EXPIRED","The seven-day undo period has ended. Contact the institution administrator for a supported correction.");
        if(!"EXECUTED".equals(run.getStatus()) && !"PARTIAL_EXECUTED".equals(run.getStatus()))
            throw new BusinessRuleViolationException("PROMOTION_NOT_UNDOABLE","Only an applied promotion run can be undone.");
        List<PromotionRunItem> applied=promotionItems.findByIdTenantIdAndPromotionRunIdOrderByCreatedAt(tenantId,runId)
                .stream().filter(item->"SUCCEEDED".equals(item.getExecutionStatus())).toList();
        int reverted=0,blocked=0;
        StringBuilder blockerDetails=new StringBuilder();
        for(PromotionRunItem item:applied) {
            try {
                studentTransactions.undoOne(tenantId,runId,item.getId().getPromotionRunItemId(),principal.userAccountId());
                reverted++;
            } catch(RuntimeException failure) {
                blocked++;
                if(blockerDetails.length()>0) blockerDetails.append(" | ");
                blockerDetails.append(failure.getMessage()==null?"A new-year record prevents reversal.":failure.getMessage());
            }
        }
        run.setStatus(blocked==0?"REVERTED":"PARTIAL_EXECUTED");
        if(blocked==0) run.setRevertedAt(Instant.now());
        run.setExecutionSummary(Map.of("reverted",reverted,"blocked",blocked));
        run.setUpdatedAt(Instant.now()); run.setUpdatedBy(principal.userAccountId());
        run=repository.save(run);
        String message=reverted+" student decision(s) reversed; "+blocked+" could not be undone. "
                +(blocked==0?"The previous academic-year placements are restored.":"Undo is blocked by: "+blockerDetails+". Review those records through the owning module and contact the institution administrator.");
        auditLogService.record(AuditEventType.ACADEMIC_SESSION_CREATED,null,principal.userAccountId().toString(),
                tenantId.toString(),"Promotion run "+runId+" undo attempted; reverted="+reverted+", blocked="+blocked);
        return PromotionRunResponse.from(run,message);
    }
}
