package com.edu360.api.platformops.support;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.transaction.annotation.Transactional;

import com.edu360.api.config.PlatformPrincipal;
import com.edu360.api.platform.PlatformRole;
import com.edu360.api.platform.PlatformUser;
import com.edu360.api.platform.PlatformUserRepository;
import com.edu360.api.platform.PlatformUserStatus;
import com.edu360.api.platformops.PlatformNotificationService;
import com.edu360.api.exception.BusinessRuleViolationException;
import com.edu360.api.exception.ResourceNotFoundException;
import com.edu360.api.platformops.support.dto.CreateSupportTicketRequest;
import com.edu360.api.platformops.support.dto.GrantSupportAccessRequest;
import com.edu360.api.platformops.support.dto.SupportAccessGrantResponse;
import com.edu360.api.platformops.support.dto.SupportTicketResponse;
import com.edu360.api.platformops.support.dto.SupportTicketCommentResponse;
import com.edu360.api.platformops.support.dto.UpdateSupportTicketRequest;
import com.edu360.api.platformops.support.dto.EscalateSupportTicketRequest;
import com.edu360.api.selfservice.InAppNotifier;

@Service
public class PlatformSupportService {

    private final SupportTicketRepository ticketRepository;
    private final SupportAccessGrantRepository grantRepository;
    private final com.edu360.api.platformops.role.PlatformAuditWriter platformAuditWriter;
    private final com.edu360.api.audit.AuditLogService tenantAuditService;
    private JdbcTemplate settingsJdbc;
    private InAppNotifier inAppNotifier;
    private SupportSessionService supportSessionService;
    private PlatformNotificationService platformNotificationService;
    private PlatformUserRepository platformUserRepository;
    private SupportTicketCommentRepository commentRepository;

    @org.springframework.beans.factory.annotation.Autowired
    public PlatformSupportService(
            SupportTicketRepository ticketRepository,
            SupportAccessGrantRepository grantRepository,
            com.edu360.api.platformops.role.PlatformAuditWriter platformAuditWriter,
            com.edu360.api.audit.AuditLogService tenantAuditService
    ) {
        this.ticketRepository = ticketRepository;
        this.grantRepository = grantRepository;
        this.platformAuditWriter = platformAuditWriter;
        this.tenantAuditService = tenantAuditService;
    }

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setSupportDependencies(JdbcTemplate settingsJdbc, InAppNotifier inAppNotifier,
                                       SupportSessionService supportSessionService) {
        this.settingsJdbc = settingsJdbc;
        this.inAppNotifier = inAppNotifier;
        this.supportSessionService = supportSessionService;
    }

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setPlatformNotificationDependencies(PlatformNotificationService platformNotificationService,
                                                    PlatformUserRepository platformUserRepository) {
        this.platformNotificationService = platformNotificationService;
        this.platformUserRepository = platformUserRepository;
    }

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setCommentRepository(SupportTicketCommentRepository commentRepository) {
        this.commentRepository = commentRepository;
    }

    @Transactional(readOnly = true)
    public List<SupportTicketCommentResponse> listComments(UUID ticketId) {
        requireCommentRepository();
        if (!ticketRepository.existsById(ticketId)) {
            throw new ResourceNotFoundException("Support ticket not found: " + ticketId);
        }
        return commentRepository.findBySupportTicketIdOrderByCreatedAtAsc(ticketId).stream()
                .map(SupportTicketCommentResponse::fromEntity).toList();
    }

    @Transactional
    public SupportTicketCommentResponse addComment(UUID ticketId, String rawBody, PlatformPrincipal principal) {
        requireCommentRepository();
        String body = rawBody == null ? "" : rawBody.trim();
        if (body.isEmpty() || body.length() > 5000) {
            throw new IllegalArgumentException("A reply must be between 1 and 5000 characters.");
        }
        if (!ticketRepository.existsById(ticketId)) {
            throw new ResourceNotFoundException("Support ticket not found: " + ticketId);
        }
        String authorName = principal.email();
        if (platformUserRepository != null) {
            authorName = platformUserRepository.findById(principal.platformUserId())
                    .map(PlatformUser::getFullName)
                    .filter(n -> n != null && !n.isBlank())
                    .orElse(principal.email());
        }
        if (authorName == null || authorName.isBlank()) authorName = "Platform staff";
        if (authorName.length() > 150) authorName = authorName.substring(0, 150);
        SupportTicketComment saved = commentRepository.save(SupportTicketComment.builder()
                .supportTicketCommentId(UUID.randomUUID())
                .supportTicketId(ticketId)
                .authorPlatformUserId(principal.platformUserId())
                .authorName(authorName)
                .body(body)
                .createdAt(Instant.now())
                .build());
        platformAuditWriter.record(principal, "SUPPORT_TICKET_COMMENT_ADDED", "SUPPORT_TICKET_MANAGE",
                "SUPPORT_TICKET", ticketId);
        return SupportTicketCommentResponse.fromEntity(saved);
    }

    private void requireCommentRepository() {
        if (commentRepository == null) {
            throw new IllegalStateException("Support ticket replies are unavailable.");
        }
    }

    @Transactional
    public SupportTicketResponse raiseTicket(UUID tenantId, CreateSupportTicketRequest req, UUID actorUserId, String actorName) {
        String ticketNumber = "SUP-" + LocalDate.now().getYear() + "-" + UUID.randomUUID().toString().substring(0, 5).toUpperCase();
        Instant now = Instant.now();

        SupportTicket ticket = SupportTicket.builder()
                .supportTicketId(UUID.randomUUID())
                .tenantId(tenantId)
                .ticketNumber(ticketNumber)
                .raisedByUserId(actorUserId)
                .raisedByName(actorName)
                .subject(req.subject())
                .description(req.description())
                .priority(req.priority() != null ? req.priority() : "MEDIUM")
                .category(req.category())
                .status("NEW")
                .createdAt(now)
                .createdBy(actorUserId)
                .updatedAt(now)
                .updatedBy(actorUserId)
                .rowVersion(1)
                .build();

        SupportTicket saved = ticketRepository.save(ticket);
        tenantAuditService.record(com.edu360.api.audit.AuditEventType.SUPPORT_TICKET_CREATED, null, actorUserId.toString(), null,
                "Support ticket raised: " + ticketNumber + " for tenant: " + tenantId);
        return SupportTicketResponse.fromEntity(saved);
    }

    @Transactional
    public SupportTicketResponse updateTicket(UUID ticketId, UpdateSupportTicketRequest req, PlatformPrincipal principal) {
        SupportTicket ticket = ticketRepository.findById(ticketId)
                .orElseThrow(() -> new ResourceNotFoundException("Support ticket not found: " + ticketId));

        String previousStatus = ticket.getStatus();
        if (req.priority() != null) {
            if (!List.of("LOW", "MEDIUM", "HIGH", "CRITICAL").contains(req.priority())) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "INVALID_SUPPORT_TICKET_PRIORITY");
            }
            ticket.setPriority(req.priority());
        }
        if (req.category() != null) {
            validateCategory(req.category());
            ticket.setCategory(req.category());
        }

        if (req.status() != null) {
            if (!List.of("NEW", "TRIAGED", "ASSIGNED", "ESCALATED", "RESOLVED", "CLOSED").contains(req.status())) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "INVALID_SUPPORT_TICKET_STATUS");
            }
            if (("RESOLVED".equals(req.status()) || "CLOSED".equals(req.status()))
                    && (req.resolutionNote() == null || req.resolutionNote().isBlank())) {
                throw new BusinessRuleViolationException("CLOSED".equals(req.status())
                        ? "Closing remark is required."
                        : "Resolution remark is required.");
            }
            ticket.setStatus(req.status());
            if ("CLOSED".equals(req.status())) {
                ticket.setClosedAt(Instant.now());
            } else if ("CLOSED".equals(previousStatus)) {
                // Reopening a closed ticket: it is no longer closed.
                ticket.setClosedAt(null);
            }
        }

        if ("NEW".equals(ticket.getStatus()) && ticket.getPriority() != null && ticket.getCategory() != null) {
            ticket.setStatus("TRIAGED");
        }

        if (req.assignedTo() != null) {
            ticket.setAssignedTo(req.assignedTo());
            if ("NEW".equals(ticket.getStatus())) {
                ticket.setStatus("ASSIGNED");
            }
        }

        if (req.resolutionNote() != null) {
            ticket.setResolutionNote(req.resolutionNote());
        }

        ticket.setUpdatedAt(Instant.now());
        ticket.setUpdatedBy(principal.platformUserId());

        SupportTicket saved = ticketRepository.save(ticket);
        platformAuditWriter.record(principal, "SUPPORT_TICKET_UPDATED", "SUPPORT_TICKET_MANAGE", "SUPPORT_TICKET", saved.getSupportTicketId());
        if (!java.util.Objects.equals(previousStatus, saved.getStatus())
                && ("RESOLVED".equals(saved.getStatus()) || "CLOSED".equals(saved.getStatus()))
                && inAppNotifier != null) {
            String status = saved.getStatus();
            String note = saved.getResolutionNote() == null ? "" : saved.getResolutionNote();
            inAppNotifier.notify(saved.getTenantId(), saved.getRaisedByUserId(), null,
                    "SUPPORT_TICKET_" + status, "Support ticket " + status,
                    saved.getTicketNumber() + " is " + status + ". " + note,
                    "SUPPORT_TICKET", saved.getSupportTicketId(), null, "NORMAL",
                    "support-ticket:" + saved.getSupportTicketId() + ":" + status);
        }
        return SupportTicketResponse.fromEntity(saved);
    }

    @Transactional
    public SupportTicketResponse escalateTicket(UUID ticketId, EscalateSupportTicketRequest request,
                                                PlatformPrincipal principal) {
        if (request == null || request.to() == null || !List.of("ENGINEERING", "RELEASE_MANAGER").contains(request.to()))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "INVALID_SUPPORT_TICKET_ESCALATION_TARGET");
        if (request.note() == null || request.note().isBlank())
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "SUPPORT_TICKET_ESCALATION_NOTE_REQUIRED");
        SupportTicket ticket = ticketRepository.findById(ticketId)
                .orElseThrow(() -> new ResourceNotFoundException("Support ticket not found: " + ticketId));
        if ("CLOSED".equals(ticket.getStatus()))
            throw new ResponseStatusException(HttpStatus.CONFLICT, "SUPPORT_TICKET_CLOSED");
        if (platformNotificationService == null || platformUserRepository == null)
            throw new IllegalStateException("Platform notification dependencies are unavailable for support escalation.");
        Instant now = Instant.now();
        ticket.setStatus("ESCALATED"); ticket.setEscalatedAt(now); ticket.setUpdatedAt(now);
        ticket.setUpdatedBy(principal.platformUserId());
        SupportTicket saved = ticketRepository.save(ticket);
        platformAuditWriter.record(principal, "SUPPORT_TICKET_ESCALATED", "SUPPORT_TICKET_MANAGE", "SUPPORT_TICKET", saved.getSupportTicketId());
        List<PlatformUser> recipients = new java.util.ArrayList<>(platformUserRepository.findAllByPlatformRoleAndStatus(PlatformRole.PRODUCT_OWNER, PlatformUserStatus.ACTIVE));
        if ("RELEASE_MANAGER".equals(request.to())) recipients.addAll(platformUserRepository.findAllByPlatformRoleAndStatus(PlatformRole.RELEASE_MANAGER, PlatformUserStatus.ACTIVE));
        String body = saved.getTicketNumber() + " was escalated to " + request.to() + ". " + request.note().trim();
        for (PlatformUser recipient : recipients) platformNotificationService.notify(recipient.getPlatformUserId(),
                "SUPPORT_TICKET_ESCALATED", "Support ticket escalated", body, "SUPPORT_TICKET",
                saved.getSupportTicketId(), "NORMAL", principal.platformUserId());
        return SupportTicketResponse.fromEntity(saved);
    }

    @Transactional
    public SupportAccessGrantResponse grantAccess(UUID tenantId, GrantSupportAccessRequest req, UUID actorUserId) {
        // Same 404 for a missing ticket and another tenant's ticket, so a tenant can't probe ticket IDs.
        ticketRepository.findById(req.ticketId())
                .filter(ticket -> tenantId.equals(ticket.getTenantId()))
                .orElseThrow(() -> new ResourceNotFoundException("Support ticket not found: " + req.ticketId()));

        if (req.durationHours() < 1 || req.durationHours() > 24) {
            throw new BusinessRuleViolationException("Rule PQ-21 / ck_support_access_grant_r1: Support access grant duration must be between 1 and 24 hours.");
        }

        Instant now = Instant.now();
        Instant expiresAt = now.plus(Duration.ofHours(req.durationHours()));

        // Supersede / withdraw any existing active grants for this ticket to avoid duplicate active grants
        try {
            List<SupportAccessGrant> existingActive = grantRepository
                    .findByTicketIdAndExpiresAtAfterAndWithdrawnAtIsNullOrderByGrantedAtDesc(req.ticketId(), now);
            if (existingActive != null) {
                for (SupportAccessGrant existing : existingActive) {
                    if (existing != null) {
                        existing.setWithdrawnAt(now);
                        existing.setUpdatedAt(now);
                        existing.setUpdatedBy(actorUserId);
                        grantRepository.save(existing);
                        if (supportSessionService != null) {
                            supportSessionService.endForGrant(existing.getSupportAccessGrantId());
                        }
                    }
                }
            }
        } catch (Exception ex) {
            // best-effort withdrawal of existing grants
        }

        SupportAccessGrant grant = SupportAccessGrant.builder()
                .supportAccessGrantId(UUID.randomUUID())
                .ticketId(req.ticketId())
                .tenantId(tenantId)
                .grantedByUserId(actorUserId)
                .institutionId(req.institutionId())
                .grantedAt(now)
                .expiresAt(expiresAt)
                .createdAt(now)
                .createdBy(actorUserId)
                .updatedAt(now)
                .updatedBy(actorUserId)
                .rowVersion(1)
                .build();

        SupportAccessGrant saved = grantRepository.save(grant);
        tenantAuditService.record(com.edu360.api.audit.AuditEventType.SUPPORT_ACCESS_GRANT_CREATED, null, actorUserId.toString(), null,
                "Support access grant created for ticket: " + req.ticketId() + " expires at: " + expiresAt);
        return SupportAccessGrantResponse.fromEntity(saved);
    }

    @Transactional
    public SupportAccessGrantResponse withdrawAccess(UUID tenantId, UUID grantId, UUID actorUserId) {
        SupportAccessGrant grant = grantRepository.findById(grantId)
                .filter(g -> tenantId.equals(g.getTenantId()))
                .orElseThrow(() -> new ResourceNotFoundException("Support access grant not found: " + grantId));
        if (grant.getWithdrawnAt() != null) {
            throw new BusinessRuleViolationException("Support access grant is already withdrawn.");
        }
        grant.setWithdrawnAt(Instant.now());
        grant.setUpdatedAt(Instant.now());
        grant.setUpdatedBy(actorUserId);
        SupportAccessGrant saved = grantRepository.save(grant);
        if (supportSessionService != null) {
            supportSessionService.endForGrant(grantId);
        }
        tenantAuditService.record(com.edu360.api.audit.AuditEventType.SUPPORT_ACCESS_GRANT_WITHDRAWN, null, actorUserId.toString(), null,
                "Support access grant withdrawn for ticket: " + grant.getTicketId());
        return SupportAccessGrantResponse.fromEntity(saved);
    }

    @Transactional
    public List<SupportAccessGrantResponse> listGrantsForTenant(UUID tenantId) {
        tenantAuditService.record(com.edu360.api.audit.AuditEventType.SENSITIVE_VIEW, null, null, null,
                "Viewed tenant support access grant history.");
        return grantRepository.findByTenantIdOrderByGrantedAtDesc(tenantId).stream()
                .map(SupportAccessGrantResponse::fromEntity)
                .toList();
    }

    @Transactional
    public List<SupportTicketResponse> listTicketsRaisedBy(UUID tenantId, UUID raisedByUserId) {
        tenantAuditService.record(com.edu360.api.audit.AuditEventType.SENSITIVE_VIEW, null, null, null,
                "Viewed own tenant support ticket list.");
        return ticketRepository.findByTenantIdAndRaisedByUserIdOrderByCreatedAtDesc(tenantId, raisedByUserId).stream()
                .map(SupportTicketResponse::fromEntity)
                .toList();
    }

    private void validateCategory(String category) {
        if (settingsJdbc == null) {
            throw new IllegalStateException("The support_ticket_categories setting is unavailable.");
        }
        Boolean allowed = settingsJdbc.queryForObject(
                "SELECT EXISTS (SELECT 1 FROM ref.setting_definition d CROSS JOIN LATERAL jsonb_array_elements_text(d.default_value) AS c(category) WHERE d.setting_key = ? AND c.category = ?)",
                Boolean.class, "support_ticket_categories", category);
        if (!Boolean.TRUE.equals(allowed)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "INVALID_SUPPORT_TICKET_CATEGORY");
        }
    }

    @Transactional(readOnly = true)
    public List<SupportTicketResponse> listTickets(UUID tenantId) {
        List<SupportTicket> list = (tenantId != null)
                ? ticketRepository.findByTenantIdOrderByCreatedAtDesc(tenantId)
                : ticketRepository.findAllPrioritizedByPriorityThenAge();
        return list.stream().map(SupportTicketResponse::fromEntity).toList();
    }

    /** Active platform staff a ticket can be assigned to. */
    @Transactional(readOnly = true)
    public List<com.edu360.api.platformops.support.dto.SupportAssigneeResponse> listAssignees() {
        if (platformUserRepository == null) return List.of();
        return platformUserRepository.findAll().stream()
                .filter(u -> u.getStatus() == PlatformUserStatus.ACTIVE)
                .map(u -> new com.edu360.api.platformops.support.dto.SupportAssigneeResponse(
                        u.getPlatformUserId(), u.getFullName(),
                        u.getPlatformRole() == null ? null : u.getPlatformRole().name()))
                .toList();
    }

    /** Platform side ends an active support access grant (and any open session on it). */
    @Transactional
    public SupportAccessGrantResponse withdrawGrantByPlatform(UUID grantId, PlatformPrincipal principal) {
        SupportAccessGrant grant = grantRepository.findById(grantId)
                .orElseThrow(() -> new ResourceNotFoundException("Support access grant not found: " + grantId));
        if (grant.getWithdrawnAt() != null) {
            throw new BusinessRuleViolationException("Support access grant is already withdrawn.");
        }
        Instant now = Instant.now();
        grant.setWithdrawnAt(now);
        grant.setUpdatedAt(now);
        grant.setUpdatedBy(principal.platformUserId());
        SupportAccessGrant saved = grantRepository.save(grant);
        if (supportSessionService != null) {
            supportSessionService.endForGrant(grantId);
        }
        platformAuditWriter.record(principal, "SUPPORT_ACCESS_GRANT_WITHDRAWN", "SUPPORT_ACCESS_USE",
                "SUPPORT_ACCESS_GRANT", grantId);
        return SupportAccessGrantResponse.fromEntity(saved);
    }

    @Transactional(readOnly = true)
    public List<SupportAccessGrantResponse> listActiveGrants() {
        return grantRepository.findByExpiresAtAfterAndWithdrawnAtIsNull(Instant.now()).stream()
                .map(SupportAccessGrantResponse::fromEntity)
                .toList();
    }

    @Transactional(readOnly = true)
    public SupportTicketResponse getTicket(UUID ticketId) {
        return ticketRepository.findById(ticketId)
                .map(SupportTicketResponse::fromEntity)
                .orElseThrow(() -> new ResourceNotFoundException("Support ticket not found: " + ticketId));
    }
}
