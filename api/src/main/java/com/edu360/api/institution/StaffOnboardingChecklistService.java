package com.edu360.api.institution;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.edu360.api.exception.BusinessRuleViolationException;
import com.edu360.api.exception.ResourceNotFoundException;
import com.edu360.api.rbac.PermissionEvaluatorService;
import com.edu360.api.rbac.RbacPrincipal;
import com.edu360.api.rbac.RbacScope;
import com.edu360.api.rbac.RbacTarget;

@Service
public class StaffOnboardingChecklistService {
    private final JdbcTemplate jdbc;
    private final PermissionEvaluatorService permissions;

    public StaffOnboardingChecklistService(JdbcTemplate jdbc, PermissionEvaluatorService permissions) {
        this.jdbc = jdbc;
        this.permissions = permissions;
    }

    public record ChecklistItem(UUID itemId, String itemCode, String label, String owner,
            LocalDate dueDate, String status, String waivedReason, UUID completedBy,
            java.time.Instant completedAt, String displayStatus) {}
    public record TemplateItem(String itemCode, String label, String owner, LocalDate dueDate,
            boolean enabled) {}
    public record UpdateItem(String status, String waivedReason) {}

    private static final List<TemplateItem> DEFAULTS = List.of(
        new TemplateItem("ID_PROOF", "Identity proof", "STAFF", null, true),
        new TemplateItem("QUALIFICATIONS", "Qualification documents", "STAFF", null, true),
        new TemplateItem("EXPERIENCE_LETTERS", "Experience letters", "STAFF", null, true),
        new TemplateItem("POLICE_VERIFICATION", "Police verification", "HR", null, false),
        new TemplateItem("BANK_DETAILS", "Bank details submitted", "STAFF", null, true),
        new TemplateItem("PHOTO", "Profile photo", "STAFF", null, true),
        new TemplateItem("OFFER_ACCEPTED", "Offer or contract accepted", "HR", null, true),
        new TemplateItem("ROLE_CLASS_ASSIGNMENT", "Role and class assignment", "ADMIN", null, true),
        new TemplateItem("LEAVE_ENTITLEMENT", "Leave entitlement", "HR", null, true),
        new TemplateItem("SALARY_STRUCTURE", "Salary structure", "HR", null, true),
        new TemplateItem("ORIENTATION", "Orientation", "HR", null, true)
    );

    @Transactional
    public List<TemplateItem> templates(RbacPrincipal actor, UUID institutionId) {
        authorize(actor, "STAFF_RECORD_VIEW", institutionId);
        requireInstitution(actor.tenantId(), institutionId);
        seedDefaults(actor, institutionId);
        return jdbc.query("""
            SELECT item_code,item_label,owner_role,due_date,is_enabled
              FROM app.staff_onboarding_checklist
             WHERE tenant_id=? AND institution_id=? AND staff_profile_id IS NULL
             ORDER BY item_code
            """, (rs, n) -> new TemplateItem(rs.getString(1),rs.getString(2),rs.getString(3),
                rs.getObject(4, LocalDate.class),rs.getBoolean(5)), actor.tenantId(), institutionId);
    }

    @Transactional
    public List<TemplateItem> replaceTemplates(RbacPrincipal actor, UUID institutionId,
            List<TemplateItem> items) {
        authorize(actor, "STAFF_RECORD_MANAGE", institutionId);
        requireInstitution(actor.tenantId(), institutionId);
        if (items == null || items.isEmpty()) {
            throw new BusinessRuleViolationException("CHECKLIST_TEMPLATE_REQUIRED",
                "Keep at least one onboarding checklist item. Contact your institution Admin if this is unexpected.");
        }
        jdbc.update("UPDATE app.staff_onboarding_checklist SET is_enabled=false,updated_by=?,row_version=row_version+1 WHERE tenant_id=? AND institution_id=? AND staff_profile_id IS NULL",
            actor.userAccountId(), actor.tenantId(), institutionId);
        for (TemplateItem item : items) {
            validateTemplate(item);
            jdbc.update("""
                INSERT INTO app.staff_onboarding_checklist
                  (tenant_id,staff_onboarding_checklist_id,institution_id,staff_profile_id,item_code,
                   item_label,owner_role,due_date,status,waived_reason,completed_by,completed_at,
                   is_enabled,created_by,updated_by)
                VALUES (?,?,?,?,?,?,?,?,'PENDING',NULL,NULL,NULL,?,?,?)
                ON CONFLICT (tenant_id,institution_id,item_code) WHERE staff_profile_id IS NULL
                DO UPDATE SET item_label=EXCLUDED.item_label, owner_role=EXCLUDED.owner_role,
                  due_date=EXCLUDED.due_date,is_enabled=EXCLUDED.is_enabled,updated_by=EXCLUDED.updated_by
                """, actor.tenantId(), UUID.randomUUID(), institutionId, null, item.itemCode(),
                item.label(), item.owner(), item.dueDate(), item.enabled(), actor.userAccountId(),
                actor.userAccountId());
        }
        return templates(actor, institutionId);
    }

    @Transactional
    public List<ChecklistItem> checklist(RbacPrincipal actor, UUID institutionId, UUID staffProfileId) {
        authorize(actor, "STAFF_RECORD_VIEW", institutionId);
        requireStaff(actor.tenantId(), institutionId, staffProfileId);
        seedDefaults(actor, institutionId);
        jdbc.update("""
            INSERT INTO app.staff_onboarding_checklist
              (tenant_id,staff_onboarding_checklist_id,institution_id,staff_profile_id,item_code,
               item_label,owner_role,due_date,status,is_enabled,created_by,updated_by)
            SELECT tenant_id,gen_random_uuid(),institution_id,?,item_code,item_label,owner_role,
                   due_date,'PENDING',is_enabled,?,?
              FROM app.staff_onboarding_checklist
             WHERE tenant_id=? AND institution_id=? AND staff_profile_id IS NULL AND is_enabled
            ON CONFLICT (tenant_id,institution_id,staff_profile_id,item_code)
              WHERE staff_profile_id IS NOT NULL DO NOTHING
            """, staffProfileId, actor.userAccountId(), actor.userAccountId(), actor.tenantId(), institutionId);
        // Qualification evidence is collected later; every new staff member gets this pending item without a fake file.
        jdbc.update("""
            INSERT INTO app.staff_onboarding_checklist
              (tenant_id,staff_onboarding_checklist_id,institution_id,staff_profile_id,item_code,
               item_label,owner_role,due_date,status,is_enabled,created_by,updated_by)
            VALUES (?,?,?,?,'QUALIFICATIONS','Qualification documents','STAFF',NULL,'PENDING',true,?,?)
            ON CONFLICT (tenant_id,institution_id,staff_profile_id,item_code)
              WHERE staff_profile_id IS NOT NULL DO NOTHING
            """, actor.tenantId(), UUID.randomUUID(), institutionId, staffProfileId,
                actor.userAccountId(), actor.userAccountId());
        return jdbc.query("""
            SELECT staff_onboarding_checklist_id,item_code,item_label,owner_role,due_date,status,
                   waived_reason,completed_by,completed_at
              FROM app.staff_onboarding_checklist
             WHERE tenant_id=? AND institution_id=? AND staff_profile_id=?
             ORDER BY due_date NULLS LAST,item_code
            """, (rs,n) -> mapItem(rs), actor.tenantId(), institutionId, staffProfileId);
    }

    @Transactional
    public ChecklistItem update(RbacPrincipal actor, UUID institutionId, UUID staffProfileId,
            UUID itemId, UpdateItem update) {
        authorize(actor, "STAFF_RECORD_MANAGE", institutionId);
        requireStaff(actor.tenantId(), institutionId, staffProfileId);
        if (update == null || update.status() == null ||
                !List.of("PENDING","DONE","WAIVED").contains(update.status())) {
            throw new BusinessRuleViolationException("CHECKLIST_STATUS_INVALID",
                "Choose Pending, Done or Waived. Contact HR if the item needs a different status.");
        }
        String reason = update.waivedReason() == null ? null : update.waivedReason().trim();
        if ("WAIVED".equals(update.status()) && (reason == null || reason.isBlank())) {
            throw new BusinessRuleViolationException("CHECKLIST_WAIVER_REASON_REQUIRED",
                "Add a reason before waiving this item. Contact HR if you cannot provide one.");
        }
        if (!"WAIVED".equals(update.status())) reason = null;
        int changed = jdbc.update("""
            UPDATE app.staff_onboarding_checklist
               SET status=?,waived_reason=?,completed_by=?,completed_at=?,
                   updated_by=?,row_version=row_version+1
             WHERE tenant_id=? AND institution_id=? AND staff_profile_id=?
               AND staff_onboarding_checklist_id=?
            """, update.status(), reason, "DONE".equals(update.status()) ? actor.userAccountId() : null,
            "DONE".equals(update.status()) ? java.sql.Timestamp.from(java.time.Instant.now()) : null, actor.userAccountId(),
            actor.tenantId(), institutionId, staffProfileId, itemId);
        if (changed != 1) throw new ResourceNotFoundException("The checklist item is no longer available. Reload the staff record and try again.");
        return jdbc.queryForObject("""
            SELECT staff_onboarding_checklist_id,item_code,item_label,owner_role,due_date,status,
                   waived_reason,completed_by,completed_at
              FROM app.staff_onboarding_checklist
             WHERE tenant_id=? AND institution_id=? AND staff_profile_id=? AND staff_onboarding_checklist_id=?
            """, (rs,n) -> mapItem(rs), actor.tenantId(), institutionId, staffProfileId, itemId);
    }

    private ChecklistItem mapItem(ResultSet rs) throws SQLException {
        String code=rs.getString("item_code");
        String status=rs.getString("status");
        String display=status;
        if ("LEAVE_ENTITLEMENT".equals(code) && "PENDING".equals(status)) display="WAITING_FOR_LEAVE_SETUP";
        if ("SALARY_STRUCTURE".equals(code) && "PENDING".equals(status)) display="WAITING_FOR_SALARY_SETUP";
        return new ChecklistItem(rs.getObject("staff_onboarding_checklist_id",UUID.class),code,
            rs.getString("item_label"),rs.getString("owner_role"),rs.getObject("due_date",LocalDate.class),
            status,rs.getString("waived_reason"),rs.getObject("completed_by",UUID.class),
            rs.getTimestamp("completed_at")==null?null:rs.getTimestamp("completed_at").toInstant(),display);
    }

    private void seedDefaults(RbacPrincipal actor, UUID institutionId) {
        for (TemplateItem item : DEFAULTS) {
            jdbc.update("""
                INSERT INTO app.staff_onboarding_checklist
                  (tenant_id,staff_onboarding_checklist_id,institution_id,item_code,item_label,owner_role,
                   due_date,status,is_enabled,created_by,updated_by)
                VALUES (?,?,?,?,?,?,?,'PENDING',?,?,?)
                ON CONFLICT (tenant_id,institution_id,item_code) WHERE staff_profile_id IS NULL DO NOTHING
                """, actor.tenantId(),UUID.randomUUID(),institutionId,item.itemCode(),item.label(),
                item.owner(),item.dueDate(),item.enabled(),actor.userAccountId(),actor.userAccountId());
        }
    }

    private void validateTemplate(TemplateItem item) {
        if (item==null || item.itemCode()==null || !item.itemCode().matches("[A-Z0-9_]{2,60}") ||
            item.label()==null || item.label().trim().length()<2 ||
            !List.of("ADMIN","HR","STAFF").contains(item.owner())) {
            throw new BusinessRuleViolationException("CHECKLIST_TEMPLATE_INVALID",
                "Each item needs a code, a label and an owner (Admin, HR or Staff). Contact HR for help.");
        }
    }

    private void requireInstitution(UUID tenantId, UUID institutionId) {
        if (jdbc.queryForList("SELECT 1 FROM app.institution WHERE tenant_id=? AND institution_id=?",
                tenantId,institutionId).isEmpty()) throw new ResourceNotFoundException("Institution not found.");
    }
    private void requireStaff(UUID tenantId, UUID institutionId, UUID staffId) {
        if (jdbc.queryForList("""
            SELECT 1 FROM app.staff_profile p JOIN app.staff_assignment a
              ON a.tenant_id=p.tenant_id AND a.staff_profile_id=p.staff_profile_id
             WHERE p.tenant_id=? AND p.staff_profile_id=? AND a.institution_id=? AND a.status='ACTIVE'
            """,tenantId,staffId,institutionId).isEmpty())
            throw new ResourceNotFoundException("Staff record not found in this institution.");
    }
    private void authorize(RbacPrincipal actor, String action, UUID institutionId) {
        if (actor==null || actor.tenantId()==null || institutionId==null)
            throw new com.edu360.api.exception.UnauthorizedException("A signed-in institution role is required. Contact your institution Admin.");
        permissions.authorize(actor,action,RbacScope.institution(institutionId),RbacTarget.NONE);
    }
}
