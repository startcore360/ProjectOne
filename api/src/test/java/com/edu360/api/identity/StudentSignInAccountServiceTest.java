package com.edu360.api.identity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.exception.BusinessRuleViolationException;
import com.edu360.api.exception.DuplicateResourceException;
import com.edu360.api.rbac.PermissionEvaluatorService;
import com.edu360.api.rbac.RbacPrincipal;
import com.edu360.api.rbac.dto.CreateUserResponse;

class StudentSignInAccountServiceTest {

    private final UUID tenant = UUID.randomUUID();
    private final UUID actor = UUID.randomUUID();
    private final UUID institution = UUID.randomUUID();
    private final UUID studentId = UUID.randomUUID();

    private TenantPrincipal principal() {
        return new TenantPrincipal(tenant, actor, UserType.STAFF, "Admin", false);
    }

    private StudentProfile profile(UUID userAccountId, String status) {
        StudentProfile p = new StudentProfile(studentId, tenant, institution, userAccountId, "STU001", status);
        p.setFullName("Aarav Test");
        return p;
    }

    @Test
    void refusesWhenStudentAlreadyHasAnAccount() {
        StudentProfileRepository students = mock(StudentProfileRepository.class);
        UserAccountService accounts = mock(UserAccountService.class);
        NamedParameterJdbcTemplate jdbc = mock(NamedParameterJdbcTemplate.class);
        StudentSignInAccountService service = new StudentSignInAccountService(students, accounts,
                mock(PermissionEvaluatorService.class), jdbc);
        when(students.findByTenantIdAndStudentProfileId(tenant, studentId))
                .thenReturn(Optional.of(profile(UUID.randomUUID(), "ACTIVE")));

        assertThatThrownBy(() -> service.createForStudent(principal(), studentId))
                .isInstanceOf(DuplicateResourceException.class);
        verify(accounts, never()).createStudentAccount(any(), anyString(), anyString(), any());
    }

    @Test
    void refusesSchoolStudentWhenClassLoginIsOff() {
        StudentProfileRepository students = mock(StudentProfileRepository.class);
        UserAccountService accounts = mock(UserAccountService.class);
        NamedParameterJdbcTemplate jdbc = mock(NamedParameterJdbcTemplate.class);
        StudentSignInAccountService service = new StudentSignInAccountService(students, accounts,
                mock(PermissionEvaluatorService.class), jdbc);
        when(students.findByTenantIdAndStudentProfileId(tenant, studentId))
                .thenReturn(Optional.of(profile(null, "ACTIVE")));
        when(jdbc.queryForMap(anyString(), anyMap())).thenReturn(Map.of(
                "institution_type", "SCHOOL",
                "class_id", UUID.randomUUID(),
                "student_login_enabled", false));

        assertThatThrownBy(() -> service.createForStudent(principal(), studentId))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("turned off");
        verify(accounts, never()).createStudentAccount(any(), anyString(), anyString(), any());
    }

    @Test
    void createsLoginForCollegeStudentAndLinksItOntoTheProfile() {
        StudentProfileRepository students = mock(StudentProfileRepository.class);
        UserAccountService accounts = mock(UserAccountService.class);
        NamedParameterJdbcTemplate jdbc = mock(NamedParameterJdbcTemplate.class);
        StudentSignInAccountService service = new StudentSignInAccountService(students, accounts,
                mock(PermissionEvaluatorService.class), jdbc);
        StudentProfile profile = profile(null, "ACTIVE");
        UUID newAccountId = UUID.randomUUID();
        when(students.findByTenantIdAndStudentProfileId(tenant, studentId)).thenReturn(Optional.of(profile));
        when(jdbc.queryForMap(anyString(), anyMap())).thenReturn(Map.of("institution_type", "COLLEGE"));
        when(accounts.createStudentAccount(any(RbacPrincipal.class), eq("Aarav Test"), eq("STU001"), eq(institution)))
                .thenReturn(new CreateUserResponse(newAccountId, tenant, UserType.STUDENT, "Aarav Test",
                        null, null, UserAccountStatus.PENDING_ACTIVATION, "Temp-Pass-1", "STUDENT",
                        Instant.now(), null));

        StudentSignInAccountService.NewStudentLogin login = service.createForStudent(principal(), studentId);

        assertThat(login.signInName()).isEqualTo("STU001");
        assertThat(login.temporaryPassword()).isEqualTo("Temp-Pass-1");
        assertThat(profile.getUserAccountId()).isEqualTo(newAccountId);
        verify(students).save(profile);
    }
}
