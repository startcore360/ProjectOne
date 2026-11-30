package com.edu360.api.payroll;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.edu360.api.approval.ApprovalRequest;
import com.edu360.api.approval.ApprovalRequestId;

class PayrollApprovalOutcomeHandlerTest {
    private final PayrollApprovalOutcomeHandler handler =
            new PayrollApprovalOutcomeHandler(new org.springframework.jdbc.core.JdbcTemplate());

    @Test
    void supportsOnlyPayrollRunAndUnlockInboxRequests() {
        assertTrue(handler.supports(request("PAYROLL_RUN", "PAYROLL_RUN_SCHOOL")));
        assertTrue(handler.supports(request("PAYROLL_RUN", "PAYROLL_RUN_COLLEGE")));
        assertTrue(handler.supports(request("PAYROLL_UNLOCK_REQUEST", "PAYROLL_UNLOCK_SCHOOL")));
        assertTrue(handler.supports(request("PAYROLL_UNLOCK_REQUEST", "PAYROLL_UNLOCK_COLLEGE")));
        assertFalse(handler.supports(request("SALARY_CHANGE_REQUEST", "SALARY_CHANGE_SCHOOL")));
        assertFalse(handler.supports(request("PAYROLL_RUN", "OTHER_PROCESS")));
    }

    private static ApprovalRequest request(String subject, String process) {
        UUID tenant = UUID.randomUUID(), request = UUID.randomUUID(), actor = UUID.randomUUID();
        return ApprovalRequest.builder()
                .id(new ApprovalRequestId(tenant, request))
                .institutionId(UUID.randomUUID())
                .processCode(process)
                .subjectType(subject)
                .subjectId(UUID.randomUUID())
                .requestedByUserId(actor)
                .requesterActiveRole("SCHOOL_ADMIN")
                .status("PENDING")
                .createdBy(actor)
                .updatedBy(actor)
                .build();
    }
}
