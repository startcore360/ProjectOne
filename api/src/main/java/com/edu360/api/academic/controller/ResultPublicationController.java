package com.edu360.api.academic.controller;

import com.edu360.api.academic.ResultPublicationService;
import com.edu360.api.academic.AcademicPdfService;
import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.exception.ResourceNotFoundException;
import com.edu360.api.exception.UnauthorizedException;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping({"/api/tenants/{tenantId}/academic/results","/v1/tenants/{tenantId}/academic/results"})
public class ResultPublicationController {
    private final ResultPublicationService service;
    private final AcademicPdfService pdfService;

    public ResultPublicationController(ResultPublicationService service, AcademicPdfService pdfService) {
        this.service=service; this.pdfService=pdfService;
    }

    @GetMapping("/exams")
    public List<Map<String,Object>> exams(@PathVariable UUID tenantId,@RequestParam UUID institutionId,Authentication auth) {
        return service.exams(tenantId,principal(auth,tenantId),institutionId);
    }

    @GetMapping(value="/marksheet/pdf",produces="application/pdf")
    public ResponseEntity<byte[]> marksheetPdf(@PathVariable UUID tenantId,@RequestParam UUID institutionId,
            @RequestParam UUID examId,@RequestParam @NotBlank String admissionNumber,Authentication auth) {
        Map<String,Object> marksheet=service.marksheet(tenantId,principal(auth,tenantId),institutionId,examId,admissionNumber);
        return ResponseEntity.ok().header(HttpHeaders.CONTENT_DISPOSITION,"attachment; filename=marksheet.pdf")
                .contentType(MediaType.APPLICATION_PDF).body(pdfService.renderMarksheet(marksheet));
    }

    @GetMapping("/publications")
    public List<Map<String,Object>> publications(@PathVariable UUID tenantId,@RequestParam UUID institutionId,Authentication auth) {
        return service.publications(tenantId,principal(auth,tenantId),institutionId);
    }

    /** BLK-09: exam cycles with per-class readiness (approved / waiting / missing marks, published). */
    @GetMapping("/exam-cycles")
    public List<Map<String,Object>> examCycles(@PathVariable UUID tenantId,@RequestParam UUID institutionId,Authentication auth) {
        return service.examCycleReadiness(tenantId,principal(auth,tenantId),institutionId);
    }

    /** BLK-09: D5 publishResults for an exam cycle (same operation as POST /v1/tenants/{tenantId}/result-publications). */
    @PostMapping("/publications")
    public ResponseEntity<Map<String,Object>> publish(@PathVariable UUID tenantId,@Valid @RequestBody PublishResultsRequest request,Authentication auth) {
        return ResponseEntity.status(org.springframework.http.HttpStatus.CREATED)
                .body(service.publishExamCycle(tenantId,principal(auth,tenantId),request.institutionId(),request.examCycleId(),request.sectionId()));
    }

    @PostMapping("/publications/{publicationId}/withdraw")
    public Map<String,Object> withdraw(@PathVariable UUID tenantId,@PathVariable UUID publicationId,
            @Valid @RequestBody WithdrawalRequest request,Authentication auth) {
        return service.withdraw(tenantId,principal(auth,tenantId),publicationId,request.reason());
    }

    @PostMapping("/publications/{publicationId}/republish")
    public Map<String,Object> republish(@PathVariable UUID tenantId,@PathVariable UUID publicationId,Authentication auth) {
        return service.republish(tenantId,principal(auth,tenantId),publicationId);
    }

    @GetMapping("/marksheet")
    public Map<String,Object> marksheet(@PathVariable UUID tenantId,@RequestParam UUID institutionId,
            @RequestParam UUID examId,@RequestParam @NotBlank String admissionNumber,Authentication auth) {
        return service.marksheet(tenantId,principal(auth,tenantId),institutionId,examId,admissionNumber);
    }

    private static TenantPrincipal principal(Authentication auth,UUID tenantId) {
        if(auth==null||!(auth.getPrincipal() instanceof TenantPrincipal p)) throw new UnauthorizedException("Sign in to view or manage results.");
        if(!tenantId.equals(p.tenantId())) throw new ResourceNotFoundException("Result record not found.");
        return p;
    }

    public record WithdrawalRequest(@NotBlank String reason) {}
    /** sectionId empty = the whole exam (unit OD-26). */
    public record PublishResultsRequest(@jakarta.validation.constraints.NotNull UUID institutionId,
            @jakarta.validation.constraints.NotNull UUID examCycleId, UUID sectionId) {}
}
