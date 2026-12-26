package com.edu360.api.academic;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.ResultSetExtractor;

import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.exception.BusinessRuleViolationException;
import com.edu360.api.exception.ResourceNotFoundException;
import com.edu360.api.files.FileService;
import com.edu360.api.identity.UserType;
import com.edu360.api.rbac.PermissionDecision;
import com.edu360.api.rbac.PermissionEvaluatorService;
import com.edu360.api.student.TeacherSectionAccess;
import com.fasterxml.jackson.databind.ObjectMapper;

/** CT-02 and CT-05: no work with a due date in the past, and a teacher reads only their own classes' work. */
class AssignmentServiceOwnClassRulesTest {
    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    private final PermissionEvaluatorService permissions = mock(PermissionEvaluatorService.class);
    private final TeacherSectionAccess teachers = mock(TeacherSectionAccess.class);
    private final AssignmentService service =
            new AssignmentService(jdbc, mock(FileService.class), permissions, new ObjectMapper());
    private final UUID tenant = UUID.randomUUID(), user = UUID.randomUUID(), institution = UUID.randomUUID();
    private final UUID ownSection = UUID.randomUUID(), otherSection = UUID.randomUUID(), assignment = UUID.randomUUID();
    private final TenantPrincipal teacher = new TenantPrincipal(tenant, user, UserType.STAFF, "Teacher", false);

    @BeforeEach
    void setUp() {
        service.setTeacherSectionAccess(teachers);
        when(permissions.can(any(), anyString(), any(), any())).thenReturn(PermissionDecision.allow());
        when(teachers.listableSections(tenant, user)).thenReturn(Set.of(ownSection));
    }

    private static Instant yesterday() {
        return Instant.now().minus(1, ChronoUnit.DAYS);
    }

    private void draftDue(Instant due) {
        when(jdbc.queryForMap(anyString(), any(Object[].class))).thenReturn(Map.of("institution_id", institution,
                "teacher_user_id", user, "status", "DRAFT", "due_at", Timestamp.from(due)));
    }

    @SuppressWarnings("unchecked")
    private void stored(UUID writer, UUID section) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("assignmentId", assignment);
        row.put("institutionId", institution);
        row.put("sectionId", section);
        row.put("teacherUserId", writer);
        when(jdbc.query(anyString(), any(ResultSetExtractor.class), any(Object[].class))).thenReturn(row);
    }

    @Test
    void createRefusesADueDateInThePast() {
        assertThatThrownBy(() -> service.create(tenant, teacher, new CreateAssignmentRequest(institution, ownSection,
                UUID.randomUUID(), "Work", null, BigDecimal.TEN, yesterday(), false, null, null)))
                .isInstanceOf(BusinessRuleViolationException.class)
                .extracting("errorCode").isEqualTo("ASSIGNMENT_DUE_PASSED");
        verify(jdbc, never()).update(anyString(), any(Object[].class));
    }

    @Test
    void publishRefusesADraftWhoseDueDateHasPassed() {
        draftDue(yesterday());

        assertThatThrownBy(() -> service.changeStatus(tenant, teacher, assignment, "DRAFT", "PUBLISHED"))
                .isInstanceOf(BusinessRuleViolationException.class)
                .extracting("errorCode").isEqualTo("ASSIGNMENT_DUE_PASSED");
        verify(jdbc, never()).update(anyString(), any(Object[].class));
    }

    @Test
    void publishAllowsADueDateInTheFuture() {
        draftDue(Instant.now().plus(1, ChronoUnit.DAYS));
        stored(user, ownSection);

        service.changeStatus(tenant, teacher, assignment, "DRAFT", "PUBLISHED");

        verify(jdbc).update(contains("UPDATE app.assignment SET status"), any(Object[].class));
    }

    @Test
    void closingPastDueWorkIsStillAllowed() {
        when(jdbc.queryForMap(anyString(), any(Object[].class))).thenReturn(Map.of("institution_id", institution,
                "teacher_user_id", user, "status", "PUBLISHED", "due_at", Timestamp.from(yesterday())));
        stored(user, ownSection);

        service.changeStatus(tenant, teacher, assignment, "PUBLISHED", "CLOSED");

        verify(jdbc).update(contains("UPDATE app.assignment SET status"), any(Object[].class));
    }

    private Map<String, Object> listRow(String title, UUID writer, UUID section) {
        return Map.of("title", title, "teacher_user_id", writer, "section_id", section);
    }

    private List<Map<String, Object>> threeRows() {
        List<Map<String, Object>> rows = List.of(listRow("mine", user, otherSection),
                listRow("my section", UUID.randomUUID(), ownSection),
                listRow("another class", UUID.randomUUID(), otherSection));
        when(jdbc.queryForList(anyString(), any(Object[].class))).thenReturn(rows);
        return rows;
    }

    @Test
    void aTeachersListHasOnlyOwnWorkAndOwnSections() {
        threeRows();
        when(teachers.isRestricted()).thenReturn(true);

        assertThat(service.list(tenant, teacher, institution, null)).extracting(row -> row.get("title"))
                .containsExactly("mine", "my section");
    }

    @Test
    void otherRolesListEverything() {
        List<Map<String, Object>> rows = threeRows();

        assertThat(service.list(tenant, teacher, institution, null)).isEqualTo(rows);
    }

    @Test
    void aTeacherCannotOpenAnotherClasssWork() {
        when(teachers.isRestricted()).thenReturn(true);
        stored(UUID.randomUUID(), otherSection);

        assertThatThrownBy(() -> service.get(tenant, teacher, assignment))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void aTeacherOpensOwnWorkAndOwnSectionsWork() {
        when(teachers.isRestricted()).thenReturn(true);
        stored(user, otherSection);
        assertThat(service.get(tenant, teacher, assignment)).containsEntry("sectionId", otherSection);

        stored(UUID.randomUUID(), ownSection);
        assertThat(service.get(tenant, teacher, assignment)).containsEntry("sectionId", ownSection);
    }

    @Test
    void otherRolesOpenAnyWork() {
        stored(UUID.randomUUID(), otherSection);

        assertThat(service.get(tenant, teacher, assignment)).containsEntry("sectionId", otherSection);
    }
}
