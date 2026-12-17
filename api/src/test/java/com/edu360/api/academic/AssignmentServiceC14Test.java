package com.edu360.api.academic;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.exception.BusinessRuleViolationException;
import com.edu360.api.files.FileService;
import com.edu360.api.rbac.PermissionEvaluatorService;
import com.fasterxml.jackson.databind.ObjectMapper;

class AssignmentServiceC14Test {
    @Test
    void homeworkComplianceRejectsAnInvertedWeekRangeBeforeQuerying() {
        JdbcTemplate jdbc=mock(JdbcTemplate.class);
        AssignmentService service=new AssignmentService(jdbc,mock(FileService.class),
                mock(PermissionEvaluatorService.class),new ObjectMapper());
        UUID tenant=UUID.randomUUID(),user=UUID.randomUUID(),institution=UUID.randomUUID();

        assertThatThrownBy(()->service.homeworkCompliance(tenant,
                new TenantPrincipal(tenant,user,null,"Principal",false),institution,
                LocalDate.of(2026,12,7),LocalDate.of(2026,11,30)))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("on or after");

        verify(jdbc,never()).queryForList(anyString(),any(Object[].class));
    }

    @Test
    void onlyTheAssignedTeacherCanReadSubmissionReviewRows() {
        JdbcTemplate jdbc=mock(JdbcTemplate.class);
        AssignmentService service=new AssignmentService(jdbc,mock(FileService.class),
                mock(PermissionEvaluatorService.class),new ObjectMapper());
        UUID tenant=UUID.randomUUID(),institution=UUID.randomUUID(),assignment=UUID.randomUUID();
        UUID assignedTeacher=UUID.randomUUID(),otherTeacher=UUID.randomUUID();
        when(jdbc.queryForMap(anyString(),any(Object[].class))).thenReturn(
                Map.of("institution_id",institution,"teacher_user_id",assignedTeacher));

        assertThatThrownBy(()->service.submissions(tenant,
                new TenantPrincipal(tenant,otherTeacher,null,"Teacher",false),assignment))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("assigned teacher");

        verify(jdbc,never()).queryForList(anyString(),any(Object[].class));
    }
}
