package com.edu360.api.institution;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.edu360.api.exception.UnauthorizedException;
import com.edu360.api.exception.BusinessRuleViolationException;
import com.edu360.api.institution.dto.ClassTeacherAssignRequest;
import com.edu360.api.rbac.PermissionEvaluatorService;
import com.edu360.api.rbac.RbacPrincipal;
import com.edu360.api.rbac.RbacScope;
import com.edu360.api.rbac.RbacTarget;
import com.edu360.api.time.TenantClock;

@ExtendWith(MockitoExtension.class)
class ClassTeacherAssignmentServiceTest {

    @Mock private SectionRepository sectionRepository;
    @Mock private StaffAssignmentRepository staffAssignmentRepository;
    @Mock private ClassTeacherAssignmentRepository classTeacherAssignmentRepository;
    @Mock private PermissionEvaluatorService permissionEvaluatorService;

    private static final UUID TENANT_ID = UUID.randomUUID();
    private static final UUID USER_ID = UUID.randomUUID();
    private static final UUID INSTITUTION_ID = UUID.randomUUID();
    private static final UUID SECTION_ID = UUID.randomUUID();
    private static final UUID STAFF_ASSIGNMENT_ID = UUID.randomUUID();

    private final RbacPrincipal principal = new RbacPrincipal(TENANT_ID, USER_ID);

    private ClassTeacherAssignmentService service() {
        return new ClassTeacherAssignmentService(
                sectionRepository, staffAssignmentRepository, classTeacherAssignmentRepository, permissionEvaluatorService);
    }

    private Section schoolSection() {
        Section s = new Section();
        s.setSectionId(SECTION_ID);
        s.setTenantId(TENANT_ID);
        s.setInstitutionId(INSTITUTION_ID);
        s.setAcademicSessionId(UUID.randomUUID());
        s.setClassId(UUID.randomUUID());
        s.setSectionName("A");
        s.setStatus("ACTIVE");
        s.setRowVersion(1);
        return s;
    }

    private StaffAssignment staffAssignment(UUID institutionId, String status) {
        StaffAssignment sa = new StaffAssignment();
        sa.setStaffAssignmentId(STAFF_ASSIGNMENT_ID);
        sa.setTenantId(TENANT_ID);
        sa.setInstitutionId(institutionId);
        sa.setDesignation("Teacher");
        sa.setStatus(status);
        sa.setEffectiveFrom(LocalDate.now(TenantClock.DEFAULT_ZONE).minusYears(1));
        return sa;
    }

    @Test
    void assignClassTeacher_allowsWhenAuthorizedAndTargetIsActiveStaffOfThisInstitution() {
        when(sectionRepository.findByTenantIdAndSectionId(TENANT_ID, SECTION_ID)).thenReturn(Optional.of(schoolSection()));
        when(staffAssignmentRepository.findByTenantIdAndStaffAssignmentId(TENANT_ID, STAFF_ASSIGNMENT_ID))
                .thenReturn(Optional.of(staffAssignment(INSTITUTION_ID, "ACTIVE")));
        when(classTeacherAssignmentRepository.findByTenantIdAndSectionIdAndEffectiveToIsNull(TENANT_ID, SECTION_ID))
                .thenReturn(Optional.empty());
        when(sectionRepository.bumpRowVersion(TENANT_ID, SECTION_ID, 1, USER_ID)).thenReturn(1);
        when(classTeacherAssignmentRepository.save(any(ClassTeacherAssignment.class))).thenAnswer(inv -> inv.getArgument(0));

        var response = service().assignClassTeacher(principal, SECTION_ID, "\"1\"", new ClassTeacherAssignRequest(STAFF_ASSIGNMENT_ID));

        assertThat(response.sectionId()).isEqualTo(SECTION_ID);
        assertThat(response.staffAssignmentId()).isEqualTo(STAFF_ASSIGNMENT_ID);
        org.mockito.Mockito.verify(permissionEvaluatorService).authorize(
                principal, "CLASS_TEACHER_ASSIGN", RbacScope.institution(INSTITUTION_ID), RbacTarget.NONE);
    }

    @Test
    void assignClassTeacher_rejectsFutureEffectiveStaffAssignment() {
        when(sectionRepository.findByTenantIdAndSectionId(TENANT_ID, SECTION_ID)).thenReturn(Optional.of(schoolSection()));
        StaffAssignment future = staffAssignment(INSTITUTION_ID, "ACTIVE");
        future.setEffectiveFrom(LocalDate.now(TenantClock.DEFAULT_ZONE).plusDays(1));
        when(staffAssignmentRepository.findByTenantIdAndStaffAssignmentId(TENANT_ID, STAFF_ASSIGNMENT_ID))
                .thenReturn(Optional.of(future));

        assertThatThrownBy(() -> service().assignClassTeacher(principal, SECTION_ID, "\"1\"", new ClassTeacherAssignRequest(STAFF_ASSIGNMENT_ID)))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("not effective");
    }

    @Test
    void assignClassTeacher_endsTheExistingSectionAssignmentBeforeReplacement() {
        when(sectionRepository.findByTenantIdAndSectionId(TENANT_ID, SECTION_ID)).thenReturn(Optional.of(schoolSection()));
        when(staffAssignmentRepository.findByTenantIdAndStaffAssignmentId(TENANT_ID, STAFF_ASSIGNMENT_ID))
                .thenReturn(Optional.of(staffAssignment(INSTITUTION_ID, "ACTIVE")));
        ClassTeacherAssignment current = new ClassTeacherAssignment();
        current.setClassTeacherAssignmentId(UUID.randomUUID());
        current.setTenantId(TENANT_ID);
        current.setInstitutionId(INSTITUTION_ID);
        current.setSectionId(SECTION_ID);
        current.setStaffAssignmentId(UUID.randomUUID());
        current.setEffectiveFrom(LocalDate.now(TenantClock.DEFAULT_ZONE).minusMonths(3));
        when(classTeacherAssignmentRepository.findByTenantIdAndSectionIdAndEffectiveToIsNull(TENANT_ID, SECTION_ID))
                .thenReturn(Optional.of(current));
        when(sectionRepository.bumpRowVersion(TENANT_ID, SECTION_ID, 1, USER_ID)).thenReturn(1);
        when(classTeacherAssignmentRepository.save(any(ClassTeacherAssignment.class))).thenAnswer(inv -> inv.getArgument(0));

        service().assignClassTeacher(principal, SECTION_ID, "\"1\"", new ClassTeacherAssignRequest(STAFF_ASSIGNMENT_ID));

        // Readers count effective_to as a day still held, so the old teacher ends the day before the new one starts.
        assertThat(current.getEffectiveTo()).isEqualTo(LocalDate.now(TenantClock.DEFAULT_ZONE).minusDays(1));
        // EX-26: the old row must reach the database before the new one, or the one-open-row index refuses it.
        org.mockito.InOrder order = org.mockito.Mockito.inOrder(classTeacherAssignmentRepository);
        order.verify(classTeacherAssignmentRepository).saveAndFlush(current);
        order.verify(classTeacherAssignmentRepository).save(any(ClassTeacherAssignment.class));
    }

    private ClassTeacherAssignment openSince(LocalDate from, UUID staffAssignmentId) {
        ClassTeacherAssignment current = new ClassTeacherAssignment();
        current.setClassTeacherAssignmentId(UUID.randomUUID());
        current.setSectionId(SECTION_ID);
        current.setStaffAssignmentId(staffAssignmentId);
        current.setEffectiveFrom(from);
        when(classTeacherAssignmentRepository.findByTenantIdAndSectionIdAndEffectiveToIsNull(TENANT_ID, SECTION_ID))
                .thenReturn(Optional.of(current));
        return current;
    }

    @Test
    void assignClassTeacher_replacesATeacherAssignedTheSameDay() {
        when(sectionRepository.findByTenantIdAndSectionId(TENANT_ID, SECTION_ID)).thenReturn(Optional.of(schoolSection()));
        when(staffAssignmentRepository.findByTenantIdAndStaffAssignmentId(TENANT_ID, STAFF_ASSIGNMENT_ID))
                .thenReturn(Optional.of(staffAssignment(INSTITUTION_ID, "ACTIVE")));
        ClassTeacherAssignment current = openSince(LocalDate.now(TenantClock.DEFAULT_ZONE), UUID.randomUUID());
        when(sectionRepository.bumpRowVersion(TENANT_ID, SECTION_ID, 1, USER_ID)).thenReturn(1);

        service().assignClassTeacher(principal, SECTION_ID, "\"1\"", new ClassTeacherAssignRequest(STAFF_ASSIGNMENT_ID));

        org.mockito.InOrder order = org.mockito.Mockito.inOrder(classTeacherAssignmentRepository);
        order.verify(classTeacherAssignmentRepository).delete(current);
        order.verify(classTeacherAssignmentRepository).flush();
        order.verify(classTeacherAssignmentRepository).save(any(ClassTeacherAssignment.class));
    }

    @Test
    void assignClassTeacher_saysSoWhenTheTeacherIsAlreadyAssigned() {
        when(sectionRepository.findByTenantIdAndSectionId(TENANT_ID, SECTION_ID)).thenReturn(Optional.of(schoolSection()));
        when(staffAssignmentRepository.findByTenantIdAndStaffAssignmentId(TENANT_ID, STAFF_ASSIGNMENT_ID))
                .thenReturn(Optional.of(staffAssignment(INSTITUTION_ID, "ACTIVE")));
        openSince(LocalDate.now(TenantClock.DEFAULT_ZONE).minusDays(5), STAFF_ASSIGNMENT_ID);
        when(sectionRepository.bumpRowVersion(TENANT_ID, SECTION_ID, 1, USER_ID)).thenReturn(1);

        assertThatThrownBy(() -> service().assignClassTeacher(principal, SECTION_ID, "\"1\"", new ClassTeacherAssignRequest(STAFF_ASSIGNMENT_ID)))
                .hasMessageContaining("already the class teacher");
    }

    @Test
    void removeClassTeacher_endsTheAssignmentAndClearsTheSection() {
        when(sectionRepository.findByTenantIdAndSectionId(TENANT_ID, SECTION_ID)).thenReturn(Optional.of(schoolSection()));
        ClassTeacherAssignment current = openSince(LocalDate.now(TenantClock.DEFAULT_ZONE).minusDays(5), STAFF_ASSIGNMENT_ID);
        when(sectionRepository.bumpRowVersion(TENANT_ID, SECTION_ID, 1, USER_ID)).thenReturn(1);
        org.springframework.jdbc.core.JdbcTemplate jdbc = org.mockito.Mockito.mock(org.springframework.jdbc.core.JdbcTemplate.class);
        ClassTeacherAssignmentService service = service();
        service.setJdbc(jdbc);

        service.removeClassTeacher(principal, SECTION_ID, "\"1\"");

        org.mockito.Mockito.verify(permissionEvaluatorService).authorize(
                principal, "CLASS_TEACHER_ASSIGN", RbacScope.institution(INSTITUTION_ID), RbacTarget.NONE);
        assertThat(current.getEffectiveTo()).isEqualTo(LocalDate.now(TenantClock.DEFAULT_ZONE).minusDays(1));
        org.mockito.Mockito.verify(jdbc).update(org.mockito.ArgumentMatchers.contains("class_teacher_user_id=NULL"),
                org.mockito.ArgumentMatchers.<Object>any(), org.mockito.ArgumentMatchers.<Object>any());
    }

    @Test
    void removeClassTeacher_isRefusedWhileMarksWaitForThem() {
        when(sectionRepository.findByTenantIdAndSectionId(TENANT_ID, SECTION_ID)).thenReturn(Optional.of(schoolSection()));
        openSince(LocalDate.now(TenantClock.DEFAULT_ZONE), STAFF_ASSIGNMENT_ID);
        org.springframework.jdbc.core.JdbcTemplate jdbc = org.mockito.Mockito.mock(org.springframework.jdbc.core.JdbcTemplate.class);
        when(jdbc.queryForObject(org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.eq(Integer.class),
                any(Object[].class))).thenReturn(2);
        ClassTeacherAssignmentService service = service();
        service.setJdbc(jdbc);

        assertThatThrownBy(() -> service.removeClassTeacher(principal, SECTION_ID, "\"1\""))
                .hasMessageContaining("Marks are waiting for this class teacher");
        org.mockito.Mockito.verify(classTeacherAssignmentRepository, org.mockito.Mockito.never()).delete(any());
    }

    @Test
    void assignClassTeacher_deniesUnauthorizedCallerBeforeReadingStaffAssignment() {
        when(sectionRepository.findByTenantIdAndSectionId(TENANT_ID, SECTION_ID)).thenReturn(Optional.of(schoolSection()));
        org.mockito.Mockito.doThrow(new UnauthorizedException("denied"))
                .when(permissionEvaluatorService)
                .authorize(principal, "CLASS_TEACHER_ASSIGN", RbacScope.institution(INSTITUTION_ID), RbacTarget.NONE);

        assertThatThrownBy(() -> service().assignClassTeacher(principal, SECTION_ID, "\"1\"", new ClassTeacherAssignRequest(STAFF_ASSIGNMENT_ID)))
                .isInstanceOf(UnauthorizedException.class);

        org.mockito.Mockito.verifyNoInteractions(staffAssignmentRepository, classTeacherAssignmentRepository);
    }

    @Test
    void assignClassTeacher_rejectsACollegeSectionBeforeAnyStaffLookup() {
        Section collegeSection = schoolSection();
        collegeSection.setClassId(null);
        collegeSection.setSemesterId(UUID.randomUUID());
        when(sectionRepository.findByTenantIdAndSectionId(TENANT_ID, SECTION_ID)).thenReturn(Optional.of(collegeSection));

        assertThatThrownBy(() -> service().assignClassTeacher(principal, SECTION_ID, "\"1\"", new ClassTeacherAssignRequest(STAFF_ASSIGNMENT_ID)))
                .isInstanceOf(UnauthorizedException.class)
                .hasMessageContaining("college section");

        org.mockito.Mockito.verifyNoInteractions(permissionEvaluatorService, staffAssignmentRepository);
    }

    @Test
    void assignClassTeacher_rejectsTargetFromADifferentInstitution() {
        when(sectionRepository.findByTenantIdAndSectionId(TENANT_ID, SECTION_ID)).thenReturn(Optional.of(schoolSection()));
        UUID otherInstitution = UUID.randomUUID();
        when(staffAssignmentRepository.findByTenantIdAndStaffAssignmentId(TENANT_ID, STAFF_ASSIGNMENT_ID))
                .thenReturn(Optional.of(staffAssignment(otherInstitution, "ACTIVE")));

        assertThatThrownBy(() -> service().assignClassTeacher(principal, SECTION_ID, "\"1\"", new ClassTeacherAssignRequest(STAFF_ASSIGNMENT_ID)))
                .isInstanceOf(UnauthorizedException.class)
                .hasMessageContaining("does not belong to institution");
    }
}
