package com.edu360.api.academic;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.ResultSetExtractor;

import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.identity.UserType;
import com.edu360.api.rbac.PermissionDecision;
import com.edu360.api.rbac.PermissionEvaluatorService;

/** UD-42: a hall ticket is withheld for overdue fees only, and for a fee account that cannot be read. */
class HallTicketFeeCheckTest {
    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    private final PermissionEvaluatorService permissions = mock(PermissionEvaluatorService.class);
    private final UUID tenant = UUID.randomUUID(), cycle = UUID.randomUUID();
    private final TenantPrincipal actor = new TenantPrincipal(tenant, UUID.randomUUID(), UserType.STAFF, "Exam cell", false);

    @BeforeEach
    void setUp() {
        when(permissions.can(any(), anyString(), any(), any())).thenReturn(PermissionDecision.allow());
        when(jdbc.query(contains("institution_id FROM app.exam_cycle"), any(ResultSetExtractor.class), any(Object[].class)))
                .thenReturn(UUID.randomUUID());
        Map<String, Object> cycleRow = new HashMap<>();
        cycleRow.put("academic_session_id", UUID.randomUUID());
        cycleRow.put("semester_id", null);
        when(jdbc.queryForMap(contains("FROM app.exam_cycle"), any(Object[].class))).thenReturn(cycleRow);
        when(jdbc.queryForMap(contains("hall_ticket_check_policy"), any(Object[].class)))
                .thenReturn(Map.of("attendance_check_enabled", false, "fee_check_enabled", true));
        when(jdbc.queryForList(contains("FROM app.student_enrollment"), any(Object[].class)))
                .thenReturn(List.of(Map.of("student_profile_id", UUID.randomUUID(), "student_code", "S-1")));
        when(jdbc.queryForObject(contains("FROM app.hall_ticket"), eq(Boolean.class), any(Object[].class))).thenReturn(false);
    }

    private org.mockito.stubbing.OngoingStubbing<Boolean> overdue() {
        return when(jdbc.queryForObject(contains("app.fn_fee_balance"), eq(Boolean.class), any(Object[].class)));
    }

    private List<Object> ticket() {
        new ExaminationService(jdbc, permissions).generateHallTickets(tenant, actor, cycle);
        ArgumentCaptor<Object[]> values = ArgumentCaptor.forClass(Object[].class);
        verify(jdbc).update(contains("INSERT INTO app.hall_ticket"), values.capture());
        return List.of(values.getValue()[5], values.getValue()[6]);
    }

    @Test
    void nothingOverdueGivesTheTicket() {
        overdue().thenReturn(false);
        assertThat(ticket()).containsExactly(true, "ELIGIBLE");
        verify(jdbc, never()).queryForObject(contains("v_student_dues_flag"), eq(Boolean.class), any(Object[].class));
    }

    @Test
    void overdueFeesHoldTheTicket() {
        overdue().thenReturn(true);
        assertThat(ticket()).containsExactly(false, "FEE_DUES");
    }

    @Test
    void noFeeAccountHoldsTheTicket() {
        overdue().thenThrow(new EmptyResultDataAccessException(1));
        assertThat(ticket()).containsExactly(false, "FEE_BALANCE_UNAVAILABLE");
    }

    @Test
    void aFailedCheckHoldsTheTicket() {
        overdue().thenThrow(new DataAccessResourceFailureException("down"));
        assertThat(ticket()).containsExactly(false, "FEE_BALANCE_UNAVAILABLE");
    }
}
