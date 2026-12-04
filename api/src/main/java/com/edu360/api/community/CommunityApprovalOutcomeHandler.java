package com.edu360.api.community;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import com.edu360.api.approval.ApprovalOutcomeHandler;
import com.edu360.api.approval.ApprovalRequest;
import com.edu360.api.exception.BusinessRuleViolationException;
import com.edu360.api.institution.AcademicCalendarEvent;
import com.edu360.api.institution.AcademicCalendarEventRepository;

/** Publishes community subjects only after the existing approval inbox reaches a final decision. */
@Component
public class CommunityApprovalOutcomeHandler implements ApprovalOutcomeHandler {
    private final JdbcTemplate jdbc;
    private final AcademicCalendarEventRepository calendar;
    private final CommunityMessagePort messages;
    private final CommunityFeePort fees;

    @org.springframework.beans.factory.annotation.Autowired
    public CommunityApprovalOutcomeHandler(JdbcTemplate jdbc,AcademicCalendarEventRepository calendar,
            org.springframework.beans.factory.ObjectProvider<CommunityMessagePort> messages,
            org.springframework.beans.factory.ObjectProvider<CommunityFeePort> fees){
        this(jdbc,calendar,messages.getIfAvailable(),fees.getIfAvailable());
    }

    CommunityApprovalOutcomeHandler(JdbcTemplate jdbc,AcademicCalendarEventRepository calendar,
            CommunityMessagePort messages,CommunityFeePort fees){
        this.jdbc=jdbc;this.calendar=calendar;this.messages=messages;this.fees=fees;
    }

    @Override
    public boolean supports(ApprovalRequest request){
        return request!=null && ("COMMUNITY_POST".equals(request.getProcessCode())||"EVENT".equals(request.getProcessCode()));
    }

    @Override
    @Transactional
    public void apply(UUID tenantId,ApprovalRequest request,boolean approved,UUID actorUserId){
        UUID subject=request.getSubjectId();
        UUID approvalId=request.getId().getApprovalRequestId();
        String reason=jdbc.query("select remark from app.approval_step where tenant_id=? and approval_request_id=? and decision in('APPROVED','REJECTED') order by decided_at desc limit 1",
                rs->rs.next()?rs.getString(1):null,tenantId,approvalId);
        if(!approved&&(reason==null||reason.isBlank())) reason="The approval request was declined.";
        Instant now=Instant.now();
        if("COMMUNITY_POST".equals(request.getProcessCode())){
            int changed=jdbc.update("update app.community_post set status=?,approved_by_user_id=?,approved_at=?,approval_reason=?,published_at=?,updated_by=?,row_version=row_version+1 where tenant_id=? and community_post_id=? and status='PENDING_APPROVAL' and author_user_id<>?",
                    approved?"PUBLISHED":"REJECTED",actorUserId,com.edu360.api.time.SqlTime.utc(now),approved?null:reason,approved?com.edu360.api.time.SqlTime.utc(now):null,actorUserId,tenantId,subject,actorUserId);
            if(changed==0) throw new BusinessRuleViolationException("COMMUNITY_APPROVAL_STATE","The post was not approved because it is no longer awaiting approval or the requester is its author. Next: refresh the approval inbox and open a pending request. Contact your institution Admin if the request should still be available.");
        } else {
            if(approved){
                var event=jdbc.query("select institution_id,title,starts_at,ends_at,fee_amount from app.event where tenant_id=? and community_event_id=? and status='PENDING_APPROVAL' and proposed_by_user_id<>?",
                        rs->rs.next()?new EventRow(rs.getObject(1,UUID.class),rs.getString(2),rs.getTimestamp(3).toInstant(),rs.getTimestamp(4).toInstant(),rs.getBigDecimal(5)):null,
                        tenantId,subject,actorUserId);
                if(event==null) throw new BusinessRuleViolationException("COMMUNITY_EVENT_APPROVAL_STATE","The event was not approved because it is no longer awaiting approval or the requester is its organiser. Next: refresh the approval inbox and open a pending event. Contact your institution Admin if the request should still be available.");
                UUID session=jdbc.query("select academic_session_id from app.academic_session where tenant_id=? and status='ACTIVE' and (institution_id=? or institution_id is null) order by case when institution_id=? then 0 else 1 end,start_date desc limit 1",
                        rs->rs.next()?rs.getObject(1,UUID.class):null,tenantId,event.institutionId(),event.institutionId());
                if(session==null) throw new BusinessRuleViolationException("COMMUNITY_EVENT_CALENDAR_SESSION","The event was not added to the calendar because no active academic session is configured. Next: ask the Academic Admin to configure the current session, then retry approval. Contact your Academic Admin if the session is already active.");
                AcademicCalendarEvent calendarEvent=new AcademicCalendarEvent();
                calendarEvent.setAcademicCalendarEventId(UUID.randomUUID());calendarEvent.setTenantId(tenantId);
                calendarEvent.setAcademicSessionId(session);calendarEvent.setInstitutionId(event.institutionId());
                calendarEvent.setSourceLevel("INSTITUTION");calendarEvent.setEventType("COMMUNITY_EVENT");
                calendarEvent.setTitle(event.title());calendarEvent.setStartDate(event.startsAt().atZone(java.time.ZoneOffset.UTC).toLocalDate());
                calendarEvent.setEndDate(event.endsAt().atZone(java.time.ZoneOffset.UTC).toLocalDate());
                calendarEvent.setCreatedBy(actorUserId);calendarEvent.setUpdatedBy(actorUserId);
                calendar.save(calendarEvent);
                int changed=jdbc.update("update app.event set status='APPROVED',approved_by_user_id=?,approved_at=?,approval_reason=null,calendar_event_id=?,updated_by=?,row_version=row_version+1 where tenant_id=? and community_event_id=? and status='PENDING_APPROVAL' and proposed_by_user_id<>?",
                        actorUserId,com.edu360.api.time.SqlTime.utc(now),calendarEvent.getAcademicCalendarEventId(),actorUserId,tenantId,subject,actorUserId);
                if(changed==0) throw new BusinessRuleViolationException("COMMUNITY_EVENT_APPROVAL_STATE","The event was not approved because its state changed during the decision. Next: refresh the approval inbox and review the latest event status. Contact your institution Admin if it remains pending.");
                jdbc.update("insert into app.community_event_notification(tenant_id,notification_id,institution_id,community_event_id,recipient_user_id,notification_kind) values(?,?,?,?,?,'EVENT_APPROVED')",
                        tenantId,UUID.randomUUID(),event.institutionId(),subject,request.getRequestedByUserId());
                if(event.feeAmount()!=null&&event.feeAmount().signum()>0&&fees!=null)
                    fees.requestEventFee(tenantId,event.institutionId(),subject,event.feeAmount());
                if(messages!=null) messages.enqueue(tenantId,event.institutionId(),subject,"EVENT_APPROVED",actorUserId);
            }else{
                int changed=jdbc.update("update app.event set status='REJECTED',approved_by_user_id=?,approved_at=?,approval_reason=?,updated_by=?,row_version=row_version+1 where tenant_id=? and community_event_id=? and status='PENDING_APPROVAL' and proposed_by_user_id<>?",
                        actorUserId,com.edu360.api.time.SqlTime.utc(now),reason,actorUserId,tenantId,subject,actorUserId);
                if(changed==0) throw new BusinessRuleViolationException("COMMUNITY_EVENT_APPROVAL_STATE","The event was not rejected because it is no longer awaiting approval or the requester is its organiser. Next: refresh the approval inbox and open a pending event. Contact your institution Admin if the request should still be available.");
                jdbc.update("insert into app.community_event_notification(tenant_id,notification_id,institution_id,community_event_id,recipient_user_id,notification_kind) values(?,?,?,?,?,'EVENT_REJECTED')",
                        tenantId,UUID.randomUUID(),request.getInstitutionId(),subject,request.getRequestedByUserId());
                if(messages!=null) messages.enqueue(tenantId,request.getInstitutionId(),subject,"EVENT_REJECTED",actorUserId);
            }
        }
    }
    private record EventRow(UUID institutionId,String title,Instant startsAt,Instant endsAt,java.math.BigDecimal feeAmount){}
}
