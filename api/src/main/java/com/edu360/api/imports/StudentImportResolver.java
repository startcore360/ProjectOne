package com.edu360.api.imports;

import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import com.edu360.api.institution.AcademicSession;
import com.edu360.api.institution.AcademicSessionRepository;
import com.edu360.api.institution.SchoolClass;
import com.edu360.api.institution.SchoolClassRepository;
import com.edu360.api.institution.Section;
import com.edu360.api.institution.SectionRepository;
import com.edu360.api.institution.Program;
import com.edu360.api.institution.ProgramRepository;
import com.edu360.api.institution.ProgramYear;
import com.edu360.api.institution.ProgramYearRepository;
import com.edu360.api.institution.Semester;
import com.edu360.api.institution.SemesterRepository;

import lombok.RequiredArgsConstructor;

/**
 * WHAT: turns the words a school writes in a student file (class "8", section "A", year "2026-27")
 * into the section and academic-session ids the enrolment code needs.
 * WHY: an owner cannot be asked to copy UUIDs into a spreadsheet. Names are what they know.
 * HOW: reads only the given tenant and institution, never guesses. If the words match zero or more
 * than one section the row gets a plain-English error and nothing is created.
 */
@Component
@RequiredArgsConstructor
public class StudentImportResolver {

    private final SchoolClassRepository classes;
    private final SectionRepository sections;
    private final AcademicSessionRepository sessions;
    private final ProgramRepository programs;
    private final ProgramYearRepository programYears;
    private final SemesterRepository semesters;
    private final com.edu360.api.identity.StudentEnrollmentService enrolments;

    public record Placement(UUID sectionId, UUID academicSessionId) {}

    /** Thrown with a message that is safe to show the owner next to the row. */
    public static class PlacementException extends RuntimeException {
        public PlacementException(String message) {
            super(message);
        }
    }

    // noRollbackFor: this joins the import's transaction, and the import catches PlacementException
    // and records it as a row error. Without it Spring marks the whole transaction rollback-only
    // on the first bad row, and the request ends in a 500 instead of a per-row error list.
    @Transactional(readOnly = true, noRollbackFor = PlacementException.class)
    public Placement resolve(UUID tenantId, UUID institutionId, String className, String sectionName,
            String academicYear) {
        if (institutionId == null) {
            throw new PlacementException("We do not know which school or college these students belong to. Choose the institution at the top of this screen, then check the file again. Contact your Tenant Admin if the institution is missing.");
        }
        AcademicSession session = pickSession(tenantId, institutionId, academicYear);
        List<Section> candidates = sections
                .findByTenantIdAndInstitutionIdAndAcademicSessionId(tenantId, institutionId,
                        session.getAcademicSessionId())
                .stream().filter(s -> "ACTIVE".equals(s.getStatus())).toList();

        if (notBlank(className)) {
            SchoolClass schoolClass = classes
                    .findByTenantIdAndInstitutionIdOrderByDisplayOrderAsc(tenantId, institutionId).stream()
                    .filter(c -> same(c.getClassName(), className)).findFirst()
                    .orElseThrow(() -> new PlacementException("Class '" + className.trim()
                            + "' is not set up yet. Open Setup > Academic structure and add this class, then upload this row again. If you do not have access to that page, ask your School Admin."));
            candidates = candidates.stream()
                    .filter(s -> schoolClass.getClassId().equals(s.getClassId())).toList();
        }
        if (notBlank(sectionName)) {
            candidates = candidates.stream().filter(s -> same(s.getSectionName(), sectionName)).toList();
        }
        if (candidates.isEmpty()) {
            throw new PlacementException("No active section matches class '" + nullToDash(className)
                    + "', section '" + nullToDash(sectionName) + "' in " + session.getSessionLabel() + ". Check the spelling in your file against Setup > Academic structure, or add the section there and upload again. Contact your School Admin if the section is missing.");
        }
        if (candidates.size() > 1) {
            throw new PlacementException("More than one section fits this row. Fill both the className and sectionName columns so we know exactly where this student belongs, or ask your School Admin to confirm the placement.");
        }
        Section section = candidates.get(0);
        return new Placement(section.getSectionId(), session.getAcademicSessionId());
    }

    /**
     * College placement resolves Program -> ProgramYear or Semester -> Section. A section
     * name is never treated as globally unique: ambiguous rows identify the missing column.
     */
    @Transactional(readOnly = true, noRollbackFor = PlacementException.class)
    public Placement resolveCollege(UUID tenantId, UUID institutionId, String programName,
            String programYearName, String semesterName, String sectionName, String academicYear) {
        if (institutionId == null) {
            throw new PlacementException("Choose the college at the top of this screen, then upload the file again. Contact your Tenant Admin if the college is missing.");
        }
        if (!notBlank(programName)) {
            throw new PlacementException("The programName column is missing, so we cannot identify the college program. Add the exact program name from Academic structure; contact your College Admin if the program list is incorrect.");
        }
        if (!notBlank(programYearName) && !notBlank(semesterName)) {
            throw new PlacementException("The programYear or semester column is missing, so the student's placement would be ambiguous. Add one of these columns; contact your College Admin if you cannot identify the correct value.");
        }
        if (!notBlank(sectionName)) {
            throw new PlacementException("The sectionName column is missing, so we cannot place the student. Add the exact section name from Academic structure; contact your College Admin if the section is not listed.");
        }
        List<Program> programMatches = programs.findByTenantIdAndInstitutionId(tenantId, institutionId).stream()
                .filter(p -> "ACTIVE".equals(p.getStatus()) && same(p.getProgramName(), programName)).toList();
        if (programMatches.size() != 1) {
            throw new PlacementException(programMatches.isEmpty()
                    ? "Program '" + programName.trim() + "' is not active in this college. Check programName against Academic structure, or ask your College Admin to add it."
                    : "More than one program has this name. Use a distinct programName or ask your College Admin to resolve the duplicate before importing.");
        }
        Program program = programMatches.get(0);
        List<ProgramYear> allYears = programYears.findByTenantIdAndProgramIdOrderByYearNumberAsc(tenantId, program.getProgramId());
        List<ProgramYear> yearMatches = allYears;
        if (notBlank(programYearName)) {
            yearMatches = allYears.stream().filter(y -> same(y.getLabel(), programYearName)
                    || String.valueOf(y.getYearNumber()).equals(programYearName.trim())).toList();
            if (yearMatches.size() != 1) {
                throw new PlacementException("Program year '" + programYearName.trim() + "' does not identify one year in program '" + program.getProgramName() + "'. Check programYear against Academic structure or ask your College Admin to confirm the year.");
            }
        }
        java.util.Set<UUID> selectedYearIds = new java.util.HashSet<>();
        if (notBlank(programYearName)) yearMatches.forEach(y -> selectedYearIds.add(y.getProgramYearId()));
        List<Semester> semesterMatches = new java.util.ArrayList<>();
        if (notBlank(semesterName)) {
            semesterMatches = allYears.stream().flatMap(y -> semesters
                    .findByTenantIdAndProgramYearIdOrderBySemesterNumberAsc(tenantId, y.getProgramYearId()).stream())
                    .filter(s -> same(s.getLabel(), semesterName)
                            || String.valueOf(s.getSemesterNumber()).equals(semesterName.trim()))
                    .filter(s -> !notBlank(programYearName) || selectedYearIds.contains(s.getProgramYearId()))
                    .toList();
            if (semesterMatches.size() != 1) {
                throw new PlacementException("Semester '" + semesterName.trim() + "' does not identify one semester in program '" + program.getProgramName() + "'. Fill programYear as well if semester labels repeat, or ask your College Admin to confirm the correct semester.");
            }
            UUID semesterYearId = semesterMatches.get(0).getProgramYearId();
            yearMatches = allYears.stream().filter(y -> y.getProgramYearId().equals(semesterYearId)).toList();
        }
        if (yearMatches.isEmpty()) {
            throw new PlacementException("No matching program year was found. Check programYear or semester against Academic structure.");
        }
        Set<UUID> allowedSemesterIds = new java.util.HashSet<>();
        if (!semesterMatches.isEmpty()) {
            allowedSemesterIds.add(semesterMatches.get(0).getSemesterId());
        } else {
            yearMatches.forEach(y -> semesters.findByTenantIdAndProgramYearIdOrderBySemesterNumberAsc(tenantId,
                    y.getProgramYearId()).forEach(s -> allowedSemesterIds.add(s.getSemesterId())));
        }
        AcademicSession session = pickSession(tenantId, institutionId, academicYear);
        List<Section> candidates = sections.findByTenantIdAndInstitutionIdAndAcademicSessionId(
                tenantId, institutionId, session.getAcademicSessionId()).stream()
                .filter(s -> "ACTIVE".equals(s.getStatus()) && s.getSemesterId() != null
                        && allowedSemesterIds.contains(s.getSemesterId())
                        && same(s.getSectionName(), sectionName)).toList();
        if (candidates.isEmpty()) {
            throw new PlacementException("No active section '" + sectionName.trim() + "' matches program '" + program.getProgramName()
                    + "' and the selected year or semester. Check programName, programYear, semester and sectionName against Academic structure, or ask your College Admin to confirm the placement.");
        }
        if (candidates.size() > 1) {
            throw new PlacementException("This section name matches more than one semester in the selected program year. Add the semester column so we do not guess, or ask your College Admin to confirm the correct semester.");
        }
        return new Placement(candidates.get(0).getSectionId(), session.getAcademicSessionId());
    }

    private AcademicSession pickSession(UUID tenantId, UUID institutionId, String academicYear) {
        // The institution's own years first; if it has none active, a year shared by the whole tenant
        // (institution_id null) counts too, as everywhere else (timetable, sections). A standalone school keeps its
        // year shared, so looking only at institution years said "no active year" while one was active.
        List<AcademicSession> own = sessions
                .findByTenantIdAndInstitutionIdOrderByAcademicYearDesc(tenantId, institutionId).stream()
                .filter(s -> "ACTIVE".equals(s.getStatus())).toList();
        final List<AcademicSession> active = !own.isEmpty() ? own
                : sessions.findByTenantIdAndInstitutionIdIsNullOrderByAcademicYearDesc(tenantId).stream()
                        .filter(s -> "ACTIVE".equals(s.getStatus())).toList();
        if (active.isEmpty()) {
            throw new PlacementException("There is no active academic year yet, so students cannot be placed. Open Setup > Academic structure, create this year and make it active, then try again. Contact your Institution Admin if you cannot change the academic year.");
        }
        if (notBlank(academicYear)) {
            return active.stream()
                    .filter(s -> same(s.getSessionLabel(), academicYear)
                            || (s.getAcademicYear() != null && String.valueOf(s.getAcademicYear()).equals(academicYear.trim())))
                    .findFirst()
                    .orElseThrow(() -> new PlacementException("Academic year '" + academicYear.trim()
                            + "' is not an active year here. Years you can use: "
                            + String.join(", ", active.stream().map(AcademicSession::getSessionLabel).toList())
                            + ". Change the cell to one of these, or leave it empty to use the current year. Contact your Institution Admin if the correct year is not listed."));
        }
        return active.stream().filter(AcademicSession::isCurrent).findFirst()
                .orElseGet(() -> {
                    if (active.size() == 1) return active.get(0);
                    throw new PlacementException("More than one academic year is active, so we cannot guess. Fill the academicYear column (for example 2026-27), or ask your Institution Admin which year to use.");
                });
    }

    /**
     * What the template should show for this school: the current year and its dates, and a class and section that
     * really exist in it (so the example row passes the check). Generic values when nothing is set up yet.
     */
    @Transactional(readOnly = true, noRollbackFor = PlacementException.class)
    public StudentImportTemplate.Example example(UUID tenantId, UUID institutionId) {
        if (institutionId == null) return StudentImportTemplate.Example.GENERIC;
        AcademicSession year = currentYear(tenantId, institutionId);
        if (year == null) return StudentImportTemplate.Example.GENERIC;
        List<SchoolClass> classList = classes.findByTenantIdAndInstitutionIdOrderByDisplayOrderAsc(tenantId, institutionId)
                .stream().filter(c -> "ACTIVE".equals(c.getStatus())).toList();
        List<Section> yearSections = sections
                .findByTenantIdAndInstitutionIdAndAcademicSessionId(tenantId, institutionId, year.getAcademicSessionId())
                .stream().filter(s -> "ACTIVE".equals(s.getStatus()) && s.getClassId() != null).toList();
        String className = null;
        String sectionName = null;
        for (SchoolClass schoolClass : classList) {
            Section first = yearSections.stream().filter(s -> schoolClass.getClassId().equals(s.getClassId()))
                    .sorted(java.util.Comparator.comparing(Section::getSectionName)).findFirst().orElse(null);
            if (first != null) {
                className = schoolClass.getClassName();
                sectionName = first.getSectionName();
                break;
            }
        }
        List<String> names = classList.stream().map(SchoolClass::getClassName).limit(20).toList();
        return new StudentImportTemplate.Example(year.getSessionLabel(), year.getStartDate(), year.getEndDate(),
                className, sectionName, names);
    }

    /** Why this roll number cannot be used in the section, or null (same rule as the save step). */
    public String rollNumberProblem(UUID tenantId, UUID sectionId, String rollNumber) {
        return enrolments.rollNumberProblem(tenantId, sectionId, rollNumber);
    }

    /** The year an empty academicYear cell would use, or null when none (or more than one) is active. */
    @Transactional(readOnly = true, noRollbackFor = PlacementException.class)
    public AcademicSession currentYear(UUID tenantId, UUID institutionId) {
        try {
            return pickSession(tenantId, institutionId, null);
        } catch (PlacementException ex) {
            return null;
        }
    }

    /**
     * The admission date must fall inside the academic year the student joins (the same rule
     * StudentCreationService enforces). Checked while the file is validated, so the owner sees it
     * before the import starts instead of after it fails. An empty or badly written date is left to
     * the other checks.
     */
    @Transactional(readOnly = true, noRollbackFor = PlacementException.class)
    public void checkAdmissionDate(UUID tenantId, UUID academicSessionId, String admissionDate) {
        if (!notBlank(admissionDate) || academicSessionId == null) return;
        java.time.LocalDate date;
        try {
            date = java.time.LocalDate.parse(admissionDate.trim());
        } catch (java.time.format.DateTimeParseException ex) {
            return;
        }
        sessions.findByTenantIdAndAcademicSessionId(tenantId, academicSessionId).ifPresent(session -> {
            String problem = admissionDateProblem(date, session);
            if (problem != null) throw new PlacementException(problem);
        });
    }

    /** A plain message when the date is outside the year, or null when it fits. */
    public static String admissionDateProblem(java.time.LocalDate date, AcademicSession session) {
        if (date == null || session.getStartDate() == null || session.getEndDate() == null) return null;
        if (!date.isBefore(session.getStartDate()) && !date.isAfter(session.getEndDate())) return null;
        java.time.format.DateTimeFormatter shown = java.time.format.DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH);
        return "Admission date " + date + " is outside the academic year " + session.getSessionLabel()
                + ", which runs from " + session.getStartDate().format(shown) + " to " + session.getEndDate().format(shown)
                + ". Change the date to one inside this year"
                + (admissionDateProblemToday(session) ? "" : ", or leave it empty to use today's date")
                + ". Contact your Institution Admin if the year dates are wrong.";
    }

    private static boolean admissionDateProblemToday(AcademicSession session) {
        java.time.LocalDate today = java.time.LocalDate.now();
        return today.isBefore(session.getStartDate()) || today.isAfter(session.getEndDate());
    }

    private static boolean notBlank(String v) {
        return v != null && !v.isBlank();
    }

    private static boolean same(String a, String b) {
        return a != null && b != null && a.trim().toLowerCase(Locale.ROOT).equals(b.trim().toLowerCase(Locale.ROOT));
    }

    private static String nullToDash(String v) {
        return notBlank(v) ? v.trim() : "-";
    }
}
