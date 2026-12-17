package com.edu360.api.academic.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;

class TimetableConstraintSolverTest {
    private final TimetableConstraintSolver solver = new TimetableConstraintSolver();
    private static final UUID SECTION = UUID.fromString("10000000-0000-0000-0000-000000000001");
    private static final UUID TEACHER_A = UUID.fromString("20000000-0000-0000-0000-000000000001");
    private static final UUID TEACHER_B = UUID.fromString("20000000-0000-0000-0000-000000000002");
    private static final UUID ALLOCATION_A = UUID.fromString("30000000-0000-0000-0000-000000000001");
    private static final UUID ALLOCATION_B = UUID.fromString("30000000-0000-0000-0000-000000000002");
    private static final UUID ROOM_A = UUID.fromString("40000000-0000-0000-0000-000000000001");

    @Test
    void sameInputsAndSeedProduceTheSameDraft() {
        var first = demand(ALLOCATION_A, TEACHER_A, 2, false);
        var second = demand(ALLOCATION_B, TEACHER_B, 2, false);
        List<TimetableConstraintSolver.Cell> cells = List.of(
                cell(1, 1, "09:00", "10:00"), cell(1, 2, "10:00", "11:00"),
                cell(2, 1, "09:00", "10:00"), cell(2, 2, "10:00", "11:00"));
        Map<UUID, List<TimetableConstraintSolver.Cell>> byAllocation = Map.of(
                ALLOCATION_A, cells, ALLOCATION_B, cells);
        Map<UUID, TimetableConstraintSolver.TeacherLimit> limits = Map.of(
                TEACHER_A, limit(), TEACHER_B, limit());

        var resultA = solver.solve(List.of(first, second), byAllocation, limits, List.of(),
                List.of(), List.of(), 41027L, Duration.ofSeconds(2));
        var resultB = solver.solve(List.of(second, first), byAllocation, limits, List.of(),
                List.of(), List.of(), 41027L, Duration.ofSeconds(2));

        assertThat(resultA.placements()).isEqualTo(resultB.placements());
        assertThat(resultA.unplaced()).isEqualTo(resultB.unplaced());
        assertThat(resultA.softScore()).isEqualTo(resultB.softScore());
        assertThat(resultA.unplaced()).isEmpty();
    }

    @Test
    void doublePeriodsStayAdjacentAndDoNotCrossBreaks() {
        var demand = demand(ALLOCATION_A, TEACHER_A, 2, true);
        List<TimetableConstraintSolver.Cell> cells = List.of(
                cell(1, 1, "09:00", "09:45"),
                cell(1, 2, "10:00", "10:45"),
                cell(1, 3, "10:45", "11:30"));
        var result = solver.solve(List.of(demand), Map.of(ALLOCATION_A, cells),
                Map.of(TEACHER_A, limit()), List.of(), List.of(), List.of(), 19L, Duration.ofSeconds(2));

        assertThat(result.placements()).hasSize(2);
        assertThat(result.placements()).extracting(TimetableConstraintSolver.Placement::periodNo)
                .containsExactly(2, 3);
        assertThat(result.placements()).extracting(TimetableConstraintSolver.Placement::dayOfWeek)
                .containsOnly(1);
        assertThat(result.unplaced()).isEmpty();
    }

    @Test
    void allocationPinIsHonouredAndBlockedPeriodIsNotUsed() {
        var demand = demand(ALLOCATION_A, TEACHER_A, 2, false);
        List<TimetableConstraintSolver.Cell> cells = List.of(
                cell(1, 1, "09:00", "10:00"), cell(1, 2, "10:00", "11:00"),
                cell(2, 1, "09:00", "10:00"), cell(2, 2, "10:00", "11:00"));
        List<TimetableConstraintSolver.Pin> pins = List.of(
                new TimetableConstraintSolver.Pin(null, SECTION, null, null, 1, 1, "Assembly"),
                new TimetableConstraintSolver.Pin(ALLOCATION_A, SECTION, null, null, 2, 2, "Pinned lesson"));
        var result = solver.solve(List.of(demand), Map.of(ALLOCATION_A, cells),
                Map.of(TEACHER_A, limit()), List.of(), pins, List.of(), 7L, Duration.ofSeconds(2));

        assertThat(result.placements()).anySatisfy(p -> {
            assertThat(p.dayOfWeek()).isEqualTo(2);
            assertThat(p.periodNo()).isEqualTo(2);
        });
        assertThat(result.placements()).noneSatisfy(p -> {
            assertThat(p.dayOfWeek()).isEqualTo(1);
            assertThat(p.periodNo()).isEqualTo(1);
        });
    }

    @Test
    void optionalRoomIsAssignedWhenAnActiveRoomIsAvailable() {
        var demand = demand(ALLOCATION_A, TEACHER_A, 1, false);
        var room = new TimetableConstraintSolver.Room(ROOM_A, "CLASSROOM");
        var result = solver.solve(List.of(demand),
                Map.of(ALLOCATION_A, List.of(cell(1, 1, "09:00", "10:00"))),
                Map.of(TEACHER_A, limit()), List.of(room), List.of(), List.of(),
                73L, Duration.ofSeconds(2));

        assertThat(result.placements()).hasSize(1);
        assertThat(result.placements().get(0).roomId()).isEqualTo(ROOM_A);
    }

    @Test
    void teacherTimeOverlapIsBlockedEvenWhenPeriodNumbersDiffer() {
        var demand = demand(ALLOCATION_A, TEACHER_A, 1, false);
        var existing = new TimetableConstraintSolver.Existing(null, null, TEACHER_A, null,
                1, 1, "09:00", "10:00");
        var result = solver.solve(List.of(demand),
                Map.of(ALLOCATION_A, List.of(cell(1, 2, "09:30", "10:30"))),
                Map.of(TEACHER_A, limit()), List.of(), List.of(), List.of(existing),
                31L, Duration.ofSeconds(2));

        assertThat(result.placements()).isEmpty();
        assertThat(result.unplaced()).hasSize(1);
        assertThat(result.unplaced().get(0).reason()).isNotBlank();
    }

    @Test
    void everyUnplacedPeriodHasAPlainLanguageReason() {
        var demand = demand(ALLOCATION_A, TEACHER_A, 2, false);
        var result = solver.solve(List.of(demand),
                Map.of(ALLOCATION_A, List.of(cell(1, 1, "09:00", "10:00"))),
                Map.of(TEACHER_A, new TimetableConstraintSolver.TeacherLimit(Set.of(), Set.of(), 6, 30)),
                List.of(), List.of(), List.of(), 9L, Duration.ofSeconds(2));

        assertThat(result.unplaced()).hasSize(2);
        assertThat(result.unplaced()).allSatisfy(item -> {
            assertThat(item.reason()).isNotBlank();
            assertThat(item.reason()).doesNotContain("TIMETABLE_", "UUID", "allocation_id");
        });
    }

    @Test
    void solverNeverPlacesTwoLessonsForTheSameClassOrTeacherInOnePeriod() {
        var first = demand(ALLOCATION_A, TEACHER_A, 2, false);
        var second = new TimetableConstraintSolver.Demand(ALLOCATION_B, SECTION, null, TEACHER_A,
                "Science", 2, null, false, "ANY", null);
        List<TimetableConstraintSolver.Cell> cells = List.of(
                cell(1, 1, "09:00", "10:00"), cell(1, 2, "10:00", "11:00"),
                cell(2, 1, "09:00", "10:00"), cell(2, 2, "10:00", "11:00"));
        var result = solver.solve(List.of(first, second), Map.of(ALLOCATION_A, cells, ALLOCATION_B, cells),
                Map.of(TEACHER_A, limit()), List.of(), List.of(), List.of(), 123L, Duration.ofSeconds(2));

        assertThat(result.placements()).extracting(p -> p.dayOfWeek() + ":" + p.periodNo()).doesNotHaveDuplicates();
        assertThat(result.placements()).hasSize(4);
    }

    private static TimetableConstraintSolver.Demand demand(UUID allocation, UUID teacher, int count, boolean doublePeriod) {
        return new TimetableConstraintSolver.Demand(allocation, SECTION, null, teacher,
                "Mathematics", count, null, doublePeriod, "ANY", null);
    }

    private static TimetableConstraintSolver.Cell cell(int day, int period, String start, String end) {
        return new TimetableConstraintSolver.Cell(day, period, start, end);
    }

    private static TimetableConstraintSolver.TeacherLimit limit() {
        return new TimetableConstraintSolver.TeacherLimit(Set.of(1, 2, 3, 4, 5), Set.of(), 6, 30);
    }
}
