package com.edu360.api.payroll;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.ByteArrayInputStream;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;

import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.exception.UnauthorizedException;
import com.edu360.api.files.FileService;
import com.edu360.api.files.StoredFile;

class PayrollSelfServiceControllerTest {
    @Test
    void staffPayslipListUsesTenantScopedSensitiveAccessService() {
        UUID tenant=UUID.randomUUID(),user=UUID.randomUUID();
        TenantPrincipal principal=new TenantPrincipal(tenant,user,null,null,false);
        PayrollSensitiveAccessService sensitive=org.mockito.Mockito.mock(PayrollSensitiveAccessService.class);
        FileService files=org.mockito.Mockito.mock(FileService.class);
        PayrollSelfServiceController controller=new PayrollSelfServiceController(sensitive,files,org.mockito.Mockito.mock(StaffPayoutBankAccountService.class));
        when(sensitive.ownPayslips(tenant,principal)).thenReturn(List.of());

        var response=controller.myPayslips(tenant,new UsernamePasswordAuthenticationToken(principal,null));

        org.junit.jupiter.api.Assertions.assertEquals(200,response.getStatusCode().value());
        verify(sensitive).ownPayslips(tenant,principal);
    }

    @Test
    void staffCanDownloadOnlyTheFileResolvedByOwnPayslipGuard() throws Exception {
        UUID tenant=UUID.randomUUID(),user=UUID.randomUUID(),payslip=UUID.randomUUID(),file=UUID.randomUUID();
        TenantPrincipal principal=new TenantPrincipal(tenant,user,null,null,false);
        PayrollSensitiveAccessService sensitive=org.mockito.Mockito.mock(PayrollSensitiveAccessService.class);
        FileService files=org.mockito.Mockito.mock(FileService.class);
        PayrollSelfServiceController controller=new PayrollSelfServiceController(sensitive,files,org.mockito.Mockito.mock(StaffPayoutBankAccountService.class));
        when(sensitive.ownPayslipFileId(tenant,principal,payslip)).thenReturn(file);
        when(files.download(principal,file)).thenReturn(new StoredFile(
                new ByteArrayInputStream(new byte[]{1,2,3}),"payslip.pdf","application/pdf"));

        var response=controller.downloadMyPayslip(tenant,payslip,
                new UsernamePasswordAuthenticationToken(principal,null));

        assertArrayEquals(new byte[]{1,2,3},response.getBody());
        verify(files).download(principal,file);
    }

    @Test
    void platformPrincipalIsDeniedBeforePayoutBankAccountLookup() {
        UUID tenant=UUID.randomUUID();
        StaffPayoutBankAccountService bankAccounts=org.mockito.Mockito.mock(StaffPayoutBankAccountService.class);
        PayrollSelfServiceController controller=new PayrollSelfServiceController(
                org.mockito.Mockito.mock(PayrollSensitiveAccessService.class),
                org.mockito.Mockito.mock(FileService.class),bankAccounts);

        assertThrows(UnauthorizedException.class,()->controller.myBankAccounts(tenant,
                new UsernamePasswordAuthenticationToken("platform-user",null)));
        org.mockito.Mockito.verifyNoInteractions(bankAccounts);
    }

    @Test
    void nonTenantAndPlatformPrincipalsAreDeniedBeforePayslipLookup() {
        UUID tenant=UUID.randomUUID();
        PayrollSensitiveAccessService sensitive=org.mockito.Mockito.mock(PayrollSensitiveAccessService.class);
        PayrollSelfServiceController controller=new PayrollSelfServiceController(
                sensitive,org.mockito.Mockito.mock(FileService.class),
                org.mockito.Mockito.mock(StaffPayoutBankAccountService.class));

        assertThrows(UnauthorizedException.class,()->controller.myPayslips(tenant,
                new UsernamePasswordAuthenticationToken("platform-user",null)));
        org.mockito.Mockito.verifyNoInteractions(sensitive);
    }
}
