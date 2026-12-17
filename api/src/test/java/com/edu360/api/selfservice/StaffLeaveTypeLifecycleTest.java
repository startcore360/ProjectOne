package com.edu360.api.selfservice;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.edu360.api.approval.ApprovalRequestRepository;
import com.edu360.api.approval.ApprovalStepRepository;
import com.edu360.api.institution.Institution;
import com.edu360.api.institution.InstitutionRepository;
import com.edu360.api.institution.LeaveApproverSettingRepository;
import com.edu360.api.institution.StaffAssignmentRepository;
import com.edu360.api.institution.StaffProfileRepository;
import com.edu360.api.rbac.PermissionEvaluatorService;
import com.edu360.api.selfservice.dto.StaffLeaveTypeResponse;
import com.edu360.api.selfservice.dto.StaffLeaveTypeSetRequest;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

class StaffLeaveTypeLifecycleTest {
    private final UUID tenantId = UUID.randomUUID();
    private final UUID actorId = UUID.randomUUID();
    private final UUID institutionId = UUID.randomUUID();
    private final UUID leaveTypeId = UUID.randomUUID();
    private JdbcTemplate jdbc;
    private StaffLeaveService service;

    @BeforeEach
    void setUp() {
        jdbc = mock(JdbcTemplate.class);
        InstitutionRepository institutions = mock(InstitutionRepository.class);
        when(institutions.findByIdTenantIdAndIdInstitutionId(tenantId, institutionId))
                .thenReturn(Optional.of(mock(Institution.class)));
        service = new StaffLeaveService(jdbc, mock(PermissionEvaluatorService.class),
                mock(StaffProfileRepository.class), mock(StaffAssignmentRepository.class),
                institutions, mock(LeaveApproverSettingRepository.class),
                mock(ApprovalRequestRepository.class), mock(ApprovalStepRepository.class),
                mock(com.edu360.api.audit.AuditLogService.class));
    }

    @Test
    void customTypeCreatesRestrictiveZeroEntitlementPoliciesForEveryStaffCategory() {
        when(jdbc.queryForObject(anyString(), eq(Integer.class), any(Object[].class))).thenReturn(0);

        StaffLeaveTypeResponse created = service.createLeaveType(tenantId, actorId, institutionId,
                new StaffLeaveTypeSetRequest("SPECIAL_LEAVE", "Special leave", true, false));

        assertThat(created.leaveCode()).isEqualTo("SPECIAL_LEAVE");
        assertThat(created.status()).isEqualTo("ACTIVE");
        assertThat(created.isDefault()).isFalse();
        verify(jdbc, times(3)).update(contains("INSERT INTO app.staff_leave_policy"), any(Object[].class));
        verify(jdbc, times(3)).update(contains("VALUES (?,?,?,?,?,0.0,NULL,4,0,false,false,NULL,false,false,false,true,?,?)"),
                any(Object[].class));
    }

    @Test
    void lossOfPayCustomTypeStartsWithoutBalanceOrEntitlement() {
        when(jdbc.queryForObject(anyString(), eq(Integer.class), any(Object[].class))).thenReturn(0);

        StaffLeaveTypeResponse created = service.createLeaveType(tenantId, actorId, institutionId,
                new StaffLeaveTypeSetRequest("UNPAID_SPECIAL", "Unpaid special leave", false, true));

        assertThat(created.isLossOfPay()).isTrue();
        verify(jdbc, times(3)).update(contains("INSERT INTO app.staff_leave_policy"), any(Object[].class));
    }

    @Test
    void deactivationMarksTypeAndPoliciesInactiveWithoutDeletingHistory() {
        when(jdbc.update(contains("UPDATE app.leave_type"), any(Object[].class))).thenReturn(1);
        when(jdbc.update(contains("UPDATE app.staff_leave_policy"), any(Object[].class))).thenReturn(3);
        StaffLeaveTypeResponse inactive = new StaffLeaveTypeResponse(
                leaveTypeId, institutionId, "SPECIAL_LEAVE", "Special leave", true, false, false, "RETIRED");
        when(jdbc.queryForObject(anyString(), any(RowMapper.class), any(Object[].class))).thenReturn(inactive);

        StaffLeaveTypeResponse result = service.deactivateLeaveType(tenantId, actorId, institutionId, leaveTypeId);

        assertThat(result.status()).isEqualTo("RETIRED");
        verify(jdbc).update(contains("UPDATE app.leave_type SET status='RETIRED'"), any(Object[].class));
        verify(jdbc).update(contains("UPDATE app.staff_leave_policy SET is_active=false"), any(Object[].class));
        verify(jdbc, never()).update(contains("DELETE"), any(Object[].class));
    }
}
