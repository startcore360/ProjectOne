package com.edu360.api.academic.controller;

import java.util.Map;
import java.util.UUID;

import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.edu360.api.academic.ResultAnalysisService;
import com.edu360.api.learning.LearningAccess;

@RestController
@RequestMapping({"/api/tenants/{tenantId}/results", "/v1/tenants/{tenantId}/results"})
public class ResultAnalysisController {
    private final ResultAnalysisService service;

    public ResultAnalysisController(ResultAnalysisService service) {
        this.service = service;
    }

    /** Figures of the published results of one exam; the latest published exam when none is named. */
    @GetMapping("/analysis")
    public Map<String, Object> analysis(@PathVariable UUID tenantId, @RequestParam UUID institutionId,
            @RequestParam(required = false) UUID examCycleId, @RequestParam(required = false) UUID sectionId,
            Authentication auth) {
        return service.analysis(tenantId, LearningAccess.principal(auth, tenantId), institutionId, examCycleId, sectionId);
    }
}
