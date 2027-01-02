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

    /** TPA-27: a teacher sets work only for a subject given to them; the list and the save use the same rule. */
    @Test
    void aTeacherSetsWorkOnlyForSubjectsTheyTeach() {
        JdbcTemplate jdbc=mock(JdbcTemplate.class);
        AssignmentService service=new AssignmentService(jdbc,mock(FileService.class),
                mock(PermissionEvaluatorService.class),new ObjectMapper());
        var teachers=mock(com.edu360.api.student.TeacherSectionAccess.class);
        service.setTeacherSectionAccess(teachers);
        UUID tenant=UUID.randomUUID(),institution=UUID.randomUUID(),section=UUID.randomUUID(),offering=UUID.randomUUID();
        TenantPrincipal teacher=new TenantPrincipal(tenant,UUID.randomUUID(),null,"Teacher",false);
        java.util.List<Map<String,Object>> own=java.util.List.of(Map.of("sectionId",section,"courseOfferingId",offering));
        when(jdbc.queryForList(anyString(),any(Object[].class))).thenReturn(own);

        org.assertj.core.api.Assertions.assertThat(service.choices(tenant,teacher,institution))
                .containsEntry("ownOnly",false).containsEntry("items",java.util.List.of());
        when(teachers.isRestricted()).thenReturn(true);
        org.assertj.core.api.Assertions.assertThat(service.choices(tenant,teacher,institution))
                .containsEntry("ownOnly",true).containsEntry("items",own);

        when(jdbc.queryForObject(anyString(),org.mockito.ArgumentMatchers.eq(Boolean.class),any(Object[].class))).thenReturn(false);
        assertThatThrownBy(()->service.create(tenant,teacher,new CreateAssignmentRequest(institution,section,offering,"Work",null,
                java.math.BigDecimal.TEN,java.time.Instant.now(),false,null,null)))
                .isInstanceOf(BusinessRuleViolationException.class).hasMessageContaining("a subject you teach");
        verify(jdbc,never()).update(anyString(),any(Object[].class));
    }
}
