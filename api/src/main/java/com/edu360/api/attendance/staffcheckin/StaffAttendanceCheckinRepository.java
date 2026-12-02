package com.edu360.api.attendance.staffcheckin;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import jakarta.persistence.LockModeType;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface StaffAttendanceCheckinRepository
        extends JpaRepository<StaffAttendanceCheckin, StaffAttendanceCheckin.Pk> {

    Optional<StaffAttendanceCheckin> findByTenantIdAndStaffAttendanceCheckinId(UUID tenantId, UUID staffAttendanceCheckinId);

    /** Row lock so a reviewer's decision and the day-end expiry job never interleave on one check-in. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT c FROM StaffAttendanceCheckin c WHERE c.tenantId = :tenantId AND c.staffAttendanceCheckinId = :checkinId")
    Optional<StaffAttendanceCheckin> findForUpdate(@Param("tenantId") UUID tenantId, @Param("checkinId") UUID checkinId);

    /** Own history, newest first, bounded so one call can never pull a staff member's whole record set. */
    List<StaffAttendanceCheckin> findTop100ByTenantIdAndStaffUserIdOrderByCapturedAtDesc(UUID tenantId, UUID staffUserId);

    List<StaffAttendanceCheckin> findByTenantIdAndStatusInAndApprovalRequestIdIsNotNull(UUID tenantId, Collection<String> statuses);

    /** Reviewable rows of one institution that went through the approval engine (BLOCKED start). */
    List<StaffAttendanceCheckin> findByTenantIdAndInstitutionIdAndStatusInAndApprovalRequestIdIsNotNull(
            UUID tenantId, UUID institutionId, Collection<String> statuses);

    /**
     * Decided rows (reviewed through the engine), newest decision first, before a cursor. Visibility
     * is filtered afterwards by the same rules as the inbox, so this is only a bounded scan window.
     */
    List<StaffAttendanceCheckin> findByTenantIdAndStatusInAndApprovalRequestIdIsNotNullAndReviewedAtBeforeOrderByReviewedAtDescStaffAttendanceCheckinIdDesc(
            UUID tenantId, Collection<String> statuses, Instant before, Pageable page);

    List<StaffAttendanceCheckin> findByTenantIdAndInstitutionIdAndStatusAndCapturedAtBefore(
            UUID tenantId, UUID institutionId, String status, Instant before);

    /** Decided check-ins of one institution that still hold a selfie and were captured before the cutoff. */
    @Query("""
            SELECT c FROM StaffAttendanceCheckin c
             WHERE c.tenantId = :tenantId AND c.institutionId = :institutionId
               AND c.status IN :statuses AND c.photoFileId IS NOT NULL AND c.capturedAt < :cutoff
             ORDER BY c.capturedAt
            """)
    List<StaffAttendanceCheckin> findPurgeCandidates(@Param("tenantId") UUID tenantId,
            @Param("institutionId") UUID institutionId, @Param("statuses") Collection<String> statuses,
            @Param("cutoff") Instant cutoff, Pageable page);

    /**
     * The retention purge: the one write to photo_file_id after insert (sql/113 guard). Native so the
     * insert-only mapping of the capture columns stays untouched; status and review columns are not
     * written. Returns 0 when the row no longer qualifies (already purged, or not decided).
     */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = """
            UPDATE app.staff_attendance_checkin
               SET photo_file_id = NULL, photo_purged_at = :purgedAt, updated_by = :actorId
             WHERE tenant_id = :tenantId AND staff_attendance_checkin_id = :checkinId
               AND photo_file_id = :photoFileId AND status IN ('PRESENT', 'REJECTED')
            """, nativeQuery = true)
    int purgePhoto(@Param("tenantId") UUID tenantId, @Param("checkinId") UUID checkinId,
            @Param("photoFileId") UUID photoFileId, @Param("purgedAt") Instant purgedAt, @Param("actorId") UUID actorId);

    /** One check-in per staff member per institution-local day (ux_staff_attendance_checkin_staff_day). */
    boolean existsByTenantIdAndStaffUserIdAndAttendanceDate(UUID tenantId, UUID staffUserId, LocalDate attendanceDate);

    /** A selfie file may back at most one check-in (no replaying an earlier capture). */
    boolean existsByTenantIdAndPhotoFileId(UUID tenantId, UUID photoFileId);
}
