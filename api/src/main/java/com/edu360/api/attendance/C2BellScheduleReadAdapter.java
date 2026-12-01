package com.edu360.api.attendance;

import java.sql.Time;
import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/** C2 adapter: first bell through last bell across the institution's active period structures. */
@Repository
public class C2BellScheduleReadAdapter implements BellScheduleReadPort {
    private final JdbcTemplate jdbc;

    public C2BellScheduleReadAdapter(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    @Override
    @Transactional(readOnly = true)
    public Optional<ShiftWindow> shiftFor(UUID tenantId, UUID institutionId, UUID staffUserId, LocalDate date) {
        return jdbc.query("""
            SELECT min(slot.start_time) AS shift_start, max(slot.end_time) AS shift_end
              FROM app.period_structure structure
              JOIN app.period_slot slot
                ON slot.tenant_id=structure.tenant_id
               AND slot.institution_id=structure.institution_id
               AND slot.period_structure_id=structure.period_structure_id
               AND slot.is_break=false
              JOIN app.academic_session session
                ON session.tenant_id=structure.tenant_id
               AND session.academic_session_id=structure.academic_session_id
             WHERE structure.tenant_id=? AND structure.institution_id=?
               AND session.status='ACTIVE'
               AND structure.working_days @> ARRAY[?]::smallint[]
            """, rs -> {
                if (!rs.next()) return Optional.empty();
                Time start = rs.getTime("shift_start");
                Time end = rs.getTime("shift_end");
                if (start == null || end == null) return Optional.empty();
                return Optional.of(new ShiftWindow(start.toLocalTime(), end.toLocalTime(), null));
            }, tenantId, institutionId, (short) date.getDayOfWeek().getValue());
    }
}
