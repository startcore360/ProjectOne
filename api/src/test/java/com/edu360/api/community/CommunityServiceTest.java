package com.edu360.api.community;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

import java.util.UUID;\nimport java.util.Map;\nimport java.util.List;\n\nimport org.springframework.jdbc.core.ResultSetExtractor;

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
        UUID tenant=UUID.randomUUID(),user=UUID.randomUUID(),institution=UUID.randomUUID(),post=UUID.randomUUID();
        when(jdbc.update(anyString(),any(Object[].class))).thenReturn(1);
        service().pin(new RbacPrincipal(tenant,user),institution,post,true,"Important notice");

        verify(permissions).authorize(new RbacPrincipal(tenant,user),"COMMUNITY_POST_APPROVE",
                RbacScope.institution(institution),RbacTarget.of(post));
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
}
