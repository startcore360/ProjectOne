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

import com.edu360.api.audit.AuditEntry;
import com.edu360.api.audit.AuditLogService;
import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.document.service.CertificateService;
import com.edu360.api.governance.service.NoDuesVerificationService;
import com.edu360.api.identity.UserType;
import com.edu360.api.rbac.PermissionEvaluatorService;
import com.edu360.api.rbac.RbacPrincipal;
import com.edu360.api.rbac.RbacScope;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.sql.ResultSet;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.ResultSetExtractor;

class CertificateApprovalAndIssueWorkflowTest {
    @Test
    void bonafideAndTransferRequestsCanBeApprovedAfterThreeWayClearance() {
        for(String type:List.of("BONAFIDE","TRANSFER_CERTIFICATE")) {
            Fixture f=new Fixture(type,"NO_DUES_PENDING",true);
            CertificateService.Request approved=f.service.approve(f.principal,f.requestId);
            assertThat(approved.status()).isEqualTo("APPROVED");
            verify(f.noDues).verifyClearance(f.studentId);
            verify(f.jdbc).update(org.mockito.ArgumentMatchers.contains("SET status='APPROVED'"),
                    any(Object[].class));
        }
    }

    @Test
    void bonafideAndTransferRequestsCanBeIssuedAndPubliclyVerifiedAfterApproval() {
        for(String type:List.of("BONAFIDE","TRANSFER_CERTIFICATE")) {
            Fixture f=new Fixture(type,"APPROVED",true);
            CertificateService.Issuance issuance=f.service.prepare(f.principal,f.requestId);
            assertThat(issuance.certificateNumber()).startsWith("CERT-");
            assertThat(issuance.verificationUrl()).contains("/verify/certificate?code=");
            assertThat(issuance.verificationCode()).isNotBlank();
            verify(f.noDues).verifyClearance(f.studentId);
            verify(f.jdbc).update(org.mockito.ArgumentMatchers.contains("INSERT INTO app.certificate_issuance"),
                    any(Object[].class));
        }
    }

    @Test
    void issuedBonafideAndTransferCertificatesUseTheExistingPublicVerificationFunction() {
        for(String type:List.of("BONAFIDE","TRANSFER_CERTIFICATE")) {
            Fixture f=new Fixture(type,"APPROVED",true);
            CertificateService.Issuance issuance=f.service.prepare(f.principal,f.requestId);
            CertificateService.PublicVerification verified=f.service.verifyPublic(issuance.verificationCode());
            assertThat(verified.status()).isEqualTo("VALID");
            assertThat(verified.certificateType()).isEqualTo(type);
            verify(f.jdbc).query(org.mockito.ArgumentMatchers.contains("fn_public_certificate_verify"),
                    any(ResultSetExtractor.class),org.mockito.ArgumentMatchers.<Object>argThat(
                            hash -> hash instanceof String value && value.matches("[a-f0-9]{64}")));
        }
    }

    @Test
    void bonafideAndTransferNoDuesOverridesRequireReasonAndAreAudited() {
        for(String type:List.of("BONAFIDE","TRANSFER_CERTIFICATE")) {
            Fixture f=new Fixture(type,"NO_DUES_PENDING",false);
            f.service.overrideNoDues(f.principal,f.requestId,"Approved after documented exception review");
            verify(f.jdbc).update(org.mockito.ArgumentMatchers.contains("no_dues_override_by_user_id"),
                    any(Object[].class));
            verify(f.audit).record(any(AuditEntry.class));
        }
    }

    private static final class Fixture {
        final UUID tenant=UUID.randomUUID(),institution=UUID.randomUUID(),actor=UUID.randomUUID();
        final UUID studentId=UUID.randomUUID(),studentUser=UUID.randomUUID(),template=UUID.randomUUID();
        final UUID requestId=UUID.randomUUID(),createdBy=UUID.randomUUID();
        final JdbcTemplate jdbc=mock(JdbcTemplate.class);
        final PermissionEvaluatorService permissions=mock(PermissionEvaluatorService.class);
        final NoDuesVerificationService noDues=mock(NoDuesVerificationService.class);
        final AuditLogService audit=mock(AuditLogService.class);
        final TenantPrincipal principal=new TenantPrincipal(tenant,actor,UserType.STAFF,"Registrar",false);
        final CertificateService service;

        Fixture(String type,String status,boolean clear) {
            when(permissions.targetScope(any(RbacPrincipal.class),eq(institution),isNull()))
                    .thenReturn(RbacScope.institution(institution));
            when(jdbc.update(anyString(),any(Object[].class))).thenReturn(1);
            doAnswer(invocation -> {
                String sql=invocation.getArgument(0);
                ResultSet rs=mock(ResultSet.class);
                when(rs.next()).thenReturn(true);
                if(sql.contains("fn_public_certificate_verify")) {
                    when(rs.getString(1)).thenReturn("VALID");
                    when(rs.getString(2)).thenReturn("Student Name");
                    when(rs.getString(3)).thenReturn("Program / Semester");
                    when(rs.getString(4)).thenReturn(type);
                    when(rs.getObject(5,OffsetDateTime.class)).thenReturn(OffsetDateTime.parse("2026-12-01T10:00:00Z"));
                    when(rs.getString(6)).thenReturn("Example Institution");
                } else if(sql.contains("SELECT user_account_id FROM app.student_profile")) {
                    when(rs.getObject(1,UUID.class)).thenReturn(studentUser);
                } else {
                    when(rs.getObject(1,UUID.class)).thenReturn(institution);
                    when(rs.getObject(2,UUID.class)).thenReturn(studentId);
                    when(rs.getObject(3,UUID.class)).thenReturn(template);
                    when(rs.getString(4)).thenReturn(type);
                    when(rs.getString(5)).thenReturn("Certificate requested");
                    when(rs.getString(6)).thenReturn(status);
                    when(rs.getObject(7,OffsetDateTime.class)).thenReturn(null);
                    when(rs.getObject(8,UUID.class)).thenReturn(createdBy);
                }
                return ((ResultSetExtractor<?>)invocation.getArgument(1)).extractData(rs);
            }).when(jdbc).query(anyString(),any(ResultSetExtractor.class),any(Object[].class));
            NoDuesVerificationService.ClearanceResult clearance=new NoDuesVerificationService.ClearanceResult(
                    studentId,institution,clear,clear?"CLEAR":"NO_DUES_PENDING",List.of());
            when(noDues.verifyClearance(studentId)).thenReturn(clearance);
            service=new CertificateService(jdbc,permissions,noDues,audit,new ObjectMapper(),
                    new com.edu360.api.document.design.DocumentPrinter(), mock(com.edu360.api.document.design.DocumentDataReader.class), "c16-certificate-workflow-signing-secret-at-least-32");
        }
    }
}
