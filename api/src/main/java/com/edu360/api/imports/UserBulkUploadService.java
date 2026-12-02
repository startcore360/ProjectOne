package com.edu360.api.imports;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.annotation.Propagation;

import com.edu360.api.audit.AuditEventType;
import com.edu360.api.audit.AuditLogService;
import com.edu360.api.exception.BusinessRuleViolationException;
import com.edu360.api.exception.ResourceNotFoundException;
import com.edu360.api.files.FileObject;
import com.edu360.api.files.FileObjectId;
import com.edu360.api.files.FileObjectRepository;
import com.edu360.api.files.FileScanner;
import com.edu360.api.files.LocalFileStorage;
import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.identity.StudentCreateRequest;
import com.edu360.api.identity.StudentProfileResponse;
import com.edu360.api.identity.UserAccountRepository;
import com.edu360.api.identity.UserType;
import com.edu360.api.institution.InstitutionRepository;
import com.edu360.api.imports.dto.ImportJobResponse;
import com.edu360.api.imports.dto.ImportRowErrorResponse;
import com.edu360.api.imports.dto.ImportTemplateResponse;
import com.edu360.api.imports.dto.StartImportRequest;
import com.edu360.api.imports.dto.UserImportRequest;
import com.edu360.api.rbac.PermissionEvaluatorService;
import com.edu360.api.rbac.RbacPrincipal;
import com.edu360.api.rbac.RbacScope;
import com.edu360.api.rbac.RbacTarget;
import com.edu360.api.rbac.dto.CreateUserRequest;
import com.edu360.api.rbac.dto.CreateUserResponse;

import lombok.RequiredArgsConstructor;

/**
 * Service managing user bulk imports from CSV files (Story #10 / USER_BULK_UPLOAD):
 * - Enforces Rule MD-27: Whole file checked first; user imports clean file or good rows only.
 * - Enforces DPDP Act 2023 & UIDAI Circular [R2-34]: Masked 4-digit national ID only.
 * - Emits USER_BULK_UPLOADED audit log on completion.
 */
@Service
@RequiredArgsConstructor
public class UserBulkUploadService {

    private static final Logger log = LoggerFactory.getLogger(UserBulkUploadService.class);

    private static final Pattern EMAIL_PATTERN = Pattern.compile("^[A-Za-z0-9+_.-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$");
    private static final Pattern PHONE_PATTERN = Pattern.compile("^\\+?[0-9]{10,15}$");
    private static final Pattern FOUR_DIGIT_PATTERN = Pattern.compile("^\\d{4}$");
    private static final Pattern TWELVE_DIGIT_PATTERN = Pattern.compile("^\\d{12}$");

    private final ImportJobRepository importJobRepository;
    private final ImportRowErrorRepository importRowErrorRepository;
    private final FileObjectRepository fileObjectRepository;
    private final LocalFileStorage localFileStorage;
    private final PermissionEvaluatorService permissionEvaluatorService;
    private final UserAccountRepository userAccountRepository;
    private final UserBulkImportRowService rowService;
    private final AuditLogService auditLogService;
    private final StudentImportResolver studentImportResolver;
    private final com.edu360.api.identity.StudentProfileRepository studentProfileRepository;
    private final com.edu360.api.institution.InstitutionIdFormatService idFormatService;
    private final InstitutionRepository institutionRepository;
    private final StudentCredentialHandoff studentCredentialHandoff;

    @Autowired(required = false)
    private SignInSheetService signInSheetService;

    @Autowired(required = false)
    private FileScanner fileScanner;

    /** Import kind for the owner-friendly "students and their guardians" file (names, not ids). */
    public static final String KIND_STUDENT_FAMILIES = "STUDENT_FAMILIES";

    /**
     * Downloads CSV template for user bulk uploads (Rule MD-26).
     */
    public ImportTemplateResponse getImportTemplate(String kind) {
        String effectiveKind = kind != null ? kind.toUpperCase() : "USERS";
        List<String> headers;
        List<List<String>> sampleRows;
        if (KIND_STUDENT_FAMILIES.equals(effectiveKind)
                || "STUDENT_FAMILIES_SCHOOL".equals(effectiveKind)) {
            headers = List.of("studentName", "className", "sectionName", "academicYear", "dateOfBirth",
                    "admissionDate", "rollNumber", "admissionNumber",
                    "guardian1Name", "guardian1Relation", "guardian1Mobile", "guardian1Email",
                    "guardian2Name", "guardian2Relation", "guardian2Mobile", "guardian2Email",
                    "gender", "bloodGroup", "allergies", "medicalNote", "category", "quota",
                    "previousInstitution", "addressLine1", "addressLine2", "city", "stateRegion",
                    "postalCode", "countryCode", "emergencyContactName", "emergencyContactMobile",
                    "emergencyContactRelationship");
            sampleRows = List.of(List.of("Asha Rao", "8", "A", "", "2014-05-12", "2026-06-01", "12", "",
                    "Ramesh Rao", "Father", "9876543210", "ramesh.rao@example.com",
                    "Meera Rao", "Mother", "9876543211", "meera.rao@example.com",
                    "", "", "", "", "", "", "", "", "", "", "", "", "", "", "", ""));
        } else if ("STUDENT_FAMILIES_COLLEGE".equals(effectiveKind)) {
            headers = List.of("studentName", "programName", "programYear", "semester", "sectionName",
                    "academicYear", "dateOfBirth", "admissionDate", "rollNumber", "admissionNumber",
                    "guardian1Name", "guardian1Relation", "guardian1Mobile", "guardian1Email",
                    "guardian2Name", "guardian2Relation", "guardian2Mobile", "guardian2Email",
                    "gender", "bloodGroup", "allergies", "medicalNote", "category", "quota",
                    "previousInstitution", "addressLine1", "addressLine2", "city", "stateRegion",
                    "postalCode", "countryCode", "emergencyContactName", "emergencyContactMobile",
                    "emergencyContactRelationship");
            sampleRows = List.of(List.of("Asha Rao", "B.Tech Computer Science", "1", "1", "A", "",
                    "2007-05-12", "2026-06-01", "12", "", "Ramesh Rao", "Father",
                    "9876543210", "ramesh.rao@example.com", "Meera Rao", "Mother",
                    "9876543211", "meera.rao@example.com",
                    "", "", "", "", "", "", "", "", "", "", "", "", "", "", "", ""));
        } else if ("STUDENTS".equals(effectiveKind)) {
            headers = List.of("fullName", "userType", "institutionId", "sectionId", "academicSessionId",
                    "admissionDate", "dateOfBirth", "rollNumber", "createLogin");
            sampleRows = List.of(List.of("Asha Rao", "STUDENT", "", "SECTION_UUID", "SESSION_UUID",
                    "2026-06-01", "", "R-01", ""));
        } else {
            headers = List.of("email", "fullName", "userType", "mobile", "nationalIdLast4", "roleCode", "institutionId");
            sampleRows = List.of(
                    List.of("john.doe@northbridge.edu.in", "John Doe", "STAFF", "+919876543210", "4821", "OFFICE_STAFF", ""),
                    List.of("priya.sharma@northbridge.edu.in", "Priya Sharma", "STAFF", "+919812345678", "9034", "TEACHER", "")
            );
        }
        String csvTemplate = String.join(",", headers) + "\n" +
                sampleRows.stream().map(row -> String.join(",", row)).collect(java.util.stream.Collectors.joining("\n")) + "\n";

        return new ImportTemplateResponse(
                effectiveKind,
                "user_bulk_upload_template.csv",
                headers,
                sampleRows,
                csvTemplate
        );
    }

    /** Selects the owner-friendly template from the institution's persisted type. */
    public ImportTemplateResponse getStudentFamilyTemplate(UUID tenantId, UUID institutionId) {
        var institution = institutionRepository.findByIdTenantIdAndIdInstitutionId(tenantId, institutionId)
                .orElseThrow(() -> new ResourceNotFoundException("The selected institution could not be found. Check the institution and ask your Tenant Admin if it is missing."));
        String kind = "COLLEGE".equalsIgnoreCase(institution.getInstitutionType())
                ? "STUDENT_FAMILIES_COLLEGE" : "STUDENT_FAMILIES_SCHOOL";
        return getImportTemplate(kind);
    }

    /**
     * Pre-validates the uploaded CSV file and creates a validated ImportJob with row errors (Rule MD-27).
     */
    @Transactional
    public ImportJobResponse createUserImport(RbacPrincipal principal, UUID tenantId, UserImportRequest request) {
        Objects.requireNonNull(principal, "principal is required");
        Objects.requireNonNull(tenantId, "tenantId is required");
        Objects.requireNonNull(request, "request is required");

        if (!principal.tenantId().equals(tenantId)) {
            throw new ResourceNotFoundException("Tenant not found or does not match authenticated context");
        }

        RbacScope actingScope = request.institutionId() != null
                ? RbacScope.institution(request.institutionId())
                : RbacScope.tenant();

        permissionEvaluatorService.authorize(
                principal,
                "USER_BULK_UPLOAD",
                actingScope,
                RbacTarget.NONE
        );

        UUID importJobId = UUID.randomUUID();
        UUID fileId = UUID.randomUUID();

        byte[] csvBytes = request.csvContent().getBytes(StandardCharsets.UTF_8);
        FileScanner.ScanResult scanResult = fileScanner == null
                ? FileScanner.ScanResult.PENDING : fileScanner.scan(csvBytes);
        if (scanResult == FileScanner.ScanResult.PENDING) {
            throw new BusinessRuleViolationException("FILE_SCAN_PENDING",
                    "Files are waiting for the virus check. The import has not started. Wait for the check and try again; contact your institution Admin if the message continues.");
        }
        if (scanResult == FileScanner.ScanResult.INFECTED) {
            throw new BusinessRuleViolationException("FILE_INFECTED",
                    "The file was blocked because the virus check found a threat. Do not upload it again; contact your institution Admin.");
        }
        String storageKey = localFileStorage.store(tenantId, fileId, new ByteArrayInputStream(csvBytes));

        // Save file_object metadata
        FileObject fileObject = FileObject.builder()
                .id(new FileObjectId(tenantId, fileId))
                .institutionId(request.institutionId())
                .purpose("IMPORT_SOURCE")
                .storageKey(storageKey)
                .originalFilename("user_import.csv")
                .contentType("text/csv")
                .sizeBytes(csvBytes.length)
                .sha256("sha256-placeholder")
                .scanStatus("CLEAN")
                .status("ACTIVE")
                .uploadedBy(principal.userAccountId())
                .createdBy(principal.userAccountId())
                .updatedBy(principal.userAccountId())
                .build();
        fileObjectRepository.save(fileObject);

        // Parse and validate rows
        String[] lines = request.csvContent().split("\\r?\\n");
        if (lines.length < 2) {
            throw new BusinessRuleViolationException("EMPTY_IMPORT_FILE", "CSV file must contain a header row and at least one data row");
        }

        String[] headers = parseCsvLine(lines[0]);
        Map<String, Integer> headerMap = new HashMap<>();
        for (int i = 0; i < headers.length; i++) {
            headerMap.put(headers[i].trim().toLowerCase().replaceAll("[_\\s]+", ""), i);
        }

        List<ImportRowError> errorList = new ArrayList<>();
        Set<String> seenEmailsInFile = new HashSet<>();
        Set<String> seenAdmissionNumbers = new HashSet<>();
        Map<String, Boolean> guardiansInFile = new HashMap<>(); // mobile -> a row of this file gives an email
        int validRows = 0;

        for (int lineIdx = 1; lineIdx < lines.length; lineIdx++) {
            String line = lines[lineIdx].trim();
            if (line.isEmpty()) {
                continue;
            }

            int rowNumber = lineIdx + 1;
            String[] cells = parseCsvLine(line);

            String email = getCell(cells, headerMap, "email");
            String fullName = getCell(cells, headerMap, "fullname");
            if (fullName == null) fullName = getCell(cells, headerMap, "name");
            boolean familyImport = isStudentFamilyImport(request.importKind());
            if (fullName == null && familyImport) fullName = getCell(cells, headerMap, "studentname");
            String userType = getCell(cells, headerMap, "usertype");
            if (userType == null) userType = getCell(cells, headerMap, "type");
            if (userType == null && familyImport) userType = "STUDENT"; // every row of this file is a student
            String mobile = getCell(cells, headerMap, "mobile");
            if (mobile == null) mobile = getCell(cells, headerMap, "phone");
            String nationalIdLast4 = getCell(cells, headerMap, "nationalidlast4");
            if (nationalIdLast4 == null) nationalIdLast4 = getCell(cells, headerMap, "nationalid");
            if (nationalIdLast4 == null) nationalIdLast4 = getCell(cells, headerMap, "aadhaar");

            List<RowValidationError> rowErrors = new ArrayList<>();
            String normalizedType = userType == null ? "" : userType.trim().toUpperCase();
            boolean studentRow = "STUDENT".equals(normalizedType);
            boolean studentImport = familyImport || "STUDENTS".equalsIgnoreCase(request.importKind());

            // 1. Email validation (student accounts use the generated student code, not an email username).
            if (!studentRow && (email == null || email.isBlank())) {
                rowErrors.add(new RowValidationError("email", "REQUIRED_FIELD", "Email is required"));
            } else if (!studentRow && email != null && !email.isBlank()) {
                String normalizedEmail = email.toLowerCase().trim();
                if (!EMAIL_PATTERN.matcher(normalizedEmail).matches()) {
                    rowErrors.add(new RowValidationError("email", "INVALID_EMAIL_FORMAT", "Invalid email address format"));
                } else if (!seenEmailsInFile.add(normalizedEmail)) {
                    rowErrors.add(new RowValidationError("email", "DUPLICATE_RESOURCE", "Duplicate email found in CSV file"));
                } else if (userAccountRepository.existsByIdTenantIdAndEmail(tenantId, normalizedEmail)) {
                    rowErrors.add(new RowValidationError("email", "DUPLICATE_RESOURCE", "User with email '" + normalizedEmail + "' already exists in this tenant"));
                }
            }

            // 2. Full name validation
            if (fullName == null || fullName.isBlank()) {
                rowErrors.add(new RowValidationError("fullName", "REQUIRED_FIELD", "Full name is required"));
            } else if (fullName.trim().length() < 2 || fullName.trim().length() > 100) {
                rowErrors.add(new RowValidationError("fullName", "INVALID_FIELD_LENGTH", "Full name must be between 2 and 100 characters"));
            }

            // 3. User type validation
            if (userType == null || userType.isBlank()) {
                rowErrors.add(new RowValidationError("userType", "REQUIRED_FIELD", "User type is required"));
            } else {
                if ("FACULTY".equals(normalizedType) || "TEACHER".equals(normalizedType)) {
                    // Mapped to STAFF
                } else {
                    try {
                        UserType.valueOf(normalizedType);
                    } catch (IllegalArgumentException ex) {
                        rowErrors.add(new RowValidationError("userType", "INVALID_USER_TYPE", "User type must be STAFF, FACULTY, STUDENT, or GUARDIAN"));
                    }
                }
            }

            if (studentImport && !studentRow) {
                rowErrors.add(new RowValidationError("userType", "INVALID_USER_TYPE",
                        "The STUDENTS import template accepts STUDENT rows only."));
            }
            if (studentRow && familyImport) {
                validateFamilyRow(tenantId, request.institutionId(), cells, headerMap,
                        seenAdmissionNumbers, guardiansInFile, rowErrors);
            } else if (studentRow) {
                String rowInstitution = getCell(cells, headerMap, "institutionid");
                String sectionValue = getCell(cells, headerMap, "sectionid");
                String sessionValue = getCell(cells, headerMap, "academicsessionid");
                String admissionValue = getCell(cells, headerMap, "admissiondate");
                String dobValue = getCell(cells, headerMap, "dateofbirth");
                String rollValue = getCell(cells, headerMap, "rollnumber");
                String loginValue = getCell(cells, headerMap, "createlogin");

                if ((rowInstitution == null || rowInstitution.isBlank()) && request.institutionId() == null) {
                    rowErrors.add(new RowValidationError("institutionId", "REQUIRED_FIELD",
                            "Institution ID is required for student enrolment."));
                } else if (rowInstitution != null && !rowInstitution.isBlank()) {
                    try { UUID.fromString(rowInstitution.trim()); }
                    catch (IllegalArgumentException ex) {
                        rowErrors.add(new RowValidationError("institutionId", "INVALID_UUID", "Institution ID must be a UUID."));
                    }
                }
                validateUuidCell(sectionValue, "sectionId", "Section ID", rowErrors);
                validateUuidCell(sessionValue, "academicSessionId", "Academic session ID", rowErrors);
                validateDateCell(admissionValue, "admissionDate", "Admission date", rowErrors);
                validateDateCell(dobValue, "dateOfBirth", "Date of birth", rowErrors);
                if (rollValue != null && rollValue.length() > 30) {
                    rowErrors.add(new RowValidationError("rollNumber", "INVALID_FIELD_LENGTH",
                            "Roll number must not exceed 30 characters. Shorten it and validate again; contact your Institution Admin if the correct limit is unclear."));
                }
                if (loginValue != null && !loginValue.isBlank()
                        && !List.of("TRUE", "FALSE").contains(loginValue.trim().toUpperCase())) {
                    rowErrors.add(new RowValidationError("createLogin", "INVALID_BOOLEAN",
                            "createLogin must be true or false."));
                }
            }

            // 4. Mobile validation (optional)
            if (mobile != null && !mobile.isBlank()) {
                if (!PHONE_PATTERN.matcher(mobile.trim()).matches()) {
                    rowErrors.add(new RowValidationError("mobile", "INVALID_PHONE_FORMAT", "Mobile number must be a valid 10-15 digit phone number (E.164)"));
                }
            }

            // 5. Statutory UIDAI / DPDP Act 2023 National ID check [R2-34]
            if (nationalIdLast4 != null && !nationalIdLast4.isBlank()) {
                String trimmedId = nationalIdLast4.trim().replaceAll("[\\s-]+", "");
                if (TWELVE_DIGIT_PATTERN.matcher(trimmedId).matches() || trimmedId.length() == 12) {
                    rowErrors.add(new RowValidationError(
                            "nationalIdLast4",
                            "UIDAI_MASKED_LAST4_REQUIRED",
                            "Aadhaar / National ID must be masked 4 digits only per UIDAI and DPDP Act 2023 [R2-34]. Plaintext 12-digit Aadhaar numbers are prohibited."
                    ));
                } else if (!FOUR_DIGIT_PATTERN.matcher(trimmedId).matches()) {
                    rowErrors.add(new RowValidationError(
                            "nationalIdLast4",
                            "INVALID_NATIONAL_ID_FORMAT",
                            "National ID must be exactly the last 4 digits."
                    ));
                }
            }

            if (!rowErrors.isEmpty()) {
                for (RowValidationError error : rowErrors) {
                    String maskedId = nationalIdLast4 != null && nationalIdLast4.length() > 4
                            ? "XXXX-XXXX-" + nationalIdLast4.substring(nationalIdLast4.length() - 4)
                            : nationalIdLast4;

                    String rowDataJson = String.format(
                            "{\"email\":\"%s\",\"fullName\":\"%s\",\"userType\":\"%s\",\"mobile\":\"%s\",\"nationalId\":\"%s\"}",
                            escapeJson(email), escapeJson(fullName), escapeJson(userType), escapeJson(mobile), escapeJson(maskedId)
                    );

                    ImportRowError err = ImportRowError.builder()
                            .id(new ImportRowErrorId(tenantId, UUID.randomUUID()))
                            .importJobId(importJobId)
                            .rowNumber(rowNumber)
                            .fieldName(error.fieldName())
                            .errorCode(error.errorCode())
                            .errorMessage(error.errorMessage())
                            .rowData(rowDataJson)
                            .createdAt(Instant.now())
                            .createdBy(principal.userAccountId())
                            .updatedAt(Instant.now())
                            .updatedBy(principal.userAccountId())
                            .rowVersion(1)
                            .build();

                    errorList.add(err);
                }
            } else {
                validRows++;
            }
        }

        ImportJob job = ImportJob.builder()
                .id(new ImportJobId(tenantId, importJobId))
                .institutionId(request.institutionId())
                .importKind(request.importKind() != null ? request.importKind() : "USERS")
                .uploadedBy(principal.userAccountId())
                .sourceFileId(fileId)
                .status("VALIDATED")
                .totalRows(validRows + errorList.size())
                .validRows(validRows)
                .errorRows(errorList.size())
                .createdAt(Instant.now())
                .createdBy(principal.userAccountId())
                .updatedAt(Instant.now())
                .updatedBy(principal.userAccountId())
                .rowVersion(1)
                .build();

        // The job must exist before the row errors that point at it: saving the errors first made the database
        // reject them (foreign key), which showed as a vague "record could not be found" for any file with a problem row.
        importJobRepository.saveAndFlush(job);
        if (!errorList.isEmpty()) {
            importRowErrorRepository.saveAll(errorList);
        }

        log.info("Validated import job {} in tenant {}: total={}, valid={}, errors={}",
                importJobId, tenantId, job.getTotalRows(), validRows, errorList.size());

        return ImportJobResponse.from(job);
    }

    /**
     * Retrieves status and counts of an import job.
     */
    @Transactional(readOnly = true)
    public ImportJobResponse getImportJob(RbacPrincipal principal, UUID tenantId, UUID importJobId) {
        verifyTenantAccess(principal, tenantId);

        ImportJob job = importJobRepository.findByIdTenantIdAndIdImportJobId(tenantId, importJobId)
                .orElseThrow(() -> new ResourceNotFoundException("This import could not be found in your tenant. It may have expired or you may not have access. Refresh the import list and retry, or contact your Institution Admin."));

        verifyJobAccess(principal, job);

        return ImportJobResponse.from(job);
    }

    /**
     * Lists row-level validation errors for an import job (Rule MD-27).
     */
    @Transactional(readOnly = true)
    public List<ImportRowErrorResponse> listImportErrors(RbacPrincipal principal, UUID tenantId, UUID importJobId) {
        verifyTenantAccess(principal, tenantId);

        ImportJob job = importJobRepository.findByIdTenantIdAndIdImportJobId(tenantId, importJobId)
                .orElseThrow(() -> new ResourceNotFoundException("This import could not be found in your tenant. It may have expired or you may not have access. Refresh the import list and retry, or contact your Institution Admin."));

        verifyJobAccess(principal, job);

        return importRowErrorRepository.findByIdTenantIdAndImportJobIdOrderByRowNumberAsc(tenantId, importJobId)
                .stream()
                .map(ImportRowErrorResponse::from)
                .toList();
    }

    private void verifyJobAccess(RbacPrincipal principal, ImportJob job) {
        if (principal != null && principal.userAccountId() != null && principal.userAccountId().equals(job.getUploadedBy())) {
            return;
        }
        RbacScope actingScope = job.getInstitutionId() != null
                ? RbacScope.institution(job.getInstitutionId())
                : RbacScope.tenant();
        permissionEvaluatorService.authorize(principal, "USER_BULK_UPLOAD", actingScope, RbacTarget.NONE);
    }

    /**
     * Starts execution of an import job under chosen mode (CLEAN_ONLY vs GOOD_ROWS_ONLY per Rule MD-27).
     */
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public ImportJobResponse startImport(RbacPrincipal principal, UUID tenantId, UUID importJobId, StartImportRequest request) {
        verifyTenantAccess(principal, tenantId);

        ImportJob job = importJobRepository.findByIdTenantIdAndIdImportJobId(tenantId, importJobId)
                .orElseThrow(() -> new ResourceNotFoundException("This import could not be found in your tenant. It may have expired or you may not have access. Refresh the import list and retry, or contact your Institution Admin."));

        RbacScope actingScope = job.getInstitutionId() != null
                ? RbacScope.institution(job.getInstitutionId())
                : RbacScope.tenant();

        permissionEvaluatorService.authorize(
                principal,
                "USER_BULK_UPLOAD",
                actingScope,
                RbacTarget.NONE
        );

        if ("COMPLETED".equals(job.getStatus())) {
            throw new BusinessRuleViolationException("IMPORT_ALREADY_COMPLETED", "This import has already completed and cannot be started again. Create a new import if you need to repeat it, or contact your Institution Admin if the result is incorrect.");
        }

        if (!"VALIDATED".equals(job.getStatus())) {
            throw new BusinessRuleViolationException("IMPORT_NOT_VALIDATED", "This import has not completed validation. Validate the CSV again, correct any reported rows, then retry; contact your Institution Admin if it remains blocked.");
        }

        // Rule MD-27: CLEAN_ONLY mode must have zero errors
        if ("CLEAN_ONLY".equalsIgnoreCase(request.importMode()) && job.getErrorRows() != null && job.getErrorRows() > 0) {
            throw new BusinessRuleViolationException(
                    "IMPORT_HAS_ERRORS",
                    "This import contains " + job.getErrorRows() + " invalid rows and CLEAN_ONLY mode does not allow errors. Correct the rows and validate again, or choose GOOD_ROWS_ONLY to import valid rows; contact your Institution Admin if it remains blocked."
            );
        }

        job.setImportMode(request.importMode().toUpperCase());
        job.setStatus("IMPORTING");
        job.setStartedAt(Instant.now());
        importJobRepository.save(job);

        // Read stored CSV bytes
        FileObject fileObj = fileObjectRepository.findById(new FileObjectId(tenantId, job.getSourceFileId()))
                .orElseThrow(() -> new ResourceNotFoundException("The CSV file for this import is no longer available. Upload the file again to create a new import, or contact EDU 360 support."));

        byte[] bytes = localFileStorage.read(fileObj.getStorageKey());
        String csvContent = new String(bytes, StandardCharsets.UTF_8);

        String[] lines = csvContent.split("\\r?\\n");
        String[] headers = parseCsvLine(lines[0]);
        Map<String, Integer> headerMap = new HashMap<>();
        for (int i = 0; i < headers.length; i++) {
            headerMap.put(headers[i].trim().toLowerCase().replaceAll("[_\\s]+", ""), i);
        }

        Set<Integer> errorRowNumbers = new HashSet<>();
        List<ImportRowError> errors = importRowErrorRepository.findByIdTenantIdAndImportJobIdOrderByRowNumberAsc(tenantId, importJobId);
        for (ImportRowError err : errors) {
            errorRowNumbers.add(err.getRowNumber());
        }

        int importedCount = 0;
        int runtimeErrorCount = 0;
        int initialErrorCount = job.getErrorRows() == null ? 0 : job.getErrorRows();
        List<SignInSheetEntry> signInSheetEntries = new ArrayList<>();
        List<StudentCredentialHandoff.StudentCredential> studentCredentials = new ArrayList<>();

        for (int lineIdx = 1; lineIdx < lines.length; lineIdx++) {
            int rowNumber = lineIdx + 1;
            if (errorRowNumbers.contains(rowNumber)) {
                continue; // Skip invalid row in GOOD_ROWS_ONLY mode
            }

            String line = lines[lineIdx].trim();
            if (line.isEmpty()) {
                continue;
            }

            String[] cells = parseCsvLine(line);
            String email = getCell(cells, headerMap, "email");
            String fullName = getCell(cells, headerMap, "fullname");
            if (fullName == null) fullName = getCell(cells, headerMap, "name");
            String userTypeStr = getCell(cells, headerMap, "usertype");
            if (userTypeStr == null) userTypeStr = getCell(cells, headerMap, "type");
            boolean familyImport = isStudentFamilyImport(job.getImportKind());
            if (userTypeStr == null && familyImport) userTypeStr = "STUDENT";
            if (fullName == null && familyImport) fullName = getCell(cells, headerMap, "studentname");
            String mobile = getCell(cells, headerMap, "mobile");
            if (mobile == null) mobile = getCell(cells, headerMap, "phone");
            String nationalIdLast4 = getCell(cells, headerMap, "nationalidlast4");
            if (nationalIdLast4 == null) nationalIdLast4 = getCell(cells, headerMap, "nationalid");
            if (nationalIdLast4 == null) nationalIdLast4 = getCell(cells, headerMap, "aadhaar");
            String roleCode = getCell(cells, headerMap, "rolecode");

            UUID instId = job.getInstitutionId();
            String rowInstIdStr = getCell(cells, headerMap, "institutionid");
            if (rowInstIdStr != null && !rowInstIdStr.isBlank()) {
                try {
                    instId = UUID.fromString(rowInstIdStr.trim());
                } catch (IllegalArgumentException ignored) {}
            }

            String normalizedUserType = userTypeStr.trim().toUpperCase();

            try {
                if ("STUDENT".equals(normalizedUserType) && familyImport) {
                    StudentProfileResponse createdStudent = importFamilyRow(principal, tenantId, instId, fullName, cells, headerMap);
                    addStudentCredential(studentCredentials, createdStudent);
                } else if ("STUDENT".equals(normalizedUserType)) {
                    String sectionValue = getCell(cells, headerMap, "sectionid");
                    String sessionValue = getCell(cells, headerMap, "academicsessionid");
                    String admissionValue = getCell(cells, headerMap, "admissiondate");
                    String dobValue = getCell(cells, headerMap, "dateofbirth");
                    String rollValue = getCell(cells, headerMap, "rollnumber");
                    String loginValue = getCell(cells, headerMap, "createlogin");
                    Boolean createLogin = loginValue == null || loginValue.isBlank()
                            ? null : Boolean.valueOf(loginValue.trim());
                    StudentCreateRequest studentRequest = new StudentCreateRequest(
                            instId,
                            fullName.trim(),
                            parseOptionalDate(dobValue),
                            parseOptionalDate(admissionValue),
                            UUID.fromString(sectionValue.trim()),
                            UUID.fromString(sessionValue.trim()),
                            createLogin,
                            rollValue == null || rollValue.isBlank() ? null : rollValue.trim());
                    TenantPrincipal importActor = new TenantPrincipal(principal.tenantId(),
                            principal.userAccountId(), UserType.STAFF, "Bulk student import", false);
                    StudentProfileResponse createdStudent = rowService.createStudent(importActor, studentRequest);
                    addStudentCredential(studentCredentials, createdStudent);
                } else {
                    UserType userType = ("FACULTY".equals(normalizedUserType) || "TEACHER".equals(normalizedUserType))
                            ? UserType.STAFF : UserType.valueOf(normalizedUserType);
                    CreateUserRequest createReq = new CreateUserRequest(
                            userType,
                            fullName.trim(),
                            email.trim(),
                            mobile != null && !mobile.isBlank() ? mobile.trim() : null,
                            nationalIdLast4 != null && !nationalIdLast4.isBlank() ? nationalIdLast4.trim() : null,
                            roleCode != null && !roleCode.isBlank() ? roleCode.trim() : null,
                            instId != null ? com.edu360.api.rbac.ScopeType.INSTITUTION : com.edu360.api.rbac.ScopeType.TENANT,
                            instId,
                            null
                    );
                    CreateUserResponse createdUser = rowService.createUserWithCredentials(principal, createReq);
                    if (createdUser.temporaryPassword() != null && !createdUser.temporaryPassword().isBlank()) {
                        signInSheetEntries.add(new SignInSheetEntry(createdUser.displayName(),
                                roleCode == null || roleCode.isBlank() ? userType.name() : roleCode.trim(),
                                createdUser.email(), createdUser.temporaryPassword()));
                    }
                }
                importedCount++;
            } catch (Exception ex) {
                runtimeErrorCount++;
                String errorCode = ex instanceof com.edu360.api.exception.BusinessRuleViolationException rule
                        ? rule.getErrorCode() : "IMPORT_ROW_FAILED";
                ImportRowError runtimeError = ImportRowError.builder()
                        .id(new ImportRowErrorId(tenantId, UUID.randomUUID()))
                        .importJobId(importJobId)
                        .rowNumber(rowNumber)
                        .fieldName("row")
                        .errorCode(errorCode)
                        .errorMessage(rowFailureMessage(ex))
                        .rowData("{}")
                        .createdAt(Instant.now())
                        .createdBy(principal.userAccountId())
                        .updatedAt(Instant.now())
                        .updatedBy(principal.userAccountId())
                        .build();
                importRowErrorRepository.save(runtimeError);
                log.warn("Failed to provision imported user row {} ({})", rowNumber, errorCode);
            }
            job.setValidRows(importedCount);
            job.setErrorRows(initialErrorCount + runtimeErrorCount);
            job.setUpdatedAt(Instant.now());
            job.setUpdatedBy(principal.userAccountId());
            importJobRepository.save(job);
        }

        job.setValidRows(importedCount);
        job.setErrorRows((job.getErrorRows() == null ? 0 : job.getErrorRows()) + runtimeErrorCount);
        job.setStatus("COMPLETED");
        job.setFinishedAt(Instant.now());
        job.setUpdatedAt(Instant.now());
        job.setUpdatedBy(principal.userAccountId());
        importJobRepository.save(job);
        studentCredentialHandoff.publishCreatedStudentCredentials(importJobId, studentCredentials);
        if (signInSheetService != null) {
            signInSheetService.prepare(principal, tenantId, job, signInSheetEntries);
        }

        // Audit log
        auditLogService.record(
                AuditEventType.USER_BULK_UPLOADED,
                null,
                principal.userAccountId().toString(),
                null,
                String.format("Imported %d users in mode %s [Rule MD-27]", importedCount, job.getImportMode())
        );

        log.info("Import job {} completed in tenant {}: imported {} users under mode {}",
                importJobId, tenantId, importedCount, job.getImportMode());

        return ImportJobResponse.from(job, signInSheetService != null && !signInSheetEntries.isEmpty());
    }

    private void verifyTenantAccess(RbacPrincipal principal, UUID tenantId) {
        if (!principal.tenantId().equals(tenantId)) {
            throw new ResourceNotFoundException("Tenant not found or does not match authenticated context");
        }
    }

    /** Rule messages are written for people, so show them. Anything unexpected stays generic. */
    private String rowFailureMessage(Exception ex) {
        if (ex instanceof BusinessRuleViolationException
                || ex instanceof com.edu360.api.exception.DuplicateResourceException
                || ex instanceof StudentImportResolver.PlacementException) {
            return ex.getMessage();
        }
        return "We could not add this row because of a problem on our side, not because of your data. Nothing was saved for this row. Try this row again in a few minutes. If it keeps failing, contact EDU 360 support from the Support page and tell them the row number and the time.";
    }

    /** "9876543210" becomes "+919876543210"; a full "+" number is kept. Returns null when it is not a phone number. */
    static String normalizeMobile(String raw) {
        if (raw == null) return null;
        String digits = raw.trim().replaceAll("[\\s()-]", "");
        if (digits.matches("^[6-9][0-9]{9}$")) return "+91" + digits;
        if (digits.matches("^\\+[1-9][0-9]{7,14}$")) return digits;
        return null;
    }

    /**
     * Checks one row of the "students and guardians" file the way a registrar would: the class and
     * section exist, the admission number is free (or can be generated), and a guardian can sign in.
     */
    private void validateFamilyRow(UUID tenantId, UUID institutionId, String[] cells, Map<String, Integer> headerMap,
            Set<String> seenAdmissionNumbers, Map<String, Boolean> guardiansInFile, List<RowValidationError> errors) {
        if (institutionId == null) {
            errors.add(new RowValidationError("institutionId", "REQUIRED_FIELD",
                    "Choose the institution before importing students; the institution determines the School or College placement rules. If the institution is missing, contact your Tenant Admin."));
            return;
        }
        boolean college = institutionRepository.findByIdTenantIdAndIdInstitutionId(tenantId, institutionId)
                .map(i -> "COLLEGE".equalsIgnoreCase(i.getInstitutionType())).orElse(false);
        try {
            if (college) {
                studentImportResolver.resolveCollege(tenantId, institutionId,
                        getCell(cells, headerMap, "programname"), getCell(cells, headerMap, "programyear"),
                        getCell(cells, headerMap, "semester"), getCell(cells, headerMap, "sectionname"),
                        getCell(cells, headerMap, "academicyear"));
            } else {
                studentImportResolver.resolve(tenantId, institutionId, getCell(cells, headerMap, "classname"),
                        getCell(cells, headerMap, "sectionname"), getCell(cells, headerMap, "academicyear"));
            }
        } catch (StudentImportResolver.PlacementException ex) {
            errors.add(new RowValidationError(college ? "programName" : "sectionName", "SECTION_NOT_FOUND", ex.getMessage()));
        }
        validateDateCell(getCell(cells, headerMap, "admissiondate"), "admissionDate", "Admission date", errors);
        validateDateCell(getCell(cells, headerMap, "dateofbirth"), "dateOfBirth", "Date of birth", errors);
        String roll = getCell(cells, headerMap, "rollnumber");
        if (roll != null && roll.length() > 30) {
            errors.add(new RowValidationError("rollNumber", "INVALID_FIELD_LENGTH", "Roll number must not exceed 30 characters."));
        }
        String admissionNumber = getCell(cells, headerMap, "admissionnumber");
        if (admissionNumber != null) {
            if (admissionNumber.length() > 40) {
                errors.add(new RowValidationError("admissionNumber", "INVALID_FIELD_LENGTH",
                        "This admission number is too long (maximum 40 characters). Shorten it, or leave the cell empty and we will generate one; contact your Institution Admin if you need help."));
            } else if (!seenAdmissionNumbers.add(admissionNumber.toLowerCase())) {
                errors.add(new RowValidationError("admissionNumber", "DUPLICATE_RESOURCE",
                        "Admission number is repeated in this file. Give each student a different number, or clear the cell to generate one; contact your Institution Admin if you need help."));
            } else if (studentProfileRepository.existsByTenantIdAndStudentCode(tenantId, admissionNumber)) {
                errors.add(new RowValidationError("admissionNumber", "DUPLICATE_RESOURCE",
                        "This admission number already belongs to another student. Check it or clear the cell to generate a new one; contact your Institution Admin if you need help."));
            }
        } else if (!idFormatService.hasStudentFormat(tenantId, institutionId)) {
            errors.add(new RowValidationError("admissionNumber", "STUDENT_ID_FORMAT_NOT_SET",
                    "This row has no admission number and this institution has no admission number format. Enter the number or ask your Admin to set the Student ID format in Institution settings."));
        }
        validateOptionalLength(cells, headerMap, "bloodgroup", "bloodGroup", 40, errors);
        validateOptionalLength(cells, headerMap, "allergies", "allergies", 2000, errors);
        validateOptionalLength(cells, headerMap, "medicalnote", "medicalNote", 4000, errors);
        validateOptionalLength(cells, headerMap, "category", "category", 80, errors);
        validateOptionalLength(cells, headerMap, "quota", "quota", 80, errors);
        validateOptionalLength(cells, headerMap, "previousinstitution", "previousInstitution", 200, errors);
        validateOptionalLength(cells, headerMap, "addressline1", "addressLine1", 250, errors);
        validateOptionalLength(cells, headerMap, "addressline2", "addressLine2", 250, errors);
        validateOptionalLength(cells, headerMap, "city", "city", 100, errors);
        validateOptionalLength(cells, headerMap, "stateregion", "stateRegion", 100, errors);
        validateOptionalLength(cells, headerMap, "postalcode", "postalCode", 20, errors);
        validateOptionalLength(cells, headerMap, "emergencycontactname", "emergencyContactName", 150, errors);
        validateOptionalLength(cells, headerMap, "emergencycontactrelationship", "emergencyContactRelationship", 60, errors);
        String gender = getCell(cells, headerMap, "gender");
        if (gender != null && !List.of("FEMALE", "MALE", "NON_BINARY", "UNDISCLOSED").contains(gender.toUpperCase())) {
            errors.add(new RowValidationError("gender", "INVALID_VALUE", "Use FEMALE, MALE, NON_BINARY or UNDISCLOSED, or leave gender blank; contact your Institution Admin if you need help."));
        }
        String countryCode = getCell(cells, headerMap, "countrycode");
        if (countryCode != null && !countryCode.matches("(?i)^[A-Z]{2}$")) {
            errors.add(new RowValidationError("countryCode", "INVALID_VALUE", "Country code must be a two-letter ISO code, for example IN. Correct the value or contact your Institution Admin."));
        }
        String emergencyName = getCell(cells, headerMap, "emergencycontactname");
        String emergencyMobile = getCell(cells, headerMap, "emergencycontactmobile");
        if ((emergencyName == null) != (emergencyMobile == null)) {
            errors.add(new RowValidationError("emergencyContactName", "EMERGENCY_CONTACT_INCOMPLETE",
                    "Emergency contact name and mobile must be provided together. Complete both fields or leave both blank; contact your Institution Admin if you need help."));
        }
        if (emergencyMobile != null && normalizeMobile(emergencyMobile) == null) {
            errors.add(new RowValidationError("emergencyContactMobile", "INVALID_PHONE_FORMAT", "Emergency contact mobile must be a valid 10-digit or international number. Correct it or contact your Institution Admin."));
        }
        validateGuardianSlot(tenantId, cells, headerMap, "guardian1", guardiansInFile, errors);
        validateGuardianSlot(tenantId, cells, headerMap, "guardian2", guardiansInFile, errors);
        // Legacy single-guardian files remain accepted during migration.
        if (getCell(cells, headerMap, "guardian1mobile") == null
                && getCell(cells, headerMap, "guardian2mobile") == null
                && getCell(cells, headerMap, "guardianmobile") != null) {
            validateGuardianSlot(tenantId, cells, headerMap, "guardian", guardiansInFile, errors);
        }
    }

    private void validateOptionalLength(String[] cells, Map<String, Integer> headerMap,
            String key, String field, int max, List<RowValidationError> errors) {
        String value = getCell(cells, headerMap, key);
        if (value != null && value.length() > max) {
            errors.add(new RowValidationError(field, "INVALID_FIELD_LENGTH",
                    field + " must not exceed " + max + " characters. Shorten the value or leave it blank; contact your Institution Admin if you need help."));
        }
    }

    private void validateGuardianSlot(UUID tenantId, String[] cells, Map<String, Integer> headerMap,
            String prefix, Map<String, Boolean> guardiansInFile, List<RowValidationError> errors) {
        String name = getCell(cells, headerMap, prefix + "name");
        String mobileRaw = getCell(cells, headerMap, prefix + "mobile");
        String email = getCell(cells, headerMap, prefix + "email");
        boolean any = name != null || mobileRaw != null || email != null;
        if (!any) return;
        String label = prefix.equals("guardian") ? "Guardian" : prefix.equals("guardian1") ? "Guardian 1" : "Guardian 2";
        if (name == null) errors.add(new RowValidationError(prefix + "Name", "REQUIRED_FIELD",
                label + " name is missing. Add the name or clear this guardian's other columns; contact your Institution Admin if you need help."));
        String mobile = normalizeMobile(mobileRaw);
        if (mobileRaw == null) {
            errors.add(new RowValidationError(prefix + "Mobile", "REQUIRED_FIELD",
                    label + " mobile is required. Add a mobile number or clear this guardian's columns; contact your Institution Admin if you need help."));
            return;
        }
        if (mobile == null) {
            errors.add(new RowValidationError(prefix + "Mobile", "INVALID_PHONE_FORMAT",
                    label + " mobile must be a valid 10-digit number (for example 9876543210) or full international number. Correct it or contact your Institution Admin."));
            return;
        }
        if (email != null && !EMAIL_PATTERN.matcher(email.toLowerCase()).matches()) {
            errors.add(new RowValidationError(prefix + "Email", "INVALID_EMAIL_FORMAT",
                    label + " email is invalid. Correct it or leave it empty if this guardian already exists; contact your Institution Admin if you need help."));
            return;
        }
        boolean accountExists = userAccountRepository
                .findByIdTenantIdAndMobileAndUserType(tenantId, mobile, UserType.GUARDIAN)
                .filter(a -> a.getStatus() != com.edu360.api.identity.UserAccountStatus.DEACTIVATED).isPresent();
        boolean createdEarlier = Boolean.TRUE.equals(guardiansInFile.get(mobile));
        if (!accountExists && !createdEarlier) {
            if (email == null) {
                errors.add(new RowValidationError(prefix + "Email", "GUARDIAN_EMAIL_REQUIRED",
                        label + " is new and needs an email address. Add it here or on an earlier row with the same mobile; contact your Institution Admin if you need help."));
            } else if (userAccountRepository.existsByIdTenantIdAndEmail(tenantId, email.toLowerCase())) {
                errors.add(new RowValidationError(prefix + "Email", "DUPLICATE_RESOURCE",
                        label + " email already belongs to another user. Check the address or ask your Institution Admin to review the account."));
            } else {
                guardiansInFile.put(mobile, Boolean.TRUE);
            }
        }
    }

    private boolean isStudentFamilyImport(String kind) {
        return kind != null && kind.toUpperCase().startsWith("STUDENT_FAMILIES");
    }

    private void addStudentCredential(List<StudentCredentialHandoff.StudentCredential> credentials,
            StudentProfileResponse student) {
        if (student != null && student.temporaryPassword() != null && !student.temporaryPassword().isBlank()) {
            credentials.add(new StudentCredentialHandoff.StudentCredential(
                    student.fullName(), student.studentCode(), student.temporaryPassword()));
        }
    }

    /** Creates one student, enrols them, and links the guardian, all in one transaction. */
    private StudentProfileResponse importFamilyRow(RbacPrincipal principal, UUID tenantId, UUID institutionId,
            String fullName, String[] cells, Map<String, Integer> headerMap) {
        boolean college = institutionRepository.findByIdTenantIdAndIdInstitutionId(tenantId, institutionId)
                .map(i -> "COLLEGE".equalsIgnoreCase(i.getInstitutionType())).orElse(false);
        StudentImportResolver.Placement placement = college
                ? studentImportResolver.resolveCollege(tenantId, institutionId,
                        getCell(cells, headerMap, "programname"), getCell(cells, headerMap, "programyear"),
                        getCell(cells, headerMap, "semester"), getCell(cells, headerMap, "sectionname"),
                        getCell(cells, headerMap, "academicyear"))
                : studentImportResolver.resolve(tenantId, institutionId,
                        getCell(cells, headerMap, "classname"), getCell(cells, headerMap, "sectionname"),
                        getCell(cells, headerMap, "academicyear"));
        StudentCreateRequest studentRequest = new StudentCreateRequest(
                institutionId, fullName.trim(),
                parseOptionalDate(getCell(cells, headerMap, "dateofbirth")),
                parseOptionalDate(getCell(cells, headerMap, "admissiondate")),
                placement.sectionId(), placement.academicSessionId(), null,
                getCell(cells, headerMap, "rollnumber"), getCell(cells, headerMap, "admissionnumber"),
                getCell(cells, headerMap, "gender"), getCell(cells, headerMap, "bloodgroup"),
                getCell(cells, headerMap, "allergies"), getCell(cells, headerMap, "medicalnote"),
                getCell(cells, headerMap, "category"), getCell(cells, headerMap, "quota"),
                getCell(cells, headerMap, "previousinstitution"), getCell(cells, headerMap, "addressline1"),
                getCell(cells, headerMap, "addressline2"), getCell(cells, headerMap, "city"),
                getCell(cells, headerMap, "stateregion"), getCell(cells, headerMap, "postalcode"),
                getCell(cells, headerMap, "countrycode"), getCell(cells, headerMap, "emergencycontactname"),
                normalizeMobile(getCell(cells, headerMap, "emergencycontactmobile")),
                getCell(cells, headerMap, "emergencycontactrelationship"));
        List<UserBulkImportRowService.GuardianRow> guardians = new ArrayList<>();
        addGuardianRow(guardians, cells, headerMap, "guardian1");
        addGuardianRow(guardians, cells, headerMap, "guardian2");
        if (guardians.isEmpty()) addGuardianRow(guardians, cells, headerMap, "guardian");
        TenantPrincipal importActor = new TenantPrincipal(principal.tenantId(),
                principal.userAccountId(), UserType.STAFF, "Bulk student import", false);
        return rowService.createStudentWithGuardians(importActor, studentRequest, guardians);
    }

    private void addGuardianRow(List<UserBulkImportRowService.GuardianRow> guardians, String[] cells,
            Map<String, Integer> headerMap, String prefix) {
        String mobile = normalizeMobile(getCell(cells, headerMap, prefix + "mobile"));
        if (mobile == null) return;
        String email = getCell(cells, headerMap, prefix + "email");
        guardians.add(new UserBulkImportRowService.GuardianRow(
                getCell(cells, headerMap, prefix + "name"), getCell(cells, headerMap, prefix + "relation"),
                mobile, email == null ? null : email.toLowerCase()));
    }

    private void validateUuidCell(String value, String field, String label, List<RowValidationError> errors) {
        if (value == null || value.isBlank()) {
            errors.add(new RowValidationError(field, "REQUIRED_FIELD", label + " is required for student enrolment."));
            return;
        }
        try {
            UUID.fromString(value.trim());
        } catch (IllegalArgumentException ex) {
            errors.add(new RowValidationError(field, "INVALID_UUID", label + " must be a UUID."));
        }
    }

    private void validateDateCell(String value, String field, String label, List<RowValidationError> errors) {
        if (value == null || value.isBlank()) return;
        try {
            LocalDate.parse(value.trim());
        } catch (DateTimeParseException ex) {
            errors.add(new RowValidationError(field, "INVALID_DATE", label + " must use YYYY-MM-DD. Correct the date and validate again; contact your Institution Admin if you need help."));
        }
    }

    private LocalDate parseOptionalDate(String value) {
        return value == null || value.isBlank() ? null : LocalDate.parse(value.trim());
    }

    private String[] parseCsvLine(String line) {
        List<String> tokens = new ArrayList<>();
        boolean inQuotes = false;
        StringBuilder sb = new StringBuilder();

        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (c == '"') {
                inQuotes = !inQuotes;
            } else if (c == ',' && !inQuotes) {
                tokens.add(sb.toString().trim());
                sb.setLength(0);
            } else {
                sb.append(c);
            }
        }
        tokens.add(sb.toString().trim());
        return tokens.toArray(new String[0]);
    }

    private String getCell(String[] cells, Map<String, Integer> headerMap, String key) {
        Integer idx = headerMap.get(key);
        if (idx == null || idx >= cells.length) {
            return null;
        }
        String val = cells[idx].trim();
        return val.isEmpty() ? null : val;
    }

    private String escapeJson(String s) {
        if (s == null) return "";
        return s.replace("\\", "\\\\").replace("\"", "\\\"");
    }

    private record RowValidationError(String fieldName, String errorCode, String errorMessage) {}
}
