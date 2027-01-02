package com.edu360.api.documents;

import java.util.List;
import java.util.UUID;

import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import com.edu360.api.config.TenantPrincipal;

import lombok.RequiredArgsConstructor;

@RestController
@RequiredArgsConstructor
@RequestMapping({"/v1/tenants/{tenantId}", "/api/tenants/{tenantId}"})
public class StudentDocumentController {
    private final StudentDocumentService service;

    @GetMapping("/institutions/{institutionId}/student-document-checklist")
    public ResponseEntity<List<StudentDocumentTypeResponse>> checklist(@PathVariable UUID tenantId,
            @PathVariable UUID institutionId, Authentication authentication) {
        return ResponseEntity.ok(service.checklist(tenantId, principal(authentication, tenantId), institutionId));
    }

    @PostMapping("/institutions/{institutionId}/student-document-checklist")
    public ResponseEntity<StudentDocumentTypeResponse> createChecklistType(@PathVariable UUID tenantId,
            @PathVariable UUID institutionId, @RequestBody CreateChecklistTypeRequest request,
            Authentication authentication) {
        return ResponseEntity.ok(service.createChecklistType(tenantId, principal(authentication, tenantId),
                institutionId, request.code(), request.name(), request.required()));
    }

    @PatchMapping("/institutions/{institutionId}/student-document-checklist/{typeId}")
    public ResponseEntity<StudentDocumentTypeResponse> updateChecklistType(@PathVariable UUID tenantId,
            @PathVariable UUID institutionId, @PathVariable UUID typeId,
            @RequestBody UpdateChecklistTypeRequest request, Authentication authentication) {
        return ResponseEntity.ok(service.updateChecklistType(tenantId, principal(authentication, tenantId),
                institutionId, typeId, request.name(), request.required(), request.active()));
    }

    @GetMapping("/students/{studentId}/documents")
    public ResponseEntity<List<StudentDocumentResponse>> list(@PathVariable UUID tenantId,
            @PathVariable UUID studentId, Authentication authentication) {
        return ResponseEntity.ok(service.list(tenantId, principal(authentication, tenantId), studentId));
    }

    @PostMapping(path="/students/{studentId}/documents", consumes="multipart/form-data")
    public ResponseEntity<StudentDocumentResponse> upload(@PathVariable UUID tenantId,
            @PathVariable UUID studentId, @RequestParam UUID documentTypeId,
            @RequestParam("file") MultipartFile file, Authentication authentication) {
        return ResponseEntity.ok(service.upload(tenantId, principal(authentication, tenantId),
                studentId, documentTypeId, file));
    }

    @PostMapping("/students/{studentId}/documents/{documentId}/seen-in-person")
    public ResponseEntity<StudentDocumentResponse> seenInPerson(@PathVariable UUID tenantId,
            @PathVariable UUID studentId, @PathVariable UUID documentId, Authentication authentication) {
        return ResponseEntity.ok(service.markSeenInPerson(tenantId, principal(authentication, tenantId),
                studentId, documentId));
    }

    @PostMapping("/students/{studentId}/documents/{documentId}/verify")
    public ResponseEntity<StudentDocumentResponse> verify(@PathVariable UUID tenantId,
            @PathVariable UUID studentId, @PathVariable UUID documentId, Authentication authentication) {
        return ResponseEntity.ok(service.verify(tenantId, principal(authentication, tenantId), studentId, documentId));
    }

    @PostMapping("/students/{studentId}/documents/{documentId}/reject")
    public ResponseEntity<StudentDocumentResponse> reject(@PathVariable UUID tenantId,
            @PathVariable UUID studentId, @PathVariable UUID documentId, @RequestBody RejectDocumentRequest request,
            Authentication authentication) {
        return ResponseEntity.ok(service.reject(tenantId, principal(authentication, tenantId),
                studentId, documentId, request.reason()));
    }

    @GetMapping("/institutions/{institutionId}/student-documents/pending-count")
    public ResponseEntity<PendingDocumentCountResponse> pendingCount(@PathVariable UUID tenantId,
            @PathVariable UUID institutionId, Authentication authentication) {
        long count = service.pendingCount(tenantId, principal(authentication, tenantId), institutionId);
        return ResponseEntity.ok(new PendingDocumentCountResponse(count));
    }

    private TenantPrincipal principal(Authentication authentication, UUID tenantId) {
        if (authentication == null || !(authentication.getPrincipal() instanceof TenantPrincipal p)
                || !tenantId.equals(p.tenantId())) {
            throw new AccessDeniedException("Sign in to the correct institution before accessing student documents. If access is still denied, contact your Tenant Admin.");
        }
        return p;
    }

    public record RejectDocumentRequest(String reason) {}
    public record UpdateChecklistTypeRequest(String name, boolean required, boolean active) {}
    public record CreateChecklistTypeRequest(String code, String name, boolean required) {}
    public record PendingDocumentCountResponse(long pendingCount) {}
}
