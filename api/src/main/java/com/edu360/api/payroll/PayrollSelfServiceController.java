package com.edu360.api.payroll;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;

import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.exception.UnauthorizedException;
import com.edu360.api.files.FileService;
import com.edu360.api.files.StoredFile;

/** Staff self-service payslip routes; the service scopes every row to the signed-in user account. */
@RestController
@RequestMapping({"/api/tenants/{tenantId}/self-service/payslips",
        "/v1/tenants/{tenantId}/self-service/payslips"})
public class PayrollSelfServiceController {
    private final PayrollSensitiveAccessService sensitiveAccess;
    private final FileService files;
    private final StaffPayoutBankAccountService bankAccounts;

    public PayrollSelfServiceController(PayrollSensitiveAccessService sensitiveAccess, FileService files,
            StaffPayoutBankAccountService bankAccounts) {
        this.sensitiveAccess = sensitiveAccess;
        this.files = files;
        this.bankAccounts = bankAccounts;
    }

    @GetMapping
    public ResponseEntity<List<PayrollSensitiveAccessService.PayslipView>> myPayslips(
            @PathVariable UUID tenantId, Authentication authentication) {
        TenantPrincipal principal = principal(tenantId, authentication);
        return ResponseEntity.ok(sensitiveAccess.ownPayslips(tenantId, principal));
    }

    /** TPA-27: the signed-in person's own approved salary. */
    @GetMapping("/salary")
    public ResponseEntity<List<PayrollSensitiveAccessService.OwnSalaryView>> mySalary(
            @PathVariable UUID tenantId, Authentication authentication) {
        return ResponseEntity.ok(sensitiveAccess.ownSalary(tenantId, principal(tenantId, authentication)));
    }

    @GetMapping("/{payslipId}/file")
    public ResponseEntity<byte[]> downloadMyPayslip(@PathVariable UUID tenantId,
            @PathVariable UUID payslipId, Authentication authentication) throws IOException {
        TenantPrincipal principal = principal(tenantId, authentication);
        UUID fileId = sensitiveAccess.ownPayslipFileId(tenantId, principal, payslipId);
        try (StoredFile stored = files.download(principal, fileId)) {
            return ResponseEntity.ok()
                    .contentType(MediaType.APPLICATION_PDF)
                    .header(HttpHeaders.CONTENT_DISPOSITION,
                            ContentDisposition.attachment()
                                    .filename(stored.filename(), StandardCharsets.UTF_8).build().toString())
                    .body(stored.content().readAllBytes());
        }
    }

    @GetMapping("/bank-account")
    public ResponseEntity<List<StaffPayoutBankAccountService.OwnBankAccountView>> myBankAccounts(
            @PathVariable UUID tenantId, Authentication authentication) {
        TenantPrincipal principal=principal(tenantId,authentication);
        return ResponseEntity.ok(bankAccounts.ownAccounts(tenantId,principal));
    }

    @PostMapping("/bank-account/{institutionId}/change")
    public ResponseEntity<StaffPayoutBankAccountService.BankChangeSubmitted> requestBankAccountChange(
            @PathVariable UUID tenantId,@PathVariable UUID institutionId,
            @RequestBody StaffPayoutBankAccountService.BankChangeCommand request,
            Authentication authentication) {
        TenantPrincipal principal=principal(tenantId,authentication);
        return ResponseEntity.status(201).body(bankAccounts.requestChange(
                tenantId,principal,institutionId,request));
    }

    private static TenantPrincipal principal(UUID tenantId, Authentication authentication) {
        if (authentication == null || !(authentication.getPrincipal() instanceof TenantPrincipal principal)
                || !tenantId.equals(principal.tenantId())) {
            throw new UnauthorizedException(
                    "Your institution session could not be verified. Sign in again or contact your institution Admin.");
        }
        return principal;
    }
}
