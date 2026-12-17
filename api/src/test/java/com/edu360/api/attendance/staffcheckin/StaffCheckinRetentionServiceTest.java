package com.edu360.api.attendance.staffcheckin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.springframework.data.domain.Pageable;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

import com.edu360.api.audit.AuditEntry;
import com.edu360.api.audit.AuditEventType;
import com.edu360.api.audit.AuditLogService;
import com.edu360.api.files.FileService;
import com.edu360.api.tenant.TenantRepository;

class StaffCheckinRetentionServiceTest {

    private final UUID tenantId = UUID.randomUUID();
    private final UUID institutionId = UUID.randomUUID();
    private final UUID system = UUID.randomUUID();
    private final Instant now = Instant.parse("2026-12-01T02:40:00Z");

    private StaffAttendanceCheckinRepository checkins;
    private FileService files;
    private NamedParameterJdbcTemplate jdbc;
    private AuditLogService audit;
    private StaffCheckinRetentionService service;

    @BeforeEach
    void setUp() {
        checkins = mock(StaffAttendanceCheckinRepository.class);
        files = mock(FileService.class);
        jdbc = mock(NamedParameterJdbcTemplate.class);
        audit = mock(AuditLogService.class);
        service = new StaffCheckinRetentionService(checkins, files, jdbc, audit);
        when(jdbc.queryForObject(anyString(), anyMap(), eq(Boolean.class))).thenReturn(false);
        when(checkins.purgePhoto(any(), any(), any(), any(), any())).thenReturn(1);
    }

    private StaffAttendanceCheckin row(String status, Duration age) {
        StaffAttendanceCheckin row = StaffAttendanceCheckin.builder().tenantId(tenantId)
                .staffAttendanceCheckinId(UUID.randomUUID()).institutionId(institutionId)
                .staffUserId(UUID.randomUUID()).photoFileId(UUID.randomUUID()).capturedAt(now.minus(age))
                .latitude(BigDecimal.ONE).longitude(BigDecimal.ONE).status(status).build();
        when(checkins.findForUpdate(tenantId, row.getStaffAttendanceCheckinId())).thenReturn(Optional.of(row));
        return row;
    }

    @Test
    void decidedRowPastRetention_clearsLinkThenDeletesFile_andAudits_keepingTheRecord() {
        StaffAttendanceCheckin row = row("PRESENT", Duration.ofDays(200));
        UUID fileId = row.getPhotoFileId();

        assertThat(service.purgeExpiredPhoto(tenantId, row.getStaffAttendanceCheckinId(), system, 180, now))
                .isEqualTo(StaffCheckinRetentionService.Outcome.PURGED);

        InOrder order = inOrder(checkins, files, audit);
        order.verify(checkins).purgePhoto(tenantId, row.getStaffAttendanceCheckinId(), fileId, now, system);
        order.verify(files).purgeStoredContent(tenantId, fileId, system);
        ArgumentCaptor<AuditEntry> entry = ArgumentCaptor.forClass(AuditEntry.class);
        order.verify(audit).record(entry.capture());
        assertThat(entry.getValue().eventType()).isEqualTo(AuditEventType.DELETE);
        assertThat(entry.getValue().actionCode()).isEqualTo("STAFF_ATTENDANCE_CHECKIN_RETENTION_PURGE");
        assertThat(entry.getValue().entityId()).isEqualTo(row.getStaffAttendanceCheckinId());
        assertThat(entry.getValue().newValues()).containsEntry("retention_days", 180).containsEntry("status", "PRESENT");
        // The attendance record itself is never deleted or re-saved.
        verify(checkins, never()).delete(any());
        verify(checkins, never()).save(any());
    }

    @Test
    void provisionalOrCheckInOnly_neverPurged() {
        for (String status : List.of("PROVISIONAL", "CHECK_IN_ONLY")) {
            StaffAttendanceCheckin row = row(status, Duration.ofDays(400));
            assertThat(service.purgeExpiredPhoto(tenantId, row.getStaffAttendanceCheckinId(), system, 180, now))
                    .isEqualTo(StaffCheckinRetentionService.Outcome.NOT_ELIGIBLE);
        }
        verify(checkins, never()).purgePhoto(any(), any(), any(), any(), any());
        verify(files, never()).purgeStoredContent(any(), any(), any());
    }

    @Test
    void insideRetention_orAlreadyPurged_isLeftAlone() {
        StaffAttendanceCheckin recent = row("REJECTED", Duration.ofDays(10));
        StaffAttendanceCheckin purged = row("PRESENT", Duration.ofDays(400));
        purged.setPhotoFileId(null);
        assertThat(service.purgeExpiredPhoto(tenantId, recent.getStaffAttendanceCheckinId(), system, 180, now))
                .isEqualTo(StaffCheckinRetentionService.Outcome.NOT_ELIGIBLE);
        assertThat(service.purgeExpiredPhoto(tenantId, purged.getStaffAttendanceCheckinId(), system, 180, now))
                .isEqualTo(StaffCheckinRetentionService.Outcome.NOT_ELIGIBLE);
        verify(files, never()).purgeStoredContent(any(), any(), any());
    }

    @Test
    void activeLegalHold_keepsThePhoto() {
        StaffAttendanceCheckin row = row("PRESENT", Duration.ofDays(200));
        when(jdbc.queryForObject(anyString(), anyMap(), eq(Boolean.class))).thenReturn(true);
        assertThat(service.purgeExpiredPhoto(tenantId, row.getStaffAttendanceCheckinId(), system, 180, now))
                .isEqualTo(StaffCheckinRetentionService.Outcome.LEGAL_HOLD);
        verify(checkins, never()).purgePhoto(any(), any(), any(), any(), any());
        verify(files, never()).purgeStoredContent(any(), any(), any());
        verify(audit, never()).record(any(AuditEntry.class));
    }

    @Test
    void rowChangedUnderneath_fileIsNotTouched() {
        StaffAttendanceCheckin row = row("PRESENT", Duration.ofDays(200));
        when(checkins.purgePhoto(any(), any(), any(), any(), any())).thenReturn(0);
        assertThat(service.purgeExpiredPhoto(tenantId, row.getStaffAttendanceCheckinId(), system, 180, now))
                .isEqualTo(StaffCheckinRetentionService.Outcome.NOT_ELIGIBLE);
        verify(files, never()).purgeStoredContent(any(), any(), any());
    }

    @Test
    void scheduler_usesEachInstitutionsRetention_andOneFailureDoesNotStopTheRest() {
        InstitutionAttendanceLocationRepository locations = mock(InstitutionAttendanceLocationRepository.class);
        StaffCheckinRetentionService retention = mock(StaffCheckinRetentionService.class);
        InstitutionAttendanceLocation loc = InstitutionAttendanceLocation.builder().tenantId(tenantId)
                .institutionId(institutionId).retentionDays(30).build();
        when(locations.findByTenantId(tenantId)).thenReturn(List.of(loc));
        StaffAttendanceCheckin bad = StaffAttendanceCheckin.builder().staffAttendanceCheckinId(UUID.randomUUID()).build();
        StaffAttendanceCheckin good = StaffAttendanceCheckin.builder().staffAttendanceCheckinId(UUID.randomUUID()).build();
        when(checkins.findPurgeCandidates(eq(tenantId), eq(institutionId), eq(StaffCheckInService.DECIDED_STATUSES),
                eq(now.minus(Duration.ofDays(30))), any(Pageable.class))).thenReturn(List.of(bad, good));
        when(retention.purgeExpiredPhoto(tenantId, bad.getStaffAttendanceCheckinId(), system, 30, now))
                .thenThrow(new IllegalStateException("LEGAL_HOLD: purge blocked"));
        when(retention.purgeExpiredPhoto(tenantId, good.getStaffAttendanceCheckinId(), system, 30, now))
                .thenReturn(StaffCheckinRetentionService.Outcome.PURGED);

        StaffCheckinRetentionScheduler scheduler = new StaffCheckinRetentionScheduler(mock(TenantRepository.class),
                jdbc, locations, checkins, retention);

        assertThat(scheduler.purgeForTenant(tenantId, system, now)).isEqualTo(1);
        verify(retention).purgeExpiredPhoto(tenantId, good.getStaffAttendanceCheckinId(), system, 30, now);
    }
}
