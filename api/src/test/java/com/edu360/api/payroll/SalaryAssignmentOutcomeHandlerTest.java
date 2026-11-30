package com.edu360.api.payroll;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.edu360.api.approval.ApprovalRequest;
import com.edu360.api.approval.ApprovalRequestId;

class SalaryAssignmentOutcomeHandlerTest {
    private final SalaryAssignmentOutcomeHandler handler =
            new SalaryAssignmentOutcomeHandler(new org.springframework.jdbc.core.JdbcTemplate());

    @Test
    void matchesTheExistingSchoolAndCollegeSalaryApprovalProcesses() {
        assertTrue(handler.supports(request("SALARY_CHANGE_REQUEST", "SALARY_CHANGE_SCHOOL")));
        assertTrue(handler.supports(request("SALARY_CHANGE_REQUEST", "SALARY_CHANGE_COLLEGE")));
        assertFalse(handler.supports(request("SALARY_CHANGE_REQUEST", "OTHER_PROCESS")));
        assertFalse(handler.supports(request("OTHER_SUBJECT", "SALARY_CHANGE_SCHOOL")));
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
