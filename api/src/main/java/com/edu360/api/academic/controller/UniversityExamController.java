package com.edu360.api.academic.controller;

import com.edu360.api.academic.UniversityExamService;
import com.edu360.api.learning.LearningAccess;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

/** University exams, planned by the Controller of Examinations for many colleges at once (WF-18). */
@RestController
@RequestMapping({"/api/tenants/{tenantId}/academic/exams/university", "/v1/tenants/{tenantId}/academic/exams/university"})
public class UniversityExamController {
    private final UniversityExamService service;

    public UniversityExamController(UniversityExamService service) { this.service = service; }

    @GetMapping
    public List<Map<String, Object>> list(@PathVariable UUID tenantId, Authentication auth) {
        return service.list(tenantId, LearningAccess.principal(auth, tenantId));
    }

    @GetMapping("/options")
    public Map<String, Object> options(@PathVariable UUID tenantId, Authentication auth) {
        return service.options(tenantId, LearningAccess.principal(auth, tenantId));
    }

    @PostMapping("/check")
    public Map<String, Object> check(@PathVariable UUID tenantId, @RequestBody UniversityExamService.ExamRequest request, Authentication auth) {
        return service.check(tenantId, LearningAccess.principal(auth, tenantId), request);
    }

    @PostMapping
    public ResponseEntity<Map<String, Object>> create(@PathVariable UUID tenantId, @RequestBody UniversityExamService.ExamRequest request, Authentication auth) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.create(tenantId, LearningAccess.principal(auth, tenantId), request));
    }

    @PostMapping("/{universityExamId}/publish")
    public Map<String, Object> publish(@PathVariable UUID tenantId, @PathVariable UUID universityExamId, Authentication auth) {
        return service.publish(tenantId, LearningAccess.principal(auth, tenantId), universityExamId);
    }

    @DeleteMapping("/{universityExamId}")
    public ResponseEntity<Void> delete(@PathVariable UUID tenantId, @PathVariable UUID universityExamId, Authentication auth) {
        service.delete(tenantId, LearningAccess.principal(auth, tenantId), universityExamId);
        return ResponseEntity.noContent().build();
    }
}
