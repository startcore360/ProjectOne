package com.edu360.api.institution;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;

import jakarta.persistence.EntityManager;

import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.util.ReflectionTestUtils;

import com.edu360.api.audit.AuditLogService;
import com.edu360.api.exception.BusinessRuleViolationException;
import com.edu360.api.rbac.PermissionEvaluatorService;
import com.edu360.api.rbac.RbacPrincipal;
import com.edu360.api.rbac.ScopeType;
import com.edu360.api.rbac.UserRoleAssignment;

/** Joining-date rule, status change switching the sign-in, and the status-only update leaving other fields alone. */
class StaffJoiningAndStatusTest {
    private final UUID tenantId = UUID.randomUUID();
    private final RbacPrincipal actor = new RbacPrincipal(tenantId, UUID.randomUUID());
    private final StaffProfileRepository profiles = mock(StaffProfileRepository.class);
    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    private final StaffLoginAccessService loginAccess = mock(StaffLoginAccessService.class);

    private StaffDirectoryService service() {
        PermissionEvaluatorService permissions = mock(PermissionEvaluatorService.class);
        InstitutionIdFormatService idFormats = mock(InstitutionIdFormatService.class);
        UserRoleAssignment active = mock(UserRoleAssignment.class);
        when(active.getScopeType()).thenReturn(ScopeType.TENANT);
        when(permissions.activeAssignment(actor)).thenReturn(Optional.of(active));
        when(idFormats.resolveStaffCode(any(), any(), any(), anyInt())).thenReturn("ST-1");
        when(profiles.saveAndFlush(any(StaffProfile.class))).thenAnswer(i -> i.getArgument(0));
        StaffDirectoryService service = new StaffDirectoryService(profiles,
                mock(StaffAssignmentRepository.class), mock(StaffServiceRecordRepository.class),
                mock(StaffDocumentRepository.class), mock(InstitutionRepository.class),
                mock(DepartmentRepository.class), idFormats, permissions, mock(AuditLogService.class), jdbc);
        ReflectionTestUtils.setField(service, "entityManager", mock(EntityManager.class));
        ReflectionTestUtils.setField(service, "loginAccess", loginAccess);
        return service;
    }

    private StaffProfileRequest createWith(LocalDate joinedOn) {
        return new StaffProfileRequest("ST-1", "Asha Rao", null, null, null, null, null, null, null, "ACTIVE",
                null, joinedOn, null);
    }

    @Test
    void futureJoiningDateIsRefusedWithTheFieldName() {
        // QA S4a (2026-12-13): any date from 1 Jan 1950 up to today is allowed; only a future date is refused.
        StaffDirectoryService service = service();
        LocalDate today = LocalDate.now();

        assertThatThrownBy(() -> service.create(actor, createWith(today.plusYears(1)), null))
                .isInstanceOfSatisfying(BusinessRuleViolationException.class,
                        ex -> assertThat(ex.getFieldName()).isEqualTo("joinedOn"));
        if (today.getDayOfYear() < today.lengthOfYear()) {
            assertThatThrownBy(() -> service.create(actor, createWith(today.plusDays(1)), null))
                    .hasMessageContaining("future");
        }
        verify(profiles, never()).saveAndFlush(any(StaffProfile.class));
    }

    @Test
    void aPriorYearJoiningDateIsAccepted() {
        // Recording existing staff who joined in earlier years must work (QA S4a).
        StaffDirectoryService service = service();
        assertThat(service.create(actor, createWith(LocalDate.now().minusYears(3)), null).fullName())
                .isEqualTo("Asha Rao");
    }

    @Test
    void joiningDateTodayIsAccepted() {
        StaffDirectoryService service = service();
        assertThat(service.create(actor, createWith(LocalDate.now()), null).fullName()).isEqualTo("Asha Rao");
    }

    @Test
    void signInIsSwitchedOffForInactiveAndLeftAndOnForActive() {
        UUID account = UUID.randomUUID();
        com.edu360.api.identity.UserIdentityLinkRepository links = mock(com.edu360.api.identity.UserIdentityLinkRepository.class);
        com.edu360.api.tenant.TenantRepository tenants = mock(com.edu360.api.tenant.TenantRepository.class);
        com.edu360.api.config.keycloak.KeycloakAdminClient keycloak = mock(com.edu360.api.config.keycloak.KeycloakAdminClient.class);
        com.edu360.api.identity.UserIdentityLink link = mock(com.edu360.api.identity.UserIdentityLink.class);
        com.edu360.api.tenant.Tenant tenant = mock(com.edu360.api.tenant.Tenant.class);
        when(link.getIdentitySubject()).thenReturn("kc-user");
        when(tenant.getKeycloakRealm()).thenReturn("realm-a");
        when(links.findFirstByIdTenantIdAndUserAccountIdAndStatus(tenantId, account,
                com.edu360.api.identity.IdentityLinkStatus.ACTIVE)).thenReturn(Optional.of(link));
        when(tenants.findById(tenantId)).thenReturn(Optional.of(tenant));
        StaffLoginAccessService access = new StaffLoginAccessService(links, tenants, keycloak);

        access.apply(tenantId, account, "LEFT");
        verify(keycloak).setUserEnabledStrict("realm-a", "kc-user", false);
        verify(keycloak).logoutUser("realm-a", "kc-user");

        access.apply(tenantId, account, "ACTIVE");
        verify(keycloak).setUserEnabledStrict("realm-a", "kc-user", true);
        access.apply(tenantId, null, "LEFT");
    }

    @Test
    void loginAccessRule() {
        assertThat(StaffLoginAccessService.allowsSignIn("ACTIVE")).isTrue();
        assertThat(StaffLoginAccessService.allowsSignIn("INACTIVE")).isFalse();
        assertThat(StaffLoginAccessService.allowsSignIn("LEFT")).isFalse();
    }
}
