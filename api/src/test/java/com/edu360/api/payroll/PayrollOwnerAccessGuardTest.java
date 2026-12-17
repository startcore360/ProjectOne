package com.edu360.api.payroll;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.edu360.api.exception.UnauthorizedException;
import com.edu360.api.rbac.PermissionEvaluatorService;
import com.edu360.api.rbac.RbacPrincipal;
import com.edu360.api.rbac.TenantHandoverService;

@ExtendWith(MockitoExtension.class)
class PayrollOwnerAccessGuardTest {
    @Mock PermissionEvaluatorService permissions;
    @Mock TenantHandoverService handovers;
    @InjectMocks PayrollOwnerAccessGuard guard;

    @Test
    @DisplayName("An owner cannot bypass a payroll handover without using the existing reason-backed Step in")
    void handedOverPayrollRequiresStepIn() {
        UUID tenant=UUID.randomUUID(), user=UUID.randomUUID(), institution=UUID.randomUUID();
        RbacPrincipal owner=new RbacPrincipal(tenant,user);
        when(permissions.isOwnerPost(owner)).thenReturn(true);
        when(handovers.list(owner)).thenReturn(List.of(new TenantHandoverService.GroupState(
                "payroll","Salary and payroll",true,null,List.of())));

        assertThrows(UnauthorizedException.class, () -> guard.authorize(
                owner,institution,"STAFF_RECORD_MANAGE","PAYROLL_GENERATE",null));
    }

    @Test
    @DisplayName("An owner can use the existing staff-record permission while payroll is not handed over")
    void ownerUsesExistingPermissionBeforeHandover() {
        UUID tenant=UUID.randomUUID(), user=UUID.randomUUID(), institution=UUID.randomUUID();
        RbacPrincipal owner=new RbacPrincipal(tenant,user);
        when(permissions.isOwnerPost(owner)).thenReturn(true);
        when(handovers.list(owner)).thenReturn(List.of(new TenantHandoverService.GroupState(
                "payroll","Salary and payroll",false,Instant.now().plusSeconds(120),List.of())));

        guard.authorize(owner,institution,"STAFF_RECORD_MANAGE","PAYROLL_GENERATE",null);

        verify(permissions).authorize(eq(owner),eq("STAFF_RECORD_MANAGE"),any(),any());
    }
}
