package com.edu360.api.approval;

import java.util.List;
import java.util.Locale;
import java.util.UUID;

import javax.sql.DataSource;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import com.edu360.api.selfservice.InAppNotifier;

/**
 * WHAT: writes the in-app notifications of a standalone school's approval life cycle (decision TPA-16):
 * the approvers when something needs them, the requester when it is decided (with the reject reason), and the
 * School Admin and Management when nobody can approve.
 *
 * HOW: recipients are the users with an ACTIVE assignment to the approver role (tenant-wide, or at the request's
 * institution). Delivery goes through {@link InAppNotifier}, which is best effort and runs in its own
 * transaction, so a notification problem can never undo an approval. A dedupe key per request, step and
 * recipient stops duplicates.
 *
 * WHY separate: callers only run it for a standalone school, so no other tenant type receives new notifications.
 */
@Component
public class ApprovalNotifier {
    private static final Logger log = LoggerFactory.getLogger(ApprovalNotifier.class);

    private JdbcTemplate jdbc;
    private InAppNotifier notifier;

    @Autowired(required = false)
    public void setDataSource(DataSource dataSource) { this.jdbc = new JdbcTemplate(dataSource); }

    @Autowired(required = false)
    public void setInAppNotifier(InAppNotifier notifier) { this.notifier = notifier; }

    /** Plain-words name of a process, for notification titles. */
    public static String label(String processCode) {
        if (processCode == null) return "request";
        String p = processCode.toUpperCase(Locale.ROOT);
        if (p.startsWith("SALARY_CHANGE")) return "salary change";
        if (p.startsWith("PAYROLL_RUN")) return "monthly payroll";
        if (p.startsWith("PAYROLL_UNLOCK")) return "payroll unlock";
        if (p.equals("STAFF_BANK_CHANGE")) return "bank account change";
        if (p.startsWith("STUDENT_LEAVE")) return "student leave request";
        // QA TC-22: workflow codes such as TEACHER_LEAVE_SCHOOL must read as plain words, not "teacher leave school".
        if (p.contains("LEAVE") && !p.contains("DELEGATION")) return "leave request";
        if (p.startsWith("MARKS_")) return "exam marks";
        return switch (p) {
            case "FEE_STRUCTURE" -> "fee structure";
            case "CONCESSION" -> "fee concession";
            case "SCHOLARSHIP_LIST" -> "scholarship list";
            case "EXAM_TIMETABLE" -> "exam timetable";
            case "PROMOTION" -> "student promotion";
            case "GUARDIAN_CHANGE" -> "guardian change";
            case "CERTIFICATE_REQUEST" -> "certificate request";
            case "COMMUNITY_POST" -> "community post";
            case "EVENT" -> "event";
            case "ATTENDANCE_BULK_UPLOAD_ADMIN" -> "bulk attendance upload";
            default -> p.startsWith("ATTENDANCE_CORRECTION") ? "attendance correction"
                    : p.toLowerCase(Locale.ROOT).replace('_', ' ');
        };
    }

    /** UX-39: "A leave request" / "An exam marks" never: "Exam marks" (plural) take no article. */
    static String withArticle(String label) {
        if (isPlural(label)) return Character.toUpperCase(label.charAt(0)) + label.substring(1);
        return ("aeiou".indexOf(Character.toLowerCase(label.charAt(0))) >= 0 ? "An " : "A ") + label;
    }

    /** UX-39: "was" / "were" to match the label. */
    static String wasOrWere(String label) {
        return isPlural(label) ? "were" : "was";
    }

    private static boolean isPlural(String label) {
        return label.endsWith("marks");
    }

    /** Tells the holders of {@code roleCode} that a request is waiting for them. */
    public void notifyApprovers(UUID tenantId, UUID institutionId, String roleCode, UUID requestId,
            String processCode, int stepNo, UUID requesterUserId) {
        if (jdbc == null || notifier == null || roleCode == null) return;
        String title = "Waiting for your approval: " + label(processCode);
        String body = withArticle(label(processCode)) + (isPlural(label(processCode)) ? " need" : " needs")
                + " your decision. Open Approvals to review it.";
        for (UUID user : holders(tenantId, institutionId, roleCode)) {
            if (user.equals(requesterUserId)) continue;
            notifier.notify(tenantId, user, institutionId, "APPROVAL_WAITING", title, body,
                    "APPROVAL_REQUEST", requestId, requesterUserId, "HIGH",
                    "approval-waiting-" + requestId + "-" + stepNo + "-" + user);
        }
    }

    /**
     * Tells the approver of one step: the named person when the step names one (student leave mentor, HOD or
     * class teacher), otherwise every holder of the step's role. Used by student leave in every tenant type.
     */
    public void notifyStep(UUID tenantId, ApprovalRequest request, ApprovalStep step) {
        if (request == null || step == null) return;
        UUID requestId = request.getId().getApprovalRequestId();
        if (step.getApproverUserId() == null) {
            notifyApprovers(tenantId, request.getInstitutionId(), step.getApproverRoleCode(), requestId,
                    request.getProcessCode(), step.getStepNo(), request.getRequestedByUserId());
            return;
        }
        if (notifier == null || step.getApproverUserId().equals(request.getRequestedByUserId())) return;
        String label = label(request.getProcessCode());
        notifier.notify(tenantId, step.getApproverUserId(), request.getInstitutionId(), "APPROVAL_WAITING",
                "Waiting for your approval: " + label,
                withArticle(label) + " needs your decision. Open Approvals to review it.",
                "APPROVAL_REQUEST", requestId, request.getRequestedByUserId(), "HIGH",
                "approval-waiting-" + requestId + "-" + step.getStepNo() + "-" + step.getApproverUserId());
    }

    /** Tells the requester the final outcome; a rejection carries the reason. */
    public void notifyRequester(UUID tenantId, UUID institutionId, UUID requestId, String processCode,
            UUID requesterUserId, UUID decidedBy, boolean approved, String remark) {
        if (notifier == null || requesterUserId == null) return;
        String title = "Your " + label(processCode) + " " + wasOrWere(label(processCode)) + " " + (approved ? "approved" : "rejected");
        String body = approved ? "It has been approved and applied."
                : "Reason: " + (remark == null || remark.isBlank() ? "no reason given" : remark.trim())
                        + ". You can correct it and submit it again.";
        notifier.notify(tenantId, requesterUserId, institutionId,
                approved ? "APPROVAL_APPROVED" : "APPROVAL_REJECTED", title, body,
                "APPROVAL_REQUEST", requestId, decidedBy, "NORMAL",
                "approval-decided-" + requestId + "-" + requesterUserId);
    }

    /** Nobody can approve: tell the School Admin and Management so they can add the missing post. */
    public void notifyBlocked(UUID tenantId, UUID institutionId, UUID requestId, String processCode,
            UUID requesterUserId) {
        if (jdbc == null || notifier == null) return;
        String title = "No approver for: " + label(processCode);
        String body = withArticle(label(processCode)) + " cannot be approved because no approver is set up. "
                + "Add a Principal or Management post, then ask for it to be sent again.";
        for (String role : List.of("SCHOOL_ADMIN", "MANAGEMENT")) {
            for (UUID user : holders(tenantId, institutionId, role)) {
                notifier.notify(tenantId, user, institutionId, "APPROVAL_BLOCKED", title, body,
                        "APPROVAL_REQUEST", requestId, requesterUserId, "HIGH",
                        "approval-blocked-" + requestId + "-" + user);
            }
        }
    }

    private List<UUID> holders(UUID tenantId, UUID institutionId, String roleCode) {
        try {
            return jdbc.query("""
                    SELECT DISTINCT ura.user_account_id
                      FROM app.user_role_assignment ura
                      JOIN app.role_definition rd
                        ON rd.tenant_id=ura.tenant_id AND rd.role_definition_id=ura.role_definition_id
                     WHERE ura.tenant_id=? AND rd.role_code=? AND ura.status='ACTIVE' AND rd.status='ACTIVE'
                       AND (ura.effective_from IS NULL OR ura.effective_from<=now())
                       AND (ura.effective_to IS NULL OR ura.effective_to>now())
                       AND (ura.scope_type='TENANT' OR ?::uuid IS NULL OR ura.institution_id=?::uuid)
                    """, (rs, i) -> rs.getObject(1, UUID.class), tenantId, roleCode, institutionId, institutionId);
        } catch (RuntimeException ex) {
            log.warn("Could not look up approvers for notification [tenant={}, role={}]", tenantId, roleCode, ex);
            return List.of();
        }
    }
}
