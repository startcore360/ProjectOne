package com.edu360.api.portal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;

import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.exception.ResourceNotFoundException;
import com.edu360.api.exception.UnauthorizedException;
import com.edu360.api.guardian.GuardianChildReadGuard;
import com.edu360.api.identity.StudentProfile;
import com.edu360.api.identity.StudentProfileRepository;
import com.edu360.api.identity.UserType;
import com.edu360.api.rbac.PermissionEvaluatorService;
import com.edu360.api.rbac.PermissionDecision;
import com.edu360.api.rbac.RbacScope;

class RolePortalReadControllerTest {
    private final UUID tenant = UUID.randomUUID();
    private final UUID user = UUID.randomUUID();
    private final UUID institution = UUID.randomUUID();
    private final UUID child = UUID.randomUUID();
    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    private final PermissionEvaluatorService permissions = mock(PermissionEvaluatorService.class);
    private final StudentProfileRepository students = mock(StudentProfileRepository.class);
    private final GuardianChildReadGuard guardianGuard = mock(GuardianChildReadGuard.class);
    private final RolePortalReadController controller = new RolePortalReadController(jdbc,permissions,students,guardianGuard);
    private TenantPrincipal student;
    private Authentication authentication;
    private StudentProfile profile;

    @BeforeEach
    void setUp() {
        student = new TenantPrincipal(tenant,user,UserType.STUDENT,"Student",false);
        authentication = new UsernamePasswordAuthenticationToken(student,null);
        profile = mock(StudentProfile.class);
        when(profile.getStudentProfileId()).thenReturn(child);
        when(profile.getInstitutionId()).thenReturn(institution);
        when(profile.getStatus()).thenReturn("ACTIVE");
        when(permissions.ownScope(any())).thenReturn(RbacScope.institution(institution));
        when(students.findByTenantIdAndUserAccountId(tenant,user)).thenReturn(java.util.Optional.of(profile));
        when(jdbc.queryForObject(contains("student_login_enabled"),eq(Boolean.class),eq(tenant),eq(institution),eq(child))).thenReturn(true);
    }

    @Test
    void studentResultsAreDerivedFromAuthenticatedProfileAndRequirePublication() {
        when(jdbc.queryForList(contains("r.status='PUBLISHED'"),eq(tenant),eq(institution),eq(child))).thenReturn(List.of());
        controller.studentResults(tenant,authentication);
        verify(permissions).ownScope(any());
        verify(permissions).authorize(any(),eq("RESULT_VIEW_OWN"),any(),any());
        verify(jdbc).queryForList(contains("JOIN app.result_publication"),eq(tenant),eq(institution),eq(child));
        verify(jdbc).queryForList(contains("r.status='PUBLISHED'"),eq(tenant),eq(institution),eq(child));
    }

    @Test
    void studentTimetableAndHomeworkUseOnlyTheAuthenticatedStudentsEnrollment() {
        when(jdbc.queryForList(contains("app.timetable_slot"),eq(tenant),eq(institution),eq(child))).thenReturn(List.of());
        when(jdbc.queryForList(contains("app.assignment a"),eq(tenant),eq(institution),eq(child))).thenReturn(List.of());
        controller.studentTimetable(tenant,authentication);
        controller.studentHomework(tenant,authentication);
        verify(jdbc).queryForList(contains("app.timetable_slot"),eq(tenant),eq(institution),eq(child));
        verify(jdbc).queryForList(contains("app.assignment a"),eq(tenant),eq(institution),eq(child));
        verify(permissions).authorize(any(),eq("TIMETABLE_VIEW"),any(),any());
        verify(permissions).authorize(any(),eq("ASSIGNMENT_VIEW_OWN"),any(),any());
    }

    @Test
    void schoolStudentWithLoginSwitchOffIsDeniedBeforeFeedQuery() {
        when(jdbc.queryForObject(contains("student_login_enabled"),eq(Boolean.class),eq(tenant),eq(institution),eq(child))).thenReturn(false);
        assertThrows(com.edu360.api.exception.UnauthorizedException.class,
                () -> controller.studentResults(tenant,authentication));
        verify(jdbc,never()).queryForList(contains("JOIN app.result_publication"),eq(tenant),eq(institution),eq(child));
    }

    @Test
    void teacherTimetableUsesAuthenticatedStaffIdentityAndOnlyAuthorizedInstitutions() {
        UUID otherInstitution = UUID.randomUUID();
        TenantPrincipal teacher = new TenantPrincipal(tenant,user,UserType.STAFF,"Teacher",false);
        Authentication teacherAuth = new UsernamePasswordAuthenticationToken(teacher,null);
        when(jdbc.queryForList(contains("SELECT DISTINCT sa.institution_id"),eq(UUID.class),eq(tenant),eq(user)))
                .thenReturn(List.of(institution,otherInstitution));
        when(permissions.can(any(),eq("TIMETABLE_VIEW"),any(),any()))
                .thenReturn(PermissionDecision.deny("SCOPE_MISMATCH","Not permitted."))
                .thenReturn(PermissionDecision.allow());
        when(jdbc.queryForList(contains("WITH own_staff"),eq(tenant),eq(user),eq(tenant),eq(tenant)))
                .thenReturn(List.of(
                        Map.of("institution_id",institution,"subject_name","Not allowed"),
                        Map.of("institution_id",otherInstitution,"subject_name","My class")));
        var response = controller.teacherTimetable(tenant,teacherAuth);
        assertEquals(1,response.getBody().size());
        assertEquals("My class",response.getBody().get(0).get("subject_name"));
        verify(permissions).authorize(any(),eq("TIMETABLE_VIEW"),any(),any());
        verify(jdbc).queryForList(contains("sp.user_account_id=?"),eq(tenant),eq(user),eq(tenant),eq(tenant));
        verify(jdbc).queryForList(contains("substitute_staff_assignment_id=os.staff_assignment_id"),eq(tenant),eq(user),eq(tenant),eq(tenant));
    }

    @Test
    void guardianFeeAndReceiptFeedsRecheckChildLinkAndUseOwnFeeAction() {
        TenantPrincipal guardian = new TenantPrincipal(tenant,user,UserType.GUARDIAN,"Guardian",false);
        Authentication guardianAuth = new UsernamePasswordAuthenticationToken(guardian,null);
        when(guardianGuard.requireActiveGuardianChild(tenant,guardian,child)).thenReturn(profile);
        when(jdbc.queryForObject(contains("SELECT EXISTS"),eq(Boolean.class),eq(tenant),eq(child),eq(user))).thenReturn(true);
        when(jdbc.queryForList(contains("i.status='UNPAID'"),eq(institution),eq(tenant),eq(child))).thenReturn(List.of());
        when(jdbc.queryForList(contains("r.receipt_id"),eq(institution),eq(tenant),eq(child))).thenReturn(List.of());

        controller.guardianFees(tenant,child,guardianAuth);
        controller.guardianReceipts(tenant,child,guardianAuth);

        org.mockito.InOrder order = org.mockito.Mockito.inOrder(guardianGuard,permissions);
        order.verify(guardianGuard).requireActiveGuardianChild(tenant,guardian,child);
        order.verify(permissions).authorize(any(),eq("FEE_VIEW_OWN"),any(),any());
        order.verify(guardianGuard).requireActiveGuardianChild(tenant,guardian,child);
        order.verify(permissions).authorize(any(),eq("FEE_VIEW_OWN"),any(),any());
    }

    @Test
    void guardianPersonalReadCannotCrossTheActiveInstitutionScope() {
        TenantPrincipal guardian = new TenantPrincipal(tenant,user,UserType.GUARDIAN,"Guardian",false);
        Authentication guardianAuth = new UsernamePasswordAuthenticationToken(guardian,null);
        when(guardianGuard.requireActiveGuardianChild(tenant,guardian,child)).thenReturn(profile);
        when(permissions.ownScope(any())).thenReturn(RbacScope.institution(UUID.randomUUID()));

        assertThrows(com.edu360.api.exception.UnauthorizedException.class,
                () -> controller.guardianResults(tenant,child,guardianAuth));

        verify(guardianGuard).requireActiveGuardianChild(tenant,guardian,child);
        verify(permissions,never()).authorize(any(),eq("RESULT_VIEW_OWN"),any(),any());
        verify(jdbc,never()).queryForList(any(String.class),any(Object[].class));
    }

    @Test
    void guardianFeeReadRequiresTheExistingPrimaryGuardianRule() {
        TenantPrincipal guardian = new TenantPrincipal(tenant,user,UserType.GUARDIAN,"Guardian",false);
        Authentication guardianAuth = new UsernamePasswordAuthenticationToken(guardian,null);
        when(guardianGuard.requireActiveGuardianChild(tenant,guardian,child)).thenReturn(profile);
        when(jdbc.queryForObject(contains("SELECT EXISTS"),eq(Boolean.class),eq(tenant),eq(child),eq(user))).thenReturn(false);

        ResourceNotFoundException refused = assertThrows(ResourceNotFoundException.class,
                () -> controller.guardianFees(tenant,child,guardianAuth));

        assertEquals("Fee information is not available for this linked child.",refused.getMessage());
        verify(guardianGuard).requireActiveGuardianChild(tenant,guardian,child);
        verify(permissions,never()).authorize(any(),eq("FEE_VIEW_OWN"),any(),any());
        verify(jdbc,never()).queryForList(any(String.class),any(Object[].class));
    }

    @Test
    void studentOwnTimetableIsDerivedFromProfileAndPublishedSectionSlots() {
        when(jdbc.queryForList(contains("ts.status='PUBLISHED'"),eq(tenant),eq(institution),eq(child)))
                .thenReturn(List.of());
        controller.studentTimetable(tenant,authentication);
        verify(permissions).authorize(any(),eq("TIMETABLE_VIEW"),any(),any());
        verify(jdbc).queryForList(contains("e.student_profile_id=?"),eq(tenant),eq(institution),eq(child));
    }

    @Test
    void crossTenantPortalRequestIsRejectedBeforeProfileLookup() {
        TenantPrincipal otherTenant = new TenantPrincipal(UUID.randomUUID(),user,UserType.STUDENT,"Student",false);
        Authentication otherAuth = new UsernamePasswordAuthenticationToken(otherTenant,null);
        assertThrows(com.edu360.api.exception.UnauthorizedException.class,
                () -> controller.studentResults(tenant,otherAuth));
        verify(students,never()).findByTenantIdAndUserAccountId(any(),any());
    }

    @Test
    void teacherHomeworkMarksAndAttendanceFeedsUseOnlyAuthenticatedAllocations() {
        TenantPrincipal teacher = new TenantPrincipal(tenant,user,UserType.STAFF,"Teacher",false);
        Authentication teacherAuth = new UsernamePasswordAuthenticationToken(teacher,null);
        when(jdbc.queryForList(contains("SELECT DISTINCT sa.institution_id"),eq(UUID.class),eq(tenant),eq(user)))
                .thenReturn(List.of(institution));
        when(permissions.can(any(),any(String.class),any(),any())).thenReturn(PermissionDecision.allow());

        controller.teacherHomework(tenant,teacherAuth);
        controller.teacherMarksDue(tenant,teacherAuth);
        controller.teacherAttendanceToMark(tenant,teacherAuth);

        verify(jdbc).queryForList(contains("a.teacher_user_id=?"),eq(tenant),eq(user),eq(user));
        verify(jdbc).queryForList(contains("ms.section_id=al.section_id"),eq(tenant),eq(user));
        verify(jdbc).queryForList(contains("NOT EXISTS (SELECT 1 FROM app.substitute_assignment active_sub"),eq(tenant),eq(user),eq(tenant));
    }

    @Test
    void guardianCannotReadLinkedChildOutsideTheActiveInstitutionScope() {
        TenantPrincipal guardian = new TenantPrincipal(tenant,user,UserType.GUARDIAN,"Guardian",false);
        Authentication guardianAuth = new UsernamePasswordAuthenticationToken(guardian,null);
        UUID otherInstitution = UUID.randomUUID();
        StudentProfile otherChild = mock(StudentProfile.class);
        when(otherChild.getStudentProfileId()).thenReturn(child);
        when(otherChild.getInstitutionId()).thenReturn(otherInstitution);
        when(guardianGuard.requireActiveGuardianChild(tenant,guardian,child)).thenReturn(otherChild);
        assertThrows(com.edu360.api.exception.UnauthorizedException.class,
                () -> controller.guardianResults(tenant,child,guardianAuth));
        verify(guardianGuard).requireActiveGuardianChild(tenant,guardian,child);
        verify(permissions,never()).authorize(any(),eq("RESULT_VIEW_OWN"),any(),any());
        verify(jdbc,never()).queryForList(any(String.class),any(Object[].class));
    }

    @Test
    void guardianForgedStudentReferenceIsRefusedBeforeAnyDataQuery() {
        TenantPrincipal guardian = new TenantPrincipal(tenant,user,UserType.GUARDIAN,"Guardian",false);
        Authentication guardianAuth = new UsernamePasswordAuthenticationToken(guardian,null);
        when(guardianGuard.requireActiveGuardianChild(tenant,guardian,child))
                .thenThrow(new ResourceNotFoundException("Linked child not found."));
        ResourceNotFoundException refused = assertThrows(ResourceNotFoundException.class,
                () -> controller.guardianResults(tenant,child,guardianAuth));
        assertEquals("This child is not linked to your guardian account.", refused.getMessage());
        verify(guardianGuard).requireActiveGuardianChild(tenant,guardian,child);
        verify(jdbc,never()).queryForList(any(String.class),any(Object[].class));
        verify(permissions,never()).authorize(any(),any(),any(),any());
    }

    @Test
    void teacherLeadershipReturnsThePrincipalAndHeadForTheStaffsOwnScope() {
        TenantPrincipal teacher = new TenantPrincipal(tenant,user,UserType.STAFF,"Teacher",false);
        Authentication teacherAuth = new UsernamePasswordAuthenticationToken(teacher,null);
        when(jdbc.queryForList(contains("'SCHOOL_PRINCIPAL'"),eq(tenant),eq(user)))
                .thenReturn(List.of(Map.of("name","Dr. Rao","institution","Green Valley School")));
        when(jdbc.queryForList(contains("'HEAD_OF_DEPARTMENT'"),eq(tenant),eq(user)))
                .thenReturn(List.of(Map.of("name","Ms. Iyer","department","Science")));

        Map<String,Object> body = controller.teacherLeadership(tenant,teacherAuth).getBody();

        assertEquals(List.of(Map.of("name","Dr. Rao","institution","Green Valley School")),body.get("principals"));
        assertEquals(List.of(Map.of("name","Ms. Iyer","department","Science")),body.get("heads"));
    }

    @Test
    void teacherClassGuardiansReturnsOnlyTheCallersOwnClassScopedByAuthorizedInstitution() {
        UUID otherInstitution = UUID.randomUUID();
        TenantPrincipal teacher = new TenantPrincipal(tenant,user,UserType.STAFF,"Class Teacher",false);
        Authentication teacherAuth = new UsernamePasswordAuthenticationToken(teacher,null);
        when(jdbc.queryForList(contains("SELECT DISTINCT sa.institution_id"),eq(UUID.class),eq(tenant),eq(user)))
                .thenReturn(List.of(institution,otherInstitution));
        when(permissions.can(any(),eq("STUDENT_SEARCH"),any(),any()))
                .thenReturn(PermissionDecision.allow())
                .thenReturn(PermissionDecision.deny("SCOPE_MISMATCH","Not permitted."));
        when(jdbc.queryForList(contains("app.class_teacher_assignment cta"),eq(tenant),eq(user)))
                .thenReturn(List.of(
                        Map.of("institution_id",institution,"student_name","Aarav","guardian_name","Mr. Sharma"),
                        Map.of("institution_id",otherInstitution,"student_name","Not my class","guardian_name","Someone")));

        var response = controller.teacherClassGuardians(tenant,teacherAuth);

        assertEquals(1,response.getBody().size());
        assertEquals("Aarav",response.getBody().get(0).get("student_name"));
        verify(permissions).authorize(any(),eq("STUDENT_SEARCH"),any(),any());
    }

    @Test
    void teacherLeadershipRejectsANonStaffCallerBeforeAnyQuery() {
        assertThrows(UnauthorizedException.class, () -> controller.teacherLeadership(tenant,authentication));
        verify(jdbc,never()).queryForList(contains("'SCHOOL_PRINCIPAL'"),eq(tenant),eq(user));
    }

    @Test
    void studentProfileMustBeResolvedFromAuthenticatedUserNotARequestId() {
        TenantPrincipal wrongType = new TenantPrincipal(tenant,user,UserType.GUARDIAN,"Guardian",false);
        Authentication wrongAuth = new UsernamePasswordAuthenticationToken(wrongType,null);
        assertThrows(com.edu360.api.exception.UnauthorizedException.class,
                () -> controller.studentResults(tenant,wrongAuth));
        verify(students,never()).findByTenantIdAndUserAccountId(eq(tenant),eq(user));
    }

    private Authentication guardian() {
        TenantPrincipal guardian = new TenantPrincipal(tenant,user,UserType.GUARDIAN,"Guardian",false);
        when(guardianGuard.requireActiveGuardianChild(tenant,guardian,child)).thenReturn(profile);
        return new UsernamePasswordAuthenticationToken(guardian,null);
    }

    @Test
    void examFeedsReturnOnlyApprovedUpcomingPapersOfTheStudentsOwnClass() {
        List<Map<String,Object>> paper = List.of(new java.util.HashMap<>(Map.of("exam_name","Mid Term","subject_name","Maths")));
        when(jdbc.queryForList(contains("app.exam_schedule es"),eq(tenant),eq(institution),eq(child),eq(tenant),eq(child))).thenReturn(paper);

        assertEquals(paper,controller.studentExams(tenant,authentication).getBody());
        assertEquals(paper,controller.guardianExams(tenant,child,guardian()).getBody());

        org.mockito.ArgumentCaptor<String> sql = org.mockito.ArgumentCaptor.forClass(String.class);
        verify(jdbc,org.mockito.Mockito.times(2)).queryForList(sql.capture(),eq(tenant),eq(institution),eq(child),eq(tenant),eq(child));
        String query = sql.getValue();
        assertTrue(query.contains("ec.status IN ('SCHEDULED','IN_PROGRESS')"));
        assertTrue(query.contains("x.status='SCHEDULED'"));
        assertFalse(query.contains("DRAFT") || query.contains("PENDING"));
        assertTrue(query.contains("co.class_id=m.class_id OR co.semester_id=m.semester_id"));
        assertTrue(query.contains("e.ended_on IS NULL"));
        assertTrue(query.contains("exam_date>=CURRENT_DATE"));
        assertTrue(query.contains("LIMIT 10"));
        verify(permissions,org.mockito.Mockito.times(2)).authorize(any(),eq("EXAM_SCHEDULE_VIEW_OWN"),any(),any());
    }

    @Test
    void studentExamsAreRefusedForNonStudentsAndWhenStudentLoginIsOff() {
        assertThrows(UnauthorizedException.class, () -> controller.studentExams(tenant,guardian()));
        when(jdbc.queryForObject(contains("student_login_enabled"),eq(Boolean.class),eq(tenant),eq(institution),eq(child))).thenReturn(false);
        assertThrows(UnauthorizedException.class, () -> controller.studentExams(tenant,authentication));
        verify(jdbc,never()).queryForList(any(String.class),any(Object[].class));
    }

    @Test
    void unlinkedChildExamRiskAndLeaveAreRefusedBeforeAnyQuery() {
        TenantPrincipal guardian = new TenantPrincipal(tenant,user,UserType.GUARDIAN,"Guardian",false);
        Authentication guardianAuth = new UsernamePasswordAuthenticationToken(guardian,null);
        when(guardianGuard.requireActiveGuardianChild(tenant,guardian,child))
                .thenThrow(new ResourceNotFoundException("Linked child not found."));

        assertThrows(ResourceNotFoundException.class, () -> controller.guardianExams(tenant,child,guardianAuth));
        assertThrows(ResourceNotFoundException.class, () -> controller.guardianRisk(tenant,child,guardianAuth));
        assertThrows(ResourceNotFoundException.class, () -> controller.guardianLeave(tenant,child,guardianAuth));

        org.mockito.Mockito.verifyNoInteractions(jdbc,permissions);
    }

    @Test
    void guardianRiskAndLeaveAreRefusedWithoutThePermission() {
        Authentication guardianAuth = guardian();
        org.mockito.Mockito.doThrow(new UnauthorizedException("Not permitted."))
                .when(permissions).authorize(any(),any(),any(),any());

        assertThrows(UnauthorizedException.class, () -> controller.guardianRisk(tenant,child,guardianAuth));
        assertThrows(UnauthorizedException.class, () -> controller.guardianLeave(tenant,child,guardianAuth));
        assertThrows(UnauthorizedException.class, () -> controller.guardianExams(tenant,child,guardianAuth));

        org.mockito.Mockito.verifyNoInteractions(jdbc);
    }

    @Test
    void guardianRiskReturnsTheLatestFlagOrNulls() {
        Authentication guardianAuth = guardian();
        when(jdbc.queryForList(contains("app.risk_flag"),eq(tenant),eq(institution),eq(child)))
                .thenReturn(List.of(Map.of("attendance_level","WARNING","academic_risk",true)))
                .thenReturn(List.of());

        assertEquals(Map.of("attendance_level","WARNING","academic_risk",true),
                controller.guardianRisk(tenant,child,guardianAuth).getBody());
        Map<String,Object> empty = controller.guardianRisk(tenant,child,guardianAuth).getBody();
        assertEquals(java.util.Set.of("attendance_level","academic_risk"),empty.keySet());
        assertNull(empty.get("attendance_level"));
        assertNull(empty.get("academic_risk"));
        verify(permissions,org.mockito.Mockito.times(2)).authorize(any(),eq("RISK_VIEW_OWN"),any(),any());
    }

    @Test
    void guardianLeaveCountsOnlyPendingRequestsOfTheCurrentEnrolment() {
        when(jdbc.queryForObject(contains("lr.status='PENDING'"),eq(Long.class),eq(tenant),eq(institution),eq(child))).thenReturn(2L);

        assertEquals(Map.of("pending",2L),controller.guardianLeave(tenant,child,guardian()).getBody());

        verify(jdbc).queryForObject(contains("e.ended_on IS NULL"),eq(Long.class),eq(tenant),eq(institution),eq(child));
        verify(permissions).authorize(any(),eq("STUDENT_LEAVE_APPLY"),any(),any());
    }

    @Test
    void aParentDownloadsAResultOfTheirLinkedChildOnly() {
        var pdf = mock(com.edu360.api.academic.StudentResultPdfService.class);
        controller.setResultPdf(pdf);
        UUID item = UUID.randomUUID();
        when(pdf.render(tenant,profile,item)).thenReturn(new byte[] {7});
        Authentication auth = guardian();
        assertEquals(7,controller.guardianResultPdf(tenant,child,item,auth).getBody()[0]);
        verify(permissions).authorize(any(),eq("RESULT_VIEW_OWN"),any(),any());

        UUID stranger = UUID.randomUUID();
        when(guardianGuard.requireActiveGuardianChild(eq(tenant),any(),eq(stranger)))
                .thenThrow(new ResourceNotFoundException("Linked child not found."));
        assertThrows(ResourceNotFoundException.class,() -> controller.guardianResultPdf(tenant,stranger,item,auth));
        when(permissions.ownScope(any())).thenReturn(RbacScope.institution(UUID.randomUUID()));
        assertThrows(com.edu360.api.exception.UnauthorizedException.class,() -> controller.guardianResultPdf(tenant,child,item,auth));
        verify(pdf,org.mockito.Mockito.times(1)).render(any(),any(),any());
    }
}
