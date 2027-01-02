package com.edu360.api.finance;

import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.exception.UnauthorizedException;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class FeePaymentController {
    private final OnlinePaymentCheckoutService checkoutService;
    private final FeeReceiptService receiptService;

    @PostMapping({"/v1/tenants/{tenantId}/payments/checkout", "/api/tenants/{tenantId}/payments/checkout"})
    public Map<String, Object> checkout(@PathVariable UUID tenantId,
            @RequestBody OnlinePaymentCheckoutService.CheckoutRequest request,
            Authentication authentication) {
        return checkoutService.start(tenantId, principal(authentication, tenantId), request);
    }

    @GetMapping({"/v1/tenants/{tenantId}/payments/{paymentId}/receipt",
                 "/api/tenants/{tenantId}/payments/{paymentId}/receipt"})
    public Map<String, Object> receipt(@PathVariable UUID tenantId, @PathVariable UUID paymentId,
            Authentication authentication) {
        return receiptService.getReceipt(tenantId, principal(authentication, tenantId), paymentId);
    }

    @GetMapping({"/v1/tenants/{tenantId}/payments/{paymentId}/receipt/pdf",
                 "/api/tenants/{tenantId}/payments/{paymentId}/receipt/pdf"})
    public ResponseEntity<byte[]> receiptPdf(@PathVariable UUID tenantId, @PathVariable UUID paymentId,
            Authentication authentication) {
        FeeReceiptService.ReceiptFile file = receiptService.getReceiptPdf(tenantId, principal(authentication, tenantId), paymentId);
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_PDF).cacheControl(CacheControl.noStore())
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(file.fileName()).build().toString())
                .body(file.content());
    }

    @GetMapping({"/v1/tenants/{tenantId}/fee-receipts", "/api/tenants/{tenantId}/fee-receipts"})
    public List<Map<String, Object>> receipts(@PathVariable UUID tenantId, @RequestParam UUID institutionId,
            @RequestParam(required = false) String q,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            Authentication authentication) {
        return receiptService.listInstitutionReceipts(tenantId, principal(authentication, tenantId), institutionId, q, from, to);
    }

    @GetMapping({"/v1/tenants/{tenantId}/me/fee-receipts", "/api/tenants/{tenantId}/me/fee-receipts"})
    public List<Map<String, Object>> myReceipts(@PathVariable UUID tenantId, Authentication authentication) {
        return receiptService.listMyReceipts(tenantId, principal(authentication, tenantId));
    }

    private static TenantPrincipal principal(Authentication authentication, UUID tenantId) {
        if (authentication == null || !(authentication.getPrincipal() instanceof TenantPrincipal principal)
                || !tenantId.equals(principal.tenantId())) {
            throw new UnauthorizedException("Authenticated tenant principal required.");
        }
        return principal;
    }
}
