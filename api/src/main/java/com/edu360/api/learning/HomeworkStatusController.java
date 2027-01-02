package com.edu360.api.learning;

import java.util.Map;
import java.util.UUID;

import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping({"/api/tenants/{tenantId}/academic/assignments/{assignmentId}/homework-statuses",
        "/v1/tenants/{tenantId}/assignments/{assignmentId}/homework-statuses"})
public class HomeworkStatusController {
    private final HomeworkStatusService service;

    public HomeworkStatusController(HomeworkStatusService service) { this.service = service; }

    @GetMapping
    public Map<String, Object> list(@PathVariable UUID tenantId, @PathVariable UUID assignmentId, Authentication auth) {
        return service.list(tenantId, LearningAccess.principal(auth, tenantId), assignmentId);
    }

    @PostMapping
    public Map<String, Object> mark(@PathVariable UUID tenantId, @PathVariable UUID assignmentId,
            @RequestBody HomeworkStatusService.Batch batch, Authentication auth) {
        return service.mark(tenantId, LearningAccess.principal(auth, tenantId), assignmentId, batch);
    }
}
