package com.edu360.api.community;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

import java.util.UUID;
import java.sql.ResultSet;
import java.sql.Timestamp;
import java.time.Instant;
import java.math.BigDecimal;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.ResultSetExtractor;
import org.mockito.ArgumentCaptor;
import com.edu360.api.institution.AcademicCalendarEvent;

import com.edu360.api.approval.ApprovalRequest;
import com.edu360.api.approval.ApprovalRequestId;
import com.edu360.api.exception.BusinessRuleViolationException;
import com.edu360.api.institution.AcademicCalendarEventRepository;

@ExtendWith(MockitoExtension.class)
class CommunityApprovalOutcomeHandlerTest {
    @Mock JdbcTemplate jdbc;
    @Mock AcademicCalendarEventRepository calendar;

    private CommunityApprovalOutcomeHandler handler(){
        return new CommunityApprovalOutcomeHandler(jdbc,calendar,(CommunityMessagePort)null,(CommunityFeePort)null);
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
    void postAuthorCannotApproveTheirOwnSubmission(){
        UUID tenant=UUID.randomUUID(),approval=UUID.randomUUID(),post=UUID.randomUUID(),author=UUID.randomUUID();
        when(jdbc.query(anyString(),any(ResultSetExtractor.class),any(Object[].class))).thenReturn(null);
        when(jdbc.update(anyString(),any(Object[].class))).thenReturn(0);
        ApprovalRequest ownRequest=ApprovalRequest.builder().id(new ApprovalRequestId(tenant,approval))
                .processCode("COMMUNITY_POST").subjectType("COMMUNITY_POST").subjectId(post)
                .requestedByUserId(author).build();
        assertThatThrownBy(()->handler().apply(tenant,ownRequest,true,author))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("cannot be approved by its author");
        ArgumentCaptor<String> sql=ArgumentCaptor.forClass(String.class);
        verify(jdbc).update(sql.capture(),any(Object[].class));
        assertThat(sql.getValue()).contains("author_user_id<>?");
    }

    @Test
    void rejectedPostStoresTheApprovalInboxReason(){
        UUID tenant=UUID.randomUUID(),approval=UUID.randomUUID(),post=UUID.randomUUID(),actor=UUID.randomUUID();
        when(jdbc.query(anyString(),any(ResultSetExtractor.class),any(Object[].class))).thenReturn("Post violates the community guidelines.");
        when(jdbc.update(anyString(),any(Object[].class))).thenReturn(1);

        handler().apply(tenant,request(tenant,approval,"COMMUNITY_POST",post),false,actor);

        ArgumentCaptor<String> sql=ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<Object[]> args=ArgumentCaptor.forClass(Object[].class);
        verify(jdbc).update(sql.capture(),args.capture());
        assertThat(sql.getValue()).contains("status='PENDING_APPROVAL'").contains("approval_reason");
        assertThat(java.util.Arrays.asList(args.getValue())).contains("REJECTED","Post violates the community guidelines.");
    }

    @Test
    void rejectedEventStoresReasonAndQueuesMessagePortNotification(){
        UUID tenant=UUID.randomUUID(),approval=UUID.randomUUID(),event=UUID.randomUUID(),actor=UUID.randomUUID(),institution=UUID.randomUUID(),requester=UUID.randomUUID();
        when(jdbc.query(anyString(),any(ResultSetExtractor.class),any(Object[].class))).thenReturn("Venue is unavailable.");
        when(jdbc.update(anyString(),any(Object[].class))).thenReturn(1);
        ApprovalRequest req=ApprovalRequest.builder().id(new ApprovalRequestId(tenant,approval))
                .institutionId(institution).processCode("EVENT").subjectType("COMMUNITY_EVENT").subjectId(event)
                .requestedByUserId(requester).build();

        handler().apply(tenant,req,false,actor);

        ArgumentCaptor<String> sql=ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<Object[]> args=ArgumentCaptor.forClass(Object[].class);
        verify(jdbc,times(2)).update(sql.capture(),args.capture());
        assertThat(sql.getAllValues().get(0)).contains("status='PENDING_APPROVAL'").contains("approval_reason");
        assertThat(java.util.Arrays.asList(args.getAllValues().get(0))).contains("REJECTED","Venue is unavailable.");
        assertThat(sql.getAllValues().get(1)).contains("community_event_notification");
    }

    @Test
    void eventApprovalCannotBeCompletedByItsOrganiser(){
        UUID tenant=UUID.randomUUID(),approval=UUID.randomUUID(),event=UUID.randomUUID(),actor=UUID.randomUUID();
        when(jdbc.query(anyString(),any(ResultSetExtractor.class),any(Object[].class))).thenReturn(null);

        assertThatThrownBy(()->handler().apply(tenant,request(tenant,approval,"EVENT",event),true,actor))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("cannot be approved by its organiser");
        ArgumentCaptor<String> sql=ArgumentCaptor.forClass(String.class);
        verify(jdbc,times(2)).query(sql.capture(),any(ResultSetExtractor.class),any(Object[].class));
        assertThat(sql.getAllValues().get(1)).contains("proposed_by_user_id<>?");
    }

    @Test
    void approvedEventIsInsertedIntoTheExistingAcademicCalendar(){
        UUID tenant=UUID.randomUUID(),approval=UUID.randomUUID(),eventId=UUID.randomUUID();
        UUID actor=UUID.randomUUID(),institution=UUID.randomUUID(),session=UUID.randomUUID();
        Instant starts=Instant.parse("2027-02-10T09:00:00Z"),ends=Instant.parse("2027-02-10T12:00:00Z");
        BigDecimal fee=new BigDecimal("250.00");
        when(jdbc.query(anyString(),any(ResultSetExtractor.class),any(Object[].class))).thenAnswer(invocation->{
            String sql=invocation.getArgument(0);
            ResultSetExtractor extractor=invocation.getArgument(1);
            ResultSet rs=mock(ResultSet.class);
            if(sql.contains("select remark")){
                when(rs.next()).thenReturn(false);
            }else if(sql.contains("select institution_id,title")){
                when(rs.next()).thenReturn(true,false);
                when(rs.getObject(1,UUID.class)).thenReturn(institution);
                when(rs.getString(2)).thenReturn("College Fest");
                when(rs.getTimestamp(3)).thenReturn(Timestamp.from(starts));
                when(rs.getTimestamp(4)).thenReturn(Timestamp.from(ends));
                when(rs.getBigDecimal(5)).thenReturn(fee);
            }else if(sql.contains("select academic_session_id")){
                when(rs.next()).thenReturn(true,false);
                when(rs.getObject(1,UUID.class)).thenReturn(session);
            }
            return extractor.extractData(rs);
        });
        when(jdbc.update(anyString(),any(Object[].class))).thenReturn(1);
        ApprovalRequest request=ApprovalRequest.builder()
                .id(new ApprovalRequestId(tenant,approval)).institutionId(institution)
                .processCode("EVENT").subjectType("COMMUNITY_EVENT").subjectId(eventId)
                .requestedByUserId(UUID.randomUUID()).build();

        handler().apply(tenant,request,true,actor);

        ArgumentCaptor<AcademicCalendarEvent> calendarEvent=ArgumentCaptor.forClass(AcademicCalendarEvent.class);
        verify(calendar).save(calendarEvent.capture());
        assertThat(calendarEvent.getValue().getEventType()).isEqualTo("COMMUNITY_EVENT");
        assertThat(calendarEvent.getValue().getInstitutionId()).isEqualTo(institution);
        ArgumentCaptor<String> updates=ArgumentCaptor.forClass(String.class);
        verify(jdbc,atLeastOnce()).update(updates.capture(),any(Object[].class));
        assertThat(updates.getAllValues().stream().anyMatch(sql->sql.contains("calendar_event_id"))).isTrue();
    }
}
