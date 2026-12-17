package com.edu360.api.attendance;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.ResultSetExtractor;

class JdbcPrincipalAttendanceDashboardReadAdapterTest {
    @Test
    @SuppressWarnings({"rawtypes", "unchecked"})
    void selectsAndMapsPresentStaffSeparatelyFromLate() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        var expected = new PrincipalAttendanceDashboardReadPort.DashboardCounts(18, 2, 1, 3, 4);
        when(jdbc.query(anyString(), any(ResultSetExtractor.class), any(Object[].class))).thenReturn(expected);
        var adapter = new JdbcPrincipalAttendanceDashboardReadAdapter(jdbc);

        var actual = adapter.countsFor(UUID.randomUUID(), UUID.randomUUID(), LocalDate.of(2026, 11, 30));

        assertThat(actual).isEqualTo(expected);
        ArgumentCaptor<String> sql = ArgumentCaptor.forClass(String.class);
        verify(jdbc).query(sql.capture(), any(ResultSetExtractor.class), any(Object[].class));
        assertThat(sql.getValue()).contains("present_count").contains("effective_status='PRESENT'");
    }
}
