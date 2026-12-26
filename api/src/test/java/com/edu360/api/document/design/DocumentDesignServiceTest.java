package com.edu360.api.document.design;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.exception.ResourceNotFoundException;
import com.edu360.api.exception.UnauthorizedException;
import com.edu360.api.files.FileScanner;
import com.edu360.api.files.SafeUpload;
import com.edu360.api.files.SafeUploadTest;
import com.edu360.api.identity.UserType;
import com.edu360.api.rbac.PermissionEvaluatorService;
import com.edu360.api.security.RateLimitService;

/** The "check only" address for uploaded designs, and trying a design with a real person. */
class DocumentDesignServiceTest {
    private static final String VIRUS_TEST = "X5O!P%@AP[4\\PZX54(P^)7CC)7}$" + "EICAR-STANDARD-ANTIVIRUS-TEST-FILE!$H+H*";
    private final UUID tenant = UUID.randomUUID(), school = UUID.randomUUID(), student = UUID.randomUUID();
    private final TenantPrincipal principal = new TenantPrincipal(tenant, UUID.randomUUID(), UserType.STAFF, "Admin", false);
    private final PermissionEvaluatorService permissions = mock(PermissionEvaluatorService.class);
    private final DocumentDataReader reader = mock(DocumentDataReader.class);
    private boolean scannerWorks = true;
    private final SafeUpload upload = new SafeUpload(content -> !scannerWorks ? FileScanner.ScanResult.PENDING
            : new String(content).contains(VIRUS_TEST) ? FileScanner.ScanResult.INFECTED : FileScanner.ScanResult.CLEAN);
    private final DocumentDesignService service = new DocumentDesignService(permissions, new DocumentPrinter(), reader, upload, mock(RateLimitService.class));

    private String check(byte[] content) { return service.checkFile(principal, school, "ID_CARD", content, "ip").kind(); }

    @Test
    void tellsHtmlAndPicturesApartByWhatIsInside() {
        assertThat(check("\uFEFF<!-- my card --> <!DOCTYPE html><html><body>{{fullName}}</body></html>".getBytes())).isEqualTo("HTML");
        assertThat(check("<div class=card>{{fullName}}</div>".getBytes())).isEqualTo("HTML");
        assertThat(check(SafeUploadTest.jpeg(200, 300))).isEqualTo("PICTURE");
        assertThatThrownBy(() -> check(new byte[] {'M', 'Z', 0, 0, 1})).hasMessageContaining("not a picture");
        assertThatThrownBy(() -> check("just words".getBytes())).hasMessageContaining("not a picture");
        assertThatThrownBy(() -> check(("<html>" + " ".repeat(3 * 1024 * 1024)).getBytes())).hasMessageContaining("too big");
    }

    @Test
    void refusesAVirusAndAScannerThatDoesNotAnswer() {
        assertThatThrownBy(() -> check(("<html>" + VIRUS_TEST).getBytes())).hasMessageContaining("not safe");
        assertThatThrownBy(() -> check(VIRUS_TEST.getBytes())).hasMessageContaining("not safe");
        scannerWorks = false;
        assertThatThrownBy(() -> check("<html></html>".getBytes())).hasMessageContaining("not available");
        assertThatThrownBy(() -> check(SafeUploadTest.jpeg(20, 30))).hasMessageContaining("not available");
    }

    private String nameOnPreview() {
        String design = "{\"version\":2,\"page\":{\"width\":54,\"height\":85.6},\"front\":{\"elements\":[{\"id\":\"e1\",\"type\":\"TEXT\",\"x\":2,\"y\":5,\"w\":50,\"h\":6,\"text\":\"{{fullName}} {{cardNumber}}\"}]}}";
        return service.preview(principal, school, "ID_CARD", "STUDENT", null, null, design, "NORMAL", student).toString();
    }

    @Test
    void aRealPersonNeedsTheIssuePermissionAndTheSameSchool() {
        when(reader.institution(any(), any())).thenReturn(Map.of("institutionName", "Sunrise"));
        when(reader.webAddress(any(), any())).thenReturn("https://x.test/verify");
        when(reader.student(tenant, student)).thenReturn(Map.of("fullName", "Ravi Rao"));
        assertThatThrownBy(this::nameOnPreview).isInstanceOf(ResourceNotFoundException.class);
        verify(reader, never()).student(any(), any());

        when(reader.belongs(tenant, school, false, student)).thenReturn(true);
        assertThat(nameOnPreview()).isNotEmpty();
        verify(reader).student(tenant, student);

        doThrow(new UnauthorizedException("no")).when(permissions).authorize(any(), eq("ID_CARD_ISSUE"), any(), any());
        assertThatThrownBy(this::nameOnPreview).isInstanceOf(UnauthorizedException.class);
        verify(reader, org.mockito.Mockito.times(2)).belongs(any(), any(), anyBoolean(), any());
    }
}
