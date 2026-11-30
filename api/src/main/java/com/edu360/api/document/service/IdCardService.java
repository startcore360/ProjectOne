package com.edu360.api.document.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDate;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.edu360.api.files.FileObject;
import com.edu360.api.files.FileObjectId;
import com.edu360.api.files.FileObjectRepository;
import com.edu360.api.files.LocalFileStorage;
import com.edu360.api.audit.AuditEntry;
import com.edu360.api.audit.AuditEventType;
import com.edu360.api.audit.AuditLogService;
import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.exception.BusinessRuleViolationException;
import com.edu360.api.exception.ResourceNotFoundException;
import com.edu360.api.rbac.PermissionEvaluatorService;
import com.edu360.api.rbac.RbacPrincipal;
import com.edu360.api.rbac.RbacScope;
import com.edu360.api.rbac.RbacTarget;

@Service
public class IdCardService {
    private final JdbcTemplate jdbc;
    private final PermissionEvaluatorService permissions;
    private final AuditLogService audit;
    private final IdCardRenderer renderer;
    private final ObjectMapper mapper;
    private final String signingSecret;
    private final FileObjectRepository fileObjects;
    private final LocalFileStorage fileStorage;

    public IdCardService(JdbcTemplate jdbc, PermissionEvaluatorService permissions,
            AuditLogService audit, IdCardRenderer renderer, ObjectMapper mapper,
            FileObjectRepository fileObjects, LocalFileStorage fileStorage,
            @Value("${edu360.documents.signing-secret:}") String signingSecret) {
        this.jdbc = jdbc;
        this.permissions = permissions;
        this.audit = audit;
        this.renderer = renderer;
        this.mapper = mapper;
        this.fileObjects = fileObjects;
        this.fileStorage = fileStorage;
        this.signingSecret = signingSecret;
    }

    public record Template(UUID templateId, UUID institutionId, String name, String layout,
            String backgroundImageRef, String fieldsConfigJson, String status, Integer rowVersion) { }
    public record Card(UUID issuanceId, UUID institutionId, UUID userId, UUID profileId, String subjectType,
            String cardNumber, LocalDate issueDate, LocalDate expiryDate, String status, String qrToken,
            String fullName, String profileCode, String institutionName, String layout, String fieldsConfigJson) { }
    public record Replacement(UUID replacementId, UUID originalIssuanceId, String reason,
            String status, UUID replacementIssuanceId) { }
    public record PublicVerification(boolean valid,String verificationStatus,String cardholderName,
            String institutionName,String cardNumber,LocalDate issueDate,LocalDate expiryDate) { }
    private record Profile(UUID userId, UUID institutionId, UUID studentProfileId,
            UUID staffProfileId, String fullName, String profileCode) { }

    @Transactional(readOnly = true)
    public List<Template> templates(TenantPrincipal principal, UUID institutionId) {
        RbacPrincipal caller = new RbacPrincipal(principal.tenantId(), principal.userAccountId());
        RbacScope scope = permissions.targetScope(caller, institutionId, null);
        if (!permissions.can(caller, "ID_CARD_ISSUE", scope, RbacTarget.NONE).allowed()
                && !permissions.can(caller, "ID_CARD_TEMPLATE_MANAGE", scope, RbacTarget.NONE).allowed()) {
            throw new com.edu360.api.exception.UnauthorizedException("Identity-card template access is not granted.");
        }
        return jdbc.query("""
                SELECT id_card_template_id,institution_id,name,layout,background_image_ref,
                       fields_config_json::text,status,row_version
                  FROM app.id_card_template
                 WHERE tenant_id=? AND institution_id=?
                 ORDER BY name
                """, (rs, n) -> new Template(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class),
                rs.getString(3), rs.getString(4), rs.getString(5), rs.getString(6),
                rs.getString(7), rs.getInt(8)), principal.tenantId(), institutionId);
    }

    @Transactional
    public Template createTemplate(TenantPrincipal principal, UUID institutionId, String name,
            String layout, String backgroundImageRef, String fieldsConfigJson) {
        authorize(principal, institutionId, "ID_CARD_TEMPLATE_MANAGE", RbacTarget.NONE);
        if (name == null || name.isBlank() || name.length() > 100
                || !List.of("PORTRAIT", "LANDSCAPE").contains(layout)) {
            throw new BusinessRuleViolationException("ID_CARD_TEMPLATE_INVALID", "Provide a template name and PORTRAIT or LANDSCAPE layout.");
        }
        JsonNode fields;
        try { fields = mapper.readTree(fieldsConfigJson == null ? "{}" : fieldsConfigJson); }
        catch (Exception ex) { throw new BusinessRuleViolationException("ID_CARD_TEMPLATE_INVALID", "Field configuration must be valid JSON."); }
        if (fields == null || !fields.isObject()) {
            throw new BusinessRuleViolationException("ID_CARD_TEMPLATE_INVALID", "Field configuration must be a JSON object.");
        }
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO app.id_card_template
                  (tenant_id,id_card_template_id,institution_id,name,layout,background_image_ref,
                   fields_config_json,status,created_by,updated_by)
                VALUES (?,?,?,?,?,?,?::jsonb,'ACTIVE',?,?)
                """, principal.tenantId(), id, institutionId, name.trim(), layout,
                backgroundImageRef, fields.toString(), principal.userAccountId(), principal.userAccountId());
        audit.record(new AuditEntry(AuditEventType.CREATE, "ID_CARD_TEMPLATE_MANAGE",
                "ID_CARD_TEMPLATE", id, institutionId, null, Map.of("layout", layout), 1, "P", "SUCCESS"));
        return new Template(id, institutionId, name.trim(), layout, backgroundImageRef,
                fields.toString(), "ACTIVE", 1);
    }

    @Transactional
    public Template updateTemplate(TenantPrincipal principal, UUID templateId, String name,
            String layout, String backgroundImageRef, String fieldsConfigJson, int expectedVersion) {
        Template existing = template(principal.tenantId(), templateId);
        authorize(principal, existing.institutionId(), "ID_CARD_TEMPLATE_MANAGE", RbacTarget.NONE);
        if (name == null || name.isBlank() || name.length() > 100
                || !List.of("PORTRAIT", "LANDSCAPE").contains(layout)) {
            throw new BusinessRuleViolationException("ID_CARD_TEMPLATE_INVALID", "Template name or layout is invalid.");
        }
        JsonNode fields;
        try { fields = mapper.readTree(fieldsConfigJson == null ? "{}" : fieldsConfigJson); }
        catch (Exception ex) { throw new BusinessRuleViolationException("ID_CARD_TEMPLATE_INVALID", "Field configuration must be valid JSON."); }
        if (fields == null || !fields.isObject()) throw new BusinessRuleViolationException("ID_CARD_TEMPLATE_INVALID", "Field configuration must be a JSON object.");
        int changed = jdbc.update("""
                UPDATE app.id_card_template SET name=?,layout=?,background_image_ref=?,fields_config_json=?::jsonb,
                       updated_by=?,updated_at=now()
                 WHERE tenant_id=? AND id_card_template_id=? AND row_version=?
                """, name.trim(), layout, backgroundImageRef, fields.toString(), principal.userAccountId(),
                principal.tenantId(), templateId, expectedVersion);
        if (changed == 0) throw new BusinessRuleViolationException("VERSION_CONFLICT", "The template changed; reload before saving.");
        audit.record(new AuditEntry(AuditEventType.EDIT, "ID_CARD_TEMPLATE_MANAGE",
                "ID_CARD_TEMPLATE", templateId, existing.institutionId(), Map.of("rowVersion", expectedVersion),
                Map.of("layout", layout), 1, "P", "SUCCESS"));
        return template(principal.tenantId(), templateId);
    }

    @Transactional
    public Card issue(TenantPrincipal principal, UUID institutionId, String subjectType,
            UUID profileId, UUID templateId, LocalDate expiryDate) {
        authorize(principal, institutionId, "ID_CARD_ISSUE", RbacTarget.NONE);
        Profile profile = profile(principal.tenantId(), institutionId, subjectType, profileId);
        return createIssuance(principal, institutionId, profile, templateId, expiryDate, "ID_CARD_ISSUE");
    }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> batchAudiences(TenantPrincipal principal, UUID institutionId, String kind) {
        authorize(principal, institutionId, "ID_CARD_ISSUE", RbacTarget.NONE);
        if ("CLASS".equals(kind)) {
            return jdbc.queryForList("""
                    SELECT class_id AS value,class_name AS label
                      FROM app.school_class
                     WHERE tenant_id=? AND institution_id=? AND status='ACTIVE'
                     ORDER BY class_name
                    """, principal.tenantId(), institutionId);
        }
        if ("SECTION".equals(kind)) {
            return jdbc.queryForList("""
                    SELECT s.section_id AS value,
                           concat(c.class_name,' · ',s.section_name) AS label
                      FROM app.section s
                      JOIN app.school_class c ON c.tenant_id=s.tenant_id
                       AND c.institution_id=s.institution_id AND c.class_id=s.class_id
                     WHERE s.tenant_id=? AND s.institution_id=? AND s.status='ACTIVE'
                     ORDER BY c.class_name,s.section_name
                    """, principal.tenantId(), institutionId);
        }
        throw new BusinessRuleViolationException("ID_CARD_BATCH_AUDIENCE_INVALID",
                "Choose a class or section for a student identity-card batch.");
    }

    @Transactional
    public List<Card> issueStudentBatch(TenantPrincipal principal, UUID institutionId,
            String audienceKind, UUID audienceId, UUID templateId, LocalDate expiryDate) {
        authorize(principal, institutionId, "ID_CARD_ISSUE", RbacTarget.NONE);
        if (!List.of("CLASS", "SECTION").contains(audienceKind) || audienceId == null || templateId == null) {
            throw new BusinessRuleViolationException("ID_CARD_BATCH_AUDIENCE_INVALID",
                    "Choose a class or section and an active identity-card template.");
        }
        Template selectedTemplate = template(principal.tenantId(), templateId);
        if (!institutionId.equals(selectedTemplate.institutionId()) || !"ACTIVE".equals(selectedTemplate.status())) {
            throw new ResourceNotFoundException("Identity-card template not found in this institution.");
        }
        String scopePredicate = "CLASS".equals(audienceKind) ? "sec.class_id=?" : "sec.section_id=?";
        List<UUID> profileIds = jdbc.query("""
                SELECT DISTINCT sp.student_profile_id
                  FROM app.student_profile sp
                  JOIN app.student_enrollment se ON se.tenant_id=sp.tenant_id
                   AND se.student_profile_id=sp.student_profile_id
                   AND se.institution_id=sp.institution_id AND se.outcome='IN_PROGRESS'
                  JOIN app.section sec ON sec.tenant_id=se.tenant_id
                   AND sec.institution_id=se.institution_id AND sec.section_id=se.section_id
                 WHERE sp.tenant_id=? AND sp.institution_id=? AND sp.status='ACTIVE'
                   AND sec.status='ACTIVE' AND """ + scopePredicate + """
                 ORDER BY sp.student_profile_id
                 LIMIT 501
                """, (rs, row) -> rs.getObject(1, UUID.class),
                principal.tenantId(), institutionId, audienceId);
        if (profileIds.isEmpty()) {
            throw new BusinessRuleViolationException("ID_CARD_BATCH_EMPTY",
                    "No actively enrolled students were found in this class or section. Check enrollment records and try again.");
        }
        if (profileIds.size() > 500) {
            throw new BusinessRuleViolationException("ID_CARD_BATCH_LIMIT",
                    "A batch can issue at most 500 student cards. Choose a smaller section or process the class in sections.");
        }
        List<Card> issued = profileIds.stream()
                .map(profileId -> createIssuance(principal, institutionId,
                        profile(principal.tenantId(), institutionId, "STUDENT", profileId),
                        templateId, expiryDate, "ID_CARD_ISSUE"))
                .toList();
        audit.record(new AuditEntry(AuditEventType.CREATE, "ID_CARD_ISSUE",
                "ID_CARD_ISSUANCE", null, institutionId, null,
                Map.of("audienceKind", audienceKind, "audienceId", audienceId.toString(),
                        "recordCount", issued.size()), issued.size(), "P", "SUCCESS"));
        return issued;
    }

    @Transactional(readOnly=true)
    public List<Map<String,Object>> scopeOptions(TenantPrincipal principal,UUID institutionId,String scopeType) {
        authorize(principal,institutionId,"ID_CARD_ISSUE",RbacTarget.NONE);
        String sql=switch(scopeType==null?"":scopeType) {
            case "CLASS" -> "SELECT class_id AS value,class_name AS label FROM app.school_class WHERE tenant_id=? AND institution_id=? ORDER BY class_name";
            case "SECTION" -> "SELECT section_id AS value,section_name AS label FROM app.section WHERE tenant_id=? AND institution_id=? ORDER BY section_name";
            case "PROGRAM" -> "SELECT program_id AS value,program_name AS label FROM app.program WHERE tenant_id=? AND institution_id=? ORDER BY program_name";
            case "SEMESTER" -> "SELECT semester_id AS value,label FROM app.semester WHERE tenant_id=? AND institution_id=? ORDER BY label";
            default -> throw new BusinessRuleViolationException("ID_CARD_BATCH_SCOPE_INVALID","Choose a class, section, program or semester.");
        };
        return jdbc.queryForList(sql,principal.tenantId(),institutionId);
    }

    @Transactional
    public List<Card> issueBatch(TenantPrincipal principal,UUID institutionId,String scopeType,UUID scopeId,
            UUID templateId,LocalDate expiryDate) {
        authorize(principal,institutionId,"ID_CARD_ISSUE",RbacTarget.NONE);
        if(scopeId==null||!List.of("CLASS","SECTION","PROGRAM","SEMESTER").contains(scopeType))
            throw new BusinessRuleViolationException("ID_CARD_BATCH_SCOPE_INVALID","Choose a class, section, program or semester.");
        String predicate=switch(scopeType) {
            case "CLASS" -> "sec.class_id=?";
            case "SECTION" -> "sec.section_id=?";
            case "PROGRAM" -> "pr.program_id=?";
            case "SEMESTER" -> "sem.semester_id=?";
            default -> throw new BusinessRuleViolationException("ID_CARD_BATCH_SCOPE_INVALID","Choose a supported academic group.");
        };
        List<UUID> profileIds=jdbc.query("""
            SELECT DISTINCT sp.student_profile_id
              FROM app.student_profile sp
              JOIN app.student_enrollment se ON se.tenant_id=sp.tenant_id
                AND se.student_profile_id=sp.student_profile_id AND se.institution_id=sp.institution_id
                AND se.outcome='IN_PROGRESS'
              JOIN app.section sec ON sec.tenant_id=se.tenant_id AND sec.institution_id=se.institution_id
                AND sec.section_id=se.section_id
              LEFT JOIN app.semester sem ON sem.tenant_id=sec.tenant_id AND sem.institution_id=sec.institution_id
                AND sem.semester_id=sec.semester_id
              LEFT JOIN app.program_year py ON py.tenant_id=sem.tenant_id AND py.institution_id=sem.institution_id
                AND py.program_year_id=sem.program_year_id
              LEFT JOIN app.program pr ON pr.tenant_id=py.tenant_id AND pr.institution_id=py.institution_id
                AND pr.program_id=py.program_id
             WHERE sp.tenant_id=? AND sp.institution_id=? AND sp.status='ACTIVE'
               AND sp.user_account_id IS NOT NULL AND """+predicate+"""
               AND NOT EXISTS(SELECT 1 FROM app.id_card_issuance i
                 WHERE i.tenant_id=sp.tenant_id AND i.institution_id=sp.institution_id
                   AND i.user_id=sp.user_account_id AND i.status='ACTIVE')
             ORDER BY sp.student_profile_id LIMIT 101
            """,(rs,n)->rs.getObject(1,UUID.class),principal.tenantId(),institutionId,scopeId);
        if(profileIds.isEmpty()) throw new BusinessRuleViolationException("ID_CARD_BATCH_EMPTY","No eligible students without an active card were found in this academic group.");
        if(profileIds.size()>100) throw new BusinessRuleViolationException("ID_CARD_BATCH_LIMIT","This batch contains more than 100 eligible students. Choose a smaller Class, Section, Program or Semester group and submit the remaining group separately.");
        List<Card> issued=profileIds.stream().map(id->{
            Profile person=profile(principal.tenantId(),institutionId,"STUDENT",id);
            return createIssuance(principal,institutionId,person,templateId,expiryDate,"ID_CARD_ISSUE");
        }).toList();
        audit.record(new AuditEntry(AuditEventType.EXPORT,"ID_CARD_ISSUE","ID_CARD_ISSUANCE",
            issued.getFirst().issuanceId(),institutionId,null,Map.of("batchCount",issued.size(),"scopeType",scopeType),issued.size(),"P","SUCCESS"));
        return issued;
    }

    @Transactional
    public List<Card> cards(TenantPrincipal principal, UUID institutionId) {
        RbacPrincipal caller = new RbacPrincipal(principal.tenantId(), principal.userAccountId());
        RbacScope scope = permissions.targetScope(caller, institutionId, null);
        boolean canIssue = permissions.can(caller, "ID_CARD_ISSUE", scope, RbacTarget.NONE).allowed();
        boolean canExport = permissions.can(caller, "ID_CARD_EXPORT", scope, RbacTarget.NONE).allowed();
        boolean canRequestOwn = permissions.can(caller, "ID_CARD_REPLACEMENT_REQUEST", scope, RbacTarget.NONE).allowed();
        if (!canIssue && !canExport && !canRequestOwn) {
            throw new com.edu360.api.exception.UnauthorizedException("Identity-card listing is not granted.");
        }
        List<UUID> ids = (canIssue || canExport)
                ? jdbc.query("""
                    SELECT id_card_issuance_id FROM app.id_card_issuance
                     WHERE tenant_id=? AND institution_id=? ORDER BY issue_date DESC
                    """, (rs, n) -> rs.getObject(1, UUID.class), principal.tenantId(), institutionId)
                : jdbc.query("""
                    SELECT id_card_issuance_id FROM app.id_card_issuance
                     WHERE tenant_id=? AND institution_id=? AND user_id=? ORDER BY issue_date DESC
                    """, (rs, n) -> rs.getObject(1, UUID.class), principal.tenantId(), institutionId, principal.userAccountId());
        List<Card> result = ids.stream().map(id -> card(principal.tenantId(), id)).toList();
        String auditAction = canIssue ? "ID_CARD_ISSUE" : canExport ? "ID_CARD_EXPORT" : "ID_CARD_REPLACEMENT_REQUEST";
        audit.record(new AuditEntry(AuditEventType.SENSITIVE_VIEW, auditAction,
                "ID_CARD_ISSUANCE", null, institutionId, null,
                Map.of("recordCount", result.size()), result.size(), "P", "SUCCESS"));
        return result;
    }

    @Transactional
    public Replacement requestReplacement(TenantPrincipal principal, UUID issuanceId,
            String reason, UUID feeReceiptId) {
        Card original = card(principal.tenantId(), issuanceId);
        if (!"ACTIVE".equals(original.status())
                || (original.expiryDate() != null && original.expiryDate().isBefore(LocalDate.now()))) {
            throw new BusinessRuleViolationException("ID_CARD_NOT_REPLACEABLE",
                    "Only an active, unexpired identity card can be submitted for replacement.");
        }
        RbacTarget target = RbacTarget.of(original.userId());
        boolean ownRequest = principal.userAccountId().equals(original.userId());
        authorize(principal, original.institutionId(),
                ownRequest ? "ID_CARD_REPLACEMENT_REQUEST" : "ID_CARD_REPLACE", target);
        if (reason == null || reason.isBlank() || reason.length() > 1000) {
            throw new BusinessRuleViolationException("REPLACEMENT_REASON_REQUIRED", "A replacement reason is required.");
        }
        if (feeReceiptId == null) {
            throw new BusinessRuleViolationException("REPLACEMENT_FEE_RECEIPT_REQUIRED",
                    "A valid, issued fee receipt is required for an identity-card replacement.");
        }
        verifyReplacementFeeReceipt(principal.tenantId(), original.institutionId(), issuanceId, feeReceiptId);
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO app.id_card_replacement
                  (tenant_id,id_card_replacement_id,institution_id,original_issuance_id,reason,
                   fee_receipt_id,status,created_by,updated_by)
                VALUES (?,?,?,?,?,?,'REQUESTED',?,?)
                """, principal.tenantId(), id, original.institutionId(), issuanceId, reason.trim(),
                feeReceiptId, principal.userAccountId(), principal.userAccountId());
        audit.record(new AuditEntry(AuditEventType.CREATE,
                ownRequest ? "ID_CARD_REPLACEMENT_REQUEST" : "ID_CARD_REPLACE",
                "ID_CARD_REPLACEMENT", id, original.institutionId(), null,
                Map.of("originalIssuanceId", issuanceId.toString()), 1, "P", "SUCCESS"));
        return new Replacement(id, issuanceId, reason.trim(), "REQUESTED", null);
    }

    @Transactional
    public Replacement requestReplacementByReceiptNumber(TenantPrincipal principal,UUID issuanceId,
            String reason,String receiptNumber) {
        Card original=card(principal.tenantId(),issuanceId);
        if(receiptNumber==null||receiptNumber.isBlank()||receiptNumber.length()>80)
            throw new BusinessRuleViolationException("REPLACEMENT_FEE_RECEIPT_REQUIRED","Enter the receipt number shown on the paid replacement receipt.");
        UUID receiptId=jdbc.query("""
            SELECT r.receipt_id
              FROM app.receipt r
              JOIN app.payment p ON p.tenant_id=r.tenant_id AND p.payment_id=r.payment_id
              JOIN app.payment_allocation pa ON pa.tenant_id=p.tenant_id AND pa.payment_id=p.payment_id
              JOIN app.student_installment si ON si.tenant_id=pa.tenant_id AND si.student_installment_id=pa.student_installment_id
              JOIN app.student_fee_account sfa ON sfa.tenant_id=si.tenant_id AND sfa.student_fee_account_id=si.student_fee_account_id
              JOIN app.student_profile sp ON sp.tenant_id=sfa.tenant_id AND sp.student_profile_id=sfa.student_profile_id
             WHERE r.tenant_id=? AND r.institution_id=? AND r.receipt_number=? AND r.status='ISSUED'
               AND p.status='PAID' AND (?::uuid IS NULL OR sp.student_profile_id=?)
            """,rs->rs.next()?rs.getObject(1,UUID.class):null,
            principal.tenantId(),original.institutionId(),receiptNumber.trim(),
            "STUDENT".equals(original.subjectType())?original.profileId():null,
            "STUDENT".equals(original.subjectType())?original.profileId():null);
        if(receiptId==null) throw new BusinessRuleViolationException("REPLACEMENT_FEE_RECEIPT_INVALID",
            "No paid, issued receipt matching that number belongs to this cardholder. Check the printed receipt or contact your Admin.");
        return requestReplacement(principal,issuanceId,reason,receiptId);
    }

    @Transactional(readOnly = true)
    public List<Replacement> replacementRequests(TenantPrincipal principal, UUID institutionId) {
        authorize(principal, institutionId, "ID_CARD_REPLACE", RbacTarget.NONE);
        return jdbc.query("""
                SELECT r.id_card_replacement_id,r.original_issuance_id,r.reason,r.status,r.replacement_issuance_id
                  FROM app.id_card_replacement r
                 WHERE r.tenant_id=? AND r.institution_id=?
                 ORDER BY r.created_at DESC
                """, (rs, n) -> new Replacement(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class),
                rs.getString(3), rs.getString(4), rs.getObject(5, UUID.class)),
                principal.tenantId(), institutionId);
    }

    @Transactional
    public Replacement decideReplacement(TenantPrincipal principal, UUID replacementId,
            boolean approve, String decisionNote) {
        Map<String, Object> row = jdbc.query("""
                SELECT r.original_issuance_id,r.reason,r.status,i.institution_id,i.user_id,
                       i.student_profile_id,i.staff_profile_id,i.template_id,i.expiry_date,i.status,r.fee_receipt_id
                  FROM app.id_card_replacement r
                  JOIN app.id_card_issuance i ON i.tenant_id=r.tenant_id
                   AND i.id_card_issuance_id=r.original_issuance_id
                 WHERE r.tenant_id=? AND r.id_card_replacement_id=?
                """, rs -> rs.next() ? Map.ofEntries(
                Map.entry("originalId", rs.getObject(1, UUID.class)),
                Map.entry("reason", rs.getString(2)),
                Map.entry("status", rs.getString(3)),
                Map.entry("institutionId", rs.getObject(4, UUID.class)),
                Map.entry("userId", rs.getObject(5, UUID.class)),
                Map.entry("studentId", rs.getObject(6, UUID.class) == null ? "" : rs.getObject(6, UUID.class).toString()),
                Map.entry("staffId", rs.getObject(7, UUID.class) == null ? "" : rs.getObject(7, UUID.class).toString()),
                Map.entry("templateId", rs.getObject(8, UUID.class)),
                Map.entry("expiryDate", rs.getObject(9, LocalDate.class) == null ? "" : rs.getObject(9, LocalDate.class).toString()),
                Map.entry("originalStatus", rs.getString(10)),
                Map.entry("feeReceiptId", rs.getObject(11, UUID.class).toString())) : null,
                principal.tenantId(), replacementId);
        if (row == null) throw new ResourceNotFoundException("Replacement request not found.");
        if (!"REQUESTED".equals(row.get("status"))) throw new BusinessRuleViolationException("REPLACEMENT_ALREADY_DECIDED", "This replacement request has already been decided.");
        UUID institutionId = (UUID) row.get("institutionId");
        UUID userId = (UUID) row.get("userId");
        authorize(principal, institutionId, "ID_CARD_REPLACE", RbacTarget.of(userId));
        if (decisionNote == null || decisionNote.isBlank() || decisionNote.length() > 1000) {
            throw new BusinessRuleViolationException("REPLACEMENT_DECISION_REQUIRED", "A decision note is required.");
        }
        UUID newIssuanceId = null;
        String status = "REJECTED";
        if (approve) {
            if (!"ACTIVE".equals(row.get("originalStatus"))) {
                throw new BusinessRuleViolationException("ID_CARD_NOT_REPLACEABLE",
                        "The original card is no longer active and cannot be replaced.");
            }
            verifyReplacementFeeReceipt(principal.tenantId(), institutionId,
                    (UUID) row.get("originalId"), UUID.fromString((String) row.get("feeReceiptId")));
            UUID originalId = (UUID) row.get("originalId");
            Map<String, Object> subject = jdbc.query("""
                    SELECT student_profile_id,staff_profile_id FROM app.id_card_issuance
                     WHERE tenant_id=? AND id_card_issuance_id=?
                    """, rs -> rs.next() ? Map.of(
                    "student", rs.getObject(1, UUID.class) == null ? "" : rs.getObject(1, UUID.class).toString(),
                    "staff", rs.getObject(2, UUID.class) == null ? "" : rs.getObject(2, UUID.class).toString()) : null,
                    principal.tenantId(), originalId);
            Profile profile = profile(principal.tenantId(), institutionId,
                    ((String) subject.get("student")).isBlank() ? "STAFF" : "STUDENT",
                    UUID.fromString(((String) subject.get("student")).isBlank()
                            ? (String) subject.get("staff") : (String) subject.get("student")));
            jdbc.update("UPDATE app.id_card_issuance SET status='REPLACED',updated_by=?,updated_at=now() WHERE tenant_id=? AND id_card_issuance_id=?",
                    principal.userAccountId(), principal.tenantId(), originalId);
            LocalDate expiry = ((String) row.get("expiryDate")).isBlank() ? null : LocalDate.parse((String) row.get("expiryDate"));
            Card newCard = createIssuance(principal, institutionId, profile, (UUID) row.get("templateId"), expiry, "ID_CARD_REPLACE");
            newIssuanceId = newCard.issuanceId();
            status = "COMPLETED";
        }
        jdbc.update("""
                UPDATE app.id_card_replacement SET status=?,reviewed_by_user_id=?,reviewed_at=now(),
                       replacement_issuance_id=?,updated_by=?,updated_at=now()
                 WHERE tenant_id=? AND id_card_replacement_id=?
                """, status, principal.userAccountId(), newIssuanceId, principal.userAccountId(),
                principal.tenantId(), replacementId);
        audit.record(new AuditEntry(AuditEventType.APPROVAL, "ID_CARD_REPLACE",
                "ID_CARD_REPLACEMENT", replacementId, institutionId, Map.of("status", "REQUESTED"),
                Map.of("status", status, "decision", decisionNote.trim()), 1, "P", "SUCCESS"));
        return new Replacement(replacementId, (UUID) row.get("originalId"),
                (String) row.get("reason"), status, newIssuanceId);
    }

    @Transactional
    public void revoke(TenantPrincipal principal, UUID issuanceId, String reason) {
        Card card = card(principal.tenantId(), issuanceId);
        authorize(principal, card.institutionId(), "ID_CARD_REVOKE", RbacTarget.of(card.userId()));
        if (!"ACTIVE".equals(card.status())) {
            throw new BusinessRuleViolationException("ID_CARD_NOT_REVOCABLE", "Only an active identity card can be revoked.");
        }
        if (reason == null || reason.isBlank() || reason.length() > 1000) {
            throw new BusinessRuleViolationException("REVOCATION_REASON_REQUIRED", "A revocation reason is required.");
        }
        jdbc.update("""
                UPDATE app.id_card_issuance SET status='REVOKED',updated_by=?,updated_at=now()
                 WHERE tenant_id=? AND id_card_issuance_id=? AND status='ACTIVE'
                """, principal.userAccountId(), principal.tenantId(), issuanceId);
        audit.record(new AuditEntry(AuditEventType.APPROVAL, "ID_CARD_REVOKE",
                "ID_CARD_ISSUANCE", issuanceId, card.institutionId(), Map.of("status", card.status()),
                Map.of("status", "REVOKED", "reason", reason.trim()), 1, "P", "SUCCESS"));
    }

    @Transactional
    public String svg(TenantPrincipal principal, UUID issuanceId) {
        Card card = card(principal.tenantId(), issuanceId);
        RbacPrincipal caller = new RbacPrincipal(principal.tenantId(), principal.userAccountId());
        RbacScope scope = permissions.targetScope(caller, card.institutionId(), null);
        boolean canExport = permissions.can(caller, "ID_CARD_EXPORT", scope, RbacTarget.NONE).allowed();
        boolean canViewOwn = permissions.can(caller, "ID_CARD_REPLACEMENT_REQUEST", scope, RbacTarget.NONE).allowed()
                && principal.userAccountId().equals(card.userId());
        if (!canExport && !canViewOwn) {
            throw new com.edu360.api.exception.UnauthorizedException("Identity-card print access is not granted.");
        }
        if (!"ACTIVE".equals(card.status())
                || (card.expiryDate() != null && card.expiryDate().isBefore(LocalDate.now()))) {
            throw new BusinessRuleViolationException("ID_CARD_NOT_PRINTABLE",
                    "Only active, unexpired identity cards can be printed.");
        }
        audit.record(new AuditEntry(AuditEventType.SENSITIVE_VIEW,
                canExport ? "ID_CARD_EXPORT" : "ID_CARD_REPLACEMENT_REQUEST",
                "ID_CARD_ISSUANCE", issuanceId, card.institutionId(), null,
                Map.of("cardNumber", card.cardNumber()), 1, "P", "SUCCESS"));
        return renderer.toSvg(cardData(principal.tenantId(),card), publicVerificationUrl(card.qrToken()));
    }

    @Transactional
    public byte[] singlePdf(TenantPrincipal principal,UUID issuanceId) {
        Card card=card(principal.tenantId(),issuanceId);
        return batchPdf(principal,card.institutionId(),List.of(issuanceId));
    }

    @Transactional
    public byte[] batchPdf(TenantPrincipal principal, UUID institutionId, List<UUID> issuanceIds) {
        if (issuanceIds == null || issuanceIds.isEmpty() || issuanceIds.size() > 500) {
            throw new BusinessRuleViolationException("ID_CARD_BATCH_LIMIT", "Select between 1 and 500 cards for a PDF batch.");
        }
        authorize(principal, institutionId, "ID_CARD_EXPORT", RbacTarget.NONE);
        List<Card> cards = issuanceIds.stream().map(id -> card(principal.tenantId(), id)).toList();
        if (cards.stream().anyMatch(card -> !institutionId.equals(card.institutionId()))) {
            throw new ResourceNotFoundException("One or more identity cards were not found.");
        }
        if (cards.stream().anyMatch(card -> !"ACTIVE".equals(card.status())
                || (card.expiryDate() != null && card.expiryDate().isBefore(LocalDate.now())))) {
            throw new BusinessRuleViolationException("ID_CARD_BATCH_CONTAINS_INACTIVE",
                    "A batch can contain only active, unexpired identity cards.");
        }
        audit.record(new AuditEntry(AuditEventType.EXPORT, "ID_CARD_EXPORT",
                "ID_CARD_ISSUANCE", cards.getFirst().issuanceId(), institutionId, null,
                Map.of("recordCount", cards.size()), cards.size(), "P", "SUCCESS"));
        return renderer.toPdf(cards.stream().map(card -> cardData(principal.tenantId(),card)).toList(),
                cards.stream().map(card -> publicVerificationUrl(card.qrToken())).toList());
    }

    @Transactional(readOnly=true)
    public PublicVerification verifyPublic(String token) {
        if(token==null||token.length()<40||token.length()>512||!token.matches("[A-Za-z0-9_.-]+")
                ||signingSecret==null||signingSecret.length()<32) return null;
        try {
            String[] parts=token.split("\\.",-1);
            if(parts.length!=2) return null;
            byte[] payloadBytes=Base64.getUrlDecoder().decode(parts[0]);
            byte[] supplied=Base64.getUrlDecoder().decode(parts[1]);
            Mac mac=Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(signingSecret.getBytes(StandardCharsets.UTF_8),"HmacSHA256"));
            if(!MessageDigest.isEqual(mac.doFinal(payloadBytes),supplied)) return null;
            String[] payload=new String(payloadBytes,StandardCharsets.UTF_8).split("\\|",-1);
            if(payload.length!=8) return null;
            UUID.fromString(payload[0]); UUID.fromString(payload[1]); UUID.fromString(payload[3]); UUID.fromString(payload[4]);
            return jdbc.query("""
                SELECT is_valid,verification_status,cardholder_name,institution_name,card_number,issue_date,expiry_date
                  FROM app.fn_public_id_card_verify(?::char(64))
                """,rs->rs.next()?new PublicVerification(rs.getBoolean(1),rs.getString(2),rs.getString(3),
                    rs.getString(4),rs.getString(5),rs.getObject(6,LocalDate.class),rs.getObject(7,LocalDate.class)):null,
                sha256(token));
        } catch(Exception ignored) {
            return null;
        }
    }

    private void verifyReplacementFeeReceipt(UUID tenantId, UUID institutionId,
            UUID issuanceId, UUID receiptId) {
        Integer valid = jdbc.query("""
                SELECT count(*)
                  FROM app.receipt r
                  JOIN app.payment p ON p.tenant_id=r.tenant_id AND p.payment_id=r.payment_id
                  JOIN app.payment_allocation pa ON pa.tenant_id=p.tenant_id AND pa.payment_id=p.payment_id
                  JOIN app.student_installment si ON si.tenant_id=pa.tenant_id
                   AND si.student_installment_id=pa.student_installment_id
                  JOIN app.student_fee_account sfa ON sfa.tenant_id=si.tenant_id
                   AND sfa.student_fee_account_id=si.student_fee_account_id
                  JOIN app.student_profile sp ON sp.tenant_id=sfa.tenant_id
                   AND sp.student_profile_id=sfa.student_profile_id
                  JOIN app.id_card_issuance card ON card.tenant_id=r.tenant_id
                   AND card.id_card_issuance_id=?
                 WHERE r.tenant_id=? AND r.receipt_id=? AND r.institution_id=?
                   AND r.status='ISSUED' AND p.status='PAID'
                   AND card.institution_id=r.institution_id
                   AND (card.student_profile_id IS NULL OR card.student_profile_id=sp.student_profile_id)
                """, rs -> rs.next() ? rs.getInt(1) : 0,
                issuanceId, tenantId, receiptId, institutionId);
        if (valid == null || valid == 0) {
            throw new BusinessRuleViolationException("REPLACEMENT_FEE_RECEIPT_INVALID",
                    "The receipt must be issued, non-void, paid and belong to the cardholder's institution and student account.");
        }
    }

    private Card createIssuance(TenantPrincipal principal, UUID institutionId, Profile profile,
            UUID templateId, LocalDate expiryDate, String actionCode) {
        Template template = template(principal.tenantId(), templateId);
        if (!institutionId.equals(template.institutionId()) || !"ACTIVE".equals(template.status())) {
            throw new ResourceNotFoundException("Active identity-card template not found.");
        }
        if (expiryDate != null && expiryDate.isBefore(LocalDate.now())) {
            throw new BusinessRuleViolationException("ID_CARD_EXPIRY_INVALID", "Expiry date must be today or later.");
        }
        Integer activeCards = jdbc.query("""
                SELECT count(*) FROM app.id_card_issuance
                 WHERE tenant_id=? AND institution_id=? AND user_id=? AND status='ACTIVE'
                """, rs -> rs.next() ? rs.getInt(1) : 0,
                principal.tenantId(), institutionId, profile.userId());
        if (activeCards != null && activeCards > 0) {
            throw new BusinessRuleViolationException("ID_CARD_ALREADY_ACTIVE",
                    "This person already has an active identity card in the institution. Use the replacement workflow.");
        }
        UUID id = UUID.randomUUID();
        LocalDate issueDate = LocalDate.now();
        String cardNumber = "EDU-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
        UUID profileId = profile.studentProfileId() != null ? profile.studentProfileId() : profile.staffProfileId();
        String subjectType = profile.studentProfileId() != null ? "STUDENT" : "STAFF";
        String token = qrToken(principal.tenantId(), institutionId, profileId, subjectType,
                profile.userId(), cardNumber, issueDate, expiryDate);
        String hash = sha256(token);
        jdbc.update("""
                INSERT INTO app.id_card_issuance
                  (tenant_id,id_card_issuance_id,institution_id,user_id,student_profile_id,staff_profile_id,
                   template_id,card_number,issue_date,expiry_date,qr_hash,status,created_by,updated_by)
                VALUES (?,?,?,?,?,?,?,?,?,?,?,'ACTIVE',?,?)
                """, principal.tenantId(), id, institutionId, profile.userId(), profile.studentProfileId(),
                profile.staffProfileId(), templateId, cardNumber, issueDate, expiryDate, hash,
                principal.userAccountId(), principal.userAccountId());
        audit.record(new AuditEntry(AuditEventType.CREATE, actionCode, "ID_CARD_ISSUANCE",
                id, institutionId, null, Map.of("cardNumber", cardNumber), 1, "P", "SUCCESS"));
        return new Card(id, institutionId, profile.userId(), profileId, subjectType,
                cardNumber, issueDate, expiryDate, "ACTIVE", token, profile.fullName(), profile.profileCode(),
                institutionName(principal.tenantId(), institutionId), template.layout(), template.fieldsConfigJson());
    }

    private Card card(UUID tenantId, UUID issuanceId) {
        Card card = jdbc.query("""
                SELECT i.id_card_issuance_id,i.institution_id,i.user_id,i.card_number,i.issue_date,
                       i.expiry_date,i.status,COALESCE(sp.full_name,st.full_name) AS full_name,
                       COALESCE(sp.student_code,st.staff_code) AS profile_code,ins.institution_name,
                       t.layout,i.student_profile_id,i.staff_profile_id,t.fields_config_json::text
                  FROM app.id_card_issuance i
                  LEFT JOIN app.student_profile sp ON sp.tenant_id=i.tenant_id AND sp.student_profile_id=i.student_profile_id
                  LEFT JOIN app.staff_profile st ON st.tenant_id=i.tenant_id AND st.staff_profile_id=i.staff_profile_id
                  JOIN app.institution ins ON ins.tenant_id=i.tenant_id AND ins.institution_id=i.institution_id
                  JOIN app.id_card_template t ON t.tenant_id=i.tenant_id AND t.id_card_template_id=i.template_id
                 WHERE i.tenant_id=? AND i.id_card_issuance_id=?
                """, rs -> rs.next() ? new Card(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class),
                rs.getObject(3, UUID.class),
                rs.getObject(12, UUID.class) != null ? rs.getObject(12, UUID.class) : rs.getObject(13, UUID.class),
                rs.getObject(12, UUID.class) != null ? "STUDENT" : "STAFF",
                rs.getString(4), rs.getObject(5, LocalDate.class),
                rs.getObject(6, LocalDate.class), rs.getString(7),
                qrToken(tenantId, rs.getObject(2, UUID.class),
                        rs.getObject(12, UUID.class) != null ? rs.getObject(12, UUID.class) : rs.getObject(13, UUID.class),
                        rs.getObject(12, UUID.class) != null ? "STUDENT" : "STAFF",
                        rs.getObject(3, UUID.class), rs.getString(4), rs.getObject(5, LocalDate.class), rs.getObject(6, LocalDate.class)),
                rs.getString(8), rs.getString(9), rs.getString(10), rs.getString(11), rs.getString(14)) : null,
                tenantId, issuanceId);
        if (card == null) throw new ResourceNotFoundException("Identity card not found.");
        return card;
    }

    private Profile profile(UUID tenantId, UUID institutionId, String subjectType, UUID profileId) {
        if ("STUDENT".equals(subjectType)) {
            Profile profile = jdbc.query("""
                    SELECT user_account_id,institution_id,student_profile_id,full_name,student_code
                      FROM app.student_profile
                     WHERE tenant_id=? AND institution_id=? AND student_profile_id=?
                    """, rs -> rs.next() ? new Profile(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class),
                    rs.getObject(3, UUID.class), null, rs.getString(4), rs.getString(5)) : null,
                    tenantId, institutionId, profileId);
            if (profile == null) throw new ResourceNotFoundException("Student profile not found.");
            if (profile.userId() == null) throw new BusinessRuleViolationException("PROFILE_USER_NOT_LINKED", "The student must have a linked user account before a card can be issued.");
            return profile;
        }
        if ("STAFF".equals(subjectType)) {
            Profile profile = jdbc.query("""
                    SELECT sp.user_account_id,sa.institution_id,NULL::uuid,sp.staff_profile_id,sp.full_name,sp.staff_code
                      FROM app.staff_profile sp
                      JOIN app.staff_assignment sa ON sa.tenant_id=sp.tenant_id
                       AND sa.staff_profile_id=sp.staff_profile_id
                     WHERE sp.tenant_id=? AND sa.institution_id=? AND sp.staff_profile_id=?
                       AND sa.status='ACTIVE' AND sa.effective_from<=current_date
                       AND (sa.effective_to IS NULL OR sa.effective_to>=current_date)
                     ORDER BY sa.effective_from DESC LIMIT 1
                    """, rs -> rs.next() ? new Profile(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class),
                    null, rs.getObject(4, UUID.class), rs.getString(5), rs.getString(6)) : null,
                    tenantId, institutionId, profileId);
            if (profile == null) throw new ResourceNotFoundException("Staff profile not found in this institution.");
            if (profile.userId() == null) throw new BusinessRuleViolationException("PROFILE_USER_NOT_LINKED", "The staff member must have a linked user account before a card can be issued.");
            return profile;
        }
        throw new BusinessRuleViolationException("ID_CARD_SUBJECT_INVALID", "Subject type must be STUDENT or STAFF.");
    }

    private Template template(UUID tenantId, UUID templateId) {
        Template template = jdbc.query("""
                SELECT id_card_template_id,institution_id,name,layout,background_image_ref,
                       fields_config_json::text,status,row_version
                  FROM app.id_card_template WHERE tenant_id=? AND id_card_template_id=?
                """, rs -> rs.next() ? new Template(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class),
                rs.getString(3), rs.getString(4), rs.getString(5), rs.getString(6), rs.getString(7), rs.getInt(8)) : null,
                tenantId, templateId);
        if (template == null) throw new ResourceNotFoundException("Identity-card template not found.");
        return template;
    }

    private String institutionName(UUID tenantId, UUID institutionId) {
        return jdbc.query("SELECT institution_name FROM app.institution WHERE tenant_id=? AND institution_id=?",
                rs -> rs.next() ? rs.getString(1) : "", tenantId, institutionId);
    }

    private IdCardRenderer.CardData cardData(UUID tenantId,Card card) {
        return new IdCardRenderer.CardData(card.cardNumber(), card.fullName(), card.profileCode(),
                card.institutionName(), card.issueDate().toString(),
                card.expiryDate() == null ? null : card.expiryDate().toString(), card.layout(),
                card.fieldsConfigJson(),photoDataUri(tenantId,card));
    }

    private String photoDataUri(UUID tenantId,Card card) {
        UUID photoFileId=jdbc.query("""
            SELECT photo_file_id FROM app.student_profile
             WHERE ?='STUDENT' AND tenant_id=? AND institution_id=? AND student_profile_id=?
            UNION ALL
            SELECT photo_file_id FROM app.staff_profile
             WHERE ?='STAFF' AND tenant_id=? AND staff_profile_id=?
            LIMIT 1
            """,rs->rs.next()?rs.getObject(1,UUID.class):null,
            card.subjectType(),tenantId,card.institutionId(),card.profileId(),
            card.subjectType(),tenantId,card.profileId());
        FileObject photo=null;
        if(photoFileId!=null) photo=fileObjects.findById(new FileObjectId(tenantId,photoFileId)).orElse(null);
        if(photo==null) photo=fileObjects.findFirstByIdTenantIdAndUploadedByAndPurposeAndStatusAndScanStatus(
                tenantId,card.userId(),"PROFILE_PHOTO","ACTIVE","CLEAN").orElse(null);
        if(photo==null||!"ACTIVE".equals(photo.getStatus())||!"CLEAN".equals(photo.getScanStatus())
                || !"PROFILE_PHOTO".equals(photo.getPurpose())
                || (photo.getInstitutionId()!=null&&!card.institutionId().equals(photo.getInstitutionId()))
                || !java.util.Set.of("image/jpeg","image/png").contains(photo.getContentType())) return null;
        byte[] bytes=fileStorage.read(photo.getStorageKey());
        return "data:"+photo.getContentType()+";base64,"+Base64.getEncoder().encodeToString(bytes);
    }

    private void authorize(TenantPrincipal principal, UUID institutionId, String action, RbacTarget target) {
        RbacPrincipal caller = new RbacPrincipal(principal.tenantId(), principal.userAccountId());
        RbacScope scope = permissions.targetScope(caller, institutionId, null);
        permissions.authorize(caller, action, scope, target);
    }

    private String publicVerificationUrl(String token) {
        return "/api/public/id-cards/verify/" + token;
    }

    private String qrToken(UUID tenantId, UUID institutionId, UUID profileId, String subjectType,
            UUID userId, String cardNumber, LocalDate issueDate, LocalDate expiryDate) {
        if (signingSecret == null || signingSecret.length() < 32) {
            throw new BusinessRuleViolationException("DOCUMENT_SIGNING_NOT_CONFIGURED",
                    "The identity-card signing key is not configured with at least 32 characters.");
        }
        String payload = String.join("|", tenantId.toString(), institutionId.toString(),
                subjectType, profileId.toString(), userId.toString(), cardNumber, issueDate.toString(),
                expiryDate == null ? "" : expiryDate.toString());
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(signingSecret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            String encoded = Base64.getUrlEncoder().withoutPadding()
                    .encodeToString(payload.getBytes(StandardCharsets.UTF_8));
            String signature = Base64.getUrlEncoder().withoutPadding().encodeToString(mac.doFinal(payload.getBytes(StandardCharsets.UTF_8)));
            return encoded + "." + signature;
        } catch (Exception ex) {
            throw new IllegalStateException("Could not sign identity-card QR payload.", ex);
        }
    }

    private static String sha256(String value) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8))); }
        catch (Exception ex) { throw new IllegalStateException("SHA-256 is unavailable.", ex); }
    }
}
