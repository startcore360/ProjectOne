package com.edu360.api.learning;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping({"/api/tenants/{tenantId}/study-materials", "/v1/tenants/{tenantId}/study-materials"})
public class StudyMaterialController {
    private final StudyMaterialService service;

    public StudyMaterialController(StudyMaterialService service) { this.service = service; }

    @GetMapping
    public Map<String, Object> list(@PathVariable UUID tenantId, @RequestParam UUID institutionId, Authentication auth) {
        return service.list(tenantId, LearningAccess.principal(auth, tenantId), institutionId);
    }

    @GetMapping("/choices")
    public List<Map<String, Object>> choices(@PathVariable UUID tenantId, @RequestParam UUID institutionId, Authentication auth) {
        return service.choices(tenantId, LearningAccess.principal(auth, tenantId), institutionId);
    }

    @PostMapping
    public ResponseEntity<Map<String, Object>> create(@PathVariable UUID tenantId,
            @RequestBody StudyMaterialService.CreateRequest request, Authentication auth) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.create(tenantId, LearningAccess.principal(auth, tenantId), request));
    }

    @PostMapping("/{id}/archive")
    public Map<String, Object> archive(@PathVariable UUID tenantId, @PathVariable UUID id,
            @RequestHeader(value = "If-Match", required = false) String ifMatch, Authentication auth) {
        return service.archive(tenantId, LearningAccess.principal(auth, tenantId), id, ifMatch);
    }
}
