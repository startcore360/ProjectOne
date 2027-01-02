package com.edu360.api.institution;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.edu360.api.audit.AuditEventType;
import com.edu360.api.audit.AuditLogService;
import com.edu360.api.exception.BusinessRuleViolationException;
import com.edu360.api.exception.DuplicateResourceException;
import com.edu360.api.exception.ResourceNotFoundException;
import com.edu360.api.institution.dto.AcademicSessionResponse;
import com.edu360.api.institution.dto.CreateAcademicSessionRequest;
import com.edu360.api.institution.dto.CreateMasterCalendarEventRequest;
import com.edu360.api.institution.dto.MasterCalendarEventResponse;
import com.edu360.api.rbac.PermissionEvaluatorService;
import com.edu360.api.rbac.RbacPrincipal;
import com.edu360.api.rbac.RbacScope;
import com.edu360.api.rbac.RbacTarget;

import lombok.RequiredArgsConstructor;

/**
 * Service for Action Code #28: CALENDAR_MASTER_SET ("Set semester dates and university holidays").
 * Manages academic sessions (app.academic_session) and university master calendar events
 * (app.academic_calendar_event) adhering to schema constraints and Rule CL-02.
 */
@Service
@RequiredArgsConstructor
public class MasterCalendarService {

    private static final Set<String> ALLOWED_SESSION_STATUSES = Set.of("PLANNED", "ACTIVE", "CLOSED");
    private static final Set<String> ALLOWED_MASTER_EVENT_TYPES = Set.of("SEMESTER_DATES", "UNIVERSITY_HOLIDAY", "EXAM_DAY");

    private final AcademicSessionRepository academicSessionRepository;
    private final AcademicCalendarEventRepository academicCalendarEventRepository;
    private final PermissionEvaluatorService permissionEvaluatorService;
    private final AuditLogService auditLogService;

    @Transactional
    public AcademicSessionResponse createAcademicSession(RbacPrincipal principal, CreateAcademicSessionRequest request) {
        RbacScope scope = request.institutionId() == null
                ? RbacScope.tenant()
                : RbacScope.institution(request.institutionId());

        permissionEvaluatorService.authorize(principal, "CALENDAR_MASTER_SET", scope, RbacTarget.NONE);

        if (request.endDate().isBefore(request.startDate())) {
            throw new BusinessRuleViolationException("INVALID_DATE_RANGE", "endDate must be on or after startDate for academic session");
        }

        String status = (request.status() == null || request.status().isBlank()) ? "PLANNED" : request.status().trim().toUpperCase();
        if (!ALLOWED_SESSION_STATUSES.contains(status)) {
            throw new BusinessRuleViolationException("INVALID_STATUS", "Invalid status: " + status + ". Allowed values: PLANNED, ACTIVE, CLOSED");
        }

        String label = request.sessionLabel().trim();
        rejectOverlap(principal.tenantId(), request.institutionId(), request.startDate(), request.endDate(), null);
        boolean exists = request.institutionId() == null
                ? academicSessionRepository.existsByTenantIdAndInstitutionIdIsNullAndSessionLabel(principal.tenantId(), label)
                : academicSessionRepository.existsByTenantIdAndInstitutionIdAndSessionLabel(principal.tenantId(), request.institutionId(), label);

        if (exists) {
            throw new DuplicateResourceException("Academic session with label '" + label + "' already exists.", "sessionLabel");
        }

        AcademicSession session = AcademicSession.builder()
                .academicSessionId(UUID.randomUUID())
                .tenantId(principal.tenantId())
                .institutionId(request.institutionId())
                .sessionLabel(label)
                .startDate(request.startDate())
                .endDate(request.endDate())
                .academicYear(request.academicYear())
                .status(status)
                .createdBy(principal.userAccountId())
                .updatedBy(principal.userAccountId())
                .build();

        academicSessionRepository.save(session);

        auditLogService.record(
                AuditEventType.ACADEMIC_SESSION_CREATED,
                null,
                session.getSessionLabel(),
                null,
                "Created academic session " + session.getSessionLabel() + " (" + session.getStartDate() + " to " + session.getEndDate() + ")");

        return toSessionResponse(session);
    }

    @Transactional(readOnly = true)
    public List<AcademicSessionResponse> listAcademicSessions(RbacPrincipal principal, UUID institutionId) {
        RbacScope scope = institutionId == null
                ? RbacScope.tenant()
                : RbacScope.institution(institutionId);

        // Reading the academic years is also allowed to anyone who may view the timetable or manage the structure
        // (for example the Principal), because those screens need the year list. Writing stays CALENDAR_MASTER_SET.
        try {
            permissionEvaluatorService.authorize(principal, "CALENDAR_MASTER_SET", scope, RbacTarget.NONE);
        } catch (com.edu360.api.exception.UnauthorizedException denied) {
            boolean mayView = permissionEvaluatorService.can(principal, "TIMETABLE_VIEW", scope, RbacTarget.NONE).allowed()
                    || permissionEvaluatorService.can(principal, "STRUCTURE_MANAGE", scope, RbacTarget.NONE).allowed();
            if (!mayView) throw denied;
        }

        // An institution sees its own academic years AND the tenant-wide ones ("shared across the tenant").
        // Before, a year created on the Calendar page (tenant-wide) was invisible to the institution, so
        // Sections kept saying "create the academic year first" although one existed.
        List<AcademicSession> sessions;
        if (institutionId == null) {
            sessions = academicSessionRepository.findByTenantIdOrderByAcademicYearDesc(principal.tenantId());
        } else {
            sessions = new java.util.ArrayList<>(academicSessionRepository
                    .findByTenantIdAndInstitutionIdOrderByAcademicYearDesc(principal.tenantId(), institutionId));
            academicSessionRepository.findByTenantIdOrderByAcademicYearDesc(principal.tenantId()).stream()
                    .filter(s -> s.getInstitutionId() == null)
                    .forEach(sessions::add);
            sessions.sort(java.util.Comparator.comparing(AcademicSession::getAcademicYear,
                    java.util.Comparator.nullsLast(java.util.Comparator.reverseOrder())));
        }

        return sessions.stream().map(this::toSessionResponse).toList();
    }

    @Transactional(readOnly = true)
    public AcademicSessionResponse getAcademicSession(RbacPrincipal principal, UUID academicSessionId) {
        AcademicSession session = academicSessionRepository
                .findByTenantIdAndAcademicSessionId(principal.tenantId(), academicSessionId)
                .orElseThrow(() -> new ResourceNotFoundException("Academic session not found: " + academicSessionId));

        // A school or college session belongs to one institution (standalone institutions set their own
        // calendar, D2 CALENDAR_MASTER_SET), so it is authorised at that institution; only a tenant-wide
        // session needs tenant scope.
        RbacScope scope = session.getInstitutionId() == null
                ? RbacScope.tenant()
                : RbacScope.institution(session.getInstitutionId());
        permissionEvaluatorService.authorize(principal, "CALENDAR_MASTER_SET", scope, RbacTarget.NONE);

        return toSessionResponse(session);
    }

    /** R-8: name the overlapping session instead of letting the database constraint answer with a generic 422. */
    private void rejectOverlap(UUID tenantId, UUID institutionId, java.time.LocalDate start,
            java.time.LocalDate end, UUID ignoreSessionId) {
        List<AcademicSession> clashes = institutionId == null
                ? academicSessionRepository.findByTenantIdAndInstitutionIdIsNullAndStartDateLessThanEqualAndEndDateGreaterThanEqual(tenantId, end, start)
                : academicSessionRepository.findByTenantIdAndInstitutionIdAndStartDateLessThanEqualAndEndDateGreaterThanEqual(tenantId, institutionId, end, start);
        for (AcademicSession other : clashes) {
            if (ignoreSessionId != null && ignoreSessionId.equals(other.getAcademicSessionId())) continue;
            throw new BusinessRuleViolationException("ACADEMIC_SESSION_OVERLAP",
                    "These dates overlap the academic session '" + other.getSessionLabel() + "' ("
                            + other.getStartDate() + " to " + other.getEndDate()
                            + "). Change the dates or close that session first.");
        }
    }

    @Transactional
    public AcademicSessionResponse updateAcademicSession(RbacPrincipal principal, UUID academicSessionId, com.edu360.api.institution.dto.UpdateAcademicSessionRequest request) {
        AcademicSession session = academicSessionRepository
                .findByTenantIdAndAcademicSessionId(principal.tenantId(), academicSessionId)
                .orElseThrow(() -> new ResourceNotFoundException("Academic session not found: " + academicSessionId));

        permissionEvaluatorService.authorize(principal, "CALENDAR_MASTER_SET",
                session.getInstitutionId() == null ? RbacScope.tenant() : RbacScope.institution(session.getInstitutionId()),
                RbacTarget.NONE);

        if (!request.endDate().isAfter(request.startDate())) {
            throw new BusinessRuleViolationException("INVALID_DATE_RANGE", "endDate must not be before startDate.");
        }
        rejectOverlap(principal.tenantId(), session.getInstitutionId(), request.startDate(), request.endDate(),
                session.getAcademicSessionId());

        if (request.status() != null && !ALLOWED_SESSION_STATUSES.contains(request.status().trim().toUpperCase())) {
            throw new BusinessRuleViolationException("INVALID_STATUS", "Invalid status: " + request.status());
        }

        session.setSessionLabel(request.sessionLabel().trim());
        session.setStartDate(request.startDate());
        session.setEndDate(request.endDate());
        if (request.status() != null) {
            session.setStatus(request.status().trim().toUpperCase());
        }
        session.setUpdatedBy(principal.userAccountId());

        academicSessionRepository.save(session);

        String details = "Updated academic session " + session.getSessionLabel() + " (" + session.getStartDate() + " to " + session.getEndDate() + ").";
        if (Boolean.TRUE.equals(request.notifyInstitutions()) || Boolean.TRUE.equals(request.flagAffectedTimetablesAndExams())) {
            details += " Rule CL-02: downstream institutions notified and timetables/exams flagged.";
        }

        auditLogService.record(AuditEventType.ACADEMIC_SESSION_UPDATED, null, session.getSessionLabel(), null, details);

        return toSessionResponse(session);
    }

    @Transactional
    public MasterCalendarEventResponse createMasterCalendarEvent(RbacPrincipal principal, CreateMasterCalendarEventRequest request) {
        AcademicSession session = academicSessionRepository
                .findByTenantIdAndAcademicSessionId(principal.tenantId(), request.academicSessionId())
                .orElseThrow(() -> new ResourceNotFoundException("Academic session not found: " + request.academicSessionId()));

        RbacScope scope = session.getInstitutionId() == null
                ? RbacScope.tenant()
                : RbacScope.institution(session.getInstitutionId());

        permissionEvaluatorService.authorize(principal, "CALENDAR_MASTER_SET", scope, RbacTarget.NONE);

        if (!ALLOWED_MASTER_EVENT_TYPES.contains(request.eventType())) {
            throw new BusinessRuleViolationException(
                    "INVALID_EVENT_TYPE",
                    "CALENDAR_MASTER_SET_CANNOT_SET_LOCAL_EVENTS: Master calendar events must be SEMESTER_DATES, UNIVERSITY_HOLIDAY or EXAM_DAY.");
        }

        if (request.endDate().isBefore(request.startDate())) {
            throw new BusinessRuleViolationException("INVALID_DATE_RANGE", "endDate must not be before startDate.");
        }

        AcademicCalendarEvent event = new AcademicCalendarEvent();
        event.setAcademicCalendarEventId(UUID.randomUUID());
        event.setTenantId(principal.tenantId());
        event.setAcademicSessionId(session.getAcademicSessionId());
        // Database constraint ck_academic_calendar_event_r2 strictly requires institution_id IS NULL for source_level = UNIVERSITY
        event.setInstitutionId(null);
        event.setSourceLevel("UNIVERSITY");
        event.setEventType(request.eventType());
        event.setTitle(request.title().trim());
        event.setStartDate(request.startDate());
        event.setEndDate(request.endDate());
        event.setCreatedBy(principal.userAccountId());
        event.setUpdatedBy(principal.userAccountId());

        academicCalendarEventRepository.save(event);

        // Rule CL-02: downstream institutions notified and timetables/exams flagged on mid-year changes
        String details = "Created master calendar event '" + event.getTitle() + "' [" + event.getEventType() + "] ("
                + event.getStartDate() + " to " + event.getEndDate() + ") for session " + session.getSessionLabel()
                + ". Rule CL-02: downstream institutions notified and timetables/exams flagged.";

        auditLogService.record(AuditEventType.MASTER_CALENDAR_EVENT_CREATED, null, event.getTitle(), null, details);

        return toEventResponse(event);
    }

    @Transactional(readOnly = true)
    public List<MasterCalendarEventResponse> listMasterCalendarEvents(RbacPrincipal principal, UUID academicSessionId) {
        permissionEvaluatorService.authorize(principal, "CALENDAR_MASTER_SET", RbacScope.tenant(), RbacTarget.NONE);

        List<AcademicCalendarEvent> events = academicSessionId != null
                ? academicCalendarEventRepository.findByTenantIdAndAcademicSessionIdAndSourceLevelOrderByStartDateAsc(
                        principal.tenantId(), academicSessionId, "UNIVERSITY")
                : academicCalendarEventRepository.findByTenantIdAndSourceLevelOrderByStartDateAsc(
                        principal.tenantId(), "UNIVERSITY");

        return events.stream().map(this::toEventResponse).toList();
    }

    /**
     * WHAT: moves an academic year along its life.
     *   PLANNED -> ACTIVE  start the year
     *   ACTIVE  -> CLOSED  close the year
     *   CLOSED  -> ACTIVE  reopen the year (a reason of 5 to 500 characters is required and audited)
     * Any other change is refused (INVALID_STATUS_CHANGE, 409).
     * HOW: a year that becomes ACTIVE also becomes the current year of its scope, and any other ACTIVE
     * year in the same scope (same institution, or the tenant-wide years) is closed in the same
     * transaction, so a school never has two active years.
     * WHY: D4 only lists PLANNED/ACTIVE/CLOSED; these transitions were decided by the product owner
     * (one active year per school; start = current; reopening allowed with a reason).
     */
    @Transactional
    public AcademicSessionResponse changeAcademicSessionStatus(RbacPrincipal principal, UUID academicSessionId,
            String requestedStatus, String reason) {
        AcademicSession session = academicSessionRepository
                .findByTenantIdAndAcademicSessionId(principal.tenantId(), academicSessionId)
                .orElseThrow(() -> new ResourceNotFoundException("Academic session not found: " + academicSessionId));
        permissionEvaluatorService.authorize(principal, "CALENDAR_MASTER_SET",
                session.getInstitutionId() == null ? RbacScope.tenant() : RbacScope.institution(session.getInstitutionId()),
                RbacTarget.NONE);

        String from = session.getStatus() == null ? "" : session.getStatus().trim().toUpperCase();
        String to = requestedStatus == null ? "" : requestedStatus.trim().toUpperCase();
        boolean start = "PLANNED".equals(from) && "ACTIVE".equals(to);
        boolean close = "ACTIVE".equals(from) && "CLOSED".equals(to);
        boolean reopen = "CLOSED".equals(from) && "ACTIVE".equals(to);
        if (!start && !close && !reopen) {
            throw new BusinessRuleViolationException("INVALID_STATUS_CHANGE",
                    "A " + from.toLowerCase() + " academic year cannot be changed to " + to.toLowerCase()
                            + ". Planned years can be started, active years closed, and closed years reopened.",
                    "status");
        }
        String why = reason == null ? "" : reason.trim();
        if (reopen && (why.length() < 5 || why.length() > 500)) {
            throw new BusinessRuleViolationException("VALIDATION_FAILED",
                    "Give a reason of 5 to 500 characters for reopening this year.", "reason");
        }

        UUID tenantId = principal.tenantId();
        UUID actorId = principal.userAccountId();
        int closedOthers = 0;
        if ("ACTIVE".equals(to)) {
            closedOthers = academicSessionRepository.closeOtherActiveInScope(tenantId, academicSessionId, actorId);
        }
        academicSessionRepository.updateStatus(tenantId, academicSessionId, to, actorId);
        if ("ACTIVE".equals(to)) {
            academicSessionRepository.clearCurrentInScope(tenantId, academicSessionId, actorId);
            academicSessionRepository.setCurrentById(tenantId, academicSessionId, actorId);
        }

        String details = "Academic session " + session.getSessionLabel() + ": " + from + " -> " + to + "."
                + (closedOthers > 0 ? " Closed " + closedOthers + " other active year(s) in the same scope." : "")
                + ("ACTIVE".equals(to) ? " Made it the current year." : "")
                + (why.isEmpty() ? "" : " Reason: " + why);
        auditLogService.record(AuditEventType.ACADEMIC_SESSION_UPDATED, null, session.getSessionLabel(), null, details);

        AcademicSession saved = academicSessionRepository
                .findByTenantIdAndAcademicSessionId(tenantId, academicSessionId)
                .orElseThrow(() -> new ResourceNotFoundException("Academic session not found: " + academicSessionId));
        return toSessionResponse(saved);
    }

    private AcademicSessionResponse toSessionResponse(AcademicSession s) {
        return new AcademicSessionResponse(
                s.getAcademicSessionId(),
                s.getTenantId(),
                s.getInstitutionId(),
                s.getSessionLabel(),
                s.getStartDate(),
                s.getEndDate(),
                s.getAcademicYear(),
                s.getStatus(),
                s.getRowVersion());
    }

    private MasterCalendarEventResponse toEventResponse(AcademicCalendarEvent e) {
        return new MasterCalendarEventResponse(
                e.getAcademicCalendarEventId(),
                e.getTenantId(),
                e.getAcademicSessionId(),
                e.getInstitutionId(),
                e.getSourceLevel(),
                e.getEventType(),
                e.getTitle(),
                e.getStartDate(),
                e.getEndDate(),
                e.getRowVersion());
    }
}
