package com.edu360.api.institution;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import com.edu360.api.approval.ApprovalInboxService;
import com.edu360.api.approval.ApprovalRequestRepository;
import com.edu360.api.approval.ApprovalStepRepository;
import com.edu360.api.audit.AuditEntry;
import com.edu360.api.audit.AuditLogService;
import com.edu360.api.exception.BusinessRuleViolationException;
import com.edu360.api.exception.UnauthorizedException;
import com.edu360.api.platform.PlanRepository;
import com.edu360.api.rbac.PermissionEvaluatorService;
import com.edu360.api.rbac.RbacPrincipal;
import com.edu360.api.rbac.RbacScope;
import com.edu360.api.rbac.RbacTarget;
import com.edu360.api.tenant.Tenant;
import com.edu360.api.tenant.TenantRepository;

/** NB-16: who may choose the publisher of a college's results, and for which institutions. */
class InstitutionResultPublisherTest {
    private final UUID tenant = UUID.randomUUID(), user = UUID.randomUUID(), college = UUID.randomUUID();
    private final RbacPrincipal admin = new RbacPrincipal(tenant, user);
    private final InstitutionRepository institutions = mock(InstitutionRepository.class);
    private final TenantRepository tenants = mock(TenantRepository.class);
    private final PermissionEvaluatorService permissions = mock(PermissionEvaluatorService.class);
    private final AuditLogService audit = mock(AuditLogService.class);
    private final InstitutionService service = new InstitutionService(institutions, mock(LeaveApproverSettingRepository.class), tenants,
            mock(PlanRepository.class), permissions, audit, mock(ApprovalRequestRepository.class), mock(ApprovalStepRepository.class),
            mock(ApprovalInboxService.class));

    @BeforeEach
    void universityCollege() {
        tenantIs("UNIVERSITY_GROUP");
        stored("COLLEGE", "COLLEGE_ADMIN", false, "ACTIVE");
        when(institutions.hasActiveController(tenant, college)).thenReturn(true);
        when(institutions.updateResultPublisher(any(), any(), anyInt(), any(), any())).thenReturn(1);
    }

    private void tenantIs(String type) {
        Tenant row = mock(Tenant.class);
        when(row.getTenantType()).thenReturn(type);
        when(tenants.findById(tenant)).thenReturn(Optional.of(row));
    }

    private Institution row(String type, String publisher, boolean external, String status) {
        return Institution.builder().id(new InstitutionId(tenant, college)).institutionType(type).institutionCode("COL").institutionName("College")
                .resultPublisher(publisher).externalUniversityMode(external).status(status).rowVersion(4).build();
    }

    private void stored(String type, String publisher, boolean external, String status) {
        when(institutions.findByIdTenantIdAndIdInstitutionId(tenant, college)).thenReturn(Optional.of(row(type, publisher, external, status)));
    }

    private void refused(String code, String version, String choice) {
        assertThatThrownBy(() -> service.setResultPublisher(admin, college, version, choice))
                .isInstanceOfSatisfying(BusinessRuleViolationException.class, e -> assertThat(e.getErrorCode()).isEqualTo(code));
        verify(institutions, never()).updateResultPublisher(any(), any(), anyInt(), any(), any());
        verify(audit, never()).record(any(AuditEntry.class));
    }

    @Test
    void theChoiceIsSavedAndAudited() {
        when(institutions.findByIdTenantIdAndIdInstitutionId(tenant, college)).thenReturn(
                Optional.of(row("COLLEGE", "COLLEGE_ADMIN", false, "ACTIVE")), Optional.of(row("COLLEGE", "CONTROLLER", false, "ACTIVE")));
        assertThat(service.setResultPublisher(admin, college, "\"4\"", "CONTROLLER").resultPublisher()).isEqualTo("CONTROLLER");
        verify(permissions).authorize(admin, "INSTITUTION_CREATE_DRAFT", RbacScope.tenant(), RbacTarget.NONE);
        verify(institutions).updateResultPublisher(tenant, college, 4, "CONTROLLER", user);
        ArgumentCaptor<AuditEntry> entry = ArgumentCaptor.forClass(AuditEntry.class);
        verify(audit).record(entry.capture());
        assertThat(entry.getValue().oldValues()).isEqualTo(Map.of("result_publisher", "COLLEGE_ADMIN"));
        assertThat(entry.getValue().newValues()).isEqualTo(Map.of("result_publisher", "CONTROLLER"));
    }

    @Test
    void goingBackToTheCollegeAdminNeedsNoController() {
        stored("COLLEGE", "CONTROLLER", false, "ACTIVE");
        when(institutions.hasActiveController(tenant, college)).thenReturn(false);
        service.setResultPublisher(admin, college, "\"4\"", "COLLEGE_ADMIN");
        verify(institutions).updateResultPublisher(tenant, college, 4, "COLLEGE_ADMIN", user);
    }

    @Test
    void theSameChoiceAgainChangesNothing() {
        service.setResultPublisher(admin, college, "\"4\"", "COLLEGE_ADMIN");
        verify(institutions, never()).updateResultPublisher(any(), any(), anyInt(), any(), any());
        verify(audit, never()).record(any(AuditEntry.class));
    }

    @Test
    void everythingElseIsRefusedAndNothingIsWritten() {
        refused("VALIDATION_FAILED", "\"4\"", "REGISTRAR");
        refused("IF_MATCH_REQUIRED", null, "CONTROLLER");
        refused("VERSION_CONFLICT", "\"3\"", "CONTROLLER");
        when(institutions.hasActiveController(tenant, college)).thenReturn(false);
        refused("NO_CONTROLLER_OF_EXAMINATIONS", "\"4\"", "CONTROLLER");
        stored("COLLEGE", "COLLEGE_ADMIN", true, "ACTIVE");
        refused("RESULT_PUBLISHER_NOT_ALLOWED", "\"4\"", "CONTROLLER");
        stored("SCHOOL", "COLLEGE_ADMIN", false, "ACTIVE");
        refused("RESULT_PUBLISHER_NOT_ALLOWED", "\"4\"", "CONTROLLER");
        stored("COLLEGE", "COLLEGE_ADMIN", false, "ARCHIVED");
        refused("INSTITUTION_ARCHIVED", "\"4\"", "CONTROLLER");
        stored("COLLEGE", "COLLEGE_ADMIN", false, "ACTIVE");
        tenantIs("STANDALONE_COLLEGE");
        refused("RESULT_PUBLISHER_NOT_ALLOWED", "\"4\"", "CONTROLLER");
    }

    @Test
    void withoutTheRightNothingIsRead() {
        doThrow(new UnauthorizedException("no")).when(permissions).authorize(eq(admin), eq("INSTITUTION_CREATE_DRAFT"), any(), any());
        assertThatThrownBy(() -> service.setResultPublisher(admin, college, "\"4\"", "CONTROLLER")).isInstanceOf(UnauthorizedException.class);
        verify(institutions, never()).findByIdTenantIdAndIdInstitutionId(any(), any());
    }
}
