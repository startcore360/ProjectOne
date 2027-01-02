package com.edu360.api.academic.service;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.edu360.api.exception.BusinessRuleViolationException;
import com.edu360.api.rbac.PermissionEvaluatorService;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.ResultSetExtractor;

/** Moving or adding a lesson where the class, the teacher or the room is already busy is refused in plain words. */
class TimetableClashMessageTest {
    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    private final TimetableService service = new TimetableService(jdbc, mock(PermissionEvaluatorService.class));
    private final UUID tenant = UUID.randomUUID(), institution = UUID.randomUUID(), session = UUID.randomUUID();
    private final UUID ukgA = UUID.randomUUID(), allocation = UUID.randomUUID(), room = UUID.randomUUID();

    @BeforeEach
    @SuppressWarnings("unchecked")
    void lookups() {
        when(jdbc.query(anyString(), any(ResultSetExtractor.class), any(Object[].class))).thenAnswer(call -> {
            String sql = call.getArgument(0);
            return sql.contains("subject_name") ? "COMPUTER" : UUID.randomUUID();
        });
    }

    private Map<String, Object> other(boolean sameClass, boolean sameTeacher, boolean sameRoom) {
        Map<String, Object> row = new HashMap<>();
        row.put("subject_name", "SCIENCE");
        row.put("class_name", sameClass ? "UKG A" : "UKG B");
        row.put("group_name", null);
        row.put("teacher_name", sameTeacher ? "Sanjay Patil" : "Arjun Mehta");
        row.put("room_name", "Room 110");
        row.put("same_class", sameClass);
        row.put("same_group", false);
        row.put("same_teacher", sameTeacher);
        row.put("same_room", sameRoom);
        return row;
    }

    private void check() {
        service.ensureNoClash(tenant, institution, session, UUID.randomUUID(), null, false, ukgA, null, allocation,
                room, 3, 1, LocalTime.of(8, 0), LocalTime.of(8, 45), LocalDate.of(2027, 1, 1), LocalDate.of(2028, 1, 1));
    }

    @Test
    void classAlreadyHasALessonThen() {
        when(jdbc.queryForList(anyString(), any(Object[].class))).thenReturn(List.of(other(true, false, false)));
        assertThatThrownBy(this::check).isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("COMPUTER can't go on Wednesday, period 1")
                .hasMessageContaining("class UKG A already has SCIENCE with Arjun Mehta then")
                .hasMessageContaining("Choose a free period");
    }

    @Test
    void teacherIsTeachingAnotherClassThen() {
        when(jdbc.queryForList(anyString(), any(Object[].class))).thenReturn(List.of(other(false, true, false)));
        assertThatThrownBy(this::check).isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("Sanjay Patil is teaching SCIENCE to class UKG B then")
                .hasMessageContaining("Choose another period");
    }

    @Test
    void roomIsInUseThen() {
        when(jdbc.queryForList(anyString(), any(Object[].class))).thenReturn(List.of(other(false, false, true)));
        assertThatThrownBy(this::check).isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("Room 110 is used by class UKG B for SCIENCE then")
                .hasMessageContaining("Choose another room or another period");
    }

    @Test
    void anotherClassAtTheSameTimeWithADifferentTeacherAndRoomIsFine() {
        when(jdbc.queryForList(anyString(), any(Object[].class))).thenReturn(List.of(other(false, false, false)));
        assertThatCode(this::check).doesNotThrowAnyException();
    }

    /** BC-1: publishing one period builds this SQL; "AND" once ran into the next word and every publish failed. */
    @Test
    void theClashQueryKeepsItsWordsApartForEveryKindOfCheck() {
        when(jdbc.queryForList(anyString(), any(Object[].class))).thenReturn(List.of());
        for (boolean publishedOnly : new boolean[] {true, false}) {
            for (UUID run : new UUID[] {null, UUID.randomUUID()}) {
                service.ensureNoClash(tenant, institution, session, UUID.randomUUID(), run, publishedOnly, ukgA, null, allocation,
                        room, 1, 1, LocalTime.of(8, 0), LocalTime.of(9, 0), LocalDate.of(2027, 1, 1), null);
            }
        }
        org.mockito.ArgumentCaptor<String> sql = org.mockito.ArgumentCaptor.forClass(String.class);
        org.mockito.Mockito.verify(jdbc, org.mockito.Mockito.times(4)).queryForList(sql.capture(), any(Object[].class));
        org.assertj.core.api.Assertions.assertThat(sql.getAllValues()).allSatisfy(text ->
                org.assertj.core.api.Assertions.assertThat(text).containsPattern("AND \\(?o\\.status=").doesNotContainPattern("ANDo|AND\\(o"));
    }
}
