package com.edu360.api.academic;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.when;
import org.springframework.jdbc.core.ResultSetExtractor;
import static org.mockito.Mockito.verify;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.exception.BusinessRuleViolationException;
import com.edu360.api.rbac.PermissionEvaluatorService;

class ExaminationServiceC14Test {
    @Test
    void withheldHallTicketOverrideRequiresAnAuditReasonBeforeLookup() {
        JdbcTemplate jdbc=mock(JdbcTemplate.class);
        ExaminationService service=new ExaminationService(jdbc,mock(PermissionEvaluatorService.class));
        UUID tenant=UUID.randomUUID(),user=UUID.randomUUID();

        assertThatThrownBy(()->service.overrideHallTicket(tenant,
                new TenantPrincipal(tenant,user,null,"Examination officer",false),UUID.randomUUID()," "))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("Enter a reason");

        verify(jdbc,never()).queryForMap(anyString(),any(Object[].class));
    }

    private JdbcTemplate invigilatorJdbc(UUID institution, List<Map<String, Object>> staffRows) {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        when(jdbc.query(anyString(), any(ResultSetExtractor.class), any(Object[].class))).thenReturn(institution);
        when(jdbc.queryForList(anyString(), any(Object[].class))).thenReturn(staffRows);
        when(jdbc.queryForObject(anyString(), eq(Integer.class), any(Object[].class))).thenReturn(0);
        return jdbc;
    }

    @Test
    void invigilatorIsSavedAgainstTheSignInAccountWhenTheTeacherListSendsAStaffProfileId() {
        UUID tenant = UUID.randomUUID(), user = UUID.randomUUID(), account = UUID.randomUUID();
        JdbcTemplate jdbc = invigilatorJdbc(UUID.randomUUID(), List.of(Map.of("user_account_id", account, "full_name", "Ananya Rao")));
        ExaminationService service = new ExaminationService(jdbc, mock(PermissionEvaluatorService.class));

        service.assignInvigilator(tenant, new TenantPrincipal(tenant, user, null, "School Admin", false),
                UUID.randomUUID(), UUID.randomUUID());

        verify(jdbc).update(anyString(), eq(tenant), any(UUID.class), any(UUID.class), eq(account), eq(user));
    }

    @Test
    void invigilatorWithoutASignInAccountGetsAClearMessageNotRecordNotFound() {
        UUID tenant = UUID.randomUUID(), user = UUID.randomUUID();
        java.util.HashMap<String, Object> row = new java.util.HashMap<>();
        row.put("user_account_id", null);
        row.put("full_name", "Ananya Rao");
        JdbcTemplate jdbc = invigilatorJdbc(UUID.randomUUID(), List.of(row));
        ExaminationService service = new ExaminationService(jdbc, mock(PermissionEvaluatorService.class));

        assertThatThrownBy(() -> service.assignInvigilator(tenant, new TenantPrincipal(tenant, user, null, "School Admin", false),
                UUID.randomUUID(), UUID.randomUUID()))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("no sign-in account");
    }

    @Test
    void invigilatorFromAnotherSchoolIsRefused() {
        UUID tenant = UUID.randomUUID(), user = UUID.randomUUID();
        JdbcTemplate jdbc = invigilatorJdbc(UUID.randomUUID(), List.of());
        ExaminationService service = new ExaminationService(jdbc, mock(PermissionEvaluatorService.class));

        assertThatThrownBy(() -> service.assignInvigilator(tenant, new TenantPrincipal(tenant, user, null, "School Admin", false),
                UUID.randomUUID(), UUID.randomUUID()))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("works at this school");
    }
}
