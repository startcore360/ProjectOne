package com.edu360.api.document;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.UUID;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import com.edu360.api.audit.AuditLogService;
import com.edu360.api.document.service.IdCardRenderer;
import com.edu360.api.document.service.IdCardService;
import com.edu360.api.files.FileObjectRepository;
import com.edu360.api.files.LocalFileStorage;
import com.edu360.api.rbac.PermissionEvaluatorService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.ResultSetExtractor;

class IdCardPublicVerificationTest {
    private static final String SECRET = "c16-test-signing-secret-with-at-least-32-characters";
    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    private final IdCardService service = new IdCardService(jdbc,
            mock(PermissionEvaluatorService.class), mock(AuditLogService.class),
            mock(IdCardRenderer.class), new ObjectMapper(), mock(FileObjectRepository.class),
            mock(LocalFileStorage.class), SECRET);

    @Test
    void rejectsMalformedOrTamperedQrTokensBeforeDatabaseLookup() {
        assertThat(service.verifyPublic("not-a-signed-token")).isNull();
        verify(jdbc, never()).query(anyString(), any(ResultSetExtractor.class), any(Object[].class));
    }

    @Test
    void verifiesSignatureBeforeCallingTheExistingPublicVerificationFunction() throws Exception {
        String payload = String.join("|", UUID.randomUUID().toString(), UUID.randomUUID().toString(),
                "STUDENT", UUID.randomUUID().toString(), UUID.randomUUID().toString(),
                "EDU-12345678", "2026-12-01", "2027-12-01");
        byte[] bytes = payload.getBytes(StandardCharsets.UTF_8);
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(SECRET.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes) + "."
                + Base64.getUrlEncoder().withoutPadding().encodeToString(mac.doFinal(bytes));

        service.verifyPublic(token);

        verify(jdbc).query(anyString(), any(ResultSetExtractor.class), any(Object[].class));
    }
}
