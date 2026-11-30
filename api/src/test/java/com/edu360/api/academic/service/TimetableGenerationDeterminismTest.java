package com.edu360.api.academic.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class TimetableGenerationDeterminismTest {
    @Test
    void missingDurationUsesTheTwentySecondDefault() {
        var solver = new TimetableConstraintSolver();
        UUID section = UUID.fromString("10000000-0000-0000-0000-000000000011");
        UUID teacher = UUID.fromString("20000000-0000-0000-0000-000000000011");
        UUID allocation = UUID.fromString("30000000-0000-0000-0000-000000000011");
        var demand = new TimetableConstraintSolver.Demand(allocation, section, null, teacher,
                "English", 1, 1, false, "ANY", null);
        var result = solver.solve(List.of(demand),
                Map.of(allocation, List.of(new TimetableConstraintSolver.Cell(1, 1, "09:00", "10:00"))),
                Map.of(teacher, new TimetableConstraintSolver.TeacherLimit(Set.of(1), Set.of(), 4, 20)),
                List.of(), List.of(), List.of(), 17L, Duration.ZERO);

        assertThat(result.timedOut()).isFalse();
        assertThat(result.placements()).hasSize(1);
    }

    @Test
    void sameCanonicalInputsAndSeedProduceTheSamePlacementsAndReport() {
        var solver = new TimetableConstraintSolver();
        UUID section = UUID.fromString("10000000-0000-0000-0000-000000000001");
        UUID teacherA = UUID.fromString("20000000-0000-0000-0000-000000000001");
        UUID teacherB = UUID.fromString("20000000-0000-0000-0000-000000000002");
        UUID allocationA = UUID.fromString("30000000-0000-0000-0000-000000000001");
        UUID allocationB = UUID.fromString("30000000-0000-0000-0000-000000000002");
        var cells = List.of(new TimetableConstraintSolver.Cell(1, 1, "09:00", "10:00"),
                new TimetableConstraintSolver.Cell(1, 2, "10:00", "11:00"),
                new TimetableConstraintSolver.Cell(2, 1, "09:00", "10:00"));
        var demands = List.of(
                new TimetableConstraintSolver.Demand(allocationA, section, null, teacherA,
                        "Mathematics", 2, 2, false, "MORNING", null),
                new TimetableConstraintSolver.Demand(allocationB, section, null, teacherB,
                        "Science", 1, 1, false, "ANY", null));
        var limits = Map.of(teacherA, new TimetableConstraintSolver.TeacherLimit(Set.of(1, 2), Set.of(), 4, 20),
                teacherB, new TimetableConstraintSolver.TeacherLimit(Set.of(1, 2), Set.of(), 4, 20));

        var first = solver.solve(demands, Map.of(allocationA, cells, allocationB, cells),
                limits, List.of(), List.of(), List.of(), 91827L, Duration.ofSeconds(2));
        var second = solver.solve(List.of(demands.get(1), demands.get(0)),
                Map.of(allocationB, cells, allocationA, cells), limits, List.of(), List.of(), List.of(),
                91827L, Duration.ofSeconds(2));

        assertThat(first.placements()).isEqualTo(second.placements());
        assertThat(first.unplaced()).isEqualTo(second.unplaced());
        assertThat(first.softScore()).isEqualTo(second.softScore());
    }
}
