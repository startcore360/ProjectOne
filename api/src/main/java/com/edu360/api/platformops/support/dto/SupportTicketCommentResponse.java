package com.edu360.api.platformops.support.dto;

import java.time.Instant;
import java.util.UUID;

import com.edu360.api.platformops.support.SupportTicketComment;

public record SupportTicketCommentResponse(
        UUID supportTicketCommentId,
        UUID supportTicketId,
        UUID authorPlatformUserId,
        String authorName,
        String body,
        Instant createdAt) {

    public static SupportTicketCommentResponse fromEntity(SupportTicketComment c) {
        return new SupportTicketCommentResponse(c.getSupportTicketCommentId(), c.getSupportTicketId(),
                c.getAuthorPlatformUserId(), c.getAuthorName(), c.getBody(), c.getCreatedAt());
    }
}
