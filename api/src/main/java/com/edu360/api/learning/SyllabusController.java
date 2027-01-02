package com.edu360.api.learning;

import java.util.Map;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping({"/api/tenants/{tenantId}/syllabi", "/v1/tenants/{tenantId}/syllabi"})
public class SyllabusController {
    private final SyllabusService service;

    public SyllabusController(SyllabusService service) { this.service = service; }

    @GetMapping
    public Map<String, Object> list(@PathVariable UUID tenantId, @RequestParam UUID institutionId, Authentication auth) {
        return service.list(tenantId, LearningAccess.principal(auth, tenantId), institutionId);
    }

    @PostMapping
    public ResponseEntity<Map<String, Object>> create(@PathVariable UUID tenantId,
            @RequestBody SyllabusService.CreateRequest request, Authentication auth) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.create(tenantId, LearningAccess.principal(auth, tenantId), request));
    }

    @PutMapping("/{id}")
    public Map<String, Object> update(@PathVariable UUID tenantId, @PathVariable UUID id,
            @RequestHeader(value = "If-Match", required = false) String ifMatch,
            @RequestBody SyllabusService.UpdateRequest request, Authentication auth) {
        return service.update(tenantId, LearningAccess.principal(auth, tenantId), id, request, ifMatch);
    }

    @PostMapping("/{id}/publication")
    public Map<String, Object> publish(@PathVariable UUID tenantId, @PathVariable UUID id,
            @RequestHeader(value = "If-Match", required = false) String ifMatch, Authentication auth) {
        return service.publish(tenantId, LearningAccess.principal(auth, tenantId), id, ifMatch);
    }
}
