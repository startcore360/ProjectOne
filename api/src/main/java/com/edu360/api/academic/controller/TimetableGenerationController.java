package com.edu360.api.academic.controller;

import com.edu360.api.academic.service.TimetableGenerationService;
import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.exception.ResourceNotFoundException;
import com.edu360.api.exception.UnauthorizedException;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping({
    "/api/tenants/{tenantId}/academic/timetable/generation",
    "/v1/tenants/{tenantId}/academic/timetable/generation"
})
@RequiredArgsConstructor
public class TimetableGenerationController {
    private final TimetableGenerationService service;
    private final com.edu360.api.academic.service.TimetableTeacherChangeService teacherChange;

    @GetMapping("/requirements")
    public List<Map<String, Object>> requirements(@PathVariable UUID tenantId,
            @RequestParam UUID institutionId, @RequestParam UUID academicSessionId, Authentication auth) {
        return service.requirements(tenantId, principal(auth, tenantId), institutionId, academicSessionId);
    }

    @PutMapping("/requirements")
    public Map<String, Object> saveRequirement(@PathVariable UUID tenantId,
            @Valid @RequestBody RequirementRequest body, Authentication auth) {
        return service.saveRequirement(tenantId, principal(auth, tenantId),
                new TimetableGenerationService.RequirementInput(body.institutionId(), body.academicSessionId(),
                        body.subjectAllocationId(), body.periodsPerWeek(), body.maxPerDay(),
                        body.needsDoublePeriod(), body.preferredPartOfDay(), body.requiredRoomKind()));
    }

    /** Every active subject + teacher allocation with its weekly periods, for the sections × subjects grid. */
    @GetMapping("/requirements/grid")
    public List<Map<String, Object>> requirementGrid(@PathVariable UUID tenantId,
            @RequestParam UUID institutionId, @RequestParam UUID academicSessionId, Authentication auth) {
        return service.requirementGrid(tenantId, principal(auth, tenantId), institutionId, academicSessionId);
    }

    /** Save many teachers' weekly periods in one call and one transaction (0 = leave the teacher out). */
    @PutMapping("/requirements/bulk")
    public List<Map<String, Object>> saveRequirements(@PathVariable UUID tenantId,
            @Valid @RequestBody BulkRequirementRequest body, Authentication auth) {
        return service.saveRequirements(tenantId, principal(auth, tenantId), body.institutionId(),
                body.academicSessionId(), body.items());
    }

    public record BulkRequirementRequest(@NotNull UUID institutionId, @NotNull UUID academicSessionId,
            @NotNull List<TimetableGenerationService.BulkRequirementItem> items) {}

    public record GiveToTeacherRequest(@NotNull UUID institutionId, @NotNull UUID academicSessionId,
            @NotNull UUID subjectAllocationId, @NotNull UUID staffAssignmentId) {}

    /** Gives one class's subject to another teacher (keeps its periods a week). Needs SUBJECT_ALLOCATE and TIMETABLE_BUILD. */
    @PostMapping("/allocations/give-to-teacher")
    public Map<String, Object> giveToTeacher(@PathVariable UUID tenantId,
            @Valid @RequestBody GiveToTeacherRequest body, Authentication auth) {
        return teacherChange.giveToTeacher(tenantId, principal(auth, tenantId), body.institutionId(),
                body.academicSessionId(), body.subjectAllocationId(), body.staffAssignmentId());
    }

    @GetMapping("/sessions")
    public List<com.edu360.api.institution.dto.AcademicSessionResponse> sessions(@PathVariable UUID tenantId,
            @RequestParam UUID institutionId, Authentication auth) {
        return service.sessionsForTimetable(tenantId, principal(auth, tenantId), institutionId);
    }

    @GetMapping("/allocations")
    public List<Map<String, Object>> activeAllocations(@PathVariable UUID tenantId,
            @RequestParam UUID institutionId, @RequestParam UUID academicSessionId, Authentication auth) {
        return service.activeAllocationsForGeneration(tenantId, principal(auth, tenantId), institutionId, academicSessionId);
    }

    @GetMapping("/teachers")
    public List<Map<String, Object>> teachers(@PathVariable UUID tenantId,
            @RequestParam UUID institutionId, @RequestParam UUID academicSessionId, Authentication auth) {
        return service.teachers(tenantId, principal(auth, tenantId), institutionId, academicSessionId);
    }

    @GetMapping("/teacher-availability")
    public List<Map<String, Object>> teacherAvailability(@PathVariable UUID tenantId,
            @RequestParam UUID institutionId, @RequestParam UUID academicSessionId, Authentication auth) {
        return service.teacherAvailability(tenantId, principal(auth, tenantId), institutionId, academicSessionId);
    }

    /** Every teacher with availability worked out automatically (weekly off, approved leave, periods already taught). */
    @GetMapping("/teacher-availability/overview")
    public List<Map<String, Object>> teacherAvailabilityOverview(@PathVariable UUID tenantId,
            @RequestParam UUID institutionId, @RequestParam UUID academicSessionId, Authentication auth) {
        return service.teacherAvailabilityOverview(tenantId, principal(auth, tenantId), institutionId, academicSessionId);
    }

    @PutMapping("/teacher-availability")
    public Map<String, Object> saveTeacherAvailability(@PathVariable UUID tenantId,
            @Valid @RequestBody AvailabilityRequest body, Authentication auth) {
        List<TimetableGenerationService.UnavailablePeriod> unavailable = body.unavailableSlots() == null
                ? List.of() : body.unavailableSlots().stream()
                    .map(p -> new TimetableGenerationService.UnavailablePeriod(p.dayOfWeek(), p.periodNo())).toList();
        return service.saveTeacherAvailability(tenantId, principal(auth, tenantId),
                new TimetableGenerationService.AvailabilityInput(body.institutionId(), body.academicSessionId(),
                        body.staffProfileId(), body.workingDays(), unavailable,
                        body.maxPeriodsPerDay(), body.maxPeriodsPerWeek()));
    }

    @GetMapping("/pins")
    public List<Map<String, Object>> pins(@PathVariable UUID tenantId,
            @RequestParam UUID institutionId, @RequestParam UUID academicSessionId, Authentication auth) {
        return service.pins(tenantId, principal(auth, tenantId), institutionId, academicSessionId);
    }

    @PostMapping("/pins")
    public ResponseEntity<Map<String, Object>> createPin(@PathVariable UUID tenantId,
            @Valid @RequestBody PinRequest body, Authentication auth) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.createPin(tenantId, principal(auth, tenantId),
                new TimetableGenerationService.PinInput(body.institutionId(), body.academicSessionId(),
                        body.sectionId(), body.subjectGroupId(), body.subjectAllocationId(), body.roomId(),
                        body.dayOfWeek(), body.periodNo(), body.label())));
    }

    @DeleteMapping("/pins/{pinId}")
    public ResponseEntity<Void> deactivatePin(@PathVariable UUID tenantId, @PathVariable UUID pinId,
            @RequestParam UUID institutionId, Authentication auth) {
        service.deactivatePin(tenantId, principal(auth, tenantId), institutionId, pinId);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/runs")
    public ResponseEntity<Map<String, Object>> generate(@PathVariable UUID tenantId,
            @Valid @RequestBody GenerateRequest body, Authentication auth) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.generate(tenantId, principal(auth, tenantId),
                new TimetableGenerationService.GenerateInput(body.institutionId(), body.academicSessionId(),
                        body.validFrom(), body.validTo(), body.seed(), body.scopeType(), body.scopeId())));
    }

    /** 204 when there is no open draft. Declared before /runs/{runId} for readability; Spring prefers the literal path. */
    @GetMapping("/runs/current")
    public ResponseEntity<Map<String, Object>> currentDraft(@PathVariable UUID tenantId,
            @RequestParam UUID institutionId, @RequestParam UUID academicSessionId, Authentication auth) {
        Map<String, Object> run = service.currentDraft(tenantId, principal(auth, tenantId), institutionId, academicSessionId);
        return run == null ? ResponseEntity.noContent().build() : ResponseEntity.ok(run);
    }

    @GetMapping("/runs/{runId}")
    public Map<String, Object> run(@PathVariable UUID tenantId, @PathVariable UUID runId,
            @RequestParam UUID institutionId, Authentication auth) {
        return service.getRun(tenantId, principal(auth, tenantId), institutionId, runId);
    }

    @PutMapping("/runs/{runId}/swap")
    public Map<String, Object> swap(@PathVariable UUID tenantId, @PathVariable UUID runId,
            @RequestParam UUID institutionId, @Valid @RequestBody SwapRequest body, Authentication auth) {
        return service.swapDraftSlots(tenantId, principal(auth, tenantId), institutionId, runId,
                body.firstSlotId(), body.secondSlotId());
    }

    @PostMapping("/runs/{runId}/publish")
    public Map<String, Object> publish(@PathVariable UUID tenantId, @PathVariable UUID runId,
            @RequestParam UUID institutionId,
            @RequestParam(required = false) @org.springframework.format.annotation.DateTimeFormat(
                    iso = org.springframework.format.annotation.DateTimeFormat.ISO.DATE) java.time.LocalDate effectiveFrom,
            Authentication auth) {
        return service.publish(tenantId, principal(auth, tenantId), institutionId, runId, effectiveFrom);
    }

    /** Makes (or returns) the one editable copy of the published timetable. */
    @PostMapping("/runs/edit-copy")
    public Map<String, Object> editCopy(@PathVariable UUID tenantId, @RequestParam UUID institutionId,
            @RequestParam UUID academicSessionId, Authentication auth) {
        return service.editCopy(tenantId, principal(auth, tenantId), institutionId, academicSessionId);
    }

    @PostMapping("/substitute-suggestions")
    public List<Map<String, Object>> substituteSuggestions(@PathVariable UUID tenantId,
            @Valid @RequestBody SubstituteRequest body, Authentication auth) {
        return service.substituteSuggestions(tenantId, principal(auth, tenantId),
                body.institutionId(), body.subjectAllocationId(), body.date(), body.periodNo());
    }

    public record RequirementRequest(@NotNull UUID institutionId, @NotNull UUID academicSessionId,
            @NotNull UUID subjectAllocationId, @Min(0) @Max(40) int periodsPerWeek,
            @Min(1) @Max(20) Integer maxPerDay, boolean needsDoublePeriod,
            @Pattern(regexp="ANY|MORNING|AFTERNOON") String preferredPartOfDay,
            @Pattern(regexp="CLASSROOM|LAB|GROUND|HALL|OTHER") String requiredRoomKind) {}

    public record UnavailablePeriodRequest(@Min(1) @Max(7) int dayOfWeek,
            @Min(1) @Max(20) int periodNo) {}

    public record AvailabilityRequest(@NotNull UUID institutionId, @NotNull UUID academicSessionId,
            @NotNull UUID staffProfileId, @NotEmpty List<@Min(1) @Max(7) Integer> workingDays,
            List<@Valid UnavailablePeriodRequest> unavailableSlots,
            @Min(1) @Max(20) int maxPeriodsPerDay, @Min(1) @Max(140) int maxPeriodsPerWeek) {}

    public record PinRequest(@NotNull UUID institutionId, @NotNull UUID academicSessionId,
            UUID sectionId, UUID subjectGroupId, UUID subjectAllocationId, UUID roomId,
            @Min(1) @Max(7) int dayOfWeek, @Min(1) @Max(20) int periodNo,
            @NotBlank String label) {}

    public record SubstituteRequest(@NotNull UUID institutionId, @NotNull UUID subjectAllocationId,
            @NotNull LocalDate date, @Min(1) @Max(20) int periodNo) {}

    public record SwapRequest(@NotNull UUID firstSlotId, @NotNull UUID secondSlotId) {}

    public record GenerateRequest(@NotNull UUID institutionId, @NotNull UUID academicSessionId,
            @NotNull LocalDate validFrom, LocalDate validTo, @NotNull Long seed,
            @Pattern(regexp="ALL|SECTION|TEACHER") String scopeType, UUID scopeId) {}

    private static TenantPrincipal principal(Authentication auth, UUID tenant) {
        if (auth == null || !(auth.getPrincipal() instanceof TenantPrincipal principal)) {
            throw new UnauthorizedException("Tenant authentication is required.");
        }
        if (!tenant.equals(principal.tenantId())) throw new ResourceNotFoundException("Tenant not found.");
        return principal;
    }
}
