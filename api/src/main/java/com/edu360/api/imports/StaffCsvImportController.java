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
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.web.bind.annotation.RestController;

import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.exception.UnauthorizedException;
import com.edu360.api.imports.dto.ImportJobResponse;
import com.edu360.api.imports.dto.ImportRowErrorResponse;
import com.edu360.api.imports.dto.ImportTemplateResponse;
import com.edu360.api.rbac.RbacPrincipal;
import com.edu360.api.security.RateLimitService;

/** STAFF CSV endpoints sharing C1 import job and sign-in-sheet resources. */
@RestController
@RequestMapping({"/v1/tenants/{tenantId}","/api/tenants/{tenantId}"})
public class StaffCsvImportController {
    private final StaffCsvImportService service;
    @Autowired(required = false) private RateLimitService rateLimits;
    public StaffCsvImportController(StaffCsvImportService service) { this.service=service; }

    @GetMapping("/staff-import-template")
    public ImportTemplateResponse template(@PathVariable UUID tenantId,@RequestParam UUID institutionId,
            Authentication authentication) {
        return service.template(principal(tenantId,authentication),institutionId);
    }
    /** The staff template as an Excel file (text columns, dropdowns, instructions sheet). */
    @GetMapping("/staff-import-template.xlsx")
    public ResponseEntity<byte[]> templateXlsx(@PathVariable UUID tenantId,@RequestParam UUID institutionId,
            Authentication authentication) {
        byte[] file=service.templateXlsx(principal(tenantId,authentication),institutionId);
        return ResponseEntity.ok()
                .header(org.springframework.http.HttpHeaders.CONTENT_DISPOSITION,"attachment; filename=\"staff_import_template.xlsx\"")
                .contentType(org.springframework.http.MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .body(file);
    }
    /** Upload an .xlsx (or .csv) staff file; checked exactly like the CSV body below. */
    @PostMapping(value="/staff-imports/check-file",consumes=org.springframework.http.MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<ImportJobResponse> checkFile(@PathVariable UUID tenantId,@RequestParam UUID institutionId,
            @RequestParam("file") org.springframework.web.multipart.MultipartFile file,Authentication authentication)
            throws java.io.IOException {
        RbacPrincipal actor = principal(tenantId,authentication);
        if(rateLimits!=null) rateLimits.checkBulkImport(tenantId,actor.userAccountId(),remoteAddress());
        if(file.getSize()>XlsxSheets.MAX_BYTES) throw new com.edu360.api.exception.BusinessRuleViolationException(
                "IMPORT_FILE_TOO_LARGE","The file is larger than 5 MB. Split it into smaller files.");
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(service.checkFile(actor,institutionId,file.getBytes()));
    }
    @PostMapping("/staff-imports/check")
    public ResponseEntity<ImportJobResponse> check(@PathVariable UUID tenantId,@RequestParam UUID institutionId,
            @RequestBody CsvBody body,Authentication authentication) {
        RbacPrincipal actor = principal(tenantId,authentication);
        if(rateLimits!=null) rateLimits.checkBulkImport(tenantId,actor.userAccountId(),remoteAddress());
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(service.check(actor,institutionId,body.csvContent()));
    }
    @PostMapping("/staff-imports/{jobId}/start")
    public ImportJobResponse start(@PathVariable UUID tenantId,@PathVariable UUID jobId,@RequestBody StartBody body,
            Authentication authentication) {
        return service.start(principal(tenantId,authentication),jobId,body.importMode());
    }
    @GetMapping("/staff-imports/{jobId}/errors")
    public List<ImportRowErrorResponse> errors(@PathVariable UUID tenantId,@PathVariable UUID jobId,Authentication authentication) {
        return service.errors(principal(tenantId,authentication),jobId);
    }
    private static String remoteAddress() {
        if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attributes) {
            return com.edu360.api.security.ApiRateLimitFilter.clientIp(attributes.getRequest());
        }
        return "UNKNOWN";
    }

    private RbacPrincipal principal(UUID tenantId,Authentication authentication) {
        if(authentication==null||!(authentication.getPrincipal() instanceof TenantPrincipal p)||!tenantId.equals(p.tenantId()))
            throw new UnauthorizedException("Sign in with the correct institution account to manage staff imports. Contact your Admin if access should be available.");
        return new RbacPrincipal(p.tenantId(),p.userAccountId());
    }
    public record CsvBody(String csvContent) {}
    public record StartBody(String importMode) {}
}
