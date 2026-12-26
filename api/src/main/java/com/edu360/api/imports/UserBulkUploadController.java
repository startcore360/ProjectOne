package com.edu360.api.imports;

import java.util.List;
import java.util.UUID;

import org.springframework.http.HttpStatus;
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
import com.edu360.api.imports.dto.ImportJobResponse;
import com.edu360.api.imports.dto.ImportRowErrorResponse;
import com.edu360.api.imports.dto.ImportTemplateResponse;
import com.edu360.api.imports.dto.StartImportRequest;
import com.edu360.api.imports.dto.UserImportRequest;
import com.edu360.api.rbac.RbacPrincipal;
import com.edu360.api.security.RateLimitService;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.beans.factory.annotation.Autowired;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

/**
 * Controller exposing endpoints for:
 * - USER_BULK_UPLOAD (Sprint 1 Story #10 / MD-26, MD-27, R2-34)
 *
 * Mapped to both /v1/tenants/{tenantId} and /api/tenants/{tenantId}.
 */
@RestController
@RequestMapping({"/v1/tenants/{tenantId}", "/api/tenants/{tenantId}"})
@RequiredArgsConstructor
@Tag(name = "User bulk upload", description = "Checked bulk user imports (USER_BULK_UPLOAD / Rule MD-27)")
public class UserBulkUploadController {

    private final UserBulkUploadService userBulkUploadService;
    @Autowired(required = false)
    private RateLimitService rateLimits;

    @GetMapping("/import-templates/{kind}")
    @Operation(summary = "Download standard CSV template for bulk uploads (Rule MD-26)")
    public ResponseEntity<ImportTemplateResponse> getImportTemplate(
            @PathVariable UUID tenantId,
            @PathVariable String kind) {
        return ResponseEntity.ok(userBulkUploadService.getImportTemplate(kind));
    }

    @GetMapping("/institutions/{institutionId}/student-import-template")
    @Operation(summary = "Download the School or College student-family template for the selected institution")
    public ResponseEntity<ImportTemplateResponse> getStudentFamilyTemplate(
            @PathVariable UUID tenantId,
            @PathVariable UUID institutionId,
            Authentication authentication) {
        RbacPrincipal principal = extractTenantPrincipal(tenantId, authentication);
        return ResponseEntity.ok(userBulkUploadService.getStudentFamilyTemplate(principal, tenantId, institutionId));
    }

    @GetMapping("/institutions/{institutionId}/student-import-template.xlsx")
    @Operation(summary = "Download the students-and-guardians template as an Excel file (text cells, dropdowns, instructions)")
    public ResponseEntity<byte[]> getStudentFamilyTemplateXlsx(
            @PathVariable UUID tenantId,
            @PathVariable UUID institutionId,
            Authentication authentication) {
        RbacPrincipal principal = extractTenantPrincipal(tenantId, authentication);
        byte[] file = userBulkUploadService.studentFamilyTemplateXlsx(principal, tenantId, institutionId);
        return ResponseEntity.ok()
                .header(org.springframework.http.HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=\"students_and_guardians_template.xlsx\"")
                .contentType(org.springframework.http.MediaType.parseMediaType(
                        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .body(file);
    }

    @PostMapping(value = "/institutions/{institutionId}/student-imports/check-file",
            consumes = org.springframework.http.MediaType.MULTIPART_FORM_DATA_VALUE)
    @Operation(summary = "Upload an .xlsx (or .csv) students-and-guardians file and check it like the CSV upload")
    public ResponseEntity<ImportJobResponse> checkStudentFamilyFile(
            @PathVariable UUID tenantId,
            @PathVariable UUID institutionId,
            @org.springframework.web.bind.annotation.RequestParam("file") org.springframework.web.multipart.MultipartFile file,
            Authentication authentication) throws java.io.IOException {
        RbacPrincipal principal = extractTenantPrincipal(tenantId, authentication);
        if (rateLimits != null) rateLimits.checkBulkImport(tenantId, principal.userAccountId(), remoteAddress());
        if (file.getSize() > XlsxSheets.MAX_BYTES) throw new com.edu360.api.exception.BusinessRuleViolationException(
                "IMPORT_FILE_TOO_LARGE", "The file is larger than 5 MB. Split it into smaller files.");
        return ResponseEntity.status(HttpStatus.ACCEPTED)
                .body(userBulkUploadService.checkStudentFamilyFile(principal, tenantId, institutionId, file.getBytes()));
    }

    @PostMapping("/user-imports")
    @Operation(summary = "Upload and pre-validate user import CSV (USER_BULK_UPLOAD / Rule MD-27)")
    public ResponseEntity<ImportJobResponse> createUserImport(
            @PathVariable UUID tenantId,
            @Valid @RequestBody UserImportRequest request,
            Authentication authentication) {

        RbacPrincipal principal = extractTenantPrincipal(tenantId, authentication);
        if (rateLimits != null) rateLimits.checkBulkImport(tenantId, principal.userAccountId(), remoteAddress());
        ImportJobResponse response = userBulkUploadService.createUserImport(principal, tenantId, request);
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(response);
    }

    @GetMapping("/imports/{importJobId}")
    @Operation(summary = "Get status and counts of an import job (Rule MD-27)")
    public ResponseEntity<ImportJobResponse> getImportJob(
            @PathVariable UUID tenantId,
            @PathVariable UUID importJobId,
            Authentication authentication) {

        RbacPrincipal principal = extractTenantPrincipal(tenantId, authentication);
        return ResponseEntity.ok(userBulkUploadService.getImportJob(principal, tenantId, importJobId));
    }

    @GetMapping("/imports/{importJobId}/errors")
    @Operation(summary = "List row-level validation errors with reasons (Rule MD-27)")
    public ResponseEntity<List<ImportRowErrorResponse>> listImportErrors(
            @PathVariable UUID tenantId,
            @PathVariable UUID importJobId,
            Authentication authentication) {

        RbacPrincipal principal = extractTenantPrincipal(tenantId, authentication);
        return ResponseEntity.ok(userBulkUploadService.listImportErrors(principal, tenantId, importJobId));
    }

    @PostMapping("/imports/{importJobId}/start")
    @Operation(summary = "Execute import under chosen mode: CLEAN_ONLY vs GOOD_ROWS_ONLY (Rule MD-27)")
    public ResponseEntity<ImportJobResponse> startImport(
            @PathVariable UUID tenantId,
            @PathVariable UUID importJobId,
            @Valid @RequestBody StartImportRequest request,
            Authentication authentication) {

        RbacPrincipal principal = extractTenantPrincipal(tenantId, authentication);
        ImportJobResponse response = userBulkUploadService.startImport(principal, tenantId, importJobId, request);
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(response);
    }

    private static String remoteAddress() {
        if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attributes) {
            return com.edu360.api.security.ApiRateLimitFilter.clientIp(attributes.getRequest());
        }
        return "UNKNOWN";
    }

    private RbacPrincipal extractTenantPrincipal(UUID tenantId, Authentication authentication) {
        if (authentication == null || !(authentication.getPrincipal() instanceof TenantPrincipal principal)) {
            throw new UnauthorizedException("Import operations require authenticated tenant principal.");
        }
        if (!tenantId.equals(principal.tenantId())) {
            throw new UnauthorizedException("tenantId in the path does not match the authenticated tenant.");
        }
        return new RbacPrincipal(principal.tenantId(), principal.userAccountId());
    }
}
