package com.edu360.api.governance.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

class GrievanceEscalationJobTest {
    @Test
    void secondRunDoesNotRecordAnotherEscalation() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        UUID tenant = UUID.randomUUID(), institution = UUID.randomUUID();
        UUID actor = UUID.randomUUID(), caseId = UUID.randomUUID();
        when(jdbc.query(anyString(), any(RowMapper.class), eq(tenant), eq(institution)))
                .thenReturn(List.of(caseId), List.of());
        when(jdbc.update(org.mockito.ArgumentMatchers.contains("UPDATE app.grievance_case"),
                org.mockito.ArgumentMatchers.<Object[]>any())).thenReturn(1);

        GrievanceEscalationJob job = new GrievanceEscalationJob(jdbc);

        assertThat(job.escalateInstitution(tenant, institution, actor)).isEqualTo(1);
        assertThat(job.escalateInstitution(tenant, institution, actor)).isZero();

        verify(jdbc, times(1)).update(org.mockito.ArgumentMatchers.contains("INSERT INTO app.grievance_action"),
                org.mockito.ArgumentMatchers.<Object[]>any());
    }
}
