package com.edu360.api.rbac;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.IntStream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.edu360.api.exception.UnauthorizedException;
import com.edu360.api.identity.UserAccount;
import com.edu360.api.identity.UserAccountRepository;

@ExtendWith(MockitoExtension.class)
class TenantHandoverHistoryTest {
    @Mock RoleActionRepository roleActions;
    @Mock RoleDefinitionRepository roleDefinitions;
    @Mock UserRoleAssignmentRepository assignments;
    @Mock TenantStepInRepository stepIns;
    @Mock UserAccountRepository userAccounts;
    @Mock PermissionEvaluatorService permissions;
    @Mock com.edu360.api.audit.AuditLogService audit;
    @InjectMocks TenantHandoverService service;

    private final UUID tenant = UUID.randomUUID();
    private final UUID actor = UUID.randomUUID();
    private final RbacPrincipal caller = new RbacPrincipal(tenant, actor);

    private TenantStepIn row(String action, String reason, Instant start, Instant end, UUID who) {
        return TenantStepIn.builder().id(new TenantStepInId(tenant, UUID.randomUUID())).actorUserId(who)
                .actionCode(action).reason(reason).startedAt(start).expiresAt(end).build();
    }

    @Test
    void anyoneButTheOwnerIsRefused() {
        when(permissions.isOwnerPost(caller)).thenReturn(false);
        assertThrows(UnauthorizedException.class, () -> service.history(caller));
        verify(stepIns, never()).findTop400ByIdTenantIdOrderByStartedAtDesc(any());
    }

    @Test
    void oneStepInOnFeesIsShownOnceWithTheAreaAndTheName() {
        when(permissions.isOwnerPost(caller)).thenReturn(true);
        Instant start = Instant.parse("2026-12-03T10:00:00Z");
        Instant end = start.plusSeconds(1740);
        when(stepIns.findTop400ByIdTenantIdOrderByStartedAtDesc(tenant)).thenReturn(List.of(
                row("FEE_STRUCTURE_CREATE", "Accountant on leave", start, end, actor),
                row("INSTALLMENT_SET", "Accountant on leave", start, end, actor)));
        UserAccount user = new UserAccount();
        user.setDisplayName("Asha Rao");
        when(userAccounts.findById(any())).thenReturn(Optional.of(user));

        var history = service.history(caller);

        assertEquals(1, history.size());
        assertEquals("Asha Rao", history.get(0).who());
        assertEquals("Fees and collection", history.get(0).area());
        assertEquals("Accountant on leave", history.get(0).reason());
    }

    @Test
    void onlyTheLatestFiftyAreReturnedAndAMissingUserIsAFormerUser() {
        when(permissions.isOwnerPost(caller)).thenReturn(true);
        Instant start = Instant.parse("2026-12-03T10:00:00Z");
        List<TenantStepIn> rows = IntStream.range(0, 60)
                .mapToObj(i -> row("ATTENDANCE_MARK", "Reason " + i, start.minusSeconds(i * 3600L), start.plusSeconds(1740), actor))
                .toList();
        when(stepIns.findTop400ByIdTenantIdOrderByStartedAtDesc(tenant)).thenReturn(rows);
        when(userAccounts.findById(any())).thenReturn(Optional.empty());

        var history = service.history(caller);

        assertEquals(50, history.size());
        assertEquals("Former user", history.get(0).who());
    }
}
