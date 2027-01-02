package com.edu360.api.files;

import java.io.ByteArrayInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.text.Normalizer;
import java.util.HexFormat;
import java.util.Map;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import com.edu360.api.audit.AuditEntry;
import com.edu360.api.audit.AuditEventType;
import com.edu360.api.audit.AuditLogService;
import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.exception.BusinessRuleViolationException;
import com.edu360.api.exception.ResourceNotFoundException;
import com.edu360.api.exception.UnauthorizedException;
import com.edu360.api.rbac.PermissionEvaluatorService;
import com.edu360.api.rbac.RbacPrincipal;
import com.edu360.api.rbac.RbacScope;
import com.edu360.api.rbac.RbacTarget;
import com.edu360.api.rbac.ScopeType;
import com.edu360.api.rbac.UserRoleAssignment;
import com.edu360.api.security.RateLimitService;
import com.edu360.api.payroll.PayrollOwnerAccessGuard;
import com.edu360.api.payroll.PayrollSensitiveAccessAudit;

@Service
public class FileService {
    static final long MAX_BYTES = 10_485_760L;
    static final long ADMISSION_MAX_BYTES = 5_242_880L;
    /** Matches ck_file_object_staff_attendance_selfie_type (sql/76). */
    static final long SELFIE_MAX_BYTES = 5_242_880L;
    static final java.util.Set<String> SELFIE_CONTENT_TYPES = java.util.Set.of("image/jpeg", "image/png");
    static final String STAFF_ATTENDANCE_REVIEW_ACTION = "STAFF_ATTENDANCE_CHECKIN_REVIEW";
    private final FileObjectRepository repository;
    private final LocalFileStorage storage;
    private final PermissionEvaluatorService permissions;
    private final FileContentInspector inspector;
    private final FileScanner scanner;
    private final FileAccessPolicy accessPolicy;
    private final AuditLogService auditLog;
    private final boolean allowPendingDownload;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private RateLimitService rateLimits;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private PayrollOwnerAccessGuard payrollOwnerAccess;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private PayrollSensitiveAccessAudit payrollSensitiveAudit;

    public FileService(FileObjectRepository repository, LocalFileStorage storage,
            PermissionEvaluatorService permissions, FileContentInspector inspector,
            FileScanner scanner, FileAccessPolicy accessPolicy, AuditLogService auditLog,
            @Value("${files.allow-pending-download:false}") boolean allowPendingDownload) {
        this.repository = repository;
        this.storage = storage;
        this.permissions = permissions;
        this.inspector = inspector;
        this.scanner = scanner;
        this.accessPolicy = accessPolicy;
        this.auditLog = auditLog;
        this.allowPendingDownload = allowPendingDownload;
    }

    @Transactional
    public FileUploadResponse upload(TenantPrincipal principal, MultipartFile upload, String purposeValue,
            UUID requestedInstitutionId) {
        return upload(principal, upload, purposeValue, requestedInstitutionId, null, null);
    }

    @Transactional
    public FileUploadResponse upload(TenantPrincipal principal, MultipartFile upload, String purposeValue,
            UUID requestedInstitutionId, String recordType, UUID recordId) {
        if (upload == null || upload.isEmpty()) throw new IllegalArgumentException("A non-empty file is required.");
        if (rateLimits != null) rateLimits.checkFileUpload(principal.tenantId(), principal.userAccountId(), remoteAddress());
        if (upload.getSize() > MAX_BYTES) throw new BusinessRuleViolationException("PAYLOAD_TOO_LARGE", "Files may not exceed 10 MiB.");
        FilePurpose purpose = FilePurpose.parse(purposeValue);
        long purposeLimit = purpose == FilePurpose.ADMISSION_DOCUMENT ? ADMISSION_MAX_BYTES
                : purpose == FilePurpose.STAFF_ATTENDANCE_SELFIE ? SELFIE_MAX_BYTES : MAX_BYTES;
        if (upload.getSize() > purposeLimit) {
            throw new BusinessRuleViolationException("PAYLOAD_TOO_LARGE", purpose == FilePurpose.STAFF_ATTENDANCE_SELFIE
                    ? "Check-in selfies may not exceed 5 MiB." : "Admission documents may not exceed 5 MiB.");
        }
        RbacPrincipal caller = new RbacPrincipal(principal.tenantId(), principal.userAccountId());
        UserRoleAssignment active = permissions.activeAssignment(caller)
                .orElseThrow(() -> new UnauthorizedException("An active role is required to upload files."));
        UUID institutionId = requestedInstitutionId != null ? requestedInstitutionId : active.getInstitutionId();
        if (requestedInstitutionId != null && active.getInstitutionId() != null
                && !requestedInstitutionId.equals(active.getInstitutionId()) && active.getScopeType() != ScopeType.TENANT) {
            throw new ResourceNotFoundException("Institution not found in the active role scope.");
        }
        RbacScope scope = requestedInstitutionId == null
                ? PermissionEvaluatorService.scopeOf(active)
                : permissions.targetScope(caller, institutionId, active.getDepartmentId());
        String uploadAction = purpose.actionCode();
        if (purpose == FilePurpose.PAYSLIP) {
            if (payrollOwnerAccess == null) throw new UnauthorizedException(
                    "Payslip storage is unavailable until payroll access controls are configured.");
            payrollOwnerAccess.authorize(caller, institutionId, "STAFF_RECORD_MANAGE",
                    "PAYROLL_GENERATE", RbacTarget.NONE);
        } else if (purpose == FilePurpose.COMMUNITY_MEDIA) {
            boolean direct = permissions.can(caller, "COMMUNITY_POST_DIRECT", scope, RbacTarget.NONE).allowed();
            boolean submit = permissions.can(caller, "COMMUNITY_POST_SUBMIT", scope, RbacTarget.NONE).allowed();
            boolean eventOrganiser = permissions.can(caller, "EVENT_PROPOSE", scope, RbacTarget.NONE).allowed();
            boolean eventApprover = permissions.can(caller, "EVENT_APPROVE", scope, RbacTarget.NONE).allowed();
            if (!direct && !submit && !eventOrganiser && !eventApprover) throw new UnauthorizedException(
                    "Your current role cannot upload Community media. Contact your Admin if you need access.");
            uploadAction = direct ? "COMMUNITY_POST_DIRECT" : submit ? "COMMUNITY_POST_SUBMIT"
                    : eventApprover ? "EVENT_APPROVE" : "EVENT_PROPOSE";
        } else if (purpose == FilePurpose.BRANDING
                && permissions.can(caller, "CERTIFICATE_TEMPLATE_MANAGE", scope, RbacTarget.NONE).allowed()) {
            uploadAction = "CERTIFICATE_TEMPLATE_MANAGE";
        } else {
            permissions.authorize(caller, purpose.actionCode(), scope, RbacTarget.NONE);
        }

        byte[] content;
        try { content = upload.getBytes(); }
        catch (java.io.IOException ex) { throw new IllegalArgumentException("Could not read uploaded file.", ex); }
        if (content.length > purposeLimit) throw new BusinessRuleViolationException("PAYLOAD_TOO_LARGE", "File exceeds the permitted size limit.");

        String filename = sanitizeFilename(upload.getOriginalFilename());
        String contentType;
        try { contentType = inspector.inspect(filename, upload.getContentType(), content); }
        catch (IllegalArgumentException ex) {
            throw new BusinessRuleViolationException("FILE_TYPE_NOT_ALLOWED", "File content does not match the permitted safe file types.");
        }
        if ((purpose == FilePurpose.ADMISSION_DOCUMENT || purpose == FilePurpose.ATTENDANCE_MEDICAL_EXEMPTION)
                && !java.util.Set.of("application/pdf", "image/jpeg", "image/png").contains(contentType)) {
            throw new BusinessRuleViolationException("FILE_TYPE_NOT_ALLOWED",
                    "Medical certificates and admission documents must be PDF, JPG or PNG files.");
        }
        if (purpose == FilePurpose.BRANDING && !java.util.Set.of("image/jpeg", "image/png").contains(contentType)) {
            throw new BusinessRuleViolationException("FILE_TYPE_NOT_ALLOWED", "A design picture must be a JPG or PNG file.");
        }
        if (purpose == FilePurpose.STAFF_ATTENDANCE_SELFIE && !SELFIE_CONTENT_TYPES.contains(contentType)) {
            throw new BusinessRuleViolationException("FILE_TYPE_NOT_ALLOWED", "A check-in selfie must be a JPG or PNG image.");
        }

        FileScanner.ScanResult scan = scanner.scan(content);
        if (purpose == FilePurpose.BRANDING && scan == FileScanner.ScanResult.CLEAN) {
            // Printed on every card: drawn again, so nothing but the picture is kept.
            content = SafeUpload.redraw(content, 4000).bytes();
        }
        UUID fileId = UUID.randomUUID();
        String checksum = sha256(content);
        FileObject candidate = FileObject.builder().id(new FileObjectId(principal.tenantId(), fileId))
                .institutionId(institutionId).purpose(purpose.name()).storageKey("pending")
                .originalFilename(filename).contentType(contentType).sizeBytes(content.length).sha256(checksum)
                .scanStatus(scan.name()).status(scan == FileScanner.ScanResult.INFECTED ? "QUARANTINED" : "ACTIVE")
                .uploadedBy(principal.userAccountId()).createdBy(principal.userAccountId())
                .updatedBy(principal.userAccountId()).build();
        if (purpose == FilePurpose.GRIEVANCE_EVIDENCE
                && (!"GRIEVANCE_CASE".equals(recordType) || recordId == null
                    || !accessPolicy.canAttach(candidate, principal, recordType, recordId))) {
            throw new ResourceNotFoundException("Grievance case not found.");
        }
        if (purpose == FilePurpose.DISCIPLINARY_EVIDENCE
                && (!"DISCIPLINARY_INCIDENT".equals(recordType) || recordId == null
                    || !accessPolicy.canAttach(candidate, principal, recordType, recordId))) {
            throw new ResourceNotFoundException("Disciplinary incident not found.");
        }
        String storageKey = storage.store(principal.tenantId(), fileId, new ByteArrayInputStream(content));
        candidate.setStorageKey(storageKey);
        FileObject saved = repository.save(candidate);

        // Audit persisted metadata only. Never write the original filename or file bytes to audit.
        auditLog.record(new AuditEntry(AuditEventType.FILE_UPLOADED, uploadAction, "FILE_OBJECT",
                fileId, institutionId, null,
                Map.of("purpose", purpose.name(), "size", content.length,
                        "sha256", checksum, "scan_status", scan.name(), "file_status", scan == FileScanner.ScanResult.INFECTED ? "QUARANTINED" : "ACTIVE"),
                1, "P", "SUCCESS"));
        return FileUploadResponse.from(saved);
    }

    /** A department role (HOD) holds its rights at its department, so it is checked there. The access policy already tied the file to that department. */
    private RbacScope learningScope(RbacPrincipal caller, FileObject file, RbacScope fallback) {
        RbacScope own = permissions.ownScope(caller);
        return own != null && own.scopeType() == ScopeType.DEPARTMENT && file.getInstitutionId() != null
                && file.getInstitutionId().equals(own.institutionId()) ? own : fallback;
    }

    @Transactional
    public StoredFile download(TenantPrincipal principal, UUID fileId) {
        FileObject file = repository.findById(new FileObjectId(principal.tenantId(), fileId))
                .orElseThrow(() -> new ResourceNotFoundException("File not found."));
        if ("DELETED".equals(file.getStatus()) || "QUARANTINED".equals(file.getStatus())
                || "INFECTED".equals(file.getScanStatus()) || "SCAN_FAILED".equals(file.getScanStatus())
                || (!"CLEAN".equals(file.getScanStatus()) && !"PENDING".equals(file.getScanStatus()))) {
            throw new BusinessRuleViolationException("FILE_NOT_AVAILABLE", "This file is not available for download.");
        }
        if ("PENDING".equals(file.getScanStatus()) && !allowPendingDownload) {
            throw new BusinessRuleViolationException("FILE_NOT_AVAILABLE", "This file is awaiting security scanning.");
        }
        if (!accessPolicy.canAccess(file, principal)) {
            throw new UnauthorizedException("The owning record has not granted file access.");
        }

        RbacPrincipal caller = new RbacPrincipal(principal.tenantId(), principal.userAccountId());
        RbacScope scope = file.getInstitutionId() == null
                ? permissions.ownScope(caller)
                : permissions.targetScope(caller, file.getInstitutionId(), null);
        FilePurpose purpose = FilePurpose.valueOf(file.getPurpose());
        boolean studentLeavePaper = accessPolicy.isStudentLeavePaper(file);
        if ("PENDING".equals(file.getScanStatus())
                && !principal.userAccountId().equals(file.getUploadedBy())) {
            boolean authorizedForPending = permissions.can(caller, purpose.actionCode(),
                    scope, RbacTarget.NONE).allowed();
            if (!authorizedForPending && purpose == FilePurpose.ASSIGNMENT_SUBMISSION) {
                authorizedForPending = permissions.can(caller, "ASSIGNMENT_EVALUATE",
                        scope, RbacTarget.NONE).allowed();
            }
            if (purpose == FilePurpose.STAFF_ATTENDANCE_SELFIE) {
                // Holding SUBMIT (every staff role) says nothing about someone else's selfie; the
                // access policy already limited this to the routed approver / review holder.
                authorizedForPending = true;
            }
            if (purpose == FilePurpose.LEAVE_DOCUMENT || studentLeavePaper) {
                // The owning leave request policy has already limited this to its requester,
                // current routed approver, or an institution staff-record administrator.
                authorizedForPending = true;
            }
            if (!authorizedForPending) {
                throw new UnauthorizedException("Pending files are available only to the uploader or an authorized role.");
            }
        }
        switch (purpose) {
            case STUDY_MATERIAL -> permissions.authorize(caller, "STUDY_MATERIAL_VIEW", learningScope(caller, file, scope), RbacTarget.NONE);
            case ASSIGNMENT_SUBMISSION -> {
                if (!permissions.can(caller, "ASSIGNMENT_VIEW_OWN", scope, RbacTarget.NONE).allowed()
                        && !permissions.can(caller, "ASSIGNMENT_EVALUATE", scope, RbacTarget.NONE).allowed()) {
                    throw new UnauthorizedException("The active role cannot view this assignment submission.");
                }
            }
            case SYLLABUS -> {
                RbacScope learning = learningScope(caller, file, scope);
                if (!permissions.can(caller, "SYLLABUS_MANAGE", learning, RbacTarget.NONE).allowed()) {
                    permissions.authorize(caller, "SYLLABUS_VIEW", learning, RbacTarget.NONE);
                }
            }
            case STAFF_DOCUMENT -> {
                if (!permissions.can(caller, "STAFF_RECORD_VIEW", scope, RbacTarget.NONE).allowed()
                        && !permissions.can(caller, "STAFF_RECORD_MANAGE", scope, RbacTarget.NONE).allowed()) {
                    throw new UnauthorizedException("The active role cannot view staff documents.");
                }
            }
            case LEAVE_DOCUMENT -> { /* accessPolicy checked requester, current approver or Admin */ }
            case ADMISSION_DOCUMENT -> { /* accessPolicy already checked applicant ownership or verifier authority */ }
            case ATTENDANCE_UPLOAD -> {
                if (!permissions.can(caller, "ATTENDANCE_VIEW", scope, RbacTarget.NONE).allowed()
                        && !permissions.can(caller, "ATTENDANCE_BULK_UPLOAD", scope, RbacTarget.NONE).allowed()) {
                    throw new UnauthorizedException("The active role cannot view attendance imports.");
                }
            }
            case GRIEVANCE_EVIDENCE -> permissions.authorize(caller,
                    "GRIEVANCE_EVIDENCE_VIEW", scope, RbacTarget.NONE);
            case DISCIPLINARY_EVIDENCE -> permissions.authorize(caller,
                    "DISCIPLINARY_INCIDENT_VIEW", scope, RbacTarget.NONE);
            case STAFF_ATTENDANCE_SELFIE -> { /* accessPolicy already checked owner, routed approver or review holder */ }
            case COMMUNITY_MEDIA -> { /* audience-scoped CommunityFileAccessPolicy has checked the owning post or gallery event */ }
            case PAYSLIP -> { /* accessPolicy has checked self ownership or authorised salary-view access */ }
        }
        if (purpose == FilePurpose.PAYSLIP) {
            if (payrollSensitiveAudit == null) throw new IllegalStateException(
                    "Payslip access audit is unavailable; the file was not opened.");
            payrollSensitiveAudit.recordPayslipView(principal, fileId);
        }
        if (purpose == FilePurpose.STAFF_ATTENDANCE_SELFIE && !principal.userAccountId().equals(file.getUploadedBy())) {
            auditLog.record(new AuditEntry(AuditEventType.SENSITIVE_VIEW, STAFF_ATTENDANCE_REVIEW_ACTION,
                    "FILE_OBJECT", fileId, file.getInstitutionId(), null,
                    Map.of("purpose", FilePurpose.STAFF_ATTENDANCE_SELFIE.name()), 1, "P", "SUCCESS"));
        }
        if (FilePurpose.STAFF_DOCUMENT.name().equals(file.getPurpose())) {
            auditLog.record(new AuditEntry(AuditEventType.SENSITIVE_VIEW, "STAFF_RECORD_VIEW",
                    "FILE_OBJECT", fileId, file.getInstitutionId(), null,
                    Map.of("purpose", FilePurpose.STAFF_DOCUMENT.name()), 1, "P", "SUCCESS"));
        }
        if (studentLeavePaper) {
            // UD-54: a health document. If the view cannot be recorded, the file is not opened.
            auditLog.record(new AuditEntry(AuditEventType.SENSITIVE_VIEW, "STUDENT_LEAVE_VIEW",
                    "FILE_OBJECT", fileId, file.getInstitutionId(), null,
                    Map.of("purpose", "STUDENT_LEAVE_PAPER"), 1, "H", "SUCCESS"));
        } else if (FilePurpose.LEAVE_DOCUMENT.name().equals(file.getPurpose())) {
            auditLog.record(new AuditEntry(AuditEventType.SENSITIVE_VIEW, "STAFF_RECORD_VIEW",
                    "FILE_OBJECT", fileId, file.getInstitutionId(), null,
                    Map.of("purpose", FilePurpose.LEAVE_DOCUMENT.name()), 1, "P", "SUCCESS"));
        }
        if (FilePurpose.GRIEVANCE_EVIDENCE.name().equals(file.getPurpose())) {
            auditLog.record(new AuditEntry(AuditEventType.SENSITIVE_VIEW, "GRIEVANCE_EVIDENCE_VIEW",
                    "FILE_OBJECT", fileId, file.getInstitutionId(), null,
                    Map.of("purpose", FilePurpose.GRIEVANCE_EVIDENCE.name()), 1, "P", "SUCCESS"));
        }
        if (FilePurpose.DISCIPLINARY_EVIDENCE.name().equals(file.getPurpose())) {
            auditLog.record(new AuditEntry(AuditEventType.SENSITIVE_VIEW, "DISCIPLINARY_INCIDENT_VIEW",
                    "FILE_OBJECT", fileId, file.getInstitutionId(), null,
                    Map.of("purpose", FilePurpose.DISCIPLINARY_EVIDENCE.name()), 1, "P", "SUCCESS"));
        }
        return new StoredFile(storage.openRead(file.getStorageKey()), file.getOriginalFilename(), file.getContentType());
    }

    /**
     * Retention deletion of one stored file: the row flips to DELETED (the existing "ended, never
     * removed" convention - ProfileService, download() refuses DELETED files) and the stored bytes
     * are removed through FileStorage.delete (the path the export-expiry job already uses;
     * idempotent). Runs in the caller's transaction and deletes the bytes last, so a failure leaves
     * the row to be retried; a commit failure after the delete is safe to retry too. The caller
     * decides eligibility (retention, legal hold) and writes the audit entry.
     */
    @Transactional
    public void purgeStoredContent(UUID tenantId, UUID fileId, UUID actorId) {
        FileObject file = repository.findById(new FileObjectId(tenantId, fileId))
                .orElseThrow(() -> new ResourceNotFoundException("File not found."));
        if (!"DELETED".equals(file.getStatus())) {
            file.setStatus("DELETED");
            file.setUpdatedBy(actorId);
            repository.save(file);
        }
        storage.delete(file.getStorageKey());
    }

    private static String remoteAddress() {
        if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attributes) {
            return com.edu360.api.security.ApiRateLimitFilter.clientIp(attributes.getRequest());
        }
        return "UNKNOWN";
    }

    private static String sanitizeFilename(String supplied) {
        String value = supplied == null ? "upload" : supplied.replace('\\', '/');
        value = value.substring(value.lastIndexOf('/') + 1);
        value = Normalizer.normalize(value, Normalizer.Form.NFKC)
                .replaceAll("[\\p{Cntrl}]", "").replaceAll("[. ]+$", "").trim();
        if (value.isBlank()) throw new IllegalArgumentException("A valid filename is required.");
        return value.length() > 255 ? value.substring(0, 255) : value;
    }

    private static String sha256(byte[] bytes) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes)); }
        catch (NoSuchAlgorithmException ex) { throw new IllegalStateException("SHA-256 is unavailable.", ex); }
    }
}
