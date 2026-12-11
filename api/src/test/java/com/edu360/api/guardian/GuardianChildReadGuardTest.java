package com.edu360.api.guardian;

import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.edu360.api.approval.ApprovalInboxService;
import com.edu360.api.approval.ApprovalRequestRepository;
import com.edu360.api.approval.ApprovalStepRepository;
import com.edu360.api.audit.AuditLogService;
import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.exception.ResourceNotFoundException;
import com.edu360.api.exception.UnauthorizedException;
import com.edu360.api.identity.StudentProfile;
import com.edu360.api.identity.StudentProfileRepository;
import com.edu360.api.identity.UserType;
import com.edu360.api.institution.InstitutionRepository;
import com.edu360.api.rbac.PermissionEvaluatorService;
import com.edu360.api.guardian.StudentGuardianLinkRepository;
import com.edu360.api.guardian.GuardianProfileRepository;
import com.edu360.api.identity.UserAccountRepository;

class GuardianChildReadGuardTest {

    private final UUID tenantId = UUID.randomUUID();
    private final UUID guardianUserId = UUID.randomUUID();
    private final UUID linkedStudentId = UUID.randomUUID();
    private final UUID forgedStudentId = UUID.randomUUID();
    private final StudentProfileRepository students = mock(StudentProfileRepository.class);
    private GuardianLinkService service;
    private TenantPrincipal guardian;

    @BeforeEach
    void setUp() {
        service = new GuardianLinkService(
                mock(StudentGuardianLinkRepository.class),
                mock(GuardianProfileRepository.class),
                mock(PermissionEvaluatorService.class),
                mock(AuditLogService.class),
                mock(ApprovalRequestRepository.class),
                mock(ApprovalStepRepository.class),
                students,
                mock(InstitutionRepository.class),
                mock(ApprovalInboxService.class),
                mock(UserAccountRepository.class),
                mock(com.edu360.api.identity.UserAccountService.class));
        guardian = new TenantPrincipal(tenantId, guardianUserId, UserType.GUARDIAN, "Guardian", false);
    }

    @Test
    void returnsOnlyAChildInTheAuthenticatedGuardiansCurrentActiveLinkList() {
        StudentProfile linkedChild = new StudentProfile(
                linkedStudentId, tenantId, UUID.randomUUID(), null, "STU-01", "ACTIVE");
        when(students.findActiveChildrenByGuardianUser(tenantId, guardianUserId))
                .thenReturn(List.of(linkedChild));

        StudentProfile result = service.requireActiveGuardianChild(tenantId, guardian, linkedStudentId);

        assertSame(linkedChild, result);
        verify(students).findActiveChildrenByGuardianUser(tenantId, guardianUserId);
    }

    @Test
    void refusesAStudentReferenceThatIsNotLinkedToTheAuthenticatedGuardian() {
        StudentProfile linkedChild = new StudentProfile(
                linkedStudentId, tenantId, UUID.randomUUID(), null, "STU-01", "ACTIVE");
        when(students.findActiveChildrenByGuardianUser(tenantId, guardianUserId))
                .thenReturn(List.of(linkedChild));

        ResourceNotFoundException refused = assertThrows(ResourceNotFoundException.class,
                () -> service.requireActiveGuardianChild(tenantId, guardian, forgedStudentId));
        org.junit.jupiter.api.Assertions.assertEquals("Linked child not found.", refused.getMessage());
        verify(students).findActiveChildrenByGuardianUser(tenantId, guardianUserId);
    }

    @Test
    void refusesNonGuardianAndCrossTenantRequests() {
        TenantPrincipal student = new TenantPrincipal(
                tenantId, guardianUserId, UserType.STUDENT, "Student", false);
        assertThrows(UnauthorizedException.class,
                () -> service.requireActiveGuardianChild(tenantId, student, linkedStudentId));

        TenantPrincipal otherTenantGuardian = new TenantPrincipal(
                UUID.randomUUID(), guardianUserId, UserType.GUARDIAN, "Guardian", false);
        assertThrows(UnauthorizedException.class,
                () -> service.requireActiveGuardianChild(tenantId, otherTenantGuardian, linkedStudentId));
    }
}
