package com.edu360.api.academic;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.edu360.api.approval.ApprovalRequestRepository;
import com.edu360.api.approval.ApprovalStep;
import com.edu360.api.approval.ApprovalStepRepository;
import com.edu360.api.approval.StandaloneCollegeApprovals;
import com.edu360.api.approval.StandaloneSchoolApprovalChain.Kind;
import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.exception.UnauthorizedException;
import com.edu360.api.rbac.PermissionEvaluatorService;
import com.edu360.api.rbac.RbacTestWorld;
import com.edu360.api.rbac.ScopeType;
import com.edu360.api.tenant.TenantContext;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.jdbc.core.JdbcTemplate;

/** NB-14: a tenant-wide Controller of Examinations is accepted. And who is asked to approve a withdrawal. */
class ResultPublicationScopeTest {
    private final RbacTestWorld w = new RbacTestWorld();
    private final UUID college = UUID.randomUUID();
    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    private final ApprovalStepRepository steps = mock(ApprovalStepRepository.class);

    @AfterEach
    void clear() { TenantContext.clear(); }

    private ResultPublicationService service(PermissionEvaluatorService permissions) {
        return new ResultPublicationService(jdbc, permissions, mock(ApprovalRequestRepository.class), steps);
    }

    private TenantPrincipal signedIn(String role, ScopeType scope, UUID institution) {
        UUID user = w.user(role);
        w.assign(user, role, scope, institution, null);
        TenantContext.clear();
        w.signIn(user);
        return new TenantPrincipal(w.tenantId, user, null, role, false);
    }

    @Test
    void aTenantWideControllerReadsResultsAndAnInstitutionRoleStaysInItsOwn() {
        when(jdbc.queryForList(anyString(), any(Object[].class))).thenReturn(List.of(Map.of("status", "PUBLISHED")));
        ResultPublicationService service = service(w.evaluator);
        TenantPrincipal controller = signedIn("CONTROLLER_OF_EXAMINATIONS", ScopeType.TENANT, null);
        assertThat(service.publications(w.tenantId, controller, college)).hasSize(1);
        assertThat(service.exams(w.tenantId, controller, college)).hasSize(1);
        TenantPrincipal admin = signedIn("COLLEGE_ADMIN", ScopeType.INSTITUTION, college);
        assertThat(service.publications(w.tenantId, admin, college)).hasSize(1);
        assertThatThrownBy(() -> service.publications(w.tenantId, admin, UUID.randomUUID())).isInstanceOf(UnauthorizedException.class);
        TenantPrincipal clerk = signedIn("LIBRARIAN", ScopeType.INSTITUTION, college);
        assertThatThrownBy(() -> service.publications(w.tenantId, clerk, college)).isInstanceOf(UnauthorizedException.class);
    }

    private ResultPublicationService withdrawing() { return withdrawing("COLLEGE_ADMIN", false, "COLLEGE_ADMIN"); }

    private ResultPublicationService withdrawing(String publisher, boolean external, String role) {
        UUID publication = UUID.randomUUID();
        when(jdbc.queryForMap(anyString(), any(Object[].class))).thenReturn(Map.of("result_publication_id", publication,
                "institution_id", college, "status", "PUBLISHED"));
        when(jdbc.queryForMap(contains("external_university_mode"), any(Object[].class))).thenReturn(Map.of("institution_type", "COLLEGE",
                "result_publisher", publisher, "external_university_mode", external));
        TenantContext.set(w.tenantId, com.edu360.api.tenant.IsolationMode.SHARED, null, "LIST", Set.of(college), role, ScopeType.INSTITUTION);
        return service(mock(PermissionEvaluatorService.class));
    }

    @Test
    void aWithdrawalWaitsForTheCollegePrincipal() {
        withdrawing().withdraw(w.tenantId, new TenantPrincipal(w.tenantId, UUID.randomUUID(), null, "Admin", false), UUID.randomUUID(), "Wrong total");
        ArgumentCaptor<ApprovalStep> step = ArgumentCaptor.forClass(ApprovalStep.class);
        verify(steps).save(step.capture());
        assertThat(step.getValue().getApproverRoleCode()).isEqualTo("PRINCIPAL_COLLEGE");
    }

    @Test
    void aStandaloneCollegeUsesItsOwnRecordsLadder() {
        StandaloneCollegeApprovals ladder = mock(StandaloneCollegeApprovals.class);
        when(ladder.stepRoles(w.tenantId, college, Kind.RECORDS, "COLLEGE_ADMIN")).thenReturn(List.of("PRINCIPAL_COLLEGE"));
        ResultPublicationService service = withdrawing();
        service.setStandaloneCollegeApprovals(ladder);
        service.withdraw(w.tenantId, new TenantPrincipal(w.tenantId, UUID.randomUUID(), null, "Admin", false), UUID.randomUUID(), "Wrong total");
        verify(ladder).insertSteps(eq(w.tenantId), any(), eq(List.of("PRINCIPAL_COLLEGE")), any(), any());
        verifyNoInteractions(steps);
    }

    /** NB-16: the choice made for the college decides, and an external university always means the College Admin. */
    @Test
    void theChosenPublisherWithdrawsAndTheOtherIsToldWho() {
        TenantPrincipal person = new TenantPrincipal(w.tenantId, UUID.randomUUID(), null, "Person", false);
        for (Object[] row : List.of(
                new Object[] {"CONTROLLER", false, "COLLEGE_ADMIN", "The Controller of Examinations"},
                new Object[] {"COLLEGE_ADMIN", false, "CONTROLLER_OF_EXAMINATIONS", "The College Admin"},
                new Object[] {"CONTROLLER", true, "CONTROLLER_OF_EXAMINATIONS", "The College Admin"})) {
            ResultPublicationService service = withdrawing((String) row[0], (boolean) row[1], (String) row[2]);
            assertThatThrownBy(() -> service.withdraw(w.tenantId, person, UUID.randomUUID(), "Wrong total"))
                    .isInstanceOfSatisfying(com.edu360.api.exception.BusinessRuleViolationException.class,
                            e -> assertThat(e.getErrorCode()).isEqualTo("WRONG_WITHDRAWER_FOR_MODE"))
                    .hasMessageContaining((String) row[3]);
        }
        verifyNoInteractions(steps);
    }
}
