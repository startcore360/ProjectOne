package com.edu360.api.institution;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.jdbc.core.JdbcTemplate;

import com.edu360.api.exception.UnauthorizedException;
import com.edu360.api.rbac.PermissionEvaluatorService;
import com.edu360.api.rbac.RbacPrincipal;
import com.edu360.api.rbac.RbacScope;
import com.edu360.api.rbac.RbacTarget;

@ExtendWith(MockitoExtension.class)
class SetupStatusServiceTest {

    @Mock private JdbcTemplate jdbc;
    @Mock private PermissionEvaluatorService permissions;

    private static final UUID TENANT = UUID.randomUUID();
    private static final UUID INSTITUTION = UUID.randomUUID();
    private final RbacPrincipal principal = new RbacPrincipal(TENANT, UUID.randomUUID());

    @Test
    void deniedWithoutStructureManageAndNothingIsRead() {
        doThrow(new UnauthorizedException("no")).when(permissions)
                .authorize(any(), eq("STRUCTURE_MANAGE"), any(RbacScope.class), eq(RbacTarget.NONE));
        assertThatThrownBy(() -> new SetupStatusService(jdbc, permissions).status(principal, INSTITUTION))
                .isInstanceOf(UnauthorizedException.class);
        verifyNoInteractions(jdbc);
    }

    @Test
    void withNoAcademicYearOnlyTheBasicCountsAreReturned() {
        when(jdbc.queryForList(anyString(), any(Object[].class))).thenReturn(List.of());
        when(jdbc.queryForObject(anyString(), eq(Integer.class), any(Object[].class))).thenReturn(0);
        var status = new SetupStatusService(jdbc, permissions).status(principal, INSTITUTION);
        assertThat(status.academicSessionId()).isNull();
        assertThat(status.sections()).isZero();
        assertThat(status.timetableSlots()).isZero();
        // weekly off is not tied to a year, so it is counted even before the first academic year exists
        assertThat(status.weeklyOffRules()).isZero();
    }

    @Test
    void countsAreReadForTheCurrentSession() {
        UUID session = UUID.randomUUID();
        when(jdbc.queryForList(anyString(), any(Object[].class)))
                .thenReturn(List.of(Map.of("academic_session_id", session, "session_label", "2026-27")));
        when(jdbc.queryForObject(anyString(), eq(Integer.class), any(Object[].class))).thenReturn(4);
        var status = new SetupStatusService(jdbc, permissions).status(principal, INSTITUTION);
        assertThat(status.academicSessionId()).isEqualTo(session);
        assertThat(status.sessionLabel()).isEqualTo("2026-27");
        assertThat(status.classes()).isEqualTo(4);
        assertThat(status.teacherSlotsNeeded()).isEqualTo(4);
        assertThat(status.bellSchedules()).isEqualTo(4);
        assertThat(status.weeklyOffRules()).isEqualTo(4);
        // school: every college count stays 0
        assertThat(status.departments()).isZero();
        assertThat(status.departmentsWithHod()).isZero();
        assertThat(status.programs()).isZero();
        assertThat(status.programYears()).isZero();
        assertThat(status.semesters()).isZero();
        assertThat(status.semesterSections()).isZero();
        assertThat(status.semesterCourses()).isZero();
        assertThat(status.semestersWithCourses()).isZero();
        assertThat(status.facultySlotsNeeded()).isZero();
        assertThat(status.facultySlotsFilled()).isZero();
        assertThat(status.mentorsSet()).isZero();
    }

    @Test
    void collegeReturnsCollegeCountsAndKeepsSchoolFields() {
        UUID session = UUID.randomUUID();
        when(jdbc.queryForList(anyString(), eq(String.class), any(Object[].class))).thenReturn(List.of("COLLEGE"));
        when(jdbc.queryForList(anyString(), any(Object[].class)))
                .thenReturn(List.of(Map.of("academic_session_id", session, "session_label", "2026-27")));
        when(jdbc.queryForObject(anyString(), eq(Integer.class), any(Object[].class))).thenReturn(3);
        var status = new SetupStatusService(jdbc, permissions).status(principal, INSTITUTION);
        assertThat(status.classes()).isEqualTo(3);
        assertThat(status.departments()).isEqualTo(3);
        assertThat(status.departmentsWithHod()).isEqualTo(3);
        assertThat(status.programs()).isEqualTo(3);
        assertThat(status.programYears()).isEqualTo(3);
        assertThat(status.semesters()).isEqualTo(3);
        assertThat(status.semesterSections()).isEqualTo(3);
        assertThat(status.semesterCourses()).isEqualTo(3);
        assertThat(status.semestersWithCourses()).isEqualTo(3);
        assertThat(status.facultySlotsNeeded()).isEqualTo(3);
        assertThat(status.facultySlotsFilled()).isEqualTo(3);
        assertThat(status.mentorsSet()).isEqualTo(3);
    }

    @Test
    void collegeWithoutSessionStillCountsStructure() {
        when(jdbc.queryForList(anyString(), eq(String.class), any(Object[].class))).thenReturn(List.of("COLLEGE"));
        when(jdbc.queryForList(anyString(), any(Object[].class))).thenReturn(List.of());
        when(jdbc.queryForObject(anyString(), eq(Integer.class), any(Object[].class))).thenReturn(2);
        var status = new SetupStatusService(jdbc, permissions).status(principal, INSTITUTION);
        assertThat(status.departments()).isEqualTo(2);
        assertThat(status.semesters()).isEqualTo(2);
        assertThat(status.semesterSections()).isZero();
        assertThat(status.mentorsSet()).isZero();
    }
}
