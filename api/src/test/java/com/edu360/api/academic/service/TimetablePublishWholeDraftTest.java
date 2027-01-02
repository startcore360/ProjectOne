package com.edu360.api.academic.service;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.exception.BusinessRuleViolationException;
import com.edu360.api.rbac.PermissionEvaluatorService;
import com.edu360.api.rbac.ScopeType;
import com.edu360.api.rbac.UserRoleAssignment;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.ResultSetExtractor;

/**
 * A period from a made (generated) timetable can't be published on its own: the whole timetable is published
 * together, so its completeness, clash and teacher-limit checks always run.
 */
class TimetablePublishWholeDraftTest {
    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    private final PermissionEvaluatorService permissions = mock(PermissionEvaluatorService.class);
    private final TimetableService service = new TimetableService(jdbc, permissions);
    private final UUID tenant = UUID.randomUUID(), institution = UUID.randomUUID(), slot = UUID.randomUUID();

    @Test
    @SuppressWarnings("unchecked")
    void aPeriodFromAMadeTimetableIsRefusedWithAClearNextStep() {
        when(permissions.activeAssignment(any())).thenReturn(Optional.of(UserRoleAssignment.builder()
                .roleDefinitionId(UUID.randomUUID()).scopeType(ScopeType.INSTITUTION).institutionId(institution).build()));
        when(jdbc.query(anyString(), any(ResultSetExtractor.class), any(Object[].class))).thenReturn(UUID.randomUUID());
        Map<String, Object> row = new HashMap<>();
        row.put("section_id", UUID.randomUUID());
        row.put("subject_allocation_id", UUID.randomUUID());
        row.put("status", "DRAFT");
        row.put("generation_run_id", UUID.randomUUID());
        when(jdbc.queryForMap(anyString(), any(Object[].class))).thenReturn(row);

        TenantPrincipal actor = new TenantPrincipal(tenant, UUID.randomUUID(), null, "Principal", false);
        assertThatThrownBy(() -> service.publishSlot(tenant, actor, institution, slot))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("made automatically")
                .hasMessageContaining("Publish timetable");
        verify(jdbc, never()).update(anyString(), any(Object[].class));
    }
}
