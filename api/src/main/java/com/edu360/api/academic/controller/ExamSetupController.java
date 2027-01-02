package com.edu360.api.academic.controller;

import com.edu360.api.academic.ExamPatternService;
import com.edu360.api.academic.ExamRuleService;
import com.edu360.api.learning.LearningAccess;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

/** Exam rules and exam patterns (D5 /exam-rules and /exam-patterns). */
@RestController
@RequestMapping({"/api/tenants/{tenantId}", "/v1/tenants/{tenantId}"})
public class ExamSetupController {
    private final ExamRuleService rules;
    private final ExamPatternService patterns;

    public ExamSetupController(ExamRuleService rules, ExamPatternService patterns) {
        this.rules = rules;
        this.patterns = patterns;
    }

    @GetMapping("/exam-rules")
    public Map<String, Object> rules(@PathVariable UUID tenantId, @RequestParam(required = false) UUID institutionId, Authentication auth) {
        return rules.list(tenantId, LearningAccess.principal(auth, tenantId), institutionId);
    }

    @GetMapping("/exam-rules/{id}")
    public Map<String, Object> rule(@PathVariable UUID tenantId, @PathVariable UUID id, Authentication auth) {
        return rules.get(tenantId, LearningAccess.principal(auth, tenantId), id);
    }

    @PostMapping("/exam-rules")
    public ResponseEntity<Map<String, Object>> createRule(@PathVariable UUID tenantId, @RequestBody ExamRuleService.RuleRequest request, Authentication auth) {
        return ResponseEntity.status(HttpStatus.CREATED).body(rules.create(tenantId, LearningAccess.principal(auth, tenantId), request));
    }

    @PatchMapping("/exam-rules/{id}")
    public Map<String, Object> updateRule(@PathVariable UUID tenantId, @PathVariable UUID id,
            @RequestHeader(value = "If-Match", required = false) String ifMatch, @RequestBody ExamRuleService.RuleRequest request, Authentication auth) {
        return rules.update(tenantId, LearningAccess.principal(auth, tenantId), id, request, ifMatch);
    }

    @PostMapping("/exam-rules/{id}/activation")
    public Map<String, Object> activateRule(@PathVariable UUID tenantId, @PathVariable UUID id,
            @RequestHeader(value = "If-Match", required = false) String ifMatch, Authentication auth) {
        return rules.activate(tenantId, LearningAccess.principal(auth, tenantId), id, ifMatch);
    }

    @GetMapping("/exam-patterns")
    public Map<String, Object> patterns(@PathVariable UUID tenantId, @RequestParam(required = false) UUID institutionId, Authentication auth) {
        return patterns.list(tenantId, LearningAccess.principal(auth, tenantId), institutionId);
    }

    @PostMapping("/exam-patterns")
    public ResponseEntity<Map<String, Object>> createPattern(@PathVariable UUID tenantId, @RequestBody ExamPatternService.CreateRequest request, Authentication auth) {
        return ResponseEntity.status(HttpStatus.CREATED).body(patterns.create(tenantId, LearningAccess.principal(auth, tenantId), request));
    }

    @PostMapping("/exam-patterns/{id}/versions")
    public ResponseEntity<Map<String, Object>> newPatternVersion(@PathVariable UUID tenantId, @PathVariable UUID id,
            @RequestHeader(value = "If-Match", required = false) String ifMatch, @RequestBody ExamPatternService.VersionRequest request, Authentication auth) {
        return ResponseEntity.status(HttpStatus.CREATED).body(patterns.newVersion(tenantId, LearningAccess.principal(auth, tenantId), id, request, ifMatch));
    }

    @PostMapping("/exam-patterns/{id}/retirement")
    public Map<String, Object> retirePattern(@PathVariable UUID tenantId, @PathVariable UUID id,
            @RequestHeader(value = "If-Match", required = false) String ifMatch, Authentication auth) {
        return patterns.retire(tenantId, LearningAccess.principal(auth, tenantId), id, ifMatch);
    }
}
