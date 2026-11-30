package com.edu360.api.attendance;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.verify;

import java.time.LocalDate;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.jdbc.core.JdbcTemplate;

class AcademicCalendarReadAdapterTest {
    @Test
    void readsOnlyCanonicalHolidayEventsForInstitutionOrUniversityScope() {
        JdbcTemplate jdbc=org.mockito.Mockito.mock(JdbcTemplate.class);
        doReturn(Boolean.TRUE).when(jdbc).queryForObject(anyString(),eq(Boolean.class),any(Object[].class));
        assertThat(new AcademicCalendarReadAdapter(jdbc).isHoliday(UUID.randomUUID(),UUID.randomUUID(),
                LocalDate.of(2026,11,30))).isTrue();
        ArgumentCaptor<String> sql=ArgumentCaptor.forClass(String.class);
        verify(jdbc).queryForObject(sql.capture(),eq(Boolean.class),any(Object[].class));
        assertThat(sql.getValue()).contains("app.academic_calendar_event","LOCAL_HOLIDAY","UNIVERSITY_HOLIDAY","source_level='UNIVERSITY'");
    }
}
