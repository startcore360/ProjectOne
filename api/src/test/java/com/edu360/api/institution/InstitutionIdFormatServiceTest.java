package com.edu360.api.institution;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

import com.edu360.api.audit.AuditLogService;
import com.edu360.api.exception.DuplicateResourceException;
import com.edu360.api.identity.StudentProfileRepository;
import com.edu360.api.rbac.PermissionEvaluatorService;

class InstitutionIdFormatServiceTest {
    @Test
    void acceptsUniqueHrSuppliedStaffCodeAfterNormalization() {
        UUID tenantId = UUID.randomUUID();
        UUID institutionId = UUID.randomUUID();
        StaffProfileRepository staff = mock(StaffProfileRepository.class);
        when(staff.existsByIdTenantIdAndStaffCode(tenantId, "HR-2026-01")).thenReturn(false);
        InstitutionIdFormatService service = new InstitutionIdFormatService(mock(JdbcTemplate.class),
                mock(InstitutionRepository.class), mock(PermissionEvaluatorService.class),
                mock(AuditLogService.class), mock(StudentProfileRepository.class), staff);

        assertThat(service.resolveStaffCode(tenantId, institutionId, "  hr-2026-01  ", 2026))
                .isEqualTo("HR-2026-01");
    }

    @Test
    void rejectsDuplicateHrSuppliedStaffCodeWithinTenant() {
        UUID tenantId = UUID.randomUUID();
        UUID institutionId = UUID.randomUUID();
        StaffProfileRepository staff = mock(StaffProfileRepository.class);
        when(staff.existsByIdTenantIdAndStaffCode(tenantId, "HR-2026-01")).thenReturn(true);
        InstitutionIdFormatService service = new InstitutionIdFormatService(mock(JdbcTemplate.class),
                mock(InstitutionRepository.class), mock(PermissionEvaluatorService.class),
                mock(AuditLogService.class), mock(StudentProfileRepository.class), staff);

        assertThatThrownBy(() -> service.resolveStaffCode(tenantId, institutionId, "hr-2026-01", 2026))
                .isInstanceOf(DuplicateResourceException.class)
                .hasMessageContaining("already used");
    }

    @Test
    void startsTheDefaultStaffFormatWhenNoCodeAndNoFormatExist() {
        UUID tenantId = UUID.randomUUID();
        UUID institutionId = UUID.randomUUID();
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        StaffProfileRepository staff = mock(StaffProfileRepository.class);
        InstitutionIdFormatService service = new InstitutionIdFormatService(jdbc,
                mock(InstitutionRepository.class), mock(PermissionEvaluatorService.class),
                mock(AuditLogService.class), mock(StudentProfileRepository.class), staff);

        // The mock database inserts no row (no such institution), so the lookup ends in "not found" - but only
        // after the default staff format was requested, which is what the staff form relies on.
        assertThatThrownBy(() -> service.resolveStaffCode(tenantId, institutionId, null, 2026))
                .isInstanceOf(com.edu360.api.exception.ResourceNotFoundException.class);
        org.mockito.Mockito.verify(jdbc).update(org.mockito.ArgumentMatchers.contains("INSERT INTO app.staff_code_sequence"),
                org.mockito.ArgumentMatchers.any(Object[].class));
        verifyNoInteractions(staff);
    }

    @Test
    void schoolAdminStaffFormatIsAuthorizedByStaffRecordManageAndNeedsAReasonOnceInUse() {
        UUID tenantId = UUID.randomUUID();
        UUID institutionId = UUID.randomUUID();
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        InstitutionRepository institutions = mock(InstitutionRepository.class);
        PermissionEvaluatorService permissions = mock(PermissionEvaluatorService.class);
        com.edu360.api.rbac.RbacPrincipal actor = new com.edu360.api.rbac.RbacPrincipal(tenantId, UUID.randomUUID());
        when(institutions.findByIdTenantIdAndIdInstitutionId(tenantId, institutionId))
                .thenReturn(java.util.Optional.of(mock(com.edu360.api.institution.Institution.class)));
        when(jdbc.queryForObject(org.mockito.ArgumentMatchers.contains("institution_code_format_locked"),
                org.mockito.ArgumentMatchers.eq(Boolean.class), org.mockito.ArgumentMatchers.any(Object[].class)))
                .thenReturn(true);
        InstitutionIdFormatService service = new InstitutionIdFormatService(jdbc, institutions, permissions,
                mock(AuditLogService.class), mock(StudentProfileRepository.class), mock(StaffProfileRepository.class));

        assertThatThrownBy(() -> service.setStaffFormat(actor, institutionId, "{INST}-ST-{YY}-{SEQ:4}", null))
                .hasMessageContaining("already in use");
        org.mockito.Mockito.verify(permissions).authorize(org.mockito.ArgumentMatchers.eq(actor),
                org.mockito.ArgumentMatchers.eq("STAFF_RECORD_MANAGE"), org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.any());
    }

    @Test
    void makesAStaffIdOnTheFirstTryForATwentyCharacterInstitutionCode() {
        UUID tenantId = UUID.randomUUID();
        UUID institutionId = UUID.randomUUID();
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        InstitutionRepository institutions = mock(InstitutionRepository.class);
        Institution school = mock(Institution.class);
        when(school.getInstitutionCode()).thenReturn("SESHADRIPURAM-INSTIT");
        when(institutions.findByIdTenantIdAndIdInstitutionId(tenantId, institutionId)).thenReturn(java.util.Optional.of(school));
        when(jdbc.update(org.mockito.ArgumentMatchers.contains("INSERT INTO app.staff_code_sequence"),
                org.mockito.ArgumentMatchers.any(Object[].class))).thenReturn(1);
        when(jdbc.queryForObject(org.mockito.ArgumentMatchers.contains("next_institution_code_value"),
                org.mockito.ArgumentMatchers.eq(Long.class), org.mockito.ArgumentMatchers.any(Object[].class))).thenReturn(1L);
        InstitutionIdFormatService service = new InstitutionIdFormatService(jdbc, institutions,
                mock(PermissionEvaluatorService.class), mock(AuditLogService.class), mock(StudentProfileRepository.class),
                mock(StaffProfileRepository.class));

        assertThat(service.resolveStaffCode(tenantId, institutionId, null, 2026)).isEqualTo("SESHADRIPURAM-INSTI-ST-26-0001");
        org.mockito.Mockito.verify(jdbc, org.mockito.Mockito.times(1)).queryForObject(
                org.mockito.ArgumentMatchers.contains("next_institution_code_value"),
                org.mockito.ArgumentMatchers.eq(Long.class), org.mockito.ArgumentMatchers.any(Object[].class));
    }
}
