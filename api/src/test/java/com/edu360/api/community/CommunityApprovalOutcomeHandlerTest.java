package com.edu360.api.community;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.ResultSetExtractor;

import com.edu360.api.approval.ApprovalRequest;
import com.edu360.api.approval.ApprovalRequestId;
import com.edu360.api.exception.BusinessRuleViolationException;
import com.edu360.api.institution.AcademicCalendarEventRepository;

@ExtendWith(MockitoExtension.class)
class CommunityApprovalOutcomeHandlerTest {
    @Mock JdbcTemplate jdbc;
    @Mock AcademicCalendarEventRepository calendar;

    private CommunityApprovalOutcomeHandler handler(){
        return new CommunityApprovalOutcomeHandler(jdbc,calendar,null,null);
    }

    private ApprovalRequest request(UUID tenant,UUID approval,String process,UUID subject){
        return ApprovalRequest.builder()
                .id(new ApprovalRequestId(tenant,approval))
                .processCode(process)
                .subjectType("COMMUNITY_POST".equals(process)?"COMMUNITY_POST":"COMMUNITY_EVENT")
                .subjectId(subject)
                .requestedByUserId(UUID.randomUUID())
                .build();
    }

    @Test
    void registersBothCommunityAndEventApprovalProcesses(){
        var h=handler();
        assertThat(h.supports(request(UUID.randomUUID(),UUID.randomUUID(),"COMMUNITY_POST",UUID.randomUUID()))).isTrue();
        assertThat(h.supports(request(UUID.randomUUID(),UUID.randomUUID(),"EVENT",UUID.randomUUID()))).isTrue();
        assertThat(h.supports(request(UUID.randomUUID(),UUID.randomUUID(),"OTHER",UUID.randomUUID()))).isFalse();
    }

    @Test
    void approvedPostIsPublishedOnlyWhenApproverIsNotTheAuthor(){
        UUID tenant=UUID.randomUUID(),approval=UUID.randomUUID(),post=UUID.randomUUID(),actor=UUID.randomUUID();
        when(jdbc.query(anyString(),any(ResultSetExtractor.class),any(Object[].class))).thenReturn(null);
        when(jdbc.update(anyString(),any(Object[].class))).thenReturn(1);

        handler().apply(tenant,request(tenant,approval,"COMMUNITY_POST",post),true,actor);

        org.mockito.ArgumentCaptor<String> sql=org.mockito.ArgumentCaptor.forClass(String.class);
        verify(jdbc).update(sql.capture(),any(Object[].class));
        assertThat(sql.getValue()).contains("status='PENDING_APPROVAL'").contains("author_user_id<>?");
    }

    @Test
    void eventApprovalCannotBeCompletedByItsOrganiser(){
        UUID tenant=UUID.randomUUID(),approval=UUID.randomUUID(),event=UUID.randomUUID(),actor=UUID.randomUUID();
        when(jdbc.query(anyString(),any(ResultSetExtractor.class),any(Object[].class))).thenReturn(null);

        assertThatThrownBy(()->handler().apply(tenant,request(tenant,approval,"EVENT",event),true,actor))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("cannot be approved by its organiser");
    }
}
