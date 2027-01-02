package com.edu360.api.academic.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.edu360.api.academic.CreateSubjectAllocationRequest;
import com.edu360.api.academic.SubjectAllocationResponse;
import com.edu360.api.academic.SubjectAllocationService;
import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.exception.BusinessRuleViolationException;
import com.edu360.api.exception.ResourceNotFoundException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.jdbc.core.JdbcTemplate;

/** Giving a class's subject to another teacher keeps its periods a week and changes nothing when it is refused. */
class TimetableTeacherChangeServiceTest {
    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    private final SubjectAllocationService allocations = mock(SubjectAllocationService.class);
    private final TimetableGenerationService generation = mock(TimetableGenerationService.class);
    private final TimetableTeacherChangeService service = new TimetableTeacherChangeService(jdbc, allocations, generation);
    private final UUID tenant = UUID.randomUUID(), inst = UUID.randomUUID(), session = UUID.randomUUID();
    private final UUID oldAlloc = UUID.randomUUID(), newAlloc = UUID.randomUUID(), offering = UUID.randomUUID();
    private final UUID section = UUID.randomUUID(), oldStaff = UUID.randomUUID(), newStaff = UUID.randomUUID();
    private final TenantPrincipal actor = new TenantPrincipal(tenant, UUID.randomUUID(), null, "Principal", false);

    private void oldRow() {
        Map<String, Object> row = new HashMap<>();
        row.put("course_offering_id", offering);
        row.put("section_id", section);
        row.put("subject_group_id", null);
        row.put("staff_assignment_id", oldStaff);
        row.put("periods_per_week", 5);
        row.put("max_per_day", 2);
        row.put("needs_double_period", false);
        row.put("preferred_part_of_day", "ANY");
        row.put("required_room_kind", null);
        when(jdbc.queryForList(anyString(), any(Object[].class))).thenReturn(List.of(row));
    }

    @Test
    void endsTheOldAllocationCreatesTheNewOneAndKeepsThePeriods() {
        oldRow();
        when(allocations.allocateSubject(any(), any(), any())).thenReturn(new SubjectAllocationResponse(
                newAlloc, inst, offering, section, null, newStaff, "ACTIVE", null));

        Map<String, Object> out = service.giveToTeacher(tenant, actor, inst, session, oldAlloc, newStaff);

        var order = inOrder(allocations, generation);
        order.verify(allocations).endAllocation(tenant, actor, oldAlloc);
        ArgumentCaptor<CreateSubjectAllocationRequest> created = ArgumentCaptor.forClass(CreateSubjectAllocationRequest.class);
        order.verify(allocations).allocateSubject(any(), any(), created.capture());
        assertThat(created.getValue().staffAssignmentId()).isEqualTo(newStaff);
        assertThat(created.getValue().sectionId()).isEqualTo(section);
        ArgumentCaptor<TimetableGenerationService.RequirementInput> req =
                ArgumentCaptor.forClass(TimetableGenerationService.RequirementInput.class);
        order.verify(generation).saveRequirement(any(), any(), req.capture());
        assertThat(req.getValue().subjectAllocationId()).isEqualTo(newAlloc);
        assertThat(req.getValue().periodsPerWeek()).isEqualTo(5);
        assertThat(out).containsEntry("periodsPerWeek", 5);
    }

    @Test
    void refusesTheSameTeacherWithoutChangingAnything() {
        oldRow();
        assertThatThrownBy(() -> service.giveToTeacher(tenant, actor, inst, session, oldAlloc, oldStaff))
                .isInstanceOf(BusinessRuleViolationException.class).hasMessageContaining("different teacher");
        verify(allocations, never()).endAllocation(any(), any(), any());
    }

    @Test
    void refusesAnAllocationThatIsAlreadyGone() {
        when(jdbc.queryForList(anyString(), any(Object[].class))).thenReturn(List.of());
        assertThatThrownBy(() -> service.giveToTeacher(tenant, actor, inst, session, oldAlloc, newStaff))
                .isInstanceOf(ResourceNotFoundException.class).hasMessageContaining("Refresh the page");
    }
}
