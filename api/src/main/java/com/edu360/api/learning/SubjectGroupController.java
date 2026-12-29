package com.edu360.api.learning;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping({"/api/tenants/{tenantId}/subject-groups", "/v1/tenants/{tenantId}/subject-groups"})
public class SubjectGroupController {
    private final SubjectGroupService service;

    public SubjectGroupController(SubjectGroupService service) { this.service = service; }

    @GetMapping
    public List<Map<String, Object>> list(@PathVariable UUID tenantId, @RequestParam UUID institutionId, Authentication auth) {
        return service.list(tenantId, LearningAccess.principal(auth, tenantId), institutionId);
    }

    @PostMapping
    public ResponseEntity<Map<String, Object>> create(@PathVariable UUID tenantId,
            @RequestBody SubjectGroupService.CreateRequest request, Authentication auth) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.create(tenantId, LearningAccess.principal(auth, tenantId), request));
    }

    @PutMapping("/{id}")
    public Map<String, Object> update(@PathVariable UUID tenantId, @PathVariable UUID id,
            @RequestHeader(value = "If-Match", required = false) String ifMatch,
            @RequestBody SubjectGroupService.UpdateRequest request, Authentication auth) {
        return service.update(tenantId, LearningAccess.principal(auth, tenantId), id, request, ifMatch);
    }

    @GetMapping("/{id}/members")
    public Map<String, Object> members(@PathVariable UUID tenantId, @PathVariable UUID id, Authentication auth) {
        return service.members(tenantId, LearningAccess.principal(auth, tenantId), id);
    }

    @PostMapping("/{id}/members")
    public Map<String, Object> addMembers(@PathVariable UUID tenantId, @PathVariable UUID id,
            @RequestBody SubjectGroupService.MembersRequest request, Authentication auth) {
        return service.addMembers(tenantId, LearningAccess.principal(auth, tenantId), id, request);
    }

    @DeleteMapping("/{id}/members/{memberId}")
    public Map<String, Object> removeMember(@PathVariable UUID tenantId, @PathVariable UUID id,
            @PathVariable UUID memberId, Authentication auth) {
        return service.removeMember(tenantId, LearningAccess.principal(auth, tenantId), id, memberId);
    }
}
