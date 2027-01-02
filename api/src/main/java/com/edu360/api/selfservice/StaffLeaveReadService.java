package com.edu360.api.selfservice;

import java.sql.Date;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class StaffLeaveReadService implements StaffLeaveReadPort {
    private final JdbcTemplate jdbc;

    public StaffLeaveReadService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    @Transactional(readOnly = true)
    public List<ApprovedLeavePeriod> approvedLeavePeriods(
            UUID tenantId, UUID institutionId, LocalDate from, LocalDate through) {
        validateRange(from, through);
        return jdbc.query("""
                SELECT for_staff_profile_id,start_date,end_date
                  FROM app.leave_request
                 WHERE tenant_id=? AND institution_id=? AND for_staff_profile_id IS NOT NULL
                   AND status='APPROVED' AND start_date<=? AND end_date>=?
                 ORDER BY start_date,end_date
                """, (rs, row) -> new ApprovedLeavePeriod(
                    rs.getObject("for_staff_profile_id", UUID.class),
                    rs.getDate("start_date").toLocalDate(),
                    rs.getDate("end_date").toLocalDate()),
                tenantId, institutionId, Date.valueOf(through), Date.valueOf(from));
    }

    @Override
    @Transactional(readOnly = true)
    public List<UnpaidLeaveDays> unpaidLeaveDays(
            UUID tenantId, UUID institutionId, LocalDate from, LocalDate through) {
        validateRange(from, through);
        return jdbc.query("""
                SELECT for_staff_profile_id,start_date,end_date,loss_of_pay_days,off_days_between
                  FROM app.leave_request
                 WHERE tenant_id=? AND institution_id=? AND for_staff_profile_id IS NOT NULL
                   AND status='APPROVED' AND loss_of_pay_days>0
                   AND start_date<=? AND end_date>=?
                 ORDER BY start_date,end_date
                """, (rs, row) -> new UnpaidLeaveDays(
                    rs.getObject("for_staff_profile_id", UUID.class),
                    rs.getDate("start_date").toLocalDate(),
                    rs.getDate("end_date").toLocalDate(),
                    rs.getBigDecimal("loss_of_pay_days"),
                    Arrays.stream((Date[]) rs.getArray("off_days_between").getArray()).map(Date::toLocalDate).toList()),
                tenantId, institutionId, Date.valueOf(through), Date.valueOf(from));
    }

    private static void validateRange(LocalDate from, LocalDate through) {
        if (from == null || through == null || through.isBefore(from)) {
            throw new IllegalArgumentException("A valid leave read date range is required.");
        }
    }
}
