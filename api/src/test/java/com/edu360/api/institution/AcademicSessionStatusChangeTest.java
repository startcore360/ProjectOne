package com.edu360.api.institution;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;

import com.edu360.api.audit.AuditLogService;
import com.edu360.api.exception.BusinessRuleViolationException;
import com.edu360.api.rbac.PermissionEvaluatorService;
import com.edu360.api.rbac.RbacPrincipal;

/**
 * Academic year life: PLANNED -> ACTIVE (start, also current, other active year closed),
 * ACTIVE -> CLOSED, CLOSED -> ACTIVE (reopen with a reason). Everything else is refused.
 */
class AcademicSessionStatusChangeTest {

    private final UUID tenantId = UUID.randomUUID();
    private final UUID actorId = UUID.randomUUID();
    private final UUID sessionId = UUID.randomUUID();
    private final RbacPrincipal actor = new RbacPrincipal(tenantId, actorId);
    private AcademicSessionRepository sessions;
    private AuditLogService audit;
    private MasterCalendarService service;

    @BeforeEach
    void setUp() {
        sessions = mock(AcademicSessionRepository.class);
        audit = mock(AuditLogService.class);
        service = new MasterCalendarService(sessions, mock(AcademicCalendarEventRepository.class),
                mock(PermissionEvaluatorService.class), audit);
    }

    private void yearIs(String status) {
        AcademicSession session = AcademicSession.builder()
                .academicSessionId(sessionId).tenantId(tenantId).institutionId(UUID.randomUUID())
                .sessionLabel("2026-27").startDate(LocalDate.of(2026, 6, 1)).endDate(LocalDate.of(2027, 3, 31))
                .academicYear(2026).status(status).build();
        when(sessions.findByTenantIdAndAcademicSessionId(tenantId, sessionId)).thenReturn(Optional.of(session));
    }

    @Test
    void startingAPlannedYearClosesTheOtherActiveYearAndMakesItCurrent() {
        yearIs("PLANNED");
        when(sessions.closeOtherActiveInScope(tenantId, sessionId, actorId)).thenReturn(1);

        service.changeAcademicSessionStatus(actor, sessionId, "ACTIVE", null);

        InOrder order = inOrder(sessions);
        order.verify(sessions).closeOtherActiveInScope(tenantId, sessionId, actorId);
        order.verify(sessions).updateStatus(tenantId, sessionId, "ACTIVE", actorId);
        order.verify(sessions).clearCurrentInScope(tenantId, sessionId, actorId);
        order.verify(sessions).setCurrentById(tenantId, sessionId, actorId);
        verify(audit).record(any(), any(), eq("2026-27"), any(),
                org.mockito.ArgumentMatchers.contains("Closed 1 other active year"));
    }

    @Test
    void closingAnActiveYearDoesNotTouchOtherYears() {
        yearIs("ACTIVE");

        service.changeAcademicSessionStatus(actor, sessionId, "CLOSED", null);

        verify(sessions).updateStatus(tenantId, sessionId, "CLOSED", actorId);
        verify(sessions, never()).closeOtherActiveInScope(any(), any(), any());
        verify(sessions, never()).setCurrentById(any(), any(), any());
    }

    @Test
    void reopeningNeedsAReasonAndRecordsIt() {
        yearIs("CLOSED");
        assertThatThrownBy(() -> service.changeAcademicSessionStatus(actor, sessionId, "ACTIVE", " "))
                .isInstanceOfSatisfying(BusinessRuleViolationException.class,
                        ex -> assertThat(ex.getFieldName()).isEqualTo("reason"));
        verify(sessions, never()).updateStatus(any(), any(), anyString(), any());

        service.changeAcademicSessionStatus(actor, sessionId, "ACTIVE", "Marks were entered late");

        verify(sessions).updateStatus(tenantId, sessionId, "ACTIVE", actorId);
        verify(audit).record(any(), any(), eq("2026-27"), any(),
                org.mockito.ArgumentMatchers.contains("Reason: Marks were entered late"));
    }

    @Test
    void otherChangesAreRefused() {
        yearIs("PLANNED");
        assertThatThrownBy(() -> service.changeAcademicSessionStatus(actor, sessionId, "CLOSED", null))
                .isInstanceOfSatisfying(BusinessRuleViolationException.class,
                        ex -> assertThat(ex.getErrorCode()).isEqualTo("INVALID_STATUS_CHANGE"));
        verify(sessions, never()).updateStatus(any(), any(), anyString(), any());
    }
}
