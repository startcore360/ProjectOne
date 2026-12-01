package com.edu360.api.payroll;

import java.util.List;
import java.util.UUID;

import org.springframework.http.ResponseEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.exception.UnauthorizedException;
import com.edu360.api.files.FileService;
import com.edu360.api.files.StoredFile;

@RestController
@RequestMapping({"/v1/tenants/{tenantId}/self-service/payslips",
        "/api/tenants/{tenantId}/self-service/payslips"})
public class MyPayslipsController {
    private final PayrollSensitiveAccessService sensitiveAccess;
    private final FileService files;

    public MyPayslipsController(PayrollSensitiveAccessService sensitiveAccess,FileService files) {
        this.sensitiveAccess=sensitiveAccess;this.files=files;
    }

    @GetMapping("/{payslipId}/file")
    public ResponseEntity<byte[]> download(@PathVariable UUID tenantId,@PathVariable UUID payslipId,
            Authentication authentication) throws java.io.IOException {
        if(authentication==null || !(authentication.getPrincipal() instanceof TenantPrincipal principal)
                || !tenantId.equals(principal.tenantId())) {
            throw new UnauthorizedException("Your institution session could not be verified. Sign in again.");
        }
        UUID fileId=sensitiveAccess.ownPayslipFileId(tenantId,principal,payslipId);
        try(StoredFile stored=files.download(principal,fileId)) {
            return ResponseEntity.ok().contentType(MediaType.APPLICATION_PDF)
                    .header(HttpHeaders.CONTENT_DISPOSITION,
                            org.springframework.http.ContentDisposition.attachment()
                                    .filename(stored.filename(),java.nio.charset.StandardCharsets.UTF_8).build().toString())
                    .body(stored.content().readAllBytes());
        }
    }

    @GetMapping
    public ResponseEntity<List<PayrollSensitiveAccessService.PayslipView>> list(
            @PathVariable UUID tenantId,Authentication authentication) {
        if(authentication==null || !(authentication.getPrincipal() instanceof TenantPrincipal principal)
                || !tenantId.equals(principal.tenantId())) {
            throw new UnauthorizedException(
                    "Your institution session could not be verified. Sign in again or contact your institution Admin.");
        }
        return ResponseEntity.ok(sensitiveAccess.ownPayslips(tenantId,principal));
    }
}
