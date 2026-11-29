package com.edu360.api.certificate;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.edu360.api.config.TenantPrincipal;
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
    @Test void transferCertificateRequestRefusesOutstandingDuesWithoutOverride(){
        UUID tenant=UUID.randomUUID(),actorId=UUID.randomUUID(),institution=UUID.randomUUID(),student=UUID.randomUUID();
        JdbcTemplate jdbc=mock(JdbcTemplate.class);
        NoDuesVerificationService noDues=mock(NoDuesVerificationService.class);
        PermissionEvaluatorService permissions=mock(PermissionEvaluatorService.class);
        doReturn(Map.of("institution_id",institution)).when(jdbc).query(anyString(),any(ResultSetExtractor.class),any(Object[].class));
        when(noDues.verifyClearance(student)).thenReturn(new NoDuesVerificationService.ClearanceResult(student,institution,false,"NO_DUES_PENDING",
                List.of(new NoDuesVerificationService.DuesItem("FEES","OUTSTANDING","Outstanding fee installments",2,new BigDecimal("125.00"),true))));
        CertificateRequestAdapter adapter=new CertificateRequestAdapter(jdbc,noDues,permissions);
        TenantPrincipal actor=new TenantPrincipal(tenant,actorId,UserType.STAFF,"Administrator",false);

        BusinessRuleViolationException error=assertThrows(BusinessRuleViolationException.class,
                ()->adapter.requestTransferCertificate(actor,student,"Year-end transfer",null));

        assertEquals("NO_DUES_PENDING",error.getErrorCode());
        assertTrue(error.getMessage().contains("Outstanding fee installments"));
        verify(jdbc,never()).update(anyString(),any(Object[].class));
        verify(permissions).authorize(any(),eq("CERTIFICATE_REQUEST"),any(),any());
    }

    @Test void transferCertificateRequestAllowsTheExistingPrincipalOverride(){
        UUID tenant=UUID.randomUUID(),actorId=UUID.randomUUID(),institution=UUID.randomUUID(),student=UUID.randomUUID(),requestId=UUID.randomUUID();
        JdbcTemplate jdbc=mock(JdbcTemplate.class);
        NoDuesVerificationService noDues=mock(NoDuesVerificationService.class);
        PermissionEvaluatorService permissions=mock(PermissionEvaluatorService.class);
        doReturn(Map.of("institution_id",institution)).when(jdbc).query(anyString(),any(ResultSetExtractor.class),any(Object[].class));
        when(noDues.verifyClearance(student)).thenReturn(new NoDuesVerificationService.ClearanceResult(student,institution,false,"NO_DUES_PENDING",
                List.of(new NoDuesVerificationService.DuesItem("FEES","OUTSTANDING","Outstanding fee installments",1,new BigDecimal("40.00"),true))));
        when(jdbc.queryForMap(anyString(),any(Object[].class))).thenReturn(Map.of("certificate_request_id",requestId,"status","REQUESTED"));
        CertificateRequestAdapter adapter=new CertificateRequestAdapter(jdbc,noDues,permissions);
        TenantPrincipal actor=new TenantPrincipal(tenant,actorId,UserType.STAFF,"Administrator",false);

        Map<String,Object> result=adapter.requestTransferCertificate(actor,student,"Year-end transfer","Principal-approved no-dues override");

        assertEquals("REQUESTED",result.get("status"));
        verify(permissions).authorize(any(),eq("NO_DUES_OVERRIDE"),any(),any());
        verify(jdbc).update(contains("INSERT INTO app.certificate_request"),any(Object[].class));
    }

    @Test void withdrawalCanUseTheExistingOverrideAfterRecheckingCurrentDues(){
        UUID tenant=UUID.randomUUID(),actorId=UUID.randomUUID(),institution=UUID.randomUUID(),student=UUID.randomUUID(),requestId=UUID.randomUUID(),enrollmentId=UUID.randomUUID();
        JdbcTemplate jdbc=mock(JdbcTemplate.class);
        NoDuesVerificationService noDues=mock(NoDuesVerificationService.class);
        PermissionEvaluatorService permissions=mock(PermissionEvaluatorService.class);
        Map<String,Object> request=new java.util.HashMap<>();
        request.put("institution_id",institution);request.put("student_profile_id",student);
        request.put("request_type","TRANSFER_CERTIFICATE");request.put("status","PREPARED");
        request.put("file_id",UUID.randomUUID());request.put("withdrawal_applied_at",null);
        doReturn(request).when(jdbc).query(contains("FOR UPDATE"),any(ResultSetExtractor.class),any(Object[].class));
        doReturn(Map.of("enrollment_id",enrollmentId,"end_date",java.sql.Date.valueOf("2027-03-31")))
                .when(jdbc).query(contains("SELECT e.enrollment_id"),any(ResultSetExtractor.class),any(Object[].class));
        when(noDues.verifyClearance(student)).thenReturn(new NoDuesVerificationService.ClearanceResult(student,institution,false,"NO_DUES_PENDING",
                List.of(new NoDuesVerificationService.DuesItem("FEES","OUTSTANDING","Outstanding fee installments",1,new BigDecimal("40.00"),true))));
        CertificateRequestAdapter adapter=new CertificateRequestAdapter(jdbc,noDues,permissions);
        TenantPrincipal actor=new TenantPrincipal(tenant,actorId,UserType.STAFF,"Administrator",false);

        Map<String,Object> result=adapter.completeYearEndWithdrawal(actor,requestId,"Year-end withdrawal","Principal-approved no-dues override");

        assertEquals("WITHDRAWN",result.get("status"));
        verify(permissions).authorize(any(),eq("NO_DUES_OVERRIDE"),any(),any());
        verify(jdbc).update(contains("UPDATE app.student_profile SET status='WITHDRAWN'"),any(Object[].class));
    }

    @Test void withdrawalRechecksDuesAndRefusesAStaleClearance(){
        UUID tenant=UUID.randomUUID(),actorId=UUID.randomUUID(),institution=UUID.randomUUID();
        UUID student=UUID.randomUUID(),requestId=UUID.randomUUID();
        JdbcTemplate jdbc=mock(JdbcTemplate.class);
        NoDuesVerificationService noDues=mock(NoDuesVerificationService.class);
        PermissionEvaluatorService permissions=mock(PermissionEvaluatorService.class);
        Map<String,Object> request=Map.of("institution_id",institution,"student_profile_id",student,
                "request_type","TRANSFER_CERTIFICATE","status","PREPARED","file_id",UUID.randomUUID());
        doReturn(request).when(jdbc).query(contains("FOR UPDATE"),any(ResultSetExtractor.class),any(Object[].class));
        when(noDues.verifyClearance(student)).thenReturn(new NoDuesVerificationService.ClearanceResult(student,institution,false,"NO_DUES_PENDING",
                List.of(new NoDuesVerificationService.DuesItem("FEES","OUTSTANDING","Outstanding fee installments",1,new BigDecimal("40.00"),true))));
        CertificateRequestAdapter adapter=new CertificateRequestAdapter(jdbc,noDues,permissions);
        TenantPrincipal actor=new TenantPrincipal(tenant,actorId,UserType.STAFF,"Administrator",false);

        BusinessRuleViolationException error=assertThrows(BusinessRuleViolationException.class,
                ()->adapter.completeYearEndWithdrawal(actor,requestId,"Year-end withdrawal",null));

        assertEquals("NO_DUES_PENDING",error.getCode());
        assertTrue(error.getMessage().contains("Outstanding fee installments"));
        verify(jdbc,never()).update(anyString(),any(Object[].class));
    }
}
