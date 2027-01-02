package com.edu360.api.engagement;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.lang.reflect.RecordComponent;
import java.util.Arrays;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;

import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.exception.UnauthorizedException;
import com.edu360.api.identity.UserType;

class EngagementControllerTest {
    @Test
    void forgedGuardianChildReferenceIsPassedOnlyToTheVerifiedGuardianService() {
        UUID tenant=UUID.randomUUID(),guardian=UUID.randomUUID(),forgedChild=UUID.randomUUID();
        EngagementService service=mock(EngagementService.class);
        EngagementController controller=new EngagementController(service);
        var auth=new UsernamePasswordAuthenticationToken(
                new TenantPrincipal(tenant,guardian,UserType.GUARDIAN,"Guardian",false),null);
        when(service.guardianChild(tenant,(TenantPrincipal)auth.getPrincipal(),forgedChild))
                .thenThrow(new UnauthorizedException("Linked child not found."));

        assertThrows(UnauthorizedException.class,()->controller.guardianChild(tenant,forgedChild,auth));
        verify(service).guardianChild(tenant,(TenantPrincipal)auth.getPrincipal(),forgedChild);
    }

    @Test
    void crossTenantPrincipalIsRejectedBeforeServiceAccess() {
        UUID tenant=UUID.randomUUID(),other=UUID.randomUUID();
        EngagementService service=mock(EngagementService.class);
        EngagementController controller=new EngagementController(service);
        var auth=new UsernamePasswordAuthenticationToken(
                new TenantPrincipal(other,UUID.randomUUID(),UserType.STUDENT,"Student",false),null);

        assertThrows(com.edu360.api.exception.ResourceNotFoundException.class,()->controller.student(tenant,auth));
        org.mockito.Mockito.verifyNoInteractions(service);
    }

    @Test
    void engagementResponsesContainNoPersonalNamesPhotosOrRankings() {
        assertNoPersonalFields(EngagementService.StudentView.class);
        assertNoPersonalFields(EngagementService.TeacherView.class);
        assertNoPersonalFields(EngagementService.LeadershipSummary.class);
        assertNoPersonalFields(EngagementService.ClassSummary.class);
        assertNoPersonalFields(EngagementService.Badge.class);
    }

    private static void assertNoPersonalFields(Class<?> recordType) {
        var names=Arrays.stream(recordType.getRecordComponents()).map(RecordComponent::getName)
                .map(String::toLowerCase).toList();
        assertFalse(names.stream().anyMatch(n->n.contains("studentid") || n.contains("userid")
                || n.contains("personname") || n.contains("name") || n.contains("photo")
                || n.contains("rank") || n.contains("leaderboard")));
    }
}
