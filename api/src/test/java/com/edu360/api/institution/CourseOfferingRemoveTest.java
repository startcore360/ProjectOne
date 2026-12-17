package com.edu360.api.institution;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;

import com.edu360.api.audit.AuditEventType;
import com.edu360.api.audit.AuditLogService;
import com.edu360.api.exception.BusinessRuleViolationException;
import com.edu360.api.exception.ResourceNotFoundException;
import com.edu360.api.rbac.PermissionEvaluatorService;
import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.identity.UserType;

/** Removing a subject from a class: allowed while unused, refused once used, version-checked, scoped to the school. */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class CourseOfferingRemoveTest {

    @Mock private PermissionEvaluatorService permissionEvaluatorService;
    @Mock private InstitutionRepository institutionRepository;
    @Mock private DepartmentRepository departmentRepository;
    @Mock private ProgramRepository programRepository;
    @Mock private CourseOfferingRepository courseOfferingRepository;
    @Mock private AuditLogService auditLogService;
    @Mock private Authentication authentication;

    private StructureController controller;
    private static final UUID TENANT = UUID.randomUUID();
    private static final UUID SCHOOL = UUID.randomUUID();
    private static final UUID OFFERING = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        StructureService service = new StructureService(
                permissionEvaluatorService, institutionRepository, departmentRepository, programRepository, auditLogService);
        service.setCourseOfferingRepository(courseOfferingRepository);
        controller = new StructureController(service);
        when(authentication.getPrincipal())
                .thenReturn(new TenantPrincipal(TENANT, UUID.randomUUID(), UserType.STAFF, "School Admin", false));
        when(courseOfferingRepository.findByTenantIdAndCourseOfferingId(TENANT, OFFERING)).thenReturn(Optional.of(
                CourseOffering.builder().courseOfferingId(OFFERING).tenantId(TENANT).institutionId(SCHOOL)
                        .subjectId(UUID.randomUUID()).classId(UUID.randomUUID()).academicSessionId(UUID.randomUUID())
                        .rowVersion(3).build()));
    }

    @Test
    void removes_whenUnusedAndVersionMatches() {
        when(courseOfferingRepository.deleteVersioned(TENANT, SCHOOL, OFFERING, 3)).thenReturn(1);
        var response = controller.removeCourseOffering(TENANT, SCHOOL, OFFERING, "\"3\"", authentication);
        assertEquals(HttpStatus.NO_CONTENT, response.getStatusCode());
        verify(permissionEvaluatorService).authorize(any(), eq("STRUCTURE_MANAGE"), any(), any());
        verify(auditLogService).record(eq(AuditEventType.COURSE_OFFERING_REMOVED), any(), eq(OFFERING.toString()), any(), any());
    }

    @Test
    void refusesWithPlainMessage_whenExamsOrTeachersUseIt() {
        when(courseOfferingRepository.deleteVersioned(TENANT, SCHOOL, OFFERING, 3))
                .thenThrow(new DataIntegrityViolationException("fk_exam_schedule_item_course_offering_id"));
        var ex = assertThrows(BusinessRuleViolationException.class,
                () -> controller.removeCourseOffering(TENANT, SCHOOL, OFFERING, "\"3\"", authentication));
        assertEquals("OFFERING_IN_USE", ex.getErrorCode());
        verify(auditLogService, never()).record(any(), any(), any(), any(), any());
    }

    @Test
    void refusesStaleVersion_withoutDeleting() {
        var ex = assertThrows(BusinessRuleViolationException.class,
                () -> controller.removeCourseOffering(TENANT, SCHOOL, OFFERING, "\"2\"", authentication));
        assertEquals("VERSION_CONFLICT", ex.getErrorCode());
        verify(courseOfferingRepository, never()).deleteVersioned(any(), any(), any(), anyInt());
    }

    @Test
    void notFound_whenOfferingBelongsToAnotherSchool() {
        assertThrows(ResourceNotFoundException.class,
                () -> controller.removeCourseOffering(TENANT, UUID.randomUUID(), OFFERING, "\"3\"", authentication));
        verify(courseOfferingRepository, never()).deleteVersioned(any(), any(), any(), anyInt());
    }
}
