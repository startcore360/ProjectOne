package com.edu360.api.certificate;

import com.edu360.api.config.TenantPrincipal;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class YearEndCertificateController {
    private final YearEndCertificatePort certificates;

    public record RequestTransferCertificate(@NotBlank @Size(max=2000) String details,@Size(max=500) String noDuesOverrideReason) {}
    public record CompleteWithdrawal(@NotBlank @Size(max=500) String reason,@Size(max=500) String noDuesOverrideReason) {}

    @PostMapping({"/v1/tenants/{tenantId}/students/{studentId}/year-end-transfer-certificate","/api/tenants/{tenantId}/students/{studentId}/year-end-transfer-certificate"})
    public ResponseEntity<Map<String,Object>> request(@PathVariable UUID tenantId,@PathVariable UUID studentId,
            @Valid @RequestBody RequestTransferCertificate request,Authentication authentication){
        TenantPrincipal actor=principal(authentication,tenantId);
        return ResponseEntity.ok(certificates.requestTransferCertificate(actor,studentId,request.details(),request.noDuesOverrideReason()));
    }

    @PostMapping({"/v1/tenants/{tenantId}/certificate-requests/{requestId}/year-end-withdrawal","/api/tenants/{tenantId}/certificate-requests/{requestId}/year-end-withdrawal"})
    public ResponseEntity<Map<String,Object>> withdraw(@PathVariable UUID tenantId,@PathVariable UUID requestId,
            @Valid @RequestBody CompleteWithdrawal request,Authentication authentication){
        TenantPrincipal actor=principal(authentication,tenantId);
        return ResponseEntity.ok(certificates.completeYearEndWithdrawal(actor,requestId,request.reason(),request.noDuesOverrideReason()));
    }

    private TenantPrincipal principal(Authentication authentication,UUID tenantId){
        if(authentication==null||!(authentication.getPrincipal() instanceof TenantPrincipal p))
            throw new AccessDeniedException("Sign in with an institution account before requesting a transfer certificate.");
        if(!tenantId.equals(p.tenantId())) throw new AccessDeniedException("This student belongs to a different institution group.");
        return p;
    }
}
