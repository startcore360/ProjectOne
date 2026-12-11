package com.edu360.api.academic.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class TimetablePartialRegenerationTest {
    @Test
    void regenerationForOneSectionLeavesAnotherSectionsExistingSlotUntouched() {
        var solver = new TimetableConstraintSolver();
        UUID selectedSection = UUID.fromString("10000000-0000-0000-0000-000000000001");
        UUID otherSection = UUID.fromString("10000000-0000-0000-0000-000000000002");
        UUID selectedTeacher = UUID.fromString("20000000-0000-0000-0000-000000000001");
        UUID otherTeacher = UUID.fromString("20000000-0000-0000-0000-000000000002");
        UUID allocation = UUID.fromString("30000000-0000-0000-0000-000000000001");
        var untouched = new TimetableConstraintSolver.Existing(otherSection, null, otherTeacher, null,
                1, 1, "09:00", "10:00");
        var result = solver.solve(List.of(new TimetableConstraintSolver.Demand(allocation, selectedSection,
                        null, selectedTeacher, "Mathematics", 1, 1, false, "ANY", null)),
                Map.of(allocation, List.of(new TimetableConstraintSolver.Cell(1, 1, "09:00", "10:00"),
                        new TimetableConstraintSolver.Cell(2, 1, "09:00", "10:00"))),
                Map.of(selectedTeacher, new TimetableConstraintSolver.TeacherLimit(Set.of(1, 2), Set.of(), 4, 20)),
                List.of(), List.of(), List.of(untouched), 55L, Duration.ofSeconds(2));

        assertThat(result.placements()).hasSize(1);
        assertThat(result.placements().get(0).sectionId()).isEqualTo(selectedSection);
        assertThat(untouched.sectionId()).isEqualTo(otherSection);
        assertThat(untouched.dayOfWeek()).isEqualTo(1);
        assertThat(untouched.periodNo()).isEqualTo(1);
    }
}
