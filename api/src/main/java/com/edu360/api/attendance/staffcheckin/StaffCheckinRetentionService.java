package com.edu360.api.attendance.staffcheckin;

import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.edu360.api.audit.AuditEntry;
import com.edu360.api.audit.AuditEventType;
import com.edu360.api.audit.AuditLogService;
import com.edu360.api.files.FileService;

/**
 * WHAT: deletes one check-in selfie once its institution's retention period
 * (app.institution_attendance_location.retention_days) has passed.
 *
 * WHAT IS KEPT: the attendance record itself - date, status, location facts, liveness score, the
 * review decision and the whole approval / audit trail. Only the photograph is personal data that
 * the requirement allows to be deleted, and the attendance outcome is the institution's record of
 * work; removing it would silently change attendance history. The row records photo_purged_at.
 *
 * NEVER PURGED: a PROVISIONAL or CHECK_IN_ONLY (unresolved) check-in - the reviewer still needs the
 * photo - or any check-in under an active legal hold (STAFF on the staff member, INSTITUTION, or
 * TENANT). These are checked here first and again by app.fn_checkin_capture_guard (sql/113), which
 * allows exactly this one transition and nothing else.
 *
 * HOW: the check-in link is cleared first (the guard runs then and refuses anything ineligible),
 * then FileService.purgeStoredContent flips the file to DELETED and deletes the bytes, then one
 * audit entry. One transaction per check-in, so one failure never touches another.
 */
@Service
public class StaffCheckinRetentionService {

    public static final String PURGE_ACTION = "STAFF_ATTENDANCE_CHECKIN_RETENTION_PURGE";

    public enum Outcome { PURGED, NOT_ELIGIBLE, LEGAL_HOLD }

    private final StaffAttendanceCheckinRepository checkins;
    private final FileService files;
    private final NamedParameterJdbcTemplate jdbc;
    private final AuditLogService audit;

    public StaffCheckinRetentionService(StaffAttendanceCheckinRepository checkins, FileService files,
            NamedParameterJdbcTemplate jdbc, AuditLogService audit) {
        this.checkins = checkins;
        this.files = files;
        this.jdbc = jdbc;
        this.audit = audit;
    }

    @Transactional
    public Outcome purgeExpiredPhoto(UUID tenantId, UUID checkinId, UUID systemActorId, int retentionDays, Instant now) {
        StaffAttendanceCheckin row = checkins.findForUpdate(tenantId, checkinId).orElse(null);
        if (row == null || row.getPhotoFileId() == null || retentionDays <= 0
                || !StaffCheckInService.DECIDED_STATUSES.contains(row.getStatus())
                || row.getCapturedAt() == null || !row.getCapturedAt().isBefore(now.minus(Duration.ofDays(retentionDays)))) {
            return Outcome.NOT_ELIGIBLE;
        }
        if (underLegalHold(tenantId, row)) {
            return Outcome.LEGAL_HOLD;
        }
        UUID fileId = row.getPhotoFileId();
        if (checkins.purgePhoto(tenantId, checkinId, fileId, now, systemActorId) != 1) {
            return Outcome.NOT_ELIGIBLE;
        }
        files.purgeStoredContent(tenantId, fileId, systemActorId);

        Map<String, Object> newValues = new LinkedHashMap<>();
        newValues.put("photo_purged", true);
        newValues.put("reason", "RETENTION_PERIOD_PASSED");
        newValues.put("retention_days", retentionDays);
        newValues.put("status", row.getStatus());
        audit.record(new AuditEntry(AuditEventType.DELETE, PURGE_ACTION, StaffCheckInService.SUBJECT_TYPE, checkinId,
                row.getInstitutionId(), Map.of("photo_file_id", fileId.toString()), newValues, 1, "P", "SUCCESS"));
        return Outcome.PURGED;
    }

    /** Same hold rule as the database guard: STAFF (user or staff profile id), INSTITUTION, TENANT. */
    boolean underLegalHold(UUID tenantId, StaffAttendanceCheckin row) {
        Boolean held = jdbc.queryForObject("""
                SELECT EXISTS (
                  SELECT 1 FROM app.legal_hold h
                   WHERE h.tenant_id = :tenantId AND h.released_at IS NULL
                     AND ((h.subject_kind = 'STAFF' AND (h.subject_id = :userId
                             OR h.subject_id IN (SELECT sp.staff_profile_id FROM app.staff_profile sp
                                                  WHERE sp.tenant_id = :tenantId AND sp.user_account_id = :userId)))
                       OR (h.subject_kind = 'INSTITUTION' AND h.subject_id = :institutionId)
                       OR (h.subject_kind = 'TENANT' AND h.subject_id = :tenantId)))
                """, Map.of("tenantId", tenantId, "userId", row.getStaffUserId(), "institutionId", row.getInstitutionId()),
                Boolean.class);
        return Boolean.TRUE.equals(held);
    }
}
