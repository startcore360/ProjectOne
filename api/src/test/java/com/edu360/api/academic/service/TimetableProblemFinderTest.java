package com.edu360.api.academic.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.edu360.api.academic.service.TimetableProblemFinder.DraftRun;
import com.edu360.api.academic.service.TimetableProblemFinder.Period;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** Every problem the timetable screen lists, on a school with UKG A and UKG B. */
class TimetableProblemFinderTest {
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 8), YEAR = LocalDate.of(2027, 1, 1);
    private final UUID ukgA = UUID.randomUUID(), ukgB = UUID.randomUUID();
    private final UUID sanjay = UUID.randomUUID(), arjun = UUID.randomUUID(), rahul = UUID.randomUUID();
    private final UUID room = UUID.randomUUID(), run = UUID.randomUUID(), otherRun = UUID.randomUUID();

    private Period p(UUID section, UUID teacher, UUID roomId, int day, int periodNo, String status, UUID runId,
            String runStatus, String subject, String teacherName, String className) {
        LocalTime start = LocalTime.of(8, 0).plusMinutes(45L * (periodNo - 1));
        return new Period(UUID.randomUUID(), section, null, roomId, teacher, day, periodNo, start, start.plusMinutes(45),
                YEAR, null, status, runId, runStatus, subject, teacherName, className, "Room 110");
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> periods(Map<String, Object> problem) {
        return (List<Map<String, Object>>) problem.get("periods");
    }

    @Test
    void twoLessonsInOneClassAtOnceAreListedWithBothNames() {
        var problems = TimetableProblemFinder.find(List.of(
                p(ukgA, arjun, null, 3, 1, "DRAFT", run, "DRAFT", "SCIENCE", "Arjun Mehta", "UKG - A"),
                p(ukgA, rahul, null, 3, 1, "DRAFT", run, "DRAFT", "HINDI", "Rahul Verma", "UKG - A")), List.of(), TODAY);
        assertThat(problems).hasSize(1);
        assertThat(problems.get(0)).containsEntry("kind", "CLASS_CLASH");
        assertThat((String) problems.get(0).get("message"))
                .contains("UKG - A has two lessons on Wednesday, period 1: SCIENCE (Arjun Mehta) and HINDI (Rahul Verma)")
                .contains("Move or remove one of them");
        assertThat(periods(problems.get(0))).allSatisfy(x -> assertThat(x).containsEntry("canMove", true).containsEntry("canRemove", true));
    }

    @Test
    void aTeacherInTwoClassesAtOnceIsListed() {
        var problems = TimetableProblemFinder.find(List.of(
                p(ukgA, sanjay, null, 1, 2, "PUBLISHED", null, null, "COMPUTER", "Sanjay Patil", "UKG - A"),
                p(ukgB, sanjay, null, 1, 2, "DRAFT", null, null, "COMPUTER", "Sanjay Patil", "UKG - B")), List.of(), TODAY);
        assertThat(problems).singleElement().satisfies(x -> {
            assertThat(x).containsEntry("kind", "TEACHER_CLASH");
            assertThat((String) x.get("message")).contains("Sanjay Patil is in two classes on Monday, period 2");
        });
    }

    @Test
    void aRoomUsedTwiceIsListed() {
        var problems = TimetableProblemFinder.find(List.of(
                p(ukgA, arjun, room, 2, 3, "PUBLISHED", null, null, "SCIENCE", "Arjun Mehta", "UKG - A"),
                p(ukgB, rahul, room, 2, 3, "PUBLISHED", null, null, "HINDI", "Rahul Verma", "UKG - B")), List.of(), TODAY);
        assertThat(problems).singleElement().satisfies(x -> assertThat(x).containsEntry("kind", "ROOM_CLASH"));
    }

    @Test
    void differentClassesTeachersAndRoomsAtTheSameTimeAreFine() {
        assertThat(TimetableProblemFinder.find(List.of(
                p(ukgA, arjun, null, 1, 1, "PUBLISHED", null, null, "SCIENCE", "Arjun Mehta", "UKG - A"),
                p(ukgB, rahul, null, 1, 1, "PUBLISHED", null, null, "HINDI", "Rahul Verma", "UKG - B")), List.of(), TODAY))
                .isEmpty();
    }

    @Test
    void aMadeDraftIsNotComparedWithTheLiveTimetableItReplaces() {
        assertThat(TimetableProblemFinder.find(List.of(
                p(ukgA, arjun, null, 1, 1, "PUBLISHED", otherRun, "PUBLISHED", "SCIENCE", "Arjun Mehta", "UKG - A"),
                p(ukgA, rahul, null, 1, 1, "DRAFT", run, "DRAFT", "HINDI", "Rahul Verma", "UKG - A")), List.of(), TODAY))
                .isEmpty();
    }

    @Test
    void aPeriodPublishedOnItsOwnCanBePutBackBeforeItStarts() {
        var problems = TimetableProblemFinder.find(List.of(
                p(ukgA, rahul, null, 1, 1, "PUBLISHED", run, "DRAFT", "HINDI", "Rahul Verma", "UKG - A")), List.of(), TODAY);
        assertThat(problems).singleElement().satisfies(x -> {
            assertThat(x).containsEntry("kind", "PUBLISHED_ALONE");
            assertThat((String) x.get("message")).contains("HINDI for UKG - A on Monday, period 1 was published on its own")
                    .contains("Put it back into the draft");
            assertThat(periods(x).get(0)).containsEntry("canReturnToDraft", true).containsEntry("canRemove", false);
        });
    }

    @Test
    void aPeriodPublishedOnItsOwnThatAlreadyStartedCannotBePutBack() {
        var problems = TimetableProblemFinder.find(List.of(
                p(ukgA, rahul, null, 1, 1, "PUBLISHED", run, "DRAFT", "HINDI", "Rahul Verma", "UKG - A")),
                List.of(), YEAR.plusDays(3));
        assertThat((String) problems.get(0).get("message")).contains("already started");
        assertThat(periods(problems.get(0)).get(0)).containsEntry("canReturnToDraft", false);
    }

    @Test
    void periodsTheMadeTimetableCouldNotPlaceAreListed() {
        var problems = TimetableProblemFinder.find(List.of(), List.of(new DraftRun(run, 20)), TODAY);
        assertThat(problems).singleElement().satisfies(x -> {
            assertThat(x).containsEntry("kind", "UNPLACED");
            assertThat((String) x.get("message")).contains("could not find a place for 20 periods");
        });
    }
}
