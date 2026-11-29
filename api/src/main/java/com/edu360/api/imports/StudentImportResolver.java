package com.edu360.api.imports;

import java.util.List;
import java.util.Locale;
import java.util.UUID;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import com.edu360.api.institution.AcademicSession;
import com.edu360.api.institution.AcademicSessionRepository;
import com.edu360.api.institution.SchoolClass;
import com.edu360.api.institution.SchoolClassRepository;
import com.edu360.api.institution.Section;
import com.edu360.api.institution.SectionRepository;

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
            throw new PlacementException("We do not know which school or college these students belong to. Choose the institution at the top of this screen, then check the file again.");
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
                    + "', section '" + nullToDash(sectionName) + "' in " + session.getSessionLabel() + ". Check the spelling in your file against Setup > Academic structure, or add the section there and upload again.");
        }
        if (candidates.size() > 1) {
            throw new PlacementException("More than one section fits this row. Fill both the className and sectionName columns so we know exactly where this student belongs.");
        }
        Section section = candidates.get(0);
        return new Placement(section.getSectionId(), session.getAcademicSessionId());
    }

    private AcademicSession pickSession(UUID tenantId, UUID institutionId, String academicYear) {
        List<AcademicSession> active = sessions
                .findByTenantIdAndInstitutionIdOrderByAcademicYearDesc(tenantId, institutionId).stream()
                .filter(s -> "ACTIVE".equals(s.getStatus())).toList();
        if (active.isEmpty()) {
            throw new PlacementException("There is no active academic year yet, so students cannot be placed. Open Setup > Academic structure, create this year and make it active, then try again.");
        }
        if (notBlank(academicYear)) {
            return active.stream()
                    .filter(s -> same(s.getSessionLabel(), academicYear)
                            || (s.getAcademicYear() != null && String.valueOf(s.getAcademicYear()).equals(academicYear.trim())))
                    .findFirst()
                    .orElseThrow(() -> new PlacementException("Academic year '" + academicYear.trim()
                            + "' is not an active year here. Use the year exactly as it is named in Academic structure (for example 2026-27) or leave the cell empty to use the current year."));
        }
        return active.stream().filter(AcademicSession::isCurrent).findFirst()
                .orElseGet(() -> {
                    if (active.size() == 1) return active.get(0);
                    throw new PlacementException("More than one academic year is active, so we cannot guess. Fill the academicYear column (for example 2026-27).");
                });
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
