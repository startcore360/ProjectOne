package com.edu360.api.academic;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.exception.BusinessRuleViolationException;
import com.edu360.api.exception.UnauthorizedException;
import com.edu360.api.rbac.PermissionDecision;
import com.edu360.api.rbac.PermissionEvaluatorService;
import com.edu360.api.rbac.RbacScope;
import java.math.BigDecimal;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

/** The exam pattern rules that need no database, the NB-14 scope and the guard on university exams. */
class ExamSetupRulesTest {
    private final UUID tenant = UUID.randomUUID(), institution = UUID.randomUUID();
    private final TenantPrincipal actor = new TenantPrincipal(tenant, UUID.randomUUID(), null, "Staff", false);
    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    private final PermissionEvaluatorService permissions = mock(PermissionEvaluatorService.class);
    private final ExaminationService exams = new ExaminationService(jdbc, permissions);

    @Test
    void theInternalShareMayBeExactlyOnEitherLimit() {
        ExamRuleService.ActiveRule rule = rule("20", "40");
        for (String ok : List.of("20", "33.33", "40")) {
            assertThatCode(() -> ExamRuleService.requireInside(rule, number(ok), number("100"), "components")).doesNotThrowAnyException();
        }
        for (String wrong : List.of("19.99", "40.01", "0", "100")) {
            assertThatThrownBy(() -> ExamRuleService.requireInside(rule, number(wrong), number("100"), "components"))
                    .isInstanceOf(BusinessRuleViolationException.class).hasMessageContaining("from 20% to 40%");
        }
        // One third of the total, never rounded before it is compared.
        assertThatThrownBy(() -> ExamRuleService.requireInside(rule(null, "33.33"), number("25"), number("75"), "components"))
                .hasMessageContaining("at most 33.33%");
        assertThatCode(() -> ExamRuleService.requireInside(rule(null, null), number("0"), number("75"), "components")).doesNotThrowAnyException();
    }

    @Test
    void everyPartOfAPatternIsComplete() {
        assertThat(ExamPatternService.check(List.of(part(" Theory ", false, "70", "0")))).singleElement()
                .extracting(ExamPatternService.Part::name).isEqualTo("Theory");
        for (ExamPatternService.ComponentRequest wrong : Arrays.asList(null, part(" ", true, "10", "1"), part("Theory", null, "10", "1"),
                part("Theory", true, "0", "0"), part("Theory", true, "10", "11"), part("Theory", true, "10.555", "1"),
                part("Theory", true, "10", null), part("Theory", true, null, "1"))) {
            assertThatThrownBy(() -> ExamPatternService.check(Arrays.asList(wrong))).as(String.valueOf(wrong)).isInstanceOf(BusinessRuleViolationException.class);
        }
        assertThatThrownBy(() -> ExamPatternService.check(List.of())).isInstanceOf(BusinessRuleViolationException.class);
    }

    @Test
    void aTenantWideRoleIsCheckedForTheWholeUniversityAndAnInstitutionRoleAtTheInstitution() {
        when(permissions.can(any(), anyString(), any(), any())).thenReturn(PermissionDecision.deny("X", "no"));
        when(permissions.can(any(), eq("EXAM_VIEW"), eq(RbacScope.tenant()), any())).thenReturn(PermissionDecision.allow());
        assertThatThrownBy(() -> exams.cycles(tenant, actor, institution)).isInstanceOf(UnauthorizedException.class);
        when(permissions.targetScope(any(), eq(institution), any())).thenReturn(RbacScope.tenant());
        assertThatCode(() -> exams.cycles(tenant, actor, institution)).doesNotThrowAnyException();
    }

    @Test
    void theCollegeCannotDeleteAUniversityExam() {
        Map<String, Object> cycle = new HashMap<>(Map.of("institution_id", institution, "status", "DRAFT", "row_version", 1, "schedule_owner", "CONTROLLER"));
        when(jdbc.queryForList(contains("FROM app.exam_cycle"), any(Object[].class))).thenReturn(List.of(cycle));
        when(permissions.can(any(), eq("EXAM_SCHEDULE_UNIVERSITY"), any(), any())).thenReturn(PermissionDecision.deny("X", "no"));
        assertThatThrownBy(() -> exams.deleteCycle(tenant, actor, UUID.randomUUID(), null))
                .isInstanceOf(UnauthorizedException.class).hasMessageContaining("Only the Controller of Examinations");
        verify(jdbc, never()).update(anyString(), any(Object[].class));
    }

    private static ExamRuleService.ActiveRule rule(String min, String max) {
        return new ExamRuleService.ActiveRule(UUID.randomUUID(), "Rule", number(min), number(max), UUID.randomUUID());
    }

    private static ExamPatternService.ComponentRequest part(String name, Boolean internal, String max, String pass) {
        return new ExamPatternService.ComponentRequest(name, internal, number(max), number(pass));
    }

    private static BigDecimal number(String value) { return value == null ? null : new BigDecimal(value); }
}
