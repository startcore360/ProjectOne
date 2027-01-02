package com.edu360.api.imports;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.guardian.GuardianLinkService;
import com.edu360.api.guardian.dto.LinkGuardianRequest;
import com.edu360.api.identity.*;
import com.edu360.api.institution.*;
import com.edu360.api.rbac.RbacPrincipal;
import com.edu360.api.rbac.dto.CreateUserRequest;

@ExtendWith(MockitoExtension.class)
class UserBulkImportRowServiceTest {
    @Mock UserAccountService users;
    @Mock StudentCreationService students;
    @Mock GuardianLinkService guardianLinks;
    @Mock UserAccountRepository accounts;
    @Mock InstitutionRepository institutions;

    private final UUID tenant = UUID.randomUUID();
    private final UUID institution = UUID.randomUUID();
    private final UUID actorId = UUID.randomUUID();
    private final UUID studentId = UUID.randomUUID();
    private final TenantPrincipal actor = new TenantPrincipal(tenant, actorId, UserType.STAFF, "Registrar", false);
    private UserBulkImportRowService service;

    @BeforeEach void setUp() { service = new UserBulkImportRowService(users, students, guardianLinks, accounts, institutions); }

    @Test void twoGuardianSlotsReuseExistingMobileAndCreateOnlyNewGuardian() {
        UserAccount existing = mock(UserAccount.class);
        when(existing.getStatus()).thenReturn(UserAccountStatus.ACTIVE);
        when(accounts.findByIdTenantIdAndMobileAndUserType(tenant, "+919876543210", UserType.GUARDIAN))
                .thenReturn(Optional.of(existing));
        when(accounts.findByIdTenantIdAndMobileAndUserType(tenant, "+919876543211", UserType.GUARDIAN))
                .thenReturn(Optional.empty());
        Institution institutionRecord = mock(Institution.class);
        when(institutionRecord.getInstitutionType()).thenReturn("COLLEGE");
        when(institutions.findByIdTenantIdAndIdInstitutionId(tenant, institution))
                .thenReturn(Optional.of(institutionRecord));
        when(students.create(eq(actor), any(StudentCreateRequest.class))).thenReturn(student());
        when(guardianLinks.linkGuardianForBulkImport(eq(tenant), eq(studentId), eq(actor), any(LinkGuardianRequest.class)))
                .thenReturn(null);

        service.createStudentWithGuardians(actor, request(), List.of(
                new UserBulkImportRowService.GuardianRow("Existing Guardian", "Mother", "+919876543210", null),
                new UserBulkImportRowService.GuardianRow("New Guardian", "Father", "+919876543211", "new@example.edu")));

        verify(users, times(1)).createUserForBulkImport(any(RbacPrincipal.class), any(CreateUserRequest.class));
        verify(guardianLinks, times(2)).linkGuardianForBulkImport(eq(tenant), eq(studentId), eq(actor), any(LinkGuardianRequest.class));
    }

    @Test void repeatedMobileWithinSameRowCreatesOnlyOneLink() {
        UserAccount existing = mock(UserAccount.class);
        when(existing.getStatus()).thenReturn(UserAccountStatus.ACTIVE);
        when(accounts.findByIdTenantIdAndMobileAndUserType(tenant, "+919876543210", UserType.GUARDIAN))
                .thenReturn(Optional.of(existing));
        when(students.create(eq(actor), any(StudentCreateRequest.class))).thenReturn(student());
        when(guardianLinks.linkGuardianForBulkImport(eq(tenant), eq(studentId), eq(actor), any(LinkGuardianRequest.class)))
                .thenReturn(null);

        service.createStudentWithGuardians(actor, request(), List.of(
                new UserBulkImportRowService.GuardianRow("Guardian One", "Mother", "+919876543210", null),
                new UserBulkImportRowService.GuardianRow("Guardian Two", "Parent", "+919876543210", null)));

        verify(guardianLinks, times(1)).linkGuardianForBulkImport(eq(tenant), eq(studentId), eq(actor), any(LinkGuardianRequest.class));
        verifyNoInteractions(users);
    }

    @Test void newGuardianWithoutEmailFailsTheWholeRow() {
        when(students.create(eq(actor), any(StudentCreateRequest.class))).thenReturn(student());
        when(accounts.findByIdTenantIdAndMobileAndUserType(tenant, "+919876543211", UserType.GUARDIAN))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.createStudentWithGuardians(actor, request(), List.of(
                new UserBulkImportRowService.GuardianRow("New Guardian", "Mother", "+919876543211", null))))
                .isInstanceOf(com.edu360.api.exception.BusinessRuleViolationException.class)
                .hasMessageContaining("A new guardian needs an email address");
        verify(guardianLinks, never()).linkGuardianForBulkImport(any(), any(), any(), any());
    }

    @Test void studentFamilyRowMethodUsesRequiresNewTransaction() throws Exception {
        Transactional tx = UserBulkImportRowService.class
                .getMethod("createStudentWithGuardians", TenantPrincipal.class, StudentCreateRequest.class, List.class)
                .getAnnotation(Transactional.class);
        org.assertj.core.api.Assertions.assertThat(tx.propagation()).isEqualTo(Propagation.REQUIRES_NEW);
    }

    private StudentCreateRequest request() {
        return new StudentCreateRequest(institution, "Student", null, null, UUID.randomUUID(), UUID.randomUUID(), false);
    }
    private StudentProfileResponse student() {
        return new StudentProfileResponse(studentId, null, institution, "ADM-01", "Student",
                null, null, null, null, "ACTIVE", null, null, null, null, null, null);
    }
}
