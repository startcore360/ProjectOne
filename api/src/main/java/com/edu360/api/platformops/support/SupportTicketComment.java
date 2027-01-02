package com.edu360.api.platformops.support;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** A reply a platform staff member left on a support ticket (platform.support_ticket_comment). */
@Entity
@Table(name = "support_ticket_comment", schema = "platform")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SupportTicketComment {

    @Id
    @Column(name = "support_ticket_comment_id", nullable = false)
    private UUID supportTicketCommentId;

    @Column(name = "support_ticket_id", nullable = false)
    private UUID supportTicketId;

    @Column(name = "author_platform_user_id", nullable = false)
    private UUID authorPlatformUserId;

    @Column(name = "author_name", nullable = false, length = 150)
    private String authorName;

    @Column(name = "body", nullable = false)
    private String body;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;
}
