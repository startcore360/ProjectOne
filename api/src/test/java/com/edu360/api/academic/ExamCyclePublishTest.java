package com.edu360.api.academic;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;

import com.edu360.api.approval.ApprovalRequestRepository;
import com.edu360.api.approval.ApprovalStepRepository;
import com.edu360.api.audit.AuditEntry;
import com.edu360.api.audit.AuditEventType;
import com.edu360.api.audit.AuditLogService;
import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.exception.ApiException;
import com.edu360.api.exception.BusinessRuleViolationException;
import com.edu360.api.rbac.PermissionEvaluatorService;
import com.edu360.api.rbac.ScopeType;
import com.edu360.api.tenant.IsolationMode;
import com.edu360.api.tenant.TenantContext;

/** BLK-09: D5 publishResults for an exam cycle. */
class ExamCyclePublishTest {
    private final UUID tenant = UUID.randomUUID(), user = UUID.randomUUID(), institution = UUID.randomUUID(),
            cycle = UUID.randomUUID(), section = UUID.randomUUID();
    private final TenantPrincipal principal = new TenantPrincipal(tenant, user, null, "Principal", false);
    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    private final AuditLogService audit = mock(AuditLogService.class);

    private ResultPublicationService service(String activeRole) {
        TenantContext.set(tenant, IsolationMode.SHARED, null, "ALL", java.util.Set.of(institution), activeRole, ScopeType.INSTITUTION);
        when(jdbc.queryForObject(anyString(), eq(Integer.class), any(Object[].class))).thenReturn(1);
        when(jdbc.queryForMap(contains("FROM app.institution"), any(Object[].class))).thenReturn(Map.of(
                "institution_type", "SCHOOL", "result_publisher", "COLLEGE_ADMIN", "external_university_mode", false));
        ResultPublicationService service = new ResultPublicationService(jdbc, mock(PermissionEvaluatorService.class),
                mock(ApprovalRequestRepository.class), mock(ApprovalStepRepository.class));
        service.setAuditLogService(audit);
        return service;
    }

    @AfterEach
    void clear() {
        TenantContext.clear();
    }

    @Test
    @DisplayName("Marks missing or waiting: refused with the students and subjects named, nothing written")
    void notReadyNamesWhatIsMissing() {
        ResultPublicationService service = service("SCHOOL_PRINCIPAL");
        when(jdbc.queryForList(contains("mark_status"), any(Object[].class))).thenReturn(List.of(
                Map.of("student_name", "Diya", "subject_name", "Mathematics", "mark_status", "MISSING"),
                Map.of("student_name", "Kabir", "subject_name", "English", "mark_status", "REJECTED")));

        assertThatThrownBy(() -> service.publishExamCycle(tenant, principal, institution, cycle, section))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("1 mark is not entered yet")
                .hasMessageContaining("1 mark is not approved yet")
                .hasMessageContaining("Diya - Mathematics (not entered)")
                .hasMessageContaining("Kabir - English (sent back)");
        verify(jdbc, never()).update(contains("INSERT INTO app.result_publication"), any(Object[].class));
    }

    @Test
    @DisplayName("A teacher's active role is not a school publisher: refused before anything is written")
    void wrongPublisherRefused() {
        ResultPublicationService service = service("CLASS_TEACHER");

        assertThatThrownBy(() -> service.publishExamCycle(tenant, principal, institution, cycle, section))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("The School Principal or the School Admin publishes");
        verify(jdbc, never()).update(contains("INSERT INTO app.result_publication"), any(Object[].class));
    }

    @Test
    @DisplayName("Already published for that exam and class: 409 ALREADY_PUBLISHED")
    void alreadyPublished() {
        ResultPublicationService service = service("SCHOOL_PRINCIPAL");
        when(jdbc.queryForList(contains("mark_status"), any(Object[].class))).thenReturn(List.of());
        when(jdbc.update(contains("INSERT INTO app.result_publication"), any(Object[].class)))
                .thenThrow(new DuplicateKeyException("ux_result_publication_cycle"));

        assertThatThrownBy(() -> service.publishExamCycle(tenant, principal, institution, cycle, section))
                .isInstanceOfSatisfying(ApiException.class, ex -> assertThat(ex.getErrorCode()).isEqualTo("ALREADY_PUBLISHED"));
        verify(audit, never()).record(any(AuditEntry.class));
    }

    @Test
    @DisplayName("Ready: inserted with the mode-correct publisher basis and audited")
    void publishesAndAudits() {
        ResultPublicationService service = service("SCHOOL_PRINCIPAL");
        when(jdbc.queryForList(contains("mark_status"), any(Object[].class))).thenReturn(List.of());
        when(jdbc.queryForMap(contains("FROM app.result_publication WHERE"), any(Object[].class)))
                .thenReturn(Map.of("status", "PUBLISHED"));

        java.util.concurrent.atomic.AtomicReference<Object[]> inserted = new java.util.concurrent.atomic.AtomicReference<>();
        when(jdbc.update(contains("INSERT INTO app.result_publication"), any(Object[].class))).thenAnswer(call -> {
            Object[] all = call.getArguments();
            inserted.set(java.util.Arrays.copyOfRange(all, 1, all.length));
            return 1;
        });

        Map<String, Object> result = service.publishExamCycle(tenant, principal, institution, cycle, section);

        assertThat(result).containsEntry("status", "PUBLISHED");
        assertThat(inserted.get()).hasSize(10);
        assertThat(inserted.get()[3]).isEqualTo(cycle);
        assertThat(inserted.get()[4]).isEqualTo(section);
        assertThat(inserted.get()[7]).isEqualTo("SCHOOL_PRINCIPAL");
        verify(audit).record(argThat((AuditEntry e) -> e.eventType() == AuditEventType.RESULT_PUBLISHED
                && "RESULT_PUBLISH".equals(e.actionCode())));
    }

    @Test
    @DisplayName("Totals: absent counts as 0, PASS only when every paper is passed")
    void summariseTotals() {
        Map<String, Object> row = PublishedResultsReader.summarise(Map.of("exam_name", "Unit Test 2"), "EXAM", List.of(
                Map.of("subject_name", "English", "max_marks", new BigDecimal("50"), "pass_marks", new BigDecimal("18"),
                        "is_absent", false, "marks_obtained", new BigDecimal("42")),
                java.util.Collections.unmodifiableMap(new java.util.HashMap<>(Map.of("subject_name", "Mathematics",
                        "max_marks", new BigDecimal("50"), "pass_marks", new BigDecimal("18"), "is_absent", true)))));

        assertThat(row.get("total_marks")).isEqualTo(new BigDecimal("42"));
        assertThat(row.get("max_total_marks")).isEqualTo(new BigDecimal("100"));
        assertThat(row.get("percentage")).isEqualTo(new BigDecimal("42.00"));
        assertThat(row.get("overall_outcome")).isEqualTo("FAIL");
        assertThat((List<?>) row.get("lines")).hasSize(2);
    }

    @Test
    @DisplayName("EX-14: results wait for the day of the last paper, for a first publish and for a republish")
    void refusedBeforeTheLastPaper() {
        ResultPublicationService service = service("SCHOOL_PRINCIPAL");
        java.time.LocalDate last = java.time.LocalDate.now(com.edu360.api.time.TenantClock.DEFAULT_ZONE).plusDays(2);
        when(jdbc.queryForObject(contains("max(es.exam_date)"), eq(java.time.LocalDate.class), any(Object[].class))).thenReturn(last);
        when(jdbc.queryForMap(contains("FROM app.result_publication"), any(Object[].class))).thenReturn(Map.of(
                "institution_id", institution, "status", "WITHDRAWN", "exam_cycle_id", cycle, "section_id", section));

        assertThatThrownBy(() -> service.publishExamCycle(tenant, principal, institution, cycle, section))
                .hasMessageContaining("last paper of this exam is on");
        assertThatThrownBy(() -> service.republish(tenant, principal, UUID.randomUUID()))
                .hasMessageContaining("last paper of this exam is on");
        verify(jdbc, never()).update(anyString(), any(Object[].class));
    }
}
