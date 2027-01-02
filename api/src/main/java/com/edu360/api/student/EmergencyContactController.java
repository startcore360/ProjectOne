package com.edu360.api.student;

import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.exception.BusinessRuleViolationException;
import com.edu360.api.exception.ResourceNotFoundException;
import com.edu360.api.exception.UnauthorizedException;
import com.edu360.api.rbac.PermissionEvaluatorService;
import com.edu360.api.rbac.RbacPrincipal;
import com.edu360.api.rbac.RbacTarget;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/**
 * WHAT: the emergency contact of one student or staff member.
 * HOW: reading needs the same action as opening the record, saving the same action as editing it. A teacher
 * role must also have full access to the student (TeacherSectionAccess).
 * WHY: kept apart from the large profile requests so those stay unchanged.
 */
@RestController
@RequiredArgsConstructor
public class EmergencyContactController {
    private final JdbcTemplate jdbc;
    private final PermissionEvaluatorService permissions;
    private final TeacherSectionAccess teacherAccess;

    public record Contact(
            @Size(max = 150, message = "Use at most 150 characters.")
            @Pattern(regexp = "^$|^[\\p{L} .'-]+$", message = "Use letters only in the name.") String name,
            @Size(max = 60, message = "Use at most 60 characters.")
            @Pattern(regexp = "^$|^[\\p{L} .'-]+$", message = "Use letters only, for example Spouse or Father.") String relationship,
            @Pattern(regexp = "^$|^\\+[1-9][0-9]{7,14}$", message = "Use the country code, for example +919876543210.") String mobile) {}

    private static final String STUDENT_SELECT = "SELECT institution_id, emergency_contact_name AS name, emergency_contact_relationship AS relationship, emergency_contact_mobile AS mobile FROM app.student_profile WHERE tenant_id=? AND student_profile_id=?";
    private static final String STAFF_SELECT = "SELECT (SELECT a.institution_id FROM app.staff_assignment a WHERE a.tenant_id=s.tenant_id AND a.staff_profile_id=s.staff_profile_id AND a.status='ACTIVE' ORDER BY a.effective_from DESC LIMIT 1) AS institution_id, s.emergency_contact_name AS name, s.emergency_contact_relationship AS relationship, s.emergency_contact_mobile AS mobile FROM app.staff_profile s WHERE s.tenant_id=? AND s.staff_profile_id=?";

    @GetMapping({"/v1/tenants/{tenantId}/students/{id}/emergency-contact", "/api/tenants/{tenantId}/students/{id}/emergency-contact"})
    @Transactional(readOnly = true)
    public Contact student(@PathVariable UUID tenantId, @PathVariable UUID id, Authentication authentication) {
        return read(tenantId, id, authentication, STUDENT_SELECT, "STUDENT_SEARCH", true);
    }

    @PutMapping({"/v1/tenants/{tenantId}/students/{id}/emergency-contact", "/api/tenants/{tenantId}/students/{id}/emergency-contact"})
    @Transactional
    public Contact saveStudent(@PathVariable UUID tenantId, @PathVariable UUID id, @Valid @RequestBody Contact contact, Authentication authentication) {
        requireNameAndMobileTogether(contact);
        TenantPrincipal actor = check(tenantId, id, authentication, STUDENT_SELECT, "STUDENT_RECORD_EDIT", true).actor();
        jdbc.update("UPDATE app.student_profile SET emergency_contact_name=?, emergency_contact_relationship=?, emergency_contact_mobile=?, updated_by=? WHERE tenant_id=? AND student_profile_id=?",
                blankToNull(contact.name()), blankToNull(contact.relationship()), blankToNull(contact.mobile()), actor.userAccountId(), tenantId, id);
        return contact;
    }

    @GetMapping({"/v1/tenants/{tenantId}/staff/{id}/emergency-contact", "/api/tenants/{tenantId}/staff/{id}/emergency-contact"})
    @Transactional(readOnly = true)
    public Contact staff(@PathVariable UUID tenantId, @PathVariable UUID id, Authentication authentication) {
        return read(tenantId, id, authentication, STAFF_SELECT, "STAFF_RECORD_VIEW", false);
    }

    @PutMapping({"/v1/tenants/{tenantId}/staff/{id}/emergency-contact", "/api/tenants/{tenantId}/staff/{id}/emergency-contact"})
    @Transactional
    public Contact saveStaff(@PathVariable UUID tenantId, @PathVariable UUID id, @Valid @RequestBody Contact contact, Authentication authentication) {
        requireNameAndMobileTogether(contact);
        TenantPrincipal actor = check(tenantId, id, authentication, STAFF_SELECT, "STAFF_RECORD_MANAGE", false).actor();
        jdbc.update("UPDATE app.staff_profile SET emergency_contact_name=?, emergency_contact_relationship=?, emergency_contact_mobile=?, updated_by=? WHERE tenant_id=? AND staff_profile_id=?",
                blankToNull(contact.name()), blankToNull(contact.relationship()), blankToNull(contact.mobile()), actor.userAccountId(), tenantId, id);
        return contact;
    }

    /**
     * One rule for every emergency contact form: a contact is a name and a mobile together; the
     * relationship is optional. Filling any field needs both (all empty clears the contact). The
     * Add staff form and the emergency contact popup check the same thing before sending.
     */
    static void requireNameAndMobileTogether(Contact contact) {
        boolean anyFilled = !blank(contact.name()) || !blank(contact.relationship()) || !blank(contact.mobile());
        if (!anyFilled) return;
        if (blank(contact.name()))
            throw new BusinessRuleViolationException("VALIDATION_FAILED", "Enter the emergency contact's name.", "name");
        if (blank(contact.mobile()))
            throw new BusinessRuleViolationException("VALIDATION_FAILED", "Enter the emergency contact's mobile number.", "mobile");
    }

    private static boolean blank(String value) {
        return value == null || value.isBlank();
    }

    private Contact read(UUID tenantId, UUID id, Authentication authentication, String select, String action, boolean student) {
        Map<String, Object> row = check(tenantId, id, authentication, select, action, student).row();
        return new Contact((String) row.get("name"), (String) row.get("relationship"), (String) row.get("mobile"));
    }

    private record Checked(TenantPrincipal actor, Map<String, Object> row) {}

    private Checked check(UUID tenantId, UUID id, Authentication authentication, String select, String action, boolean student) {
        if (authentication == null || !(authentication.getPrincipal() instanceof TenantPrincipal actor) || !tenantId.equals(actor.tenantId())) {
            throw new UnauthorizedException("Tenant authentication is required.");
        }
        List<Map<String, Object>> rows = jdbc.queryForList(select, tenantId, id);
        if (rows.isEmpty()) throw new ResourceNotFoundException(student ? "Student not found." : "Staff member not found.");
        RbacPrincipal principal = new RbacPrincipal(tenantId, actor.userAccountId());
        permissions.authorize(principal, action, permissions.targetScope(principal, (UUID) rows.get(0).get("institution_id"), null), RbacTarget.NONE);
        if (student && teacherAccess.isRestricted()
                && teacherAccess.requireStudent(tenantId, actor.userAccountId(), id) != TeacherSectionAccess.Level.FULL) {
            throw new UnauthorizedException("Only the class teacher of this student's section can see this.");
        }
        return new Checked(actor, rows.get(0));
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
