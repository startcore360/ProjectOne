package com.edu360.api.payroll;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.edu360.api.selfservice.StaffLeaveReadPort;

@ExtendWith(MockitoExtension.class)
class PayrollLeaveReadPortTest {
    @Mock StaffLeaveReadPort c5;

    @Test
    @DisplayName("Payroll delegates approved paid and unpaid leave reads to the existing C5 read port")
    void delegatesToC5WithoutCreatingAnotherLeaveReader() {
        UUID tenant = UUID.randomUUID(), institution = UUID.randomUUID(), staff = UUID.randomUUID();
        YearMonth month = YearMonth.of(2026, 11);
        var approved = List.of(new StaffLeaveReadPort.ApprovedLeavePeriod(
                staff, month.atDay(4), month.atDay(5)));
        var unpaid = List.of(new StaffLeaveReadPort.UnpaidLeaveDays(
                staff, month.atDay(10), month.atDay(10), new BigDecimal("0.5"), List.of()));
        when(c5.approvedLeavePeriods(tenant, institution, month.atDay(1), month.atEndOfMonth())).thenReturn(approved);
        when(c5.unpaidLeaveDays(tenant, institution, month.atDay(1), month.atEndOfMonth())).thenReturn(unpaid);

        var result = new PayrollLeaveReadPort(c5).forMonth(tenant, institution, month);

        assertEquals(approved, result.approvedPeriods());
        assertEquals(unpaid, result.unpaidPeriods());
        verify(c5).approvedLeavePeriods(tenant, institution, month.atDay(1), month.atEndOfMonth());
        verify(c5).unpaidLeaveDays(tenant, institution, month.atDay(1), month.atEndOfMonth());
    }
}
