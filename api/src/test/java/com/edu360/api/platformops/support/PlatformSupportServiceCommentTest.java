package com.edu360.api.platformops.support;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.edu360.api.audit.AuditLogService;
import com.edu360.api.config.PlatformPrincipal;
import com.edu360.api.exception.ResourceNotFoundException;
import com.edu360.api.platform.PlatformRole;
import com.edu360.api.platform.PlatformUser;
import com.edu360.api.platform.PlatformUserRepository;
import com.edu360.api.platformops.role.PlatformAuditWriter;

class PlatformSupportServiceCommentTest {

    private static final UUID USER_ID = UUID.randomUUID();
    private static final UUID TICKET_ID = UUID.randomUUID();

    private SupportTicketRepository ticketRepository;
    private SupportTicketCommentRepository commentRepository;
    private PlatformAuditWriter auditWriter;
    private PlatformUserRepository userRepository;
    private PlatformSupportService service;
    private PlatformPrincipal principal;

    @BeforeEach
    void setUp() {
        ticketRepository = mock(SupportTicketRepository.class);
        commentRepository = mock(SupportTicketCommentRepository.class);
        auditWriter = mock(PlatformAuditWriter.class);
        userRepository = mock(PlatformUserRepository.class);
        service = new PlatformSupportService(ticketRepository, mock(SupportAccessGrantRepository.class),
                auditWriter, mock(AuditLogService.class));
        service.setCommentRepository(commentRepository);
        service.setPlatformNotificationDependencies(null, userRepository);
        principal = new PlatformPrincipal(USER_ID, PlatformRole.SUPPORT_MANAGER, "s@edu360.local", false);
        when(ticketRepository.existsById(TICKET_ID)).thenReturn(true);
        when(commentRepository.save(any(SupportTicketComment.class))).thenAnswer(i -> i.getArgument(0));
    }

    @Test
    void addComment_trimsBody_usesStaffNameAndAudits() {
        PlatformUser user = mock(PlatformUser.class);
        when(user.getFullName()).thenReturn("Asha Rao");
        when(userRepository.findById(USER_ID)).thenReturn(Optional.of(user));

        var result = service.addComment(TICKET_ID, "  hello team  ", principal);

        assertThat(result.body()).isEqualTo("hello team");
        assertThat(result.authorName()).isEqualTo("Asha Rao");
        assertThat(result.supportTicketId()).isEqualTo(TICKET_ID);
        verify(auditWriter).record(principal, "SUPPORT_TICKET_COMMENT_ADDED", "SUPPORT_TICKET_MANAGE",
                "SUPPORT_TICKET", TICKET_ID);
    }

    @Test
    void addComment_rejectsBlankAndTooLong() {
        assertThatThrownBy(() -> service.addComment(TICKET_ID, "   ", principal))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.addComment(TICKET_ID, "x".repeat(5001), principal))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.addComment(TICKET_ID, null, principal))
                .isInstanceOf(IllegalArgumentException.class);
        verify(commentRepository, never()).save(any());
    }

    @Test
    void addComment_unknownTicketIsNotFound() {
        UUID other = UUID.randomUUID();
        when(ticketRepository.existsById(other)).thenReturn(false);
        assertThatThrownBy(() -> service.addComment(other, "hi", principal))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void listComments_returnsRepositoryRowsInOrder() {
        SupportTicketComment c = SupportTicketComment.builder().supportTicketCommentId(UUID.randomUUID())
                .supportTicketId(TICKET_ID).authorPlatformUserId(USER_ID).authorName("A").body("b")
                .createdAt(java.time.Instant.now()).build();
        when(commentRepository.findBySupportTicketIdOrderByCreatedAtAsc(TICKET_ID)).thenReturn(List.of(c));
        assertThat(service.listComments(TICKET_ID)).hasSize(1);
    }
}
