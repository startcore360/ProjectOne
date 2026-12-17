package com.edu360.api.engagement;

import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.exception.UnauthorizedException;
import com.edu360.api.guardian.GuardianLinkService;
import com.edu360.api.identity.StudentProfile;
import com.edu360.api.identity.StudentProfileRepository;
import com.edu360.api.identity.UserType;
import com.edu360.api.rbac.PermissionEvaluatorService;

class EngagementServiceTest {
    @Test
    void forgedGuardianChildIdIsRejectedBeforeAnyEngagementDataRead() {
        UUID tenant=UUID.randomUUID(),guardian=UUID.randomUUID(),forged=UUID.randomUUID();
        JdbcTemplate jdbc=mock(JdbcTemplate.class);
        GuardianLinkService guardians=mock(GuardianLinkService.class);
        EngagementService service=new EngagementService(jdbc,mock(PermissionEvaluatorService.class),
                mock(StudentProfileRepository.class),guardians);
        TenantPrincipal actor=new TenantPrincipal(tenant,guardian,UserType.GUARDIAN,"Guardian",false);
        when(guardians.requireActiveGuardianChild(tenant,actor,forged))
                .thenThrow(new UnauthorizedException("Linked child not found."));

        assertThrows(UnauthorizedException.class,()->service.guardianChild(tenant,actor,forged));
        verify(guardians).requireActiveGuardianChild(tenant,actor,forged);
        verifyNoInteractions(jdbc);
    }

    @Test
    void schoolStudentLoginSwitchAppliesOnlyToSchoolStudentAccounts() {
        TenantPrincipal student=new TenantPrincipal(UUID.randomUUID(),UUID.randomUUID(),UserType.STUDENT,"Student",false);
        TenantPrincipal guardian=new TenantPrincipal(UUID.randomUUID(),UUID.randomUUID(),UserType.GUARDIAN,"Guardian",false);
        assertFalse(EngagementService.studentLoginAllows(student,"SCHOOL",false));
        assertTrue(EngagementService.studentLoginAllows(student,"SCHOOL",true));
        assertTrue(EngagementService.studentLoginAllows(student,"COLLEGE",false));
        assertTrue(EngagementService.studentLoginAllows(guardian,"SCHOOL",false));
    }

    @Test
    void guardianReadUsesOnlyTheChildResolvedByTheVerifiedLink() {
        UUID tenant=UUID.randomUUID(),guardian=UUID.randomUUID(),requested=UUID.randomUUID();
        UUID verifiedChild=UUID.randomUUID(),institution=UUID.randomUUID(),section=UUID.randomUUID();
        JdbcTemplate jdbc=mock(JdbcTemplate.class);
        GuardianLinkService guardians=mock(GuardianLinkService.class);
        StudentProfileRepository students=mock(StudentProfileRepository.class);
        StudentProfile child=mock(StudentProfile.class);
        EngagementService service=new EngagementService(jdbc,mock(PermissionEvaluatorService.class),students,guardians);
        TenantPrincipal actor=new TenantPrincipal(tenant,guardian,UserType.GUARDIAN,"Guardian",false);
        when(guardians.requireActiveGuardianChild(tenant,actor,requested)).thenReturn(child);
        when(child.getStudentProfileId()).thenReturn(verifiedChild);
        when(jdbc.queryForMap(anyString(),eq(tenant),eq(verifiedChild))).thenReturn(Map.of(
                "institution_id",institution,"section_id",section,"institution_type","SCHOOL",
                "student_login_enabled",false));

        assertNull(service.guardianChild(tenant,actor,requested));
        verify(guardians).requireActiveGuardianChild(tenant,actor,requested);
        verify(jdbc).queryForMap(anyString(),eq(tenant),eq(verifiedChild));
        verify(jdbc,never()).queryForMap(anyString(),eq(tenant),eq(requested));
    }
}
