package com.edu360.api.student;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.edu360.api.approval.ApprovalRequestRepository;
import com.edu360.api.approval.ApprovalStepRepository;
import com.edu360.api.audit.AuditLogService;
import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.governance.service.NoDuesVerificationService;
import com.edu360.api.identity.UserType;
import com.edu360.api.rbac.RbacTestWorld;
import com.edu360.api.rbac.ScopeType;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

/** BUG-04: the Accountant gets the class with each student, without permission to manage classes. */
class StudentDirectoryClassLabelTest {
    private final RbacTestWorld world = new RbacTestWorld();

    @AfterEach
    void tearDown() {
        world.signOut();
    }

    @Test
    void accountantReceivesTheClassLabelThroughStudentSearchAlone() {
        assertThat(RbacTestWorld.standardRoleHolds("SCHOOL_ACCOUNTANT", "STUDENT_SEARCH")).isTrue();
        assertThat(RbacTestWorld.standardRoleHolds("SCHOOL_ACCOUNTANT", "STRUCTURE_MANAGE")).isFalse();
        NamedParameterJdbcTemplate jdbc = mock(NamedParameterJdbcTemplate.class);
        when(jdbc.queryForList(anyString(), any(MapSqlParameterSource.class)))
                .thenReturn(List.of(Map.of("fullName", "Asha Rao", "classLabel", "Grade 1 - A")));
        StudentDirectoryService service = new StudentDirectoryService(jdbc, world.evaluator, mock(ObjectMapper.class),
                mock(NoDuesVerificationService.class), mock(ApprovalRequestRepository.class),
                mock(ApprovalStepRepository.class), mock(AuditLogService.class));
        UUID school = UUID.randomUUID();
        UUID user = world.user("Accountant");
        world.assign(user, "SCHOOL_ACCOUNTANT", ScopeType.INSTITUTION, school, null);
        world.signIn(user);

        var page = service.list(world.tenantId,
                new TenantPrincipal(world.tenantId, user, UserType.STAFF, "Accountant", false),
                school, null, null, null, null, null, null, null);

        assertThat(page.items().get(0)).containsEntry("classLabel", "Grade 1 - A");
        ArgumentCaptor<String> sql = ArgumentCaptor.forClass(String.class);
        verify(jdbc).queryForList(sql.capture(), any(MapSqlParameterSource.class));
        assertThat(sql.getValue()).contains("AS \"classLabel\"").contains("AND s.institution_id");
    }
}
