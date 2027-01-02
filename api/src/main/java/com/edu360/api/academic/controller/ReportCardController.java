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

    /** BLK-09: one class section's students with their card, totals, waiting papers and fee balance. */
    @GetMapping("/class")
    public List<Map<String, Object>> classReport(@PathVariable UUID tenantId, @RequestParam UUID institutionId,
            @RequestParam UUID sectionId, Authentication auth) {
        return service.classReport(tenantId, principal(auth, tenantId), institutionId, sectionId);
    }

    /** BLK-09: create or refresh the DRAFT yearly report cards of a class section from approved marks. */
    @PostMapping("/generate")
    public List<Map<String, Object>> generate(@PathVariable UUID tenantId,
            @jakarta.validation.Valid @RequestBody ClassRequest request, Authentication auth) {
        return service.generate(tenantId, principal(auth, tenantId), request.institutionId(), request.sectionId());
    }

    /** BLK-09: publish every DRAFT card of the class section; returns each student's outcome. */
    @PostMapping("/publish-class")
    public Map<String, Object> publishClass(@PathVariable UUID tenantId,
            @jakarta.validation.Valid @RequestBody ClassRequest request, Authentication auth) {
        return service.publishClass(tenantId, principal(auth, tenantId), request.institutionId(), request.sectionId());
    }

    public record ClassRequest(@jakarta.validation.constraints.NotNull UUID institutionId,
                               @jakarta.validation.constraints.NotNull UUID sectionId) {}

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

    /** FN-10: the School Principal withdraws a published card to DRAFT with a reason (migration 160). */
    @PostMapping("/{reportCardId}/withdraw")
    public Map<String, Object> withdraw(@PathVariable UUID tenantId, @PathVariable UUID reportCardId,
            @jakarta.validation.Valid @RequestBody WithdrawRequest request, Authentication auth) {
        return service.withdraw(tenantId, principal(auth, tenantId), reportCardId, request.reason());
    }

    public record WithdrawRequest(@jakarta.validation.constraints.NotBlank String reason) {}

    private static TenantPrincipal principal(Authentication auth, UUID tenantId) {
        if (auth == null || !(auth.getPrincipal() instanceof TenantPrincipal p)) throw new UnauthorizedException("Tenant authentication is required.");
        if (!tenantId.equals(p.tenantId())) throw new ResourceNotFoundException("Report card not found.");
        return p;
    }
}
