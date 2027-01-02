package com.edu360.api.document.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.edu360.api.audit.AuditEntry;
import com.edu360.api.audit.AuditEventType;
import com.edu360.api.audit.AuditLogService;
import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.document.design.DesignData;
import com.edu360.api.document.design.DesignRules;
import com.edu360.api.document.design.DocumentDataReader;
import com.edu360.api.document.design.DocumentDesignService;
import com.edu360.api.document.design.DocumentPrinter;
import com.edu360.api.exception.BusinessRuleViolationException;
import com.edu360.api.exception.ResourceNotFoundException;
import com.edu360.api.rbac.PermissionEvaluatorService;
import com.edu360.api.rbac.RbacPrincipal;
import com.edu360.api.rbac.RbacScope;
import com.edu360.api.rbac.RbacTarget;
import com.edu360.api.governance.service.NoDuesVerificationService;
import com.edu360.api.approval.ApprovalNotifier;
import org.springframework.beans.factory.annotation.Autowired;

@Service
public class CertificateService {
    /** The printed certificate number issue() creates: CERT-YYYY-MM-DD-XXXXXXXX (8 hex characters). */
    private static final java.util.regex.Pattern CERTIFICATE_NUMBER =
            java.util.regex.Pattern.compile("(?i)CERT-\\d{4}-\\d{2}-\\d{2}-[0-9A-F]{8}");
    private final JdbcTemplate jdbc;
    private final PermissionEvaluatorService permissions;
    private final NoDuesVerificationService noDues;
    private final AuditLogService audit;
    private final ObjectMapper mapper;
    private final String signingSecret;
    private final DocumentPrinter printer;
    private final DocumentDataReader reader;
    /** Kept in template_html (which may not be empty) when the certificate is a placed design. */
    private static final String DESIGN_MARKER = "<!-- placed design -->";
    /** Optional: tells the Principal a request is waiting (FN-57). Absent in unit tests. */
    private ApprovalNotifier approvalNotifier;

    @Autowired(required = false)
    public void setApprovalNotifier(ApprovalNotifier approvalNotifier) { this.approvalNotifier = approvalNotifier; }

    public CertificateService(JdbcTemplate jdbc, PermissionEvaluatorService permissions,
            NoDuesVerificationService noDues, AuditLogService audit, ObjectMapper mapper,
            DocumentPrinter printer, DocumentDataReader reader,
            @Value("${edu360.documents.signing-secret:}") String signingSecret) {
        this.jdbc = jdbc;
        this.permissions = permissions;
        this.noDues = noDues;
        this.audit = audit;
        this.mapper = mapper;
        this.printer = printer;
        this.reader = reader;
        this.signingSecret = signingSecret;
    }

    public record Template(UUID certificateTemplateId, UUID institutionId, String type,
            String name, String templateHtml, String status, Integer rowVersion, String designJson) { }
    /**
     * noDuesOverrideAt / noDuesOverrideReason: set when an authorised person recorded a No-Dues override.
     * NEW-05 (flow report 22 Dec): without them the list still showed the fee blocker on an issued
     * certificate, so the override looked like a bypass. Only the list fills them; other results use the
     * shorter constructor and leave them empty.
     */
    public record Request(UUID certificateRequestId, UUID institutionId, UUID studentId,
            UUID templateId, String reason, String status, String duesJson, OffsetDateTime createdAt, String rejectionReason,
            OffsetDateTime noDuesOverrideAt, String noDuesOverrideReason, String studentName, String classLabel) {
        public Request(UUID certificateRequestId, UUID institutionId, UUID studentId, UUID templateId, String reason,
                String status, String duesJson, OffsetDateTime createdAt, String rejectionReason,
                OffsetDateTime noDuesOverrideAt, String noDuesOverrideReason) {
            this(certificateRequestId, institutionId, studentId, templateId, reason, status, duesJson, createdAt,
                    rejectionReason, noDuesOverrideAt, noDuesOverrideReason, null, null);
        }
        public Request(UUID certificateRequestId, UUID institutionId, UUID studentId, UUID templateId, String reason,
                String status, String duesJson, OffsetDateTime createdAt, String rejectionReason) {
            this(certificateRequestId, institutionId, studentId, templateId, reason, status, duesJson, createdAt,
                    rejectionReason, null, null, null, null);
        }
    }
    public record Issuance(UUID certificateIssuanceId, String certificateNumber,
            String verificationCode, String verificationUrl, OffsetDateTime issuedAt) { }
    public record PublicVerification(String status, String studentName, String programName,
            String certificateType, OffsetDateTime issuedAt, String institutionName) { }
    public record IssuanceSummary(UUID issuanceId, UUID requestId, String certificateNumber,
            OffsetDateTime issuedAt, OffsetDateTime revokedAt, String studentName, String classLabel) {
        public IssuanceSummary(UUID issuanceId, UUID requestId, String certificateNumber,
                OffsetDateTime issuedAt, OffsetDateTime revokedAt) {
            this(issuanceId, requestId, certificateNumber, issuedAt, revokedAt, null, null);
        }
    }

    /** SQL: the student row (alias sp) belongs to the caller or is linked to them as an active guardian. Two user-id params. */
    private static final String OWN_OR_GUARDIAN_SQL = """
            (sp.user_account_id=?
             OR EXISTS (SELECT 1 FROM app.student_guardian_link l
                          JOIN app.guardian_profile g
                            ON g.tenant_id=l.tenant_id AND g.guardian_profile_id=l.guardian_profile_id
                         WHERE l.tenant_id=sp.tenant_id AND l.student_profile_id=sp.student_profile_id
                           AND l.status='ACTIVE' AND g.user_account_id=?))""";

    /** SQL: current school class / section label for a student id expression (null for colleges or no enrolment). */
    private static String classLabelSql(String studentIdExpr) {
        return "(SELECT concat_ws(' / ',sc.class_name,sec.section_name) FROM app.student_enrollment se"
                + " JOIN app.section sec ON sec.tenant_id=se.tenant_id AND sec.institution_id=se.institution_id AND sec.section_id=se.section_id"
                + " JOIN app.school_class sc ON sc.tenant_id=sec.tenant_id AND sc.institution_id=sec.institution_id AND sc.class_id=sec.class_id"
                + " WHERE se.tenant_id=cr.tenant_id AND se.student_profile_id=" + studentIdExpr
                + " AND se.outcome='IN_PROGRESS' LIMIT 1)";
    }

    private boolean isOwnOrGuardian(UUID tenantId, UUID userId, UUID studentId) {
        Boolean ok = jdbc.query("""
                SELECT 1 FROM app.student_profile sp
                 WHERE sp.tenant_id=? AND sp.student_profile_id=? AND """ + OWN_OR_GUARDIAN_SQL,
                (org.springframework.jdbc.core.ResultSetExtractor<Boolean>) rs -> rs.next(), tenantId, studentId, userId, userId);
        return Boolean.TRUE.equals(ok);
    }

    public record RequestableStudent(UUID studentId, String studentName, UUID institutionId, String institutionName) { }

    /** The caller's own student record and linked children, so a student or parent can pick whom to request for. */
    @Transactional(readOnly = true)
    public List<RequestableStudent> requestableStudents(TenantPrincipal principal) {
        RbacPrincipal caller = new RbacPrincipal(principal.tenantId(), principal.userAccountId());
        permissions.authorize(caller, "CERTIFICATE_REQUEST", permissions.ownScope(caller), RbacTarget.NONE);
        return jdbc.query("""
                SELECT sp.student_profile_id,sp.full_name,sp.institution_id,i.institution_name
                  FROM app.student_profile sp
                  JOIN app.institution i ON i.tenant_id=sp.tenant_id AND i.institution_id=sp.institution_id
                 WHERE sp.tenant_id=?
                   AND (sp.user_account_id=?
                        OR EXISTS (SELECT 1 FROM app.student_guardian_link l
                                     JOIN app.guardian_profile g
                                       ON g.tenant_id=l.tenant_id AND g.guardian_profile_id=l.guardian_profile_id
                                    WHERE l.tenant_id=sp.tenant_id AND l.student_profile_id=sp.student_profile_id
                                      AND l.status='ACTIVE' AND l.is_primary=true AND g.user_account_id=?))
                 ORDER BY sp.full_name
                """, (rs, n) -> new RequestableStudent(rs.getObject(1, UUID.class), rs.getString(2),
                rs.getObject(3, UUID.class), rs.getString(4)),
                principal.tenantId(), principal.userAccountId(), principal.userAccountId());
    }

    @Transactional(readOnly = true)
    public List<Template> templates(TenantPrincipal principal, UUID institutionId) {
        RbacPrincipal caller = new RbacPrincipal(principal.tenantId(), principal.userAccountId());
        RbacScope scope = permissions.targetScope(caller, institutionId, null);
        if (!permissions.can(caller, "CERTIFICATE_REQUEST", scope, RbacTarget.NONE).allowed()
                && !permissions.can(caller, "CERTIFICATE_PREPARE", scope, RbacTarget.NONE).allowed()
                && !permissions.can(caller, "CERTIFICATE_TEMPLATE_MANAGE", scope, RbacTarget.NONE).allowed()) {
            throw new com.edu360.api.exception.UnauthorizedException("Certificate template access is not granted.");
        }
        // Switched-off designs are shown only to the people who can switch them on again.
        boolean manager = permissions.can(caller, "CERTIFICATE_TEMPLATE_MANAGE", scope, RbacTarget.NONE).allowed();
        return jdbc.query("""
                SELECT certificate_template_id,institution_id,type,name,template_html,status,row_version,design_json::text
                  FROM app.certificate_template
                 WHERE tenant_id=? AND institution_id=? AND (status='ACTIVE' OR ?)
                 ORDER BY type,name
                """, (rs, n) -> templateRow(rs), principal.tenantId(), institutionId, manager);
    }

    @Transactional
    public Template createTemplate(TenantPrincipal principal, UUID institutionId,
            String type, String name, String templateHtml, String designJson) {
        authorize(principal, institutionId, "CERTIFICATE_TEMPLATE_MANAGE", RbacTarget.NONE);
        requireType(type);
        // Approved 26 Dec 2026: HTML is no longer saved here. The design screen turns an HTML file into a normal design.
        if (designJson == null || designJson.isBlank()) throw htmlNotSaved();
        Content content = checkedContent(principal, institutionId, name, templateHtml, designJson);
        DesignRules.mustShowName(DesignRules.read(content.design()));
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO app.certificate_template
                  (tenant_id,certificate_template_id,institution_id,type,name,template_html,design_json,
                   status,created_by,updated_by)
                VALUES (?,?,?,?,?,?,?::jsonb,'ACTIVE',?,?)
                """, principal.tenantId(), id, institutionId, type, name.trim(),
                content.html(), content.design(), principal.userAccountId(), principal.userAccountId());
        audit.record(new AuditEntry(AuditEventType.CREATE, "CERTIFICATE_TEMPLATE_MANAGE",
                "CERTIFICATE_TEMPLATE", id, institutionId, null, Map.of("type", type), 1, "P", "SUCCESS"));
        return new Template(id, institutionId, type, name.trim(), content.design() == null ? content.html() : "",
                "ACTIVE", 1, content.design());
    }

    /** Changes a design. Certificates already issued keep the design they were issued with (sql/165). */
    @Transactional
    public Template updateTemplate(TenantPrincipal principal, UUID templateId, String type, String name,
            String templateHtml, String designJson, Boolean active, int expectedVersion) {
        Template existing = jdbc.query("""
                SELECT certificate_template_id,institution_id,type,name,template_html,status,row_version,design_json::text
                  FROM app.certificate_template WHERE tenant_id=? AND certificate_template_id=?
                """, rs -> rs.next() ? templateRow(rs) : null, principal.tenantId(), templateId);
        if (existing == null) throw new ResourceNotFoundException("Certificate design not found.");
        authorize(principal, existing.institutionId(), "CERTIFICATE_TEMPLATE_MANAGE", RbacTarget.NONE);
        requireType(type);
        // An older HTML certificate can be renamed or switched off, but its HTML stays as it is.
        if ((designJson == null || designJson.isBlank()) && !existing.templateHtml().equals(templateHtml)) throw htmlNotSaved();
        Content content = checkedContent(principal, existing.institutionId(), name, templateHtml, designJson);
        String status = active == null ? existing.status() : active ? "ACTIVE" : "INACTIVE";
        if ("ACTIVE".equals(status) && content.design() != null) DesignRules.mustShowName(DesignRules.read(content.design()));
        int changed = jdbc.update("""
                UPDATE app.certificate_template SET type=?,name=?,template_html=?,design_json=?::jsonb,status=?,
                       updated_by=?,updated_at=now()
                 WHERE tenant_id=? AND certificate_template_id=? AND row_version=?
                """, type, name.trim(), content.html(), content.design(), status, principal.userAccountId(),
                principal.tenantId(), templateId, expectedVersion);
        if (changed == 0) throw new BusinessRuleViolationException("VERSION_CONFLICT",
                "Someone else changed this design. Reload the page and try again.");
        audit.record(new AuditEntry(AuditEventType.EDIT, "CERTIFICATE_TEMPLATE_MANAGE",
                "CERTIFICATE_TEMPLATE", templateId, existing.institutionId(), Map.of("rowVersion", expectedVersion),
                Map.of("type", type, "status", status), 1, "P", "SUCCESS"));
        return new Template(templateId, existing.institutionId(), type, name.trim(),
                content.design() == null ? content.html() : "", status, expectedVersion + 1, content.design());
    }

    private record Content(String html, String design) { }

    private static BusinessRuleViolationException htmlNotSaved() {
        return new BusinessRuleViolationException("CERTIFICATE_HTML_NOT_ACCEPTED",
                "HTML cannot be saved here. Open the design screen and choose \"Use my own HTML\"; it becomes a design you can change.");
    }

    private static Template templateRow(java.sql.ResultSet rs) throws java.sql.SQLException {
        String design = rs.getString(8);
        return new Template(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3), rs.getString(4),
                design == null ? rs.getString(5) : "", rs.getString(6), rs.getInt(7), design);
    }

    private static void requireType(String type) {
        if (type == null || !List.of("TRANSFER_CERTIFICATE", "BONAFIDE", "CONDUCT", "DEGREE").contains(type)) {
            throw new BusinessRuleViolationException("CERTIFICATE_TYPE_INVALID", "Unsupported certificate type.");
        }
    }

    /** Either a placed design from the design screen, or the older HTML form. */
    private Content checkedContent(TenantPrincipal principal, UUID institutionId, String name, String templateHtml, String designJson) {
        if (name == null || name.isBlank() || name.length() > 100) {
            throw new BusinessRuleViolationException("CERTIFICATE_TEMPLATE_INVALID", "Give the design a name of up to 100 letters.", "name");
        }
        if (designJson != null && !designJson.isBlank()) {
            var design = DesignRules.check(designJson, "CERTIFICATE");
            reader.requirePictures(principal.tenantId(), institutionId, design);
            return new Content(DESIGN_MARKER, design.toString());
        }
        if (name == null || name.isBlank() || name.length() > 100
                || templateHtml == null || templateHtml.isBlank() || templateHtml.length() > 50000
                || templateHtml.toLowerCase().contains("<script")
                || templateHtml.toLowerCase().contains("<iframe")
                || templateHtml.toLowerCase().contains("<object")
                || templateHtml.toLowerCase().contains("<embed")
                || templateHtml.toLowerCase().contains("<form")
                || templateHtml.toLowerCase().contains("<link")
                || templateHtml.toLowerCase().contains("<meta")
                || templateHtml.toLowerCase().contains("<html")
                || templateHtml.toLowerCase().contains("<head")
                || templateHtml.toLowerCase().contains("<body")
                || templateHtml.toLowerCase().contains("javascript:")
                || templateHtml.matches("(?is).*\\son[a-z]+\\s*=.*")
                || templateHtml.matches("(?is).*\\s(?:src|href)\\s*=\\s*['\\\"]https?://.*")) {
            throw new BusinessRuleViolationException("CERTIFICATE_TEMPLATE_INVALID",
                    "Template name or HTML is invalid. Script, event-handler and javascript content is not permitted.");
        }
        return new Content(templateHtml, null);
    }

    @Transactional
    public Request request(TenantPrincipal principal, UUID studentId, UUID templateId, String reason) {
        UUID institutionId = jdbc.query("""
                SELECT institution_id FROM app.student_profile
                 WHERE tenant_id=? AND student_profile_id=?
                """, rs -> rs.next() ? rs.getObject(1, UUID.class) : null, principal.tenantId(), studentId);
        if (institutionId == null) throw new ResourceNotFoundException("Student not found.");
        authorize(principal, institutionId, "CERTIFICATE_REQUEST", RbacTarget.NONE);
        if (reason == null || reason.isBlank() || reason.length() > 1000) {
            throw new BusinessRuleViolationException("CERTIFICATE_REASON_REQUIRED", "A reason of up to 1,000 characters is required.");
        }
        String templateType = jdbc.query("""
                SELECT type FROM app.certificate_template
                 WHERE tenant_id=? AND institution_id=? AND certificate_template_id=? AND status='ACTIVE'
                """, rs -> rs.next() ? rs.getString(1) : null,
                principal.tenantId(), institutionId, templateId);
        if (templateType == null) throw new ResourceNotFoundException("Certificate template not found.");
        Boolean alreadyOpen = jdbc.query("""
                SELECT 1 FROM app.certificate_request
                 WHERE tenant_id=? AND student_id=? AND template_id=?
                   AND status NOT IN ('ISSUED','REJECTED','REVOKED') LIMIT 1
                """, (org.springframework.jdbc.core.ResultSetExtractor<Boolean>) rs -> rs.next(), principal.tenantId(), studentId, templateId);
        if (Boolean.TRUE.equals(alreadyOpen)) {
            throw new BusinessRuleViolationException("CERTIFICATE_REQUEST_ALREADY_OPEN",
                    "A request for this certificate is already open for this student.");
        }
        NoDuesVerificationService.ClearanceResult clearance = verifyNoDues(studentId);
        String status = clearance.clear() ? "REQUESTED" : "NO_DUES_PENDING";
        String dues;
        try { dues = mapper.writeValueAsString(clearance.items()); }
        catch (JsonProcessingException ex) { throw new IllegalStateException("Could not serialize No-Dues result.", ex); }
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO app.certificate_request
                  (tenant_id,certificate_request_id,institution_id,student_id,template_id,reason,status,
                   dues_json,created_by,updated_by)
                VALUES (?,?,?,?,?,?,?,?::jsonb,?,?)
                """, principal.tenantId(), id, institutionId, studentId, templateId, reason.trim(),
                status, dues, principal.userAccountId(), principal.userAccountId());
        audit.record(new AuditEntry(AuditEventType.CREATE, "CERTIFICATE_REQUEST",
                "CERTIFICATE_REQUEST", id, institutionId, null, Map.of("status", status), 1, "P", "SUCCESS"));
        if (approvalNotifier != null) {
            try {
                approvalNotifier.notifyApprovers(principal.tenantId(), institutionId, "SCHOOL_PRINCIPAL", id,
                        "CERTIFICATE_REQUEST", 1, principal.userAccountId());
            } catch (RuntimeException ex) { /* a failed notification must not undo the request */ }
        }
        return new Request(id, institutionId, studentId, templateId, reason.trim(), status, dues, null, null);
    }

    @Transactional
    public List<Request> requests(TenantPrincipal principal, UUID institutionId) {
        RbacPrincipal caller = new RbacPrincipal(principal.tenantId(), principal.userAccountId());
        RbacScope scope = permissions.targetScope(caller, institutionId, null);
        boolean canPrepare = permissions.can(caller, "CERTIFICATE_PREPARE", scope, RbacTarget.NONE).allowed();
        boolean canApprove = permissions.can(caller, "CERTIFICATE_APPROVE", scope, RbacTarget.NONE).allowed();
        boolean canOverride = permissions.can(caller, "NO_DUES_OVERRIDE", scope, RbacTarget.NONE).allowed();
        boolean canRequest = permissions.can(caller, "CERTIFICATE_REQUEST", scope, RbacTarget.NONE).allowed();
        if (!canPrepare && !canApprove && !canOverride && !canRequest) {
            throw new com.edu360.api.exception.UnauthorizedException("Certificate request access is not granted.");
        }
        String sql = """
                SELECT cr.certificate_request_id,cr.institution_id,cr.student_id,cr.template_id,cr.reason,cr.status,
                       cr.dues_json::text,cr.created_at,cr.rejection_reason,
                       cr.no_dues_override_at,cr.no_dues_override_reason,
                       (SELECT sp0.full_name FROM app.student_profile sp0
                         WHERE sp0.tenant_id=cr.tenant_id AND sp0.student_profile_id=cr.student_id),
                       """ + classLabelSql("cr.student_id") + """
                  FROM app.certificate_request cr
                 WHERE cr.tenant_id=? AND cr.institution_id=?
                """ + ((canPrepare || canApprove || canOverride) ? "" : """
                  AND EXISTS (SELECT 1 FROM app.student_profile sp
                               WHERE sp.tenant_id=cr.tenant_id AND sp.student_profile_id=cr.student_id
                                 AND """ + OWN_OR_GUARDIAN_SQL + ")") + " ORDER BY cr.created_at DESC";
        List<Request> result = (canPrepare || canApprove || canOverride)
                ? jdbc.query(sql, (rs, n) -> new Request(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class),
                    rs.getObject(3, UUID.class), rs.getObject(4, UUID.class), rs.getString(5),
                    rs.getString(6), rs.getString(7), rs.getObject(8, OffsetDateTime.class), rs.getString(9),
                    rs.getObject(10, OffsetDateTime.class), rs.getString(11),
                    rs.getString(12), blankToNull(rs.getString(13))),
                    principal.tenantId(), institutionId)
                : jdbc.query(sql, (rs, n) -> new Request(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class),
                    rs.getObject(3, UUID.class), rs.getObject(4, UUID.class), rs.getString(5),
                    rs.getString(6), rs.getString(7), rs.getObject(8, OffsetDateTime.class), rs.getString(9),
                    rs.getObject(10, OffsetDateTime.class), rs.getString(11),
                    rs.getString(12), blankToNull(rs.getString(13))),
                    principal.tenantId(), institutionId, principal.userAccountId(), principal.userAccountId());
        String auditAction = canPrepare ? "CERTIFICATE_PREPARE"
                : canApprove ? "CERTIFICATE_APPROVE"
                : canOverride ? "NO_DUES_OVERRIDE" : "CERTIFICATE_REQUEST";
        audit.record(new AuditEntry(AuditEventType.SENSITIVE_VIEW, auditAction,
                "CERTIFICATE_REQUEST", institutionId, institutionId, null,
                Map.of("recordCount", result.size()), result.size(), "P", "SUCCESS"));
        return result;
    }

    @Transactional
    public Request approve(TenantPrincipal principal, UUID requestId) {
        RequestRow row = requestRow(principal.tenantId(), requestId);
        if(principal.userAccountId().equals(row.createdByUserId()))
            throw new BusinessRuleViolationException("CERTIFICATE_SELF_APPROVAL_FORBIDDEN",
                    "The person who requested this certificate cannot approve it. Ask another authorised approver.");
        UUID targetUser = studentUser(principal.tenantId(), row.studentId());
        authorize(principal, row.institutionId(), "CERTIFICATE_APPROVE",
                targetUser == null ? RbacTarget.NONE : RbacTarget.of(targetUser));
        if (!List.of("REQUESTED", "NO_DUES_PENDING").contains(row.status())) {
            throw new BusinessRuleViolationException("CERTIFICATE_APPROVAL_NOT_APPLICABLE",
                    "Only a pending certificate request can be approved.");
        }
        NoDuesVerificationService.ClearanceResult clearance = verifyNoDues(row.studentId());
        if (!clearance.clear()) {
            updateDues(principal, requestId, clearance, "NO_DUES_PENDING");
            return new Request(requestId, row.institutionId(), row.studentId(), row.templateId(),
                    row.reason(), "NO_DUES_PENDING", serializeDues(clearance), null, null);
        }
        jdbc.update("""
                UPDATE app.certificate_request SET status='APPROVED',dues_json='[]'::jsonb,
                       updated_by=?,updated_at=now()
                 WHERE tenant_id=? AND certificate_request_id=?
                """, principal.userAccountId(), principal.tenantId(), requestId);
        audit.record(new AuditEntry(AuditEventType.APPROVAL, "CERTIFICATE_APPROVE",
                "CERTIFICATE_REQUEST", requestId, row.institutionId(), Map.of("status", row.status()),
                Map.of("status", "APPROVED"), 1, "P", "SUCCESS"));
        return new Request(requestId, row.institutionId(), row.studentId(), row.templateId(),
                row.reason(), "APPROVED", "[]", null, null);
    }

    @Transactional
    public Request reject(TenantPrincipal principal, UUID requestId, String reason) {
        RequestRow row = requestRow(principal.tenantId(), requestId);
        UUID targetUser = studentUser(principal.tenantId(), row.studentId());
        authorize(principal, row.institutionId(), "CERTIFICATE_APPROVE",
                targetUser == null ? RbacTarget.NONE : RbacTarget.of(targetUser));
        if (reason == null || reason.isBlank() || reason.length() > 1000) {
            throw new BusinessRuleViolationException("CERTIFICATE_REJECTION_REASON_REQUIRED",
                    "A rejection reason of up to 1,000 characters is required.");
        }
        if (!List.of("REQUESTED", "NO_DUES_PENDING", "APPROVED").contains(row.status())) {
            throw new BusinessRuleViolationException("CERTIFICATE_REJECTION_NOT_APPLICABLE",
                    "Only a pending or approved certificate request can be rejected.");
        }
        jdbc.update("""
                UPDATE app.certificate_request SET status='REJECTED',rejection_reason=?,
                       updated_by=?,updated_at=now()
                 WHERE tenant_id=? AND certificate_request_id=?
                """, reason.trim(), principal.userAccountId(), principal.tenantId(), requestId);
        audit.record(new AuditEntry(AuditEventType.APPROVAL, "CERTIFICATE_APPROVE",
                "CERTIFICATE_REQUEST", requestId, row.institutionId(),
                Map.of("status", row.status()), Map.of("status", "REJECTED", "reason", reason.trim()),
                1, "P", "SUCCESS"));
        return new Request(requestId, row.institutionId(), row.studentId(), row.templateId(),
                row.reason(), "REJECTED", "[]", null, reason.trim());
    }

    @Transactional(noRollbackFor = BusinessRuleViolationException.class)
    public Issuance prepare(TenantPrincipal principal, UUID requestId) {
        RequestRow row = requestRow(principal.tenantId(), requestId);
        authorize(principal, row.institutionId(), "CERTIFICATE_PREPARE", RbacTarget.NONE);
        if (!"APPROVED".equals(row.status())) {
            throw new BusinessRuleViolationException("CERTIFICATE_NOT_APPROVED", "Only an approved request can be prepared.");
        }
        NoDuesVerificationService.ClearanceResult clearance = verifyNoDues(row.studentId());
        if (!clearance.clear() && row.noDuesOverrideAt() == null) {
            updateDues(principal, requestId, clearance, "NO_DUES_PENDING");
            throw new BusinessRuleViolationException("NO_DUES_PENDING", "No-Dues clearance must be revalidated or explicitly overridden before issuance.");
        }
        String saved = jdbc.query("SELECT design_json::text FROM app.certificate_template WHERE tenant_id=? AND certificate_template_id=?",
                rs -> rs.next() ? rs.getString(1) : null, principal.tenantId(), row.templateId());
        if (saved != null) DesignRules.mustShowName(DesignRules.read(saved));
        String number = "CERT-" + LocalDate.now() + "-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
        UUID issuanceId = UUID.randomUUID();
        String code = certificateCode(principal.tenantId(), issuanceId, number);
        String hash = sha256(code);
        jdbc.update("""
                INSERT INTO app.certificate_issuance
                  (tenant_id,certificate_issuance_id,institution_id,certificate_request_id,
                   certificate_number,verification_code_hash,issued_by_user_id,created_by)
                VALUES (?,?,?,?,?,?,?,?)
                """, principal.tenantId(), issuanceId, row.institutionId(), requestId,
                number, hash, principal.userAccountId(), principal.userAccountId());
        jdbc.update("""
                UPDATE app.certificate_request SET status='ISSUED',updated_by=?,updated_at=now()
                 WHERE tenant_id=? AND certificate_request_id=?
                """, principal.userAccountId(), principal.tenantId(), requestId);
        audit.record(new AuditEntry(AuditEventType.CREATE, "CERTIFICATE_PREPARE",
                "CERTIFICATE_ISSUANCE", issuanceId, row.institutionId(), null,
                Map.of("certificateCode", number, "requestId", requestId.toString()), 1, "P", "SUCCESS"));
        return new Issuance(issuanceId, number, code,
                "/verify/certificate?code=" + code, OffsetDateTime.now());
    }

    @Transactional
    public List<IssuanceSummary> issuances(TenantPrincipal principal, UUID institutionId) {
        RbacPrincipal caller = new RbacPrincipal(principal.tenantId(), principal.userAccountId());
        RbacScope scope = permissions.targetScope(caller, institutionId, null);
        boolean staff = permissions.can(caller, "CERTIFICATE_PREPARE", scope, RbacTarget.NONE).allowed()
                || permissions.can(caller, "CERTIFICATE_REVOKE", scope, RbacTarget.NONE).allowed();
        boolean requester = !staff && permissions.can(caller, "CERTIFICATE_REQUEST", scope, RbacTarget.NONE).allowed();
        if (!staff && !requester) {
            throw new com.edu360.api.exception.UnauthorizedException("Certificate issuance access is not granted.");
        }
        // A student or parent sees only issued certificates of their own record or linked children (FN-56).
        String sql = """
                SELECT ci.certificate_issuance_id,ci.certificate_request_id,ci.certificate_number,ci.issued_at,ci.revoked_at,
                       (SELECT sp0.full_name FROM app.student_profile sp0
                         WHERE sp0.tenant_id=cr.tenant_id AND sp0.student_profile_id=cr.student_id),
                       """ + classLabelSql("cr.student_id") + """
                  FROM app.certificate_issuance ci
                  JOIN app.certificate_request cr ON cr.tenant_id=ci.tenant_id
                   AND cr.certificate_request_id=ci.certificate_request_id
                 WHERE ci.tenant_id=? AND ci.institution_id=?
                """ + (staff ? "" : """
                   AND cr.status='ISSUED'
                   AND EXISTS (SELECT 1 FROM app.student_profile sp
                                WHERE sp.tenant_id=cr.tenant_id AND sp.student_profile_id=cr.student_id
                                  AND """ + OWN_OR_GUARDIAN_SQL + ")") + " ORDER BY ci.issued_at DESC";
        org.springframework.jdbc.core.RowMapper<IssuanceSummary> mapRow = (rs, n) -> new IssuanceSummary(
                rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3),
                rs.getObject(4, OffsetDateTime.class), rs.getObject(5, OffsetDateTime.class),
                rs.getString(6), blankToNull(rs.getString(7)));
        List<IssuanceSummary> result = staff
                ? jdbc.query(sql, mapRow, principal.tenantId(), institutionId)
                : jdbc.query(sql, mapRow, principal.tenantId(), institutionId,
                        principal.userAccountId(), principal.userAccountId());
        String auditAction = !staff ? "CERTIFICATE_REQUEST"
                : permissions.can(caller, "CERTIFICATE_PREPARE", scope, RbacTarget.NONE).allowed()
                ? "CERTIFICATE_PREPARE" : "CERTIFICATE_REVOKE";
        audit.record(new AuditEntry(AuditEventType.SENSITIVE_VIEW, auditAction,
                "CERTIFICATE_ISSUANCE", institutionId, institutionId, null,
                Map.of("recordCount", result.size()), result.size(), "P", "SUCCESS"));
        return result;
    }

    private Map<String, Object> printableRow(TenantPrincipal principal, UUID issuanceId) {
        Map<String, Object> row = jdbc.query("""
                SELECT ci.institution_id,ci.certificate_number,ci.issued_at,ci.revoked_at,
                       cr.student_id,COALESCE(ci.design_snapshot_json->>'html',ct.template_html),ct.type,sp.full_name,
                       inst.institution_name,inst.institution_type,
                       CASE WHEN inst.institution_type='SCHOOL'
                            THEN COALESCE(NULLIF(concat_ws(' / ',sc.class_name,sec.section_name),''),'Not recorded')
                            ELSE COALESCE(NULLIF(concat_ws(' / ',p.program_name,sem.label),''),'Not recorded') END AS academic_group,
                       CASE WHEN inst.institution_type='SCHOOL' THEN 'Class / Section'
                            ELSE 'Program / Semester' END AS academic_group_label,
                       CASE WHEN ci.design_snapshot_json IS NOT NULL THEN ci.design_snapshot_json->>'design'
                            ELSE ct.design_json::text END AS design
                  FROM app.certificate_issuance ci
                  JOIN app.certificate_request cr ON cr.tenant_id=ci.tenant_id
                   AND cr.certificate_request_id=ci.certificate_request_id
                  JOIN app.certificate_template ct ON ct.tenant_id=cr.tenant_id
                   AND ct.certificate_template_id=cr.template_id
                  JOIN app.student_profile sp ON sp.tenant_id=cr.tenant_id
                   AND sp.student_profile_id=cr.student_id
                  JOIN app.institution inst ON inst.tenant_id=ci.tenant_id AND inst.institution_id=ci.institution_id
                  LEFT JOIN app.student_enrollment se ON se.tenant_id=sp.tenant_id
                   AND se.institution_id=sp.institution_id AND se.student_profile_id=sp.student_profile_id
                   AND se.outcome='IN_PROGRESS'
                  LEFT JOIN app.section sec ON sec.tenant_id=se.tenant_id
                   AND sec.institution_id=se.institution_id AND sec.section_id=se.section_id
                  LEFT JOIN app.school_class sc ON sc.tenant_id=sec.tenant_id
                   AND sc.institution_id=sec.institution_id AND sc.class_id=sec.class_id
                  LEFT JOIN app.semester sem ON sem.tenant_id=sec.tenant_id
                   AND sem.institution_id=sec.institution_id AND sem.semester_id=sec.semester_id
                  LEFT JOIN app.program_year py ON py.tenant_id=sem.tenant_id
                   AND py.institution_id=sem.institution_id AND py.program_year_id=sem.program_year_id
                  LEFT JOIN app.program p ON p.tenant_id=sp.tenant_id AND p.institution_id=sp.institution_id
                   AND p.program_id=COALESCE(sp.program_id,py.program_id)
                 WHERE ci.tenant_id=? AND ci.certificate_issuance_id=?
                """, rs -> rs.next() ? Map.ofEntries(
                Map.entry("institutionId", rs.getObject(1, UUID.class)),
                Map.entry("certificateNumber", rs.getString(2)),
                Map.entry("issuedAt", rs.getObject(3, OffsetDateTime.class)),
                Map.entry("revoked", rs.getObject(4) != null),
                Map.entry("studentId", rs.getObject(5, UUID.class)),
                Map.entry("templateHtml", rs.getString(6)),
                Map.entry("type", rs.getString(7)),
                Map.entry("studentName", rs.getString(8)),
                Map.entry("institutionName", rs.getString(9)),
                Map.entry("institutionType", rs.getString(10)),
                Map.entry("programName", rs.getString(11)),
                Map.entry("academicGroup", rs.getString(11)),
                Map.entry("academicGroupLabel", rs.getString(12)),
                Map.entry("design", rs.getString(13) == null ? "" : rs.getString(13))) : null,
                principal.tenantId(), issuanceId);
        if (row == null) throw new ResourceNotFoundException("Certificate issuance not found.");
        UUID printInstitution = (UUID) row.get("institutionId");
        RbacPrincipal printCaller = new RbacPrincipal(principal.tenantId(), principal.userAccountId());
        RbacScope printScope = permissions.targetScope(printCaller, printInstitution, null);
        if (!permissions.can(printCaller, "CERTIFICATE_PREPARE", printScope, RbacTarget.NONE).allowed()) {
            // FN-56: a student or parent may print their own / their child's issued certificate.
            if (!(permissions.can(printCaller, "CERTIFICATE_REQUEST", printScope, RbacTarget.NONE).allowed()
                    && isOwnOrGuardian(principal.tenantId(), principal.userAccountId(), (UUID) row.get("studentId")))) {
                authorize(principal, printInstitution, "CERTIFICATE_PREPARE", RbacTarget.NONE);
            }
        }
        audit.record(new AuditEntry(AuditEventType.SENSITIVE_VIEW, "CERTIFICATE_PREPARE",
                "CERTIFICATE_ISSUANCE", issuanceId, (UUID) row.get("institutionId"), null,
                Map.of("print", true, "revoked", row.get("revoked")), 1, "P", "SUCCESS"));
        return row;
    }

    /** The placed design with real values; null for an older HTML certificate. */
    private DocumentPrinter.Job printJob(TenantPrincipal principal, UUID issuanceId, Map<String, Object> row) {
        String saved = (String) row.getOrDefault("design", "");
        if (saved.isBlank()) return null;
        UUID tenantId = principal.tenantId(), institutionId = (UUID) row.get("institutionId"), studentId = (UUID) row.get("studentId");
        var design = printer.open(saved, null);
        String number = (String) row.get("certificateNumber");
        String address = reader.webAddress(tenantId, "/verify/certificate?code=" + certificateCode(tenantId, issuanceId, number));
        Map<String, String> fields = new java.util.HashMap<>(reader.student(tenantId, studentId));
        fields.put("fullName", (String) row.get("studentName"));
        fields.put("institutionName", (String) row.get("institutionName"));
        fields.put("certificateNumber", number);
        fields.put("certificateType", DocumentDesignService.typeName((String) row.get("type")));
        fields.put("issueDate", issueDate(row));
        fields.put("programName", (String) row.get("programName"));
        fields.put("academicGroup", (String) row.get("academicGroup"));
        fields.put("academicGroupLabel", (String) row.get("academicGroupLabel"));
        fields.put("verificationUrl", address);
        DesignData data = new DesignData(fields, address, number, reader.photo(tenantId, institutionId, "STUDENT", studentId, null, DocumentDataReader.photoDots(design)),
                reader.logo(tenantId), reader.pictures(tenantId, institutionId, design), false);
        return new DocumentPrinter.Job(Boolean.TRUE.equals(row.get("revoked")) ? printer.markRevoked(design) : design, data);
    }

    private static String issueDate(Map<String, Object> row) {
        return DocumentDataReader.date(((OffsetDateTime) row.get("issuedAt"))
                .atZoneSameInstant(java.time.ZoneId.of("Asia/Kolkata")).toLocalDate());
    }

    @Transactional
    public byte[] pdf(TenantPrincipal principal, UUID issuanceId) {
        DocumentPrinter.Job job = printJob(principal, issuanceId, printableRow(principal, issuanceId));
        if (job == null) throw new BusinessRuleViolationException("CERTIFICATE_PDF_NOT_AVAILABLE",
                "This certificate uses the older HTML form, which has no PDF. Open it and use Print instead.");
        return printer.toPdf(List.of(job));
    }

    @Transactional
    public String renderIssuance(TenantPrincipal principal, UUID issuanceId) {
        Map<String, Object> row = printableRow(principal, issuanceId);
        DocumentPrinter.Job job = printJob(principal, issuanceId, row);
        if (job != null) return printer.toPrintPage(job, "Certificate " + row.get("certificateNumber"));
        String code = certificateCode(principal.tenantId(), issuanceId, (String) row.get("certificateNumber"));
        String html = (String) row.get("templateHtml");
        html = html.replace("{{studentName}}", html((String) row.get("studentName")))
                .replace("{{programName}}", html((String) row.get("programName")))
                .replace("{{academicGroup}}", html((String) row.get("academicGroup")))
                .replace("{{academicGroupLabel}}", html((String) row.get("academicGroupLabel")))
                .replace("{{certificateNumber}}", html((String) row.get("certificateNumber")))
                .replace("{{certificateType}}", html(DocumentDesignService.typeName((String) row.get("type"))))
                .replace("{{institutionName}}", html((String) row.get("institutionName")))
                .replace("{{issueDate}}", html(issueDate(row)))
                .replace("{{verificationUrl}}", html(reader.webAddress(principal.tenantId(), "/verify/certificate?code=" + code)))
                .replace("{{verificationCode}}", html(code));
        if (Boolean.TRUE.equals(row.get("revoked"))) {
            html = "<div role='alert'>REVOKED CERTIFICATE</div>" + html;
        }
        return """
                <!doctype html><html><head><meta charset="utf-8">
                <meta http-equiv="Content-Security-Policy" content="default-src 'none'; style-src 'unsafe-inline'; img-src data:; font-src data:">
                </head><body>%s</body></html>
                """.formatted(html);
    }

    @Transactional
    public void overrideNoDues(TenantPrincipal principal, UUID requestId, String reason) {
        RequestRow row = requestRow(principal.tenantId(), requestId);
        if(principal.userAccountId().equals(row.createdByUserId()))
            throw new BusinessRuleViolationException("CERTIFICATE_SELF_OVERRIDE_FORBIDDEN",
                    "The person who requested this certificate cannot override its No-Dues blocker. Ask another authorised Principal.");
        UUID studentUser = studentUser(principal.tenantId(), row.studentId());
        if (studentUser != null && studentUser.equals(principal.userAccountId())) {
            throw new BusinessRuleViolationException("SELF_OVERRIDE_FORBIDDEN",
                    "A student cannot override their own No-Dues clearance.");
        }
        authorize(principal, row.institutionId(), "NO_DUES_OVERRIDE", RbacTarget.NONE);
        if (reason == null || reason.isBlank() || reason.length() > 1000) {
            throw new BusinessRuleViolationException("OVERRIDE_REASON_REQUIRED", "A reason is required for a No-Dues override.");
        }
        if (!"NO_DUES_PENDING".equals(row.status())) {
            throw new BusinessRuleViolationException("NO_DUES_OVERRIDE_NOT_APPLICABLE",
                    "No-Dues override is available only for a request blocked by clearance.");
        }
        jdbc.update("""
                UPDATE app.certificate_request SET status='APPROVED',
                       no_dues_override_by_user_id=?,no_dues_override_at=now(),
                       no_dues_override_reason=?,updated_by=?,updated_at=now()
                 WHERE tenant_id=? AND certificate_request_id=?
                """, principal.userAccountId(), reason.trim(), principal.userAccountId(),
                principal.tenantId(), requestId);
        audit.record(new AuditEntry(AuditEventType.APPROVAL, "NO_DUES_OVERRIDE",
                "CERTIFICATE_REQUEST", requestId, row.institutionId(),
                Map.of("status", row.status()), Map.of("status", "APPROVED", "overrideReason", reason.trim()),
                1, "H", "SUCCESS"));
    }

    @Transactional
    public void revoke(TenantPrincipal principal, UUID issuanceId, String reason) {
        Map<String, Object> row = jdbc.query("""
                SELECT ci.institution_id,cr.student_id,sp.user_account_id,ci.revoked_at
                  FROM app.certificate_issuance ci
                  JOIN app.certificate_request cr ON cr.tenant_id=ci.tenant_id
                   AND cr.certificate_request_id=ci.certificate_request_id
                  JOIN app.student_profile sp ON sp.tenant_id=cr.tenant_id
                   AND sp.student_profile_id=cr.student_id
                 WHERE ci.tenant_id=? AND ci.certificate_issuance_id=?
                """, rs -> rs.next() ? Map.of(
                "institutionId", rs.getObject(1, UUID.class),
                "studentId", rs.getObject(2, UUID.class),
                "userId", rs.getObject(3, UUID.class) == null ? "" : rs.getObject(3, UUID.class).toString(),
                "revoked", rs.getObject(4) != null) : null, principal.tenantId(), issuanceId);
        if (row == null) throw new ResourceNotFoundException("Certificate issuance not found.");
        if (Boolean.TRUE.equals(row.get("revoked"))) throw new BusinessRuleViolationException("CERTIFICATE_ALREADY_REVOKED", "Certificate is already revoked.");
        String userId = (String) row.get("userId");
        authorize(principal, (UUID) row.get("institutionId"), "CERTIFICATE_REVOKE",
                userId.isBlank() ? RbacTarget.NONE : RbacTarget.of(UUID.fromString(userId)));
        if (reason == null || reason.isBlank() || reason.length() > 1000) {
            throw new BusinessRuleViolationException("REVOCATION_REASON_REQUIRED", "A revocation reason is required.");
        }
        jdbc.update("""
                UPDATE app.certificate_issuance SET revoked_at=now(),revoked_by_user_id=?,revocation_reason=?
                 WHERE tenant_id=? AND certificate_issuance_id=? AND revoked_at IS NULL
                """, principal.userAccountId(), reason.trim(), principal.tenantId(), issuanceId);
        audit.record(new AuditEntry(AuditEventType.APPROVAL, "CERTIFICATE_REVOKE",
                "CERTIFICATE_ISSUANCE", issuanceId, (UUID) row.get("institutionId"), null,
                Map.of("revocationReason", reason.trim()), 1, "H", "SUCCESS"));
    }

    @Transactional(readOnly = true)
    public PublicVerification verifyPublic(String code) {
        // CI-026 (decided 22 Dec 2026): people verify with the number printed on the certificate
        // (CERT-YYYY-MM-DD-XXXXXXXX). Exact format only; same limited result and rate limit as the signed code.
        if (code != null && CERTIFICATE_NUMBER.matcher(code.trim()).matches()) {
            return jdbc.query("""
                    SELECT verification_status,student_name,program_name,certificate_type,issued_at,institution_name
                      FROM app.fn_public_certificate_verify_by_number(?)
                    """, rs -> rs.next() ? new PublicVerification(rs.getString(1), rs.getString(2),
                    rs.getString(3), rs.getString(4), rs.getObject(5, OffsetDateTime.class), rs.getString(6)) : null,
                    code.trim().toUpperCase(java.util.Locale.ROOT));
        }
        if (code == null || code.length() < 32 || code.length() > 256
                || !code.matches("[A-Za-z0-9_.-]+")) {
            throw new ResourceNotFoundException("Certificate not found.");
        }
        String hash = sha256(code);
        return jdbc.query("""
                SELECT verification_status,student_name,program_name,certificate_type,issued_at,institution_name
                  FROM app.fn_public_certificate_verify(?::char(64))
                """, rs -> rs.next() ? new PublicVerification(rs.getString(1), rs.getString(2),
                rs.getString(3), rs.getString(4), rs.getObject(5, OffsetDateTime.class), rs.getString(6)) : null,
                hash);
    }

    private record RequestRow(UUID institutionId, UUID studentId, UUID templateId, String type,
            String reason, String status, OffsetDateTime noDuesOverrideAt,UUID createdByUserId) { }

    private RequestRow requestRow(UUID tenantId, UUID requestId) {
        RequestRow row = jdbc.query("""
                SELECT cr.institution_id,cr.student_id,cr.template_id,ct.type,cr.reason,cr.status,cr.no_dues_override_at,cr.created_by
                  FROM app.certificate_request cr
                  JOIN app.certificate_template ct ON ct.tenant_id=cr.tenant_id
                   AND ct.certificate_template_id=cr.template_id
                 WHERE cr.tenant_id=? AND cr.certificate_request_id=?
                """, rs -> rs.next() ? new RequestRow(rs.getObject(1, UUID.class),
                rs.getObject(2, UUID.class), rs.getObject(3, UUID.class), rs.getString(4),
                rs.getString(5), rs.getString(6), rs.getObject(7, OffsetDateTime.class),
                rs.getObject(8,UUID.class)) : null, tenantId, requestId);
        if (row == null) {
            throw new ResourceNotFoundException("Certificate request " + requestId + " was not found.");
        }
        return row;
    }

    private static String blankToNull(String v) { return v == null || v.isBlank() ? null : v; }

    private UUID studentUser(UUID tenantId, UUID studentId) {
        return jdbc.query("""
                SELECT user_account_id FROM app.student_profile
                 WHERE tenant_id=? AND student_profile_id=?
                """, rs -> rs.next() ? rs.getObject(1, UUID.class) : null,
                tenantId, studentId);
    }

    private NoDuesVerificationService.ClearanceResult verifyNoDues(UUID studentId) {
        // The master product specification requires clearance before a transfer certificate
        // or other certificates; every certificate type therefore runs the same three-way check.
        return noDues.verifyClearance(studentId);
    }

    private String serializeDues(NoDuesVerificationService.ClearanceResult clearance) {
        try { return mapper.writeValueAsString(clearance.items()); }
        catch (JsonProcessingException ex) { throw new IllegalStateException("Could not serialize No-Dues result.", ex); }
    }

    private void updateDues(TenantPrincipal principal, UUID requestId,
            NoDuesVerificationService.ClearanceResult clearance, String status) {
        try {
            jdbc.update("""
                    UPDATE app.certificate_request SET status=?,dues_json=?::jsonb,
                           updated_by=?,updated_at=now()
                     WHERE tenant_id=? AND certificate_request_id=?
                    """, status, mapper.writeValueAsString(clearance.items()), principal.userAccountId(),
                    principal.tenantId(), requestId);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Could not serialize No-Dues result.", ex);
        }
    }

    @Transactional(readOnly = true)
    public NoDuesVerificationService.ClearanceResult verifyNoDues(TenantPrincipal principal, UUID studentId) {
        UUID institutionId = jdbc.query("""
                SELECT institution_id FROM app.student_profile
                 WHERE tenant_id=? AND student_profile_id=?
                """, rs -> rs.next() ? rs.getObject(1, UUID.class) : null, principal.tenantId(), studentId);
        if (institutionId == null) throw new ResourceNotFoundException("Student not found.");
        authorize(principal, institutionId, "CERTIFICATE_REQUEST", RbacTarget.NONE);
        return noDues.verifyClearance(studentId);
    }

    private RbacScope authorize(TenantPrincipal principal, UUID institutionId, String action, RbacTarget target) {
        RbacPrincipal caller = new RbacPrincipal(principal.tenantId(), principal.userAccountId());
        RbacScope scope = permissions.targetScope(caller, institutionId, null);
        permissions.authorize(caller, action, scope, target);
        return scope;
    }

    private String certificateCode(UUID tenantId, UUID issuanceId, String certificateNumber) {
        if (signingSecret == null || signingSecret.length() < 32) {
            throw new BusinessRuleViolationException("DOCUMENT_SIGNING_NOT_CONFIGURED",
                    "The certificate signing key is not configured with at least 32 characters.");
        }
        String payload = tenantId + "|" + issuanceId + "|" + certificateNumber;
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(signingSecret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            String encoded = Base64.getUrlEncoder().withoutPadding()
                    .encodeToString(payload.getBytes(StandardCharsets.UTF_8));
            String signature = Base64.getUrlEncoder().withoutPadding()
                    .encodeToString(mac.doFinal(payload.getBytes(StandardCharsets.UTF_8)));
            return encoded + "." + signature;
        } catch (Exception ex) {
            throw new IllegalStateException("Could not sign certificate verification code.", ex);
        }
    }

    private static String html(String value) {
        if (value == null) return "";
        return value.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
                .replace("\"", "&quot;").replace("'", "&#39;");
    }

    private static String sha256(String value) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception ex) {
            throw new IllegalStateException("SHA-256 is unavailable.", ex);
        }
    }
}
