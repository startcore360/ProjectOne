package com.edu360.api.platformops;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.nio.charset.StandardCharsets;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.jdbc.core.JdbcTemplate;

import com.edu360.api.audit.AuditLogService;
import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.exception.ApiException;
import com.edu360.api.exception.UnauthorizedException;
import com.edu360.api.files.FileStorage;
import com.edu360.api.files.SafeUpload;
import com.edu360.api.identity.UserType;
import com.edu360.api.rbac.PermissionEvaluatorService;
import com.edu360.api.rbac.RbacScope;
import com.edu360.api.tenant.Tenant;
import com.edu360.api.tenant.TenantContext;
import com.edu360.api.tenant.TenantRepository;

/** TPA-28: only the School or College Admin sets the logo, and only of their own tenant. */
class TenantLogoServiceTest {

    private static final byte[] PNG = {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n', 0, 0, 0, 13};

    private final PermissionEvaluatorService permissions = mock(PermissionEvaluatorService.class);
    private final TenantRepository tenants = mock(TenantRepository.class);
    private final FileStorage storage = mock(FileStorage.class);
    private final SafeUpload safeUpload = mock(SafeUpload.class);
    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    private final AuditLogService audit = mock(AuditLogService.class);
    private final TenantLogoService service = new TenantLogoService(permissions, tenants, storage, safeUpload, jdbc, audit);
    private final UUID tenant = UUID.randomUUID();
    private final TenantPrincipal admin = new TenantPrincipal(tenant, UUID.randomUUID(), UserType.STAFF, "Admin", false);
    private MockedStatic<TenantContext> context;

    @BeforeEach
    void schoolAdmin() {
        context = mockStatic(TenantContext.class);
        role("SCHOOL_ADMIN");
        when(permissions.ownScope(any())).thenReturn(RbacScope.tenant());
        when(storage.store(eq(tenant), any(), any())).thenReturn("key");
    }

    @AfterEach
    void close() {
        context.close();
    }

    private void role(String code) {
        context.when(TenantContext::currentActiveRoleCode).thenReturn(code);
    }

    @Test
    void theAdminSavesAndRemovesTheLogo() {
        service.save(admin, PNG);
        verify(safeUpload).requireClean(PNG);
        verify(jdbc).queryForObject(contains("fn_set_own_tenant_logo"), eq(UUID.class), eq(tenant), any(UUID.class), eq("key"), eq("image/png"));
        service.remove(admin);
        verify(jdbc).queryForObject(contains("fn_set_own_tenant_logo"), eq(UUID.class), eq(tenant), isNull(), isNull(), isNull());
        verify(audit, org.mockito.Mockito.times(2)).record(any(com.edu360.api.audit.AuditEntry.class));
    }

    @Test
    void otherRolesAndRolesWithoutTheRightAreRefused() {
        role("SCHOOL_PRINCIPAL");
        assertThatThrownBy(() -> service.save(admin, PNG)).isInstanceOf(UnauthorizedException.class);
        assertThatThrownBy(() -> service.remove(admin)).isInstanceOf(UnauthorizedException.class);
        role("SCHOOL_ADMIN");
        doThrow(new UnauthorizedException("no")).when(permissions).authorize(any(), anyString(), any(), any());
        assertThatThrownBy(() -> service.save(admin, PNG)).isInstanceOf(UnauthorizedException.class);
        verifyNoInteractions(jdbc, storage, audit);
    }

    @Test
    void anAdminOfOneInstitutionChangesTheLogoOnlyWhenTheTenantIsThatInstitution() {
        when(permissions.ownScope(any())).thenReturn(RbacScope.institution(UUID.randomUUID()));
        Tenant row = mock(Tenant.class);
        when(tenants.findById(tenant)).thenReturn(Optional.of(row));
        when(row.getTenantType()).thenReturn("UNIVERSITY_GROUP");
        assertThatThrownBy(() -> service.save(admin, PNG)).isInstanceOf(UnauthorizedException.class);
        when(row.getTenantType()).thenReturn("STANDALONE_SCHOOL");
        service.save(admin, PNG);
        verify(storage).store(eq(tenant), any(), any());
    }

    @Test
    void anSvgOrEmptyOrUnsafeFileIsRefused() {
        byte[] svg = "<svg xmlns=\"http://www.w3.org/2000/svg\"/>".getBytes(StandardCharsets.UTF_8);
        assertThatThrownBy(() -> service.save(admin, svg)).isInstanceOf(ApiException.class).hasMessageContaining("PNG");
        assertThatThrownBy(() -> service.save(admin, new byte[0])).isInstanceOf(ApiException.class);
        doThrow(new IllegalStateException("virus")).when(safeUpload).requireClean(PNG);
        assertThatThrownBy(() -> service.save(admin, PNG)).isInstanceOf(IllegalStateException.class);
        verifyNoInteractions(jdbc, storage);
    }
}
