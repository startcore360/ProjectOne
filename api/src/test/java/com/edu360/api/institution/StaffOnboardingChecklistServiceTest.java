package com.edu360.api.institution;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Field;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.springframework.jdbc.core.JdbcTemplate;
import com.edu360.api.rbac.PermissionEvaluatorService;
import com.edu360.api.rbac.RbacPrincipal;

import org.junit.jupiter.api.Test;

class StaffOnboardingChecklistServiceTest {
    @Test void createsPendingQualificationDocumentsRowForEachStaffProfile() {
        JdbcTemplate jdbc=mock(JdbcTemplate.class);
        when(jdbc.queryForList(anyString(),any(Object[].class))).thenReturn(List.of(Map.of()));
        var service=new StaffOnboardingChecklistService(jdbc,mock(PermissionEvaluatorService.class));
        service.checklist(new RbacPrincipal(UUID.randomUUID(),UUID.randomUUID()),UUID.randomUUID(),UUID.randomUUID());
        verify(jdbc).update(contains("'QUALIFICATIONS','Qualification documents','STAFF',NULL,'PENDING'"),any(Object[].class));
    }

    @Test void qualificationDocumentsAreSeededAsPendingChecklistItem() throws Exception {
        Field defaults=StaffOnboardingChecklistService.class.getDeclaredField("DEFAULTS");
        defaults.setAccessible(true);
        @SuppressWarnings("unchecked")
        List<StaffOnboardingChecklistService.TemplateItem> items=
                (List<StaffOnboardingChecklistService.TemplateItem>)defaults.get(null);
        var qualification=items.stream().filter(item->"QUALIFICATIONS".equals(item.itemCode())).findFirst().orElseThrow();
        assertThat(qualification.label()).isEqualTo("Qualification documents");
        assertThat(qualification.owner()).isEqualTo("STAFF");
        assertThat(qualification.enabled()).isTrue();
    }
}
