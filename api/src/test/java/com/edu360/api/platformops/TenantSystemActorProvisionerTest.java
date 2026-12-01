package com.edu360.api.platformops;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.edu360.api.identity.UserAccount;
import com.edu360.api.identity.UserAccountId;
import com.edu360.api.identity.UserAccountRepository;
import com.edu360.api.identity.UserAccountStatus;
import com.edu360.api.identity.UserType;

@ExtendWith(MockitoExtension.class)
class TenantSystemActorProvisionerTest {
    @Mock UserAccountRepository users;

    @Test
    void createsOneDeterministicActiveSystemActorWhenMissing() {
        UUID tenantId = UUID.fromString("c1200000-0000-4000-8000-000000000012");
        UUID actorId = TenantSystemActorProvisioner.systemActorId(tenantId);
        when(users.findById(new UserAccountId(tenantId, actorId))).thenReturn(Optional.empty());

        assertEquals(actorId, TenantSystemActorProvisioner.ensureActive(users, tenantId));
        ArgumentCaptor<UserAccount> saved = ArgumentCaptor.forClass(UserAccount.class);
        verify(users).save(saved.capture());
        assertEquals(actorId, saved.getValue().getId().getUserAccountId());
        assertEquals(UserType.SYSTEM, saved.getValue().getUserType());
        assertEquals(UserAccountStatus.ACTIVE, saved.getValue().getStatus());
        assertEquals(actorId, saved.getValue().getCreatedBy());
        assertEquals(actorId, saved.getValue().getUpdatedBy());
        assertEquals(actorId, TenantSystemActorProvisioner.systemActorId(tenantId));
    }

    @Test
    void doesNotCreateDuplicateWhenActiveSystemActorAlreadyExists() {
        UUID tenantId = UUID.fromString("c1200000-0000-4000-8000-000000000013");
        UUID actorId = TenantSystemActorProvisioner.systemActorId(tenantId);
        UserAccount existing = UserAccount.builder()
                .id(new UserAccountId(tenantId, actorId))
                .userType(UserType.SYSTEM)
                .displayName("EDU 360 System")
                .status(UserAccountStatus.ACTIVE)
                .createdBy(actorId)
                .updatedBy(actorId)
                .build();
        when(users.findById(new UserAccountId(tenantId, actorId))).thenReturn(Optional.of(existing));

        assertEquals(actorId, TenantSystemActorProvisioner.ensureActive(users, tenantId));
        verify(users, never()).save(org.mockito.ArgumentMatchers.any(UserAccount.class));
    }

    @Test
    void refusesToReactivateOrOverwriteConflictingSystemActor() {
        UUID tenantId = UUID.fromString("c1200000-0000-4000-8000-000000000014");
        UUID actorId = TenantSystemActorProvisioner.systemActorId(tenantId);
        UserAccount inactive = UserAccount.builder()
                .id(new UserAccountId(tenantId, actorId))
                .userType(UserType.SYSTEM)
                .displayName("EDU 360 System")
                .status(UserAccountStatus.DEACTIVATED)
                .createdBy(actorId)
                .updatedBy(actorId)
                .build();
        when(users.findById(new UserAccountId(tenantId, actorId))).thenReturn(Optional.of(inactive));

        assertThrows(IllegalStateException.class,
                () -> TenantSystemActorProvisioner.ensureActive(users, tenantId));
        verify(users, never()).save(org.mockito.ArgumentMatchers.any(UserAccount.class));
    }
}
