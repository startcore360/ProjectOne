package com.edu360.api.selfservice;

import com.edu360.api.campusops.NoticeAudienceFilter;
import com.edu360.api.exception.ResourceNotFoundException;
import com.edu360.api.identity.UserType;
import com.edu360.api.rbac.PermissionEvaluatorService;
import com.edu360.api.rbac.RbacPrincipal;
import com.edu360.api.rbac.RbacScope;
import com.edu360.api.rbac.RbacTarget;
import com.edu360.api.selfservice.dto.LeaveBalanceDto;
import com.edu360.api.selfservice.dto.LeaveRequestDto;
import com.edu360.api.selfservice.dto.NoticeDto;
import com.edu360.api.selfservice.dto.NotificationDto;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import com.edu360.api.live.LiveEventPublisher;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.beans.factory.annotation.Qualifier;
import com.edu360.api.tenant.TenantContext;
import org.springframework.data.domain.PageRequest;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Slf4j
public class SelfServiceService {

    private final PermissionEvaluatorService permissionEvaluatorService;
    private final UserNotificationRepository notificationRepository;
    private final UserLeaveBalanceRepository leaveBalanceRepository;
    private final UserLeaveRequestRepository leaveRequestRepository;
    private final NoticeRepository noticeRepository;
    private LiveEventPublisher liveEvents;
    private JdbcTemplate jdbcTemplate;

    @Autowired(required = false)
    public void setJdbcTemplate(@Qualifier("jdbcTemplate") JdbcTemplate jdbcTemplate) { this.jdbcTemplate = jdbcTemplate; }

    @Autowired(required = false)
    public void setLiveEventPublisher(LiveEventPublisher liveEvents) { this.liveEvents = liveEvents; }

    @Transactional(readOnly = true)
    public List<NotificationDto> getNotifications(UUID tenantId, UUID userId) {
        return getNotifications(tenantId, userId, 50);
    }

    @Transactional(readOnly = true)
    public List<NotificationDto> getNotifications(UUID tenantId, UUID userId, int limit) {
        authorizeSelfService(tenantId, userId);
        if (limit < 1 || limit > 200) {
            throw new com.edu360.api.exception.BusinessRuleViolationException(
                    "VALIDATION_FAILED", "Notification limit must be between 1 and 200.");
        }
        return notificationRepository.findDeliverable(tenantId, userId, Instant.now(), PageRequest.of(0, limit))
                .stream()
                .map(n -> new NotificationDto(
                        n.getId().getNotificationId(),
                        n.getTriggerCode(),
                        n.getTitle(),
                        n.getBody(),
                        n.getPriorityClass(),
                        n.getCreatedAt(),
                        n.getReadAt(),
                        n.getEntityType(),
                        n.getEntityId()
                ))
                .toList();
    }

    @Transactional(readOnly = true)
    public com.edu360.api.selfservice.dto.NotificationSummaryDto getNotificationSummary(UUID tenantId, UUID userId) {
        authorizeSelfService(tenantId, userId);
        return new com.edu360.api.selfservice.dto.NotificationSummaryDto(
                notificationRepository.countUnreadDeliverable(tenantId, userId, Instant.now()));
    }

    @Transactional
    public void markNotificationRead(UUID tenantId, UUID userId, UUID notificationId) {
        authorizeSelfService(tenantId, userId);
        UserNotification notification = notificationRepository
                .findByIdTenantIdAndIdNotificationIdAndRecipientUserId(tenantId, notificationId, userId)
                .orElseThrow(() -> new ResourceNotFoundException("Notification not found"));
        if (notification.getDeliverAfter() != null && notification.getDeliverAfter().isAfter(Instant.now())) {
            throw new ResourceNotFoundException("Notification not found");
        }
        if (notification.getReadAt() == null) {
            notification.setReadAt(Instant.now());
            notification.setUpdatedBy(userId);
            notificationRepository.save(notification);
        }
        publishUnreadCount(tenantId, userId);
    }

    @Transactional
    public void markAllNotificationsRead(UUID tenantId, UUID userId) {
        authorizeSelfService(tenantId, userId);
        notificationRepository.markAllDeliveredRead(tenantId, userId, Instant.now());
        publishUnreadCount(tenantId, userId);
    }

    private void publishUnreadCount(UUID tenantId, UUID userId) {
        if (liveEvents != null) {
            long unread = notificationRepository.countUnreadDeliverable(tenantId, userId, Instant.now());
            liveEvents.publishToUser(tenantId, userId, "UNREAD_COUNT", java.util.Map.of("unreadCount", unread));
        }
    }

    @Transactional(readOnly = true)
    public List<LeaveBalanceDto> getLeaveBalances(UUID tenantId, UUID userId) {
        authorizeSelfService(tenantId, userId);
        return leaveBalanceRepository.findByIdTenantIdAndStaffProfileId(tenantId, userId)
                .stream()
                .map(b -> new LeaveBalanceDto(
                        b.getId().getLeaveBalanceId(),
                        b.getLeaveTypeId(),
                        b.getLeaveYear(),
                        b.getCreditedDays(),
                        b.getUsedDays(),
                        b.getCreditedDays().subtract(b.getUsedDays() != null ? b.getUsedDays() : BigDecimal.ZERO)
                ))
                .toList();
    }

    @Transactional(readOnly = true)
    public List<LeaveRequestDto> getLeaveRequests(UUID tenantId, UUID userId) {
        authorizeSelfService(tenantId, userId);
        return leaveRequestRepository.findByIdTenantIdAndRequestedByUserIdAndForStaffProfileIdIsNotNullOrderByCreatedAtDesc(tenantId, userId)
                .stream()
                .map(r -> new LeaveRequestDto(
                        r.getId().getLeaveRequestId(),
                        r.getLeaveTypeId(),
                        r.getUnit(),
                        r.getStartDate(),
                        r.getEndDate(),
                        r.getReason(),
                        r.getDaysCounted(),
                        r.getProcessCode(),
                        r.getStatus(),
                        r.getCreatedAt(),
                        r.getApprovalRequestId(),
                        r.getLossOfPayDays(),
                        "REJECTED".equals(r.getStatus()) ? rejectionRemark(tenantId, r.getApprovalRequestId()) : null
                ))
                .toList();
    }

    /** UX-05: the remark of the step that rejected the request, so the table can show why. */
    private String rejectionRemark(UUID tenantId, UUID approvalRequestId) {
        if (jdbcTemplate == null || approvalRequestId == null) return null;
        try {
            return jdbcTemplate.query("""
                    SELECT remark FROM app.approval_step
                     WHERE tenant_id=? AND approval_request_id=? AND decision='REJECTED'
                     ORDER BY step_no DESC LIMIT 1
                    """, rs -> rs.next() ? rs.getString(1) : null, tenantId, approvalRequestId);
        } catch (org.springframework.dao.DataAccessException ex) {
            return null;
        }
    }

    /**
     * FN-48: the notices this person may read. Notice-board items ({@code app.notice_bulletin}) pass two checks: the
     * target roles (when any are set) and the audience rule shared with the institution notice board
     * ({@link NoticeAudienceFilter}), so a "Staff only" notice never reaches a student or a parent. The user type must
     * come from the authenticated principal.
     */
    @Transactional(readOnly = true)
    public List<NoticeDto> getNotices(UUID tenantId, UUID userId, UserType userType) {
        authorizeSelfService(tenantId, userId);
        List<NoticeDto> notices = new java.util.ArrayList<>(noticeRepository.findByIdTenantIdAndStatusOrderByCreatedAtDesc(tenantId, "PUBLISHED")
                .stream()
                .map(n -> new NoticeDto(n.getId().getNoticeId(),n.getNoticeLevel(),n.getNoticeKind(),n.getTitle(),n.getBody(),n.getAuthoredActiveRole(),n.getPublishedAt()))
                .toList());
        if (jdbcTemplate != null) {
            String role = java.util.Objects.toString(TenantContext.currentActiveRoleCode(), "");
            NoticeAudienceFilter.Clause audience = NoticeAudienceFilter.forViewer(userType, userId);
            List<Object> args = new java.util.ArrayList<>(List.of(userId, tenantId, role));
            args.addAll(audience.params());
            notices.addAll(jdbcTemplate.query("""
                SELECT n.id,n.institution_id,n.title,n.body,n.is_urgent,n.requires_acknowledgment,n.published_at,n.audience_kind,
                       """ + NoticeAudienceFilter.AUDIENCE_LABEL + """
                       AS audience_label,
                       EXISTS(SELECT 1 FROM app.notice_acknowledgment a WHERE a.tenant_id=n.tenant_id AND a.notice_id=n.id AND a.user_id=?) AS acknowledged
                  FROM app.notice_bulletin n
                 WHERE n.tenant_id=? AND n.status='PUBLISHED'
                   AND (n.expires_at IS NULL OR n.expires_at>now())
                   AND (n.target_roles_json='[]'::jsonb OR jsonb_exists(n.target_roles_json, ?))
                """ + audience.sql(), (rs, row) -> new NoticeDto(
                    rs.getObject("id", UUID.class), rs.getBoolean("is_urgent") ? "URGENT" : "INSTITUTION",
                    "CIRCULAR", rs.getString("title"), rs.getString("body"), "NOTICE_BULLETIN",
                    rs.getTimestamp("published_at")==null?null:rs.getTimestamp("published_at").toInstant(),
                    rs.getObject("institution_id", UUID.class),rs.getBoolean("requires_acknowledgment"),rs.getBoolean("acknowledged"),
                    rs.getString("audience_kind"),rs.getString("audience_label")),
                    args.toArray()));
        }
        return notices.stream().sorted(java.util.Comparator.comparing(NoticeDto::publishedAt,
                java.util.Comparator.nullsLast(java.util.Comparator.reverseOrder()))).toList();
    }

    /**
     * Self-service is a per-authenticated-user area, not a staff permission. The controller
     * derives both identifiers from the tenant-authenticated principal; action-code gating here
     * would exclude students and guardians who also own notifications and notices.
     */
    private void authorizeSelfService(UUID tenantId, UUID userId) {
        if (tenantId == null || userId == null) {
            throw new com.edu360.api.exception.UnauthorizedException(
                    "An authenticated tenant user is required.");
        }
    }
}
