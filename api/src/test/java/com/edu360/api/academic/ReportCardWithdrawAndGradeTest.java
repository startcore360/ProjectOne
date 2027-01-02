package com.edu360.api.academic;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.exception.BusinessRuleViolationException;
import com.edu360.api.rbac.PermissionEvaluatorService;
import com.edu360.api.rbac.ScopeType;
import com.edu360.api.tenant.IsolationMode;
import com.edu360.api.tenant.TenantContext;

/** FN-10 (QA RT-22, decision 23 Dec 2026): grades from tenant-wide schemes, and withdrawing a published report card. */
class ReportCardWithdrawAndGradeTest {
    private final UUID tenant = UUID.randomUUID(), user = UUID.randomUUID(), institution = UUID.randomUUID(), card = UUID.randomUUID();
    private final TenantPrincipal principal = new TenantPrincipal(tenant, user, null, "Principal", false);
    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    private final PermissionEvaluatorService permissions = mock(PermissionEvaluatorService.class);

    @AfterEach
    void clear() { TenantContext.clear(); }

    private void role(String code) {
        TenantContext.set(tenant, IsolationMode.SHARED, null, "ALL", java.util.Set.of(institution), code, ScopeType.INSTITUTION);
    }

    private void cardRow(String status, String type) {
        when(jdbc.queryForMap(contains("FROM app.report_card rc"), any(Object[].class))).thenReturn(Map.of(
                "institution_id", institution, "status", status, "student_profile_id", UUID.randomUUID(), "institution_type", type));
    }

    @Test
    void gradeLookupAcceptsATenantWideSchemeButPrefersTheInstitutionsOwn() {
        when(jdbc.queryForList(anyString(), eq(String.class), any(Object[].class))).thenReturn(List.of("B1"));
        assertThat(new GradeLookup(jdbc).gradeFor(tenant, institution, new BigDecimal("71.00"))).isEqualTo("B1");
        verify(jdbc).queryForList(argThat((String sql) -> sql.contains("gsv.institution_id IS NULL")
                        && sql.contains("ORDER BY (gsv.institution_id IS NULL)") && sql.contains("gsv.status='ACTIVE'")),
                eq(String.class), eq(tenant), eq(institution), eq(new BigDecimal("71.00")));
    }

    @Test
    void noPercentageMeansNoGradeAndNoQuery() {
        assertThat(new GradeLookup(jdbc).gradeFor(tenant, institution, null)).isNull();
        verifyNoInteractions(jdbc);
    }

    @Test
    void eachSubjectLineGetsTheGradeOfItsOwnPercentage() {
        when(jdbc.queryForList(anyString(), eq(String.class), any(Object[].class))).thenReturn(List.of("A1"));
        Map<String, Object> english = new LinkedHashMap<>(Map.of("marks_obtained", new BigDecimal("42"), "max_marks", new BigDecimal("50"), "is_absent", false));
        Map<String, Object> absent = new LinkedHashMap<>(Map.of("max_marks", new BigDecimal("50"), "is_absent", true));
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("lines", new ArrayList<>(List.of(english, absent)));

        new PublishedResultsReader(jdbc).withLineGrades(row, tenant, institution);

        assertThat(english).containsEntry("grade_label", "A1");
        assertThat(absent.get("grade_label")).isNull();
        verify(jdbc).queryForList(anyString(), eq(String.class), eq(tenant), eq(institution), eq(new BigDecimal("84.00")));
    }

    @Test
    void principalWithdrawsAPublishedCardWithAReason() {
        role("SCHOOL_PRINCIPAL");
        cardRow("PUBLISHED", "SCHOOL");

        Map<String, Object> result = new ReportCardService(jdbc, permissions).withdraw(tenant, principal, card, "  Grade was missing  ");

        assertThat(result).containsEntry("status", "DRAFT");
        verify(permissions).authorize(any(), eq("RESULT_WITHDRAW"), any(), any());
        verify(jdbc).update(argThat((String sql) -> sql.contains("SET status='DRAFT', withdrawn_at=now()")),
                eq(user), eq("Grade was missing"), eq(user), eq(tenant), eq(card));
    }

    @Test
    void onlyTheSchoolPrincipalMayWithdraw() {
        role("SCHOOL_ADMIN");
        cardRow("PUBLISHED", "SCHOOL");
        assertThatThrownBy(() -> new ReportCardService(jdbc, permissions).withdraw(tenant, principal, card, "Wrong"))
                .isInstanceOf(BusinessRuleViolationException.class).hasMessageContaining("Only the School Principal");
        verify(jdbc, never()).update(anyString(), any(Object[].class));
    }

    @Test
    void aDraftCannotBeWithdrawnAndAReasonIsRequired() {
        role("SCHOOL_PRINCIPAL");
        cardRow("DRAFT", "SCHOOL");
        assertThatThrownBy(() -> new ReportCardService(jdbc, permissions).withdraw(tenant, principal, card, "Wrong"))
                .isInstanceOf(BusinessRuleViolationException.class).hasMessageContaining("Only a published report card");
        assertThatThrownBy(() -> new ReportCardService(jdbc, permissions).withdraw(tenant, principal, card, " "))
                .isInstanceOf(BusinessRuleViolationException.class).hasMessageContaining("reason");
    }

    @Test
    void collegesAreNotCoveredYet() {
        role("PRINCIPAL_COLLEGE");
        cardRow("PUBLISHED", "COLLEGE");
        assertThatThrownBy(() -> new ReportCardService(jdbc, permissions).withdraw(tenant, principal, card, "Wrong"))
                .isInstanceOf(BusinessRuleViolationException.class).hasMessageContaining("schools only");
    }
}
