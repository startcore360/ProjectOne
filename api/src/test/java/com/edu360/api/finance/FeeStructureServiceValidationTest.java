package com.edu360.api.finance;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.edu360.api.exception.BusinessRuleViolationException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class FeeStructureServiceValidationTest {
    private FeeStructureService.FeeStructureRequest request(UUID programYearId, UUID classId, UUID semesterId,
            BigDecimal lineAmount, BigDecimal installmentAmount) {
        return new FeeStructureService.FeeStructureRequest(
                UUID.randomUUID(), UUID.randomUUID(), programYearId, classId, semesterId,
                UUID.randomUUID(), LocalDate.of(2026, 4, 1),
                List.of(new FeeStructureService.FeeStructureLine(UUID.randomUUID(), lineAmount)),
                List.of(new FeeStructureService.FeeStructureInstallment(1, LocalDate.of(2026, 6, 1), installmentAmount)));
    }

    @Test
    void acceptsExactlyOneClassProgramYearOrSemesterAndMatchingTotals() {
        assertDoesNotThrow(() -> FeeStructureService.validateSchedule(request(
                null, UUID.randomUUID(), null, new BigDecimal("1200.00"), new BigDecimal("1200.00"))));
        assertDoesNotThrow(() -> FeeStructureService.validateSchedule(request(
                UUID.randomUUID(), null, null, new BigDecimal("1200.00"), new BigDecimal("1200.00"))));
        assertDoesNotThrow(() -> FeeStructureService.validateSchedule(request(
                null, null, UUID.randomUUID(), new BigDecimal("1200.00"), new BigDecimal("1200.00"))));
    }

    @Test
    void rejectsMissingOrAmbiguousAcademicScope() {
        assertThrows(IllegalArgumentException.class, () -> FeeStructureService.validateSchedule(request(
                null, null, null, new BigDecimal("100.00"), new BigDecimal("100.00"))));
        assertThrows(IllegalArgumentException.class, () -> FeeStructureService.validateSchedule(request(
                UUID.randomUUID(), null, UUID.randomUUID(), new BigDecimal("100.00"), new BigDecimal("100.00"))));
    }

    @Test
    void rejectsInstallmentTotalsThatDifferFromFeeHeads() {
        assertThrows(BusinessRuleViolationException.class, () -> FeeStructureService.validateSchedule(request(
                null, UUID.randomUUID(), null, new BigDecimal("1200.00"), new BigDecimal("1100.00"))));
    }

    @Test
    void rejectsNegativeAmountsWithAClearMessage() {
        BusinessRuleViolationException error = assertThrows(BusinessRuleViolationException.class,
                () -> FeeStructureService.validateSchedule(request(
                        null, UUID.randomUUID(), null, new BigDecimal("-500.00"), new BigDecimal("500.00"))));
        assertEquals("Amount must be more than zero.", error.getMessage());
    }

    @Test
    void tellsTheAdminWhenTheApproverHasNotSignedInYet() {
        assertEquals("Your Principal has not signed in yet. They must sign in once before they can approve.",
                FeeStructureService.readinessMessage(new FeeStructureService.Approver("SCHOOL_PRINCIPAL", true)));
    }

    @Test
    void rejectsNonPositiveInstallments() {
        assertThrows(BusinessRuleViolationException.class, () -> FeeStructureService.validateSchedule(request(
                null, UUID.randomUUID(), null, new BigDecimal("0.00"), new BigDecimal("0.00"))));
    }
}
