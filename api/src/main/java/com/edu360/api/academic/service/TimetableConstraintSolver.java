package com.edu360.api.academic.service;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * Deterministic, bounded backtracking solver for the C7 weekly timetable.
 * Input collections must be scoped to one tenant and institution by the caller.
 */
public final class TimetableConstraintSolver {
    public record Cell(int dayOfWeek, int periodNo, String startTime, String endTime) {}
    public record Room(UUID roomId, String kind) {}
    public record Demand(UUID allocationId, UUID sectionId, UUID subjectGroupId, UUID teacherId,
            String subjectName, int periodsPerWeek, Integer maxPerDay, boolean needsDoublePeriod,
            String preferredPartOfDay, String requiredRoomKind) {}
    public record TeacherLimit(Set<Integer> workingDays, Set<String> unavailableSlots,
            int maxPeriodsPerDay, int maxPeriodsPerWeek) {
        public TeacherLimit {
            workingDays = workingDays == null ? Set.of(1, 2, 3, 4, 5) : Set.copyOf(workingDays);
            unavailableSlots = unavailableSlots == null ? Set.of() : Set.copyOf(unavailableSlots);
        }
    }
    public record Pin(UUID allocationId, UUID sectionId, UUID subjectGroupId, UUID roomId,
            int dayOfWeek, int periodNo, String label) {}
    public record Existing(UUID sectionId, UUID subjectGroupId, UUID teacherId, UUID roomId,
            int dayOfWeek, int periodNo, String startTime, String endTime) {
        public Existing(UUID sectionId, UUID subjectGroupId, UUID teacherId, UUID roomId,
                int dayOfWeek, int periodNo) {
            this(sectionId, subjectGroupId, teacherId, roomId, dayOfWeek, periodNo, null, null);
        }
    }
    public record Placement(UUID allocationId, UUID sectionId, UUID subjectGroupId, UUID teacherId,
            UUID roomId, int dayOfWeek, int periodNo, String startTime, String endTime) {}
    public record Unplaced(UUID allocationId, String subjectName, int periodOrdinal, String reason) {}
    public record Result(List<Placement> placements, List<Unplaced> unplaced,
            int softScore, boolean timedOut, int exploredNodes) {}

    private record Unit(Demand demand, int firstOrdinal, int periodCount, List<List<Candidate>> candidates) {}
    private record Candidate(List<Cell> cells, UUID roomId) {}
    private record DayTarget(UUID targetId, boolean group, int day, int period) {}
    private record TeacherPeriod(UUID teacherId, int day, int period) {}
    private record RoomPeriod(UUID roomId, int day, int period) {}
    private record AllocationDay(UUID allocationId, int day) {}
    private record TeacherDay(UUID teacherId, int day) {}

    public Result solve(List<Demand> demands, Map<UUID, List<Cell>> cellsByAllocation,
            Map<UUID, TeacherLimit> teacherLimits, List<Room> rooms, List<Pin> pins,
            List<Existing> existing, long seed, Duration timeLimit) {
        List<Demand> safeDemands = demands == null ? List.of() : demands.stream()
                .sorted(Comparator.comparing(d -> d.allocationId().toString())).toList();
        Map<UUID, List<Cell>> safeCells = cellsByAllocation == null ? Map.of() : cellsByAllocation;
        Map<UUID, TeacherLimit> safeLimits = teacherLimits == null ? Map.of() : teacherLimits;
        List<Room> safeRooms = rooms == null ? List.of() : rooms;
        List<Pin> safePins = pins == null ? List.of() : pins;
        List<Existing> safeExisting = existing == null ? List.of() : existing;
        Duration budget = timeLimit == null || timeLimit.isNegative() || timeLimit.isZero()
                ? Duration.ofSeconds(20) : timeLimit;
        Search search = new Search(seed, Instant.now().plus(budget), safeLimits, safeExisting);
        List<Unit> units = buildUnits(safeDemands, safeCells, safeLimits, safeRooms, safePins, seed);
        units = units.stream().sorted(Comparator
                .comparingInt((Unit u) -> u.candidates().stream().mapToInt(List::size).sum())
                .thenComparing((Unit u) -> u.demand().requiredRoomKind() == null ? 1 : 0)
                .thenComparing((Unit u) -> u.periodCount() == 2 ? 0 : 1)
                .thenComparing(u -> u.demand().allocationId().toString())
                .thenComparingInt(Unit::firstOrdinal)).toList();
        search.search(units, 0, new ArrayList<>(), new ArrayList<>(), 0);
        return new Result(List.copyOf(search.bestPlacements), List.copyOf(search.bestUnplaced),
                search.bestScore == Integer.MAX_VALUE ? 0 : search.bestScore,
                search.timedOut, search.nodes);
    }

    private List<Unit> buildUnits(List<Demand> demands, Map<UUID, List<Cell>> cellsByAllocation,
            Map<UUID, TeacherLimit> limits, List<Room> rooms, List<Pin> pins, long seed) {
        List<Unit> units = new ArrayList<>();
        for (Demand demand : demands) {
            List<Cell> cells = cellsByAllocation.getOrDefault(demand.allocationId(), List.of()).stream()
                    .sorted(Comparator.comparingInt(Cell::dayOfWeek).thenComparingInt(Cell::periodNo)).toList();
            List<Pin> allocationPins = pins.stream()
                    .filter(p -> demand.allocationId().equals(p.allocationId()))
                    .sorted(Comparator.comparingInt(Pin::dayOfWeek).thenComparingInt(Pin::periodNo)).toList();
            TeacherLimit limit = limits.getOrDefault(demand.teacherId(),
                    new TeacherLimit(Set.of(1, 2, 3, 4, 5), Set.of(), 6, 30));
            int step = demand.needsDoublePeriod() ? 2 : 1;
            int pinIndex = 0;
            for (int ordinal = 1; ordinal <= demand.periodsPerWeek(); ordinal += step) {
                int count = demand.needsDoublePeriod() && ordinal < demand.periodsPerWeek() ? 2 : 1;
                List<List<Candidate>> candidates = new ArrayList<>();
                for (int offset = 0; offset < count; offset++) {
                    candidates.add(List.of());
                }
                Pin forcedPin = pinIndex < allocationPins.size() ? allocationPins.get(pinIndex++) : null;
                List<Candidate> options = candidatesFor(demand, cells, rooms, pins, forcedPin, count, limit);
                candidates.set(0, options);
                units.add(new Unit(demand, ordinal, count, List.copyOf(candidates)));
            }
        }
        return units;
    }

    private List<Candidate> candidatesFor(Demand demand, List<Cell> cells, List<Room> rooms,
            List<Pin> pins, Pin forcedPin, int periodCount, TeacherLimit limit) {
        List<Room> roomChoices;
        if (forcedPin != null && forcedPin.roomId() != null) {
            roomChoices = rooms.stream().filter(r -> forcedPin.roomId().equals(r.roomId()))
                    .filter(r -> demand.requiredRoomKind() == null || demand.requiredRoomKind().equals(r.kind()))
                    .sorted(Comparator.comparing(r -> r.roomId().toString())).toList();
        } else if (demand.requiredRoomKind() == null || demand.requiredRoomKind().isBlank()) {
            roomChoices = List.of(new Room(null, null));
        } else {
            roomChoices = rooms.stream().filter(r -> demand.requiredRoomKind().equals(r.kind()))
                    .sorted(Comparator.comparing(r -> r.roomId().toString())).toList();
        }
        if (roomChoices.isEmpty()) return List.of();

        List<Candidate> result = new ArrayList<>();
        for (Cell first : cells) {
            if (periodCount == 2) {
                Cell second = cells.stream().filter(c -> c.dayOfWeek() == first.dayOfWeek()
                        && c.periodNo() == first.periodNo() + 1
                        && first.endTime().equals(c.startTime())).findFirst().orElse(null);
                if (second == null) continue;
                for (Room room : roomChoices) {
                    if (matchesPin(first, room.roomId(), forcedPin)
                            && !blockedByPin(demand, first, pins)
                            && !blockedByPin(demand, second, pins)
                            && limit.workingDays().contains(first.dayOfWeek())
                            && limit.workingDays().contains(second.dayOfWeek())
                            && !limit.unavailableSlots().contains(key(first))
                            && !limit.unavailableSlots().contains(key(second))) {
                        result.add(new Candidate(List.of(first, second), room.roomId()));
                    }
                }
            } else {
                for (Room room : roomChoices) {
                    if (matchesPin(first, room.roomId(), forcedPin)
                            && !blockedByPin(demand, first, pins)
                            && limit.workingDays().contains(first.dayOfWeek())
                            && !limit.unavailableSlots().contains(key(first))) {
                        result.add(new Candidate(List.of(first), room.roomId()));
                    }
                }
            }
        }
        return result.stream().distinct().sorted(Comparator
                .comparingInt((Candidate c) -> c.cells().get(0).dayOfWeek())
                .thenComparingInt(c -> c.cells().get(0).periodNo())
                .thenComparing(c -> c.roomId() == null ? "" : c.roomId().toString())).toList();
    }

    private boolean matchesPin(Cell cell, UUID roomId, Pin forcedPin) {
        return forcedPin == null || (forcedPin.dayOfWeek() == cell.dayOfWeek()
                && forcedPin.periodNo() == cell.periodNo()
                && (forcedPin.roomId() == null || Objects.equals(forcedPin.roomId(), roomId)));
    }

    private boolean blockedByPin(Demand demand, Cell cell, List<Pin> pins) {
        return pins.stream().anyMatch(p -> p.allocationId() == null
                && sameTarget(demand.sectionId(), demand.subjectGroupId(), p.sectionId(), p.subjectGroupId())
                && p.dayOfWeek() == cell.dayOfWeek() && p.periodNo() == cell.periodNo());
    }

    private boolean sameTarget(UUID sectionA, UUID groupA, UUID sectionB, UUID groupB) {
        return sectionA != null ? sectionA.equals(sectionB) : groupA != null && groupA.equals(groupB);
    }

    private String key(Cell cell) {
        return cell.dayOfWeek() + ":" + cell.periodNo();
    }

    private final class Search {
        private final long seed;
        private final Instant deadline;
        private final Map<UUID, TeacherLimit> limits;
        private final Set<DayTarget> occupiedTargets = new HashSet<>();
        private final Set<TeacherPeriod> occupiedTeachers = new HashSet<>();
        private final Set<RoomPeriod> occupiedRooms = new HashSet<>();
        private final List<Existing> occupiedTimeSlots = new ArrayList<>();
        private final Map<TeacherDay, Integer> teacherDaily = new HashMap<>();
        private final Map<UUID, Integer> teacherWeekly = new HashMap<>();
        private final Map<AllocationDay, Integer> allocationDaily = new HashMap<>();
        private final Map<TeacherDay, Integer> teacherDayPeriods = new HashMap<>();
        private List<Placement> bestPlacements = List.of();
        private List<Unplaced> bestUnplaced = List.of();
        private int bestScore = Integer.MAX_VALUE;
        private int nodes;
        private boolean timedOut;

        private Search(long seed, Instant deadline, Map<UUID, TeacherLimit> limits, List<Existing> existing) {
            this.seed = seed;
            this.deadline = deadline;
            this.limits = limits;
            occupiedTimeSlots.addAll(existing);
            for (Existing slot : existing) {
                if (slot.sectionId() != null || slot.subjectGroupId() != null) {
                    occupiedTargets.add(new DayTarget(slot.sectionId() != null ? slot.sectionId() : slot.subjectGroupId(),
                            slot.subjectGroupId() != null, slot.dayOfWeek(), slot.periodNo()));
                }
                if (slot.teacherId() != null) {
                    occupiedTeachers.add(new TeacherPeriod(slot.teacherId(), slot.dayOfWeek(), slot.periodNo()));
                    teacherWeekly.merge(slot.teacherId(), 1, Integer::sum);
                    teacherDaily.merge(new TeacherDay(slot.teacherId(), slot.dayOfWeek()), 1, Integer::sum);
                    teacherDayPeriods.merge(new TeacherDay(slot.teacherId(), slot.dayOfWeek()), 1, Integer::sum);
                }
                if (slot.roomId() != null) occupiedRooms.add(new RoomPeriod(slot.roomId(), slot.dayOfWeek(), slot.periodNo()));
            }
        }

        private void search(List<Unit> units, int index, List<Placement> placements,
                List<Unplaced> unplaced, int score) {
            if (nodes++ > 100_000 || Instant.now().isAfter(deadline)) {
                timedOut = true;
                return;
            }
            if (index >= units.size()) {
                int placed = placements.size();
                int bestPlaced = bestPlacements.size();
                if (placed > bestPlaced || (placed == bestPlaced && score < bestScore)) {
                    bestPlacements = List.copyOf(placements);
                    bestUnplaced = List.copyOf(unplaced);
                    bestScore = score;
                }
                return;
            }
            Unit unit = units.get(index);
            List<Candidate> options = unit.candidates().get(0).stream()
                    .sorted(Comparator.comparingInt((Candidate c) -> penalty(unit.demand(), c))
                            .thenComparingLong(c -> tieBreak(unit, c))).toList();
            for (Candidate candidate : options) {
                if (timedOut) return;
                if (!canPlace(unit, candidate)) continue;
                List<Placement> added = apply(unit, candidate, placements);
                search(units, index + 1, placements, unplaced, score + penalty(unit.demand(), candidate));
                undo(unit, candidate, added, placements);
                if (bestUnplaced.isEmpty() && bestPlacements.size() == placements.size()
                        && bestScore == 0) return;
            }
            if (!timedOut) {
                String reason = reason(unit, options);
                for (int offset = 0; offset < unit.periodCount(); offset++) {
                    unplaced.add(new Unplaced(unit.demand().allocationId(), unit.demand().subjectName(),
                            unit.firstOrdinal() + offset, reason));
                }
                search(units, index + 1, placements, unplaced, score);
                for (int offset = 0; offset < unit.periodCount(); offset++) unplaced.remove(unplaced.size() - 1);
            }
        }

        private boolean canPlace(Unit unit, Candidate candidate) {
            Demand demand = unit.demand();
            TeacherLimit limit = limits.getOrDefault(demand.teacherId(),
                    new TeacherLimit(Set.of(1, 2, 3, 4, 5), Set.of(), 6, 30));
            int teacherWeek = teacherWeekly.getOrDefault(demand.teacherId(), 0);
            if (teacherWeek + unit.periodCount() > limit.maxPeriodsPerWeek()) return false;
            int day = candidate.cells().get(0).dayOfWeek();
            if (teacherDaily.getOrDefault(new TeacherDay(demand.teacherId(), day), 0) + unit.periodCount()
                    > limit.maxPeriodsPerDay()) return false;
            if (demand.maxPerDay() != null && allocationDaily.getOrDefault(
                    new AllocationDay(demand.allocationId(), day), 0) + unit.periodCount() > demand.maxPerDay()) return false;
            for (Cell cell : candidate.cells()) {
                DayTarget target = new DayTarget(demand.sectionId() != null ? demand.sectionId() : demand.subjectGroupId(),
                        demand.subjectGroupId() != null, cell.dayOfWeek(), cell.periodNo());
                if (occupiedTargets.contains(target)
                        || occupiedTeachers.contains(new TeacherPeriod(demand.teacherId(), cell.dayOfWeek(), cell.periodNo()))
                        || (candidate.roomId() != null && occupiedRooms.contains(new RoomPeriod(candidate.roomId(), cell.dayOfWeek(), cell.periodNo())))
                        || !limit.workingDays().contains(cell.dayOfWeek())
                        || limit.unavailableSlots().contains(key(cell))) return false;
                for (Existing booked : occupiedTimeSlots) {
                    if (booked.dayOfWeek() == cell.dayOfWeek()
                            && overlaps(cell.startTime(), cell.endTime(), booked.startTime(), booked.endTime())
                            && (demand.teacherId().equals(booked.teacherId())
                                || (candidate.roomId() != null && candidate.roomId().equals(booked.roomId()))
                                || sameTarget(demand.sectionId(), demand.subjectGroupId(), booked.sectionId(), booked.subjectGroupId()))) {
                        return false;
                    }
                }
            }
            return true;
        }

        private List<Placement> apply(Unit unit, Candidate candidate, List<Placement> placements) {
            Demand demand = unit.demand();
            List<Placement> added = new ArrayList<>();
            for (Cell cell : candidate.cells()) {
                DayTarget target = new DayTarget(demand.sectionId() != null ? demand.sectionId() : demand.subjectGroupId(),
                        demand.subjectGroupId() != null, cell.dayOfWeek(), cell.periodNo());
                occupiedTargets.add(target);
                occupiedTeachers.add(new TeacherPeriod(demand.teacherId(), cell.dayOfWeek(), cell.periodNo()));
                if (candidate.roomId() != null) occupiedRooms.add(new RoomPeriod(candidate.roomId(), cell.dayOfWeek(), cell.periodNo()));
                teacherWeekly.merge(demand.teacherId(), 1, Integer::sum);
                teacherDaily.merge(new TeacherDay(demand.teacherId(), cell.dayOfWeek()), 1, Integer::sum);
                allocationDaily.merge(new AllocationDay(demand.allocationId(), cell.dayOfWeek()), 1, Integer::sum);
                teacherDayPeriods.merge(new TeacherDay(demand.teacherId(), cell.dayOfWeek()), 1, Integer::sum);
                Placement placement = new Placement(demand.allocationId(), demand.sectionId(), demand.subjectGroupId(),
                        demand.teacherId(), candidate.roomId(), cell.dayOfWeek(), cell.periodNo(), cell.startTime(), cell.endTime());
                placements.add(placement);
                added.add(placement);
                occupiedTimeSlots.add(new Existing(demand.sectionId(), demand.subjectGroupId(), demand.teacherId(),
                        candidate.roomId(), cell.dayOfWeek(), cell.periodNo(), cell.startTime(), cell.endTime()));
            }
            return added;
        }

        private void undo(Unit unit, Candidate candidate, List<Placement> added, List<Placement> placements) {
            Demand demand = unit.demand();
            for (Placement placement : added) {
                placements.remove(placements.size() - 1);
                occupiedTimeSlots.remove(occupiedTimeSlots.size() - 1);
                occupiedTargets.remove(new DayTarget(demand.sectionId() != null ? demand.sectionId() : demand.subjectGroupId(),
                        demand.subjectGroupId() != null, placement.dayOfWeek(), placement.periodNo()));
                occupiedTeachers.remove(new TeacherPeriod(demand.teacherId(), placement.dayOfWeek(), placement.periodNo()));
                if (candidate.roomId() != null) occupiedRooms.remove(new RoomPeriod(candidate.roomId(), placement.dayOfWeek(), placement.periodNo()));
                decrement(teacherWeekly, demand.teacherId());
                decrement(teacherDaily, new TeacherDay(demand.teacherId(), placement.dayOfWeek()));
                decrement(allocationDaily, new AllocationDay(demand.allocationId(), placement.dayOfWeek()));
                decrement(teacherDayPeriods, new TeacherDay(demand.teacherId(), placement.dayOfWeek()));
            }
        }

        private boolean overlaps(String startA, String endA, String startB, String endB) {
            if (startA == null || endA == null || startB == null || endB == null) return false;
            return LocalTime.parse(startA).isBefore(LocalTime.parse(endB))
                    && LocalTime.parse(startB).isBefore(LocalTime.parse(endA));
        }

        private int penalty(Demand demand, Candidate candidate) {
            int penalty = 0;
            int day = candidate.cells().get(0).dayOfWeek();
            int dayLoad = teacherDaily.getOrDefault(new TeacherDay(demand.teacherId(), day), 0);
            penalty += dayLoad * 2;
            if (allocationDaily.getOrDefault(new AllocationDay(demand.allocationId(), day), 0) > 0) penalty += 12;
            int middle = candidate.cells().stream().mapToInt(Cell::periodNo).max().orElse(0) / 2;
            if ("MORNING".equals(demand.preferredPartOfDay()) && candidate.cells().get(0).periodNo() > middle) penalty += 6;
            if ("AFTERNOON".equals(demand.preferredPartOfDay()) && candidate.cells().get(0).periodNo() <= middle) penalty += 6;
            return penalty;
        }

        private long tieBreak(Unit unit, Candidate candidate) {
            long value = seed ^ unit.demand().allocationId().getMostSignificantBits()
                    ^ Long.rotateLeft(unit.demand().allocationId().getLeastSignificantBits(), 13);
            value ^= ((long) candidate.cells().get(0).dayOfWeek() << 32) | candidate.cells().get(0).periodNo();
            value ^= candidate.roomId() == null ? 0 : candidate.roomId().getLeastSignificantBits();
            value ^= value >>> 30; value *= 0xbf58476d1ce4e5b9L;
            value ^= value >>> 27; value *= 0x94d049bb133111ebL;
            return value ^ (value >>> 31);
        }

        private String reason(Unit unit, List<Candidate> options) {
            Demand demand = unit.demand();
            if (options.isEmpty()) {
                if (demand.requiredRoomKind() != null) return "No active " + demand.requiredRoomKind().toLowerCase().replace('_', ' ') + " room is available for this period.";
                return "No configured period fits this class or programme requirement.";
            }
            TeacherLimit limit = limits.getOrDefault(demand.teacherId(),
                    new TeacherLimit(Set.of(1, 2, 3, 4, 5), Set.of(), 6, 30));
            boolean teacherFree = false;
            boolean classFree = false;
            boolean roomFree = false;
            for (Candidate candidate : options) {
                for (Cell cell : candidate.cells()) {
                    if (!occupiedTeachers.contains(new TeacherPeriod(demand.teacherId(), cell.dayOfWeek(), cell.periodNo()))
                            && limit.workingDays().contains(cell.dayOfWeek())
                            && !limit.unavailableSlots().contains(key(cell))) teacherFree = true;
                    DayTarget target = new DayTarget(demand.sectionId() != null ? demand.sectionId() : demand.subjectGroupId(),
                            demand.subjectGroupId() != null, cell.dayOfWeek(), cell.periodNo());
                    if (!occupiedTargets.contains(target)) classFree = true;
                    if (candidate.roomId() == null || !occupiedRooms.contains(new RoomPeriod(candidate.roomId(), cell.dayOfWeek(), cell.periodNo()))) roomFree = true;
                }
            }
            if (!teacherFree) return "No teacher-free period remains within the teacher's working days and availability.";
            if (!roomFree) return "No suitable room is free in the available periods.";
            if (!classFree) return "The class already has another subject or a fixed event in every suitable period.";
            if (teacherWeekly.getOrDefault(demand.teacherId(), 0) >= limit.maxPeriodsPerWeek()
                    || teacherDaily.entrySet().stream().anyMatch(e -> e.getKey().teacherId().equals(demand.teacherId())
                        && e.getValue() >= limit.maxPeriodsPerDay())) {
                return "The teacher's daily or weekly teaching limit has been reached.";
            }
            return "No period satisfies all teacher, class, room and daily-load constraints.";
        }

        private <K> void decrement(Map<K, Integer> counts, K key) {
            int next = counts.getOrDefault(key, 0) - 1;
            if (next <= 0) counts.remove(key); else counts.put(key, next);
        }
    }
}
