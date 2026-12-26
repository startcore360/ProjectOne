package com.edu360.api.document;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.OffsetDateTime;
import java.util.Map;
import java.util.UUID;

import com.edu360.api.audit.AuditLogService;
import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.document.service.CertificateService;
import com.edu360.api.governance.service.NoDuesVerificationService;
import com.edu360.api.identity.UserType;
import com.edu360.api.rbac.PermissionDecision;
import com.edu360.api.rbac.PermissionEvaluatorService;
import com.edu360.api.rbac.RbacPrincipal;
import com.edu360.api.rbac.RbacScope;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.ResultSetExtractor;

class CertificateAcademicGroupLabelTest {
    @Test
    void rendersClassAndSectionForSchoolsAndProgramAndSemesterForColleges() {
        assertAcademicGroup("SCHOOL", "Class / Section", "Class 8 / B");
        assertAcademicGroup("COLLEGE", "Program / Semester", "BSc Nursing / Semester 2");
    }

    private void assertAcademicGroup(String institutionType, String label, String group) {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        PermissionEvaluatorService permissions = mock(PermissionEvaluatorService.class);
        UUID tenant = UUID.randomUUID(), institution = UUID.randomUUID(), user = UUID.randomUUID();
        UUID issuance = UUID.randomUUID();
        TenantPrincipal principal = new TenantPrincipal(tenant, user, UserType.STAFF, "Registrar", false);
        when(permissions.targetScope(any(RbacPrincipal.class), org.mockito.ArgumentMatchers.eq(institution), any()))
                .thenReturn(RbacScope.institution(institution));
        when(permissions.can(any(RbacPrincipal.class), org.mockito.ArgumentMatchers.eq("CERTIFICATE_PREPARE"),
                any(RbacScope.class), any())).thenReturn(PermissionDecision.allow());
        doReturn(Map.ofEntries(
                Map.entry("institutionId", institution), Map.entry("certificateNumber", "EDU-CERT-0001"),
                Map.entry("issuedAt", OffsetDateTime.parse("2026-12-01T10:00:00Z")), Map.entry("revoked", false),
                Map.entry("studentId", UUID.randomUUID()), Map.entry("templateHtml", "<p>{{academicGroupLabel}}: {{academicGroup}}</p><p>{{issueDate}}</p><p>{{verificationUrl}}</p>"),
                Map.entry("type", "BONAFIDE"), Map.entry("studentName", "Student Name"), Map.entry("institutionName", "Example"),
                Map.entry("institutionType", institutionType), Map.entry("programName", group), Map.entry("academicGroup", group),
                Map.entry("academicGroupLabel", label)))
                .when(jdbc).query(anyString(), any(ResultSetExtractor.class), any(Object[].class));

        CertificateService service = new CertificateService(jdbc, permissions,
                mock(NoDuesVerificationService.class), mock(AuditLogService.class),
                new ObjectMapper(), new com.edu360.api.document.design.DocumentPrinter(), reader(), "c16-certificate-test-signing-secret-at-least-32-chars");

        String html = service.renderIssuance(principal, issuance);

        assertThat(html).contains(label + ": " + group)
                // A readable date and a link that opens, not a raw time stamp and half an address.
                .contains("<p>01 Dec 2026</p>").contains("<p>https://school.example/verify/certificate?code=");
    }

    private static com.edu360.api.document.design.DocumentDataReader reader() {
        var reader = mock(com.edu360.api.document.design.DocumentDataReader.class);
        when(reader.webAddress(any(), any())).thenAnswer(call -> "https://school.example" + call.getArgument(1));
        return reader;
    }
}
