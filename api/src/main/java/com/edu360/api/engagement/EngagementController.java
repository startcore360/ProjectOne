package com.edu360.api.engagement;

import java.util.UUID;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.exception.ResourceNotFoundException;
import com.edu360.api.exception.UnauthorizedException;

@RestController
@RequestMapping({"/api/tenants/{tenantId}/engagement","/v1/tenants/{tenantId}/engagement"})
public class EngagementController {
    private final EngagementService service;

    public EngagementController(EngagementService service) { this.service=service; }

    @GetMapping("/student")
    public ResponseEntity<EngagementService.StudentView> student(@PathVariable UUID tenantId,Authentication auth) {
        EngagementService.StudentView view=service.student(tenantId,principal(auth,tenantId));
        return view==null?ResponseEntity.noContent().build():ResponseEntity.ok(view);
    }

    @GetMapping("/teacher")
    public ResponseEntity<EngagementService.TeacherView> teacher(@PathVariable UUID tenantId,Authentication auth) {
        EngagementService.TeacherView view=service.teacher(tenantId,principal(auth,tenantId));
        return view==null?ResponseEntity.noContent().build():ResponseEntity.ok(view);
    }

    @GetMapping("/guardian/children/{studentId}")
    public ResponseEntity<EngagementService.StudentView> guardianChild(@PathVariable UUID tenantId,
            @PathVariable UUID studentId,Authentication auth) {
        EngagementService.StudentView view=service.guardianChild(tenantId,principal(auth,tenantId),studentId);
        return view==null?ResponseEntity.noContent().build():ResponseEntity.ok(view);
    }

    @GetMapping("/overview")
    public ResponseEntity<EngagementService.LeadershipSummary> overview(@PathVariable UUID tenantId,Authentication auth) {
        EngagementService.LeadershipSummary view=service.overview(tenantId,principal(auth,tenantId));
        return view==null?ResponseEntity.noContent().build():ResponseEntity.ok(view);
    }

    @GetMapping("/settings/{institutionId}")
    public EngagementService.FeatureSetting setting(@PathVariable UUID tenantId,
            @PathVariable UUID institutionId,Authentication auth) {
        return service.featureSetting(tenantId,principal(auth,tenantId),institutionId);
    }

    @PutMapping("/settings/{institutionId}")
    public EngagementService.FeatureSetting updateSetting(@PathVariable UUID tenantId,
            @PathVariable UUID institutionId,@RequestBody FeatureSettingRequest request,Authentication auth) {
        if(request==null) throw new IllegalArgumentException("Choose whether engagement is enabled.");
        return service.updateFeatureSetting(tenantId,principal(auth,tenantId),institutionId,request.enabled());
    }

    @PutMapping("/sections/{sectionId}/goal")
    public ResponseEntity<Void> saveClassGoal(@PathVariable UUID tenantId,@PathVariable UUID sectionId,
            @RequestBody EngagementService.ClassGoalRequest request,Authentication auth) {
        service.saveClassGoal(tenantId,principal(auth,tenantId),sectionId,request);
        return ResponseEntity.noContent().build();
    }

    @PutMapping("/programs/{programId}/semesters/{semesterId}/goal")
    public ResponseEntity<Void> saveProgramSemesterGoal(@PathVariable UUID tenantId,
            @PathVariable UUID programId,@PathVariable UUID semesterId,
            @RequestBody EngagementService.ClassGoalRequest request,Authentication auth) {
        service.saveProgramSemesterGoal(tenantId,principal(auth,tenantId),programId,semesterId,request);
        return ResponseEntity.noContent().build();
    }

    private static TenantPrincipal principal(Authentication auth,UUID tenantId) {
        if(auth==null || !(auth.getPrincipal() instanceof TenantPrincipal actor))
            throw new UnauthorizedException("A signed-in tenant account is required.");
        if(!tenantId.equals(actor.tenantId())) throw new ResourceNotFoundException("Engagement information was not found.");
        return actor;
    }

    public record FeatureSettingRequest(boolean enabled) {}
}
