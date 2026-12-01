package com.edu360.api.community;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.jdbc.core.JdbcTemplate;

import com.edu360.api.exception.UnauthorizedException;
import com.edu360.api.rbac.PermissionDecision;
import com.edu360.api.rbac.PermissionEvaluatorService;
import com.edu360.api.rbac.RbacPrincipal;
import com.edu360.api.rbac.RbacScope;
import com.edu360.api.rbac.RbacTarget;
import com.edu360.api.rbac.ScopeType;
import com.edu360.api.tenant.IsolationMode;
import com.edu360.api.tenant.TenantContext;

@ExtendWith(MockitoExtension.class)
class CommunityAudienceResolverTest {
    private static final UUID TENANT=UUID.randomUUID();
    private static final UUID USER=UUID.randomUUID();
    private static final UUID INSTITUTION=UUID.randomUUID();

    @Mock JdbcTemplate jdbc;
    @Mock PermissionEvaluatorService permissions;

    @AfterEach void clearTenant(){TenantContext.clear();}

    @Test
    void schoolStudentIsDeniedBeforeAnyAudienceLookup(){
        TenantContext.set(TENANT,IsolationMode.SHARED,null,"LIST",Set.of(INSTITUTION),"STUDENT_SCHOOL",ScopeType.INSTITUTION);
        CommunityAudienceResolver resolver=new CommunityAudienceResolver(jdbc,permissions);

        CommunityAudienceResolver resolver=new CommunityAudienceResolver(jdbc,permissions);
        assertThatThrownBy(()->resolver.resolve(new RbacPrincipal(TENANT,USER),INSTITUTION))
                .isInstanceOf(UnauthorizedException.class)
                .hasMessageContaining("School students do not have access");
        verifyNoInteractions(jdbc,permissions);
    }

    @Test
    void collegeStudentGetsInstitutionAudienceOnlyFromTheirVerifiedEnrollment(){
        TenantContext.set(TENANT,IsolationMode.SHARED,null,"LIST",Set.of(INSTITUTION),"STUDENT_COLLEGE",ScopeType.INSTITUTION);
        when(permissions.can(any(),anyString(),any(RbacScope.class),any(RbacTarget.class))).thenReturn(PermissionDecision.allow());
        when(jdbc.queryForObject(anyString(),eq(String.class),any(),any())).thenReturn("COLLEGE");
        when(jdbc.queryForObject(anyString(),eq(Integer.class),any(),any(),any())).thenReturn(0,1,0);
        CommunityAudienceResolver resolver=new CommunityAudienceResolver(jdbc,permissions);

        var result=resolver.resolve(new RbacPrincipal(TENANT,USER),INSTITUTION);

        assertThat(result).contains(new CommunityAudienceResolver.Audience(INSTITUTION,"INSTITUTION",null));
        assertThat(result).doesNotContain(new CommunityAudienceResolver.Audience(INSTITUTION,"STAFF",null));
        assertThat(result).doesNotContain(new CommunityAudienceResolver.Audience(INSTITUTION,"PARENTS",null));
    }


    @Test
    void collegeStudentWithoutCurrentEnrollmentIsDenied(){
        UUID tenant=UUID.randomUUID(),user=UUID.randomUUID(),institution=UUID.randomUUID();
        TenantContext.set(tenant,IsolationMode.SHARED,null,"LIST",Set.of(institution),"STUDENT_COLLEGE",ScopeType.INSTITUTION);
        when(permissions.can(any(),anyString(),any(),any())).thenReturn(PermissionDecision.allow());
        when(jdbc.queryForObject(anyString(),eq(String.class),any(),any())).thenReturn("COLLEGE");
        when(jdbc.queryForObject(anyString(),eq(Integer.class),any(),any(),any())).thenReturn(0,0,0);
        CommunityAudienceResolver resolver=new CommunityAudienceResolver(jdbc,permissions);
        assertThatThrownBy(()->resolver.resolve(new RbacPrincipal(tenant,user),institution))
                .isInstanceOf(UnauthorizedException.class).hasMessageContaining("no current enrolment");
    }


    @Test
    void schoolParentReceivesParentAudienceOnlyAfterVerifiedGuardianLinkLookup(){
        TenantContext.set(TENANT,IsolationMode.SHARED,null,"LIST",Set.of(INSTITUTION),"PARENT_SCHOOL",ScopeType.INSTITUTION);
        when(permissions.can(any(),anyString(),any(RbacScope.class),any(RbacTarget.class))).thenReturn(PermissionDecision.allow());
        when(jdbc.queryForObject(anyString(),eq(String.class),any(),any())).thenReturn("SCHOOL");
        when(jdbc.queryForObject(anyString(),eq(Integer.class),any(),any(),any())).thenReturn(0,0,1);
        CommunityAudienceResolver resolver=new CommunityAudienceResolver(jdbc,permissions);

        var result=resolver.resolve(new RbacPrincipal(TENANT,USER),INSTITUTION);

        assertThat(result).contains(new CommunityAudienceResolver.Audience(INSTITUTION,"PARENTS",null));
        assertThat(result).contains(new CommunityAudienceResolver.Audience(INSTITUTION,"INSTITUTION",null));
        assertThat(result).doesNotContain(new CommunityAudienceResolver.Audience(INSTITUTION,"STAFF",null));
    }


    @Test
    void schoolParentWithoutVerifiedGuardianLinkIsDenied(){
        UUID tenant=UUID.randomUUID(),user=UUID.randomUUID(),institution=UUID.randomUUID();
        TenantContext.set(tenant,IsolationMode.SHARED,null,"LIST",Set.of(institution),"PARENT_SCHOOL",ScopeType.INSTITUTION);
        when(permissions.can(any(),anyString(),any(),any())).thenReturn(PermissionDecision.allow());
        when(jdbc.queryForObject(anyString(),eq(String.class),any(),any())).thenReturn("SCHOOL");
        when(jdbc.queryForObject(anyString(),eq(Integer.class),any(),any(),any())).thenReturn(0,0,0);
        CommunityAudienceResolver resolver=new CommunityAudienceResolver(jdbc,permissions);
        assertThatThrownBy(()->resolver.resolve(new RbacPrincipal(tenant,user),institution))
                .isInstanceOf(UnauthorizedException.class).hasMessageContaining("no active linked child");
    }


    @Test
    void staffAudienceRequiresAnActiveStaffAssignment(){
        TenantContext.set(TENANT,IsolationMode.SHARED,null,"LIST",Set.of(INSTITUTION),"TEACHER",ScopeType.INSTITUTION);
        when(permissions.can(any(),anyString(),any(RbacScope.class),any(RbacTarget.class))).thenReturn(PermissionDecision.allow());
        when(jdbc.queryForObject(anyString(),eq(String.class),any(),any())).thenReturn("SCHOOL");
        when(jdbc.queryForObject(anyString(),eq(Integer.class),any(),any(),any())).thenReturn(1,0,0);
        CommunityAudienceResolver resolver=new CommunityAudienceResolver(jdbc,permissions);

        var result=resolver.resolve(new RbacPrincipal(TENANT,USER),INSTITUTION);

        assertThat(result).contains(new CommunityAudienceResolver.Audience(INSTITUTION,"STAFF",null));
        assertThat(result).doesNotContain(new CommunityAudienceResolver.Audience(INSTITUTION,"PARENTS",null));
    }

    @Test
    void moderatorWithCommentHideActionCanReachModerationQueue(){
        TenantContext.set(TENANT,IsolationMode.SHARED,null,"LIST",Set.of(INSTITUTION),"COMMUNITY_MODERATOR",ScopeType.INSTITUTION);
        when(permissions.can(any(),anyString(),any(RbacScope.class),any(RbacTarget.class))).thenAnswer(invocation ->
                "COMMUNITY_COMMENT_HIDE".equals(invocation.getArgument(1))
                        ? PermissionDecision.allow()
                        : PermissionDecision.deny("NOT_GRANTED","This action is not assigned."));
        when(jdbc.queryForObject(anyString(),eq(String.class),any(),any())).thenReturn("SCHOOL");
        when(jdbc.queryForObject(anyString(),eq(Integer.class),any(),any(),any())).thenReturn(1,0,0);
        CommunityAudienceResolver resolver=new CommunityAudienceResolver(jdbc,permissions);

        var result=resolver.resolve(new RbacPrincipal(TENANT,USER),INSTITUTION);

        assertThat(result).contains(new CommunityAudienceResolver.Audience(INSTITUTION,"INSTITUTION",null));
        verify(permissions).can(any(),eq("COMMUNITY_COMMENT_HIDE"),any(RbacScope.class),any(RbacTarget.class));
    }

    @Test
    void callerCannotAskForAnInstitutionOutsideTheAuthenticatedScope(){
        TenantContext.set(TENANT,IsolationMode.SHARED,null,"LIST",Set.of(INSTITUTION),"COLLEGE_STUDENT",ScopeType.INSTITUTION);
        CommunityAudienceResolver resolver=new CommunityAudienceResolver(jdbc,permissions);
        CommunityAudienceResolver resolver=new CommunityAudienceResolver(jdbc,permissions);
        assertThatThrownBy(()->resolver.resolve(new RbacPrincipal(TENANT,USER),UUID.randomUUID()))
                .isInstanceOf(UnauthorizedException.class)
                .hasMessageContaining("outside your assigned access");
        verifyNoInteractions(jdbc,permissions);
    }
}
