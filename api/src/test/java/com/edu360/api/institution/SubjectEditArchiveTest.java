package com.edu360.api.institution;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import com.edu360.api.audit.AuditEventType;
import com.edu360.api.audit.AuditLogService;
import com.edu360.api.exception.BusinessRuleViolationException;
import com.edu360.api.exception.ResourceNotFoundException;
import com.edu360.api.institution.dto.CreateSubjectRequest;
import com.edu360.api.institution.dto.SubjectResponse;
import com.edu360.api.rbac.PermissionEvaluatorService;
import com.edu360.api.rbac.RbacPrincipal;

/** Edit, archive and restore a subject: version-checked, duplicate-safe, and never archived while still taught this year. */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class SubjectEditArchiveTest {

    @Mock private PermissionEvaluatorService permissionEvaluatorService;
    @Mock private InstitutionRepository institutionRepository;
    @Mock private DepartmentRepository departmentRepository;
    @Mock private ProgramRepository programRepository;
    @Mock private SubjectRepository subjectRepository;
    @Mock private AuditLogService auditLogService;

    private StructureService service;
    private static final UUID TENANT = UUID.randomUUID();
    private static final UUID SCHOOL = UUID.randomUUID();
    private static final UUID SUBJECT = UUID.randomUUID();
    private final RbacPrincipal actor = new RbacPrincipal(TENANT, UUID.randomUUID());

    @BeforeEach
    void setUp() {
        service = new StructureService(permissionEvaluatorService, institutionRepository, departmentRepository,
                programRepository, auditLogService);
        service.setSubjectRepository(subjectRepository);
    }

    private Subject subject(String status, int version) {
        return Subject.builder().subjectId(SUBJECT).tenantId(TENANT).institutionId(SCHOOL).subjectCode("MATH")
                .subjectName("Mathematics").category("COMPULSORY").status(status).rowVersion(version).build();
    }

    private static CreateSubjectRequest edit(String code, String name) {
        return new CreateSubjectRequest(code, name, new BigDecimal("4.0"), null, "LANGUAGE");
    }

    @Test
    void update_savesAndReturnsNewVersion_andAudits() {
        when(subjectRepository.findByTenantIdAndSubjectId(TENANT, SUBJECT))
                .thenReturn(Optional.of(subject("ACTIVE", 3)), Optional.of(subject("ACTIVE", 4)));
        when(subjectRepository.updateProfile(eq(TENANT), eq(SCHOOL), eq(SUBJECT), eq(3), eq("MATHS"), eq("Maths"),
                eq(new BigDecimal("4.0")), eq("LANGUAGE"), eq(false), any())).thenReturn(1);

        SubjectResponse saved = service.updateSubject(actor, SCHOOL, SUBJECT, "\"3\"", edit("maths", "  Maths "));

        assertEquals(4, saved.rowVersion());
        verify(permissionEvaluatorService).authorize(any(), eq("STRUCTURE_MANAGE"), any(), any());
        verify(auditLogService).record(eq(AuditEventType.SUBJECT_UPDATED), any(), eq("MATHS"), any(), any());
    }

    @Test
    void update_refusesStaleVersion() {
        when(subjectRepository.findByTenantIdAndSubjectId(TENANT, SUBJECT)).thenReturn(Optional.of(subject("ACTIVE", 5)));
        var ex = assertThrows(BusinessRuleViolationException.class,
                () -> service.updateSubject(actor, SCHOOL, SUBJECT, "\"3\"", edit("MATH", "Mathematics")));
        assertEquals("VERSION_CONFLICT", ex.getErrorCode());
        verify(subjectRepository, never()).updateProfile(any(), any(), any(), anyInt(), any(), any(), any(), any(), eq(false), any());
    }

    @Test
    void update_refusesConcurrentChangeBetweenReadAndWrite() {
        when(subjectRepository.findByTenantIdAndSubjectId(TENANT, SUBJECT)).thenReturn(Optional.of(subject("ACTIVE", 3)));
        when(subjectRepository.updateProfile(any(), any(), any(), anyInt(), any(), any(), any(), any(), eq(false), any())).thenReturn(0);
        var ex = assertThrows(BusinessRuleViolationException.class,
                () -> service.updateSubject(actor, SCHOOL, SUBJECT, "\"3\"", edit("MATH", "Mathematics")));
        assertEquals("VERSION_CONFLICT", ex.getErrorCode());
    }

    @Test
    void update_refusesMissingIfMatch() {
        when(subjectRepository.findByTenantIdAndSubjectId(TENANT, SUBJECT)).thenReturn(Optional.of(subject("ACTIVE", 3)));
        var ex = assertThrows(BusinessRuleViolationException.class,
                () -> service.updateSubject(actor, SCHOOL, SUBJECT, " ", edit("MATH", "Mathematics")));
        assertEquals("IF_MATCH_REQUIRED", ex.getErrorCode());
    }

    @Test
    void update_duplicateCode_isKeyedToTheCodeField() {
        when(subjectRepository.findByTenantIdAndSubjectId(TENANT, SUBJECT)).thenReturn(Optional.of(subject("ACTIVE", 3)));
        when(subjectRepository.existsByTenantIdAndInstitutionIdAndSubjectCodeAndSubjectIdNot(TENANT, SCHOOL, "SCI", SUBJECT)).thenReturn(true);
        var ex = assertThrows(BusinessRuleViolationException.class,
                () -> service.updateSubject(actor, SCHOOL, SUBJECT, "\"3\"", edit("SCI", "Mathematics")));
        assertEquals("DUPLICATE_SUBJECT_CODE", ex.getErrorCode());
        assertEquals("subjectCode", ex.getFieldName());
    }

    @Test
    void update_duplicateName_isKeyedToTheNameField() {
        when(subjectRepository.findByTenantIdAndSubjectId(TENANT, SUBJECT)).thenReturn(Optional.of(subject("ACTIVE", 3)));
        when(subjectRepository.existsByTenantIdAndInstitutionIdAndSubjectNameIgnoreCaseAndStatusAndSubjectIdNot(
                TENANT, SCHOOL, "Science", "ACTIVE", SUBJECT)).thenReturn(true);
        var ex = assertThrows(BusinessRuleViolationException.class,
                () -> service.updateSubject(actor, SCHOOL, SUBJECT, "\"3\"", edit("MATH", "Science")));
        assertEquals("DUPLICATE_SUBJECT_NAME", ex.getErrorCode());
        assertEquals("subjectName", ex.getFieldName());
    }

    @Test
    void update_refusesArchivedSubject() {
        when(subjectRepository.findByTenantIdAndSubjectId(TENANT, SUBJECT)).thenReturn(Optional.of(subject("ARCHIVED", 3)));
        var ex = assertThrows(BusinessRuleViolationException.class,
                () -> service.updateSubject(actor, SCHOOL, SUBJECT, "\"3\"", edit("MATH", "Mathematics")));
        assertEquals("SUBJECT_ARCHIVED", ex.getErrorCode());
    }

    @Test
    void subjectOfAnotherSchool_isNotFound() {
        Subject other = subject("ACTIVE", 3);
        other.setInstitutionId(UUID.randomUUID());
        when(subjectRepository.findByTenantIdAndSubjectId(TENANT, SUBJECT)).thenReturn(Optional.of(other));
        assertThrows(ResourceNotFoundException.class, () -> service.archiveSubject(actor, SCHOOL, SUBJECT, "\"3\""));
    }

    @Test
    void archive_blockedWhileTaughtInTheCurrentSession() {
        when(subjectRepository.findByTenantIdAndSubjectId(TENANT, SUBJECT)).thenReturn(Optional.of(subject("ACTIVE", 3)));
        when(subjectRepository.findActiveSessionUsage(TENANT, SCHOOL, SUBJECT)).thenReturn(List.of("Class 5", "Class 6"));
        var ex = assertThrows(BusinessRuleViolationException.class,
                () -> service.archiveSubject(actor, SCHOOL, SUBJECT, "\"3\""));
        assertEquals("SUBJECT_IN_USE", ex.getErrorCode());
        assertTrue(ex.getMessage().contains("Class 5, Class 6"));
        assertTrue(ex.getMessage().contains("Remove it from those classes first"));
        verify(subjectRepository, never()).updateStatus(any(), any(), any(), anyInt(), anyString(), any());
        verify(auditLogService, never()).record(eq(AuditEventType.SUBJECT_ARCHIVED), any(), any(), any(), any());
    }

    @Test
    void archive_succeedsWhenUnused_andAudits() {
        when(subjectRepository.findByTenantIdAndSubjectId(TENANT, SUBJECT))
                .thenReturn(Optional.of(subject("ACTIVE", 3)), Optional.of(subject("ARCHIVED", 4)));
        when(subjectRepository.findActiveSessionUsage(TENANT, SCHOOL, SUBJECT)).thenReturn(List.of());
        when(subjectRepository.updateStatus(eq(TENANT), eq(SCHOOL), eq(SUBJECT), eq(3), eq("ARCHIVED"), any())).thenReturn(1);

        SubjectResponse saved = service.archiveSubject(actor, SCHOOL, SUBJECT, "\"3\"");

        assertEquals("ARCHIVED", saved.status());
        assertEquals(4, saved.rowVersion());
        verify(auditLogService).record(eq(AuditEventType.SUBJECT_ARCHIVED), any(), eq(SUBJECT.toString()), any(), any());
    }

    @Test
    void restore_reactivates_andAudits() {
        when(subjectRepository.findByTenantIdAndSubjectId(TENANT, SUBJECT))
                .thenReturn(Optional.of(subject("ARCHIVED", 4)), Optional.of(subject("ACTIVE", 5)));
        when(subjectRepository.updateStatus(eq(TENANT), eq(SCHOOL), eq(SUBJECT), eq(4), eq("ACTIVE"), any())).thenReturn(1);

        SubjectResponse saved = service.restoreSubject(actor, SCHOOL, SUBJECT, "W/\"4\"");

        assertEquals("ACTIVE", saved.status());
        verify(auditLogService).record(eq(AuditEventType.SUBJECT_RESTORED), any(), eq(SUBJECT.toString()), any(), any());
    }

    @Test
    void restore_refusedWhenAnActiveSubjectTookTheName() {
        when(subjectRepository.findByTenantIdAndSubjectId(TENANT, SUBJECT)).thenReturn(Optional.of(subject("ARCHIVED", 4)));
        when(subjectRepository.existsByTenantIdAndInstitutionIdAndSubjectNameIgnoreCaseAndStatusAndSubjectIdNot(
                TENANT, SCHOOL, "Mathematics", "ACTIVE", SUBJECT)).thenReturn(true);
        var ex = assertThrows(BusinessRuleViolationException.class,
                () -> service.restoreSubject(actor, SCHOOL, SUBJECT, "\"4\""));
        assertEquals("DUPLICATE_SUBJECT_NAME", ex.getErrorCode());
    }
}
