package com.edu360.api.academic.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.UUID;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Arrays;

import org.mockito.ArgumentCaptor;
import org.springframework.jdbc.core.JdbcTemplate;

import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.identity.UserType;
import com.edu360.api.rbac.PermissionEvaluatorService;
import com.edu360.api.rbac.ScopeType;
import com.edu360.api.rbac.UserRoleAssignment;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.verify;

import org.junit.jupiter.api.Test;

class TimetableServiceTeacherFilterTest {

    @Test
    void ignoresBrowserTeacherFilterForEveryTeachingRole() {
        UUID forgedTeacherId = UUID.randomUUID();
        for (String role : new String[] {
                "CLASS_TEACHER", "SUBJECT_TEACHER", "PROFESSOR",
                "ASSOCIATE_PROFESSOR", "ASSISTANT_PROFESSOR" }) {
            assertNull(TimetableService.teacherFilterForRole(role, forgedTeacherId), role);
        }
    }

    @Test
    void retainsTeacherFilterForNonTeachingAdministrativeViews() {
        UUID requestedTeacherId = UUID.randomUUID();
        assertEquals(requestedTeacherId,
                TimetableService.teacherFilterForRole("SCHOOL_ADMIN", requestedTeacherId));
    }
    @Test
    void filteredGeneralReadUsesSignedInStaffIdentityWhenBrowserSuppliesAnotherTeacherId() {
        UUID tenantId = UUID.randomUUID();
        UUID institutionId = UUID.randomUUID();
        UUID signedInUserId = UUID.randomUUID();
        UUID forgedTeacherId = UUID.randomUUID();
        UUID roleDefinitionId = UUID.randomUUID();
        UUID ownStaffProfileId = UUID.randomUUID();

        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        PermissionEvaluatorService permissions = mock(PermissionEvaluatorService.class);
        UserRoleAssignment assignment = UserRoleAssignment.builder()
                .roleDefinitionId(roleDefinitionId)
                .scopeType(ScopeType.INSTITUTION)
                .institutionId(institutionId)
                .build();
        when(permissions.activeAssignment(any())).thenReturn(Optional.of(assignment));
        when(jdbc.queryForObject(anyString(), eq(String.class), any(Object[].class)))
                .thenReturn("PROFESSOR");
        when(jdbc.queryForList(anyString(), any(Object[].class)))
                .thenReturn(List.of(Map.of("teacher_id", ownStaffProfileId, "period_no", 1)));

        TimetableService service = new TimetableService(jdbc, permissions);
        TenantPrincipal signedIn = new TenantPrincipal(
                tenantId, signedInUserId, UserType.STAFF, "Teacher", false);

        var rows = service.listFiltered(tenantId, signedIn, institutionId,
                null, null, null, forgedTeacherId, null, null, null);

        assertEquals(1, rows.size(), "the browser's forged teacherId must not filter out the signed-in teacher's rows");
        ArgumentCaptor<String> sql = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<Object[]> parameters = ArgumentCaptor.forClass(Object[].class);
        verify(jdbc).queryForList(sql.capture(), parameters.capture());
        org.junit.jupiter.api.Assertions.assertTrue(sql.getValue().contains("sp.user_account_id=?"),
                "the general read must scope teaching rows to the authenticated staff user");
        org.junit.jupiter.api.Assertions.assertTrue(Arrays.asList(parameters.getValue()).contains(signedInUserId),
                "the SQL predicate must receive the signed-in user ID, not the browser's teacherId");
    }

}
