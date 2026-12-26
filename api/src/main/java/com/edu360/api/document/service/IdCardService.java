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

import com.fasterxml.jackson.databind.node.ObjectNode;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.edu360.api.document.design.DesignData;
import com.edu360.api.document.design.DesignImage;
import com.edu360.api.document.design.DesignRules;
import com.edu360.api.document.design.DocumentDataReader;
import com.edu360.api.document.design.DocumentPrinter;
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
    private final DocumentPrinter printer;
    private final DocumentDataReader reader;
    private final String signingSecret;

    public IdCardService(JdbcTemplate jdbc, PermissionEvaluatorService permissions,
            AuditLogService audit, DocumentPrinter printer, DocumentDataReader reader,
            @Value("${edu360.documents.signing-secret:}") String signingSecret) {
        this.jdbc = jdbc;
        this.permissions = permissions;
        this.audit = audit;
        this.printer = printer;
        this.reader = reader;
        this.signingSecret = signingSecret;
    }

    /** holderType: STUDENT or STAFF, whom the design is made for. It guides the choice when issuing; it does not block. */
    public record Template(UUID templateId, UUID institutionId, String name, String layout,
            String backgroundImageRef, String fieldsConfigJson, String status, Integer rowVersion, String holderType) { }
    public record Card(UUID issuanceId, UUID institutionId, UUID userId, UUID profileId, String subjectType,
            String cardNumber, LocalDate issueDate, LocalDate expiryDate, String status, String qrToken,
            String fullName, String profileCode, String institutionName, String layout, String fieldsConfigJson) { }
    public record Replacement(UUID replacementId, UUID originalIssuanceId, String reason,
            String status, UUID replacementIssuanceId) { }
    /** The page a person sees after scanning a card. Its secret code follows. */
    public static final String VERIFY_PAGE = "/verify/id-card?code=";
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
                       fields_config_json::text,status,row_version,holder_type
                  FROM app.id_card_template
                 WHERE tenant_id=? AND institution_id=?
                 ORDER BY name
                """, (rs, n) -> new Template(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class),
                rs.getString(3), rs.getString(4), rs.getString(5), rs.getString(6),
                rs.getString(7), rs.getInt(8), rs.getString(9)), principal.tenantId(), institutionId);
    }

    @Transactional
    public Template createTemplate(TenantPrincipal principal, UUID institutionId, String name,
            String layout, String backgroundImageRef, String fieldsConfigJson, String holderType) {
        authorize(principal, institutionId, "ID_CARD_TEMPLATE_MANAGE", RbacTarget.NONE);
        String holder = holderType == null ? "STUDENT" : holderType;
        ObjectNode design = checkedDesign(principal, institutionId, name, layout, fieldsConfigJson, holder);
        DesignRules.mustShowName(design);
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO app.id_card_template
                  (tenant_id,id_card_template_id,institution_id,name,layout,background_image_ref,
                   fields_config_json,holder_type,status,created_by,updated_by)
                VALUES (?,?,?,?,?,?,?::jsonb,?,'ACTIVE',?,?)
                """, principal.tenantId(), id, institutionId, name.trim(), layoutOf(design, layout),
                backgroundImageRef, design.toString(), holder, principal.userAccountId(), principal.userAccountId());
        audit.record(new AuditEntry(AuditEventType.CREATE, "ID_CARD_TEMPLATE_MANAGE",
                "ID_CARD_TEMPLATE", id, institutionId, null, Map.of("layout", layoutOf(design, layout)), 1, "P", "SUCCESS"));
        return new Template(id, institutionId, name.trim(), layoutOf(design, layout), backgroundImageRef,
                design.toString(), "ACTIVE", 1, holder);
    }

    /** Every key of the design is kept, also unknown ones; known keys are checked (DesignRules). */
    private ObjectNode checkedDesign(TenantPrincipal principal, UUID institutionId, String name, String layout,
            String json, String holderType) {
        if (name == null || name.isBlank() || name.length() > 100) {
            throw new BusinessRuleViolationException("ID_CARD_TEMPLATE_INVALID", "Give the design a name of up to 100 letters.", "name");
        }
        if (!List.of("PORTRAIT", "LANDSCAPE").contains(layout) || !List.of("STUDENT", "STAFF").contains(holderType)) {
            throw new BusinessRuleViolationException("ID_CARD_TEMPLATE_INVALID",
                    "Choose upright or wide, and whether the design is for students or staff.");
        }
        ObjectNode design = DesignRules.check(json, "ID_CARD");
        reader.requirePictures(principal.tenantId(), institutionId, design);
        return design;
    }

    /** A free design has its own page size, so its shape decides the layout. */
    private static String layoutOf(ObjectNode design, String layout) {
        if (!DesignRules.isFree(design)) return layout;
        return design.path("page").path("width").asDouble() > design.path("page").path("height").asDouble()
                ? "LANDSCAPE" : "PORTRAIT";
    }

    @Transactional
    public Template updateTemplate(TenantPrincipal principal, UUID templateId, String name,
            String layout, String backgroundImageRef, String fieldsConfigJson, String holderType, Boolean active,
            int expectedVersion) {
        Template existing = template(principal.tenantId(), templateId);
        authorize(principal, existing.institutionId(), "ID_CARD_TEMPLATE_MANAGE", RbacTarget.NONE);
        String holder = holderType == null ? existing.holderType() : holderType;
        ObjectNode design = checkedDesign(principal, existing.institutionId(), name, layout, fieldsConfigJson, holder);
        String status = active == null ? existing.status() : active ? "ACTIVE" : "INACTIVE";
        // A design without a name can still be switched off.
        if ("ACTIVE".equals(status)) DesignRules.mustShowName(design);
        int changed = jdbc.update("""
                UPDATE app.id_card_template SET name=?,layout=?,background_image_ref=?,fields_config_json=?::jsonb,
                       holder_type=?,status=?,updated_by=?,updated_at=now()
                 WHERE tenant_id=? AND id_card_template_id=? AND row_version=?
                """, name.trim(), layoutOf(design, layout), backgroundImageRef, design.toString(), holder, status,
                principal.userAccountId(), principal.tenantId(), templateId, expectedVersion);
        if (changed == 0) throw new BusinessRuleViolationException("VERSION_CONFLICT",
                "Someone else changed this design. Reload the page and try again.");
        audit.record(new AuditEntry(AuditEventType.EDIT, "ID_CARD_TEMPLATE_MANAGE",
                "ID_CARD_TEMPLATE", templateId, existing.institutionId(), Map.of("rowVersion", expectedVersion),
                Map.of("layout", layoutOf(design, layout), "status", status), 1, "P", "SUCCESS"));
        return template(principal.tenantId(), templateId);
    }

    @Transactional
    public Card issue(TenantPrincipal principal, UUID institutionId, String subjectType,
            UUID profileId, UUID templateId, LocalDate expiryDate, List<UUID> acceptedWithoutPhoto) {
        authorize(principal, institutionId, "ID_CARD_ISSUE", RbacTarget.NONE);
        Profile profile = profile(principal.tenantId(), institutionId, subjectType, profileId);
        requirePhotosOrAccept(principal, institutionId, templateId, subjectType, List.of(profile), acceptedWithoutPhoto);
        return createIssuance(principal, institutionId, profile, templateId, expiryDate, "ID_CARD_ISSUE");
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

    /** One person who would get a card without a photo. */
    public record NoPhoto(UUID profileId, String fullName, String profileCode) { }
    /** What a batch would make. noPhoto is empty when the design does not show a photo. */
    public record BatchCheck(int total, List<NoPhoto> noPhoto) { }

    /** Approved 26 Dec 2026: before a batch is made, the office sees who has no photo and accepts it or stops. */
    @Transactional(readOnly = true)
    public BatchCheck checkBatch(TenantPrincipal principal, UUID institutionId, String scopeType, UUID scopeId, UUID templateId) {
        authorize(principal, institutionId, "ID_CARD_ISSUE", RbacTarget.NONE);
        List<Profile> people = batchPeople(principal, institutionId, scopeType, scopeId);
        return new BatchCheck(people.size(), withoutPhoto(principal.tenantId(), institutionId, templateId, "STUDENT", people));
    }

    private List<NoPhoto> withoutPhoto(UUID tenantId, UUID institutionId, UUID templateId, String subjectType, List<Profile> people) {
        Template template = template(tenantId, templateId);
        if (!institutionId.equals(template.institutionId())) throw new ResourceNotFoundException("Active identity-card template not found.");
        DesignRules.mustShowName(DesignRules.read(template.fieldsConfigJson()));
        if (DocumentDataReader.photoDots(printer.open(template.fieldsConfigJson(), template.layout())) == 0) return List.of();
        java.util.Set<UUID> ready = reader.withPhoto(tenantId, subjectType, people.stream().map(IdCardService::profileId).toList());
        return people.stream().filter(person -> !ready.contains(profileId(person)))
                .map(person -> new NoPhoto(profileId(person), person.fullName(), person.profileCode()))
                .sorted(java.util.Comparator.comparing(NoPhoto::fullName, String.CASE_INSENSITIVE_ORDER)).toList();
    }

    private static UUID profileId(Profile person) {
        return person.studentProfileId() != null ? person.studentProfileId() : person.staffProfileId();
    }

    /** Each person without a photo must be accepted by id, so nobody is added in silence after the list was shown. */
    private void requirePhotosOrAccept(TenantPrincipal principal, UUID institutionId, UUID templateId, String subjectType,
            List<Profile> people, List<UUID> accepted) {
        List<NoPhoto> missing = withoutPhoto(principal.tenantId(), institutionId, templateId, subjectType, people);
        if (missing.isEmpty()) return;
        List<UUID> known = accepted == null ? List.of() : accepted;
        List<NoPhoto> open = missing.stream().filter(person -> !known.contains(person.profileId())).toList();
        if (!open.isEmpty()) {
            String names = open.stream().limit(10).map(NoPhoto::fullName).collect(java.util.stream.Collectors.joining(", "));
            throw new BusinessRuleViolationException("ID_CARD_PHOTO_MISSING", (open.size() == 1 ? "1 person has" : open.size() + " people have")
                    + " no photo: " + names + (open.size() > 10 ? " and " + (open.size() - 10) + " more" : "")
                    + ". Add the photos, or accept cards without them.");
        }
        audit.record(new AuditEntry(AuditEventType.EDIT, "ID_CARD_ISSUE", "ID_CARD_TEMPLATE", templateId, institutionId, null,
                Map.of("acceptedWithoutPhoto", missing.size()), missing.size(), "P", "SUCCESS"));
    }

    @Transactional
    public List<Card> issueBatch(TenantPrincipal principal,UUID institutionId,String scopeType,UUID scopeId,
            UUID templateId,LocalDate expiryDate,List<UUID> acceptedWithoutPhoto) {
        authorize(principal,institutionId,"ID_CARD_ISSUE",RbacTarget.NONE);
        List<Profile> people=batchPeople(principal,institutionId,scopeType,scopeId);
        requirePhotosOrAccept(principal,institutionId,templateId,"STUDENT",people,acceptedWithoutPhoto);
        List<Card> issued=people.stream().map(person->
            createIssuance(principal,institutionId,person,templateId,expiryDate,"ID_CARD_ISSUE")).toList();
        audit.record(new AuditEntry(AuditEventType.EXPORT,"ID_CARD_ISSUE","ID_CARD_ISSUANCE",
            issued.getFirst().issuanceId(),institutionId,null,Map.of("batchCount",issued.size(),"scopeType",scopeType),issued.size(),"P","SUCCESS"));
        return issued;
    }

    private List<Profile> batchPeople(TenantPrincipal principal,UUID institutionId,String scopeType,UUID scopeId) {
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
               AND\s"""+predicate+"""
               AND NOT EXISTS(SELECT 1 FROM app.id_card_issuance i
                 WHERE i.tenant_id=sp.tenant_id AND i.institution_id=sp.institution_id
                   AND i.student_profile_id=sp.student_profile_id AND i.status='ACTIVE')
             ORDER BY sp.student_profile_id LIMIT 101
            """,(rs,n)->rs.getObject(1,UUID.class),principal.tenantId(),institutionId,scopeId);
        if(profileIds.isEmpty()) throw new BusinessRuleViolationException("ID_CARD_BATCH_EMPTY","No eligible students without an active card were found in this academic group.");
        if(profileIds.size()>100) throw new BusinessRuleViolationException("ID_CARD_BATCH_LIMIT","This batch contains more than 100 eligible students. Choose a smaller Class, Section, Program or Semester group and submit the remaining group separately.");
        return profileIds.stream().map(id->profile(principal.tenantId(),institutionId,"STUDENT",id)).toList();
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
                "ID_CARD_ISSUANCE", institutionId, institutionId, null,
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
        // UX-40: one receipt pays for one replacement (uq_id_card_replacement_receipt); say so in plain words.
        Integer used = jdbc.queryForObject(
                "SELECT count(*) FROM app.id_card_replacement WHERE tenant_id=? AND fee_receipt_id=?",
                Integer.class, principal.tenantId(), feeReceiptId);
        if (used != null && used > 0) {
            throw new BusinessRuleViolationException("REPLACEMENT_FEE_RECEIPT_USED",
                    "This receipt was already used for another card replacement. Each replacement needs its own paid receipt.");
        }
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
             WHERE r.tenant_id=? AND r.institution_id=? AND upper(r.receipt_label)=upper(?) AND r.status='ISSUED'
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
        return printer.toSvg(printJob(principal.tenantId(), card, reader.logo(principal.tenantId())), "Identity card");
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
        DesignImage logo = reader.logo(principal.tenantId());
        return printer.toPdf(cards.stream().map(card -> printJob(principal.tenantId(), card, logo)).toList());
    }

    @Transactional(readOnly=true)
    public PublicVerification verifyPublic(String token) {
        if(token==null||token.length()<40||token.length()>512||!token.matches("[A-Za-z0-9_.-]+")
                ||signingSecret==null||signingSecret.length()<32) return null;
        try {
            String[] parts=token.split("\\.",-1);
            if(parts.length==1&&token.length()==43) return lookup(token);
            if(parts.length!=2) return null;
            byte[] payloadBytes=Base64.getUrlDecoder().decode(parts[0]);
            byte[] supplied=Base64.getUrlDecoder().decode(parts[1]);
            Mac mac=Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(signingSecret.getBytes(StandardCharsets.UTF_8),"HmacSHA256"));
            if(!MessageDigest.isEqual(mac.doFinal(payloadBytes),supplied)) return null;
            String[] payload=new String(payloadBytes,StandardCharsets.UTF_8).split("\\|",-1);
            if(payload.length!=8) return null;
            UUID.fromString(payload[0]); UUID.fromString(payload[1]); UUID.fromString(payload[3]); if(!payload[4].isEmpty()) UUID.fromString(payload[4]);
            return lookup(token);
        } catch(Exception ignored) {
            return null;
        }
    }


    private PublicVerification lookup(String token) {
        return jdbc.query("""
                SELECT is_valid,verification_status,cardholder_name,institution_name,card_number,issue_date,expiry_date
                  FROM app.fn_public_id_card_verify(?::char(64))
                """,rs->rs.next()?new PublicVerification(rs.getBoolean(1),rs.getString(2),rs.getString(3),
                    rs.getString(4),rs.getString(5),rs.getObject(6,LocalDate.class),rs.getObject(7,LocalDate.class)):null,
                sha256(token));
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
        DesignRules.mustShowName(DesignRules.read(template.fieldsConfigJson()));
        if (expiryDate != null && expiryDate.isBefore(LocalDate.now())) {
            throw new BusinessRuleViolationException("ID_CARD_EXPIRY_INVALID", "Expiry date must be today or later.");
        }
        // ID card without a sign-in account (22 Dec): one active card per PERSON (student or staff profile),
        // matching sql/154's unique indexes; the person may have no account.
        Integer activeCards = jdbc.query("""
                SELECT count(*) FROM app.id_card_issuance
                 WHERE tenant_id=? AND institution_id=? AND status='ACTIVE'
                   AND (student_profile_id=? OR staff_profile_id=?)
                """, rs -> rs.next() ? rs.getInt(1) : 0,
                principal.tenantId(), institutionId, profile.studentProfileId(), profile.staffProfileId());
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
                profile.userId(), cardNumber, issueDate, expiryDate, null);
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
                       COALESCE(i.design_snapshot_json->>'layout',t.layout),i.student_profile_id,i.staff_profile_id,
                       COALESCE(i.design_snapshot_json->'design',t.fields_config_json)::text,i.qr_hash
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
                        rs.getObject(3, UUID.class), rs.getString(4), rs.getObject(5, LocalDate.class), rs.getObject(6, LocalDate.class),
                        rs.getString(15)),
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
            return profile;
        }
        throw new BusinessRuleViolationException("ID_CARD_SUBJECT_INVALID", "Subject type must be STUDENT or STAFF.");
    }

    private Template template(UUID tenantId, UUID templateId) {
        Template template = jdbc.query("""
                SELECT id_card_template_id,institution_id,name,layout,background_image_ref,
                       fields_config_json::text,status,row_version,holder_type
                  FROM app.id_card_template WHERE tenant_id=? AND id_card_template_id=?
                """, rs -> rs.next() ? new Template(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class),
                rs.getString(3), rs.getString(4), rs.getString(5), rs.getString(6), rs.getString(7), rs.getInt(8),
                rs.getString(9)) : null, tenantId, templateId);
        if (template == null) throw new ResourceNotFoundException("Identity-card template not found.");
        return template;
    }

    private String institutionName(UUID tenantId, UUID institutionId) {
        return jdbc.query("SELECT institution_name FROM app.institution WHERE tenant_id=? AND institution_id=?",
                rs -> rs.next() ? rs.getString(1) : "", tenantId, institutionId);
    }

    /** The design kept with the card when it was issued, filled with the holder's present details. */
    private DocumentPrinter.Job printJob(UUID tenantId, Card card, DesignImage logo) {
        ObjectNode design = printer.open(card.fieldsConfigJson(), card.layout());
        Map<String, String> fields = new java.util.HashMap<>("STUDENT".equals(card.subjectType())
                ? reader.student(tenantId, card.profileId()) : reader.staff(tenantId, card.institutionId(), card.profileId()));
        fields.put("fullName", card.fullName());
        fields.put("profileCode", card.profileCode());
        fields.put("institutionName", card.institutionName());
        fields.put("cardNumber", card.cardNumber());
        fields.put("issueDate", DocumentDataReader.date(card.issueDate()));
        fields.put("expiryDate", card.expiryDate() == null ? "No expiry" : DocumentDataReader.date(card.expiryDate()));
        return new DocumentPrinter.Job(design, new DesignData(fields,
                reader.webAddress(tenantId, publicVerificationUrl(card.qrToken())), card.cardNumber(),
                reader.photo(tenantId, card.institutionId(), card.subjectType(), card.profileId(), card.userId(),
                        DocumentDataReader.photoDots(design)), logo,
                reader.pictures(tenantId, card.institutionId(), design), false));
    }

    private void authorize(TenantPrincipal principal, UUID institutionId, String action, RbacTarget target) {
        RbacPrincipal caller = new RbacPrincipal(principal.tenantId(), principal.userAccountId());
        RbacScope scope = permissions.targetScope(caller, institutionId, null);
        permissions.authorize(caller, action, scope, target);
    }

    private String publicVerificationUrl(String token) {
        return VERIFY_PAGE + token;
    }

    /**
     * The secret part of the checking address. New cards (26 Dec 2026) use only the signature: 43 letters that cannot
     * be guessed, looked up by their stored hash. The older form also carried the signed details, which made the QR code
     * too fine to scan at the 13.5 mm size of the approved card. Cards issued with the older form keep it.
     */
    private String qrToken(UUID tenantId, UUID institutionId, UUID profileId, String subjectType,
            UUID userId, String cardNumber, LocalDate issueDate, LocalDate expiryDate, String savedHash) {
        if (signingSecret == null || signingSecret.length() < 32) {
            throw new BusinessRuleViolationException("DOCUMENT_SIGNING_NOT_CONFIGURED",
                    "The identity-card signing key is not configured with at least 32 characters.");
        }
        String payload = String.join("|", tenantId.toString(), institutionId.toString(),
                // "" when the holder has no sign-in account (sql/154); unchanged for every card that has one.
                subjectType, profileId.toString(), userId == null ? "" : userId.toString(), cardNumber, issueDate.toString(),
                expiryDate == null ? "" : expiryDate.toString());
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(signingSecret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            String encoded = Base64.getUrlEncoder().withoutPadding()
                    .encodeToString(payload.getBytes(StandardCharsets.UTF_8));
            String signature = Base64.getUrlEncoder().withoutPadding().encodeToString(mac.doFinal(payload.getBytes(StandardCharsets.UTF_8)));
            String longForm = encoded + "." + signature;
            return savedHash != null && savedHash.equals(sha256(longForm)) ? longForm : signature;
        } catch (Exception ex) {
            throw new IllegalStateException("Could not sign identity-card QR payload.", ex);
        }
    }

    private static String sha256(String value) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8))); }
        catch (Exception ex) { throw new IllegalStateException("SHA-256 is unavailable.", ex); }
    }
}
