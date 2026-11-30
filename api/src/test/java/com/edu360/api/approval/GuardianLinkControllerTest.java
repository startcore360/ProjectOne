package com.edu360.api.approval;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.UUID;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.verify;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.contains;
import com.edu360.api.guardian.GuardianLinkService;
import com.edu360.api.identity.StudentProfileRepository;
import com.edu360.api.rbac.PermissionEvaluatorService;
import org.springframework.jdbc.core.JdbcTemplate;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;

import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.exception.BusinessRuleViolationException;
import com.edu360.api.exception.UnauthorizedException;
import com.edu360.api.guardian.GuardianLinkController;
import com.edu360.api.guardian.dto.GuardianChangeRequestDto;
import com.edu360.api.guardian.dto.LinkGuardianRequest;
import com.edu360.api.identity.StudentProfile;
import com.edu360.api.identity.UserType;
import com.edu360.api.guardian.dto.GuardianChildResponse;
import com.edu360.api.rbac.ScopeType;
import com.edu360.api.rbac.RbacScope;
import com.edu360.api.tenant.TenantContext;

/** Guardian link controller over the real services and evaluator (R3); the institution comes from the student. */
class GuardianLinkControllerTest {

    private ApprovalTestWorld t;
    private GuardianLinkController controller;
    private GuardianLinkController portalController;
    private JdbcTemplate portalJdbc;
    private PermissionEvaluatorService portalPermissions;
    private StudentProfileRepository portalStudents;
    private UUID inst;
    private UUID admin;
    private StudentProfile student;

    @BeforeEach
    void setUp() {
        t = new ApprovalTestWorld();
        controller = new GuardianLinkController(t.guardian);
        portalJdbc = mock(JdbcTemplate.class);
        portalPermissions = mock(PermissionEvaluatorService.class);
        when(portalPermissions.ownScope(any())).thenReturn(RbacScope.institution(inst));
        portalStudents = mock(StudentProfileRepository.class);
        portalController = new GuardianLinkController(t.guardian, portalJdbc, portalPermissions, portalStudents);
        inst = t.institution("COLLEGE", "ACTIVE");
        admin = t.staff("College Admin", "COLLEGE_ADMIN", ScopeType.INSTITUTION, inst);
        student = t.student(inst);
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    private LinkGuardianRequest guardian(String mobile) {
        t.guardianAccount(mobile);
        return new LinkGuardianRequest("Guardian", mobile, null, "FATHER", false);
    }

    @Test
    @DisplayName("SCOPE: guardian child switcher returns only the authenticated guardian's active children")
    void scope_guardianSeesOwnActiveChildren() {
        StudentProfile child = t.student(inst);
        child.setStudentCode("STU-001");
        child.setFullName("Aarav Rao");
        t.activeChildren.add(child);
        TenantPrincipal guardian = new TenantPrincipal(t.tenantId, UUID.randomUUID(), UserType.GUARDIAN, "Parent", false);
        var response = controller.listActiveChildren(t.tenantId, t.auth(guardian));
        assertThat(response.getBody()).containsExactly(new GuardianChildResponse(
                child.getStudentProfileId(), inst, "COLLEGE", "STU-001", "Aarav Rao", "ACTIVE", false));
    }

    @Test
    @DisplayName("DENY: non-guardian account cannot enumerate linked children")
    void deny_nonGuardianCannotListChildren() {
        assertThatThrownBy(() -> controller.listActiveChildren(t.tenantId, t.auth(t.as(admin))))
                .isInstanceOf(UnauthorizedException.class);
    }

    @Test
    @DisplayName("ALLOW: the admin links a guardian to a student of their institution; state and audit saved")
    void allow_adminLinksGuardian() {
        Authentication auth = t.auth(t.as(admin));
        var res = controller.linkGuardian(t.tenantId, student.getStudentProfileId(), guardian("+919876543210"), auth);

        assertThat(res.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(t.links.size()).isEqualTo(1);
        assertThat(t.audited("Linked guardian")).isTrue();
    }

    @Test
    @DisplayName("GUARD: a guardian profile cannot be created without its provisioned guardian account")
    void guard_missingGuardianAccount() {
        Authentication auth = t.auth(t.as(admin));
        assertThatThrownBy(() -> controller.linkGuardian(t.tenantId, student.getStudentProfileId(),
                new LinkGuardianRequest("Guardian", "+919876543210", null, "FATHER", false), auth))
                .isInstanceOf(BusinessRuleViolationException.class);
        assertThat(t.links).isEmpty();
    }

    @Test
    @DisplayName("GUARD: blocked links do not consume the three-guardian limit")
    void guard_blockedLinksDoNotConsumeGuardianLimit() {
        Authentication auth = t.auth(t.as(admin));
        for (int i = 0; i < 3; i++) t.link(student.getStudentProfileId()).setStatus("BLOCKED");
        var response = controller.linkGuardian(t.tenantId, student.getStudentProfileId(), guardian("+919876543210"), auth);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(t.links).hasSize(4);
    }

    @Test
    @DisplayName("GUARD: more than three guardians is prohibited")
    void guard_maxThree() {
        Authentication auth = t.auth(t.as(admin));
        for (int i = 0; i < 3; i++) {
            controller.linkGuardian(t.tenantId, student.getStudentProfileId(), guardian("+91987654321" + i), auth);
        }
        assertThatThrownBy(() -> controller.linkGuardian(t.tenantId, student.getStudentProfileId(), guardian("+919876543299"), auth))
                .isInstanceOf(BusinessRuleViolationException.class);
        assertThat(t.links.size()).isEqualTo(3);
    }

    @Test
    @DisplayName("GUARD: a change request without a reason is prohibited")
    void guard_reasonRequired() {
        Authentication auth = t.auth(t.as(admin));
        var link = controller.linkGuardian(t.tenantId, student.getStudentProfileId(), guardian("+919876543210"), auth).getBody();
        assertThatThrownBy(() -> controller.requestChange(t.tenantId, link.studentGuardianLinkId(), new GuardianChangeRequestDto(" "), auth))
                .isInstanceOf(BusinessRuleViolationException.class);
    }

    @Test
    @DisplayName("DENY: a user without the action is refused")
    void deny_withoutPermission() {
        UUID studentUser = t.staff("Student", "STUDENT_COLLEGE", ScopeType.INSTITUTION, inst);
        Authentication auth = t.auth(t.as(studentUser));
        assertThatThrownBy(() -> controller.linkGuardian(t.tenantId, student.getStudentProfileId(), guardian("+919876543210"), auth))
                .isInstanceOf(UnauthorizedException.class);
        assertThat(t.links.size()).isZero();
    }

    @Test
    @DisplayName("C17: student portal resolves the profile from the authenticated user and reads only its active enrollment")
    void c17_studentFeedUsesAuthenticatedStudentProfile() {
        UUID studentUser=UUID.randomUUID();
        StudentProfile own=new StudentProfile(UUID.randomUUID(),t.tenantId,inst,studentUser,"STU-OWN","ACTIVE");
        when(portalStudents.findByTenantIdAndUserAccountId(t.tenantId,studentUser)).thenReturn(Optional.of(own));
        when(portalJdbc.queryForMap(anyString(),any(Object[].class))).thenReturn(Map.of(
                "enrollment_id",UUID.randomUUID(),"section_id",UUID.randomUUID(),"institution_id",inst,
                "institution_type","SCHOOL","student_login_enabled",true));
        when(portalJdbc.queryForList(anyString(),any(Object[].class))).thenReturn(List.of(Map.of("title","Own class slot")));
        TenantPrincipal signedIn=new TenantPrincipal(t.tenantId,studentUser,UserType.STUDENT,"Student",false);

        var response=portalController.studentFeed(t.tenantId,"timetable",t.auth(signedIn));

        assertThat(response.getBody()).containsExactly(Map.of("title","Own class slot"));
        verify(portalStudents).findByTenantIdAndUserAccountId(t.tenantId,studentUser);
    }

    @Test
    @DisplayName("C17: student results query requires both result and publication records to be PUBLISHED")
    void c17_studentResultsRequirePublication() {
        UUID studentUser=UUID.randomUUID();
        StudentProfile own=new StudentProfile(UUID.randomUUID(),t.tenantId,inst,studentUser,"STU-OWN","ACTIVE");
        when(portalStudents.findByTenantIdAndUserAccountId(t.tenantId,studentUser)).thenReturn(Optional.of(own));
        when(portalJdbc.queryForMap(anyString(),any(Object[].class))).thenReturn(Map.of(
                "enrollment_id",UUID.randomUUID(),"section_id",UUID.randomUUID(),"institution_id",inst,
                "institution_type","COLLEGE","student_login_enabled",false));
        when(portalJdbc.queryForList(anyString(),any(Object[].class))).thenReturn(List.of());
        TenantPrincipal signedIn=new TenantPrincipal(t.tenantId,studentUser,UserType.STUDENT,"Student",false);

        portalController.studentFeed(t.tenantId,"results",t.auth(signedIn));

        verify(portalJdbc).queryForList(contains("r.status='PUBLISHED' AND rp.status='PUBLISHED'"),any(Object[].class));
        verify(portalStudents).findByTenantIdAndUserAccountId(t.tenantId,studentUser);
    }

    @Test
    @DisplayName("C17: portal routes reject a tenant mismatch before resolving student data")
    void c17_portalTenantMismatchIsDenied() {
        TenantPrincipal signedIn=new TenantPrincipal(t.tenantId,UUID.randomUUID(),UserType.STUDENT,"Student",false);
        assertThatThrownBy(() -> portalController.studentFeed(UUID.randomUUID(),"timetable",t.auth(signedIn)))
                .isInstanceOf(UnauthorizedException.class)
                .hasMessageContaining("Tenant mismatch");
        verify(portalStudents,org.mockito.Mockito.never()).findByTenantIdAndUserAccountId(any(),any());
    }

    @Test
    @DisplayName("C17: school student portal is denied when the existing class login switch is off")
    void c17_schoolStudentLoginSwitchOffIsDenied() {
        UUID studentUser=UUID.randomUUID();
        StudentProfile own=new StudentProfile(UUID.randomUUID(),t.tenantId,inst,studentUser,"STU-OWN","ACTIVE");
        when(portalStudents.findByTenantIdAndUserAccountId(t.tenantId,studentUser)).thenReturn(Optional.of(own));
        when(portalJdbc.queryForMap(anyString(),any(Object[].class))).thenReturn(Map.of(
                "enrollment_id",UUID.randomUUID(),"section_id",UUID.randomUUID(),"institution_id",inst,
                "institution_type","SCHOOL","student_login_enabled",false));
        TenantPrincipal signedIn=new TenantPrincipal(t.tenantId,studentUser,UserType.STUDENT,"Student",false);

        assertThatThrownBy(() -> portalController.studentFeed(t.tenantId,"timetable",t.auth(signedIn)))
                .isInstanceOf(UnauthorizedException.class)
                .hasMessageContaining("turned off for this Class");
    }

    @Test
    @DisplayName("C17: teacher timetable derives identity from the authenticated staff account, not a browser filter")
    void c17_teacherTimetableUsesAuthenticatedStaffAccountAndInstitution() {
        UUID teacherUser=UUID.randomUUID();
        when(portalJdbc.queryForList(anyString(),eq(UUID.class),any(Object[].class))).thenReturn(List.of(inst));
        when(portalJdbc.queryForList(anyString(),any(Object[].class))).thenReturn(List.of(Map.of("slot_key",UUID.randomUUID())));
        TenantPrincipal signedIn=new TenantPrincipal(t.tenantId,teacherUser,UserType.STAFF,"Teacher",false);

        var response=portalController.teacherFeed(t.tenantId,"timetable",t.auth(signedIn));

        assertThat(response.getBody()).hasSize(1);
        verify(portalJdbc).queryForList(contains("sp.user_account_id=?"),eq(UUID.class),any(Object[].class));
        verify(portalJdbc).queryForList(contains("coalesce(ssp.user_account_id,osp.user_account_id)=?"),any(Object[].class));
        verify(portalJdbc).queryForList(contains("ts.institution_id=ANY(?)"),any(Object[].class));
        verify(portalPermissions).authorize(any(),eq("TIMETABLE_VIEW"),any(),any());
    }

    @Test
    @DisplayName("C17: forged guardian child reference is refused before any child read")
    void c17_guardianForgedChildReferenceIsRefused() {
        UUID guardianUser=UUID.randomUUID(), forgedStudent=UUID.randomUUID();
        TenantPrincipal signedIn=new TenantPrincipal(t.tenantId,guardianUser,UserType.GUARDIAN,"Parent",false);
        GuardianLinkService guardedService=mock(GuardianLinkService.class);
        GuardianLinkController guarded=new GuardianLinkController(guardedService,portalJdbc,portalPermissions,portalStudents);
        when(guardedService.requireActiveGuardianChild(t.tenantId,signedIn,forgedStudent))
                .thenThrow(new com.edu360.api.exception.ResourceNotFoundException("Linked child not found."));

        assertThatThrownBy(() -> guarded.guardianFeed(t.tenantId,forgedStudent,"attendance",t.auth(signedIn)))
                .isInstanceOf(com.edu360.api.exception.ResourceNotFoundException.class)
                .hasMessage("Linked child not found.");
        verify(guardedService).requireActiveGuardianChild(t.tenantId,signedIn,forgedStudent);
        verify(portalJdbc, org.mockito.Mockito.never()).queryForList(anyString(),any(Object[].class));
    }

    @Test
    @DisplayName("SCOPE: a tenant mismatch is rejected")
    void scope_tenantMismatch() {
        Authentication auth = t.auth(t.as(admin));
        assertThatThrownBy(() -> controller.linkGuardian(UUID.randomUUID(), student.getStudentProfileId(), guardian("+919876543210"), auth))
                .isInstanceOf(UnauthorizedException.class);
    }
}
