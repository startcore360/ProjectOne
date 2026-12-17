package com.edu360.api.rbac;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.edu360.api.exception.BusinessRuleViolationException;
import com.edu360.api.exception.UnauthorizedException;
import com.edu360.api.rbac.dto.StandardRoleResponse;
import com.edu360.api.tenant.Tenant;
import com.edu360.api.tenant.TenantContext;
import com.edu360.api.tenant.TenantRepository;

/** TPA-03: the owner of a standalone school changes the school's copy of a standard role. */
class StandardRoleEditServiceTest {

    private static final String TARGET = "SCHOOL_PRINCIPAL";

    private RbacTestWorld world;
    private StandardRoleEditService service;
    private final TenantRepository tenantRepository = mock(TenantRepository.class);
    private UUID owner;

    @BeforeEach
    void setUp() {
        world = new RbacTestWorld();
        StandardRoleActionRepository defaults = roleCode -> RbacTestWorld.STANDARD_ROLE_ACTIONS
                .getOrDefault(roleCode, List.of()).stream().map(code -> {
                    StandardRoleAction row = mock(StandardRoleAction.class);
                    lenient().when(row.getActionCode()).thenReturn(code);
                    return row;
                }).toList();
        RoleAssignmentService assignments = mock(RoleAssignmentService.class);
        lenient().when(assignments.createRoleDefinitionFromStandard(any(), any(), any()))
                .thenAnswer(inv -> world.standardRole(inv.getArgument(2)));
        lenient().doAnswer(inv -> {
            Collection<String> codes = inv.getArgument(2);
            world.roleActions.removeIf(row -> row.getRoleDefinitionId().equals(inv.getArgument(1))
                    && codes.contains(row.getActionCode()));
            return null;
        }).when(world.roleActionRepository).deleteByIdTenantIdAndRoleDefinitionIdAndActionCodeIn(any(), any(), any());
        tenantType("STANDALONE_SCHOOL");
        service = new StandardRoleEditService(world.roleDefinitionRepository, world.roleActionRepository,
                world.actionCatalogRepository, world.standardRoleRepository, defaults,
                world.userRoleAssignmentRepository, tenantRepository, world.evaluator, assignments,
                world.auditLogService);
        owner = world.user("Owner");
        world.assign(owner, "SCHOOL_ADMIN", ScopeType.TENANT, null, null);
        world.signIn(owner);
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    private void tenantType(String type) {
        Tenant tenant = mock(Tenant.class);
        lenient().when(tenant.getTenantType()).thenReturn(type);
        lenient().when(tenantRepository.findById(world.tenantId)).thenReturn(Optional.of(tenant));
    }

    private RbacPrincipal me() {
        return world.principal(owner);
    }

    @Test
    @DisplayName("Owner removes one permission and adds one; reset restores the standard list")
    void changeAndReset() {
        StandardRoleResponse before = service.get(me(), TARGET);
        assertThat(before.editable()).isTrue();
        assertThat(before.changedFromDefault()).isFalse();
        String remove = before.actionCodes().stream().filter(before.editableActionCodes()::contains).findFirst().orElseThrow();
        String add = before.editableActionCodes().stream().filter(code -> !before.actionCodes().contains(code)
                && RbacTestWorld.standardRoleHolds("SCHOOL_ADMIN", code)).findFirst().orElseThrow();

        List<String> wanted = new ArrayList<>(before.actionCodes());
        wanted.remove(remove);
        wanted.add(add);
        StandardRoleResponse after = service.update(me(), TARGET, wanted);

        assertThat(after.actionCodes()).containsExactlyInAnyOrderElementsOf(wanted);
        assertThat(after.changedFromDefault()).isTrue();
        assertThat(world.auditRows).isNotEmpty();

        StandardRoleResponse reset = service.reset(me(), TARGET);
        assertThat(reset.actionCodes()).containsExactlyInAnyOrderElementsOf(before.actionCodes());
        assertThat(reset.changedFromDefault()).isFalse();
    }

    @Test
    @DisplayName("An approval step cannot be added or removed (CR-10)")
    void approvalStepsStay() {
        StandardRoleResponse before = service.get(me(), TARGET);
        String approval = before.actionCodes().stream()
                .filter(code -> RbacTestWorld.ACTIONS.get(code).approval()
                        && !PermissionEvaluatorService.isLockedForCustomRoles(code))
                .findFirst().orElseThrow();
        List<String> wanted = new ArrayList<>(before.actionCodes());
        wanted.remove(approval);

        assertThatThrownBy(() -> service.update(me(), TARGET, wanted))
                .isInstanceOf(BusinessRuleViolationException.class)
                .extracting(e -> ((BusinessRuleViolationException) e).getErrorCode())
                .isEqualTo("APPROVAL_ACTION_FORBIDDEN");
    }

    @Test
    @DisplayName("The owner cannot change their own role (CR-04)")
    void ownRoleStays() {
        assertThat(service.get(me(), "SCHOOL_ADMIN").editable()).isFalse();
        assertThatThrownBy(() -> service.update(me(), "SCHOOL_ADMIN", List.of("USER_VIEW")))
                .isInstanceOf(UnauthorizedException.class);
    }

    @Test
    @DisplayName("A university tenant cannot change standard roles")
    void universityCannot() {
        tenantType("UNIVERSITY");
        assertThat(service.get(me(), TARGET).editable()).isFalse();
        assertThatThrownBy(() -> service.reset(me(), TARGET)).isInstanceOf(UnauthorizedException.class);
    }
}
