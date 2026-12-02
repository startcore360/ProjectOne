package com.edu360.api.documents;

import java.io.ByteArrayInputStream;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;

import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.exception.BusinessRuleViolationException;
import com.edu360.api.exception.ResourceNotFoundException;
import com.edu360.api.files.FileObject;
import com.edu360.api.files.FileObjectId;
import com.edu360.api.files.FileObjectRepository;
import com.edu360.api.files.FileContentInspector;
import com.edu360.api.files.LocalFileStorage;
import com.edu360.api.identity.StudentProfile;
import com.edu360.api.identity.StudentProfileRepository;
import com.edu360.api.institution.InstitutionRepository;
import com.edu360.api.rbac.PermissionEvaluatorService;
import com.edu360.api.rbac.RbacPrincipal;
import com.edu360.api.rbac.RbacScope;
import com.edu360.api.rbac.RbacTarget;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class StudentDocumentService {
    private static final long MAX_FILE_BYTES = 10L * 1024 * 1024;
    private static final List<String> ALLOWED_TYPES = List.of("application/pdf", "image/jpeg", "image/png");
    private static final String SCAN_WAITING_MESSAGE = "The file is waiting for a security check. It cannot be verified yet. This is normal until the scanner is switched on. Contact EDU 360 support if it stays like this.";

    private final StudentDocumentRepository documents;
    private final StudentDocumentTypeRepository types;
    private final StudentProfileRepository students;
    private final FileObjectRepository files;
    private final LocalFileStorage storage;
    private final FileContentInspector inspector;
    private final FileScanner scanner;
    private final InstitutionRepository institutions;
    private final PermissionEvaluatorService permissions;
    private com.edu360.api.student.TeacherSectionAccess teacherAccess;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setTeacherAccess(com.edu360.api.student.TeacherSectionAccess teacherAccess) { this.teacherAccess = teacherAccess; }

    @Transactional
    public List<StudentDocumentResponse> list(UUID tenantId, TenantPrincipal actor, UUID studentId) {
        StudentProfile student = requireStudent(tenantId, studentId);
        authorize(actor, tenantId, student.getInstitutionId(), "STUDENT_SEARCH");
        if (teacherAccess != null && teacherAccess.isRestricted()) teacherAccess.requireStudent(tenantId, actor.userAccountId(), studentId);
        ensureStudentRows(tenantId, actor.userAccountId(), student);
        return documents.findByTenantIdAndInstitutionIdAndStudentProfileIdOrderByCreatedAtAsc(
                tenantId, student.getInstitutionId(), studentId).stream()
                .map(this::response).toList();
    }

    @Transactional
    public List<StudentDocumentTypeResponse> checklist(UUID tenantId, TenantPrincipal actor, UUID institutionId) {
        authorize(actor, tenantId, institutionId, "STUDENT_SEARCH");
        if (!types.existsByTenantIdAndInstitutionId(tenantId, institutionId)) {
            seedDefaults(tenantId, institutionId, actor.userAccountId());
        }
        return types.findByTenantIdAndInstitutionIdOrderByDisplayOrderAsc(tenantId, institutionId)
                .stream().map(StudentDocumentTypeResponse::from).toList();
    }

    @Transactional
    public StudentDocumentTypeResponse createChecklistType(UUID tenantId, TenantPrincipal actor,
            UUID institutionId, String code, String name, boolean required) {
        authorize(actor, tenantId, institutionId, "STUDENT_STATUS_CHANGE");
        String normalizedCode = code == null ? "" : code.trim().toUpperCase(java.util.Locale.ROOT);
        if (!normalizedCode.matches("^[A-Z][A-Z0-9_]{1,59}$")) {
            throw new BusinessRuleViolationException("DOCUMENT_TYPE_CODE_INVALID",
                    "Use a checklist code with 2–60 uppercase letters, numbers or underscores, starting with a letter. Contact your Institution Admin if you need help.");
        }
        if (name == null || name.isBlank() || name.trim().length() > 120) {
            throw new BusinessRuleViolationException("DOCUMENT_TYPE_NAME_INVALID",
                    "Enter a checklist name between 1 and 120 characters, then try again. Contact your Institution Admin if you need help.");
        }
        if (types.existsByTenantIdAndInstitutionIdAndDocumentCode(tenantId, institutionId, normalizedCode)) {
            throw new BusinessRuleViolationException("DOCUMENT_TYPE_DUPLICATE",
                    "This checklist code is already used by this institution. Choose another code or contact your Institution Admin.");
        }
        int order = types.findByTenantIdAndInstitutionIdAndActiveTrueOrderByDisplayOrderAsc(tenantId, institutionId)
                .stream().mapToInt(StudentDocumentType::getDisplayOrder).max().orElse(0) + 1;
        StudentDocumentType type = new StudentDocumentType();
        type.setStudentDocumentTypeId(UUID.randomUUID());
        type.setTenantId(tenantId);
        type.setInstitutionId(institutionId);
        type.setDocumentCode(normalizedCode);
        type.setDocumentName(name.trim());
        type.setRequired(required);
        type.setActive(true);
        type.setDisplayOrder(order);
        type.setCreatedBy(actor.userAccountId());
        type.setUpdatedBy(actor.userAccountId());
        return StudentDocumentTypeResponse.from(types.save(type));
    }

    @Transactional
    public StudentDocumentTypeResponse updateChecklistType(UUID tenantId, TenantPrincipal actor,
            UUID institutionId, UUID typeId, String name, boolean required, boolean active) {
        authorize(actor, tenantId, institutionId, "STUDENT_STATUS_CHANGE");
        StudentDocumentType type = types.findByTenantIdAndInstitutionIdAndStudentDocumentTypeId(
                tenantId, institutionId, typeId)
                .orElseThrow(() -> new ResourceNotFoundException("This checklist item is no longer available. Refresh the checklist and contact your Institution Admin if it remains missing."));
        if (name == null || name.isBlank() || name.trim().length() > 120) {
            throw new BusinessRuleViolationException("DOCUMENT_TYPE_NAME_INVALID",
                    "Enter a checklist name between 1 and 120 characters, then try again. Contact your Institution Admin if you need help.");
        }
        type.setDocumentName(name.trim());
        type.setRequired(required);
        type.setActive(active);
        type.setUpdatedBy(actor.userAccountId());
        return StudentDocumentTypeResponse.from(types.save(type));
    }

    @Transactional
    public StudentDocumentResponse upload(UUID tenantId, TenantPrincipal actor, UUID studentId,
            UUID documentTypeId, MultipartFile file) {
        StudentProfile student = requireStudent(tenantId, studentId);
        authorize(actor, tenantId, student.getInstitutionId(), "USER_CREATE");
        if (file == null || file.isEmpty()) throw new BusinessRuleViolationException("DOCUMENT_FILE_REQUIRED",
                "Choose a document file before uploading. If you need help, contact your Institution Admin.");
        if (file.getSize() > MAX_FILE_BYTES) {
            throw new BusinessRuleViolationException("DOCUMENT_FILE_INVALID",
                    "Use a PDF, JPEG or PNG file no larger than 10 MB. Choose another file and try again, or contact EDU 360 support.");
        }
        StudentDocumentType type = types.findByTenantIdAndInstitutionIdAndStudentDocumentTypeId(
                tenantId, student.getInstitutionId(), documentTypeId)
                .orElseThrow(() -> new ResourceNotFoundException("That document type is not available for this institution. Refresh the checklist or contact your Institution Admin."));
        java.util.Optional<StudentDocument> existingDocument = documents
                .findFirstByTenantIdAndInstitutionIdAndStudentProfileIdAndStudentDocumentTypeIdOrderByCreatedAtAsc(
                        tenantId, student.getInstitutionId(), studentId, type.getStudentDocumentTypeId());
        if (existingDocument.map(d -> "VERIFIED".equals(d.getStatus())).orElse(false)) {
            throw new BusinessRuleViolationException("DOCUMENT_ALREADY_VERIFIED",
                    "This document is already verified and cannot be replaced from this screen. Contact your Institution Admin if a correction is required.");
        }
        byte[] bytes;
        try { bytes = file.getBytes(); }
        catch (java.io.IOException ex) { throw new BusinessRuleViolationException("DOCUMENT_READ_FAILED",
                "We could not read this file. Choose it again and retry; contact EDU 360 support if the problem continues."); }
        String filename = safeFilename(file.getOriginalFilename());
        String contentType;
        try { contentType = inspector.inspect(filename, file.getContentType(), bytes); }
        catch (IllegalArgumentException ex) {
            throw new BusinessRuleViolationException("DOCUMENT_FILE_INVALID",
                    "The file content does not match a permitted PDF, JPEG or PNG file. Choose a valid file and retry; contact EDU 360 support if the problem continues.");
        }
        if (!ALLOWED_TYPES.contains(contentType)) {
            throw new BusinessRuleViolationException("DOCUMENT_FILE_INVALID",
                    "Use a PDF, JPEG or PNG file no larger than 10 MB. Choose another file and try again, or contact EDU 360 support.");
        }
        UUID fileId = UUID.randomUUID();
        String key = storage.store(tenantId, fileId, new ByteArrayInputStream(bytes));
        String scanStatus = "PENDING";
        FileScanner.Result scanResult;
        try { scanResult = scanner.scan(key, contentType, bytes.length); }
        catch (RuntimeException ex) { scanResult = FileScanner.Result.NOT_CONFIGURED; }
        if (scanResult == FileScanner.Result.CLEAN) scanStatus = "CLEAN";
        else if (scanResult == FileScanner.Result.INFECTED) scanStatus = "INFECTED";
        else if (scanResult == FileScanner.Result.SCAN_FAILED) scanStatus = "SCAN_FAILED";

        FileObject fileObject = FileObject.builder().id(new FileObjectId(tenantId, fileId))
                .institutionId(student.getInstitutionId()).purpose("STUDENT_DOCUMENT").storageKey(key)
                .originalFilename(filename)
                .contentType(contentType).sizeBytes(bytes.length).sha256(sha256(bytes))
                .scanStatus(scanStatus).status("INFECTED".equals(scanStatus) ? "QUARANTINED" : "ACTIVE").uploadedBy(actor.userAccountId())
                .createdBy(actor.userAccountId()).updatedBy(actor.userAccountId()).build();
        files.save(fileObject);

        StudentDocument document = existingDocument.orElseGet(() -> {
                    StudentDocument created = new StudentDocument();
                    created.setTenantId(tenantId);
                    created.setStudentDocumentId(UUID.randomUUID());
                    created.setInstitutionId(student.getInstitutionId());
                    created.setStudentProfileId(studentId);
                    created.setStudentDocumentTypeId(type.getStudentDocumentTypeId());
                    created.setCreatedBy(actor.userAccountId());
                    return created;
                });
        if (document.getFileId() != null) {
            files.findById(new FileObjectId(tenantId, document.getFileId())).ifPresent(previous -> {
                String previousStorageKey = previous.getStorageKey();
                previous.setStatus("DELETED");
                previous.setUpdatedBy(actor.userAccountId());
                files.save(previous);
                if (TransactionSynchronizationManager.isSynchronizationActive()) {
                    TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                        @Override public void afterCommit() { storage.delete(previousStorageKey); }
                    });
                }
            });
        }
        document.setFileId(fileId);
        document.setStatus("SUBMITTED");
        document.setRejectionReason(null);
        document.setScanStatus(scanStatus);
        document.setSeenInPerson(false);
        document.setSeenByName(null);
        document.setSeenAt(null);
        document.setVerifiedBy(null);
        document.setVerifiedAt(null);
        document.setUpdatedBy(actor.userAccountId());
        StudentDocument saved = documents.save(document);
        return response(saved);
    }

    /**
     * Internal scanner callback. A configured scanner calls this only after it has a terminal result.
     * NOT_CONFIGURED and PENDING never mutate the stored scan status.
     */
    @Transactional
    public void applyScannerResult(UUID tenantId, UUID fileId, FileScanner.Result result) {
        if (result == null || result == FileScanner.Result.NOT_CONFIGURED || result == FileScanner.Result.PENDING) return;
        FileObject file = files.findById(new FileObjectId(tenantId, fileId))
                .orElseThrow(() -> new ResourceNotFoundException("The scanned file is no longer available in this tenant."));
        String status = result.name();
        file.setScanStatus(status);
        file.setStatus(result == FileScanner.Result.INFECTED ? "QUARANTINED" : "ACTIVE");
        file.setUpdatedBy(file.getUploadedBy());
        files.save(file);
        for (StudentDocument document : documents.findByTenantIdAndFileId(tenantId, fileId)) {
            document.setScanStatus(status);
            document.setUpdatedBy(file.getUploadedBy());
            documents.save(document);
        }
    }

    @Transactional
    public StudentDocumentResponse markSeenInPerson(UUID tenantId, TenantPrincipal actor, UUID studentId,
            UUID documentId) {
        StudentProfile student = requireStudent(tenantId, studentId);
        authorize(actor, tenantId, student.getInstitutionId(), "STUDENT_STATUS_CHANGE");
        StudentDocument document = requireDocument(tenantId, student, documentId);
        if (document.getFileId() != null) {
            throw new BusinessRuleViolationException("DOCUMENT_FILE_ALREADY_ATTACHED",
                    "This checklist item already has a file. Use the security-check path for that file, or ask your Institution Admin to record a separate in-person document without an upload.");
        }
        document.setSeenInPerson(true);
        document.setSeenByName(actor.displayName());
        document.setSeenAt(Instant.now());
        document.setStatus("VERIFIED");
        document.setScanStatus(document.getFileId() == null ? "NOT_APPLICABLE" : document.getScanStatus());
        document.setVerifiedBy(actor.userAccountId());
        document.setVerifiedAt(Instant.now());
        document.setUpdatedBy(actor.userAccountId());
        return response(documents.save(document));
    }

    @Transactional
    public StudentDocumentResponse verify(UUID tenantId, TenantPrincipal actor, UUID studentId, UUID documentId) {
        StudentProfile student = requireStudent(tenantId, studentId);
        authorize(actor, tenantId, student.getInstitutionId(), "STUDENT_STATUS_CHANGE");
        StudentDocument document = requireDocument(tenantId, student, documentId);
        if (!document.isSeenInPerson() && (document.getFileId() == null || !"CLEAN".equals(document.getScanStatus()))) {
            throw new BusinessRuleViolationException("DOCUMENT_SCAN_PENDING", SCAN_WAITING_MESSAGE);
        }
        document.setStatus("VERIFIED");
        document.setVerifiedBy(actor.userAccountId());
        document.setVerifiedAt(Instant.now());
        document.setUpdatedBy(actor.userAccountId());
        return response(documents.save(document));
    }

    @Transactional
    public StudentDocumentResponse reject(UUID tenantId, TenantPrincipal actor, UUID studentId,
            UUID documentId, String reason) {
        StudentProfile student = requireStudent(tenantId, studentId);
        authorize(actor, tenantId, student.getInstitutionId(), "STUDENT_STATUS_CHANGE");
        if (reason == null || reason.isBlank() || reason.trim().length() > 500) {
            throw new BusinessRuleViolationException("DOCUMENT_REJECTION_REASON_REQUIRED",
                    "Enter a rejection reason of up to 500 characters, then try again. Contact your Institution Admin if you need help.");
        }
        StudentDocument document = requireDocument(tenantId, student, documentId);
        if ("VERIFIED".equals(document.getStatus())) {
            throw new BusinessRuleViolationException("DOCUMENT_ALREADY_VERIFIED",
                    "This document is already verified and cannot be rejected from this screen. Contact your Institution Admin if a correction is required.");
        }
        document.setStatus("REJECTED");
        document.setRejectionReason(reason.trim());
        document.setUpdatedBy(actor.userAccountId());
        return response(documents.save(document));
    }

    @Transactional
    public long pendingCount(UUID tenantId, TenantPrincipal actor, UUID institutionId) {
        authorize(actor, tenantId, institutionId, "STUDENT_SEARCH");
        if (!types.existsByTenantIdAndInstitutionId(tenantId, institutionId)) {
            seedDefaults(tenantId, institutionId, actor.userAccountId());
        }
        return documents.countPending(tenantId, institutionId);
    }

    private void ensureStudentRows(UUID tenantId, UUID actorId, StudentProfile student) {
        List<StudentDocument> existing = documents.findByTenantIdAndInstitutionIdAndStudentProfileIdOrderByCreatedAtAsc(
                tenantId, student.getInstitutionId(), student.getStudentProfileId());
        java.util.Set<UUID> existingTypes = existing.stream().map(StudentDocument::getStudentDocumentTypeId)
                .collect(java.util.stream.Collectors.toSet());
        List<StudentDocumentType> activeTypes = types.findByTenantIdAndInstitutionIdAndActiveTrueOrderByDisplayOrderAsc(
                tenantId, student.getInstitutionId());
        if (activeTypes.isEmpty() && !types.existsByTenantIdAndInstitutionId(tenantId, student.getInstitutionId())) {
            seedDefaults(tenantId, student.getInstitutionId(), actorId);
            activeTypes = types.findByTenantIdAndInstitutionIdAndActiveTrueOrderByDisplayOrderAsc(
                    tenantId, student.getInstitutionId());
        }
        for (StudentDocumentType type : activeTypes) {
            if (existingTypes.contains(type.getStudentDocumentTypeId())) continue;
            StudentDocument pending = new StudentDocument();
            pending.setTenantId(tenantId);
            pending.setStudentDocumentId(UUID.randomUUID());
            pending.setInstitutionId(student.getInstitutionId());
            pending.setStudentProfileId(student.getStudentProfileId());
            pending.setStudentDocumentTypeId(type.getStudentDocumentTypeId());
            pending.setStatus("PENDING");
            pending.setScanStatus("PENDING");
            pending.setSeenInPerson(false);
            pending.setCreatedBy(actorId);
            pending.setUpdatedBy(actorId);
            documents.save(pending);
        }
    }

    private void seedDefaults(UUID tenantId, UUID institutionId, UUID actorId) {
        boolean college = institutions.findByIdTenantIdAndIdInstitutionId(tenantId, institutionId)
                .map(i -> "COLLEGE".equalsIgnoreCase(i.getInstitutionType())).orElse(false);
        List<String[]> defaults = new java.util.ArrayList<>(List.of(
                new String[]{"BIRTH_CERTIFICATE", "Birth certificate"},
                new String[]{"TRANSFER_CERTIFICATE", "Previous-school transfer certificate"},
                new String[]{"ADDRESS_PROOF", "Address proof"},
                new String[]{"PHOTO", "Photo"},
                new String[]{"CATEGORY_PROOF", "Category proof"}));
        if (college) defaults.add(new String[]{"PREVIOUS_MARKSHEET", "Previous marksheet"});
        int order = 1;
        for (String[] item : defaults) {
            StudentDocumentType type = new StudentDocumentType();
            type.setStudentDocumentTypeId(UUID.randomUUID());
            type.setTenantId(tenantId);
            type.setInstitutionId(institutionId);
            type.setDocumentCode(item[0]);
            type.setDocumentName(item[1]);
            type.setRequired(false); // The institution can mark each checklist item required or optional.
            type.setActive(true);
            type.setDisplayOrder(order++);
            type.setCreatedBy(actorId);
            type.setUpdatedBy(actorId);
            types.save(type);
        }
    }

    private StudentDocumentResponse response(StudentDocument document) {
        StudentDocumentType type = types.findByTenantIdAndInstitutionIdAndStudentDocumentTypeId(
                document.getTenantId(), document.getInstitutionId(), document.getStudentDocumentTypeId())
                .orElseThrow(() -> new ResourceNotFoundException("The document checklist item is no longer available. Contact your Institution Admin."));
        return StudentDocumentResponse.from(document, type);
    }

    private StudentProfile requireStudent(UUID tenantId, UUID studentId) {
        return students.findById(studentId).filter(s -> tenantId.equals(s.getTenantId()))
                .orElseThrow(() -> new ResourceNotFoundException("Student record not found in this tenant. Check the student and contact your Institution Admin if the record should be here."));
    }

    private StudentDocument requireDocument(UUID tenantId, StudentProfile student, UUID documentId) {
        return documents.findByTenantIdAndInstitutionIdAndStudentDocumentId(tenantId,
                student.getInstitutionId(), documentId)
                .filter(d -> d.getStudentProfileId().equals(student.getStudentProfileId()))
                .orElseThrow(() -> new ResourceNotFoundException("This document is not attached to the selected student. Refresh the page and contact your Institution Admin if it continues."));
    }

    private void authorize(TenantPrincipal actor, UUID tenantId, UUID institutionId, String action) {
        if (actor == null || !tenantId.equals(actor.tenantId())) {
            throw new ResourceNotFoundException("The requested student record is not available in this tenant.");
        }
        permissions.authorize(new RbacPrincipal(tenantId, actor.userAccountId()), action,
                RbacScope.institution(institutionId), RbacTarget.NONE);
    }

    private static String safeFilename(String original) {
        if (original == null || original.isBlank()) return "student-document";
        String normalized = original.replace('\\', '/');
        int separator = normalized.lastIndexOf('/');
        String name = separator >= 0 ? normalized.substring(separator + 1) : normalized;
        name = name.replaceAll("[\\\\p{Cntrl}]", "").trim();
        if (name.isBlank()) name = "student-document";
        return name.length() > 255 ? name.substring(0, 255) : name;
    }

    private static String sha256(byte[] bytes) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes)); }
        catch (java.security.NoSuchAlgorithmException ex) { throw new IllegalStateException("SHA-256 unavailable", ex); }
    }
}
