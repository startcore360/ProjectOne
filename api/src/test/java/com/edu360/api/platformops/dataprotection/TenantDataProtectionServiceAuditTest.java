package com.edu360.api.platformops.dataprotection;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.edu360.api.files.FileStorage;
import com.edu360.api.platform.PlatformUserRepository;
import com.edu360.api.platformops.PlatformNotificationService;
import com.edu360.api.platformops.role.PlatformAuditWriter;
import com.edu360.api.tenant.TenantRepository;

/** platform.audit_outbox.entity_id is NOT NULL, so history views must be audited with an id. */
class TenantDataProtectionServiceAuditTest {
    @Test
    void historyViewsAreAuditedAgainstTheTenant() {
        PlatformAuditWriter audit = mock(PlatformAuditWriter.class);
        TenantDataProtectionService service = new TenantDataProtectionService(mock(ExportRequestRepository.class),
                mock(DeletionRequestRepository.class), mock(TenantRepository.class),
                mock(PlatformUserRepository.class), mock(PlatformNotificationService.class), audit,
                mock(FileStorage.class));
        UUID tenant = UUID.randomUUID();

        service.listExports(tenant);
        service.listDeletions(tenant);

        verify(audit).recordSystem(eq(tenant), eq("TENANT_EXPORT_HISTORY_VIEWED"), anyString(), anyString(),
                eq("TENANT"), eq(tenant), anyString(), any());
        verify(audit).recordSystem(eq(tenant), eq("TENANT_DELETION_HISTORY_VIEWED"), anyString(), anyString(),
                eq("TENANT"), eq(tenant), anyString(), any());
    }
}
