package com.edu360.api.imports;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.edu360.api.institution.*;

@ExtendWith(MockitoExtension.class)
class StudentImportResolverTest {
    @Mock SchoolClassRepository classes;
    @Mock SectionRepository sections;
    @Mock AcademicSessionRepository sessions;
    @Mock ProgramRepository programs;
    @Mock ProgramYearRepository years;
    @Mock SemesterRepository semesters;

    private final UUID tenant = UUID.randomUUID();
    private final UUID institution = UUID.randomUUID();
    private final UUID programId = UUID.randomUUID();
    private final UUID yearId = UUID.randomUUID();
    private final UUID semester1 = UUID.randomUUID();
    private final UUID semester2 = UUID.randomUUID();
    private final UUID sessionId = UUID.randomUUID();
    private StudentImportResolver resolver;

    @BeforeEach void setUp() {
        resolver = new StudentImportResolver(classes, sections, sessions, programs, years, semesters,
                org.mockito.Mockito.mock(com.edu360.api.identity.StudentEnrollmentService.class));
    }

    @Test void collegeRequiresProgramYearOrSemesterInsteadOfGuessing() {
        assertThatThrownBy(() -> resolver.resolveCollege(tenant, institution, "Computer Science", null, null, "A", "2026-27"))
                .isInstanceOf(StudentImportResolver.PlacementException.class)
                .hasMessageContaining("programYear or semester column is missing");
        verifyNoInteractions(programs, years, semesters, sections);
    }

    @Test void collegeResolvesProgramYearSemesterAndSection() {
        arrangeAcademicContext();
        when(programs.findByTenantIdAndInstitutionId(tenant, institution)).thenReturn(List.of(
                Program.builder().programId(programId).tenantId(tenant).institutionId(institution)
                        .programName("Computer Science").status("ACTIVE").build()));
        when(years.findByTenantIdAndProgramIdOrderByYearNumberAsc(tenant, programId)).thenReturn(List.of(
                ProgramYear.builder().programYearId(yearId).programId(programId).tenantId(tenant)
                        .yearNumber((short) 1).label("Year 1").build()));
        when(semesters.findByTenantIdAndProgramYearIdOrderBySemesterNumberAsc(tenant, yearId)).thenReturn(List.of(
                Semester.builder().semesterId(semester1).programYearId(yearId).semesterNumber((short) 1)
                        .label("Semester 1").build()));
        UUID sectionId = UUID.randomUUID();
        when(sections.findByTenantIdAndInstitutionIdAndAcademicSessionId(tenant, institution, sessionId))
                .thenReturn(List.of(Section.builder().sectionId(sectionId).tenantId(tenant)
                        .institutionId(institution).academicSessionId(sessionId).semesterId(semester1)
                        .sectionName("A").status("ACTIVE").build()));

        StudentImportResolver.Placement result = resolver.resolveCollege(tenant, institution,
                "Computer Science", "1", "1", "A", "2026-27");

        assertThat(result.sectionId()).isEqualTo(sectionId);
        assertThat(result.academicSessionId()).isEqualTo(sessionId);
    }

    @Test void duplicateSectionNamesWithinYearRequireSemesterColumn() {
        arrangeAcademicContext();
        when(programs.findByTenantIdAndInstitutionId(tenant, institution)).thenReturn(List.of(
                Program.builder().programId(programId).tenantId(tenant).institutionId(institution)
                        .programName("Computer Science").status("ACTIVE").build()));
        when(years.findByTenantIdAndProgramIdOrderByYearNumberAsc(tenant, programId)).thenReturn(List.of(
                ProgramYear.builder().programYearId(yearId).programId(programId).tenantId(tenant)
                        .yearNumber((short) 1).label("Year 1").build()));
        when(semesters.findByTenantIdAndProgramYearIdOrderBySemesterNumberAsc(tenant, yearId)).thenReturn(List.of(
                Semester.builder().semesterId(semester1).programYearId(yearId).semesterNumber((short) 1).label("Semester 1").build(),
                Semester.builder().semesterId(semester2).programYearId(yearId).semesterNumber((short) 2).label("Semester 2").build()));
        when(sections.findByTenantIdAndInstitutionIdAndAcademicSessionId(tenant, institution, sessionId))
                .thenReturn(List.of(
                        Section.builder().sectionId(UUID.randomUUID()).institutionId(institution).academicSessionId(sessionId)
                                .semesterId(semester1).sectionName("A").status("ACTIVE").build(),
                        Section.builder().sectionId(UUID.randomUUID()).institutionId(institution).academicSessionId(sessionId)
                                .semesterId(semester2).sectionName("A").status("ACTIVE").build()));

        assertThatThrownBy(() -> resolver.resolveCollege(tenant, institution,
                "Computer Science", "1", null, "A", "2026-27"))
                .isInstanceOf(StudentImportResolver.PlacementException.class)
                .hasMessageContaining("Add the semester column");
    }

    @Test
    void usesAYearSharedByTheWholeTenantWhenTheSchoolHasNoneOfItsOwn() throws Exception {
        // A standalone school keeps its year with no institution; the import used to say "no active academic year".
        when(sessions.findByTenantIdAndInstitutionIdOrderByAcademicYearDesc(tenant, institution)).thenReturn(List.of());
        when(sessions.findByTenantIdAndInstitutionIdIsNullOrderByAcademicYearDesc(tenant))
                .thenReturn(List.of(AcademicSession.builder().academicSessionId(sessionId).tenantId(tenant)
                        .sessionLabel("2027-28").academicYear(2027)
                        .startDate(LocalDate.of(2027, 1, 1)).endDate(LocalDate.of(2028, 1, 1))
                        .status("ACTIVE").current(true).build()));
        java.lang.reflect.Method pick = StudentImportResolver.class.getDeclaredMethod("pickSession", UUID.class, UUID.class, String.class);
        pick.setAccessible(true);
        assertThat(((AcademicSession) pick.invoke(resolver, tenant, institution, null)).getAcademicSessionId()).isEqualTo(sessionId);
        assertThat(((AcademicSession) pick.invoke(resolver, tenant, institution, "2027-28")).getAcademicSessionId()).isEqualTo(sessionId);
        // A year that is not open names the years that are.
        assertThatThrownBy(() -> {
            try {
                pick.invoke(resolver, tenant, institution, "2026-27");
            } catch (java.lang.reflect.InvocationTargetException e) {
                throw e.getCause();
            }
        }).hasMessageContaining("Years you can use: 2027-28.");
    }

    private void arrangeAcademicContext() {
        when(sessions.findByTenantIdAndInstitutionIdOrderByAcademicYearDesc(tenant, institution))
                .thenReturn(List.of(AcademicSession.builder().academicSessionId(sessionId).tenantId(tenant)
                        .institutionId(institution).sessionLabel("2026-27").academicYear(2026)
                        .startDate(LocalDate.of(2026, 4, 1)).endDate(LocalDate.of(2027, 3, 31))
                        .status("ACTIVE").current(true).build()));
    }
}
