package com.edu360.api.certificate;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.document.service.CertificateService;
import com.edu360.api.exception.BusinessRuleViolationException;
import com.edu360.api.governance.service.NoDuesVerificationService;
import com.edu360.api.identity.UserType;
import com.edu360.api.rbac.PermissionEvaluatorService;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.ResultSetExtractor;

class CertificateRequestAdapterTest {
    @Test void transferCertificateUsesExistingWorkflowAndKeepsDuesPendingUntilOverride() {
        UUID tenant=UUID.randomUUID(),actorId=UUID.randomUUID(),institution=UUID.randomUUID();
        UUID student=UUID.randomUUID(),template=UUID.randomUUID(),requestId=UUID.randomUUID();
        JdbcTemplate jdbc=mock(JdbcTemplate.class);
        NoDuesVerificationService noDues=mock(NoDuesVerificationService.class);
        PermissionEvaluatorService permissions=mock(PermissionEvaluatorService.class);
        CertificateService certificates=mock(CertificateService.class);
        doReturn(institution).when(jdbc).query(contains("student_profile"),any(ResultSetExtractor.class),any(Object[].class));
        doReturn(template).when(jdbc).query(contains("certificate_template"),any(ResultSetExtractor.class),any(Object[].class));
        when(certificates.request(any(),eq(student),eq(template),eq("Year-end transfer")))
                .thenReturn(new CertificateService.Request(requestId,institution,student,template,"Year-end transfer",
                        "NO_DUES_PENDING","[]",null,null));
        CertificateRequestAdapter adapter=new CertificateRequestAdapter(jdbc,noDues,permissions,certificates);
        TenantPrincipal actor=new TenantPrincipal(tenant,actorId,UserType.STAFF,"Administrator",false);

        Map<String,Object> result=adapter.requestTransferCertificate(actor,student,"Year-end transfer",null);

        assertEquals(requestId,result.get("certificateRequestId"));
        assertEquals("NO_DUES_PENDING",result.get("status"));
        verify(certificates).request(actor,student,template,"Year-end transfer");
        verify(certificates,never()).overrideNoDues(any(),any(),any());
    }

    @Test void transferCertificateRecordsExistingNoDuesOverride() {
        UUID tenant=UUID.randomUUID(),actorId=UUID.randomUUID(),institution=UUID.randomUUID();
        UUID student=UUID.randomUUID(),template=UUID.randomUUID(),requestId=UUID.randomUUID();
        JdbcTemplate jdbc=mock(JdbcTemplate.class);
        NoDuesVerificationService noDues=mock(NoDuesVerificationService.class);
        PermissionEvaluatorService permissions=mock(PermissionEvaluatorService.class);
        CertificateService certificates=mock(CertificateService.class);
        doReturn(institution).when(jdbc).query(contains("student_profile"),any(ResultSetExtractor.class),any(Object[].class));
        doReturn(template).when(jdbc).query(contains("certificate_template"),any(ResultSetExtractor.class),any(Object[].class));
        when(certificates.request(any(),eq(student),eq(template),eq("Year-end transfer")))
                .thenReturn(new CertificateService.Request(requestId,institution,student,template,"Year-end transfer",
                        "NO_DUES_PENDING","[]",null,null));
        CertificateRequestAdapter adapter=new CertificateRequestAdapter(jdbc,noDues,permissions,certificates);
        TenantPrincipal actor=new TenantPrincipal(tenant,actorId,UserType.STAFF,"Administrator",false);

        Map<String,Object> result=adapter.requestTransferCertificate(actor,student,"Year-end transfer","Approved exception");

        assertEquals("APPROVED",result.get("status"));
        verify(certificates).overrideNoDues(actor,requestId,"Approved exception");
    }

    @Test void withdrawalRequiresIssuedCertificateAndHonoursExistingNoDuesOverride() {
        UUID tenant=UUID.randomUUID(),actorId=UUID.randomUUID(),institution=UUID.randomUUID();
        UUID student=UUID.randomUUID(),requestId=UUID.randomUUID(),enrollmentId=UUID.randomUUID();
        JdbcTemplate jdbc=mock(JdbcTemplate.class);
        NoDuesVerificationService noDues=mock(NoDuesVerificationService.class);
        PermissionEvaluatorService permissions=mock(PermissionEvaluatorService.class);
        CertificateService certificates=mock(CertificateService.class);
        Map<String,Object> request=Map.of("institutionId",institution,"studentId",student,"status","ISSUED",
                "overrideAt","2026-11-30T10:00:00Z","withdrawalAppliedAt","");
        doReturn(request).when(jdbc).query(contains("FOR UPDATE"),any(ResultSetExtractor.class),any(Object[].class));
        doReturn(Map.of("enrollmentId",enrollmentId,"endDate",java.sql.Date.valueOf("2027-03-31")))
                .when(jdbc).query(contains("SELECT e.enrollment_id"),any(ResultSetExtractor.class),any(Object[].class));
        when(jdbc.queryForObject(contains("app.certificate_issuance"),eq(Integer.class),any(Object[].class))).thenReturn(1);
        when(noDues.verifyClearance(student)).thenReturn(new NoDuesVerificationService.ClearanceResult(student,institution,false,
                "NO_DUES_PENDING",List.of(new NoDuesVerificationService.DuesItem("FEES","OUTSTANDING",
                "Outstanding fee installments",1,new BigDecimal("40.00"),true))));
        CertificateRequestAdapter adapter=new CertificateRequestAdapter(jdbc,noDues,permissions,certificates);
        TenantPrincipal actor=new TenantPrincipal(tenant,actorId,UserType.STAFF,"Administrator",false);

        Map<String,Object> result=adapter.completeYearEndWithdrawal(actor,requestId,"Year-end withdrawal",null);

        assertEquals("WITHDRAWN",result.get("status"));
        verify(jdbc).update(contains("UPDATE app.student_profile SET status='WITHDRAWN'"),any(Object[].class));
    }

    @Test void withdrawalRefusesCurrentDuesWhenNoExistingOverrideWasRecorded() {
        UUID tenant=UUID.randomUUID(),actorId=UUID.randomUUID(),institution=UUID.randomUUID();
        UUID student=UUID.randomUUID(),requestId=UUID.randomUUID();
        JdbcTemplate jdbc=mock(JdbcTemplate.class);
        NoDuesVerificationService noDues=mock(NoDuesVerificationService.class);
        PermissionEvaluatorService permissions=mock(PermissionEvaluatorService.class);
        CertificateService certificates=mock(CertificateService.class);
        Map<String,Object> request=Map.of("institutionId",institution,"studentId",student,"status","ISSUED",
                "overrideAt","","withdrawalAppliedAt","");
        doReturn(request).when(jdbc).query(contains("FOR UPDATE"),any(ResultSetExtractor.class),any(Object[].class));
        when(jdbc.queryForObject(contains("app.certificate_issuance"),eq(Integer.class),any(Object[].class))).thenReturn(1);
        when(noDues.verifyClearance(student)).thenReturn(new NoDuesVerificationService.ClearanceResult(student,institution,false,
                "NO_DUES_PENDING",List.of(new NoDuesVerificationService.DuesItem("FEES","OUTSTANDING",
                "Outstanding fee installments",1,new BigDecimal("40.00"),true))));
        CertificateRequestAdapter adapter=new CertificateRequestAdapter(jdbc,noDues,permissions,certificates);
        TenantPrincipal actor=new TenantPrincipal(tenant,actorId,UserType.STAFF,"Administrator",false);

        BusinessRuleViolationException error=assertThrows(BusinessRuleViolationException.class,
                ()->adapter.completeYearEndWithdrawal(actor,requestId,"Year-end withdrawal",null));

        assertEquals("NO_DUES_PENDING",error.getErrorCode());
        assertTrue(error.getMessage().contains("Outstanding fee installments"));
        verify(jdbc,never()).update(anyString(),any(Object[].class));
    }
}
