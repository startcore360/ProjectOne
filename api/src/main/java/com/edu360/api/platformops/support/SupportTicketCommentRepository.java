package com.edu360.api.platformops.support;

import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

public interface SupportTicketCommentRepository extends JpaRepository<SupportTicketComment, UUID> {

    List<SupportTicketComment> findBySupportTicketIdOrderByCreatedAtAsc(UUID supportTicketId);
}
