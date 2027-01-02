package com.edu360.api.payroll;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.Authentication;

import com.edu360.api.exception.UnauthorizedException;

class PayrollControllerTest {
    @Test
    @DisplayName("Platform principals are denied before any payout bank account read")
    void platformPrincipalCannotReadBankAccounts() {
        StaffPayoutBankAccountService bankAccounts=mock(StaffPayoutBankAccountService.class);
        PayrollController controller=new PayrollController(
                mock(PayrollOrchestrationService.class),mock(PayrollWorkflowService.class),
                mock(PayrollPayslipService.class),mock(PayrollSensitiveAccessService.class),
                mock(PayrollAdjustmentService.class),mock(StatutoryComponentService.class),
                mock(SalaryTemplateService.class),mock(com.edu360.api.files.FileService.class),
                mock(SalaryAssignmentService.class),bankAccounts);
        UUID tenant=UUID.randomUUID(),institution=UUID.randomUUID();
        Authentication authentication=mock(Authentication.class);
        when(authentication.getPrincipal()).thenReturn(new Object());

        assertThrows(UnauthorizedException.class,()->controller.bankAccounts(
                tenant,institution,null,authentication));
        org.mockito.Mockito.verifyNoInteractions(bankAccounts);
    }

    @Test
    @DisplayName("Platform principals cannot enter tenant payroll endpoints")
    void platformPrincipalIsDeniedBeforeAnyPayrollRead() {
        PayrollController controller=new PayrollController(
                mock(PayrollOrchestrationService.class),mock(PayrollWorkflowService.class),
                mock(PayrollPayslipService.class),mock(PayrollSensitiveAccessService.class),
                mock(PayrollAdjustmentService.class),mock(StatutoryComponentService.class),
                mock(SalaryTemplateService.class),mock(com.edu360.api.files.FileService.class),
                mock(SalaryAssignmentService.class),mock(StaffPayoutBankAccountService.class));
        UUID tenant=UUID.randomUUID(), institution=UUID.randomUUID();
        Authentication authentication=mock(Authentication.class);
        when(authentication.getPrincipal()).thenReturn(new Object());

        assertThrows(UnauthorizedException.class,()->controller.preview(
                tenant,institution,"2026-11",authentication));
    }
}
