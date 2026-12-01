package com.edu360.api.community;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.edu360.api.platformops.TenantSystemActorProvisioner;
import com.edu360.api.tenant.TenantRepository;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

class CommunityEventReminderJobTest {
    @Test
    void runningTwiceCreatesOneReminderAndEnqueuesOneMessage() {
        TenantRepository tenants = mock(TenantRepository.class);
        TenantSystemActorProvisioner actors = mock(TenantSystemActorProvisioner.class);
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        CommunityMessagePort messages = mock(CommunityMessagePort.class);
        when(jdbc.getDataSource()).thenReturn(mock(DataSource.class));

        UUID tenant = UUID.randomUUID();
        UUID institution = UUID.randomUUID();
        UUID event = UUID.randomUUID();
        UUID recipient = UUID.randomUUID();
        UUID systemActor = UUID.randomUUID();
        when(jdbc.query(anyString(), any(RowMapper.class), any(Object[].class)))
                .thenReturn(List.of(new CommunityEventReminderJob.ReminderCandidate(institution,event,recipient)));
        AtomicInteger insertAttempts = new AtomicInteger();
        when(jdbc.update(anyString(), any(Object[].class)))
                .thenAnswer(invocation -> insertAttempts.incrementAndGet() == 1 ? 1 : 0);

        CommunityEventReminderJob job = new CommunityEventReminderJob(tenants,actors,jdbc,messages);

        job.enqueueDueReminders(tenant,systemActor);
        job.enqueueDueReminders(tenant,systemActor);

        verify(messages,times(1)).enqueue(tenant,institution,event,"EVENT_REMINDER",systemActor);
        verify(jdbc,times(2)).update(anyString(),any(Object[].class));
    }
}
