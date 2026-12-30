package com.edu360.api.risk;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.edu360.api.learning.LearningAccess;

@RestController
@RequestMapping({"/api/tenants/{tenantId}/risk", "/v1/tenants/{tenantId}/risk"})
public class RiskController {
    private final RiskService service;

    public RiskController(RiskService service) { this.service = service; }

    @GetMapping("/limits")
    public Map<String, Object> limits(@PathVariable UUID tenantId, @RequestParam UUID institutionId, Authentication auth) {
        return service.limits(tenantId, LearningAccess.principal(auth, tenantId), institutionId);
    }

    @PutMapping("/limits")
    public Map<String, Object> saveLimits(@PathVariable UUID tenantId, @RequestParam UUID institutionId,
            @RequestBody RiskThresholds.Limits limits, Authentication auth) {
        return service.saveLimits(tenantId, LearningAccess.principal(auth, tenantId), institutionId, limits);
    }

    @GetMapping("/students")
    public Map<String, Object> list(@PathVariable UUID tenantId, @RequestParam UUID institutionId, @RequestParam(required = false) String level,
            @RequestParam(required = false) UUID sectionId, @RequestParam(required = false) String reason,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "25") int size, Authentication auth) {
        return service.list(tenantId, LearningAccess.principal(auth, tenantId), institutionId, level, sectionId, reason, page, size);
    }

    @GetMapping("/classes")
    public List<Map<String, Object>> classes(@PathVariable UUID tenantId, @RequestParam UUID institutionId, Authentication auth) {
        return service.classes(tenantId, LearningAccess.principal(auth, tenantId), institutionId);
    }

    @GetMapping("/students/{enrollmentId}")
    public Map<String, Object> student(@PathVariable UUID tenantId, @PathVariable UUID enrollmentId, @RequestParam UUID institutionId, Authentication auth) {
        return service.student(tenantId, LearningAccess.principal(auth, tenantId), institutionId, enrollmentId);
    }

    @PostMapping("/students/{enrollmentId}/remarks")
    public ResponseEntity<Map<String, Object>> addRemark(@PathVariable UUID tenantId, @PathVariable UUID enrollmentId, @RequestParam UUID institutionId,
            @RequestBody RiskService.RemarkRequest request, Authentication auth) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(service.addRemark(tenantId, LearningAccess.principal(auth, tenantId), institutionId, enrollmentId, request));
    }

    @GetMapping("/me")
    public Map<String, Object> mine(@PathVariable UUID tenantId, Authentication auth) {
        return service.mine(tenantId, LearningAccess.principal(auth, tenantId));
    }

    @GetMapping("/children/{studentId}")
    public Map<String, Object> child(@PathVariable UUID tenantId, @PathVariable UUID studentId, Authentication auth) {
        return service.child(tenantId, LearningAccess.principal(auth, tenantId), studentId);
    }
}
