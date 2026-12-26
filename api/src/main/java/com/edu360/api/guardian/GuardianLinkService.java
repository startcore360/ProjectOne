package com.edu360.api.guardian;

import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;

import com.edu360.api.approval.ApprovalInboxService;
import com.edu360.api.approval.ApprovalRequest;
import com.edu360.api.approval.ApprovalRequestId;
import com.edu360.api.approval.ApprovalRequestRepository;
import com.edu360.api.approval.ApprovalStep;
import com.edu360.api.approval.ApprovalStepId;
import com.edu360.api.approval.ApprovalStepRepository;
import com.edu360.api.approval.dto.DecideApprovalRequestDto;
import com.edu360.api.audit.AuditEventType;
import com.edu360.api.audit.AuditLogService;
import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.exception.BusinessRuleViolationException;
import com.edu360.api.exception.DuplicateResourceException;
import com.edu360.api.exception.ResourceNotFoundException;
import com.edu360.api.exception.UnauthorizedException;
import com.edu360.api.guardian.dto.GuardianChangeDecisionRequest;
import com.edu360.api.guardian.dto.GuardianChangeRequestDto;
import com.edu360.api.guardian.dto.GuardianLinkResponse;
import com.edu360.api.guardian.dto.LinkGuardianRequest;
import com.edu360.api.guardian.dto.GuardianChildResponse;
import com.edu360.api.identity.UserAccount;
import com.edu360.api.identity.UserAccountId;
import com.edu360.api.identity.UserAccountRepository;
import com.edu360.api.identity.UserAccountService;
import com.edu360.api.identity.UserAccountStatus;
import com.edu360.api.identity.UserType;
import com.edu360.api.identity.StudentProfile;
import com.edu360.api.identity.StudentProfileRepository;
import com.edu360.api.institution.InstitutionRepository;
import com.edu360.api.rbac.PermissionEvaluatorService;
import com.edu360.api.rbac.RbacPrincipal;
import com.edu360.api.rbac.RbacScope;
import com.edu360.api.rbac.RbacTarget;
import com.edu360.api.rbac.ScopeType;
import com.edu360.api.rbac.dto.CreateUserRequest;
import com.edu360.api.rbac.dto.CreateUserResponse;
import com.edu360.api.tenant.TenantContext;

/**
 * WHAT: guardian links and the guardian change/block approval (stories 19-20, P-02).
 *
 * HOW: the institution is ALWAYS taken from the student record (or from the link's student) -
 * never from a request parameter and never invented. A caller whose active assignment is at
 * another institution gets 404 (foreign records look missing, Part 9 2.1); then the action is
 * checked at the target's institution. A change request opens an approval request whose approver
 * follows the institution type (SCHOOL_PRINCIPAL / PRINCIPAL_COLLEGE); the decision goes through
 * the shared approvals engine, so it needs a pending request, a non-requester, and the step's role.
 *
 * D2 has no "view guardian links" action code. Who may see the list is decided in {@link GuardianViewAccess}
 * (TPA-29): GUARDIAN_LINK holders, the Principal, and the student's own class teacher.
 */
@Service
public class GuardianLinkService implements GuardianChildReadGuard {

    private static final Logger log = LoggerFactory.getLogger(GuardianLinkService.class);

    private final StudentGuardianLinkRepository linkRepository;
    private final GuardianProfileRepository profileRepository;
    private final PermissionEvaluatorService permissionEvaluatorService;
    private final AuditLogService auditLogService;
    private final ApprovalRequestRepository approvalRequestRepository;
    private final ApprovalStepRepository approvalStepRepository;
    private final StudentProfileRepository studentProfileRepository;
    private final InstitutionRepository institutionRepository;
    private final ApprovalInboxService approvalInboxService;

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
    private GuardianViewAccess viewAccess;

    @Autowired(required = false)
    public void setViewAccess(GuardianViewAccess viewAccess) { this.viewAccess = viewAccess; }

    private final UserAccountRepository userAccountRepository;
    private final UserAccountService userAccountService;

    public GuardianLinkService(
            StudentGuardianLinkRepository linkRepository,
            GuardianProfileRepository profileRepository,
            PermissionEvaluatorService permissionEvaluatorService,
            AuditLogService auditLogService,
            ApprovalRequestRepository approvalRequestRepository,
            ApprovalStepRepository approvalStepRepository,
            StudentProfileRepository studentProfileRepository,
            InstitutionRepository institutionRepository,
            ApprovalInboxService approvalInboxService,
            UserAccountRepository userAccountRepository,
            UserAccountService userAccountService) {
        this.linkRepository = linkRepository;
        this.profileRepository = profileRepository;
        this.permissionEvaluatorService = permissionEvaluatorService;
        this.auditLogService = auditLogService;
        this.approvalRequestRepository = Objects.requireNonNull(approvalRequestRepository);
        this.approvalStepRepository = Objects.requireNonNull(approvalStepRepository);
        this.studentProfileRepository = Objects.requireNonNull(studentProfileRepository);
        this.institutionRepository = Objects.requireNonNull(institutionRepository);
        this.approvalInboxService = Objects.requireNonNull(approvalInboxService);
        this.userAccountRepository = Objects.requireNonNull(userAccountRepository);
        this.userAccountService = Objects.requireNonNull(userAccountService);
    }

    @Transactional(readOnly = true)
    public List<GuardianLinkResponse> listGuardianLinks(UUID tenantId, UUID studentProfileId, TenantPrincipal principal) {
        StudentProfile student = student(tenantId, studentProfileId);
        if (viewAccess == null) {
            authorizeAtStudent(tenantId, principal, "GUARDIAN_LINK", student);
        } else {
            viewAccess.authorize(tenantId, principal.userAccountId(), scopeAtStudent(tenantId, principal, student), studentProfileId);
        }
        return linkRepository.findByIdTenantIdAndStudentProfileId(tenantId, studentProfileId).stream().map(link -> {
            GuardianProfile profile = profileRepository.findByIdTenantIdAndIdGuardianProfileId(
                    tenantId, link.getGuardianProfileId()).orElse(null);
            return GuardianLinkResponse.from(link, profile);
        }).toList();
    }

    /**
     * Re-check the current ACTIVE guardian link for every child-specific read. The browser may
     * submit a student profile reference as a selector, but that reference grants no authority.
     */
    @Override
    @Transactional(readOnly = true)
    public StudentProfile requireActiveGuardianChild(
            UUID tenantId, TenantPrincipal principal, UUID requestedStudentProfileId) {
        if (principal == null || principal.userType() != UserType.GUARDIAN) {
            throw new UnauthorizedException("Guardian account required to view a linked child.");
        }
        if (!tenantId.equals(principal.tenantId())) {
            throw new UnauthorizedException("Tenant mismatch between path and authenticated guardian.");
        }
        return studentProfileRepository.findActiveChildrenByGuardianUser(tenantId, principal.userAccountId())
                .stream()
                .filter(child -> requestedStudentProfileId != null
                        && requestedStudentProfileId.equals(child.getStudentProfileId()))
                .findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("Linked child not found."));
    }

    /** Return only children connected to the authenticated guardian by an ACTIVE link. */
    @Transactional(readOnly = true)
    public List<GuardianChildResponse> listActiveChildren(UUID tenantId, TenantPrincipal principal) {
        if (principal.userType() != UserType.GUARDIAN) {
            throw new UnauthorizedException("Guardian account required to list linked children.");
        }
        return studentProfileRepository.findActiveChildrenByGuardianUser(tenantId, principal.userAccountId())
                .stream()
                .map(s -> new GuardianChildResponse(s.getStudentProfileId(), s.getInstitutionId(),
                        institutionRepository.findByIdTenantIdAndIdInstitutionId(tenantId, s.getInstitutionId())
                                .map(institution -> institution.getInstitutionType())
                                .orElseThrow(() -> new ResourceNotFoundException("Linked child institution not found.")),
                        s.getStudentCode(), s.getFullName(), s.getStatus(), isPrimaryGuardianForChild(tenantId, principal, s.getStudentProfileId())))
                .toList();
    }

    private boolean isPrimaryGuardianForChild(UUID tenantId, TenantPrincipal principal, UUID studentProfileId) {
        return linkRepository.findByIdTenantIdAndStudentProfileId(tenantId, studentProfileId).stream()
                .filter(link -> "ACTIVE".equals(link.getStatus()) && Boolean.TRUE.equals(link.getIsPrimary()))
                .anyMatch(link -> profileRepository.findByIdTenantIdAndIdGuardianProfileId(
                                tenantId, link.getGuardianProfileId())
                        .map(profile -> principal.userAccountId().equals(profile.getUserAccountId()))
                        .orElse(false));
    }

    @Transactional
    public GuardianLinkResponse linkGuardian(UUID tenantId, UUID studentProfileId,
            TenantPrincipal principal, LinkGuardianRequest request) {
        return linkGuardianInternal(tenantId, studentProfileId, principal, request, "GUARDIAN_LINK");
    }

    /** Bulk student import uses its existing USER_BULK_UPLOAD grant; no new permission is introduced. */
    @Transactional
    public GuardianLinkResponse linkGuardianForBulkImport(UUID tenantId, UUID studentProfileId,
            TenantPrincipal principal, LinkGuardianRequest request) {
        return linkGuardianInternal(tenantId, studentProfileId, principal, request, "USER_BULK_UPLOAD");
    }

    private GuardianLinkResponse linkGuardianInternal(UUID tenantId, UUID studentProfileId,
            TenantPrincipal principal, LinkGuardianRequest request, String actionCode) {
        StudentProfile student = student(tenantId, studentProfileId);
        authorizeAtStudent(tenantId, principal, actionCode, student);

        // Rule WF-21: Up to 3 guardians per student
        long currentCount = linkRepository.countByIdTenantIdAndStudentProfileIdAndStatusNot(tenantId, studentProfileId, "BLOCKED");
        if (currentCount >= 3) {
            throw new BusinessRuleViolationException("MAX_GUARDIANS_EXCEEDED",
                    "A student can have at most 3 guardians (Rule WF-21). Remove an existing guardian before adding another, or contact your Institution Admin if the current links are incorrect.");
        }

        // Rule WF-24: Exactly one primary guardian
        List<StudentGuardianLink> existingLinks = linkRepository.findByIdTenantIdAndStudentProfileId(tenantId, studentProfileId);
        boolean hasUsableLink = existingLinks.stream().anyMatch(l -> !"BLOCKED".equals(l.getStatus()));
        boolean shouldBePrimary = request.isPrimary() || !hasUsableLink;

        if (shouldBePrimary) {
            for (StudentGuardianLink existing : existingLinks) {
                if (Boolean.TRUE.equals(existing.getIsPrimary())) {
                    existing.setIsPrimary(false);
                    existing.setUpdatedAt(Instant.now());
                    existing.setUpdatedBy(principal.userAccountId());
                    linkRepository.save(existing);
                }
            }
        }

        // Only the MAIN guardian has a login; the others are contacts (owner decision 2026-12-04). A login that
        // already exists for this mobile number (for example the same parent of a brother or sister) is reused.
        String mobile = request.mobile().trim();
        UserAccount guardianAccount = userAccountRepository
                .findByIdTenantIdAndMobileAndUserType(tenantId, mobile, UserType.GUARDIAN)
                .filter(a -> a.getStatus() != UserAccountStatus.DEACTIVATED)
                .orElse(null);
        String temporaryPassword = null;
        if (guardianAccount == null && shouldBePrimary) {
            String email = request.email() == null ? "" : request.email().trim();
            if (email.isEmpty()) {
                throw new BusinessRuleViolationException("GUARDIAN_EMAIL_REQUIRED",
                        "The main guardian signs in with an email address. Enter one, or add this person as a contact and choose another main guardian.");
            }
            String institutionType = student.getInstitutionId() == null ? "SCHOOL" : institutionRepository
                    .findByIdTenantIdAndIdInstitutionId(tenantId, student.getInstitutionId())
                    .map(i -> i.getInstitutionType()).orElse("SCHOOL");
            String parentRole = "COLLEGE".equalsIgnoreCase(institutionType) ? "PARENT_COLLEGE" : "PARENT_SCHOOL";
            CreateUserResponse created = userAccountService.createUser(new RbacPrincipal(tenantId, principal.userAccountId()),
                    new CreateUserRequest(UserType.GUARDIAN, request.fullName().trim(), email, mobile, null,
                            parentRole, ScopeType.INSTITUTION, student.getInstitutionId(), null));
            temporaryPassword = created.temporaryPassword();
            guardianAccount = userAccountRepository.findById(new UserAccountId(tenantId, created.userAccountId()))
                    .orElseThrow(() -> new ResourceNotFoundException("The new guardian login could not be found."));
        }
        UUID guardianAccountId = guardianAccount == null ? null : guardianAccount.getId().getUserAccountId();

        // Matched by mobile to avoid duplicates (Rule WF-22)
        GuardianProfile profile = profileRepository.findByIdTenantIdAndMobile(tenantId, mobile).orElse(null);
        if (profile == null) {
            profile = profileRepository.save(GuardianProfile.builder()
                    .id(new GuardianProfileId(tenantId, UUID.randomUUID()))
                    .userAccountId(guardianAccountId)
                    .fullName(request.fullName())
                    .mobile(request.mobile())
                    .email(request.email() == null || request.email().isBlank() ? null : request.email().trim())
                    .createdBy(principal.userAccountId())
                    .updatedBy(principal.userAccountId())
                    .createdAt(Instant.now())
                    .updatedAt(Instant.now())
                    .rowVersion(1)
                    .build());
        } else if (profile.getUserAccountId() == null && guardianAccountId != null) {
            // A contact becomes the main guardian: it now has a login.
            profile.setUserAccountId(guardianAccountId);
            profile.setUpdatedBy(principal.userAccountId());
            profile.setUpdatedAt(Instant.now());
            profile = profileRepository.save(profile);
        }
        final GuardianProfile guardian = profile;
        final boolean hasLogin = guardian.getUserAccountId() != null;
        // FN-51 (23 Dec): a parent who already signs in (an ACTIVE account, e.g. the parent of a brother or sister)
        // sees the new child straight away. Only a login that has never been used waits for its first sign-in.
        final boolean loginAlreadyActive = hasLogin && userAccountRepository
                .findById(new UserAccountId(tenantId, guardian.getUserAccountId()))
                .map(a -> a.getStatus() == UserAccountStatus.ACTIVE).orElse(false);

        UUID linkId = UUID.randomUUID();
        StudentGuardianLink link = StudentGuardianLink.builder()
                .id(new StudentGuardianLinkId(tenantId, linkId))
                .studentProfileId(studentProfileId)
                .guardianProfileId(guardian.getGuardianProfileId())
                .relationship(request.relationship())
                .isPrimary(shouldBePrimary)
                // A guardian with a login becomes active at first sign-in; a contact has no sign-in to wait for.
                .status(hasLogin && !loginAlreadyActive ? "PENDING_ACTIVATION" : "ACTIVE")
                .createdBy(principal.userAccountId())
                .updatedBy(principal.userAccountId())
                .createdAt(Instant.now())
                .updatedAt(Instant.now())
                .rowVersion(1)
                .build();

        StudentGuardianLink saved = linkRepository.save(link);

        auditLogService.record(
                AuditEventType.GUARDIAN_LINKED,
                null,
                principal.userAccountId().toString(),
                tenantId.toString(),
                "Linked guardian " + guardian.getGuardianProfileId() + (hasLogin ? " (with sign-in)" : " (contact only)") + " to student " + studentProfileId
        );

        log.info("StudentGuardianLink {} created for student {} in tenant {}", linkId, studentProfileId, tenantId);

        GuardianLinkResponse response = GuardianLinkResponse.from(saved, guardian);
        return temporaryPassword == null ? response : response.withTemporaryPassword(temporaryPassword);
    }

    @Transactional
    public GuardianLinkResponse requestChange(
            UUID tenantId,
            UUID linkId,
            TenantPrincipal principal,
            GuardianChangeRequestDto request
    ) {
        StudentGuardianLink link = link(tenantId, linkId);
        StudentProfile student = student(tenantId, link.getStudentProfileId());
        UUID institutionId = student.getInstitutionId();
        authorizeAtStudent(tenantId, principal, "GUARDIAN_CHANGE_REQUEST", student);

        // Rule WF-23: Reason required
        if (request.reason() == null || request.reason().isBlank()) {
            throw new BusinessRuleViolationException("REASON_REQUIRED",
                    "Reason is required to request guardian change (Rule WF-23).");
        }
        String activeRole = TenantContext.currentActiveRoleCode();
        if (activeRole == null) {
            throw new UnauthorizedException("No active role: choose an active role before raising a guardian change.");
        }
        if (approvalInboxService.pendingRequestFor(tenantId, "STUDENT_GUARDIAN_LINK", linkId, "GUARDIAN_CHANGE").isPresent()) {
            throw new DuplicateResourceException("A change request for guardian link " + linkId + " is already pending.");
        }

        // The approver follows the institution type: School Principal for a school, Principal for a college.
        String approverRole = institutionId != null && institutionRepository
                .findByIdTenantIdAndIdInstitutionId(tenantId, institutionId)
                .map(i -> "SCHOOL".equalsIgnoreCase(i.getInstitutionType())).orElse(false)
                ? "SCHOOL_PRINCIPAL" : "PRINCIPAL_COLLEGE";

        java.util.List<String> standaloneRoles = ladderStepRoles(tenantId, institutionId,
                        com.edu360.api.approval.StandaloneSchoolApprovalChain.Kind.RECORDS, activeRole);
        if (standaloneRoles != null) approverRole = standaloneRoles.get(0);

        UUID approvalRequestId = UUID.randomUUID();
        Instant now = Instant.now();
        link.setChangeApprovalRequestId(approvalRequestId);
        link.setBlockReason(request.reason());
        link.setUpdatedAt(now);
        link.setUpdatedBy(principal.userAccountId());
        link.setRowVersion(link.getRowVersion() != null ? link.getRowVersion() + 1 : 1);
        StudentGuardianLink saved = linkRepository.save(link);

        approvalRequestRepository.save(ApprovalRequest.builder()
                .id(new ApprovalRequestId(tenantId, approvalRequestId))
                .institutionId(institutionId)
                .processCode("GUARDIAN_CHANGE")
                .status("PENDING")
                .subjectType("STUDENT_GUARDIAN_LINK")
                .subjectId(linkId)
                .requestedByUserId(principal.userAccountId())
                .requesterActiveRole(activeRole)
                .currentStepNo((short) 1)
                .createdAt(now).createdBy(principal.userAccountId())
                .updatedAt(now).updatedBy(principal.userAccountId())
                .rowVersion(1)
                .build());
        if (standaloneRoles != null) {
            approvalRequestRepository.flush();
            insertLadderSteps(tenantId, approvalRequestId, standaloneRoles, principal.userAccountId(),
                    java.time.OffsetDateTime.ofInstant(now, java.time.ZoneOffset.UTC));
        } else {
        approvalStepRepository.save(ApprovalStep.builder()
                .id(new ApprovalStepId(tenantId, UUID.randomUUID()))
                .approvalRequestId(approvalRequestId)
                .stepNo((short) 1)
                .approverRoleCode(approverRole)
                .decision("PENDING")
                .createdAt(now).createdBy(principal.userAccountId())
                .updatedAt(now).updatedBy(principal.userAccountId())
                .rowVersion(1)
                .build());
        }
        if (approvalCountPublisher != null) {
            approvalCountPublisher.publishForRole(tenantId, institutionId, approverRole);
        }

        GuardianProfile profile = profileRepository.findByIdTenantIdAndIdGuardianProfileId(
                tenantId, link.getGuardianProfileId()).orElse(null);

        auditLogService.record(
                AuditEventType.GUARDIAN_CHANGE_REQUESTED,
                null,
                principal.userAccountId().toString(),
                tenantId.toString(),
                "Requested guardian change for link " + linkId + " reason: " + request.reason()
        );

        log.info("Guardian change requested for link {} by {} in tenant {}", linkId, principal.userAccountId(), tenantId);

        return GuardianLinkResponse.from(saved, profile);
    }

    /**
     * Decides the pending change. P-02: needs an existing pending request (422), the decider is
     * not the requester (403), and the decision is the approval step itself, so it also needs the
     * step's approver role. Approval blocks the link (inbox side effect), rejection clears the request.
     */
    @Transactional
    public GuardianLinkResponse decideChange(
            UUID tenantId,
            UUID linkId,
            TenantPrincipal principal,
            GuardianChangeDecisionRequest request
    ) {
        StudentGuardianLink link = link(tenantId, linkId);
        StudentProfile student = student(tenantId, link.getStudentProfileId());
        authorizeAtStudent(tenantId, principal, "GUARDIAN_CHANGE_APPROVE", student);

        ApprovalRequest pending = approvalInboxService
                .pendingRequestFor(tenantId, "STUDENT_GUARDIAN_LINK", linkId, "GUARDIAN_CHANGE")
                .orElseThrow(() -> new BusinessRuleViolationException("NO_PENDING_REQUEST",
                        "Guardian link " + linkId + " has no pending change request to decide."));

        approvalInboxService.decideApproval(tenantId, pending.getId().getApprovalRequestId(),
                new DecideApprovalRequestDto(pending.getCurrentStepNo(), request.approved() ? "APPROVED" : "REJECTED",
                        request.decisionNotes(), null),
                principal.userAccountId());

        StudentGuardianLink saved = link(tenantId, linkId);
        GuardianProfile profile = profileRepository.findByIdTenantIdAndIdGuardianProfileId(
                tenantId, saved.getGuardianProfileId()).orElse(null);

        auditLogService.record(
                AuditEventType.GUARDIAN_CHANGE_APPROVED,
                null,
                principal.userAccountId().toString(),
                tenantId.toString(),
                "Guardian change decision for link " + linkId + ": " + (request.approved() ? "APPROVED" : "REJECTED")
        );

        log.info("Guardian change decision {} for link {} by {} in tenant {}",
                request.approved() ? "APPROVED" : "REJECTED", linkId, principal.userAccountId(), tenantId);

        return GuardianLinkResponse.from(saved, profile);
    }

    // ------------------------------------------------------------------------------------------

    private StudentProfile student(UUID tenantId, UUID studentProfileId) {
        return studentProfileRepository.findById(studentProfileId)
                .filter(s -> tenantId.equals(s.getTenantId()))
                .orElseThrow(() -> new ResourceNotFoundException("Student " + studentProfileId + " not found"));
    }

    private StudentGuardianLink link(UUID tenantId, UUID linkId) {
        return linkRepository.findByIdTenantIdAndIdStudentGuardianLinkId(tenantId, linkId)
                .orElseThrow(() -> new ResourceNotFoundException("Guardian link not found: " + linkId));
    }

    /**
     * 404 when the caller's own active assignment is at another institution (the record looks
     * missing), then the action at the student's institution (A-05).
     */
    private void authorizeAtStudent(UUID tenantId, TenantPrincipal principal, String actionCode, StudentProfile student) {
        permissionEvaluatorService.authorize(new RbacPrincipal(tenantId, principal.userAccountId()), actionCode,
                scopeAtStudent(tenantId, principal, student), RbacTarget.NONE);
    }

    private RbacScope scopeAtStudent(UUID tenantId, TenantPrincipal principal, StudentProfile student) {
        RbacPrincipal rbac = new RbacPrincipal(tenantId, principal.userAccountId());
        UUID institutionId = student.getInstitutionId();
        boolean elsewhere = permissionEvaluatorService.activeAssignment(rbac)
                .map(a -> a.getScopeType() != ScopeType.TENANT && !Objects.equals(a.getInstitutionId(), institutionId))
                .orElse(false);
        if (elsewhere) {
            throw new ResourceNotFoundException("Student " + student.getStudentProfileId() + " not found");
        }
        return permissionEvaluatorService.targetScope(rbac, institutionId, null);
    }
}
