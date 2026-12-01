package com.edu360.api.attendance;

import java.time.LocalDate;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/** Reads the canonical local and university holiday events; owns no holiday data. */
@Repository
public class AcademicCalendarReadAdapter implements AcademicCalendarReadPort {
    private final JdbcTemplate jdbc;

    public AcademicCalendarReadAdapter(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    @Override
    @Transactional(readOnly = true)
    public boolean isHoliday(UUID tenantId, UUID institutionId, LocalDate date) {
        Boolean result = jdbc.queryForObject("""
            SELECT EXISTS (
                SELECT 1 FROM app.academic_calendar_event event
                 WHERE event.tenant_id=? AND (event.institution_id=? OR (event.institution_id IS NULL AND event.source_level='UNIVERSITY'))
                   AND event.start_date<=? AND event.end_date>=?
                   AND event.event_type IN ('LOCAL_HOLIDAY','UNIVERSITY_HOLIDAY')
            )
            """, Boolean.class, tenantId, institutionId, date, date);
        return Boolean.TRUE.equals(result);
    }
}
