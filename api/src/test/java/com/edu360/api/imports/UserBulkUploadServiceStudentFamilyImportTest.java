package com.edu360.api.imports;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.io.InputStream;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;

import com.edu360.api.audit.AuditLogService;
import com.edu360.api.files.FileObjectRepository;
import com.edu360.api.files.LocalFileStorage;
import com.edu360.api.identity.StudentProfileRepository;
import com.edu360.api.identity.UserAccount;
import com.edu360.api.identity.UserAccountRepository;
import com.edu360.api.identity.UserType;
import com.edu360.api.imports.dto.UserImportRequest;
import com.edu360.api.institution.InstitutionIdFormatService;
import com.edu360.api.rbac.PermissionEvaluatorService;
import com.edu360.api.rbac.RbacPrincipal;

/** The owner-friendly "students and guardians" file: names instead of ids, admission number optional. */
class UserBulkUploadServiceStudentFamilyImportTest {
    private static final String HEADER = "studentName,className,sectionName,academicYear,dateOfBirth,admissionDate,"
            + "rollNumber,admissionNumber,guardianName,guardianRelation,guardianMobile,guardianEmail\n";

    private final UUID tenantId = UUID.randomUUID();
    private final UUID actorId = UUID.randomUUID();
    private final UUID institutionId = UUID.randomUUID();
    private ImportJobRepository jobs;
    private ImportRowErrorRepository errors;
    private LocalFileStorage storage;
    private StudentImportResolver resolver;
    private StudentProfileRepository studentProfiles;
    private InstitutionIdFormatService idFormats;
    private UserAccountRepository accounts;
    private UserBulkUploadService service;

    @BeforeEach
    void setUp() {
        jobs = mock(ImportJobRepository.class);
        errors = mock(ImportRowErrorRepository.class);
        storage = mock(LocalFileStorage.class);
        resolver = mock(StudentImportResolver.class);
        studentProfiles = mock(StudentProfileRepository.class);
        idFormats = mock(InstitutionIdFormatService.class);
        accounts = mock(UserAccountRepository.class);
        when(storage.store(eq(tenantId), any(UUID.class), any(InputStream.class))).thenReturn("stored.csv");
        when(jobs.save(any(ImportJob.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(idFormats.hasStudentFormat(tenantId, institutionId)).thenReturn(true);
        when(resolver.resolve(any(), any(), any(), any(), any()))
                .thenReturn(new StudentImportResolver.Placement(UUID.randomUUID(), UUID.randomUUID()));
        service = new UserBulkUploadService(jobs, errors, mock(FileObjectRepository.class), storage,
                mock(PermissionEvaluatorService.class), accounts, mock(UserBulkImportRowService.class),
                mock(AuditLogService.class), resolver, studentProfiles, idFormats, mock(com.edu360.api.institution.InstitutionRepository.class), mock(StudentCredentialHandoff.class));
        org.springframework.test.util.ReflectionTestUtils.setField(service, "fileScanner",
                (com.edu360.api.files.FileScanner) content -> com.edu360.api.files.FileScanner.ScanResult.CLEAN);
    }

    private com.edu360.api.imports.dto.ImportJobResponse validate(String rows) {
        return service.createUserImport(new RbacPrincipal(tenantId, actorId), tenantId,
                new UserImportRequest(HEADER + rows, institutionId, UserBulkUploadService.KIND_STUDENT_FAMILIES));
    }

    @SuppressWarnings("unchecked")
    private List<ImportRowError> savedErrors() {
        ArgumentCaptor<List<ImportRowError>> captor = ArgumentCaptor.forClass(List.class);
        Mockito.verify(errors).saveAll(captor.capture());
        return captor.getValue();
    }

    @Test
    void templateUsesNamesAndGuardianColumnsAndNoIds() {
        var template = service.getImportTemplate(UserBulkUploadService.KIND_STUDENT_FAMILIES);

        assertThat(template.headers()).contains("studentName", "className", "sectionName", "admissionNumber",
                "guardian1Name", "guardian1Mobile", "guardian1Email");
        assertThat(template.headers()).doesNotContain("sectionId", "academicSessionId", "userType", "email");
    }

    @Test
    void flagsAnAdmissionDateOutsideTheAcademicYearWhileChecking() {
        Mockito.doThrow(new StudentImportResolver.PlacementException("Admission date 2026-06-01 is outside the academic year 2027-28"))
                .when(resolver).checkAdmissionDate(any(), any(), eq("2026-06-01"));

        var response = validate("Asha Rao,8,A,,2014-05-12,2026-06-01,12,,Ramesh Rao,Father,9876543210,ramesh@example.com\n");

        assertThat(response.errorRows()).isEqualTo(1);
        assertThat(savedErrors()).anySatisfy(e -> {
            assertThat(e.getFieldName()).isEqualTo("admissionDate");
            assertThat(e.getErrorMessage()).contains("outside the academic year 2027-28");
        });
    }

    /** ck_import_job_r1: while IMPORTING or COMPLETED, valid_rows + error_rows must equal total_rows. */
    @Test
    void aRowThatFailsDuringImportKeepsTheRowCountsTheDatabaseRequires() {
        UUID jobId = UUID.randomUUID();
        UUID fileId = UUID.randomUUID();
        ImportJob job = ImportJob.builder().id(new ImportJobId(tenantId, jobId)).institutionId(institutionId)
                .importKind("STUDENTS").sourceFileId(fileId).status("VALIDATED")
                .totalRows(2).validRows(2).errorRows(0).build();
        when(jobs.findByIdTenantIdAndIdImportJobId(tenantId, jobId)).thenReturn(Optional.of(job));
        when(jobs.save(any(ImportJob.class))).thenAnswer(invocation -> {
            ImportJob saved = invocation.getArgument(0);
            if (List.of("IMPORTING", "COMPLETED").contains(saved.getStatus())) {
                assertThat(saved.getValidRows() + saved.getErrorRows()).isEqualTo(saved.getTotalRows());
            }
            return saved;
        });
        FileObjectRepository files = mock(FileObjectRepository.class);
        when(files.findById(any())).thenReturn(Optional.of(com.edu360.api.files.FileObject.builder()
                .id(new com.edu360.api.files.FileObjectId(tenantId, fileId)).storageKey("stored.csv").build()));
        when(storage.read("stored.csv")).thenReturn((HEADER
                + "Asha Rao,8,A,,2014-05-12,2026-06-01,12,,Ramesh Rao,Father,9876543210,ramesh@example.com\n"
                + "Ravi Rao,8,A,,2014-05-12,2026-06-01,13,,Ramesh Rao,Father,9876543210,ramesh@example.com\n")
                .getBytes(java.nio.charset.StandardCharsets.UTF_8));
        UserBulkImportRowService rows = mock(UserBulkImportRowService.class);
        when(rows.createStudentWithGuardians(any(), any(), any(), any()))
                .thenThrow(new com.edu360.api.exception.BusinessRuleViolationException("ENROLLMENT_DATE_OUTSIDE_SESSION", "outside"))
                .thenReturn(null);
        UserBulkUploadService starter = new UserBulkUploadService(jobs, errors, files, storage,
                mock(PermissionEvaluatorService.class), accounts, rows, mock(AuditLogService.class), resolver,
                studentProfiles, idFormats, mock(com.edu360.api.institution.InstitutionRepository.class),
                mock(StudentCredentialHandoff.class));

        var response = starter.startImport(new RbacPrincipal(tenantId, actorId), tenantId, jobId,
                new com.edu360.api.imports.dto.StartImportRequest("GOOD_ROWS_ONLY"));

        assertThat(job.getStatus()).isEqualTo("COMPLETED");
        assertThat(response.validRows()).isEqualTo(1);
        assertThat(response.errorRows()).isEqualTo(1);
    }

    @Test
    void acceptsAStudentWithANewGuardianAndNoAdmissionNumberWhenAFormatExists() {
        var response = validate("Asha Rao,8,A,,2014-05-12,2026-06-01,12,,Ramesh Rao,Father,9876543210,ramesh@example.com\n");

        assertThat(response.validRows()).isEqualTo(1);
        assertThat(response.errorRows()).isZero();
    }

    /** app.import_job only accepts the D4 kinds; STUDENT_FAMILIES there made every import fail with 422. */
    @Test
    void savesTheJobWithAKindTheDatabaseAccepts() {
        validate("Asha Rao,8,A,,2014-05-12,2026-06-01,12,,Ramesh Rao,Father,9876543210,ramesh@example.com\n");

        ArgumentCaptor<ImportJob> job = ArgumentCaptor.forClass(ImportJob.class);
        Mockito.verify(jobs).saveAndFlush(job.capture());
        assertThat(job.getAllValues()).extracting(ImportJob::getImportKind).containsOnly("STUDENTS");
        assertThat(UserBulkUploadService.storedKind("STUDENT_FAMILIES_COLLEGE")).isEqualTo("STUDENTS");
        assertThat(UserBulkUploadService.storedKind("STAFF")).isEqualTo("STAFF");
        assertThat(UserBulkUploadService.storedKind(null)).isEqualTo("USERS");
    }

    @Test
    void siblingsShareOneGuardianEvenWhenOnlyTheFirstRowHasTheEmail() {
        var response = validate(
                "Asha Rao,8,A,,,,,,Ramesh Rao,Father,9876543210,ramesh@example.com\n"
              + "Arun Rao,6,B,,,,,,Ramesh Rao,Father,9876543210,\n");

        assertThat(response.validRows()).isEqualTo(2);
        assertThat(response.errorRows()).isZero();
    }

    @Test
    void explainsWhatToDoWhenTheClassIsNotSetUp() {
        when(resolver.resolve(any(), any(), eq("9"), any(), any())).thenThrow(new StudentImportResolver.PlacementException(
                "Class '9' is not set up yet. Open Setup > Academic structure and add this class."));

        var response = validate("Asha Rao,9,A,,,,,,,,,\n");

        assertThat(response.errorRows()).isEqualTo(1);
        assertThat(savedErrors()).anySatisfy(e -> assertThat(e.getErrorMessage()).contains("Academic structure"));
    }

    @Test
    void asksForAnAdmissionNumberWhenNeitherTheFileNorTheInstitutionHasOne() {
        when(idFormats.hasStudentFormat(tenantId, institutionId)).thenReturn(false);

        var response = validate("Asha Rao,8,A,,,,,,,,,\n");

        assertThat(response.errorRows()).isEqualTo(1);
        assertThat(savedErrors()).anySatisfy(e -> {
            assertThat(e.getErrorCode()).isEqualTo("STUDENT_ID_FORMAT_NOT_SET");
            assertThat(e.getErrorMessage()).contains("ask your Admin");
        });
    }

    @Test
    void acceptsAGivenAdmissionNumberEvenWithoutAFormat() {
        when(idFormats.hasStudentFormat(tenantId, institutionId)).thenReturn(false);

        var response = validate("Asha Rao,8,A,,,,,ADM-2019-001,,,,\n");

        assertThat(response.validRows()).isEqualTo(1);
    }

    @Test
    void rejectsAnAdmissionNumberAlreadyUsedByAnotherStudent() {
        when(studentProfiles.existsByTenantIdAndStudentCode(tenantId, "ADM-1")).thenReturn(true);

        var response = validate("Asha Rao,8,A,,,,,ADM-1,,,,\n");

        assertThat(response.errorRows()).isEqualTo(1);
        assertThat(savedErrors()).anySatisfy(e -> assertThat(e.getErrorMessage()).contains("already belongs"));
    }

    @Test
    void rejectsTheSameAdmissionNumberTwiceInOneFile() {
        var response = validate("Asha Rao,8,A,,,,,ADM-1,,,,\nArun Rao,8,A,,,,,adm-1,,,,\n");

        assertThat(response.validRows()).isEqualTo(1);
        assertThat(response.errorRows()).isEqualTo(1);
    }

    @Test
    void aNewGuardianWithoutAnEmailGetsAClearInstruction() {
        var response = validate("Asha Rao,8,A,,,,,,Ramesh Rao,Father,9876543210,\n");

        assertThat(response.errorRows()).isEqualTo(1);
        assertThat(savedErrors()).anySatisfy(e -> {
            assertThat(e.getErrorCode()).isEqualTo("GUARDIAN_EMAIL_REQUIRED");
            assertThat(e.getErrorMessage()).contains("needs an email");
        });
    }

    @Test
    void anExistingGuardianNeedsNoEmail() {
        UserAccount existing = mock(UserAccount.class);
        when(existing.getStatus()).thenReturn(com.edu360.api.identity.UserAccountStatus.ACTIVE);
        when(accounts.findByIdTenantIdAndMobileAndUserType(tenantId, "+919876543210", UserType.GUARDIAN))
                .thenReturn(Optional.of(existing));

        var response = validate("Asha Rao,8,A,,,,,,Ramesh Rao,Father,9876543210,\n");

        assertThat(response.validRows()).isEqualTo(1);
    }

    @Test
    void aBadMobileNumberIsExplainedWithAnExample() {
        var response = validate("Asha Rao,8,A,,,,,,Ramesh Rao,Father,12345,r@example.com\n");

        assertThat(response.errorRows()).isEqualTo(1);
        assertThat(savedErrors()).anySatisfy(e -> assertThat(e.getErrorMessage()).contains("9876543210"));
    }

    @Test
    void normalisesTenDigitMobilesToIndiaAndKeepsFullNumbers() {
        assertThat(UserBulkUploadService.normalizeMobile("98765 43210")).isEqualTo("+919876543210");
        assertThat(UserBulkUploadService.normalizeMobile("+14155550123")).isEqualTo("+14155550123");
        assertThat(UserBulkUploadService.normalizeMobile("12345")).isNull();
    }
}
