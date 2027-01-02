package com.edu360.api.finance;

import com.edu360.api.approval.ApprovalRequest;
import com.edu360.api.approval.ApprovalRequestId;
import com.edu360.api.approval.ApprovalRequestRepository;
import com.edu360.api.approval.ApprovalStep;
import com.edu360.api.approval.ApprovalStepId;
import com.edu360.api.approval.ApprovalStepRepository;
import com.edu360.api.audit.AuditEventType;
import com.edu360.api.audit.AuditLogService;
import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.exception.BusinessRuleViolationException;
import com.edu360.api.exception.ResourceNotFoundException;
import com.edu360.api.rbac.PermissionEvaluatorService;
import com.edu360.api.rbac.RbacPrincipal;
import com.edu360.api.rbac.RbacScope;
import com.edu360.api.rbac.RbacTarget;
import com.edu360.api.tenant.TenantContext;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class FeeStructureService {
    private final NamedParameterJdbcTemplate jdbc;
    private final PermissionEvaluatorService permissions;
    private final ApprovalRequestRepository approvalRequests;
    private final ApprovalStepRepository approvalSteps;
    private final AuditLogService audit;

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

    /** Standalone-school approval chain (decision TPA-16). Optional so existing callers and tests are unchanged. */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setStandaloneSchoolApprovals(com.edu360.api.approval.StandaloneSchoolApprovals approvals) {
        this.standaloneApprovals = approvals;
    }

    @Transactional
    public Map<String, Object> create(UUID tenantId, TenantPrincipal actor, FeeStructureRequest request) {
        permissions.authorize(new RbacPrincipal(tenantId, actor.userAccountId()),
                "FEE_STRUCTURE_CREATE", RbacScope.institution(request.institutionId()), RbacTarget.NONE);
        validateSchedule(request);

        String institutionType = jdbc.query("""
            SELECT institution_type FROM app.institution
             WHERE tenant_id=:tenantId AND institution_id=:institutionId AND status='ACTIVE'
            """, new MapSqlParameterSource().addValue("tenantId", tenantId)
                    .addValue("institutionId", request.institutionId()),
                rs -> rs.next() ? rs.getString(1) : null);
        if (institutionType == null) throw new ResourceNotFoundException("Institution not found.");
        if (("SCHOOL".equalsIgnoreCase(institutionType) && request.classId() == null)
                || ("COLLEGE".equalsIgnoreCase(institutionType) && request.classId() != null)) {
            throw new BusinessRuleViolationException("FEE_STRUCTURE_SCOPE_TYPE_MISMATCH",
                    "Choose a school class for a school, or a program year/semester for a college.");
        }

        LocalDate sessionStart = jdbc.query("""
            SELECT start_date FROM app.academic_session
             WHERE tenant_id=:tenantId AND academic_session_id=:sessionId
               AND (institution_id IS NULL OR institution_id=:institutionId)
               AND status IN ('ACTIVE','PLANNED')
            """, new MapSqlParameterSource().addValue("tenantId", tenantId)
                    .addValue("sessionId", request.academicSessionId())
                    .addValue("institutionId", request.institutionId()),
                rs -> rs.next() ? rs.getDate(1).toLocalDate() : null);
        if (sessionStart == null) {
            throw new BusinessRuleViolationException("FEE_ACADEMIC_YEAR_UNAVAILABLE",
                    "Choose an active academic year available to this institution.");
        }
        Boolean policyAvailable = jdbc.queryForObject("""
            SELECT EXISTS (
                SELECT 1 FROM app.fee_policy
                 WHERE tenant_id=:tenantId AND institution_id=:institutionId
                   AND fee_policy_id=:policyId AND status='PUBLISHED'
            )
            """, new MapSqlParameterSource().addValue("tenantId", tenantId)
                    .addValue("institutionId", request.institutionId())
                    .addValue("policyId", request.feePolicyId()), Boolean.class);
        if (!Boolean.TRUE.equals(policyAvailable)) {
            throw new BusinessRuleViolationException("FEE_POLICY_UNAVAILABLE",
                    "Choose a published fee policy for this institution.");
        }
        LocalDate appliesFrom = request.appliesFromDate() == null ? sessionStart : request.appliesFromDate();

        int versionNo = jdbc.queryForObject("""
            SELECT COALESCE(MAX(version_no),0)+1
              FROM app.fee_structure
             WHERE tenant_id=:tenantId AND institution_id=:institutionId
               AND academic_session_id=:sessionId
               AND program_year_id IS NOT DISTINCT FROM :programYearId
               AND class_id IS NOT DISTINCT FROM :classId
               AND semester_id IS NOT DISTINCT FROM :semesterId
            """, new MapSqlParameterSource().addValue("tenantId", tenantId)
                    .addValue("institutionId", request.institutionId())
                    .addValue("sessionId", request.academicSessionId())
                    .addValue("programYearId", request.programYearId())
                    .addValue("classId", request.classId())
                    .addValue("semesterId", request.semesterId()), Integer.class);

        UUID structureId = UUID.randomUUID();
        jdbc.update("""
            INSERT INTO app.fee_structure
              (tenant_id, fee_structure_id, institution_id, academic_session_id,
               program_year_id, class_id, semester_id, fee_policy_id, version_no, status,
               applies_from_date, created_by, updated_by)
            VALUES
              (:tenantId, :structureId, :institutionId, :sessionId,
               :programYearId, :classId, :semesterId, :feePolicyId, :versionNo, 'DRAFT',
               :appliesFrom, :actorId, :actorId)
            """, new MapSqlParameterSource()
                .addValue("tenantId", tenantId).addValue("structureId", structureId)
                .addValue("institutionId", request.institutionId()).addValue("sessionId", request.academicSessionId())
                .addValue("programYearId", request.programYearId()).addValue("classId", request.classId())
                .addValue("semesterId", request.semesterId()).addValue("feePolicyId", request.feePolicyId()).addValue("versionNo", versionNo)
                .addValue("appliesFrom", appliesFrom).addValue("actorId", actor.userAccountId()));

        for (FeeStructureLine line : request.lines()) {
            jdbc.update("""
                INSERT INTO app.fee_structure_line
                  (tenant_id, fee_structure_line_id, institution_id, fee_structure_id,
                   fee_head_id, amount, created_by, updated_by)
                VALUES
                  (:tenantId, :lineId, :institutionId, :structureId,
                   :feeHeadId, :amount, :actorId, :actorId)
                """, new MapSqlParameterSource()
                    .addValue("tenantId", tenantId).addValue("lineId", UUID.randomUUID())
                    .addValue("institutionId", request.institutionId()).addValue("structureId", structureId)
                    .addValue("feeHeadId", line.feeHeadId()).addValue("amount", line.amount())
                    .addValue("actorId", actor.userAccountId()));
        }
        for (FeeStructureInstallment installment : request.installments()) {
            jdbc.update("""
                INSERT INTO app.fee_structure_installment
                  (tenant_id, installment_template_id, institution_id, fee_structure_id,
                   installment_no, due_date, amount, created_by, updated_by)
                VALUES
                  (:tenantId, :installmentId, :institutionId, :structureId,
                   :installmentNo, :dueDate, :amount, :actorId, :actorId)
                """, new MapSqlParameterSource()
                    .addValue("tenantId", tenantId).addValue("installmentId", UUID.randomUUID())
                    .addValue("institutionId", request.institutionId()).addValue("structureId", structureId)
                    .addValue("installmentNo", installment.installmentNo()).addValue("dueDate", installment.dueDate())
                    .addValue("amount", installment.amount()).addValue("actorId", actor.userAccountId()));
        }

        audit.record(AuditEventType.CREATE, null, actor.userAccountId().toString(), tenantId.toString(),
                "Fee structure " + structureId + " created in DRAFT version " + versionNo + ".");
        return Map.of("feeStructureId", structureId, "versionNo", versionNo, "status", "DRAFT");
    }

    @Transactional
    public Map<String, Object> submit(UUID tenantId, TenantPrincipal actor, UUID structureId) {
        Map<String, Object> structure = jdbc.query("""
            SELECT fs.institution_id, fs.academic_session_id, fs.program_year_id, fs.class_id,
                   fs.semester_id, fs.version_no, fs.status, fs.applies_from_date, i.institution_type
              FROM app.fee_structure fs
              JOIN app.institution i
                ON i.tenant_id=fs.tenant_id AND i.institution_id=fs.institution_id
             WHERE fs.tenant_id=:tenantId AND fs.fee_structure_id=:structureId
             FOR UPDATE OF fs
            """, new MapSqlParameterSource().addValue("tenantId", tenantId).addValue("structureId", structureId),
                rs -> {
                    if (!rs.next()) return null;
                    Map<String, Object> row = new java.util.HashMap<>();
                    row.put("institutionId", rs.getObject("institution_id", UUID.class));
                    row.put("institutionType", rs.getString("institution_type"));
                    row.put("academicSessionId", rs.getObject("academic_session_id", UUID.class));
                    row.put("semesterId", rs.getObject("semester_id", UUID.class));
                    row.put("versionNo", rs.getInt("version_no"));
                    row.put("status", rs.getString("status"));
                    row.put("appliesFromDate", rs.getDate("applies_from_date") == null
                            ? LocalDate.MIN : rs.getDate("applies_from_date").toLocalDate());
                    return row;
                });
        if (structure == null) throw new ResourceNotFoundException("Fee structure not found.");
        UUID institutionId = (UUID) structure.get("institutionId");
        permissions.authorize(new RbacPrincipal(tenantId, actor.userAccountId()),
                "FEE_STRUCTURE_CREATE", RbacScope.institution(institutionId), RbacTarget.NONE);
        if (!"DRAFT".equals(structure.get("status"))) {
            throw new BusinessRuleViolationException("FEE_STRUCTURE_NOT_DRAFT",
                    "Only a DRAFT fee structure can be submitted.");
        }
        if ((Integer) structure.get("versionNo") > 1 && LocalDate.MIN.equals(structure.get("appliesFromDate"))) {
            throw new BusinessRuleViolationException("FEE_STRUCTURE_EFFECTIVE_DATE_REQUIRED",
                    "A revised fee structure requires an effective-from date.");
        }

        String activeRole = TenantContext.currentActiveRoleCode();
        java.util.List<String> standaloneRoles = activeRole == null ? null : ladderStepRoles(tenantId, institutionId,
                        com.edu360.api.approval.StandaloneSchoolApprovalChain.Kind.MONEY, activeRole);
        Approver approver = standaloneRoles != null ? new Approver(standaloneRoles.get(0), false)
                : findIndependentApproverRole(tenantId, institutionId,
                        actor.userAccountId(), (String) structure.get("institutionType"));
        if (approver == null) {
            throw new BusinessRuleViolationException("FEE_STRUCTURE_SECOND_APPROVER_REQUIRED",
                    NO_APPROVER_MESSAGE);
        }
        if (activeRole == null || activeRole.isBlank()) {
            throw new BusinessRuleViolationException("ACTIVE_ROLE_REQUIRED", "Select your active role before submitting fees.");
        }
        UUID approvalRequestId = UUID.randomUUID();
        Instant now = Instant.now();
        ApprovalRequest approval = ApprovalRequest.builder()
                .id(new ApprovalRequestId(tenantId, approvalRequestId))
                .institutionId(institutionId)
                .processCode("FEE_STRUCTURE")
                .subjectType("FEE_STRUCTURE")
                .subjectId(structureId)
                .requestedByUserId(actor.userAccountId())
                .requesterActiveRole(activeRole)
                .status("PENDING")
                .currentStepNo((short) 1)
                .createdAt(now).createdBy(actor.userAccountId())
                .updatedAt(now).updatedBy(actor.userAccountId())
                .rowVersion(1)
                .build();
        approvalRequests.saveAndFlush(approval);

        jdbc.update("""
            UPDATE app.fee_structure
               SET status='PENDING_APPROVAL', approval_request_id=:approvalRequestId,
                   updated_at=now(), updated_by=:actorId
             WHERE tenant_id=:tenantId AND fee_structure_id=:structureId AND status='DRAFT'
            """, new MapSqlParameterSource().addValue("tenantId", tenantId)
                    .addValue("structureId", structureId).addValue("approvalRequestId", approvalRequestId)
                    .addValue("actorId", actor.userAccountId()));

        if (standaloneRoles != null) {
            insertLadderSteps(tenantId, approvalRequestId, standaloneRoles, actor.userAccountId(),
                    java.time.OffsetDateTime.ofInstant(now, java.time.ZoneOffset.UTC));
        } else {
        approvalSteps.save(ApprovalStep.builder()
                .id(new ApprovalStepId(tenantId, UUID.randomUUID()))
                .approvalRequestId(approvalRequestId).stepNo((short) 1)
                .approverRoleCode(approver.roleCode()).decision("PENDING")
                .createdAt(now).createdBy(actor.userAccountId())
                .updatedAt(now).updatedBy(actor.userAccountId()).rowVersion(1).build());
        }

        audit.record(AuditEventType.CREATE, null, actor.userAccountId().toString(), tenantId.toString(),
                "Fee structure " + structureId + " submitted for independent approval.");
        return Map.of("feeStructureId", structureId, "approvalRequestId", approvalRequestId,
                "status", "PENDING_APPROVAL", "approverRole", approver.roleCode(),
                "approvalChain", standaloneRoles != null
                        ? com.edu360.api.approval.StandaloneSchoolApprovals.chainWords(standaloneRoles)
                        : approver.roleCode(),
                "approverPendingSignIn", approver.pendingSignIn());
    }

    public Map<String, Object> approvalReadiness(UUID tenantId, TenantPrincipal actor, UUID structureId) {
        Map<String, Object> structure = jdbc.query("""
            SELECT fs.institution_id, i.institution_type, fs.status
              FROM app.fee_structure fs
              JOIN app.institution i
                ON i.tenant_id=fs.tenant_id AND i.institution_id=fs.institution_id
             WHERE fs.tenant_id=:tenantId AND fs.fee_structure_id=:structureId
            """, new MapSqlParameterSource().addValue("tenantId", tenantId)
                    .addValue("structureId", structureId), rs -> rs.next()
                ? Map.of("institutionId", rs.getObject("institution_id", UUID.class),
                         "institutionType", rs.getString("institution_type"),
                         "status", rs.getString("status")) : null);
        if (structure == null) throw new ResourceNotFoundException("Fee structure not found.");
        UUID institutionId = (UUID) structure.get("institutionId");
        permissions.authorize(new RbacPrincipal(tenantId, actor.userAccountId()),
                "FEE_STRUCTURE_CREATE", RbacScope.institution(institutionId), RbacTarget.NONE);
        Approver approver = findIndependentApproverRole(tenantId, institutionId,
                actor.userAccountId(), (String) structure.get("institutionType"));
        return Map.of("canSubmit", approver != null,
                "approverRole", approver == null ? "" : approver.roleCode(),
                "approverPendingSignIn", approver != null && approver.pendingSignIn(),
                "status", structure.get("status"),
                "message", readinessMessage(approver));
    }

    static String readinessMessage(Approver approver) {
        if (approver == null) return NO_APPROVER_MESSAGE;
        if (!approver.pendingSignIn()) return "A second person is available to approve this fee structure.";
        String who = "MANAGEMENT".equals(approver.roleCode()) ? "Management user" : "Principal";
        return "Your " + who + " has not signed in yet. They must sign in once before they can approve.";
    }

    /**
     * A second person who may approve. An account that has not signed in yet (PENDING_ACTIVATION) counts
     * (Product Owner decision): its first sign-in activates it and it can then decide the step. A person
     * who has already signed in is preferred. DEACTIVATED accounts never count.
     */
    private Approver findIndependentApproverRole(UUID tenantId, UUID institutionId,
            UUID preparerId, String institutionType) {
        String principalRole = "SCHOOL".equalsIgnoreCase(institutionType)
                ? "SCHOOL_PRINCIPAL" : "PRINCIPAL_COLLEGE";
        return jdbc.query("""
            SELECT COALESCE(rd.base_standard_role, rd.role_code), ua.status
              FROM app.user_role_assignment ura
              JOIN app.role_definition rd
                ON rd.tenant_id=ura.tenant_id AND rd.role_definition_id=ura.role_definition_id
              JOIN app.user_account ua
                ON ua.tenant_id=ura.tenant_id AND ua.user_account_id=ura.user_account_id
              LEFT JOIN app.role_action ra
                ON ra.tenant_id=rd.tenant_id AND ra.role_definition_id=rd.role_definition_id
               AND ra.action_code='FEE_STRUCTURE_APPROVE'
             WHERE ura.tenant_id=:tenantId
               AND ura.user_account_id<>:preparerId
               AND ura.status='ACTIVE' AND rd.status='ACTIVE' AND ua.status IN ('ACTIVE','PENDING_ACTIVATION')
               AND COALESCE(rd.base_standard_role, rd.role_code) IN ('MANAGEMENT', :principalRole)
               AND ura.effective_from<=now()
               AND (ura.effective_to IS NULL OR ura.effective_to>now())
               AND (
                    (COALESCE(rd.base_standard_role, rd.role_code)='MANAGEMENT' AND ura.scope_type='TENANT')
                    OR (COALESCE(rd.base_standard_role, rd.role_code)=:principalRole
                        AND ura.scope_type='INSTITUTION' AND ura.institution_id=:institutionId)
               )
               AND (ra.action_code='FEE_STRUCTURE_APPROVE'
                    OR COALESCE(rd.base_standard_role, rd.role_code)='MANAGEMENT')
               AND (
                    ua.status='PENDING_ACTIVATION' -- picks an active role at first sign-in
                    OR NOT EXISTS (
                        SELECT 1 FROM app.user_role_assignment other
                         WHERE other.tenant_id=ura.tenant_id
                           AND other.user_account_id=ura.user_account_id
                           AND other.status='ACTIVE'
                           AND other.effective_from<=now()
                           AND (other.effective_to IS NULL OR other.effective_to>now())
                           AND other.user_role_assignment_id<>ura.user_role_assignment_id
                    )
                    OR EXISTS (
                        SELECT 1 FROM app.user_active_role active
                         WHERE active.tenant_id=ura.tenant_id
                           AND active.user_account_id=ura.user_account_id
                           AND active.user_role_assignment_id=ura.user_role_assignment_id
                    )
               )
             ORDER BY CASE ua.status WHEN 'ACTIVE' THEN 1 ELSE 2 END,
                      CASE COALESCE(rd.base_standard_role, rd.role_code) WHEN 'MANAGEMENT' THEN 1 ELSE 2 END
             LIMIT 1
            """, new MapSqlParameterSource().addValue("tenantId", tenantId)
                    .addValue("preparerId", preparerId).addValue("principalRole", principalRole)
                    .addValue("institutionId", institutionId), rs -> rs.next()
                        ? new Approver(rs.getString(1), "PENDING_ACTIVATION".equals(rs.getString(2))) : null);
    }

    static void validateSchedule(FeeStructureRequest request) {
        if (request.institutionId() == null || request.academicSessionId() == null || request.feePolicyId() == null) {
            throw new IllegalArgumentException("Institution, academic session and fee policy are required.");
        }
        if (Integer.valueOf((request.programYearId() == null ? 0 : 1)
                + (request.classId() == null ? 0 : 1) + (request.semesterId() == null ? 0 : 1)) != 1) {
            throw new IllegalArgumentException("Choose exactly one class, program year or semester.");
        }
        if (request.lines() == null || request.lines().isEmpty()
                || request.installments() == null || request.installments().isEmpty()) {
            throw new IllegalArgumentException("At least one fee line and installment are required.");
        }
        for (FeeStructureLine line : request.lines()) {
            if (line.feeHeadId() == null || line.amount() == null) {
                throw new IllegalArgumentException("Each fee line needs a fee head and an amount.");
            }
        }
        if (request.lines().stream().anyMatch(line -> line.amount().signum() < 0)
                || request.installments().stream()
                        .anyMatch(item -> item.amount() == null || item.amount().signum() <= 0)) {
            throw new BusinessRuleViolationException("FEE_STRUCTURE_AMOUNT_INVALID", "Amount must be more than zero.");
        }
        BigDecimal lineTotal = request.lines().stream().map(FeeStructureLine::amount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal installmentTotal = request.installments().stream().map(FeeStructureInstallment::amount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        if (lineTotal.compareTo(installmentTotal) != 0) {
            throw new BusinessRuleViolationException("FEE_STRUCTURE_TOTAL_MISMATCH",
                    "The sum of fee lines must equal the sum of installment amounts.");
        }
        int previousNo = 0;
        LocalDate previousDate = null;
        for (FeeStructureInstallment installment : request.installments()) {
            if (installment.installmentNo() <= previousNo || installment.dueDate() == null
                    || (previousDate != null && !installment.dueDate().isAfter(previousDate))) {
                throw new BusinessRuleViolationException("FEE_STRUCTURE_INSTALLMENT_ORDER_INVALID",
                        "Installments must have increasing numbers and dates.");
            }
            previousNo = installment.installmentNo();
            previousDate = installment.dueDate();
        }
    }

    private static final String NO_APPROVER_MESSAGE =
            "Fees need a second person to approve. Add your Principal or Management under Users, then come back and press Submit.";

    record Approver(String roleCode, boolean pendingSignIn) {}

    public record FeeStructureLine(UUID feeHeadId, BigDecimal amount) {}
    public record FeeStructureInstallment(int installmentNo, LocalDate dueDate, BigDecimal amount) {}
    public record FeeStructureRequest(UUID institutionId, UUID academicSessionId, UUID programYearId,
            UUID classId, UUID semesterId, UUID feePolicyId, LocalDate appliesFromDate,
            List<FeeStructureLine> lines, List<FeeStructureInstallment> installments) {
        public FeeStructureRequest(UUID institutionId, UUID academicSessionId, UUID programYearId,
                UUID classId, UUID feePolicyId, LocalDate appliesFromDate,
                List<FeeStructureLine> lines, List<FeeStructureInstallment> installments) {
            this(institutionId, academicSessionId, programYearId, classId, null,
                    feePolicyId, appliesFromDate, lines, installments);
        }
    }
}
