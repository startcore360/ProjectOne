package com.edu360.api.approval;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.edu360.api.approval.StandaloneSchoolApprovalChain.Kind;
import com.edu360.api.exception.BusinessRuleViolationException;
import com.edu360.api.tenant.StandaloneCollegePolicy;

class StandaloneCollegeApprovalsTest {

    private final StandaloneCollegePolicy policy = mock(StandaloneCollegePolicy.class);
    private final ApprovalRouting routing = mock(ApprovalRouting.class);
    private final StandaloneSchoolApprovals writer = mock(StandaloneSchoolApprovals.class);
    private final StandaloneCollegeApprovals approvals = new StandaloneCollegeApprovals(policy, routing, writer);
    private final UUID tenant = UUID.randomUUID();
    private final UUID institution = UUID.randomUUID();

    @Test
    void schoolAndUniversityTenantsGetNullAndNothingIsLookedUp() {
        when(policy.isStandaloneCollege(tenant)).thenReturn(false);
        for (Kind kind : Kind.values()) {
            assertNull(approvals.stepRoles(tenant, institution, kind, "COLLEGE_ACCOUNTANT"));
        }
        assertNull(approvals.examTimetableStepRoles(tenant, institution, "EXAM_CONTROLLER"));
        assertNull(approvals.hrThenMoneyStepRoles(tenant, institution, "PAYROLL_OFFICER"));
        verifyNoInteractions(routing);
    }

    @Test
    void collegeMoneyGoesPrincipalThenManagement() {
        when(policy.isStandaloneCollege(tenant)).thenReturn(true);
        when(routing.anyHolder(eq(tenant), any(), eq(institution))).thenReturn(true);
        assertEquals(List.of("PRINCIPAL_COLLEGE", "MANAGEMENT"),
                approvals.stepRoles(tenant, institution, Kind.MONEY, "COLLEGE_ACCOUNTANT"));
    }

    @Test
    void collegeRecordsSkipTheVicePrincipal() {
        when(policy.isStandaloneCollege(tenant)).thenReturn(true);
        when(routing.anyHolder(eq(tenant), any(), eq(institution))).thenReturn(true);
        assertEquals(List.of("PRINCIPAL_COLLEGE"),
                approvals.stepRoles(tenant, institution, Kind.RECORDS, "FACULTY"));
    }

    @Test
    void collegeExamTimetableStartsAtTheVicePrincipal() {
        when(policy.isStandaloneCollege(tenant)).thenReturn(true);
        when(routing.anyHolder(eq(tenant), any(), eq(institution))).thenReturn(true);
        assertEquals(List.of("VICE_PRINCIPAL_COLLEGE"),
                approvals.examTimetableStepRoles(tenant, institution, "EXAM_CONTROLLER"));
    }

    @Test
    void payrollPutsTheHrManagerFirst() {
        when(policy.isStandaloneCollege(tenant)).thenReturn(true);
        when(routing.anyHolder(eq(tenant), any(), eq(institution))).thenReturn(true);
        assertEquals(List.of("HR_MANAGER", "PRINCIPAL_COLLEGE", "MANAGEMENT"),
                approvals.hrThenMoneyStepRoles(tenant, institution, "PAYROLL_OFFICER"));
    }

    @Test
    void payrollWithoutAnHrManagerIsTheMoneyChain() {
        when(policy.isStandaloneCollege(tenant)).thenReturn(true);
        when(routing.anyHolder(eq(tenant), any(), eq(institution))).thenReturn(true);
        when(routing.anyHolder(tenant, "HR_MANAGER", institution)).thenReturn(false);
        assertEquals(List.of("PRINCIPAL_COLLEGE", "MANAGEMENT"),
                approvals.hrThenMoneyStepRoles(tenant, institution, "PAYROLL_OFFICER"));
    }

    @Test
    void hrManagerAloneIsNotEnough() {
        when(policy.isStandaloneCollege(tenant)).thenReturn(true);
        when(routing.anyHolder(eq(tenant), any(), eq(institution))).thenReturn(false);
        BusinessRuleViolationException ex = assertThrows(BusinessRuleViolationException.class,
                () -> approvals.hrThenMoneyStepRoles(tenant, institution, "PAYROLL_OFFICER"));
        assertEquals("NO_APPROVER_AVAILABLE", ex.getErrorCode());
    }

    @Test
    void collegeWithNobodyIsRefusedClearly() {
        when(policy.isStandaloneCollege(tenant)).thenReturn(true);
        when(routing.anyHolder(eq(tenant), any(), eq(institution))).thenReturn(false);
        BusinessRuleViolationException ex = assertThrows(BusinessRuleViolationException.class,
                () -> approvals.stepRoles(tenant, institution, Kind.MONEY, "COLLEGE_ACCOUNTANT"));
        assertEquals("NO_APPROVER_AVAILABLE", ex.getErrorCode());
    }

    @Test
    void stepsAreWrittenByTheSharedWriter() {
        UUID request = UUID.randomUUID();
        UUID actor = UUID.randomUUID();
        OffsetDateTime now = OffsetDateTime.now();
        approvals.insertSteps(tenant, request, List.of("PRINCIPAL_COLLEGE"), actor, now);
        verify(writer).insertSteps(tenant, request, List.of("PRINCIPAL_COLLEGE"), actor, now);
    }

    @Test
    void collegeRoleCodesReadInPlainWords() {
        assertEquals("the HR Manager, then the Principal, then Management",
                StandaloneSchoolApprovals.chainWords(List.of("HR_MANAGER", "PRINCIPAL_COLLEGE", "MANAGEMENT")));
        assertEquals("the Vice Principal", StandaloneSchoolApprovals.roleWords("VICE_PRINCIPAL_COLLEGE"));
    }
}
