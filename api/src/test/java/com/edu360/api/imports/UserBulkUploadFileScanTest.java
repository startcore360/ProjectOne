package com.edu360.api.imports;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.edu360.api.exception.BusinessRuleViolationException;
import com.edu360.api.files.FileObjectRepository;
import com.edu360.api.files.FileScanner;
import com.edu360.api.files.LocalFileStorage;
import com.edu360.api.audit.AuditLogService;
import com.edu360.api.identity.StudentProfileRepository;
import com.edu360.api.identity.UserAccountRepository;
import com.edu360.api.institution.InstitutionRepository;
import com.edu360.api.institution.InstitutionIdFormatService;
import com.edu360.api.imports.dto.UserImportRequest;
import com.edu360.api.rbac.PermissionEvaluatorService;
import com.edu360.api.rbac.RbacPrincipal;

@ExtendWith(MockitoExtension.class)
class UserBulkUploadFileScanTest {
    @Mock private ImportJobRepository importJobRepository;
    @Mock private ImportRowErrorRepository importRowErrorRepository;
    @Mock private FileObjectRepository fileObjectRepository;
    @Mock private LocalFileStorage localFileStorage;
    @Mock private PermissionEvaluatorService permissionEvaluatorService;
    @Mock private UserAccountRepository userAccountRepository;
    @Mock private UserBulkImportRowService rowService;
    @Mock private AuditLogService auditLogService;
    @Mock private StudentImportResolver studentImportResolver;
    @Mock private StudentProfileRepository studentProfileRepository;
    @Mock private InstitutionIdFormatService idFormatService;
    @Mock private InstitutionRepository institutionRepository;
    @Mock private StudentCredentialHandoff studentCredentialHandoff;
    @Mock private FileScanner fileScanner;
    @InjectMocks private UserBulkUploadService service;

    @org.junit.jupiter.api.BeforeEach
    void injectScanner() {
        org.springframework.test.util.ReflectionTestUtils.setField(service, "fileScanner", fileScanner);
    }

    @Test
    void scannerUnavailableStopsImportBeforeStorageOrProcessing() {
        UUID tenantId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        when(fileScanner.scan(any())).thenReturn(FileScanner.ScanResult.PENDING);
        UserImportRequest request = new UserImportRequest(
                "studentName,className,sectionName\nSynthetic Student,8,A", UUID.randomUUID(), "STUDENT_FAMILIES_SCHOOL");

        BusinessRuleViolationException error = assertThrows(BusinessRuleViolationException.class,
                () -> service.createUserImport(new RbacPrincipal(tenantId, userId),
                        tenantId, request));

        assertTrue(error.getMessage().contains("Files are waiting for the virus check"));
        verify(localFileStorage, never()).store(any(), any(), any());
        verify(fileObjectRepository, never()).save(any());
    }

    @Test
    void infectedImportIsBlockedBeforeStorage() {
        UUID tenantId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        when(fileScanner.scan(any())).thenReturn(FileScanner.ScanResult.INFECTED);
        UserImportRequest request = new UserImportRequest(
                "studentName,className,sectionName\nSynthetic Student,8,A", UUID.randomUUID(), "STUDENT_FAMILIES_SCHOOL");

        BusinessRuleViolationException error = assertThrows(BusinessRuleViolationException.class,
                () -> service.createUserImport(new RbacPrincipal(tenantId, userId),
                        tenantId, request));

        assertTrue(error.getMessage().contains("virus check found a threat"));
        verify(localFileStorage, never()).store(any(), any(), any());
        verify(fileObjectRepository, never()).save(any());
    }
}
