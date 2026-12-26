package com.edu360.api.campusops;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.ResultSetExtractor;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.test.util.ReflectionTestUtils;

import com.edu360.api.audit.AuditLogService;
import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.exception.BusinessRuleViolationException;
import com.edu360.api.identity.UserType;
import com.edu360.api.rbac.PermissionDecision;
import com.edu360.api.rbac.PermissionEvaluatorService;
import com.edu360.api.student.TeacherSectionAccess;

/** TPA-29 / CT-11 / CT-12: a teacher writes only to their own classes; other roles are unchanged. */
class CampusTeacherOwnClassTest {
    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    private final PermissionEvaluatorService permissions = mock(PermissionEvaluatorService.class);
    private final TeacherSectionAccess teachers = mock(TeacherSectionAccess.class);
    private final CampusOperationsService service =
            new CampusOperationsService(jdbc, permissions, mock(AuditLogService.class));
    private final UUID tenant = UUID.randomUUID(), institution = UUID.randomUUID(), user = UUID.randomUUID();
    private final UUID own = UUID.randomUUID(), other = UUID.randomUUID(), student = UUID.randomUUID();
    private final TenantPrincipal actor = new TenantPrincipal(tenant, user, UserType.STAFF, "Teacher", false);

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(service, "teacherAccess", teachers);
        when(permissions.can(any(), anyString(), any(), any())).thenReturn(PermissionDecision.allow());
        when(teachers.isRestricted()).thenReturn(true);
        when(teachers.listableSections(tenant, user)).thenReturn(Set.of(own));
        // the chosen audience exists in this institution
        when(jdbc.queryForObject(anyString(), eq(Integer.class), any(), any(), any())).thenReturn(1);
    }

    private static String code(Throwable t) {
        return (String) ReflectionTestUtils.getField(t, "errorCode");
    }

    private static void assertRefused(org.assertj.core.api.ThrowableAssert.ThrowingCallable call, String errorCode) {
        assertThatThrownBy(call).isInstanceOf(BusinessRuleViolationException.class)
                .satisfies(t -> assertThat(code(t)).isEqualTo(errorCode));
    }

    // ---- audience options ----------------------------------------------------------------------------------

    private void twoOptions() {
        when(jdbc.queryForList(anyString(), any(Object[].class)))
                .thenReturn(List.of(Map.of("value", own, "label", "A"), Map.of("value", other, "label", "B")));
    }

    @Test
    void aTeacherIsOfferedOnlyOwnSections() {
        twoOptions();

        assertThat(service.messageAudienceOptions(tenant, actor, institution, "SECTION"))
                .extracting(o -> o.get("value")).containsExactly(own);
        assertThat(service.noticeAudienceOptions(tenant, actor, institution, "SECTION"))
                .extracting(o -> o.get("value")).containsExactly(own);
    }

    @ParameterizedTest
    @ValueSource(strings = {"CLASS", "SEMESTER", "PROGRAM"})
    @SuppressWarnings("unchecked")
    void aTeacherIsOfferedAWholeGroupOnlyWhenEverySectionIsTheirs(String kind) {
        twoOptions();
        when(jdbc.query(contains("bool_and"), any(RowMapper.class), any(Object[].class))).thenReturn(List.of(own));

        assertThat(service.messageAudienceOptions(tenant, actor, institution, kind))
                .extracting(o -> o.get("value")).containsExactly(own);
    }

    @Test
    void otherRolesAreOfferedEverySection() {
        twoOptions();
        when(teachers.isRestricted()).thenReturn(false);

        assertThat(service.messageAudienceOptions(tenant, actor, institution, "SECTION")).hasSize(2);
    }

    // ---- notices and group messages ------------------------------------------------------------------------

    private NoticeBulletinController.NoticeRequest notice(UUID section) {
        return new NoticeBulletinController.NoticeRequest(institution, "Trip", "Bring water.", List.of(), null, null,
                false, false, "SECTION", section, null, false);
    }

    @Test
    void aNoticeDraftForAnotherClassIsRefused() {
        assertRefused(() -> service.saveNoticeDraft(tenant, actor, notice(other)), "AUDIENCE_NOT_OWN_CLASS");
        verify(jdbc, never()).update(anyString(), any(Object[].class));
    }

    @Test
    void aNoticeDraftForOwnClassIsSaved() {
        assertThat(service.saveNoticeDraft(tenant, actor, notice(own))).containsEntry("status", "DRAFT");
    }

    @Test
    void otherRolesMayDraftForAnyClass() {
        when(teachers.isRestricted()).thenReturn(false);

        assertThat(service.saveNoticeDraft(tenant, actor, notice(other))).containsEntry("status", "DRAFT");
    }

    @SuppressWarnings("unchecked")
    private void storedDraft(UUID section) {
        when(jdbc.query(anyString(), any(ResultSetExtractor.class), any(Object[].class))).thenReturn(Map.of(
                "createdBy", user, "approvalRequired", false, "status", "DRAFT", "urgent", false, "kind", "SECTION",
                "audienceId", Optional.of(section)));
    }

    @Test
    void publishingADraftForAClassNoLongerTheirsIsRefused() {
        storedDraft(other);

        assertRefused(() -> service.publishNoticeDraft(tenant, actor, institution, UUID.randomUUID()),
                "AUDIENCE_NOT_OWN_CLASS");
        verify(jdbc, never()).update(anyString(), any(Object[].class));
    }

    @Test
    void publishingADraftForOwnClassWorks() {
        storedDraft(own);

        assertThat(service.publishNoticeDraft(tenant, actor, institution, UUID.randomUUID()))
                .containsEntry("status", "PUBLISHED");
    }

    @Test
    void aGroupMessageToAnotherClassIsRefused() {
        assertRefused(() -> service.dispatchGroup(tenant, actor, new CommunicationDispatchController.GroupDispatchRequest(
                institution, "PARENT", "SECTION", other, UUID.randomUUID(), List.of("SMS"))), "AUDIENCE_NOT_OWN_CLASS");
        verify(jdbc, never()).queryForList(anyString(), any(Object[].class));
        verify(jdbc, never()).update(anyString(), any(Object[].class));
    }

    // ---- direct messages -----------------------------------------------------------------------------------

    private CommunicationDispatchController.DispatchRequest toStudent(String... channels) {
        return new CommunicationDispatchController.DispatchRequest(institution, null, null, null, null, "Hello",
                List.of(channels), false, student);
    }

    @SuppressWarnings("unchecked")
    private void studentContact(String email, String mobile) {
        when(jdbc.query(contains("FROM app.student_profile sp"), any(RowMapper.class), any(Object[].class)))
                .thenReturn(List.of(new CampusOperationsService.StudentRef(student, null, "Asha", email, mobile)));
    }

    @SuppressWarnings("unchecked")
    private void guardianIs(CampusOperationsService.Contact... contacts) {
        when(jdbc.query(contains("gl.contact_authorized"), any(RowMapper.class), any(Object[].class)))
                .thenReturn(List.of((Object[]) contacts));
    }

    private void levelIs(TeacherSectionAccess.Level level) {
        when(teachers.studentLevel(tenant, user, student)).thenReturn(level);
    }

    @Test
    void aMessageToAStudentOutsideOwnClassesIsRefused() {
        studentContact("s@example.test", null);
        levelIs(TeacherSectionAccess.Level.NONE);

        assertRefused(() -> service.dispatch(tenant, actor, toStudent("EMAIL")), "RECIPIENT_NOT_OWN_CLASS");
        verify(jdbc, never()).update(anyString(), any(Object[].class));
    }

    @ParameterizedTest
    @ValueSource(strings = {"BASIC", "FULL"})
    void aMessageToATaughtStudentIsSaved(String level) {
        studentContact("s@example.test", null);
        levelIs(TeacherSectionAccess.Level.valueOf(level));

        assertThat(service.dispatch(tenant, actor, toStudent("EMAIL"))).containsEntry("status", "WAITING_PROVIDER");
    }

    @SuppressWarnings("unchecked")
    private void parentAccountOfStudent(UUID recipient, List<UUID> students) {
        when(jdbc.queryForMap(anyString(), any(Object[].class))).thenReturn(Map.of("email", "p@example.test"));
        when(jdbc.query(contains("UNION"), any(RowMapper.class), any(Object[].class))).thenReturn((List) students);
    }

    private CommunicationDispatchController.DispatchRequest toUser(UUID recipient) {
        return new CommunicationDispatchController.DispatchRequest(institution, recipient, null, null, null, "Hello",
                List.of("EMAIL"), false);
    }

    @Test
    void aMessageToTheParentOfAStudentOutsideOwnClassesIsRefused() {
        UUID parent = UUID.randomUUID();
        parentAccountOfStudent(parent, List.of(student));
        levelIs(TeacherSectionAccess.Level.NONE);

        assertRefused(() -> service.dispatch(tenant, actor, toUser(parent)), "RECIPIENT_NOT_OWN_CLASS");
        verify(jdbc, never()).update(anyString(), any(Object[].class));
    }

    @Test
    @SuppressWarnings("unchecked")
    void aParentWhoIsNotActivatedYetStillCountsAsAParent() {
        UUID parent = UUID.randomUUID();
        parentAccountOfStudent(parent, List.of(student));
        levelIs(TeacherSectionAccess.Level.NONE);

        assertRefused(() -> service.dispatch(tenant, actor, toUser(parent)), "RECIPIENT_NOT_OWN_CLASS");
        ArgumentCaptor<String> sql = ArgumentCaptor.forClass(String.class);
        verify(jdbc, org.mockito.Mockito.atLeastOnce()).query(sql.capture(), any(RowMapper.class), any(Object[].class));
        assertThat(sql.getAllValues()).filteredOn(q -> q.contains("UNION")).isNotEmpty()
                .noneMatch(q -> q.contains("gl.status"));
    }

    @Test
    void aTeacherMayStillWriteToStaff() {
        UUID colleague = UUID.randomUUID();
        parentAccountOfStudent(colleague, List.of());

        assertThat(service.dispatch(tenant, actor, toUser(colleague))).containsEntry("status", "WAITING_PROVIDER");
    }

    @Test
    void aStudentWithoutAContactIsReachedThroughTheGuardian() {
        studentContact(null, null);
        levelIs(TeacherSectionAccess.Level.FULL);
        guardianIs(new CampusOperationsService.Contact(null, "guardian@example.test", "+919876500002"));

        assertThat(service.dispatch(tenant, actor, toStudent("IN_APP", "SMS"))).containsEntry("status", "WAITING_PROVIDER");

        ArgumentCaptor<Object[]> args = ArgumentCaptor.forClass(Object[].class);
        verify(jdbc).update(contains("INSERT INTO app.message_dispatch"), args.capture());
        assertThat(args.getValue()).contains("SMS", "+919876500002", "guardian@example.test", student)
                .doesNotContain("IN_APP");
    }

    @Test
    void anInAppOnlyMessageCannotReachAGuardianWhoNeverSignedIn() {
        studentContact(null, null);
        levelIs(TeacherSectionAccess.Level.FULL);
        guardianIs(new CampusOperationsService.Contact(null, "guardian@example.test", null));

        assertThatThrownBy(() -> service.dispatch(tenant, actor, toStudent("IN_APP")))
                .hasMessageContaining("has not signed in");
    }

    @Test
    void aStudentWithNoContactAndNoGuardianIsNotReachable() {
        studentContact(null, null);
        levelIs(TeacherSectionAccess.Level.FULL);
        guardianIs();

        assertThatThrownBy(() -> service.dispatch(tenant, actor, toStudent("SMS")))
                .hasMessageContaining("no guardian to contact")
                .satisfies(t -> assertThat(code(t)).isEqualTo("STUDENT_NOT_REACHABLE"));
    }

    // ---- templates -----------------------------------------------------------------------------------------

    @ParameterizedTest
    @ValueSource(strings = {"Parent meeting", "parent_meeting", "A", ""})
    void anInvalidTemplateNameIsRefusedByName(String name) {
        assertRefused(() -> service.saveMessageTemplate(tenant, actor,
                new CommunicationDispatchController.TemplateRequest(institution, name, "SMS", null, "Hello")),
                "MESSAGE_TEMPLATE_NAME_INVALID");
        verify(jdbc, never()).update(anyString(), any(Object[].class));
    }
}
