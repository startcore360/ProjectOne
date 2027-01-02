package com.edu360.api.academic;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.edu360.api.academic.CollegeMarksSubmissionService.Chain;
import com.edu360.api.academic.CollegeMarksSubmissionService.Paper;
import com.edu360.api.academic.CollegeMarksSubmissionService.Section;
import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.exception.BusinessRuleViolationException;
import com.edu360.api.rbac.PermissionEvaluatorService;
import com.edu360.api.rbac.ScopeType;
import com.edu360.api.tenant.IsolationMode;
import com.edu360.api.tenant.StandaloneCollegePolicy;
import com.edu360.api.tenant.TenantContext;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

/** UD-47: who approves college marks, and which sections may be sent. */
class CollegeMarksSubmissionServiceTest {
    private final UUID tenant = UUID.randomUUID(), institution = UUID.randomUUID(), department = UUID.randomUUID();
    private final UUID teacher = UUID.randomUUID(), hod = UUID.randomUUID(), principal = UUID.randomUUID();
    private final Section ready = new Section(UUID.randomUUID(), "A", 2, 0, 0, 0, 0);
    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    private final CollegeMarksSubmissionService service = new CollegeMarksSubmissionService(jdbc, mock(PermissionEvaluatorService.class));
    private final Paper paper = paper("COLLEGE", department);

    private Paper paper(String type, UUID department) {
        return new Paper(UUID.randomUUID(), institution, type, UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), department, null,
                LocalDate.of(2026, 12, 1), new BigDecimal("100"), "Optics", "Semester 1", "Mid term");
    }

    @BeforeEach
    void context() {
        TenantContext.set(tenant, IsolationMode.SHARED, null, "LIST", Set.of(institution), "PROFESSOR", ScopeType.INSTITUTION);
        world(List.of(ready), Set.of(ready.id()), null, List.of(hod), List.of(principal));
    }

    @AfterEach
    void clear() { TenantContext.clear(); }

    /** Answers every read of the service. The two role lists are told apart by the role in the query. */
    @SuppressWarnings("unchecked")
    private void world(List<Section> sections, Set<UUID> taught, Map<String, Object> last, List<UUID> hods, List<UUID> principals) {
        when(jdbc.query(contains("FROM app.exam_schedule es"), any(RowMapper.class), any(Object[].class))).thenReturn(List.of(paper));
        when(jdbc.query(contains("FROM app.section s"), any(RowMapper.class), any(Object[].class))).thenReturn(sections);
        when(jdbc.query(contains("subject_allocation"), any(RowMapper.class), any(Object[].class))).thenReturn(List.copyOf(taught));
        when(jdbc.queryForList(contains("ORDER BY ps.created_at DESC"), any(Object[].class))).thenReturn(last == null ? List.of() : List.of(last));
        when(jdbc.query(contains("DISTINCT ura.user_account_id"), any(RowMapper.class), any(Object[].class))).thenAnswer(call ->
                "HEAD_OF_DEPARTMENT".equals(call.getArguments()[3]) ? hods : principals);
    }

    private Map<String, Object> send() {
        return service.submit(tenant, new TenantPrincipal(tenant, teacher, null, "Teacher", false), paper.scheduleId());
    }

    private void refused(String code, String words) {
        assertThatThrownBy(this::send).isInstanceOfSatisfying(BusinessRuleViolationException.class, e -> {
            assertThat(e.getErrorCode()).isEqualTo(code);
            assertThat(e.getMessage()).contains(words);
        });
        verify(jdbc, never()).update(contains("INSERT INTO app.approval_request"), any(Object[].class));
    }

    @Test
    void theHeadOfDepartmentIsAskedFirst() {
        assertThat((List<?>) send().get("sent")).asString().contains("Semester 1-A (to the Head of Department, then the Principal)");
        verify(jdbc).update(contains("INSERT INTO app.approval_request"), any(), any(), eq(institution), eq("MARKS_COLLEGE"),
                eq("EXAM_PAPER_SUBMISSION"), any(), eq(teacher), eq("PROFESSOR"), eq(1), any(), any(), any(), any());
        verify(jdbc).update(contains("VALUES (?,?,?,1,"), any(), any(), any(), eq("HEAD_OF_DEPARTMENT"), eq("PENDING"), isNull(), isNull(),
                any(), any(), any(), any());
    }

    @Test
    void theHeadOfDepartmentStepIsSkippedOnlyWithAReason() {
        assertThat(service.chain(tenant, paper, teacher)).isEqualTo(new Chain(List.of(hod), null, "PRINCIPAL_COLLEGE"));
        assertThat(service.chain(tenant, paper, hod).skipReason()).isEqualTo(CollegeMarksSubmissionService.SKIP_SENT_BY_HOD);
        assertThat(service.chain(tenant, paper("COLLEGE", null), teacher).skipReason()).isEqualTo(CollegeMarksSubmissionService.SKIP_NO_HOD);
        world(List.of(ready), Set.of(), null, List.of(), List.of(principal));
        assertThat(service.chain(tenant, paper, teacher).skipReason()).isEqualTo(CollegeMarksSubmissionService.SKIP_NO_HOD);
        world(List.of(ready), Set.of(), null, List.of(principal), List.of(principal));
        assertThat(service.chain(tenant, paper, teacher).skipReason()).isEqualTo(CollegeMarksSubmissionService.SKIP_SAME_PERSON);
        UUID other = UUID.randomUUID();
        world(List.of(ready), Set.of(), null, List.of(principal), List.of(principal, other));
        assertThat(service.chain(tenant, paper, teacher).skipReason()).isNull();
    }

    @Test
    void aSkippedStepIsStoredAndTheRequestWaitsAtThePrincipal() {
        world(List.of(ready), Set.of(ready.id()), null, List.of(), List.of(principal));
        send();
        verify(jdbc).update(contains("INSERT INTO app.approval_request"), any(), any(), any(), any(), any(), any(), any(), any(), eq(2),
                any(), any(), any(), any());
        verify(jdbc).update(contains("VALUES (?,?,?,1,"), any(), any(), any(), any(), eq("SKIPPED"),
                eq(CollegeMarksSubmissionService.SKIP_NO_HOD), any(), any(), any(), any(), any());
    }

    private final Map<String, List<UUID>> posts = new java.util.HashMap<>();

    /** A standalone college whose posts are the ones in {@code posts}. */
    @SuppressWarnings("unchecked")
    private void standalone(boolean standalone) {
        when(jdbc.query(contains("DISTINCT ura.user_account_id"), any(RowMapper.class), any(Object[].class))).thenAnswer(call ->
                posts.getOrDefault((String) call.getArguments()[3], List.of()));
        StandaloneCollegePolicy policy = mock(StandaloneCollegePolicy.class);
        when(policy.isStandaloneCollege(tenant)).thenReturn(standalone);
        service.setStandaloneCollegePolicy(policy);
    }

    @Test
    void aStandaloneCollegeWithoutAPrincipalAsksManagementThenTheGoverningBody() {
        UUID owner = UUID.randomUUID(), trustee = UUID.randomUUID();
        standalone(true);
        posts.putAll(Map.of("HEAD_OF_DEPARTMENT", List.of(hod), "MANAGEMENT", List.of(owner), "GOVERNING_BODY_APPROVER", List.of(trustee)));
        assertThat(service.chain(tenant, paper, teacher)).isEqualTo(new Chain(List.of(hod), null, "MANAGEMENT"));
        assertThat(service.chain(tenant, paper, teacher).route()).isEqualTo("to the Head of Department, then Management");
        assertThat(service.chain(tenant, paper, owner).finalRole()).isEqualTo("GOVERNING_BODY_APPROVER"); // never the sender
        posts.put("HEAD_OF_DEPARTMENT", List.of(owner));
        assertThat(service.chain(tenant, paper, teacher).skipReason()).isEqualTo(CollegeMarksSubmissionService.SKIP_SAME_PERSON_NO_PRINCIPAL);
        posts.remove("MANAGEMENT");
        assertThat(service.chain(tenant, paper, hod).route()).isEqualTo("to the Head of Department, then the Governing Body Approver");
        posts.put("PRINCIPAL_COLLEGE", List.of(principal));
        assertThat(service.chain(tenant, paper, teacher).finalRole()).isEqualTo("PRINCIPAL_COLLEGE");
        posts.clear();
        refused("NO_APPROVER_AVAILABLE", "Management");
    }

    @Test
    void aUniversityCollegeWithoutAPrincipalIsStillRefused() {
        standalone(false);
        posts.putAll(Map.of("HEAD_OF_DEPARTMENT", List.of(hod), "MANAGEMENT", List.of(UUID.randomUUID())));
        refused("NO_APPROVER_AVAILABLE", "Principal");
    }

    @Test
    void noPrincipalOrOnlyTheSenderMeansNothingIsSent() {
        world(List.of(ready), Set.of(ready.id()), null, List.of(hod), List.of());
        refused("NO_APPROVER_AVAILABLE", "Principal");
        world(List.of(ready), Set.of(ready.id()), null, List.of(hod), List.of(teacher));
        refused("NO_APPROVER_AVAILABLE", "Principal");
    }

    @Test
    void sectionsThatAreNotReadyAreNamedAndNotSent() {
        world(List.of(new Section(ready.id(), "A", 3, 1, 0, 0, 0)), Set.of(ready.id()), null, List.of(hod), List.of(principal));
        refused("MARKS_NOT_READY", "1 student has no mark yet");
        world(List.of(new Section(ready.id(), "A", 3, 0, 0, 2, 0)), Set.of(ready.id()), null, List.of(hod), List.of(principal));
        refused("MARKS_NOT_READY", "still with the external examiner");
        world(List.of(new Section(ready.id(), "A", 3, 0, 0, 0, 3)), Set.of(ready.id()), Map.of("status", "REJECTED", "source", "EXTERNAL"),
                List.of(hod), List.of(principal));
        refused("MARKS_NOT_READY", "Examination Clerk must upload them again");
    }

    @Test
    void aSectionIsNotSentTwiceNorByATeacherWhoDoesNotTeachIt() {
        world(List.of(ready), Set.of(ready.id()), Map.of("status", "SUBMITTED"), List.of(hod), List.of(principal));
        refused("MARKS_ALREADY_SUBMITTED", "already waiting");
        world(List.of(ready), Set.of(UUID.randomUUID()), null, List.of(hod), List.of(principal));
        refused("MARKS_SECTION_NOT_TAUGHT", "do not teach");
        world(List.of(ready), Set.of(), null, List.of(hod), List.of(principal));
        refused("MARKS_SUBJECT_NOT_ALLOCATED", "allocated");
    }

    @Test
    void onlyNewCollegeMarksAreKeptOffTheOldExaminerPath() {
        when(jdbc.queryForObject(contains("institution_type = 'COLLEGE'"), eq(Integer.class), any(Object[].class))).thenReturn(0, 1);
        service.requireOldPathAllowed(tenant, UUID.randomUUID());
        assertThatThrownBy(() -> service.requireOldPathAllowed(tenant, UUID.randomUUID())).hasMessageContaining("Head of Department");
        verify(jdbc, never()).update(any(String.class), any(), anyInt());
    }
}
