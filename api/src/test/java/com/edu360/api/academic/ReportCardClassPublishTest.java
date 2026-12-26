package com.edu360.api.academic;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;

import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.exception.ResourceNotFoundException;
import com.edu360.api.rbac.PermissionDecision;
import com.edu360.api.rbac.PermissionEvaluatorService;

/** BLK-09: publishing a class's yearly report cards, and who may read a card. */
class ReportCardClassPublishTest {
    private final UUID tenant = UUID.randomUUID(), user = UUID.randomUUID(), institution = UUID.randomUUID(),
            section = UUID.randomUUID(), session = UUID.randomUUID();
    private final TenantPrincipal principal = new TenantPrincipal(tenant, user, null, "Principal", false);
    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    private final PermissionEvaluatorService permissions = mock(PermissionEvaluatorService.class);

    private Map<String, Object> student(String name, String status) {
        Map<String, Object> row = new HashMap<>();
        row.put("student_profile_id", UUID.randomUUID());
        row.put("student_name", name);
        row.put("report_card_id", UUID.randomUUID());
        row.put("status", status);
        row.put("papers", 2L);
        row.put("approved_papers", 2L);
        return row;
    }

    @Test
    @DisplayName("One card held for fees and one waiting for marks never stop the others from publishing")
    void publishClassReportsEachOutcome() {
        when(permissions.can(any(), anyString(), any(), any())).thenReturn(PermissionDecision.allow());
        when(jdbc.queryForMap(contains("FROM app.section s"), any(Object[].class))).thenReturn(Map.of(
                "section_id", section, "academic_session_id", session, "institution_type", "SCHOOL"));
        Map<String, Object> diya = student("Diya", "DRAFT"), aarav = student("Aarav", "DRAFT"),
                kabir = student("Kabir", "DRAFT"), meera = student("Meera", "PUBLISHED");
        when(jdbc.queryForList(contains("FROM app.student_enrollment e"), any(Object[].class)))
                .thenReturn(List.of(diya, aarav, kabir, meera));
        when(jdbc.queryForObject(contains("fn_fee_balance"), eq(BigDecimal.class), any(Object[].class)))
                .thenReturn(new BigDecimal("25333.34"));
        when(jdbc.update(contains("SET status='PUBLISHED'"), any(Object[].class))).thenAnswer(call -> {
            Object card = call.getArgument(4); // 1 = grade at publish (FN-10), 2 = user, 3 = tenant, 4 = card
            if (card.equals(aarav.get("report_card_id"))) throw new DataIntegrityViolationException("PUBLISH_GATE_BLOCKED_FEE_DUES");
            if (card.equals(kabir.get("report_card_id"))) throw new DataIntegrityViolationException("PUBLISH_GATE_BLOCKED_MODERATION");
            return 1;
        });

        Map<String, Object> result = new ReportCardService(jdbc, permissions).publishClass(tenant, principal, institution, section);

        assertThat(result).containsEntry("published", 1).containsEntry("held_fees_due", 1)
                .containsEntry("waiting_for_marks", 1).containsEntry("blocked", 0);
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> outcomes = (List<Map<String, Object>>) result.get("results");
        assertThat(outcomes).extracting(o -> o.get("student_name") + ":" + o.get("outcome"))
                .containsExactly("Diya:PUBLISHED", "Aarav:HELD_FEES_DUE", "Kabir:WAITING_FOR_MARKS");
        assertThat(outcomes.get(1)).containsEntry("fee_due", new BigDecimal("25333.34"));
    }

    @Test
    @DisplayName("FN-10: publishing a class stores the grade shown in the class table on each card")
    void publishClassStoresTheGradeOnTheCard() {
        when(permissions.can(any(), anyString(), any(), any())).thenReturn(PermissionDecision.allow());
        when(jdbc.queryForMap(contains("FROM app.section s"), any(Object[].class))).thenReturn(Map.of(
                "section_id", section, "academic_session_id", session, "institution_type", "SCHOOL"));
        Map<String, Object> kabir = student("Kabir", "DRAFT");
        when(jdbc.queryForList(contains("FROM app.student_enrollment e"), any(Object[].class))).thenReturn(List.of(kabir));
        when(jdbc.update(contains("SET status='PUBLISHED'"), any(Object[].class))).thenReturn(1);

        new ReportCardService(jdbc, permissions).publishClass(tenant, principal, institution, section);

        org.mockito.Mockito.verify(jdbc).update(org.mockito.ArgumentMatchers.argThat((String sql) ->
                sql.contains("grade_letter=COALESCE(?, grade_letter)")), any(), eq(user), eq(tenant), eq(kabir.get("report_card_id")));
    }

    private Map<String, Object> card(String status, UUID student) {
        Map<String, Object> card = new HashMap<>();
        card.put("report_card_id", UUID.randomUUID());
        card.put("institution_id", institution);
        card.put("student_profile_id", student);
        card.put("academic_session_id", session);
        card.put("semester_id", null);
        card.put("status", status);
        return card;
    }

    @Test
    @DisplayName("Student/parent (RESULT_VIEW_OWN only): someone else's card is not found")
    void ownViewerCannotReadOthersCard() {
        when(permissions.can(any(), eq("RESULT_VIEW"), any(), any())).thenReturn(PermissionDecision.deny("ACTION_NOT_GRANTED", "no"));
        when(permissions.can(any(), eq("RESULT_VIEW_OWN"), any(), any())).thenReturn(PermissionDecision.allow());
        when(jdbc.queryForMap(contains("FROM app.report_card rc"), any(Object[].class))).thenReturn(card("PUBLISHED", UUID.randomUUID()));
        when(jdbc.queryForObject(contains("user_account_id=?"), eq(Integer.class), any(Object[].class))).thenReturn(0);

        assertThatThrownBy(() -> new ReportCardService(jdbc, permissions).get(tenant, principal, UUID.randomUUID()))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    @DisplayName("Student/parent: own card while still DRAFT is not found; once PUBLISHED it is shown")
    void ownViewerSeesOnlyPublishedOwnCard() {
        UUID own = UUID.randomUUID();
        when(permissions.can(any(), eq("RESULT_VIEW"), any(), any())).thenReturn(PermissionDecision.deny("ACTION_NOT_GRANTED", "no"));
        when(permissions.can(any(), eq("RESULT_VIEW_OWN"), any(), any())).thenReturn(PermissionDecision.allow());
        when(jdbc.queryForObject(contains("user_account_id=?"), eq(Integer.class), any(Object[].class))).thenReturn(1);
        ReportCardService service = new ReportCardService(jdbc, permissions);

        when(jdbc.queryForMap(contains("FROM app.report_card rc"), any(Object[].class))).thenReturn(card("DRAFT", own));
        assertThatThrownBy(() -> service.get(tenant, principal, UUID.randomUUID())).isInstanceOf(ResourceNotFoundException.class);

        when(jdbc.queryForMap(contains("FROM app.report_card rc"), any(Object[].class))).thenReturn(card("PUBLISHED", own));
        assertThat(service.get(tenant, principal, UUID.randomUUID())).containsEntry("status", "PUBLISHED").containsKey("lines");
    }

    @Test
    @DisplayName("EX-14: a class's report cards wait for the last exam of the year")
    void refusedBeforeTheLastExam() {
        when(jdbc.queryForMap(contains("FROM app.section s"), any(Object[].class))).thenReturn(Map.of(
                "section_id", section, "academic_session_id", session, "institution_type", "SCHOOL"));
        when(jdbc.queryForObject(contains("max(es.exam_date)"), eq(java.time.LocalDate.class), any(Object[].class)))
                .thenReturn(java.time.LocalDate.now(com.edu360.api.time.TenantClock.DEFAULT_ZONE).plusDays(1));
        assertThatThrownBy(() -> new ReportCardService(jdbc, permissions).publishClass(tenant, principal, institution, section))
                .hasMessageContaining("last exam for this class is on");
    }
}
