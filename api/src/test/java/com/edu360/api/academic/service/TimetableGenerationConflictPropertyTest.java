package com.edu360.api.academic.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class TimetableGenerationConflictPropertyTest {
    @Test
    void generatedPlacementsNeverOverlapForTheSameTeacherOrTeachingGroup() {
        var solver = new TimetableConstraintSolver();
        UUID sectionA = UUID.fromString("10000000-0000-0000-0000-000000000001");
        UUID sectionB = UUID.fromString("10000000-0000-0000-0000-000000000002");
        UUID teacher = UUID.fromString("20000000-0000-0000-0000-000000000001");
        UUID allocationA = UUID.fromString("30000000-0000-0000-0000-000000000001");
        UUID allocationB = UUID.fromString("30000000-0000-0000-0000-000000000002");
        var cellsA = List.of(new TimetableConstraintSolver.Cell(1, 1, "09:00", "10:00"),
                new TimetableConstraintSolver.Cell(1, 2, "09:30", "10:30"),
                new TimetableConstraintSolver.Cell(2, 1, "09:00", "10:00"));
        var cellsB = List.of(new TimetableConstraintSolver.Cell(1, 1, "09:00", "10:00"),
                new TimetableConstraintSolver.Cell(1, 2, "09:30", "10:30"),
                new TimetableConstraintSolver.Cell(2, 1, "09:00", "10:00"));
        var demands = List.of(
                new TimetableConstraintSolver.Demand(allocationA, sectionA, null, teacher,
                        "Mathematics", 1, 1, false, "ANY", null),
                new TimetableConstraintSolver.Demand(allocationB, sectionB, null, teacher,
                        "Science", 1, 1, false, "ANY", null));
        var limits = Map.of(teacher, new TimetableConstraintSolver.TeacherLimit(Set.of(1, 2), Set.of(), 4, 20));

        for (long seed = 1; seed <= 20; seed++) {
            var result = solver.solve(demands, Map.of(allocationA, cellsA, allocationB, cellsB),
                    limits, List.of(), List.of(), List.of(), seed, Duration.ofSeconds(2));
            for (int i = 0; i < result.placements().size(); i++) {
                var a = result.placements().get(i);
                for (int j = i + 1; j < result.placements().size(); j++) {
                    var b = result.placements().get(j);
                    if (a.dayOfWeek() == b.dayOfWeek()) {
                        boolean overlap = a.startTime().compareTo(b.endTime()) < 0
                                && b.startTime().compareTo(a.endTime()) < 0;
                        if (a.teacherId().equals(b.teacherId()) || a.sectionId().equals(b.sectionId())) {
                            assertThat(overlap).as("seed %s", seed).isFalse();
                        }
                    }
                }
            }
        }
    }
}
