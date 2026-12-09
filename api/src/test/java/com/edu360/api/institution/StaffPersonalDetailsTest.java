package com.edu360.api.institution;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.util.ReflectionTestUtils;
import com.edu360.api.audit.AuditLogService;
import com.edu360.api.audit.AuditEntry;
import com.edu360.api.rbac.PermissionEvaluatorService;
import com.edu360.api.rbac.RbacPrincipal;
import com.edu360.api.rbac.RbacScope;
import com.edu360.api.rbac.RbacTarget;
import com.edu360.api.rbac.ScopeType;
import com.edu360.api.rbac.UserRoleAssignment;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import org.springframework.jdbc.core.RowMapper;
import com.edu360.api.exception.BusinessRuleViolationException;

/** Staff personal details: STAFF_RECORD_MANAGE only, audited on read, version-checked and validated on save. */
class StaffPersonalDetailsTest {
    private final UUID tenantId = UUID.randomUUID();
    private final UUID staffId = UUID.randomUUID();
    private final RbacPrincipal actor = new RbacPrincipal(tenantId, UUID.randomUUID());
    private final PermissionEvaluatorService permissions = mock(PermissionEvaluatorService.class);
    private final AuditLogService audit = mock(AuditLogService.class);
    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    private StaffDirectoryService service;

    private static StaffPersonalDetails details(String emergencyName, String emergencyMobile, LocalDate dob) {
        return new StaffPersonalDetails(dob, "FEMALE", "O+", null, null, null, null, null, "12 MG Road", null,
                "Bengaluru", "Karnataka", "560001", "IN", "1234", emergencyName, "Spouse", emergencyMobile, null, null, 3);
    }

    @org.junit.jupiter.api.BeforeEach
    void setUp() {
        StaffProfileRepository profiles = mock(StaffProfileRepository.class);
        StaffProfile profile = new StaffProfile();
        profile.setFullName("Asha Rao");
        when(profiles.findByIdTenantIdAndIdStaffProfileId(tenantId, staffId)).thenReturn(Optional.of(profile));
        UserRoleAssignment active = mock(UserRoleAssignment.class);
        when(active.getScopeType()).thenReturn(ScopeType.TENANT);
        when(permissions.activeAssignment(actor)).thenReturn(Optional.of(active));
        service = new StaffDirectoryService(profiles, mock(StaffAssignmentRepository.class),
                mock(StaffServiceRecordRepository.class), mock(StaffDocumentRepository.class),
                mock(InstitutionRepository.class), mock(DepartmentRepository.class),
                mock(InstitutionIdFormatService.class), permissions, audit, jdbc);
        ReflectionTestUtils.setField(service, "entityManager", mock(EntityManager.class));
        when(jdbc.queryForObject(anyString(), org.mockito.ArgumentMatchers.<RowMapper<StaffPersonalDetails>>any(), any(), any()))
                .thenReturn(details("Ravi Rao", "+919876511111", LocalDate.of(1988, 4, 21)));
    }

    @Test
    void readingNeedsManagePermissionAndIsAudited() {
        assertThat(service.personalDetails(actor, staffId).city()).isEqualTo("Bengaluru");
        verify(permissions).authorize(actor, "STAFF_RECORD_MANAGE", RbacScope.tenant(), RbacTarget.NONE);
        verify(audit).record(any(AuditEntry.class));
    }

    @Test
    void savesWithTheVersionCheck() {
        when(jdbc.update(anyString(), any(Object[].class))).thenReturn(1);
        service.updatePersonalDetails(actor, staffId, "\"3\"", details("Ravi Rao", "+919876511111", LocalDate.of(1988, 4, 21)));
        verify(permissions).authorize(actor, "STAFF_RECORD_MANAGE", RbacScope.tenant(), RbacTarget.NONE);
    }

    @Test
    void aStaleVersionIsRefused() {
        when(jdbc.update(anyString(), any(Object[].class))).thenReturn(0);
        assertThatThrownBy(() -> service.updatePersonalDetails(actor, staffId, "\"2\"",
                details("Ravi Rao", "+919876511111", LocalDate.of(1988, 4, 21))))
                .isInstanceOf(BusinessRuleViolationException.class).hasMessageContaining("changed");
    }

    @Test
    void anEmergencyMobileNeedsAName_andAnImpossibleBirthDateIsRefused() {
        assertThatThrownBy(() -> service.updatePersonalDetails(actor, staffId, "\"3\"",
                details("", "+919876511111", null))).hasMessageContaining("emergency contact's name");
        assertThatThrownBy(() -> service.updatePersonalDetails(actor, staffId, "\"3\"",
                details("Ravi Rao", null, LocalDate.now().minusYears(5)))).hasMessageContaining("date of birth");
        verify(jdbc, never()).update(anyString(), any(Object[].class));
    }
}
