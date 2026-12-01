package com.edu360.api.document;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.UUID;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.util.Base64;
import java.util.HexFormat;
import java.time.LocalDate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.ResultSetExtractor;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.identity.UserType;
import com.edu360.api.rbac.PermissionEvaluatorService;
import com.edu360.api.rbac.PermissionDecision;
import com.edu360.api.rbac.RbacScope;
import com.edu360.api.files.FileObjectRepository;
import com.edu360.api.files.LocalFileStorage;
import com.edu360.api.audit.AuditLogService;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.edu360.api.document.service.IdCardService;
import com.edu360.api.exception.BusinessRuleViolationException;

import org.junit.jupiter.api.Test;

import com.edu360.api.document.service.IdCardRenderer;

class IdCardRendererTest {
    private final IdCardRenderer renderer = new IdCardRenderer();

    @Test
    void svgUsesTemplateVisibilityAndValidatedThemeColours() {
        IdCardRenderer.CardData card = new IdCardRenderer.CardData(
                "EDU-12345678", "Asha Rao", "STU-01", "Example College",
                "2026-11-26", "2027-11-26", "PORTRAIT",
                """
                {"showInstitution":false,"showProfileCode":false,"showCardNumber":true,
                 "showIssueDate":false,"showExpiry":false,"showQr":false,
                 "headerColor":"#123456","backgroundColor":"#abcdef","textColor":"#112233"}
                """);

        String svg = renderer.toSvg(card, "signed-token");

        assertThat(svg).contains("fill=\"#123456\"")
                .contains("fill=\"#abcdef\"")
                .contains("fill=\"#112233\"")
                .contains("Asha Rao")
                .contains("EDU-12345678")
                .contains("PHOTO")
                .doesNotContain("Example College")
                .doesNotContain("STU-01")
                .doesNotContain("Scan to verify identity")
                .doesNotContain("Issued:")
                .doesNotContain("Expires:");
    }

    @Test
    void svgContainsVisibleQrModulesWhenEnabled() {
        IdCardRenderer.CardData card = new IdCardRenderer.CardData(
                "EDU-87654321", "Ravi Kumar", "STU-02", "Example College",
                "2026-11-26", null, "LANDSCAPE", "{\"showQr\":true}");

        String svg = renderer.toSvg(card, "signed-token");

        assertThat(svg).contains("<path d=\"M")
                .contains("Scan to verify identity");
    }

    @Test
    void svgEmbedsAvailablePhotoInsteadOfPlaceholder() {
        IdCardRenderer.CardData card = new IdCardRenderer.CardData(
                "EDU-33333333", "Mira Das", "STU-03", "Example College",
                "2026-12-01", null, "PORTRAIT", "{\"showPhoto\":true}",
                "data:image/png;base64,aGVsbG8=");

        String svg=renderer.toSvg(card,"signed-token");

        assertThat(svg).contains("<image href=\"data:image/png;base64,aGVsbG8=\"")
                .doesNotContain(">PHOTO</text>");
    }

    @Test
    void pdfRendererCreatesBatchWithPhotoPlaceholdersWhenProfilesHaveNoPhoto() {
        IdCardRenderer.CardData student = new IdCardRenderer.CardData(
                "EDU-11111111", "Asha Rao", "STU-01", "Example School",
                "2026-12-01", null, "PORTRAIT", "{\"showPhoto\":true}", null);
        IdCardRenderer.CardData secondStudent = new IdCardRenderer.CardData(
                "EDU-22222222", "Ravi Kumar", "STU-02", "Example School",
                "2026-12-01", null, "LANDSCAPE", "{\"showPhoto\":true}", null);

        byte[] pdf = renderer.toPdf(List.of(student, secondStudent),
                List.of("signed-student-token-1", "signed-student-token-2"));

        assertThat(new String(pdf, java.nio.charset.StandardCharsets.US_ASCII)).startsWith("%PDF");
        try (var document=org.apache.pdfbox.Loader.loadPDF(pdf)) {
            assertThat(document.getNumberOfPages()).isEqualTo(2);
            assertThat(new org.apache.pdfbox.text.PDFTextStripper().getText(document)).contains("PHOTO");
        } catch (java.io.IOException ex) {
            throw new AssertionError("The generated identity-card PDF should be readable.",ex);
        }
    }

    @Test
    void batchIssuanceScopesSchoolClassAndInstitutionBeforeCreatingCards() {
        UUID tenant=UUID.randomUUID(),institution=UUID.randomUUID(),actor=UUID.randomUUID(),classId=UUID.randomUUID();
        JdbcTemplate jdbc=mock(JdbcTemplate.class);
        PermissionEvaluatorService permissions=mock(PermissionEvaluatorService.class);
        when(permissions.targetScope(any(),eq(institution),isNull())).thenReturn(RbacScope.institution(institution));
        when(permissions.can(any(),eq("ID_CARD_ISSUE"),any(),any())).thenReturn(PermissionDecision.allow());
        doReturn(List.of()).when(jdbc).query(anyString(),any(RowMapper.class),any(Object[].class));
        IdCardService service=new IdCardService(jdbc,permissions,mock(AuditLogService.class),
                renderer,new ObjectMapper(),mock(FileObjectRepository.class),mock(LocalFileStorage.class),"a".repeat(40));
        TenantPrincipal principal=new TenantPrincipal(tenant,actor,UserType.STAFF,"Admin",false);

        assertThatThrownBy(()->service.issueBatch(principal,institution,"CLASS",classId,UUID.randomUUID(),null))
                .isInstanceOf(BusinessRuleViolationException.class).hasMessageContaining("No eligible students");
        verify(jdbc).query(contains("sp.tenant_id=? AND sp.institution_id=?"),any(RowMapper.class),
                eq(tenant),eq(institution),eq(classId));
        verify(jdbc).query(contains("sec.class_id=?"),any(RowMapper.class),eq(tenant),eq(institution),eq(classId));
    }

    @Test
    void batchIssuanceSupportsCollegeSemesterScopeWithoutCrossInstitutionLookup() {
        UUID tenant=UUID.randomUUID(),institution=UUID.randomUUID(),actor=UUID.randomUUID(),semesterId=UUID.randomUUID();
        JdbcTemplate jdbc=mock(JdbcTemplate.class);
        PermissionEvaluatorService permissions=mock(PermissionEvaluatorService.class);
        when(permissions.targetScope(any(),eq(institution),isNull())).thenReturn(RbacScope.institution(institution));
        when(permissions.can(any(),eq("ID_CARD_ISSUE"),any(),any())).thenReturn(PermissionDecision.allow());
        doReturn(List.of()).when(jdbc).query(anyString(),any(RowMapper.class),any(Object[].class));
        IdCardService service=new IdCardService(jdbc,permissions,mock(AuditLogService.class),
                renderer,new ObjectMapper(),mock(FileObjectRepository.class),mock(LocalFileStorage.class),"a".repeat(40));
        TenantPrincipal principal=new TenantPrincipal(tenant,actor,UserType.STAFF,"Admin",false);

        assertThatThrownBy(()->service.issueBatch(principal,institution,"SEMESTER",semesterId,UUID.randomUUID(),null))
                .isInstanceOf(BusinessRuleViolationException.class).hasMessageContaining("No eligible students");
        verify(jdbc).query(contains("sem.semester_id=?"),any(RowMapper.class),eq(tenant),eq(institution),eq(semesterId));
    }

    @Test
    void publicIdCardVerificationRequiresAValidHmacAndUsesTheStoredQrHash() throws Exception {
        UUID tenant=UUID.randomUUID(),institution=UUID.randomUUID(),profile=UUID.randomUUID(),user=UUID.randomUUID();
        String secret="c16-test-signing-secret-value-which-is-long-enough";
        String payload=String.join("|",tenant.toString(),institution.toString(),"STUDENT",profile.toString(),
                user.toString(),"EDU-12345678","2026-12-01","2027-12-01");
        byte[] payloadBytes=payload.getBytes(StandardCharsets.UTF_8);
        String encoded=Base64.getUrlEncoder().withoutPadding().encodeToString(payloadBytes);
        Mac mac=Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8),"HmacSHA256"));
        String token=encoded+"."+Base64.getUrlEncoder().withoutPadding().encodeToString(mac.doFinal(payloadBytes));
        String hash=HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8)));
        JdbcTemplate jdbc=mock(JdbcTemplate.class);
        PermissionEvaluatorService permissions=mock(PermissionEvaluatorService.class);
        var expected=new IdCardService.PublicVerification(true,"VALID","Asha Rao","Example School",
                "EDU-12345678",LocalDate.parse("2026-12-01"),LocalDate.parse("2027-12-01"));
        doReturn(expected).when(jdbc).query(contains("fn_public_id_card_verify"),any(ResultSetExtractor.class),eq(hash));
        IdCardService service=new IdCardService(jdbc,permissions,mock(AuditLogService.class),
                renderer,new ObjectMapper(),mock(FileObjectRepository.class),mock(LocalFileStorage.class),secret);

        assertThat(service.verifyPublic(token)).isEqualTo(expected);
        verify(jdbc).query(contains("fn_public_id_card_verify"),any(ResultSetExtractor.class),eq(hash));
        assertThat(service.verifyPublic(token.substring(0,token.length()-1)+"x")).isNull();
    }

    @Test
    void pdfRendererCreatesAValidPdfForAConfiguredCard() {
        IdCardRenderer.CardData card = new IdCardRenderer.CardData(
                "EDU-12345678", "Asha Rao", "STU-01", "Example College",
                "2026-11-26", null, "LANDSCAPE", "{\"showQr\":false}");

        byte[] pdf = renderer.toPdf(List.of(card), List.of("signed-token"));

        assertThat(new String(pdf, java.nio.charset.StandardCharsets.US_ASCII)).startsWith("%PDF");
    }
}
