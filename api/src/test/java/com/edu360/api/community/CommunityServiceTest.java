package com.edu360.api.community;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

import java.util.UUID;
import java.util.Map;
import java.util.List;

import org.springframework.jdbc.core.ResultSetExtractor;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.jdbc.core.JdbcTemplate;

import com.edu360.api.audit.AuditLogService;
import com.edu360.api.institution.AcademicCalendarEventRepository;
import com.edu360.api.rbac.PermissionEvaluatorService;
import com.edu360.api.rbac.RbacPrincipal;
import com.edu360.api.rbac.RbacScope;
import com.edu360.api.rbac.RbacTarget;

@ExtendWith(MockitoExtension.class)
class CommunityServiceTest {
    @Mock JdbcTemplate jdbc;
    @Mock CommunityAudienceResolver audiences;
    @Mock PermissionEvaluatorService permissions;
    @Mock AuditLogService audit;
    @Mock AcademicCalendarEventRepository calendar;

    private CommunityService service(){
        return new CommunityService(jdbc,audiences,permissions,audit,calendar);
    }

    @Test
    void pinUsesTheApprovedPostApprovalActionMapping(){
        UUID tenant=UUID.randomUUID(),user=UUID.randomUUID(),institution=UUID.randomUUID(),post=UUID.randomUUID(),author=UUID.randomUUID();
        doReturn(author).when(jdbc).query(anyString(),any(ResultSetExtractor.class),any(Object[].class));
        when(jdbc.update(anyString(),any(Object[].class))).thenReturn(1);
        service().pin(new RbacPrincipal(tenant,user),institution,post,true,"Important notice");

        verify(permissions).authorize(new RbacPrincipal(tenant,user),"COMMUNITY_POST_APPROVE",
                RbacScope.institution(institution),RbacTarget.of(author));
    }

    @Test
    void hideCommentUsesTheModerationActionAndUpdatesRatherThanDeletesTheRecord(){
        UUID tenant=UUID.randomUUID(),user=UUID.randomUUID(),institution=UUID.randomUUID(),comment=UUID.randomUUID();
        when(jdbc.update(anyString(),any(Object[].class))).thenReturn(1);
        service().hideComment(new RbacPrincipal(tenant,user),institution,comment,"Safety review",true);

        verify(permissions).authorize(new RbacPrincipal(tenant,user),"COMMUNITY_COMMENT_HIDE",
                RbacScope.institution(institution),RbacTarget.of(comment));
        ArgumentCaptor<String> sql=ArgumentCaptor.forClass(String.class);
        verify(jdbc).update(sql.capture(),any(Object[].class));
        assertThat(sql.getValue()).contains("update app.community_comment")
                .contains("hidden_by_user_id").contains("hide_reason")
                .doesNotContain("delete from app.community_comment");
    }

    @Test
    void feedReturnsOnlyTheServerResolvedAudienceAndKeepsInstitutionScopeInTheQuery(){
        UUID tenant=UUID.randomUUID(),user=UUID.randomUUID(),institution=UUID.randomUUID();
        UUID permittedSection=UUID.randomUUID(),otherSection=UUID.randomUUID();
        com.edu360.api.tenant.TenantContext.set(tenant,com.edu360.api.tenant.IsolationMode.SHARED,null,
                "LIST",java.util.Set.of(institution),"CLASS_TEACHER",com.edu360.api.rbac.ScopeType.INSTITUTION);
        when(jdbc.queryForObject(anyString(),eq(Integer.class),any(),any())).thenReturn(1);
        Map<String,Object> permitted=new java.util.HashMap<>();
        permitted.put("community_post_id",UUID.randomUUID());permitted.put("audience_kind","SECTION");permitted.put("audience_target_id",permittedSection);
        Map<String,Object> other=new java.util.HashMap<>();
        other.put("community_post_id",UUID.randomUUID());other.put("audience_kind","SECTION");other.put("audience_target_id",otherSection);
        when(audiences.resolve(any(),eq(institution))).thenReturn(List.of(
                new CommunityAudienceResolver.Audience(institution,"SECTION",permittedSection)));
        when(jdbc.queryForList(anyString(),any(Object[].class))).thenReturn(List.of(permitted));

        try {
            var result=service().feed(new RbacPrincipal(tenant,user),institution);
            assertThat(result).containsExactly(permitted);
            org.mockito.ArgumentCaptor<String> sql=org.mockito.ArgumentCaptor.forClass(String.class);
            org.mockito.ArgumentCaptor<Object[]> parameters=org.mockito.ArgumentCaptor.forClass(Object[].class);
            verify(jdbc).queryForList(sql.capture(),parameters.capture());
            assertThat(sql.getValue()).contains("p.tenant_id=?").contains("p.institution_id=?")
                    .contains("p.audience_kind=?").contains("p.audience_target_id=?");
            assertThat(parameters.getValue()).contains(permittedSection);
        } finally {
            com.edu360.api.tenant.TenantContext.clear();
        }
    }

    @Test
    void moderationQueueReturnsReportedContentContextWithoutExposingIdsToTheUi(){
        UUID tenant=UUID.randomUUID(),user=UUID.randomUUID(),institution=UUID.randomUUID();
        when(jdbc.queryForList(anyString(),any(Object[].class))).thenReturn(List.of());
        service().moderationQueue(new RbacPrincipal(tenant,user),institution);
        ArgumentCaptor<String> sql=ArgumentCaptor.forClass(String.class);
        verify(jdbc).queryForList(sql.capture(),any(Object[].class));
        assertThat(sql.getValue()).contains("target_type","target_id","content_excerpt")
                .contains("community_post_report").contains("community_comment_report")
                .contains("x.institution_id=r.institution_id");
    }

    @Test
    void eventListAppliesServerResolvedAudienceInTheSqlQuery(){
        UUID tenant=UUID.randomUUID(),user=UUID.randomUUID(),institution=UUID.randomUUID();
        Map<String,Object> event=new java.util.HashMap<>();
        event.put("community_event_id",UUID.randomUUID());event.put("audience_kind","INSTITUTION");event.put("audience_target_id",null);
        com.edu360.api.tenant.TenantContext.set(tenant,com.edu360.api.tenant.IsolationMode.SHARED,null,
                "LIST",java.util.Set.of(institution),"COLLEGE_STUDENT",com.edu360.api.rbac.ScopeType.INSTITUTION);
        when(jdbc.queryForObject(anyString(),eq(Integer.class),any(),any())).thenReturn(1);
        when(audiences.resolve(any(),eq(institution))).thenReturn(List.of(
                new CommunityAudienceResolver.Audience(institution,"INSTITUTION",null)));
        when(jdbc.queryForList(anyString(),any(Object[].class))).thenReturn(List.of(event));
        try{
            assertThat(service().events(new RbacPrincipal(tenant,user),institution)).containsExactly(event);
            ArgumentCaptor<String> sql=ArgumentCaptor.forClass(String.class);
            ArgumentCaptor<Object[]> parameters=ArgumentCaptor.forClass(Object[].class);
            verify(jdbc).queryForList(sql.capture(),parameters.capture());
            assertThat(sql.getValue()).contains("e.tenant_id=?").contains("e.institution_id=?")
                    .contains("e.audience_kind=?").contains("e.audience_target_id IS NULL");
            assertThat(parameters.getValue()).contains(tenant,institution,user);
        }finally{com.edu360.api.tenant.TenantContext.clear();}
    }

    @Test
    void commentReportUsesLikeCommentPermissionAndStoresCommentReport(){
        UUID tenant=UUID.randomUUID(),user=UUID.randomUUID(),institution=UUID.randomUUID(),post=UUID.randomUUID(),comment=UUID.randomUUID();
        doReturn(post).when(jdbc).query(anyString(),any(ResultSetExtractor.class),any(Object[].class));
        Map<String,Object> audienceRow=new java.util.HashMap<>();
        audienceRow.put("audience_kind","INSTITUTION");audienceRow.put("audience_target_id",null);
        when(jdbc.queryForList(anyString(),any(Object[].class))).thenReturn(List.of(audienceRow));
        when(audiences.resolve(any(),eq(institution))).thenReturn(List.of(new CommunityAudienceResolver.Audience(institution,"INSTITUTION",null)));
        when(jdbc.update(anyString(),any(Object[].class))).thenReturn(1);

        service().reportComment(new RbacPrincipal(tenant,user),institution,comment,"Abusive comment");

        verify(permissions).authorize(new RbacPrincipal(tenant,user),"COMMUNITY_LIKE_COMMENT",
                RbacScope.institution(institution),RbacTarget.of(comment));
        org.mockito.ArgumentCaptor<String> sql=org.mockito.ArgumentCaptor.forClass(String.class);
        verify(jdbc,org.mockito.Mockito.atLeastOnce()).update(sql.capture(),any(Object[].class));
        assertThat(sql.getAllValues()).anyMatch(value->value.contains("insert into app.community_comment_report"));
    }

    @Test
    void eventAttendanceUsesTheOrganiserIdentityAsTheApprovalTarget(){
        UUID tenant=UUID.randomUUID(),user=UUID.randomUUID(),organiser=UUID.randomUUID(),institution=UUID.randomUUID(),event=UUID.randomUUID(),attendee=UUID.randomUUID();
        doReturn(List.of(organiser)).when(jdbc).query(anyString(),any(ResultSetExtractor.class),any(Object[].class));
        when(permissions.can(eq(new RbacPrincipal(tenant,user)),eq("EVENT_PROPOSE"),eq(RbacScope.institution(institution)),eq(RbacTarget.NONE)))
                .thenReturn(com.edu360.api.rbac.PermissionDecision.allow());
        when(permissions.can(eq(new RbacPrincipal(tenant,user)),eq("EVENT_APPROVE"),eq(RbacScope.institution(institution)),eq(RbacTarget.of(organiser))))
                .thenReturn(com.edu360.api.rbac.PermissionDecision.allow());
        when(jdbc.queryForObject(anyString(),eq(Integer.class),any(),any(),any(),any())).thenReturn(1);
        when(jdbc.update(anyString(),any(Object[].class))).thenReturn(1);

        service().markAttendance(new RbacPrincipal(tenant,user),institution,event,attendee,"PRESENT");

        verify(permissions).can(new RbacPrincipal(tenant,user),"EVENT_APPROVE",
                RbacScope.institution(institution),RbacTarget.of(organiser));
    }

    @Test
    void postPhotoDeclarationIsRecordedWithActorAndTimestamp(){
        UUID tenant=UUID.randomUUID(),user=UUID.randomUUID(),institution=UUID.randomUUID(),file=UUID.randomUUID();
        com.edu360.api.tenant.TenantContext.set(tenant,com.edu360.api.tenant.IsolationMode.SHARED,null,
                "LIST",java.util.Set.of(institution),"SCHOOL_ADMIN",com.edu360.api.rbac.ScopeType.INSTITUTION);
        when(jdbc.queryForObject(anyString(),eq(Integer.class),any(),any())).thenReturn(1);
        when(jdbc.queryForList(anyString(),eq(String.class),any(),any(),any())).thenReturn(List.of("image/jpeg"));
        when(jdbc.update(anyString(),any(Object[].class))).thenReturn(1);
        try{
            service().createPost(new RbacPrincipal(tenant,user),
                    new CommunityService.PostCommand(institution,"Photo update","INSTITUTION",null,List.of(file),List.of(),true,true));
            org.mockito.ArgumentCaptor<com.edu360.api.audit.AuditEntry> entry=
                    org.mockito.ArgumentCaptor.forClass(com.edu360.api.audit.AuditEntry.class);
            verify(audit).record(entry.capture());
            assertThat(entry.getValue().newValues()).containsEntry("photo_consent_declaration",true);
            assertThat(entry.getValue().newValues()).containsKey("actor").containsKey("recorded_at");
            assertThat(entry.getValue().newValues().get("actor")).isEqualTo(user.toString());
        }finally{com.edu360.api.tenant.TenantContext.clear();}
    }

    @Test
    void documentAttachmentDoesNotRequirePhotoDeclaration(){
        UUID tenant=UUID.randomUUID(),user=UUID.randomUUID(),institution=UUID.randomUUID(),file=UUID.randomUUID();
        com.edu360.api.tenant.TenantContext.set(tenant,com.edu360.api.tenant.IsolationMode.SHARED,null,
                "LIST",java.util.Set.of(institution),"COLLEGE_ADMIN",com.edu360.api.rbac.ScopeType.INSTITUTION);
        when(jdbc.queryForObject(anyString(),eq(Integer.class),any(),any())).thenReturn(1);
        when(jdbc.queryForList(anyString(),eq(String.class),any(),any(),any())).thenReturn(List.of("application/pdf"));
        when(jdbc.update(anyString(),any(Object[].class))).thenReturn(1);
        try{
            var result=service().createPost(new RbacPrincipal(tenant,user),
                    new CommunityService.PostCommand(institution,"Document update","INSTITUTION",null,List.of(file),List.of(),true,false));
            assertThat(result.get("status")).isEqualTo("PUBLISHED");
            verify(audit,never()).record(any());
        }finally{com.edu360.api.tenant.TenantContext.clear();}
    }

    @Test
    void photoConsentUsesTheAuthenticatedGuardianAsGiverAndRecorder(){
        UUID tenant=UUID.randomUUID(),user=UUID.randomUUID(),institution=UUID.randomUUID(),student=UUID.randomUUID();
        com.edu360.api.tenant.TenantContext.set(tenant,com.edu360.api.tenant.IsolationMode.SHARED,null,
                "LIST",java.util.Set.of(institution),"PARENT_SCHOOL",com.edu360.api.rbac.ScopeType.INSTITUTION);
        when(jdbc.queryForObject(anyString(),eq(Integer.class),any(),any())).thenReturn(1);
        when(jdbc.update(anyString(),any(Object[].class))).thenReturn(1);
        try {
            service().recordPhotoConsent(new RbacPrincipal(tenant,user),institution,student,"COMMUNITY","GRANTED",null);
            org.mockito.ArgumentCaptor<String> sql=org.mockito.ArgumentCaptor.forClass(String.class);
            org.mockito.ArgumentCaptor<Object[]> args=org.mockito.ArgumentCaptor.forClass(Object[].class);
            verify(jdbc).update(sql.capture(),args.capture());
            assertThat(sql.getValue()).contains("insert into app.community_photo_consent_event");
            assertThat(java.util.Arrays.asList(args.getValue())).contains(tenant,institution,student,user,"GRANTED","COMMUNITY");
            assertThat(java.util.Arrays.asList(args.getValue()).stream().filter(user::equals).count()).isEqualTo(2);
        } finally {
            com.edu360.api.tenant.TenantContext.clear();
        }
    }

    @Test
    void reportUsesTheLikeCommentPermissionMapping(){
        UUID tenant=UUID.randomUUID(),user=UUID.randomUUID(),institution=UUID.randomUUID(),post=UUID.randomUUID();
        Map<String,Object> audienceRow=new java.util.HashMap<>();
        audienceRow.put("audience_kind","INSTITUTION");audienceRow.put("audience_target_id",null);
        when(jdbc.queryForList(anyString(),any(Object[].class))).thenReturn(List.of(audienceRow));
        when(audiences.resolve(any(),eq(institution))).thenReturn(
                List.of(new CommunityAudienceResolver.Audience(institution,"INSTITUTION",null)));
        when(jdbc.update(anyString(),any(Object[].class))).thenReturn(1);
        service().report(new RbacPrincipal(tenant,user),institution,post,"Abusive content");

        verify(permissions).authorize(new RbacPrincipal(tenant,user),"COMMUNITY_LIKE_COMMENT",
                RbacScope.institution(institution),RbacTarget.of(post));
    }
    @Test
    void schoolParentCannotPublishWhenNeitherPostActionIsGranted(){
        UUID tenant=UUID.randomUUID(),user=UUID.randomUUID(),institution=UUID.randomUUID();
        com.edu360.api.tenant.TenantContext.set(tenant,com.edu360.api.tenant.IsolationMode.SHARED,null,
                "LIST",java.util.Set.of(institution),"PARENT_SCHOOL",com.edu360.api.rbac.ScopeType.INSTITUTION);
        when(jdbc.queryForObject(anyString(),eq(Integer.class),any(),any())).thenReturn(1);
        doThrow(new com.edu360.api.exception.UnauthorizedException("not allowed"))
                .when(permissions).authorize(new RbacPrincipal(tenant,user),"COMMUNITY_POST_DIRECT",
                        RbacScope.institution(institution),RbacTarget.NONE);
        try{
            org.assertj.core.api.Assertions.assertThatThrownBy(()->service().createPost(new RbacPrincipal(tenant,user),
                    new CommunityService.PostCommand(institution,"Parent post","INSTITUTION",null,List.of(),List.of(),true,false)))
                    .isInstanceOf(com.edu360.api.exception.UnauthorizedException.class);
            verify(audiences).resolve(new RbacPrincipal(tenant,user),institution);
        }finally{com.edu360.api.tenant.TenantContext.clear();}
    }

    @Test
    void directPostUsesDirectPermissionAndPublishesImmediately(){
        UUID tenant=UUID.randomUUID(),user=UUID.randomUUID(),institution=UUID.randomUUID();
        com.edu360.api.tenant.TenantContext.set(tenant,com.edu360.api.tenant.IsolationMode.SHARED,null,
                "LIST",java.util.Set.of(institution),"COLLEGE_ADMIN",com.edu360.api.rbac.ScopeType.INSTITUTION);
        when(jdbc.queryForObject(anyString(),eq(Integer.class),any(),any())).thenReturn(1);
        when(audiences.canSee(any(),eq(institution),eq("INSTITUTION"),eq(null))).thenReturn(true);
        when(jdbc.update(anyString(),any(Object[].class))).thenReturn(1);
        try{
            var result=service().createPost(new RbacPrincipal(tenant,user),
                    new CommunityService.PostCommand(institution,"Notice","INSTITUTION",null,List.of(),List.of(),true,false));
            assertThat(result.get("status")).isEqualTo("PUBLISHED");
            verify(permissions).authorize(new RbacPrincipal(tenant,user),"COMMUNITY_POST_DIRECT",
                    RbacScope.institution(institution),RbacTarget.NONE);
        }finally{com.edu360.api.tenant.TenantContext.clear();}
    }

    @Test
    void submittedPostCreatesExistingCommunityApprovalRequest(){
        UUID tenant=UUID.randomUUID(),user=UUID.randomUUID(),institution=UUID.randomUUID();
        com.edu360.api.tenant.TenantContext.set(tenant,com.edu360.api.tenant.IsolationMode.SHARED,null,
                "LIST",java.util.Set.of(institution),"CLASS_TEACHER",com.edu360.api.rbac.ScopeType.INSTITUTION);
        when(jdbc.queryForObject(anyString(),eq(Integer.class),any(),any())).thenReturn(1);
        when(jdbc.queryForObject(anyString(),eq(String.class),any(),any())).thenReturn("SCHOOL");
        when(audiences.canSee(any(),eq(institution),eq("INSTITUTION"),eq(null))).thenReturn(true);
        when(jdbc.queryForList(anyString(),any(Object[].class))).thenReturn(List.of(Map.of("step_no",1,"approver_rule","Principal")));
        when(jdbc.update(anyString(),any(Object[].class))).thenReturn(1);
        try{
            var result=service().createPost(new RbacPrincipal(tenant,user),
                    new CommunityService.PostCommand(institution,"Class update","INSTITUTION",null,List.of(),List.of(),false,false));
            assertThat(result.get("status")).isEqualTo("PENDING_APPROVAL");
            verify(permissions).authorize(new RbacPrincipal(tenant,user),"COMMUNITY_POST_SUBMIT",
                    RbacScope.institution(institution),RbacTarget.NONE);
            ArgumentCaptor<String> sql=ArgumentCaptor.forClass(String.class);
            verify(jdbc,atLeast(3)).update(sql.capture(),any(Object[].class));
            assertThat(sql.getAllValues().stream().anyMatch(value->value.contains("insert into app.approval_request")
                    &&value.contains("COMMUNITY_POST"))).isTrue();
        }finally{com.edu360.api.tenant.TenantContext.clear();}
    }

    @Test
    void eventRsvpUsesEventRsvpPermissionAndReliesOnCapacityTrigger(){
        UUID tenant=UUID.randomUUID(),user=UUID.randomUUID(),institution=UUID.randomUUID(),event=UUID.randomUUID();
        Map<String,Object> audienceRow=new java.util.HashMap<>();
        audienceRow.put("audience_kind","INSTITUTION");audienceRow.put("audience_target_id",null);
        com.edu360.api.tenant.TenantContext.set(tenant,com.edu360.api.tenant.IsolationMode.SHARED,null,
                "LIST",java.util.Set.of(institution),"STUDENT_COLLEGE",com.edu360.api.rbac.ScopeType.INSTITUTION);
        when(jdbc.queryForMap(anyString(),any(Object[].class))).thenReturn(audienceRow);
        when(audiences.resolve(any(),eq(institution))).thenReturn(List.of(
                new CommunityAudienceResolver.Audience(institution,"INSTITUTION",null)));
        when(jdbc.query(anyString(),any(org.springframework.jdbc.core.ResultSetExtractor.class),any(Object[].class)))
                .thenReturn(List.of());
        when(jdbc.update(anyString(),any(Object[].class))).thenReturn(1);
        when(jdbc.queryForObject(anyString(),eq(String.class),any(),any(),any())).thenReturn("APPROVED","WAITLISTED");
        try{
            assertThat(service().rsvp(new RbacPrincipal(tenant,user),institution,event)).isEqualTo("WAITLISTED");
            verify(permissions).authorize(new RbacPrincipal(tenant,user),"EVENT_RSVP",
                    RbacScope.institution(institution),RbacTarget.of(event));
            ArgumentCaptor<String> sql=ArgumentCaptor.forClass(String.class);
            verify(jdbc).update(sql.capture(),any(Object[].class));
            assertThat(sql.getValue()).contains("insert into app.event_rsvp")
                    .contains("on conflict(tenant_id,community_event_id,user_id)");
        }finally{com.edu360.api.tenant.TenantContext.clear();}
    }

    @Test
    void reportCommentUsesLikeCommentPermissionAndPersistsCommentReport(){
        UUID tenant=UUID.randomUUID(),user=UUID.randomUUID(),institution=UUID.randomUUID(),post=UUID.randomUUID(),comment=UUID.randomUUID();
        Map<String,Object> audienceRow=new java.util.HashMap<>();
        audienceRow.put("audience_kind","INSTITUTION");audienceRow.put("audience_target_id",null);
        when(jdbc.query(anyString(),any(org.springframework.jdbc.core.ResultSetExtractor.class),any(Object[].class))).thenReturn(post);
        when(jdbc.queryForList(anyString(),any(Object[].class))).thenReturn(List.of(audienceRow));
        when(audiences.resolve(any(),eq(institution))).thenReturn(List.of(
                new CommunityAudienceResolver.Audience(institution,"INSTITUTION",null)));
        when(jdbc.update(anyString(),any(Object[].class))).thenReturn(1);

        service().reportComment(new RbacPrincipal(tenant,user),institution,comment,"Abusive comment");

        verify(permissions).authorize(new RbacPrincipal(tenant,user),"COMMUNITY_LIKE_COMMENT",
                RbacScope.institution(institution),RbacTarget.of(comment));
        org.mockito.ArgumentCaptor<String> sql=org.mockito.ArgumentCaptor.forClass(String.class);
        verify(jdbc).update(sql.capture(),any(Object[].class));
        assertThat(sql.getValue()).contains("insert into app.community_comment_report")
                .contains("community_comment_id").doesNotContain("delete from");
    }

    @Test
    void cancellingWaitlistedRsvpClearsItsQueuePositionBeforeChangingStatus(){
        UUID tenant=UUID.randomUUID(),user=UUID.randomUUID(),institution=UUID.randomUUID(),event=UUID.randomUUID();
        Map<String,Object> audienceRow=new java.util.HashMap<>();
        audienceRow.put("audience_kind","INSTITUTION");audienceRow.put("audience_target_id",null);
        when(jdbc.queryForMap(anyString(),any(Object[].class))).thenReturn(audienceRow);
        when(audiences.resolve(any(),eq(institution))).thenReturn(List.of(
                new CommunityAudienceResolver.Audience(institution,"INSTITUTION",null)));
        when(jdbc.update(anyString(),any(Object[].class))).thenReturn(1);

        service().cancelRsvp(new RbacPrincipal(tenant,user),institution,event);

        verify(permissions).authorize(new RbacPrincipal(tenant,user),"EVENT_RSVP",
                RbacScope.institution(institution),RbacTarget.of(event));
        ArgumentCaptor<String> sql=ArgumentCaptor.forClass(String.class);
        verify(jdbc).update(sql.capture(),any(Object[].class));
        assertThat(sql.getValue()).contains("status='CANCELLED'")
                .contains("waitlist_position=NULL").contains("cancelled_at");
    }

    @Test
    void galleryUploadExplainsPendingVirusCheckAndDoesNotCreateGalleryItem(){
        UUID tenant=UUID.randomUUID(),organiser=UUID.randomUUID();
        UUID user=organiser,institution=UUID.randomUUID(),event=UUID.randomUUID(),file=UUID.randomUUID();
        doReturn(List.of(organiser)).when(jdbc).query(anyString(),any(ResultSetExtractor.class),any(Object[].class));
        when(permissions.can(eq(new RbacPrincipal(tenant,user)),eq("EVENT_PROPOSE"),
                eq(RbacScope.institution(institution)),eq(RbacTarget.NONE)))
                .thenReturn(com.edu360.api.rbac.PermissionDecision.allow());
        when(permissions.can(eq(new RbacPrincipal(tenant,user)),eq("EVENT_APPROVE"),
                eq(RbacScope.institution(institution)),eq(RbacTarget.of(organiser))))
                .thenReturn(com.edu360.api.rbac.PermissionDecision.deny("NOT_ALLOWED", "Not permitted."));
        when(jdbc.queryForMap(anyString(),any(Object[].class))).thenReturn(Map.of(
                "content_type","image/jpeg","scan_status","PENDING","status","ACTIVE"));

        var error=org.junit.jupiter.api.Assertions.assertThrows(
                com.edu360.api.exception.BusinessRuleViolationException.class,
                () -> service().addGalleryItem(new RbacPrincipal(tenant,user),institution,event,file,"",true));

        assertThat(error.getMessage()).contains("Files are waiting for the virus check")
                .contains("contact your institution Admin");
        verify(jdbc,never()).update(contains("insert into app.community_event_gallery_item"),any(Object[].class));
    }

    @Test
    void eventProposalUsesExistingEventApprovalSubjectType(){
        UUID tenant=UUID.randomUUID(),user=UUID.randomUUID(),institution=UUID.randomUUID();
        com.edu360.api.tenant.TenantContext.set(tenant,com.edu360.api.tenant.IsolationMode.SHARED,null,
                "LIST",java.util.Set.of(institution),"COLLEGE_ADMIN",com.edu360.api.rbac.ScopeType.INSTITUTION);
        when(jdbc.queryForObject(anyString(),eq(Integer.class),any(),any())).thenReturn(1);
        when(jdbc.queryForObject(anyString(),eq(String.class),any(),any())).thenReturn("COLLEGE");
        when(audiences.resolve(any(),eq(institution))).thenReturn(List.of(
                new CommunityAudienceResolver.Audience(institution,"INSTITUTION",null)));
        when(jdbc.queryForList(anyString(),any(Object[].class))).thenReturn(List.of(Map.of("step_no",1,"approver_rule","Principal")));
        when(jdbc.update(anyString(),any(Object[].class))).thenReturn(1);
        try{
            service().proposeEvent(new RbacPrincipal(tenant,user),new CommunityService.EventCommand(
                    institution,"Campus seminar","Details",java.time.Instant.now().plusSeconds(86400),
                    java.time.Instant.now().plusSeconds(90000),"Main hall","INSTITUTION",null,100,null,null));
            ArgumentCaptor<String> sql=ArgumentCaptor.forClass(String.class);
            ArgumentCaptor<Object[]> args=ArgumentCaptor.forClass(Object[].class);
            verify(jdbc,atLeast(3)).update(sql.capture(),args.capture());
            int requestIndex=sql.getAllValues().indexOf(sql.getAllValues().stream()
                    .filter(value->value.contains("insert into app.approval_request")).findFirst().orElseThrow());
            assertThat(java.util.Arrays.asList(args.getAllValues().get(requestIndex))).contains("EVENT")
                    .doesNotContain("COMMUNITY_EVENT");
        }finally{com.edu360.api.tenant.TenantContext.clear();}
    }

}
