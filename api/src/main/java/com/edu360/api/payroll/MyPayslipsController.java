package com.edu360.api.payroll;

import java.util.List;
import java.util.UUID;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.exception.UnauthorizedException;

@RestController
@RequestMapping({"/v1/tenants/{tenantId}/self-service/payslips",
        "/api/tenants/{tenantId}/self-service/payslips"})
public class MyPayslipsController {
    private final PayrollSensitiveAccessService sensitiveAccess;

    public MyPayslipsController(PayrollSensitiveAccessService sensitiveAccess) {
        this.sensitiveAccess=sensitiveAccess;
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
