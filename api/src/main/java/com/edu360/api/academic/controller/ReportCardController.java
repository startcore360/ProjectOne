package com.edu360.api.academic.controller;

import com.edu360.api.academic.ReportCardService;
import com.edu360.api.academic.AcademicPdfService;
import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.exception.ResourceNotFoundException;
import com.edu360.api.exception.BusinessRuleViolationException;
import com.edu360.api.exception.UnauthorizedException;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping({"/api/tenants/{tenantId}/academic/report-cards", "/v1/tenants/{tenantId}/academic/report-cards"})
public class ReportCardController {
    private final ReportCardService service;
    private final AcademicPdfService pdfService;
    public ReportCardController(ReportCardService service, AcademicPdfService pdfService) { this.service = service; this.pdfService = pdfService; }

    @GetMapping
    public List<Map<String, Object>> list(@PathVariable UUID tenantId, @RequestParam UUID institutionId, Authentication auth) {
        return service.list(tenantId, principal(auth, tenantId), institutionId);
    }

    @GetMapping("/{reportCardId}")
    public Map<String, Object> get(@PathVariable UUID tenantId, @PathVariable UUID reportCardId, Authentication auth) {
        return service.get(tenantId, principal(auth, tenantId), reportCardId);
    }

    @GetMapping(value = "/{reportCardId}/pdf", produces = "application/pdf")
    public ResponseEntity<byte[]> pdf(@PathVariable UUID tenantId, @PathVariable UUID reportCardId, Authentication auth) {
        Map<String,Object> card=service.get(tenantId,principal(auth,tenantId),reportCardId);
        if(!"PUBLISHED".equals(card.get("status"))) throw new BusinessRuleViolationException("REPORT_CARD_NOT_PUBLISHED","This report card is not published yet. Complete moderation and the publish checks before downloading it.");
        return ResponseEntity.ok().header(HttpHeaders.CONTENT_DISPOSITION,"attachment; filename=report-card.pdf")
                .contentType(MediaType.APPLICATION_PDF).body(pdfService.renderReportCard(card));
    }

    @PostMapping("/{reportCardId}/publish")
    public Map<String, Object> publish(@PathVariable UUID tenantId, @PathVariable UUID reportCardId, Authentication auth) {
        return service.publish(tenantId, principal(auth, tenantId), reportCardId);
    }

    private static TenantPrincipal principal(Authentication auth, UUID tenantId) {
        if (auth == null || !(auth.getPrincipal() instanceof TenantPrincipal p)) throw new UnauthorizedException("Tenant authentication is required.");
        if (!tenantId.equals(p.tenantId())) throw new ResourceNotFoundException("Report card not found.");
        return p;
    }
}
