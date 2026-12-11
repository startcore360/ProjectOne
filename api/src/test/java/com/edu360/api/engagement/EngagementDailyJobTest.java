package com.edu360.api.engagement;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;

import com.edu360.api.tenant.TenantRepository;

class EngagementDailyJobTest {
    @Test
    void disabledInstitutionSkipsAllDailyComputation() {
        JdbcTemplate jdbc=mock(JdbcTemplate.class);
        EngagementService engagement=mock(EngagementService.class);
        EngagementDailyJob job=new EngagementDailyJob(mock(TenantRepository.class),jdbc,
                engagement,mock(PlatformTransactionManager.class));
        UUID tenant=UUID.randomUUID(),institution=UUID.randomUUID();
        when(engagement.isEnabled(tenant,institution)).thenReturn(false);

        boolean materialized=job.materializeIfEnabled(
                new EngagementDailyJob.InstitutionZone(tenant,institution,"Asia/Kolkata"),
                LocalDate.of(2026,11,30),ZoneId.of("Asia/Kolkata"),UUID.randomUUID());

        assertFalse(materialized);
        verify(engagement).isEnabled(tenant,institution);
        verify(jdbc,never()).update(any(String.class),any(Object[].class));
    }

    @Test
    void dailyMaterializerPreservesProtectedDaysAndBestStreaksAndIsIdempotent() {
        JdbcTemplate jdbc=mock(JdbcTemplate.class);
        EngagementDailyJob job=new EngagementDailyJob(mock(TenantRepository.class),jdbc,
                mock(EngagementService.class),mock(PlatformTransactionManager.class));
        UUID tenant=UUID.randomUUID(),institution=UUID.randomUUID(),system=UUID.randomUUID();

        job.materializeInstitutionDay(new EngagementDailyJob.InstitutionZone(tenant,institution,"Asia/Kolkata"),
                LocalDate.of(2026,11,30),ZoneId.of("Asia/Kolkata"),system);

        ArgumentCaptor<String> sql=ArgumentCaptor.forClass(String.class);
        verify(jdbc,times(7)).update(sql.capture(),any(Object[].class));
        List<String> statements=sql.getAllValues();
        String attendance=statements.get(0);
        String homework=statements.get(1);
        String library=statements.get(2);
        String teacher=statements.get(3);

        assertTrue(attendance.contains("academic_calendar_event"));
        assertTrue(attendance.contains("weekly_off_rule"));
        assertTrue(attendance.contains("ON_APPROVED_LEAVE"));
        assertTrue(attendance.contains("attendance_medical_exemption"));
        assertTrue(attendance.contains("subject_group_member"));
        assertTrue(homework.contains("a.status IN ('PUBLISHED','CLOSED')")); // the live assignment table has no assignment_kind column
        assertTrue(homework.contains("ON_APPROVED_LEAVE"));
        assertTrue(homework.contains("attendance_medical_exemption"));
        // homework belongs to a section only (sql/67), so there is no subject-group branch any more
        assertTrue(library.contains("ON_APPROVED_LEAVE"));
        assertTrue(library.contains("attendance_medical_exemption"));
        assertTrue(teacher.contains("staff_daily_attendance"));
        assertTrue(teacher.contains("timetable_slot"));
        assertTrue(teacher.contains("subject_allocation"));
        assertTrue(teacher.contains("substitute_assignment"));
        assertTrue(teacher.contains("end_time"));
        assertTrue(teacher.contains("weekly_off_rule"));
        assertTrue(teacher.contains("academic_calendar_event"));
        assertTrue(statements.stream().filter(s->s.contains("INSERT INTO app.engagement_daily_activity"))
                .allMatch(s->s.contains("ON CONFLICT") && s.contains("DO NOTHING")));
        assertTrue(attendance.contains("greatest(previous_best,CASE WHEN qualifies THEN previous_streak+1 ELSE 0 END)"));
        assertTrue(homework.contains("greatest(previous_best,CASE WHEN due_count=on_time_count THEN previous_streak+1 ELSE 0 END)"));
        assertTrue(library.contains("greatest(previous_best,CASE WHEN return_count=on_time_count THEN previous_streak+1 ELSE 0 END)"));
    }
}
