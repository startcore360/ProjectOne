package com.edu360.api.attendance;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyObject;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.verify;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.ResultSetExtractor;

class C2BellScheduleReadAdapterTest {
    @Test
    @SuppressWarnings({"unchecked","rawtypes"})
    void usesC2ActivePeriodStructureAndPeriodSlotsAsDefaultShift() {
        JdbcTemplate jdbc = org.mockito.Mockito.mock(JdbcTemplate.class);
        doReturn(Optional.of(new BellScheduleReadPort.ShiftWindow(
                LocalTime.of(8,0),LocalTime.of(15,30),null)))
                .when(jdbc).query(anyString(),any(ResultSetExtractor.class),any(Object[].class));
        var result = new C2BellScheduleReadAdapter(jdbc).shiftFor(
                UUID.randomUUID(),UUID.randomUUID(),UUID.randomUUID(),LocalDate.of(2026,11,30));
        assertThat(result).contains(new BellScheduleReadPort.ShiftWindow(LocalTime.of(8,0),LocalTime.of(15,30),null));
        ArgumentCaptor<String> sql = ArgumentCaptor.forClass(String.class);
        verify(jdbc).query(sql.capture(),any(ResultSetExtractor.class),any(Object[].class));
        assertThat(sql.getValue()).contains("app.period_structure","app.period_slot","session.status='ACTIVE'","working_days");
    }
}
