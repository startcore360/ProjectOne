package com.edu360.api.guardian;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import com.edu360.api.approval.ApprovalInboxService;
import com.edu360.api.approval.ApprovalRequestRepository;
import com.edu360.api.approval.ApprovalStepRepository;
import com.edu360.api.audit.AuditLogService;
import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.exception.UnauthorizedException;
import com.edu360.api.guardian.dto.LinkGuardianRequest;
import com.edu360.api.identity.StudentProfile;
import com.edu360.api.identity.StudentProfileRepository;
import com.edu360.api.identity.UserAccountRepository;
import com.edu360.api.identity.UserAccountService;
import com.edu360.api.identity.UserType;
import com.edu360.api.institution.InstitutionRepository;
import com.edu360.api.rbac.PermissionDecision;
import com.edu360.api.rbac.PermissionEvaluatorService;
import com.edu360.api.rbac.RbacScope;
import com.edu360.api.rbac.ScopeType;
import com.edu360.api.student.TeacherSectionAccess;
import com.edu360.api.tenant.IsolationMode;
import com.edu360.api.tenant.TenantContext;

/** TPA-29: who may see a student's guardians. Adding one still needs GUARDIAN_LINK. */
class GuardianViewAccessTest {
    private final UUID tenant = UUID.randomUUID(), user = UUID.randomUUID(), student = UUID.randomUUID();
    private final UUID institution = UUID.randomUUID();
    private final RbacScope scope = RbacScope.institution(institution);
    private final PermissionEvaluatorService permissions = mock(PermissionEvaluatorService.class);
    private final TeacherSectionAccess teachers = mock(TeacherSectionAccess.class);
    private final GuardianViewAccess access = new GuardianViewAccess(permissions, teachers);

    @AfterEach
    void clear() { TenantContext.clear(); }

    private void roleIs(String role) {
        TenantContext.set(tenant, IsolationMode.SHARED, null, "ALL", Set.of(institution), role, ScopeType.INSTITUTION);
    }

    private void linkingIsRefused() {
        doThrow(new UnauthorizedException("no")).when(permissions)
                .authorize(any(), eq("GUARDIAN_LINK"), any(), any());
    }

    private void approveDecision(PermissionDecision decision) {
        when(permissions.can(any(), eq("GUARDIAN_CHANGE_APPROVE"), eq(scope), any())).thenReturn(decision);
    }

    @ParameterizedTest
    @ValueSource(strings = {"SCHOOL_PRINCIPAL", "PRINCIPAL_COLLEGE"})
    void thePrincipalOfTheInstitutionMayView(String role) {
        roleIs(role);
        approveDecision(PermissionDecision.allow());
        linkingIsRefused();

        assertThatCode(() -> access.authorize(tenant, user, scope, student)).doesNotThrowAnyException();
    }

    @Test
    void aPrincipalWithoutTheApproveActionHereNeedsGuardianLink() {
        roleIs("SCHOOL_PRINCIPAL");
        approveDecision(PermissionDecision.deny("X", "other institution"));
        linkingIsRefused();

        assertThatThrownBy(() -> access.authorize(tenant, user, scope, student))
                .isInstanceOf(UnauthorizedException.class);
    }

    @Test
    void theClassTeacherOfTheStudentMayView() {
        roleIs("CLASS_TEACHER");
        when(teachers.studentLevel(tenant, user, student)).thenReturn(TeacherSectionAccess.Level.FULL);
        linkingIsRefused();

        assertThatCode(() -> access.authorize(tenant, user, scope, student)).doesNotThrowAnyException();
    }

    @ParameterizedTest
    @CsvSource({"CLASS_TEACHER,BASIC", "CLASS_TEACHER,NONE", "SUBJECT_TEACHER,FULL", "OFFICE_STAFF,FULL"})
    void everyoneElseNeedsGuardianLink(String role, TeacherSectionAccess.Level level) {
        roleIs(role);
        approveDecision(PermissionDecision.allow()); // the approve action alone opens nothing for other roles
        when(teachers.studentLevel(tenant, user, student)).thenReturn(level);
        linkingIsRefused();

        assertThatThrownBy(() -> access.authorize(tenant, user, scope, student))
                .isInstanceOf(UnauthorizedException.class);
    }

    @Test
    void aGuardianLinkHolderMayView() {
        roleIs("SCHOOL_ADMIN");

        access.authorize(tenant, user, scope, student);

        verify(permissions).authorize(any(), eq("GUARDIAN_LINK"), eq(scope), any());
    }

    private final StudentProfileRepository students = mock(StudentProfileRepository.class);

    private GuardianLinkService linkService() {
        when(students.findById(student)).thenReturn(Optional.of(
                new StudentProfile(student, tenant, institution, null, "STU-1", "ACTIVE")));
        when(permissions.activeAssignment(any())).thenReturn(Optional.empty());
        when(permissions.targetScope(any(), eq(institution), any())).thenReturn(scope);
        return new GuardianLinkService(mock(StudentGuardianLinkRepository.class), mock(GuardianProfileRepository.class),
                permissions, mock(AuditLogService.class), mock(ApprovalRequestRepository.class),
                mock(ApprovalStepRepository.class), students, mock(InstitutionRepository.class),
                mock(ApprovalInboxService.class), mock(UserAccountRepository.class), mock(UserAccountService.class));
    }

    private final TenantPrincipal caller = new TenantPrincipal(tenant, user, UserType.STAFF, "Someone", false);

    @Test
    void theListAsksTheViewRuleNotGuardianLink() {
        GuardianViewAccess view = mock(GuardianViewAccess.class);
        GuardianLinkService service = linkService();
        service.setViewAccess(view);

        service.listGuardianLinks(tenant, student, caller);

        verify(view).authorize(tenant, user, scope, student);
        verify(permissions, never()).authorize(any(), anyString(), any(), any());
    }

    @Test
    void addingAGuardianStillNeedsGuardianLink() {
        GuardianViewAccess view = mock(GuardianViewAccess.class);
        GuardianLinkService service = linkService();
        service.setViewAccess(view);
        linkingIsRefused();

        assertThatThrownBy(() -> service.linkGuardian(tenant, student, caller,
                new LinkGuardianRequest("Ravi", "+919876500002", null, "FATHER", true)))
                .isInstanceOf(UnauthorizedException.class);
        verify(view, never()).authorize(any(), any(), any(), any());
    }
}
