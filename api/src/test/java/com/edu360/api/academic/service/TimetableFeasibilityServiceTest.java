package com.edu360.api.academic.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class TimetableFeasibilityServiceTest {
    private final TimetableFeasibilityService service = new TimetableFeasibilityService();
    private static final UUID ALLOCATION = UUID.fromString("30000000-0000-0000-0000-000000000001");
    private static final UUID SECTION = UUID.fromString("10000000-0000-0000-0000-000000000001");
    private static final UUID TEACHER = UUID.fromString("20000000-0000-0000-0000-000000000001");

    @Test
    void reportsTeacherWeeklyCapacityInPlainLanguage() {
        var demand = new TimetableConstraintSolver.Demand(ALLOCATION, SECTION, null, TEACHER,
                "Mathematics", 3, null, false, "ANY", null);
        var cells = List.of(
                new TimetableConstraintSolver.Cell(1, 1, "09:00", "10:00"),
                new TimetableConstraintSolver.Cell(2, 1, "09:00", "10:00"),
                new TimetableConstraintSolver.Cell(3, 1, "09:00", "10:00"));
        var limit = new TimetableConstraintSolver.TeacherLimit(Set.of(1, 2, 3), Set.of(), 2, 2);

        var report = service.analyze(List.of(demand), Map.of(ALLOCATION, cells),
                Map.of(TEACHER, limit), List.of(), List.of(), List.of(), Map.of(TEACHER, "Asha Rao"));

        assertThat(report.feasible()).isFalse();
        assertThat(report.issues()).anySatisfy(issue -> {
            assertThat(issue.message()).contains("Asha Rao");
            assertThat(issue.message()).contains("has 3 periods a week but only 2 free periods");
            assertThat(issue.teacherName()).isEqualTo("Asha Rao");
            assertThat(issue.assigned()).isEqualTo(3);
            assertThat(issue.capacity()).isEqualTo(2);
            assertThat(issue.message()).doesNotContain("UUID", "TIMETABLE_");
        });
    }

    @Test
    void reportsWhenARequiredRoomKindHasNoActiveRoom() {
        var demand = new TimetableConstraintSolver.Demand(ALLOCATION, SECTION, null, TEACHER,
                "Science", 2, null, false, "ANY", "LAB");
        var cells = List.of(new TimetableConstraintSolver.Cell(1, 1, "09:00", "10:00"));
        var limit = new TimetableConstraintSolver.TeacherLimit(Set.of(1), Set.of(), 6, 30);

        var report = service.analyze(List.of(demand), Map.of(ALLOCATION, cells),
                Map.of(TEACHER, limit), List.of(), List.of(), List.of(), Map.of());

        assertThat(report.feasible()).isFalse();
        assertThat(report.issues()).anySatisfy(issue ->
                assertThat(issue.message()).contains("only 0 suitable periods are available"));
    }

    @Test
    void reportsFeasibleWhenEveryDemandHasCapacity() {
        var demand = new TimetableConstraintSolver.Demand(ALLOCATION, SECTION, null, TEACHER,
                "English", 2, 2, false, "MORNING", null);
        var cells = List.of(
                new TimetableConstraintSolver.Cell(1, 1, "09:00", "10:00"),
                new TimetableConstraintSolver.Cell(2, 1, "09:00", "10:00"),
                new TimetableConstraintSolver.Cell(3, 1, "09:00", "10:00"));
        var limit = new TimetableConstraintSolver.TeacherLimit(Set.of(1, 2, 3), Set.of(), 6, 30);

        var report = service.analyze(List.of(demand), Map.of(ALLOCATION, cells),
                Map.of(TEACHER, limit), List.of(), List.of(), List.of(), Map.of());

        assertThat(report.feasible()).isTrue();
        assertThat(report.issues()).isEmpty();
    }
}
