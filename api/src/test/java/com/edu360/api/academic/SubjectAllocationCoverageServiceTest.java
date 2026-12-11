package com.edu360.api.academic;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.edu360.api.exception.ResourceNotFoundException;
import com.edu360.api.exception.UnauthorizedException;
import com.edu360.api.institution.OfferingDepartmentResolver;
import com.edu360.api.rbac.PermissionEvaluatorService;
import com.edu360.api.rbac.RbacScope;
import com.edu360.api.rbac.RbacTarget;
import com.edu360.api.rbac.ScopeType;
import com.edu360.api.rbac.UserRoleAssignment;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.jdbc.core.JdbcTemplate;

@ExtendWith(MockitoExtension.class)
class SubjectAllocationCoverageServiceTest {

    @Mock private JdbcTemplate jdbc;
    @Mock private PermissionEvaluatorService permissions;

    private static final UUID TENANT = UUID.randomUUID();
    private static final UUID USER = UUID.randomUUID();
    private static final UUID INSTITUTION = UUID.randomUUID();
    private static final UUID SESSION = UUID.randomUUID();

    private SubjectAllocationCoverageService service() {
        return new SubjectAllocationCoverageService(jdbc, permissions);
    }

    @Test
    void deniedWithoutSubjectAllocateAndNothingIsRead() {
        when(permissions.activeAssignment(any())).thenReturn(Optional.empty());
        doThrow(new UnauthorizedException("no")).when(permissions)
                .authorize(any(), eq("SUBJECT_ALLOCATE"), any(RbacScope.class), eq(RbacTarget.NONE));
        assertThatThrownBy(() -> service().coverage(TENANT, USER, INSTITUTION, null))
                .isInstanceOf(UnauthorizedException.class);
        verifyNoInteractions(jdbc);
    }

    @Test
    void institutionIsRequiredForAnInstitutionOrTenantRole() {
        when(permissions.activeAssignment(any())).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service().coverage(TENANT, USER, null, null))
                .isInstanceOf(IllegalArgumentException.class);
        verifyNoInteractions(jdbc);
    }

    @Test
    void withNoAcademicYearTheListIsEmpty() {
        when(permissions.activeAssignment(any())).thenReturn(Optional.empty());
        when(jdbc.queryForList(anyString(), any(Object[].class))).thenReturn(List.of());
        var result = service().coverage(TENANT, USER, INSTITUTION, null);
        assertThat(result.academicSessionId()).isNull();
        assertThat(result.rows()).isEmpty();
        assertThat(result.slotsNeeded()).isZero();
    }

    @Test
    void anUnknownRequestedYearIsNotFound() {
        when(permissions.activeAssignment(any())).thenReturn(Optional.empty());
        when(jdbc.queryForList(anyString(), any(Object[].class))).thenReturn(List.of());
        assertThatThrownBy(() -> service().coverage(TENANT, USER, INSTITUTION, UUID.randomUUID()))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void slotsAreGroupedWithTheirTeachersAndMissingOnesAreMarked() {
        UUID sectionA = UUID.randomUUID();
        UUID maths = UUID.randomUUID();
        UUID science = UUID.randomUUID();
        when(permissions.activeAssignment(any())).thenReturn(Optional.empty());
        when(jdbc.queryForList(anyString(), any(Object[].class))).thenAnswer(inv -> {
            String sql = inv.getArgument(0);
            if (sql.contains("app.academic_session")) {
                return List.of(Map.of("academic_session_id", SESSION, "session_label", "2026-27"));
            }
            if (SubjectAllocationCoverageService.SLOT_SQL.equals(sql)) {
                return List.of(
                        line(sectionA, maths, "Mathematics", "Priya Nair", true),
                        line(sectionA, maths, "Mathematics", "Ravi Kumar", false),
                        line(sectionA, science, "Science", null, null));
            }
            return List.of();
        });

        var result = service().coverage(TENANT, USER, INSTITUTION, null);

        assertThat(result.sessionLabel()).isEqualTo("2026-27");
        assertThat(result.slotsNeeded()).isEqualTo(2);
        assertThat(result.slotsFilled()).isEqualTo(1);
        var mathsRow = result.rows().get(0);
        assertThat(mathsRow.subjectName()).isEqualTo("Mathematics");
        assertThat(mathsRow.assigned()).isTrue();
        assertThat(mathsRow.teachers()).extracting(SubjectAllocationCoverageResponse.Teacher::fullName)
                .containsExactly("Priya Nair", "Ravi Kumar");
        assertThat(mathsRow.teachers().get(1).teacherActive()).isFalse();
        var scienceRow = result.rows().get(1);
        assertThat(scienceRow.assigned()).isFalse();
        assertThat(scienceRow.teachers()).isEmpty();
        verify(permissions).authorize(any(), eq("SUBJECT_ALLOCATE"), eq(RbacScope.institution(INSTITUTION)), eq(RbacTarget.NONE));
    }

    @Test
    void anHodSeesOnlyTheirOwnDepartmentsOfferings() {
        UUID department = UUID.randomUUID();
        UUID ownOffering = UUID.randomUUID();
        UUID otherOffering = UUID.randomUUID();
        UserRoleAssignment hod = mock(UserRoleAssignment.class);
        when(hod.getScopeType()).thenReturn(ScopeType.DEPARTMENT);
        when(hod.getInstitutionId()).thenReturn(INSTITUTION);
        when(hod.getDepartmentId()).thenReturn(department);
        when(permissions.activeAssignment(any())).thenReturn(Optional.of(hod));
        OfferingDepartmentResolver resolver = mock(OfferingDepartmentResolver.class);
        when(resolver.departmentOf(TENANT, ownOffering)).thenReturn(Optional.of(department));
        when(resolver.departmentOf(TENANT, otherOffering)).thenReturn(Optional.empty());
        when(jdbc.queryForList(anyString(), any(Object[].class))).thenAnswer(inv -> {
            String sql = inv.getArgument(0);
            if (sql.contains("app.academic_session")) {
                return List.of(Map.of("academic_session_id", SESSION, "session_label", "2026-27"));
            }
            if (SubjectAllocationCoverageService.OTHER_SQL.equals(sql)) {
                return List.of(other(ownOffering, "Physics"), other(otherOffering, "History"));
            }
            return List.of();
        });
        var svc = service();
        svc.setOfferingDepartmentResolver(resolver);

        var result = svc.coverage(TENANT, USER, UUID.randomUUID(), null);

        assertThat(result.otherAllocations()).extracting(SubjectAllocationCoverageResponse.OtherAllocation::subjectName)
                .containsExactly("Physics");
    }

    private static Map<String, Object> line(UUID section, UUID offering, String subject, String teacher, Boolean active) {
        Map<String, Object> m = new HashMap<>();
        m.put("section_id", section);
        m.put("section_name", "A");
        m.put("class_id", UUID.randomUUID());
        m.put("class_name", "Grade 5");
        m.put("course_offering_id", offering);
        m.put("subject_id", UUID.randomUUID());
        m.put("subject_code", subject.substring(0, 3).toUpperCase());
        m.put("subject_name", subject);
        if (teacher != null) {
            m.put("subject_allocation_id", UUID.randomUUID());
            m.put("staff_assignment_id", UUID.randomUUID());
            m.put("full_name", teacher);
            m.put("staff_code", "T01");
            m.put("teacher_active", active);
        }
        return m;
    }

    private static Map<String, Object> other(UUID offering, String subject) {
        Map<String, Object> m = new HashMap<>();
        m.put("subject_allocation_id", UUID.randomUUID());
        m.put("course_offering_id", offering);
        m.put("subject_name", subject);
        m.put("full_name", "Someone");
        m.put("teacher_active", true);
        return m;
    }
}
