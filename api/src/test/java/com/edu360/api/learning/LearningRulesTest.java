package com.edu360.api.learning;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentMatchers;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.mock.web.MockMultipartFile;

import com.edu360.api.academic.AssignmentService;
import com.edu360.api.audit.AuditLogService;
import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.exception.BusinessRuleViolationException;
import com.edu360.api.exception.UnauthorizedException;
import com.edu360.api.files.FileService;
import com.edu360.api.identity.UserType;
import com.edu360.api.rbac.PermissionDecision;
import com.edu360.api.rbac.PermissionEvaluatorService;
import com.edu360.api.rbac.RbacScope;
import com.edu360.api.student.TeacherSectionAccess;
import com.fasterxml.jackson.databind.ObjectMapper;

/** The refusals of the learning features that need no database. The SQL itself is tested by LearningFeaturesIT. */
class LearningRulesTest {
    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    private final PermissionEvaluatorService permissions = mock(PermissionEvaluatorService.class);
    private final AuditLogService audit = mock(AuditLogService.class);
    private final TeacherSectionAccess teachers = mock(TeacherSectionAccess.class);
    private final LearningAccess access = new LearningAccess(jdbc, permissions);
    private final StudyMaterialService materials = new StudyMaterialService(jdbc, access, teachers, audit);
    private final SyllabusService syllabi = new SyllabusService(jdbc, access, teachers, audit);
    private final SubjectGroupService groups = new SubjectGroupService(jdbc, access, audit);
    private final HomeworkStatusService homework = new HomeworkStatusService(jdbc, access, teachers, audit);
    private final UUID tenant = UUID.randomUUID(), institution = UUID.randomUUID(), id = UUID.randomUUID(), user = UUID.randomUUID();
    private final TenantPrincipal staff = person(UserType.STAFF);

    @BeforeEach
    void everythingAllowed() {
        when(permissions.ownScope(any())).thenReturn(RbacScope.institution(institution));
        when(permissions.targetScope(any(), any(), any())).thenReturn(RbacScope.institution(institution));
        when(permissions.can(any(), anyString(), any(), any())).thenReturn(PermissionDecision.allow());
    }

    private TenantPrincipal person(UserType type) { return new TenantPrincipal(tenant, user, type, "Someone", false); }

    private void noPermission() {
        when(permissions.can(any(), anyString(), any(), any())).thenReturn(PermissionDecision.deny("ACTION_NOT_GRANTED", "no"));
        doThrow(new UnauthorizedException("no")).when(permissions).authorize(any(), anyString(), any(), any());
    }

    /** Every read of one record answers with this row. */
    private void stored(Map<String, Object> row) {
        when(jdbc.queryForList(anyString(), any(Object[].class))).thenReturn(List.of(new HashMap<>(row)));
        when(jdbc.query(contains("SELECT co.course_offering_id"), ArgumentMatchers.<RowMapper<Object>>any(), any(Object[].class)))
                .thenReturn(List.of(new LearningAccess.Offering(id, institution, id, id, id, null, null, "ACTIVE")));
    }

    private void refused(String code, Runnable call) {
        assertThatThrownBy(call::run).isInstanceOfSatisfying(BusinessRuleViolationException.class, ex -> assertThat(ex.getErrorCode()).isEqualTo(code));
    }

    private void nothingWritten() {
        verify(jdbc, never()).update(anyString(), any(Object[].class));
        verify(jdbc, never()).batchUpdate(anyString(), ArgumentMatchers.<List<Object[]>>any());
        verifyNoInteractions(audit);
    }

    private Stream<Runnable> everyStaffCall(TenantPrincipal who) {
        return Stream.of(
                () -> materials.list(tenant, who, institution),
                () -> materials.choices(tenant, who, institution),
                () -> materials.create(tenant, who, material("Notes", id, null)),
                () -> materials.archive(tenant, who, id, "1"),
                () -> syllabi.list(tenant, who, institution),
                () -> syllabi.create(tenant, who, new SyllabusService.CreateRequest(institution, id, null, "Text", null)),
                () -> syllabi.update(tenant, who, id, new SyllabusService.UpdateRequest("Text", null), "1"),
                () -> syllabi.publish(tenant, who, id, "1"),
                () -> groups.list(tenant, who, institution),
                () -> groups.create(tenant, who, new SubjectGroupService.CreateRequest(institution, id, "Group")),
                () -> groups.update(tenant, who, id, new SubjectGroupService.UpdateRequest("Group", null), "1"),
                () -> groups.members(tenant, who, id),
                () -> groups.addMembers(tenant, who, id, new SubjectGroupService.MembersRequest(List.of(id))),
                () -> groups.removeMember(tenant, who, id, id),
                () -> homework.list(tenant, who, id),
                () -> homework.mark(tenant, who, id, new HomeworkStatusService.Batch(List.of())));
    }

    private StudyMaterialService.CreateRequest material(String title, UUID section, UUID group) {
        return new StudyMaterialService.CreateRequest(institution, id, section, group, title, null, id);
    }

    @ParameterizedTest
    @EnumSource(value = UserType.class, names = {"STUDENT", "GUARDIAN"})
    void studentsAndParentsCannotUseAnyStaffCall(UserType type) {
        everyStaffCall(person(type)).forEach(call ->
                assertThatThrownBy(call::run).isInstanceOf(UnauthorizedException.class).hasMessageContaining("This page is for staff"));
        verifyNoInteractions(jdbc);
    }

    @Test
    void withoutThePermissionEveryCallIsRefusedAndNothingIsWritten() {
        stored(Map.of("institutionId", institution, "subjectId", id, "courseOfferingId", id, "status", "DRAFT", "uploadedBy", user, "institution_id", institution));
        noPermission();
        everyStaffCall(staff).forEach(call -> assertThatThrownBy(call::run).isInstanceOf(UnauthorizedException.class).hasMessage("no"));
        nothingWritten();
    }

    @Test
    void studyMaterialNeedsATitleOneAudienceAndAFile() {
        refused("VALIDATION_FAILED", () -> materials.create(tenant, staff, material(" ", id, null)));
        refused("VALIDATION_FAILED", () -> materials.create(tenant, staff, material("x".repeat(201), id, null)));
        refused("VALIDATION_FAILED", () -> materials.create(tenant, staff, material("Notes", null, null)));
        refused("VALIDATION_FAILED", () -> materials.create(tenant, staff, material("Notes", id, id)));
        refused("VALIDATION_FAILED", () -> materials.create(tenant, staff, new StudyMaterialService.CreateRequest(institution, id, id, null, "Notes", null, null)));
        refused("VALIDATION_FAILED", () -> materials.create(tenant, staff, new StudyMaterialService.CreateRequest(institution, id, id, null, "Notes", "x".repeat(2001), id)));
        nothingWritten();
    }

    @Test
    void onlyTheUploaderArchivesMaterial() {
        stored(Map.of("institutionId", institution, "uploadedBy", UUID.randomUUID(), "status", "ACTIVE"));
        refused("STUDY_MATERIAL_OWNER_REQUIRED", () -> materials.archive(tenant, staff, id, "1"));
        nothingWritten();
    }

    @Test
    void aChangedRecordIsNotOverwritten() {
        stored(Map.of("institutionId", institution, "uploadedBy", user, "status", "ACTIVE", "subjectId", id, "courseOfferingId", id, "groupName", "Group"));
        when(jdbc.update(anyString(), any(Object[].class))).thenReturn(0);
        refused("VERSION_CONFLICT", () -> materials.archive(tenant, staff, id, "1"));
        refused("VERSION_CONFLICT", () -> groups.update(tenant, staff, id, new SubjectGroupService.UpdateRequest("New name", null), "1"));
        stored(Map.of("institutionId", institution, "subjectId", id, "status", "DRAFT"));
        refused("VERSION_CONFLICT", () -> syllabi.update(tenant, staff, id, new SyllabusService.UpdateRequest("Text", null), "1"));
        refused("VERSION_CONFLICT", () -> syllabi.publish(tenant, staff, id, "1"));
        verifyNoInteractions(audit);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "*", "abc", "0", "-1"})
    void aMissingOrBadVersionIsRefused(String value) {
        refused("IF_MATCH_REQUIRED", () -> LearningAccess.requireVersion(value));
    }

    @ParameterizedTest
    @ValueSource(strings = {"7", "\"7\"", "W/\"7\"", " 7 "})
    void theVersionIsReadFromEveryHeaderForm(String value) { assertThat(LearningAccess.requireVersion(value)).isEqualTo(7); }

    @Test
    void aSyllabusNeedsTextOrAFileAndAPublishedOneIsFixed() {
        stored(Map.of("institutionId", institution, "subjectId", id, "status", "DRAFT"));
        refused("VALIDATION_FAILED", () -> syllabi.update(tenant, staff, id, new SyllabusService.UpdateRequest("  ", null), "1"));
        refused("VALIDATION_FAILED", () -> syllabi.update(tenant, staff, id, new SyllabusService.UpdateRequest("x".repeat(50_001), null), "1"));
        refused("VALIDATION_FAILED", () -> syllabi.create(tenant, staff, new SyllabusService.CreateRequest(institution, null, null, "Text", null)));
        stored(Map.of("institutionId", institution, "subjectId", id, "status", "PUBLISHED"));
        refused("INVALID_STATUS_CHANGE", () -> syllabi.update(tenant, staff, id, new SyllabusService.UpdateRequest("Text", null), "1"));
        refused("INVALID_STATUS_CHANGE", () -> syllabi.publish(tenant, staff, id, "1"));
        nothingWritten();
    }

    @Test
    void groupInputIsChecked() {
        stored(Map.of("institutionId", institution, "courseOfferingId", id, "status", "ACTIVE", "groupName", "Group"));
        refused("VALIDATION_FAILED", () -> groups.create(tenant, staff, new SubjectGroupService.CreateRequest(institution, id, " ")));
        refused("VALIDATION_FAILED", () -> groups.create(tenant, staff, new SubjectGroupService.CreateRequest(institution, id, "x".repeat(101))));
        refused("VALIDATION_FAILED", () -> groups.update(tenant, staff, id, new SubjectGroupService.UpdateRequest(null, "DELETED"), "1"));
        refused("VALIDATION_FAILED", () -> groups.addMembers(tenant, staff, id, new SubjectGroupService.MembersRequest(null)));
        nothingWritten();
    }

    @Test
    void homeworkInputIsChecked() {
        UUID student = UUID.randomUUID();
        stored(Map.of("institution_id", institution, "section_id", id, "course_offering_id", id, "teacher_user_id", user, "class_id", id, "status", "PUBLISHED", "title", "Work"));
        when(jdbc.query(contains("app.student_enrollment"), ArgumentMatchers.<RowMapper<Object>>any(), any(Object[].class))).thenReturn(List.of(student));
        HomeworkStatusService.Item good = new HomeworkStatusService.Item(student, "COMPLETED", null);
        refused("VALIDATION_FAILED", () -> homework.mark(tenant, staff, id, null));
        refused("VALIDATION_FAILED", () -> homework.mark(tenant, staff, id, new HomeworkStatusService.Batch(List.of())));
        refused("VALIDATION_FAILED", () -> homework.mark(tenant, staff, id, new HomeworkStatusService.Batch(List.of(new HomeworkStatusService.Item(student, "DONE", null)))));
        refused("VALIDATION_FAILED", () -> homework.mark(tenant, staff, id, new HomeworkStatusService.Batch(List.of(new HomeworkStatusService.Item(student, "PENDING", "x".repeat(1001))))));
        refused("VALIDATION_FAILED", () -> homework.mark(tenant, staff, id, new HomeworkStatusService.Batch(List.of(good, good))));
        refused("REFERENCE_NOT_FOUND", () -> homework.mark(tenant, staff, id, new HomeworkStatusService.Batch(List.of(new HomeworkStatusService.Item(UUID.randomUUID(), "PENDING", null)))));
        nothingWritten();
    }

    @Test
    void workThatIsAlreadyHandedInIsRefusedBeforeTheFileIsStored() {
        FileService files = mock(FileService.class);
        AssignmentService assignments = new AssignmentService(jdbc, files, permissions, new ObjectMapper());
        when(jdbc.queryForMap(anyString(), any(Object[].class))).thenReturn(Map.of("institution_id", institution,
                "due_at", Timestamp.from(Instant.now().plusSeconds(3600)), "allow_late_submission", false, "max_marks", BigDecimal.TEN,
                "late_penalty_percent_per_day", BigDecimal.ZERO, "status", "PUBLISHED"));
        when(jdbc.queryForObject(anyString(), eq(Boolean.class), any(Object[].class))).thenReturn(true);
        refused("ALREADY_SUBMITTED", () -> assignments.submit(tenant, person(UserType.STUDENT), id, id, institution, new MockMultipartFile("file", new byte[] {1})));
        verifyNoInteractions(files);
    }
}
