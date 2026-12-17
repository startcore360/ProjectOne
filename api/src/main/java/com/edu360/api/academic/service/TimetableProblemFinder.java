package com.edu360.api.academic.service;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * WHAT: finds the problems in a timetable that the user must fix, in plain words, with what can be done to each period.
 * WHY: until now a problem was only found when an action failed, so leftovers (two lessons in one class, a period
 * published on its own) stayed invisible. Pure logic, no database, so every rule is unit-tested.
 * WHICH periods are compared (same rule as {@code TimetableService.ensureNoClash}): the live timetable (published
 * periods and hand-made drafts) with itself, and the periods of one made timetable with each other. A made draft is
 * never compared with the live timetable, because publishing it replaces the live one.
 */
final class TimetableProblemFinder {
    static final String[] DAYS = {"", "Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday"};

    /** One period with the names the messages need. runStatus is the status of its made timetable, if any. */
    record Period(UUID id, UUID sectionId, UUID groupId, UUID roomId, UUID teacherId, int day, int periodNo,
            LocalTime start, LocalTime end, LocalDate from, LocalDate to, String status, UUID runId, String runStatus,
            String subject, String teacherName, String className, String roomName) {
        boolean live() { return runId == null || "PUBLISHED".equals(status); }
        String when() { return (day >= 1 && day <= 7 ? DAYS[day] : "Day " + day) + ", period " + periodNo; }
        String lesson() { return subject + (teacherName == null ? "" : " (" + teacherName + ")"); }
    }

    /** A made timetable that is still a draft and could not place every period. */
    record DraftRun(UUID runId, int unplaced) {}

    private TimetableProblemFinder() {}

    static List<Map<String, Object>> find(List<Period> periods, List<DraftRun> drafts, LocalDate today) {
        List<Map<String, Object>> problems = new ArrayList<>();
        for (int i = 0; i < periods.size(); i++) {
            for (int j = i + 1; j < periods.size(); j++) {
                Period a = periods.get(i), b = periods.get(j);
                if (!comparable(a, b) || !overlap(a, b)) continue;
                Map<String, Object> clash = clash(a, b, today);
                if (clash != null) problems.add(clash);
            }
        }
        for (Period p : periods) {
            if ("PUBLISHED".equals(p.status()) && p.runId() != null && "DRAFT".equals(p.runStatus())) {
                boolean started = !p.from().isAfter(today);
                problems.add(problem("PUBLISHED_ALONE", p.subject() + " for " + p.className() + " on " + p.when()
                        + " was published on its own, but the rest of its timetable is still a draft, so students"
                        + " would see this one lesson only. "
                        + (started
                            ? "It has already started, so it can't be put back. Publish the whole timetable to replace it."
                            : "Put it back into the draft; it is then published with the whole timetable."),
                        List.of(period(p, today))));
            }
        }
        for (DraftRun run : drafts) {
            if (run.unplaced() > 0) {
                problems.add(problem("UNPLACED", "The made timetable could not find a place for " + run.unplaced()
                        + (run.unplaced() == 1 ? " period" : " periods")
                        + ". Open Make the timetable to see why, fix it there and make it again.", List.of()));
            }
        }
        return problems;
    }

    static boolean comparable(Period a, Period b) {
        return (a.live() && b.live()) || (a.runId() != null && a.runId().equals(b.runId()));
    }

    static boolean overlap(Period a, Period b) {
        if (a.day() != b.day()) return false;
        if (!a.start().isBefore(b.end()) || !b.start().isBefore(a.end())) return false;
        LocalDate aTo = a.to() == null ? LocalDate.MAX : a.to(), bTo = b.to() == null ? LocalDate.MAX : b.to();
        return !a.from().isAfter(bTo) && !b.from().isAfter(aTo);
    }

    private static Map<String, Object> clash(Period a, Period b, LocalDate today) {
        List<Map<String, Object>> both = List.of(period(a, today), period(b, today));
        if (a.sectionId() != null && a.sectionId().equals(b.sectionId())
                || a.groupId() != null && a.groupId().equals(b.groupId())) {
            return problem("CLASS_CLASH", a.className() + " has two lessons on " + a.when() + ": " + a.lesson()
                    + " and " + b.lesson() + ". A class can have only one lesson at a time. Move or remove one of them.",
                    both);
        }
        if (a.teacherId() != null && a.teacherId().equals(b.teacherId())) {
            return problem("TEACHER_CLASH", a.teacherName() + " is in two classes on " + a.when() + ": "
                    + a.subject() + " in " + a.className() + " and " + b.subject() + " in " + b.className()
                    + ". A teacher can teach one class at a time. Move one lesson, or give it to another teacher.",
                    both);
        }
        if (a.roomId() != null && a.roomId().equals(b.roomId())) {
            return problem("ROOM_CLASH", Objects.toString(a.roomName(), "A room") + " is used twice on " + a.when()
                    + ": " + a.subject() + " in " + a.className() + " and " + b.subject() + " in " + b.className()
                    + ". Move one lesson or choose another room.", both);
        }
        return null;
    }

    private static Map<String, Object> problem(String kind, String message, List<Map<String, Object>> periods) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("kind", kind);
        m.put("message", message);
        m.put("periods", periods);
        return m;
    }

    /** What the screen may offer for one period. The server checks every action again when it is used. */
    private static Map<String, Object> period(Period p, LocalDate today) {
        boolean draft = "DRAFT".equals(p.status());
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("slotId", p.id());
        m.put("label", p.subject() + " · " + p.className());
        m.put("sectionId", p.sectionId());
        m.put("dayOfWeek", p.day());
        m.put("periodNo", p.periodNo());
        m.put("status", p.status());
        m.put("fromMadeTimetable", p.runId() != null);
        m.put("canMove", draft);
        m.put("canRemove", draft);
        m.put("canReturnToDraft", !draft && p.runId() != null && "DRAFT".equals(p.runStatus()) && p.from().isAfter(today));
        return m;
    }
}
