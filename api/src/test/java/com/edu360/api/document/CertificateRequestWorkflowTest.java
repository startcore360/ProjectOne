package com.edu360.api.document;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import com.edu360.api.approval.ApprovalNotifier;
import com.edu360.api.exception.BusinessRuleViolationException;
import com.edu360.api.audit.AuditLogService;
import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.document.service.CertificateService;
import com.edu360.api.governance.service.NoDuesVerificationService;
import com.edu360.api.identity.UserType;
import com.edu360.api.rbac.PermissionEvaluatorService;
import com.edu360.api.rbac.RbacPrincipal;
import com.edu360.api.rbac.RbacScope;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.ResultSetExtractor;

class CertificateRequestWorkflowTest {
    @Test
    void bonafideRequestIsSavedButBlockedByThreeWayNoDues() {
        assertCertificateRequestTypeRemainsPending("BONAFIDE");
    }

    @Test
    void transferRequestIsSavedButBlockedByThreeWayNoDues() {
        assertCertificateRequestTypeRemainsPending("TRANSFER_CERTIFICATE");
    }

    private void assertCertificateRequestTypeRemainsPending(String type) {
        UUID tenant=UUID.randomUUID(),institution=UUID.randomUUID(),actor=UUID.randomUUID();
        UUID student=UUID.randomUUID(),template=UUID.randomUUID();
        JdbcTemplate jdbc=mock(JdbcTemplate.class);
        PermissionEvaluatorService permissions=mock(PermissionEvaluatorService.class);
        NoDuesVerificationService noDues=mock(NoDuesVerificationService.class);
        when(permissions.targetScope(any(RbacPrincipal.class),eq(institution),isNull()))
                .thenReturn(RbacScope.institution(institution));
        doAnswer(invocation -> {
            String sql=invocation.getArgument(0);
            if (sql.contains("status NOT IN ('ISSUED','REJECTED','REVOKED')")) return null;
            return sql.contains("SELECT institution_id FROM app.student_profile") ? institution : type;
        }).when(jdbc).query(anyString(),any(ResultSetExtractor.class),any(Object[].class));
        NoDuesVerificationService.ClearanceResult clearance=new NoDuesVerificationService.ClearanceResult(
                student,institution,false,"NO_DUES_PENDING",List.of(
                new NoDuesVerificationService.DuesItem("FEES","OUTSTANDING_FEE_INVOICE",
                        "Outstanding fee installments",1,new BigDecimal("120.00"),true),
                new NoDuesVerificationService.DuesItem("LIBRARY","LIBRARY_DUES",
                        "Outstanding library fines",1,new BigDecimal("15.00"),true),
                new NoDuesVerificationService.DuesItem("TRANSPORT","TRANSPORT_FEE_DUES",
                        "Outstanding transport installments",1,new BigDecimal("35.00"),true)));
        when(noDues.verifyClearance(student)).thenReturn(clearance);
        CertificateService service=new CertificateService(jdbc,permissions,noDues,mock(AuditLogService.class),
                new ObjectMapper(),new com.edu360.api.document.design.DocumentPrinter(), mock(com.edu360.api.document.design.DocumentDataReader.class), "c16-certificate-signing-secret-at-least-32-characters");
        TenantPrincipal principal=new TenantPrincipal(tenant,actor,UserType.STAFF,"Registrar",false);

        CertificateService.Request request=service.request(principal,student,template,"Certificate required");

        assertThat(request.status()).isEqualTo("NO_DUES_PENDING");
        assertThat(request.duesJson()).contains("FEES","LIBRARY","TRANSPORT");
        verify(noDues).verifyClearance(student);
        ArgumentCaptor<String> insert=ArgumentCaptor.forClass(String.class);
        verify(jdbc).update(insert.capture(),any(Object[].class));
        assertThat(insert.getValue()).contains("INSERT INTO app.certificate_request",
                "dues_json","status");
    }

    private CertificateService serviceWithOpenRequest(boolean open, ApprovalNotifier notifier, UUID institution, UUID student) {
        JdbcTemplate jdbc=mock(JdbcTemplate.class);
        PermissionEvaluatorService permissions=mock(PermissionEvaluatorService.class);
        NoDuesVerificationService noDues=mock(NoDuesVerificationService.class);
        when(permissions.targetScope(any(RbacPrincipal.class),eq(institution),isNull()))
                .thenReturn(RbacScope.institution(institution));
        doAnswer(invocation -> {
            String sql=invocation.getArgument(0);
            if (sql.contains("status NOT IN ('ISSUED','REJECTED','REVOKED')")) return open ? Boolean.TRUE : null;
            return sql.contains("SELECT institution_id FROM app.student_profile") ? institution : "BONAFIDE";
        }).when(jdbc).query(anyString(),any(ResultSetExtractor.class),any(Object[].class));
        when(noDues.verifyClearance(student)).thenReturn(new NoDuesVerificationService.ClearanceResult(
                student,institution,true,"CLEAR",List.of()));
        CertificateService service=new CertificateService(jdbc,permissions,noDues,mock(AuditLogService.class),
                new ObjectMapper(),new com.edu360.api.document.design.DocumentPrinter(), mock(com.edu360.api.document.design.DocumentDataReader.class), "c16-certificate-signing-secret-at-least-32-characters");
        service.setApprovalNotifier(notifier);
        return service;
    }

    @Test
    void secondOpenRequestForSameStudentAndTemplateIsRefused() {
        UUID tenant=UUID.randomUUID(),institution=UUID.randomUUID(),actor=UUID.randomUUID();
        UUID student=UUID.randomUUID(),template=UUID.randomUUID();
        CertificateService service=serviceWithOpenRequest(true,mock(ApprovalNotifier.class),institution,student);
        TenantPrincipal principal=new TenantPrincipal(tenant,actor,UserType.STAFF,"Parent",false);
        assertThatThrownBy(() -> service.request(principal,student,template,"Need it"))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("already open for this student");
    }

    @Test
    void newRequestNotifiesThePrincipal() {
        UUID tenant=UUID.randomUUID(),institution=UUID.randomUUID(),actor=UUID.randomUUID();
        UUID student=UUID.randomUUID(),template=UUID.randomUUID();
        ApprovalNotifier notifier=mock(ApprovalNotifier.class);
        CertificateService service=serviceWithOpenRequest(false,notifier,institution,student);
        TenantPrincipal principal=new TenantPrincipal(tenant,actor,UserType.STAFF,"Parent",false);
        CertificateService.Request r=service.request(principal,student,template,"Need it");
        verify(notifier).notifyApprovers(eq(tenant),eq(institution),eq("SCHOOL_PRINCIPAL"),
                eq(r.certificateRequestId()),eq("CERTIFICATE_REQUEST"),eq(1),eq(actor));
    }
}
