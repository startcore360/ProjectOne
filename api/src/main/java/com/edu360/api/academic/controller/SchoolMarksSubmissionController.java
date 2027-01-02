package com.edu360.api.academic.controller;

import com.edu360.api.academic.SchoolMarksSubmissionService;
import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.exception.ResourceNotFoundException;
import com.edu360.api.exception.UnauthorizedException;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Marks approval chain (MARKS_SCHOOL and MARKS_COLLEGE, D1 Part II §7): submit a paper, see where it stands, see what came back. */
@RestController
@RequestMapping({"/api/tenants/{tenantId}/academic/exams", "/v1/tenants/{tenantId}/academic/exams"})
public class SchoolMarksSubmissionController {
    private final SchoolMarksSubmissionService service;

    public SchoolMarksSubmissionController(SchoolMarksSubmissionService service) { this.service = service; }

    /** Where each section of the paper stands (not sent, waiting for whom, approved, sent back). */
    @GetMapping("/schedules/{scheduleId}/approval-status")
    public Map<String, Object> status(@PathVariable UUID tenantId, @PathVariable UUID scheduleId, Authentication auth) {
        return service.status(tenantId, principal(auth, tenantId), scheduleId);
    }

    /** Sends the paper for approval: one request per complete section not already waiting or approved. */
    @PostMapping("/schedules/{scheduleId}/submit-for-approval")
    public Map<String, Object> submit(@PathVariable UUID tenantId, @PathVariable UUID scheduleId, Authentication auth) {
        return service.submit(tenantId, principal(auth, tenantId), scheduleId);
    }

    /** Papers the caller sent that came back for correction, with the reason. */
    @GetMapping("/papers/sent-back-to-me")
    public List<Map<String, Object>> sentBack(@PathVariable UUID tenantId, Authentication auth) {
        return service.sentBackToMe(tenantId, principal(auth, tenantId));
    }

    private static TenantPrincipal principal(Authentication auth, UUID tenantId) {
        if (auth == null || !(auth.getPrincipal() instanceof TenantPrincipal p)) {
            throw new UnauthorizedException("Tenant authentication is required.");
        }
        if (!tenantId.equals(p.tenantId())) throw new ResourceNotFoundException("Exam resource not found.");
        return p;
    }
}
