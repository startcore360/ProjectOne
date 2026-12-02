package com.edu360.api.documents;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockMultipartFile;

import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.exception.BusinessRuleViolationException;
import com.edu360.api.files.FileObject;
import com.edu360.api.files.FileContentInspector;
import com.edu360.api.files.FileObjectRepository;
import com.edu360.api.files.LocalFileStorage;
import com.edu360.api.identity.StudentProfile;
import com.edu360.api.identity.StudentProfileRepository;
import com.edu360.api.identity.UserType;
import com.edu360.api.institution.InstitutionRepository;
import com.edu360.api.rbac.PermissionEvaluatorService;

@ExtendWith(MockitoExtension.class)
class StudentDocumentServiceTest {
    @Mock StudentDocumentRepository documents;
    @Mock StudentDocumentTypeRepository types;
    @Mock StudentProfileRepository students;
    @Mock FileObjectRepository files;
    @Mock LocalFileStorage storage;
    @Mock FileContentInspector inspector;
    @Mock FileScanner scanner;
    @Mock InstitutionRepository institutions;
    @Mock PermissionEvaluatorService permissions;

    private final UUID tenant = UUID.randomUUID();
    private final UUID institution = UUID.randomUUID();
    private final UUID studentId = UUID.randomUUID();
    private final UUID typeId = UUID.randomUUID();
    private final UUID actorId = UUID.randomUUID();
    private final TenantPrincipal actor = new TenantPrincipal(tenant, actorId, UserType.STAFF, "Registrar", false);
    private StudentDocumentService service;

    @BeforeEach void setUp() {
        service = new StudentDocumentService(documents, types, students, files, storage, inspector, scanner, institutions, permissions);
        org.mockito.Mockito.lenient().when(students.findById(studentId)).thenReturn(Optional.of(student()));
        org.mockito.Mockito.lenient().when(types.findByTenantIdAndInstitutionIdAndStudentDocumentTypeId(tenant, institution, typeId))
                .thenReturn(Optional.of(type()));
    }

    @Test void uploadedFileRemainsPendingWhenScannerIsNotConfigured() throws Exception {
        when(inspector.inspect(anyString(), anyString(), any(byte[].class))).thenReturn("application/pdf");
        when(storage.store(eq(tenant), any(UUID.class), any())).thenReturn("tenants/test/document");
        when(scanner.scan(anyString(), anyString(), anyLong())).thenReturn(FileScanner.Result.NOT_CONFIGURED);
        when(documents.save(any(StudentDocument.class))).thenAnswer(invocation -> invocation.getArgument(0));
        MockMultipartFile upload = new MockMultipartFile("file", "birth.pdf", "application/pdf", "pdf-bytes".getBytes());

        StudentDocumentResponse response = service.upload(tenant, actor, studentId, typeId, upload);

        assertThat(response.status()).isEqualTo("SUBMITTED");
        assertThat(response.scanStatus()).isEqualTo("PENDING");
        ArgumentCaptor<FileObject> fileCaptor = ArgumentCaptor.forClass(FileObject.class);
        verify(files).save(fileCaptor.capture());
        assertThat(fileCaptor.getValue().getScanStatus()).isEqualTo("PENDING");
        verify(permissions).authorize(any(), eq("USER_CREATE"), any(), any());
    }

    @Test void scannerCallbackMovesPendingDocumentToCleanBeforeVerification() {
        UUID fileId = UUID.randomUUID();
        StudentDocument document = document();
        document.setFileId(fileId);
        document.setStatus("SUBMITTED");
        document.setScanStatus("PENDING");
        FileObject file = FileObject.builder().id(new com.edu360.api.files.FileObjectId(tenant, fileId))
                .uploadedBy(actorId).scanStatus("PENDING").status("ACTIVE").build();
        when(files.findById(any(com.edu360.api.files.FileObjectId.class))).thenReturn(Optional.of(file));
        when(documents.findByTenantIdAndFileId(tenant, fileId)).thenReturn(java.util.List.of(document));
        when(documents.findByTenantIdAndInstitutionIdAndStudentDocumentId(tenant, institution, document.getStudentDocumentId()))
                .thenReturn(Optional.of(document));
        when(documents.save(any(StudentDocument.class))).thenAnswer(invocation -> invocation.getArgument(0));

        service.applyScannerResult(tenant, fileId, FileScanner.Result.CLEAN);
        StudentDocumentResponse verified = service.verify(tenant, actor, studentId, document.getStudentDocumentId());

        assertThat(file.getScanStatus()).isEqualTo("CLEAN");
        assertThat(verified.status()).isEqualTo("VERIFIED");
        assertThat(verified.scanStatus()).isEqualTo("CLEAN");
    }

    @Test void verificationIsBlockedUntilScannerReportsClean() {
        StudentDocument document = document();
        document.setFileId(UUID.randomUUID());
        document.setStatus("SUBMITTED");
        document.setScanStatus("PENDING");
        when(documents.findByTenantIdAndInstitutionIdAndStudentDocumentId(tenant, institution, document.getStudentDocumentId()))
                .thenReturn(Optional.of(document));

        assertThatThrownBy(() -> service.verify(tenant, actor, studentId, document.getStudentDocumentId()))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("The file is waiting for a security check");
        verify(documents, never()).save(any(StudentDocument.class));
    }

    @Test void pendingCountIsScopedToTenantAndInstitution() {
        when(documents.countPending(tenant, institution)).thenReturn(4L);
        assertThat(service.pendingCount(tenant, actor, institution)).isEqualTo(4L);
        verify(permissions).authorize(any(), eq("STUDENT_SEARCH"), any(), any());
    }

    @Test void seenInPersonAllowsVerificationWithoutAFile() {
        StudentDocument document = document();
        when(documents.findByTenantIdAndInstitutionIdAndStudentDocumentId(tenant, institution, document.getStudentDocumentId()))
                .thenReturn(Optional.of(document));
        when(documents.save(any(StudentDocument.class))).thenAnswer(invocation -> invocation.getArgument(0));

        StudentDocumentResponse response = service.markSeenInPerson(tenant, actor, studentId, document.getStudentDocumentId());

        assertThat(response.status()).isEqualTo("VERIFIED");
        assertThat(response.seenInPerson()).isTrue();
        assertThat(response.seenByName()).isEqualTo("Registrar");
        assertThat(response.scanStatus()).isEqualTo("NOT_APPLICABLE");
    }

    private StudentProfile student() {
        StudentProfile profile = new StudentProfile();
        profile.setStudentProfileId(studentId); profile.setTenantId(tenant); profile.setInstitutionId(institution);
        profile.setStudentCode("ADM-01"); profile.setStatus("ACTIVE");
        return profile;
    }
    private StudentDocumentType type() {
        StudentDocumentType value = new StudentDocumentType();
        value.setStudentDocumentTypeId(typeId); value.setTenantId(tenant); value.setInstitutionId(institution);
        value.setDocumentName("Birth certificate"); value.setRequired(true); value.setActive(true);
        return value;
    }
    private StudentDocument document() {
        StudentDocument value = new StudentDocument();
        value.setStudentDocumentId(UUID.randomUUID()); value.setTenantId(tenant);
        value.setInstitutionId(institution); value.setStudentProfileId(studentId);
        value.setStudentDocumentTypeId(typeId); value.setStatus("PENDING"); value.setScanStatus("PENDING");
        value.setCreatedBy(actorId); value.setUpdatedBy(actorId);
        return value;
    }
}
