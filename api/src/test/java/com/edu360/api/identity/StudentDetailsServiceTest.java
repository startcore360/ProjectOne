package com.edu360.api.identity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.edu360.api.audit.AuditEntry;
import com.edu360.api.audit.AuditEventType;
import com.edu360.api.audit.AuditLogService;
import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.rbac.PermissionEvaluatorService;

@ExtendWith(MockitoExtension.class)
class StudentDetailsServiceTest {
    @Mock StudentProfileRepository students;
    @Mock PermissionEvaluatorService permissions;
    @Mock AuditLogService audit;
    private final UUID tenant = UUID.randomUUID();
    private final UUID institution = UUID.randomUUID();
    private final UUID studentId = UUID.randomUUID();
    private final UUID userId = UUID.randomUUID();
    private final TenantPrincipal actor = new TenantPrincipal(tenant, userId, UserType.STAFF, "Registrar", false);
    private StudentDetailsService service;

    @BeforeEach void setUp() { service = new StudentDetailsService(students, permissions, audit); }

    @Test void directoryProjectionDoesNotContainSensitiveFields() {
        StudentProfile profile = student();
        when(students.findByTenantIdAndInstitutionIdOrderByStudentCodeAsc(tenant, institution))
                .thenReturn(java.util.List.of(profile));

        var result = service.directory(tenant, institution, actor);

        assertThat(result).hasSize(1);
        assertThat(result.get(0).admissionNumber()).isEqualTo("ADM-01");
        assertThat(result.get(0).toString()).doesNotContain("B+", "Peanuts", "Medical detail", "OBC");
        verify(permissions).authorize(any(), eq("STUDENT_SEARCH"), any(), any());
    }

    @Test void everySensitiveDetailReadWritesAHighSensitivityAuditEvent() {
        when(students.findById(studentId)).thenReturn(Optional.of(student()));

        var result = service.sensitiveDetails(tenant, studentId, actor);

        assertThat(result.bloodGroup()).isEqualTo("B+");
        assertThat(result.nationalIdLast4()).isEqualTo("4821");
        verify(audit).record(argThat((AuditEntry entry) ->
                entry.eventType() == AuditEventType.SENSITIVE_VIEW
                        && "STUDENT_SEARCH".equals(entry.actionCode())
                        && "H".equals(entry.sensitivityClass())
                        && "SENSITIVE_DETAILS".equals(entry.newValues().get("viewed_section"))));
    }

    private StudentProfile student() {
        StudentProfile profile = new StudentProfile();
        profile.setStudentProfileId(studentId); profile.setTenantId(tenant); profile.setInstitutionId(institution);
        profile.setUserAccountId(userId); profile.setStudentCode("ADM-01"); profile.setStatus("ACTIVE");
        profile.setFullName("Student Name");
        profile.setBloodGroup("B+");
        profile.setAllergies("Peanuts");
        profile.setMedicalNote("Medical detail");
        profile.setCategory("OBC");
        profile.setNationalIdLast4("4821");
        return profile;
    }
}
