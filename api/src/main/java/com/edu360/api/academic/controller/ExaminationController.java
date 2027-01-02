package com.edu360.api.academic.controller;

import com.edu360.api.academic.ExaminationService;
import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.exception.ResourceNotFoundException;
import com.edu360.api.exception.UnauthorizedException;
import jakarta.validation.Valid;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping({"/api/tenants/{tenantId}/academic/exams", "/v1/tenants/{tenantId}/academic/exams"})
public class ExaminationController {
    private final ExaminationService service;
    public ExaminationController(ExaminationService service) { this.service = service; }

    private com.edu360.api.academic.CollegeMarksSubmissionService collegeMarks;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setCollegeMarks(com.edu360.api.academic.CollegeMarksSubmissionService collegeMarks) { this.collegeMarks = collegeMarks; }

    @PostMapping("/cycles")
    public ResponseEntity<Map<String, Object>> createCycle(@PathVariable UUID tenantId,
            @RequestBody ExaminationService.ExamCycleRequest request, Authentication auth) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.createCycle(tenantId, principal(auth, tenantId), request));
    }

    @PostMapping("/schedules")
    public ResponseEntity<Map<String, Object>> schedule(@PathVariable UUID tenantId,
            @RequestBody ExaminationService.ExamScheduleRequest request, Authentication auth) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.schedule(tenantId, principal(auth, tenantId), request));
    }

    @PostMapping("/cycles/{cycleId}/submit-for-approval")
    public ResponseEntity<Map<String, Object>> submitForApproval(@PathVariable UUID tenantId,
            @PathVariable UUID cycleId, Authentication auth) {
        return ResponseEntity.ok(service.submitForApproval(tenantId, principal(auth, tenantId), cycleId));
    }

    @PostMapping("/cycles/{cycleId}/publish")
    public ResponseEntity<Map<String, Object>> publish(@PathVariable UUID tenantId,
            @PathVariable UUID cycleId, Authentication auth) {
        return ResponseEntity.ok(service.publishCycle(tenantId, principal(auth, tenantId), cycleId));
    }

    @GetMapping("/cycles/{cycleId}/schedules")
    public List<Map<String, Object>> schedules(@PathVariable UUID tenantId, @PathVariable UUID cycleId, Authentication auth) {
        return service.schedules(tenantId, principal(auth, tenantId), cycleId);
    }

    @PostMapping("/schedules/{scheduleId}/invigilators/{staffUserId}")
    public ResponseEntity<Void> invigilator(@PathVariable UUID tenantId, @PathVariable UUID scheduleId,
            @PathVariable UUID staffUserId, Authentication auth) {
        service.assignInvigilator(tenantId, principal(auth, tenantId), scheduleId, staffUserId);
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping("/schedules/{scheduleId}/invigilators/{staffUserId}")
    public ResponseEntity<Void> removeInvigilator(@PathVariable UUID tenantId, @PathVariable UUID scheduleId,
            @PathVariable UUID staffUserId, Authentication auth) {
        service.removeInvigilator(tenantId, principal(auth, tenantId), scheduleId, staffUserId);
        return ResponseEntity.noContent().build();
    }

    @PutMapping("/cycles/{cycleId}")
    public Map<String, Object> updateCycle(@PathVariable UUID tenantId, @PathVariable UUID cycleId,
            @RequestBody ExaminationService.ExamCycleUpdateRequest request, Authentication auth) {
        return service.updateCycle(tenantId, principal(auth, tenantId), cycleId, request);
    }

    @DeleteMapping("/cycles/{cycleId}")
    public ResponseEntity<Void> deleteCycle(@PathVariable UUID tenantId, @PathVariable UUID cycleId,
            @RequestParam(required = false) Integer rowVersion, Authentication auth) {
        service.deleteCycle(tenantId, principal(auth, tenantId), cycleId, rowVersion);
        return ResponseEntity.noContent().build();
    }

    @PutMapping("/schedules/{scheduleId}")
    public Map<String, Object> updateSchedule(@PathVariable UUID tenantId, @PathVariable UUID scheduleId,
            @RequestBody ExaminationService.ExamScheduleUpdateRequest request, Authentication auth) {
        return service.updateSchedule(tenantId, principal(auth, tenantId), scheduleId, request);
    }

    @DeleteMapping("/schedules/{scheduleId}")
    public ResponseEntity<Void> deleteSchedule(@PathVariable UUID tenantId, @PathVariable UUID scheduleId,
            @RequestParam(required = false) Integer rowVersion, Authentication auth) {
        service.deleteSchedule(tenantId, principal(auth, tenantId), scheduleId, rowVersion);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/cycles")
    public List<Map<String,Object>> cycles(@PathVariable UUID tenantId,@RequestParam UUID institutionId,Authentication auth) {
        return service.cycles(tenantId,principal(auth,tenantId),institutionId);
    }

    @GetMapping("/hall-ticket-checks")
    public Map<String,Object> hallTicketPolicy(@PathVariable UUID tenantId,@RequestParam UUID institutionId,Authentication auth) {
        return service.hallTicketPolicy(tenantId,principal(auth,tenantId),institutionId);
    }

    @PutMapping("/hall-ticket-checks")
    public Map<String,Object> updateHallTicketPolicy(@PathVariable UUID tenantId,@Valid @RequestBody HallTicketPolicyRequest request,Authentication auth) {
        return service.updateHallTicketPolicy(tenantId,principal(auth,tenantId),request.institutionId(),request.attendanceCheckEnabled(),request.feeCheckEnabled());
    }

    @PostMapping("/cycles/{cycleId}/hall-tickets/generate")
    public Map<String,Object> generateHallTickets(@PathVariable UUID tenantId,@PathVariable UUID cycleId,Authentication auth) {
        return service.generateHallTickets(tenantId,principal(auth,tenantId),cycleId);
    }

    @GetMapping("/cycles/{cycleId}/hall-tickets")
    public List<Map<String,Object>> hallTickets(@PathVariable UUID tenantId,@PathVariable UUID cycleId,Authentication auth) {
        return service.hallTickets(tenantId,principal(auth,tenantId),cycleId);
    }

    @PostMapping("/hall-tickets/{ticketId}/override")
    public Map<String,Object> overrideHallTicket(@PathVariable UUID tenantId,@PathVariable UUID ticketId,
            @Valid @RequestBody HallTicketOverrideRequest request,Authentication auth) {
        return service.overrideHallTicket(tenantId,principal(auth,tenantId),ticketId,request.reason());
    }

    @GetMapping("/schedules/{scheduleId}/marks-sheet")
    public Map<String, Object> marksSheet(@PathVariable UUID tenantId, @PathVariable UUID scheduleId, Authentication auth) {
        return service.marksSheet(tenantId, principal(auth, tenantId), scheduleId);
    }

    @PostMapping("/marks")
    public ResponseEntity<Map<String, Object>> enterMarks(@PathVariable UUID tenantId,
            @RequestBody ExaminationService.MarksEntryRequest request, Authentication auth) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.enterMarks(tenantId, principal(auth, tenantId), request));
    }

    @PostMapping("/marks/{markId}/course-teacher-approve")
    public Map<String, Object> courseTeacherApprove(@PathVariable UUID tenantId,
            @PathVariable UUID markId, Authentication auth) {
        TenantPrincipal actor = principal(auth, tenantId);
        // UD-47: only marks already with an examiner finish the old way; none may start on it.
        if (collegeMarks != null) collegeMarks.requireOldPathAllowed(tenantId, markId);
        return service.courseTeacherApprove(tenantId, actor, markId);
    }

    /** Marks sent to the caller as external examiner before UD-47, still waiting for their check. */
    @GetMapping("/marks/waiting-for-my-check")
    public List<Map<String, Object>> waitingForMyCheck(@PathVariable UUID tenantId, Authentication auth) {
        TenantPrincipal actor = principal(auth, tenantId);
        return collegeMarks == null ? List.of() : collegeMarks.waitingForMyCheck(tenantId, actor);
    }

    @PostMapping("/marks/{markId}/external-moderation")
    public Map<String, Object> externalModerate(@PathVariable UUID tenantId, @PathVariable UUID markId,
            @RequestBody ExternalModerationRequest request, Authentication auth) {
        return service.externalModerate(tenantId, principal(auth, tenantId), markId,
                request.moderatedMarks(), request.decision(), request.comment());
    }


    @GetMapping("/marks/awaiting-approval")
    public List<Map<String, Object>> marksAwaitingApproval(@PathVariable UUID tenantId,
            @RequestParam UUID institutionId, Authentication auth) {
        return service.marksAwaitingApproval(tenantId, principal(auth, tenantId), institutionId);
    }

    @PostMapping("/marks/{markId}/principal-approve")
    public Map<String, Object> principalApproveMarks(@PathVariable UUID tenantId, @PathVariable UUID markId,
            @RequestBody PrincipalApprovalRequest request, Authentication auth) {
        return service.principalApproveMarks(tenantId, principal(auth, tenantId), markId,
                request.decision(), request.comment());
    }

    private static TenantPrincipal principal(Authentication auth, UUID tenantId) {
        if (auth == null || !(auth.getPrincipal() instanceof TenantPrincipal p)) throw new UnauthorizedException("Tenant authentication is required.");
        if (!tenantId.equals(p.tenantId())) throw new ResourceNotFoundException("Exam resource not found.");
        return p;
    }
    public record ExternalModerationRequest(BigDecimal moderatedMarks, String decision, String comment) {}
    public record PrincipalApprovalRequest(String decision, String comment) {}
    public record HallTicketPolicyRequest(UUID institutionId, boolean attendanceCheckEnabled, boolean feeCheckEnabled) {}
    public record HallTicketOverrideRequest(@jakarta.validation.constraints.NotBlank String reason) {}
}
