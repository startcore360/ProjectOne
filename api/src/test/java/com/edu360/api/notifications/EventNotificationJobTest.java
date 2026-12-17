package com.edu360.api.notifications;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

import com.edu360.api.approval.ApprovalNotifier;
import com.edu360.api.platformops.TenantSystemActorProvisioner;
import com.edu360.api.selfservice.InAppNotifier;
import com.edu360.api.tenant.TenantRepository;

class EventNotificationJobTest {

    @Test
    void aTenantWithNothingNewSendsNothingAndDoesNotFail() {
        InAppNotifier notifier = mock(InAppNotifier.class);
        EventNotificationJob job = new EventNotificationJob(mock(TenantRepository.class),
                mock(TenantSystemActorProvisioner.class), mock(JdbcTemplate.class), notifier,
                mock(ApprovalNotifier.class), mock(com.edu360.api.tenant.StandaloneSchoolPolicy.class));
        assertEquals(0, job.sweep(UUID.randomUUID(), UUID.randomUUID()));
        verifyNoInteractions(notifier);
    }
}
