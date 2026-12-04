package com.edu360.api.student;

import com.edu360.api.approval.ApprovalOutcomeHandler;
import com.edu360.api.approval.ApprovalRequest;
import com.edu360.api.exception.BusinessRuleViolationException;
import com.edu360.api.governance.service.NoDuesVerificationService;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Records the Principal's decision; a separate RECORD_CORRECTION_APPLY action performs the edit. */
@Component
public class StudentRecordCorrectionApprovalOutcomeHandler implements ApprovalOutcomeHandler {
    private final JdbcTemplate jdbc;
    private final NoDuesVerificationService noDues;

    public StudentRecordCorrectionApprovalOutcomeHandler(JdbcTemplate jdbc,NoDuesVerificationService noDues) {
        this.jdbc=jdbc; this.noDues=noDues;
    }

    @Override
    public boolean supports(ApprovalRequest request) {
        return request!=null && "CERTIFICATE_REQUEST".equalsIgnoreCase(request.getSubjectType());
    }

    @Override
    @Transactional
    public void apply(UUID tenantId,ApprovalRequest approval,boolean approved,UUID actorUserId) {
        if(!supports(approval)) return;
        Map<String,Object> request;
        try { request=jdbc.queryForMap("SELECT student_profile_id,request_type,status,no_dues_result,no_dues_override_by FROM app.certificate_request WHERE tenant_id=? AND certificate_request_id=?",tenantId,approval.getSubjectId()); }
        catch(org.springframework.dao.EmptyResultDataAccessException ex) { throw new BusinessRuleViolationException("RECORD_CORRECTION_NOT_FOUND","The student record correction request could not be found in this institution."); }
        if(!"RECORD_CORRECTION".equals(request.get("request_type"))) return;
        if(approved) {
            NoDuesVerificationService.ClearanceResult clearance=noDues.verifyClearance((UUID)request.get("student_profile_id"));
            if(!clearance.clear()&&request.get("no_dues_override_by")==null)
                throw new BusinessRuleViolationException("NO_DUES_PENDING","The record correction cannot be approved until outstanding dues or clearances are resolved, or an authorized no-dues override is recorded.");
            String noDuesResult=clearance.clear()?"CLEAR":"DUES_PENDING";
            int changed=jdbc.update("UPDATE app.certificate_request SET status='APPROVED',no_dues_result=?,updated_by=? WHERE tenant_id=? AND certificate_request_id=? AND status='REQUESTED'",
                    noDuesResult,actorUserId,tenantId,approval.getSubjectId());
            if(changed!=1) throw new BusinessRuleViolationException("RECORD_CORRECTION_STALE","This record correction request is no longer awaiting approval.");
        } else {
            jdbc.update("UPDATE app.certificate_request SET status='REJECTED',updated_by=? WHERE tenant_id=? AND certificate_request_id=? AND status='REQUESTED'",actorUserId,tenantId,approval.getSubjectId());
        }
    }
}
