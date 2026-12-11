package com.edu360.api.academic.service;

import com.edu360.api.academic.CreateSubjectAllocationRequest;
import com.edu360.api.academic.SubjectAllocationResponse;
import com.edu360.api.academic.SubjectAllocationService;
import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.exception.BusinessRuleViolationException;
import com.edu360.api.exception.ResourceNotFoundException;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * WHAT: gives one class's subject to another teacher straight from the timetable result screen, keeping its periods a week.
 * HOW: ends the old allocation and creates the new one through {@link SubjectAllocationService} (so its permission
 * check SUBJECT_ALLOCATE, its validations and its audit trail all apply), then copies the weekly requirement to the
 * new allocation (TIMETABLE_BUILD check in {@link TimetableGenerationService#saveRequirement}). One transaction: either
 * everything changes or nothing does.
 * WHY: an overloaded teacher was only explained, never fixable where the problem is shown. History is kept: periods
 * already published stay on the ended allocation, and the draft timetable is simply made again.
 */
@Service
public class TimetableTeacherChangeService {
    private final JdbcTemplate jdbc;
    private final SubjectAllocationService allocations;
    private final TimetableGenerationService generation;

    public TimetableTeacherChangeService(JdbcTemplate jdbc, SubjectAllocationService allocations,
            TimetableGenerationService generation) {
        this.jdbc = jdbc;
        this.allocations = allocations;
        this.generation = generation;
    }

    @Transactional
    public Map<String, Object> giveToTeacher(UUID tenantId, TenantPrincipal actor, UUID institutionId,
            UUID academicSessionId, UUID subjectAllocationId, UUID newStaffAssignmentId) {
        List<Map<String, Object>> old = jdbc.queryForList("""
            SELECT sa.course_offering_id,sa.section_id,sa.subject_group_id,sa.staff_assignment_id,
                   r.periods_per_week,r.max_per_day,COALESCE(r.needs_double_period,false) AS needs_double_period,
                   COALESCE(r.preferred_part_of_day,'ANY') AS preferred_part_of_day,r.required_room_kind
              FROM app.subject_allocation sa
              JOIN app.course_offering co ON co.tenant_id=sa.tenant_id AND co.course_offering_id=sa.course_offering_id
              LEFT JOIN app.subject_weekly_requirement r ON r.tenant_id=sa.tenant_id AND r.institution_id=sa.institution_id
               AND r.subject_allocation_id=sa.subject_allocation_id
             WHERE sa.tenant_id=? AND sa.institution_id=? AND sa.subject_allocation_id=? AND sa.status='ACTIVE'
               AND co.academic_session_id=?
            """, tenantId, institutionId, subjectAllocationId, academicSessionId);
        if (old.isEmpty()) {
            throw new ResourceNotFoundException("This subject is no longer given to that teacher. Refresh the page.");
        }
        Map<String, Object> row = old.get(0);
        if (newStaffAssignmentId.equals(row.get("staff_assignment_id"))) {
            throw new BusinessRuleViolationException("TIMETABLE_SAME_TEACHER", "Choose a different teacher.");
        }
        allocations.endAllocation(tenantId, actor, subjectAllocationId);
        SubjectAllocationResponse created = allocations.allocateSubject(tenantId, actor,
                new CreateSubjectAllocationRequest(institutionId, (UUID) row.get("course_offering_id"),
                        (UUID) row.get("section_id"), (UUID) row.get("subject_group_id"), newStaffAssignmentId));
        Number periods = (Number) row.get("periods_per_week");
        if (periods != null) {
            Number maxPerDay = (Number) row.get("max_per_day");
            generation.saveRequirement(tenantId, actor, new TimetableGenerationService.RequirementInput(
                    institutionId, academicSessionId, created.subjectAllocationId(), periods.intValue(),
                    maxPerDay == null ? null : maxPerDay.intValue(), Boolean.TRUE.equals(row.get("needs_double_period")),
                    (String) row.get("preferred_part_of_day"), (String) row.get("required_room_kind")));
        }
        return Map.of("subjectAllocationId", created.subjectAllocationId(), "periodsPerWeek", periods == null ? 0 : periods.intValue());
    }
}
