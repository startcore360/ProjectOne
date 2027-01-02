package com.edu360.api.approval;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;

import com.edu360.api.approval.dto.BulkApprovalRequest;
import com.edu360.api.approval.dto.CreateDelegationRequest;
import com.edu360.api.exception.BusinessRuleViolationException;
import com.edu360.api.exception.ResourceNotFoundException;
import com.edu360.api.exception.UnauthorizedException;
import com.edu360.api.identity.UserType;
import com.edu360.api.rbac.ScopeType;
import com.edu360.api.tenant.TenantContext;

/** The delegation and bulk controller over the real services and evaluator (R3). */
class ApprovalDelegationControllerTest {

    private ApprovalTestWorld t;
    private ApprovalDelegationController controller;
    private UUID inst;
    private UUID principal;
    private UUID vp;

    @BeforeEach
    void setUp() {
        t = new ApprovalTestWorld();
        controller = new ApprovalDelegationController(t.delegation);
        inst = t.institution("COLLEGE", "ACTIVE");
        principal = t.staff("Principal", "PRINCIPAL_COLLEGE", ScopeType.INSTITUTION, inst);
        vp = t.staff("Vice Principal", "VICE_PRINCIPAL_COLLEGE", ScopeType.INSTITUTION, inst);
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    private CreateDelegationRequest request(UUID delegate, Instant from, Instant to) {
        return new CreateDelegationRequest(delegate, "LEAVE", "GUARDIAN_CHANGE_APPROVE", from, to);
    }

    @Test
    @DisplayName("ALLOW: the delegator creates a delegation (201), lists it and cancels it")
    void allow_createListCancel() {
        // FN-55 (b): the Principal's own Vice Principal is eligible without a shared approval right.
        Authentication auth = t.auth(t.as(principal));
        var created = controller.createDelegation(t.tenantId,
                request(vp, Instant.now().minusSeconds(60), Instant.now().plus(1, ChronoUnit.DAYS)), auth);
        assertThat(created.getStatusCode()).isEqualTo(HttpStatus.CREATED);

        assertThat(controller.listDelegations(t.tenantId, auth).getBody()).hasSize(1);

        var cancelled = controller.cancelDelegation(t.tenantId, created.getBody().delegationId(), auth);
        assertThat(cancelled.getBody().status()).isEqualTo("CANCELLED");
        assertThat(t.delegations.get(0).getCancelledBy()).isEqualTo(principal);
    }

    @Test
    @DisplayName("GUARD: self-delegation is prohibited")
    void guard_selfDelegation() {
        Authentication auth = t.auth(t.as(principal));
        assertThatThrownBy(() -> controller.createDelegation(t.tenantId,
                request(principal, Instant.now(), Instant.now().plus(1, ChronoUnit.DAYS)), auth))
                .isInstanceOf(BusinessRuleViolationException.class).hasMessageContaining("themselves");
    }

    @Test
    @DisplayName("GUARD: the end must be after the start")
    void guard_invalidDateOrder() {
        Authentication auth = t.auth(t.as(principal));
        assertThatThrownBy(() -> controller.createDelegation(t.tenantId,
                request(vp, Instant.now().plus(1, ChronoUnit.DAYS), Instant.now()), auth))
                .isInstanceOf(BusinessRuleViolationException.class).hasMessageContaining("strictly after");
    }

    @Test
    @DisplayName("SCOPE: a tenant mismatch is rejected")
    void scope_tenantMismatch() {
        Authentication auth = t.auth(t.as(principal));
        assertThatThrownBy(() -> controller.listDelegations(UUID.randomUUID(), auth)).isInstanceOf(UnauthorizedException.class);
    }

    @Test
    @DisplayName("BS16: a delegator who lacks the delegated action is refused (422); an unknown delegate is 404")
    void bs16_actionAndDelegate() {
        Authentication auth = t.auth(t.as(principal));
        assertThatThrownBy(() -> controller.createDelegation(t.tenantId, new CreateDelegationRequest(vp, "LEAVE",
                "MARKS_APPROVE_HOD", Instant.now().minusSeconds(60), Instant.now().plus(1, ChronoUnit.DAYS)), auth))
                .isInstanceOf(BusinessRuleViolationException.class).hasMessageContaining("does not hold permission");
        assertThatThrownBy(() -> controller.createDelegation(t.tenantId,
                request(UUID.randomUUID(), Instant.now().minusSeconds(60), Instant.now().plus(1, ChronoUnit.DAYS)), auth))
                .isInstanceOf(ResourceNotFoundException.class);
        assertThat(t.delegations).isEmpty();
    }

    // ------------------------------------------------------------------ FN-55: who may take approvals

    private CreateDelegationRequest allApprovals(UUID delegate) {
        return new CreateDelegationRequest(delegate, "LEAVE", null,
                Instant.now().minusSeconds(60), Instant.now().plus(1, ChronoUnit.DAYS));
    }

    @Test
    @DisplayName("FN-55: a student or a parent is never a delegate (DELEGATE_NOT_STAFF), nothing saved")
    void fn55_notStaff() {
        UUID student = t.staff("Student", "VICE_PRINCIPAL_COLLEGE", ScopeType.INSTITUTION, inst);
        t.w.accounts.get(student).setUserType(UserType.STUDENT);
        UUID parent = t.staff("Parent", "VICE_PRINCIPAL_COLLEGE", ScopeType.INSTITUTION, inst);
        t.w.accounts.get(parent).setUserType(UserType.GUARDIAN);
        Authentication auth = t.auth(t.as(principal));

        assertThatThrownBy(() -> controller.createDelegation(t.tenantId, allApprovals(student), auth))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasFieldOrPropertyWithValue("errorCode", "DELEGATE_NOT_STAFF");
        assertThatThrownBy(() -> controller.createDelegation(t.tenantId, allApprovals(parent), auth))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasFieldOrPropertyWithValue("errorCode", "DELEGATE_NOT_STAFF");
        assertThat(t.delegations).isEmpty();
    }

    @Test
    @DisplayName("FN-55: staff without the approval right are refused (DELEGATE_LACKS_ACTION) - one process and all")
    void fn55_lacksAction() {
        UUID accountant = t.staff("Accountant", "COLLEGE_ACCOUNTANT", ScopeType.INSTITUTION, inst);
        UUID hod = t.w.user("Head of Department");
        t.w.assign(hod, "HEAD_OF_DEPARTMENT", ScopeType.DEPARTMENT, inst, UUID.randomUUID());
        Authentication auth = t.auth(t.as(principal));

        // "All my approvals": the Accountant holds none of the Principal's approval rights.
        assertThatThrownBy(() -> controller.createDelegation(t.tenantId, allApprovals(accountant), auth))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("can already approve")
                .hasFieldOrPropertyWithValue("errorCode", "DELEGATE_LACKS_ACTION");
        // One process: the Accountant is refused for guardian-change approval too.
        assertThatThrownBy(() -> controller.createDelegation(t.tenantId, request(accountant,
                Instant.now().minusSeconds(60), Instant.now().plus(1, ChronoUnit.DAYS)), auth))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasFieldOrPropertyWithValue("errorCode", "DELEGATE_LACKS_ACTION");
        // A college HOD shares no approval right with the college Principal and is no deputy.
        assertThatThrownBy(() -> controller.createDelegation(t.tenantId, allApprovals(hod), auth))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasFieldOrPropertyWithValue("errorCode", "DELEGATE_LACKS_ACTION");
        assertThat(t.delegations).isEmpty();
    }

    @Test
    @DisplayName("FN-55 (b): a college Principal hands all approvals to their Vice Principal (no shared approval right needed)")
    void fn55_principalToDeputy() {
        Authentication auth = t.auth(t.as(principal));
        var created = controller.createDelegation(t.tenantId, allApprovals(vp), auth);
        assertThat(created.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(t.delegations).hasSize(1);
    }

    @Test
    @DisplayName("FN-55 (b): another college's Vice Principal is refused (out of scope)")
    void fn55_deputyOtherInstitution() {
        UUID otherCollege = t.institution("COLLEGE", "ACTIVE");
        UUID otherVp = t.staff("Other VP", "VICE_PRINCIPAL_COLLEGE", ScopeType.INSTITUTION, otherCollege);
        Authentication auth = t.auth(t.as(principal));
        assertThatThrownBy(() -> controller.createDelegation(t.tenantId, allApprovals(otherVp), auth))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasFieldOrPropertyWithValue("errorCode", "DELEGATE_OUT_OF_SCOPE");
        assertThat(t.delegations).isEmpty();
    }

    @Test
    @DisplayName("FN-55 (c): a Principal hands approvals up to Management (GOVERNANCE user type)")
    void fn55_principalToManagement() {
        UUID management = t.staff("Management", "MANAGEMENT", ScopeType.TENANT, null);
        t.w.accounts.get(management).setUserType(UserType.GOVERNANCE);
        UUID governingBody = t.staff("Governing Body", "GOVERNING_BODY_APPROVER", ScopeType.TENANT, null);
        t.w.accounts.get(governingBody).setUserType(UserType.GOVERNANCE);
        Authentication auth = t.auth(t.as(principal));

        assertThat(controller.createDelegation(t.tenantId, allApprovals(management), auth).getStatusCode())
                .isEqualTo(HttpStatus.CREATED);
        assertThat(controller.createDelegation(t.tenantId, allApprovals(governingBody), auth).getStatusCode())
                .isEqualTo(HttpStatus.CREATED);
        assertThat(t.delegations).hasSize(2);
    }

    @Test
    @DisplayName("FN-55: a GOVERNANCE user without a Management role is refused")
    void fn55_governanceWithoutManagementRole() {
        UUID governance = t.staff("Governance", "VICE_PRINCIPAL_COLLEGE", ScopeType.INSTITUTION, inst);
        t.w.accounts.get(governance).setUserType(UserType.GOVERNANCE);
        Authentication auth = t.auth(t.as(principal));
        assertThatThrownBy(() -> controller.createDelegation(t.tenantId, allApprovals(governance), auth))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasFieldOrPropertyWithValue("errorCode", "DELEGATE_LACKS_ACTION");
    }

    @Test
    @DisplayName("FN-55 (a): a school Principal hands all approvals to an HOD who shares an approval right")
    void fn55_allApprovalsToStaffHoldingARight() {
        UUID school = t.institution("SCHOOL", "ACTIVE");
        UUID schoolPrincipal = t.staff("School Principal", "SCHOOL_PRINCIPAL", ScopeType.INSTITUTION, school);
        UUID hod = t.w.user("School HOD");
        t.w.assign(hod, "HEAD_OF_DEPARTMENT", ScopeType.DEPARTMENT, school, UUID.randomUUID());
        Authentication auth = t.auth(t.as(schoolPrincipal));

        // D3: both hold ATTENDANCE_CORRECTION_APPROVE.
        var created = controller.createDelegation(t.tenantId, allApprovals(hod), auth);
        assertThat(created.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(t.delegations).hasSize(1);
    }

    @Test
    @DisplayName("FN-55: the eligible list holds in-scope sharers, the deputy and the management - never students or parents")
    void fn55_eligibleList() {
        UUID school = t.institution("SCHOOL", "ACTIVE");
        UUID otherSchool = t.institution("SCHOOL", "ACTIVE");
        UUID schoolPrincipal = t.staff("School Principal", "SCHOOL_PRINCIPAL", ScopeType.INSTITUTION, school);
        UUID schoolVp = t.staff("School Vice Principal", "VICE_PRINCIPAL_SCHOOL", ScopeType.INSTITUTION, school);
        UUID management = t.staff("Management", "MANAGEMENT", ScopeType.TENANT, null);
        t.w.accounts.get(management).setUserType(UserType.GOVERNANCE);
        t.staff("School Accountant", "SCHOOL_ACCOUNTANT", ScopeType.INSTITUTION, school);
        t.staff("Other VP", "VICE_PRINCIPAL_SCHOOL", ScopeType.INSTITUTION, otherSchool);
        UUID student = t.staff("Student", "VICE_PRINCIPAL_SCHOOL", ScopeType.INSTITUTION, school);
        t.w.accounts.get(student).setUserType(UserType.STUDENT);
        UUID parent = t.staff("Parent", "MANAGEMENT", ScopeType.TENANT, null);
        t.w.accounts.get(parent).setUserType(UserType.GUARDIAN);
        org.mockito.Mockito.lenient().when(t.w.userAccountRepository.findByIdTenantId(t.tenantId))
                .thenAnswer(inv -> List.copyOf(t.w.accounts.values()));
        Authentication auth = t.auth(t.as(schoolPrincipal));

        var eligible = controller.listEligibleDelegates(t.tenantId, auth).getBody();

        assertThat(eligible).extracting(EligibleDelegateResponse::userAccountId)
                .containsExactlyInAnyOrder(schoolVp, management);
    }

    @Test
    @DisplayName("BS15: bulk with an unknown ID is 404 and a stored DPO item is refused whatever the client sends")
    void bs15_bulk() {
        UUID admin = t.staff("Admin", "COLLEGE_ADMIN", ScopeType.INSTITUTION, inst);
        ApprovalRequest dpo = t.request("TENANT_EXPORT", "DATA_PROTECTION", UUID.randomUUID(), inst, admin, "PRINCIPAL_COLLEGE");
        Authentication auth = t.auth(t.as(principal));

        assertThatThrownBy(() -> controller.bulkDecide(t.tenantId,
                new BulkApprovalRequest(List.of(UUID.randomUUID()), "APPROVED", null), auth))
                .isInstanceOf(ResourceNotFoundException.class);
        assertThatThrownBy(() -> controller.bulkDecide(t.tenantId,
                new BulkApprovalRequest(List.of(dpo.getId().getApprovalRequestId()), "APPROVED", null, "GENERAL"), auth))
                .isInstanceOf(BusinessRuleViolationException.class);
        assertThat(dpo.getStatus()).isEqualTo("PENDING");
    }
}
