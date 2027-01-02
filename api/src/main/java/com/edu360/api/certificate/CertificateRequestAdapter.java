package com.edu360.api.certificate;

import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.document.service.CertificateService;
import com.edu360.api.exception.BusinessRuleViolationException;
import com.edu360.api.governance.service.NoDuesVerificationService;
import com.edu360.api.rbac.PermissionEvaluatorService;
import com.edu360.api.rbac.RbacPrincipal;
import com.edu360.api.rbac.RbacScope;
import com.edu360.api.rbac.RbacTarget;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Bridges year-end withdrawal to the existing certificate request, approval,
 * No-Dues override and issuance workflow. It deliberately does not create a
 * second certificate lifecycle or bypass the existing approval/issuance gates.
 */
@Service
public class CertificateRequestAdapter implements YearEndCertificatePort {
    private final JdbcTemplate jdbc;
    private final NoDuesVerificationService noDues;
    private final PermissionEvaluatorService permissions;
    private final CertificateService certificates;

    public CertificateRequestAdapter(JdbcTemplate jdbc, NoDuesVerificationService noDues,
            PermissionEvaluatorService permissions, CertificateService certificates) {
        this.jdbc = jdbc;
        this.noDues = noDues;
        this.permissions = permissions;
        this.certificates = certificates;
    }

    @Override
    @Transactional
    public Map<String, Object> requestTransferCertificate(TenantPrincipal actor, UUID studentId,
            String details, String overrideReason) {
        if (details == null || details.isBlank() || details.trim().length() > 1000) {
            throw new BusinessRuleViolationException("CERTIFICATE_DETAILS_REQUIRED",
                    "Enter a reason for the transfer certificate or year-end withdrawal.");
        }
        UUID institution = jdbc.query("""
                SELECT institution_id FROM app.student_profile
                 WHERE tenant_id=? AND student_profile_id=?
                """, rs -> rs.next() ? rs.getObject(1, UUID.class) : null, actor.tenantId(), studentId);
        if (institution == null) {
            throw new BusinessRuleViolationException("STUDENT_NOT_FOUND",
                    "The student record was not found in this institution.");
        }
        UUID templateId = jdbc.query("""
                SELECT certificate_template_id FROM app.certificate_template
                 WHERE tenant_id=? AND institution_id=? AND type='TRANSFER_CERTIFICATE'
                   AND status='ACTIVE'
                 ORDER BY created_at DESC LIMIT 1
                """, rs -> rs.next() ? rs.getObject(1, UUID.class) : null, actor.tenantId(), institution);
        if (templateId == null) {
            throw new BusinessRuleViolationException("TRANSFER_CERTIFICATE_TEMPLATE_MISSING",
                    "No active transfer-certificate template is available. Ask the institution administrator to activate one in Certificates, then submit the request again.");
        }

        CertificateService.Request request = certificates.request(actor, studentId, templateId, details.trim());
        if ("NO_DUES_PENDING".equals(request.status()) && overrideReason != null && !overrideReason.isBlank()) {
            certificates.overrideNoDues(actor, request.certificateRequestId(), overrideReason.trim());
            return Map.of("certificateRequestId", request.certificateRequestId(),
                    "requestType", "TRANSFER_CERTIFICATE", "status", "APPROVED",
                    "noDuesResult", "DUES_PENDING",
                    "message", "The existing No-Dues override was recorded. The request still follows the certificate issuance workflow.");
        }
        boolean duesPending = "NO_DUES_PENDING".equals(request.status());
        return Map.of("certificateRequestId", request.certificateRequestId(),
                "requestType", "TRANSFER_CERTIFICATE", "status", request.status(),
                "noDuesResult", duesPending ? "DUES_PENDING" : "CHECKED",
                "message", duesPending
                        ? "The request is saved, but certificate approval and issue are blocked by outstanding or unconfirmed No-Dues items. Clear them or record the existing reasoned override in Certificates, then continue with the approval and issue steps."
                        : "The transfer-certificate request was added to the existing Certificates workflow. Complete its approval and issue steps before applying withdrawal.");
    }

    @Override
    @Transactional
    public Map<String, Object> completeYearEndWithdrawal(TenantPrincipal actor, UUID requestId,
            String reason, String noDuesOverrideReason) {
        Map<String, Object> request = jdbc.query("""
                SELECT institution_id,student_id,status,no_dues_override_at,withdrawal_applied_at
                  FROM app.certificate_request
                 WHERE tenant_id=? AND certificate_request_id=? FOR UPDATE
                """, rs -> rs.next() ? Map.of(
                        "institutionId", rs.getObject("institution_id", UUID.class),
                        "studentId", rs.getObject("student_id", UUID.class),
                        "status", rs.getString("status"),
                        "overrideAt", rs.getObject("no_dues_override_at") == null ? "" : rs.getObject("no_dues_override_at").toString(),
                        "withdrawalAppliedAt", rs.getObject("withdrawal_applied_at") == null ? "" : rs.getObject("withdrawal_applied_at").toString())
                        : null, actor.tenantId(), requestId);
        if (request == null) {
            throw new BusinessRuleViolationException("CERTIFICATE_REQUEST_NOT_FOUND",
                    "The transfer-certificate request was not found.");
        }
        UUID institution = (UUID) request.get("institutionId");
        UUID studentId = (UUID) request.get("studentId");
        RbacPrincipal principal = new RbacPrincipal(actor.tenantId(), actor.userAccountId());
        permissions.authorize(principal, "CERTIFICATE_PREPARE", RbacScope.institution(institution), RbacTarget.NONE);
        permissions.authorize(principal, "STUDENT_STATUS_CHANGE", RbacScope.institution(institution), RbacTarget.NONE);
        if (!"ISSUED".equals(request.get("status"))) {
            throw new BusinessRuleViolationException("CERTIFICATE_NOT_ISSUED",
                    "Complete the existing certificate approval and issue steps before applying the year-end withdrawal.");
        }
        Integer issued = jdbc.queryForObject("""
                SELECT count(*) FROM app.certificate_issuance
                 WHERE tenant_id=? AND certificate_request_id=?
                """, Integer.class, actor.tenantId(), requestId);
        if (issued == null || issued != 1) {
            throw new BusinessRuleViolationException("CERTIFICATE_ISSUANCE_MISSING",
                    "The existing certificate workflow has not recorded an issued transfer certificate. Return to Certificates and contact the institution office if the issue action is unavailable.");
        }
        if (!String.valueOf(request.get("withdrawalAppliedAt")).isBlank()) {
            throw new BusinessRuleViolationException("WITHDRAWAL_ALREADY_APPLIED",
                    "This year-end withdrawal has already been applied.");
        }
        NoDuesVerificationService.ClearanceResult clearance = noDues.verifyClearance(studentId);
        boolean existingOverride = !String.valueOf(request.get("overrideAt")).isBlank();
        if (!clearance.clear() && !existingOverride) {
            String blockers = clearance.items().stream().filter(NoDuesVerificationService.DuesItem::blocking)
                    .map(item -> item.description() + " (" + item.itemCount() + " item(s), " + item.outstandingAmount() + ")")
                    .collect(java.util.stream.Collectors.joining("; "));
            throw new BusinessRuleViolationException("NO_DUES_PENDING",
                    "Year-end withdrawal is blocked by: " + (blockers.isBlank() ? "an unconfirmed No-Dues check" : blockers)
                            + ". Clear the dues or record the existing No-Dues override in Certificates before issuing the transfer certificate. Contact the institution office if a balance is disputed.");
        }
        if (reason == null || reason.isBlank() || reason.trim().length() > 500) {
            throw new BusinessRuleViolationException("WITHDRAWAL_REASON_REQUIRED",
                    "Enter a year-end withdrawal reason of up to 500 characters.");
        }
        Map<String, Object> enrollment = jdbc.query("""
                SELECT e.enrollment_id,s.end_date
                  FROM app.student_enrollment e
                  JOIN app.academic_session s ON s.tenant_id=e.tenant_id
                   AND s.academic_session_id=e.academic_session_id
                 WHERE e.tenant_id=? AND e.institution_id=? AND e.student_profile_id=?
                   AND e.outcome='IN_PROGRESS' AND e.ended_on IS NULL
                 ORDER BY e.started_on DESC LIMIT 1 FOR UPDATE OF e
                """, rs -> rs.next() ? Map.of("enrollmentId", rs.getObject("enrollment_id", UUID.class),
                        "endDate", rs.getDate("end_date")) : null,
                actor.tenantId(), institution, studentId);
        if (enrollment == null) {
            throw new BusinessRuleViolationException("ACTIVE_ENROLLMENT_NOT_FOUND",
                    "No current enrollment was found. Review the student record and contact the institution administrator.");
        }
        jdbc.update("""
                UPDATE app.student_enrollment SET outcome='WITHDRAWN',ended_on=?,updated_by=?
                 WHERE tenant_id=? AND enrollment_id=?
                """, enrollment.get("endDate"), actor.userAccountId(), actor.tenantId(), enrollment.get("enrollmentId"));
        jdbc.update("""
                UPDATE app.student_profile SET status='WITHDRAWN',status_reason=?,status_changed_at=now(),updated_by=?
                 WHERE tenant_id=? AND student_profile_id=?
                """, reason.trim(), actor.userAccountId(), actor.tenantId(), studentId);
        jdbc.update("""
                UPDATE app.certificate_request SET withdrawal_applied_by_user_id=?,withdrawal_applied_at=now(),
                       no_dues_result=?,updated_by=?,updated_at=now()
                 WHERE tenant_id=? AND certificate_request_id=? AND withdrawal_applied_at IS NULL
                """, actor.userAccountId(), clearance.clear() ? "CLEAR" : "DUES_PENDING",
                actor.userAccountId(), actor.tenantId(), requestId);
        return Map.of("status", "WITHDRAWN",
                "message", "The student was withdrawn at the end of the academic year. The issued transfer certificate remains available in the existing Certificates workspace.");
    }
}
