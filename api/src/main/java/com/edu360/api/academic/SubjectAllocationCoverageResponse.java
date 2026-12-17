package com.edu360.api.academic;

import java.util.List;
import java.util.UUID;

/**
 * Which subject in which section has a teacher, and which do not, for one institution and academic year.
 * {@code rows} holds one entry per (active class section x subject offered to that class): the same "slots" the
 * school setup guide counts as "X of Y filled". {@code otherAllocations} holds active allocations that are not one
 * of those slots (a whole offering with no section, an elective group, or a semester section).
 */
public record SubjectAllocationCoverageResponse(
        UUID academicSessionId,
        String sessionLabel,
        int slotsNeeded,
        int slotsFilled,
        List<Row> rows,
        List<OtherAllocation> otherAllocations
) {

    /** One subject in one class section. {@code assigned} is true when at least one active allocation exists. */
    public record Row(
            UUID classId,
            String className,
            UUID sectionId,
            String sectionName,
            UUID courseOfferingId,
            UUID subjectId,
            String subjectCode,
            String subjectName,
            boolean assigned,
            List<Teacher> teachers
    ) {}

    /** The teacher on one active allocation. {@code teacherActive} is false once the staff assignment or employment ended. */
    public record Teacher(
            UUID subjectAllocationId,
            UUID staffAssignmentId,
            String fullName,
            String staffCode,
            boolean teacherActive
    ) {}

    public record OtherAllocation(
            UUID subjectAllocationId,
            UUID courseOfferingId,
            String subjectCode,
            String subjectName,
            String className,
            UUID sectionId,
            String sectionName,
            UUID subjectGroupId,
            Teacher teacher
    ) {}
}
