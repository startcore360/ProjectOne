package com.edu360.api.selfservice;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

import java.math.BigDecimal;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

import com.edu360.api.audit.AuditLogService;
import com.edu360.api.exception.BusinessRuleViolationException;
import com.edu360.api.institution.InstitutionRepository;
import com.edu360.api.institution.LeaveApproverSettingRepository;
import com.edu360.api.institution.StaffAssignmentRepository;
import com.edu360.api.institution.StaffProfileRepository;
import com.edu360.api.approval.ApprovalRequestRepository;
import com.edu360.api.approval.ApprovalStepRepository;
import com.edu360.api.rbac.PermissionEvaluatorService;
import com.edu360.api.selfservice.dto.LeaveBalanceCreditRequest;

/** A manual leave credit must name the days and a reason before anything is read or written. */
class StaffLeaveCreditTest {
    private final UUID tenantId = UUID.randomUUID();
    private final UUID actorId = UUID.randomUUID();
    private final UUID staffId = UUID.randomUUID();
    private final UUID leaveTypeId = UUID.randomUUID();
    private JdbcTemplate jdbc;
    private AuditLogService audit;
    private StaffLeaveService service;

    @BeforeEach
    void setUp() {
        jdbc = mock(JdbcTemplate.class);
        audit = mock(AuditLogService.class);
        service = new StaffLeaveService(jdbc, mock(PermissionEvaluatorService.class),
                mock(StaffProfileRepository.class), mock(StaffAssignmentRepository.class),
                mock(InstitutionRepository.class), mock(LeaveApproverSettingRepository.class),
                mock(ApprovalRequestRepository.class), mock(ApprovalStepRepository.class), audit);
    }

    private void refused(LeaveBalanceCreditRequest request, String code) {
        assertThatThrownBy(() -> service.creditBalance(tenantId, actorId, staffId, request))
                .isInstanceOf(BusinessRuleViolationException.class)
                .extracting("errorCode").isEqualTo(code);
        verifyNoInteractions(jdbc, audit);
    }

    @Test
    void aReasonIsRequired() {
        refused(new LeaveBalanceCreditRequest(leaveTypeId, (short) 2026, BigDecimal.ONE, "  "), "LEAVE_CREDIT_REASON_REQUIRED");
        refused(new LeaveBalanceCreditRequest(leaveTypeId, (short) 2026, BigDecimal.ONE, null), "LEAVE_CREDIT_REASON_REQUIRED");
    }

    @Test
    void daysMustBeAboveZeroAndInHalfDays() {
        refused(new LeaveBalanceCreditRequest(leaveTypeId, (short) 2026, BigDecimal.ZERO, "Worked Sunday"), "INVALID_LEAVE_CREDIT");
        refused(new LeaveBalanceCreditRequest(leaveTypeId, (short) 2026, new BigDecimal("1.3"), "Worked Sunday"), "INVALID_LEAVE_CREDIT");
        refused(new LeaveBalanceCreditRequest(leaveTypeId, (short) 2026, new BigDecimal("-1"), "Worked Sunday"), "INVALID_LEAVE_CREDIT");
    }

    @Test
    void aReasonOver500CharactersIsRefused() {
        refused(new LeaveBalanceCreditRequest(leaveTypeId, (short) 2026, BigDecimal.ONE, "x".repeat(501)), "LEAVE_CREDIT_REASON_REQUIRED");
    }
}
