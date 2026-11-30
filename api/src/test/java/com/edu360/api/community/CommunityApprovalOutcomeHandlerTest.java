package com.edu360.api.community;

import static org.assertj.core.api.Assertions.assertThat;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

import com.edu360.api.approval.ApprovalRequest;
import com.edu360.api.institution.AcademicCalendarEventRepository;

class CommunityApprovalOutcomeHandlerTest {
    private final CommunityApprovalOutcomeHandler handler =
            new CommunityApprovalOutcomeHandler(new JdbcTemplate(), null, null, null);

    @Test
    void routesCommunityPostApprovalThroughTheExistingOutcomeHook(){
        assertThat(handler.supports(ApprovalRequest.builder().processCode("COMMUNITY_POST").build())).isTrue();
    }

    @Test
    void routesEventApprovalThroughTheExistingOutcomeHook(){
        assertThat(handler.supports(ApprovalRequest.builder().processCode("EVENT").build())).isTrue();
    }

    @Test
    void ignoresApprovalProcessesOutsideCommunity(){
        assertThat(handler.supports(ApprovalRequest.builder().processCode("NOTICE").build())).isFalse();
    }
}
