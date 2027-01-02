package com.edu360.api.guardian;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.edu360.api.approval.ApprovalInboxService;
import com.edu360.api.approval.ApprovalRequestRepository;
import com.edu360.api.approval.ApprovalStepRepository;
import com.edu360.api.audit.AuditLogService;
import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.guardian.dto.LinkGuardianRequest;
import com.edu360.api.identity.StudentProfile;
import com.edu360.api.identity.StudentProfileRepository;
import com.edu360.api.identity.UserAccount;
import com.edu360.api.identity.UserAccountId;
import com.edu360.api.identity.UserAccountRepository;
import com.edu360.api.identity.UserAccountService;
import com.edu360.api.identity.UserAccountStatus;
import com.edu360.api.identity.UserType;
import com.edu360.api.institution.InstitutionRepository;
import com.edu360.api.rbac.PermissionEvaluatorService;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** FN-51: a parent who already signs in sees a newly linked child at once; a never-used login still waits. */
class GuardianLinkActiveParentTest {
    private final UUID tenant = UUID.randomUUID(), studentId = UUID.randomUUID(), parentUser = UUID.randomUUID();
    private final StudentGuardianLinkRepository links = mock(StudentGuardianLinkRepository.class);
    private final GuardianProfileRepository profiles = mock(GuardianProfileRepository.class);
    private final StudentProfileRepository students = mock(StudentProfileRepository.class);
    private final UserAccountRepository accounts = mock(UserAccountRepository.class);
    private final PermissionEvaluatorService permissions = mock(PermissionEvaluatorService.class);
    private final GuardianLinkService service = new GuardianLinkService(links, profiles, permissions,
            mock(AuditLogService.class), mock(ApprovalRequestRepository.class), mock(ApprovalStepRepository.class),
            students, mock(InstitutionRepository.class), mock(ApprovalInboxService.class), accounts,
            mock(UserAccountService.class));

    @ParameterizedTest
    @CsvSource({"ACTIVE,ACTIVE", "PENDING_ACTIVATION,PENDING_ACTIVATION"})
    void linkStatusFollowsTheParentsAccount(UserAccountStatus accountStatus, String expectedLink) {
        when(students.findById(studentId)).thenReturn(Optional.of(
                new StudentProfile(studentId, tenant, UUID.randomUUID(), null, "STU-9", "ACTIVE")));
        when(permissions.activeAssignment(any())).thenReturn(Optional.empty());
        when(links.findByIdTenantIdAndStudentProfileId(tenant, studentId)).thenReturn(List.of());
        UserAccount account = mock(UserAccount.class);
        when(account.getStatus()).thenReturn(accountStatus);
        when(account.getId()).thenReturn(new UserAccountId(tenant, parentUser));
        when(accounts.findByIdTenantIdAndMobileAndUserType(eq(tenant), anyString(), eq(UserType.GUARDIAN)))
                .thenReturn(Optional.of(account));
        when(accounts.findById(new UserAccountId(tenant, parentUser))).thenReturn(Optional.of(account));
        GuardianProfile existing = GuardianProfile.builder().id(new GuardianProfileId(tenant, UUID.randomUUID()))
                .userAccountId(parentUser).fullName("Ravi").mobile("+919876500002").build();
        when(profiles.findByIdTenantIdAndMobile(eq(tenant), anyString())).thenReturn(Optional.of(existing));
        when(links.save(any(StudentGuardianLink.class))).thenAnswer(inv -> inv.getArgument(0));

        var response = service.linkGuardian(tenant, studentId,
                new TenantPrincipal(tenant, UUID.randomUUID(), UserType.STAFF, "Admin", false),
                new LinkGuardianRequest("Ravi", "+919876500002", null, "FATHER", true));

        assertThat(response.status()).isEqualTo(expectedLink);
    }
}
