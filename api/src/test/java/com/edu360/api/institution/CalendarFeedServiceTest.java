package com.edu360.api.institution;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import java.time.LocalDate;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

import com.edu360.api.rbac.PermissionEvaluatorService;
import com.edu360.api.rbac.RbacPrincipal;
import com.edu360.api.rbac.RbacScope;
import com.edu360.api.rbac.RbacTarget;

class CalendarFeedServiceTest {

    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    private final PermissionEvaluatorService permissions = mock(PermissionEvaluatorService.class);
    private final CalendarFeedService service = new CalendarFeedService(jdbc, permissions, mock(com.edu360.api.institution.WeeklyOffRuleRepository.class));
    private final RbacPrincipal principal = mock(RbacPrincipal.class);

    @Test
    void anyoneMayReadAndTheAnswerSaysWhatTheyMayChange() {
        UUID institution = UUID.randomUUID();
        org.mockito.Mockito.when(permissions.can(any(), any(), any(), any()))
                .thenReturn(new com.edu360.api.rbac.PermissionDecision(false, "DENIED", "no"));
        org.mockito.Mockito.when(principal.tenantId()).thenReturn(UUID.randomUUID());
        var feed = service.feed(principal, institution, LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 31));
        org.junit.jupiter.api.Assertions.assertFalse(feed.canEditEvents());
        org.junit.jupiter.api.Assertions.assertFalse(feed.canEditWeek());
        verify(permissions).can(eq(principal), eq("CALENDAR_LOCAL_SET"), eq(RbacScope.institution(institution)), eq(RbacTarget.NONE));
        org.mockito.Mockito.verify(permissions, org.mockito.Mockito.never()).authorize(any(), any(), any(), any());
    }

    @Test
    void rejectsAReversedRange() {
        assertThrows(IllegalArgumentException.class,
                () -> service.feed(principal, UUID.randomUUID(), LocalDate.of(2026, 12, 31), LocalDate.of(2026, 12, 1)));
    }

    @Test
    void rejectsARangeLongerThanAYearAndAHalf() {
        assertThrows(IllegalArgumentException.class,
                () -> service.feed(principal, UUID.randomUUID(), LocalDate.of(2025, 1, 1), LocalDate.of(2026, 12, 31)));
    }
}
