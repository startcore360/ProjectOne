package com.edu360.api.academic.service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Pre-solver capacity checks with plain-language explanations. */
public final class TimetableFeasibilityService {
    /** teacherName, assigned and capacity are set only for an overloaded teacher (null otherwise). */
    public record Issue(String subjectName, String message, String teacherName, Integer assigned, Integer capacity) {
        public Issue(String subjectName, String message) { this(subjectName, message, null, null, null); }
    }
    public record Report(boolean feasible, int requiredPeriods, int availablePeriods, List<Issue> issues) {}

    public Report analyze(List<TimetableConstraintSolver.Demand> demands,
            Map<UUID, List<TimetableConstraintSolver.Cell>> cellsByAllocation,
            Map<UUID, TimetableConstraintSolver.TeacherLimit> limits,
            List<TimetableConstraintSolver.Room> rooms,
            List<TimetableConstraintSolver.Pin> pins,
            List<TimetableConstraintSolver.Existing> existing,
            Map<UUID, String> teacherNames) {
        List<Issue> issues = new ArrayList<>();
        int totalRequired = 0;
        int totalAvailable = 0;
        Map<UUID, Integer> teacherDemand = new HashMap<>();
        Map<UUID, Set<String>> teacherCells = new HashMap<>();
        Map<UUID, String> teacherDisplay = teacherNames == null ? Map.of() : teacherNames;
        Set<String> occupiedTeacherPeriods = new HashSet<>();
        for (var slot : existing == null ? List.<TimetableConstraintSolver.Existing>of() : existing) {
            if (slot.teacherId() != null) occupiedTeacherPeriods.add(slot.teacherId() + ":" + slot.dayOfWeek() + ":" + slot.periodNo());
        }
        for (var demand : demands == null ? List.<TimetableConstraintSolver.Demand>of() : demands) {
            totalRequired += demand.periodsPerWeek();
            teacherDemand.merge(demand.teacherId(), demand.periodsPerWeek(), Integer::sum);
            List<TimetableConstraintSolver.Cell> cells = cellsByAllocation == null
                    ? List.of() : cellsByAllocation.getOrDefault(demand.allocationId(), List.of());
            var limit = limits == null ? null : limits.get(demand.teacherId());
            Set<Integer> workingDays = limit == null ? Set.of(1, 2, 3, 4, 5) : limit.workingDays();
            Set<String> unavailable = limit == null ? Set.of() : limit.unavailableSlots();
            Set<String> candidateKeys = teacherCells.computeIfAbsent(demand.teacherId(), ignored -> new HashSet<>());
            int allocationCapacity = 0;
            for (var cell : cells) {
                String dayPeriod = cell.dayOfWeek() + ":" + cell.periodNo();
                if (!workingDays.contains(cell.dayOfWeek()) || unavailable.contains(dayPeriod)
                        || occupiedTeacherPeriods.contains(demand.teacherId() + ":" + dayPeriod)) continue;
                if (demand.requiredRoomKind() != null && (rooms == null || rooms.stream()
                        .noneMatch(room -> demand.requiredRoomKind().equals(room.kind())))) continue;
                boolean blocked = pins != null && pins.stream().anyMatch(pin -> pin.allocationId() == null
                        && (demand.sectionId() != null ? demand.sectionId().equals(pin.sectionId())
                                : demand.subjectGroupId() != null && demand.subjectGroupId().equals(pin.subjectGroupId()))
                        && pin.dayOfWeek() == cell.dayOfWeek() && pin.periodNo() == cell.periodNo());
                if (blocked) continue;
                allocationCapacity++;
                candidateKeys.add(dayPeriod);
            }
            totalAvailable += allocationCapacity;
            if (allocationCapacity < demand.periodsPerWeek()) {
                issues.add(new Issue(demand.subjectName(), demand.subjectName() + " needs "
                        + demand.periodsPerWeek() + " periods a week for this teaching group, but only "
                        + allocationCapacity + " suitable periods are available. Add or adjust bell-schedule periods, "
                        + "review teacher availability or room requirements, and contact your institution Admin if you need help."));
            }
        }
        for (Map.Entry<UUID, Integer> entry : teacherDemand.entrySet()) {
            var limit = limits == null ? null : limits.get(entry.getKey());
            int maxWeek = limit == null ? 30 : limit.maxPeriodsPerWeek();
            int capacity = Math.min(maxWeek, teacherCells.getOrDefault(entry.getKey(), Set.of()).size());
            if (entry.getValue() > capacity) {
                String name = teacherDisplay.getOrDefault(entry.getKey(), "The assigned teacher");
                issues.add(new Issue("Teacher capacity", name + " has " + entry.getValue()
                        + " periods a week but only " + capacity + " free periods. Give "
                        + (entry.getValue() - capacity) + " of them to another teacher, or lower the periods a week.",
                        name, entry.getValue(), capacity));
            }
        }
        return new Report(issues.isEmpty(), totalRequired, totalAvailable, List.copyOf(issues));
    }
}
