package com.edu360.api.approval;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.edu360.api.approval.StandaloneSchoolApprovalChain.Kind;
import com.edu360.api.exception.BusinessRuleViolationException;
import com.edu360.api.tenant.StandaloneSchoolPolicy;

class StandaloneSchoolApprovalsTest {

    private final StandaloneSchoolPolicy policy = mock(StandaloneSchoolPolicy.class);
    private final ApprovalRouting routing = mock(ApprovalRouting.class);
    private final StandaloneSchoolApprovals approvals = new StandaloneSchoolApprovals(policy, routing);
    private final UUID tenant = UUID.randomUUID();
    private final UUID institution = UUID.randomUUID();

    @Test
    void otherTenantTypesGetNullAndNothingIsLookedUp() {
        when(policy.isStandaloneSchool(tenant)).thenReturn(false);
        for (Kind kind : Kind.values()) {
            assertNull(approvals.stepRoles(tenant, institution, kind, "SCHOOL_ACCOUNTANT"));
        }
        verifyNoInteractions(routing);
    }

    @Test
    void standaloneSchoolGetsPrincipalThenManagement() {
        when(policy.isStandaloneSchool(tenant)).thenReturn(true);
        when(routing.anyHolder(eq(tenant), any(), eq(institution))).thenReturn(true);
        assertEquals(List.of("SCHOOL_PRINCIPAL", "MANAGEMENT"),
                approvals.stepRoles(tenant, institution, Kind.MONEY, "SCHOOL_ACCOUNTANT"));
    }

    @Test
    void standaloneSchoolWithNobodyIsRefusedClearly() {
        when(policy.isStandaloneSchool(tenant)).thenReturn(true);
        when(routing.anyHolder(eq(tenant), any(), eq(institution))).thenReturn(false);
        BusinessRuleViolationException ex = assertThrows(BusinessRuleViolationException.class,
                () -> approvals.stepRoles(tenant, institution, Kind.MONEY, "SCHOOL_ACCOUNTANT"));
        assertEquals("NO_APPROVER_AVAILABLE", ex.getErrorCode());
    }
}
