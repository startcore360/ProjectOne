package com.edu360.api.document.controller;

import java.util.UUID;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.document.design.DocumentDesignService;
import com.edu360.api.exception.ResourceNotFoundException;
import com.edu360.api.exception.UnauthorizedException;

/** The design screen of ID cards and certificates. Same permission as saving a design of that kind. */
@RestController
@RequestMapping({"/v1/tenants/{tenantId}/documents/designs", "/api/tenants/{tenantId}/documents/designs"})
@RequiredArgsConstructor
public class DocumentDesignController {
    private final DocumentDesignService designs;

    public record PreviewRequest(@NotNull UUID institutionId, @NotBlank String kind, String holderType,
            String certificateType, String layout, @NotBlank String designJson, String sample, UUID personId) { }

    @GetMapping("/library")
    public DocumentDesignService.Library library(@PathVariable UUID tenantId, @RequestParam UUID institutionId,
            @RequestParam String kind, @RequestParam(defaultValue = "STUDENT") String holderType,
            @RequestParam(required = false) String certificateType, Authentication auth) {
        return designs.library(principal(auth, tenantId), institutionId, kind, holderType, certificateType);
    }

    @PostMapping("/preview")
    public DocumentDesignService.Preview preview(@PathVariable UUID tenantId, @Valid @RequestBody PreviewRequest body,
            Authentication auth) {
        return designs.preview(principal(auth, tenantId), body.institutionId(), body.kind(), body.holderType(),
                body.certificateType(), body.layout(), body.designJson(), body.sample(), body.personId());
    }

    @PostMapping(value = "/preview.pdf", produces = MediaType.APPLICATION_PDF_VALUE)
    public ResponseEntity<byte[]> samplePdf(@PathVariable UUID tenantId, @Valid @RequestBody PreviewRequest body,
            Authentication auth) {
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_PDF)
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"sample.pdf\"")
                .body(designs.samplePdf(principal(auth, tenantId), body.institutionId(), body.kind(), body.holderType(),
                        body.certificateType(), body.layout(), body.designJson(), body.sample(), body.personId()));
    }

    /** Is this HTML file or picture safe to use? The file is scanned and forgotten. */
    @PostMapping(value = "/check-file", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public DocumentDesignService.CheckedFile checkFile(@PathVariable UUID tenantId, @RequestParam UUID institutionId,
            @RequestParam String kind, @RequestParam("file") MultipartFile file, HttpServletRequest request,
            Authentication auth) throws java.io.IOException {
        return designs.checkFile(principal(auth, tenantId), institutionId, kind, file.getBytes(), request.getRemoteAddr());
    }

    private static TenantPrincipal principal(Authentication auth, UUID tenantId) {
        if (auth == null || !(auth.getPrincipal() instanceof TenantPrincipal p)) {
            throw new UnauthorizedException("Tenant authentication is required.");
        }
        if (!tenantId.equals(p.tenantId())) throw new ResourceNotFoundException("Design not found.");
        return p;
    }
}
