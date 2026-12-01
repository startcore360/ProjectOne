package com.edu360.api.imports;

import java.util.UUID;
import java.util.List;
import java.util.HashSet;
import java.util.Set;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.exception.BusinessRuleViolationException;
import com.edu360.api.guardian.GuardianLinkService;
import com.edu360.api.guardian.dto.LinkGuardianRequest;
import com.edu360.api.identity.StudentCreateRequest;
import com.edu360.api.identity.StudentCreationService;
import com.edu360.api.identity.StudentProfileResponse;
import com.edu360.api.identity.UserAccountRepository;
import com.edu360.api.identity.UserAccountService;
import com.edu360.api.identity.UserAccountStatus;
import com.edu360.api.identity.UserType;
import com.edu360.api.institution.InstitutionRepository;
import com.edu360.api.rbac.RbacPrincipal;
import com.edu360.api.rbac.ScopeType;
import com.edu360.api.rbac.dto.CreateUserRequest;
import com.edu360.api.rbac.dto.CreateUserResponse;

import lombok.RequiredArgsConstructor;

/**
 * Commits each validated CSV row independently so GOOD_ROWS_ONLY can preserve successful rows
 * when a later row fails. Student rows use the normal student profile/enrolment lifecycle.
 */
@Service
@RequiredArgsConstructor
public class UserBulkImportRowService {
    private final UserAccountService userAccounts;
    private final StudentCreationService students;
    private final GuardianLinkService guardianLinks;
    private final UserAccountRepository accountRepository;
    private final InstitutionRepository institutions;

    /** Guardian columns of one student row. Mobile must already be E.164. */
    public record GuardianRow(String fullName, String relationship, String mobile, String email) {
        public boolean present() {
            return mobile != null && !mobile.isBlank();
        }
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void createUser(RbacPrincipal actor, CreateUserRequest request) {
        userAccounts.createUser(actor, request);
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public CreateUserResponse createUserWithCredentials(RbacPrincipal actor, CreateUserRequest request) {
        return userAccounts.createUser(actor, request);
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public StudentProfileResponse createStudent(TenantPrincipal actor, StudentCreateRequest request) {
        return students.create(actor, request);
    }

    /**
     * One transaction per row: the student, the enrolment, and (when the row has one) the guardian
     * and the link. If the guardian step fails the student is rolled back too, so the owner never
     * ends up with a half-imported family and can fix the row and import it again.
     * A guardian whose mobile already exists (a brother or sister imported earlier) is reused, not
     * duplicated (Rule WF-22). A new guardian needs an e-mail because sign-in is e-mail based.
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public StudentProfileResponse createStudentWithGuardian(TenantPrincipal actor, StudentCreateRequest request,
            GuardianRow guardian) {
        return createStudentWithGuardians(actor, request, guardian == null ? List.of() : List.of(guardian));
    }

    /**
     * Student, enrolment and up to two guardian links commit or roll back as one row.
     * Guardian accounts are reused by tenant-scoped mobile across siblings.
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public StudentProfileResponse createStudentWithGuardians(TenantPrincipal actor, StudentCreateRequest request,
            List<GuardianRow> guardians) {
        StudentProfileResponse student = students.create(actor, request);
        if (guardians == null || guardians.isEmpty()) return student;
        UUID tenantId = actor.tenantId();
        Set<String> linkedMobiles = new HashSet<>();
        for (GuardianRow guardian : guardians) {
            if (guardian == null || !guardian.present() || !linkedMobiles.add(guardian.mobile())) continue;
            boolean exists = accountRepository
                    .findByIdTenantIdAndMobileAndUserType(tenantId, guardian.mobile(), UserType.GUARDIAN)
                    .filter(a -> a.getStatus() != UserAccountStatus.DEACTIVATED).isPresent();
            if (!exists) {
                if (guardian.email() == null || guardian.email().isBlank()) {
                    throw new BusinessRuleViolationException("GUARDIAN_EMAIL_REQUIRED",
                            "A new guardian needs an email address to sign in. Add the email to guardian1Email or guardian2Email, or remove the guardian details from this row. Contact your Institution Admin if you cannot provide an email.");
                }
                String institutionType = institutions
                        .findByIdTenantIdAndIdInstitutionId(tenantId, request.institutionId())
                        .map(i -> i.getInstitutionType()).orElse("SCHOOL");
                String parentRole = "COLLEGE".equalsIgnoreCase(institutionType) ? "PARENT_COLLEGE" : "PARENT_SCHOOL";
                userAccounts.createUserForBulkImport(new RbacPrincipal(tenantId, actor.userAccountId()), new CreateUserRequest(
                        UserType.GUARDIAN, guardian.fullName(), guardian.email(), guardian.mobile(), null,
                        parentRole, ScopeType.INSTITUTION, request.institutionId(), null));
            }
            guardianLinks.linkGuardianForBulkImport(tenantId, student.id(), actor, new LinkGuardianRequest(
                    guardian.fullName(), guardian.mobile(), guardian.email(),
                    normalizeRelationship(guardian.relationship()),
                    linkedMobiles.size() == 1));
        }
        return student;
    }

    private String normalizeRelationship(String relationship) {
        if (relationship == null || relationship.isBlank()) return "OTHER";
        String normalized = relationship.trim().toUpperCase(java.util.Locale.ROOT).replaceAll("[^A-Z]+", "_");
        return switch (normalized) {
            case "FATHER" -> "FATHER";
            case "MOTHER" -> "MOTHER";
            case "LEGAL_GUARDIAN" -> "LEGAL_GUARDIAN";
            case "LOCAL_SPONSOR" -> "LOCAL_SPONSOR";
            default -> "OTHER";
        };
    }
}
