package com.edu360.api.payroll;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.edu360.api.exception.BusinessRuleViolationException;
import java.math.BigDecimal;
import java.sql.Date;
import java.sql.ResultSet;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

/** The message of the payroll stop (UD-52). Which leave it finds is proved on a real database in LeaveFeaturesIT. */
class UnpaidLeaveGateTest {
    private final UUID tenant = UUID.randomUUID(), run = UUID.randomUUID();

    private JdbcTemplate found(long leaves, String days) throws Exception {
        ResultSet row = mock(ResultSet.class);
        when(row.getDate(1)).thenReturn(Date.valueOf("2026-12-01"));
        when(row.getLong(2)).thenReturn(leaves);
        when(row.getBigDecimal(3)).thenReturn(new BigDecimal(days));
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        when(jdbc.query(anyString(), any(RowMapper.class), eq(tenant), eq(run)))
                .thenAnswer(call -> List.of(((RowMapper<?>) call.getArgument(1)).mapRow(row, 0)));
        return jdbc;
    }

    @Test
    void saysHowManyLeavesOfWhichMonthAreOpenAndWhoConfirms() throws Exception {
        JdbcTemplate jdbc = found(2, "3.5");
        assertThatThrownBy(() -> UnpaidLeaveGate.requireConfirmed(jdbc, tenant, run, "send the payroll again"))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessage("2 leaves in December 2026 with unpaid days (3.5 in total) are not confirmed yet. Ask the HR Manager "
                        + "or School Admin to open \"Unpaid leave to confirm\" and confirm, then send the payroll again.");
    }

    @Test
    void letsThePayrollThroughWhenNothingIsOpen() {
        assertThatCode(() -> UnpaidLeaveGate.requireConfirmed(mock(JdbcTemplate.class), tenant, run, "approve"))
                .doesNotThrowAnyException();
    }
}
