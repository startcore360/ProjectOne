package com.edu360.api.academic;

import com.edu360.api.approval.ApprovalOutcomeHandler;
import com.edu360.api.approval.ApprovalRequest;
import com.edu360.api.approval.ApprovalRequestId;
import com.edu360.api.approval.ApprovalRequestRepository;
import com.edu360.api.approval.ApprovalStep;
import com.edu360.api.approval.ApprovalStepId;
import com.edu360.api.approval.ApprovalStepRepository;
import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.exception.BusinessRuleViolationException;
import com.edu360.api.exception.ResourceNotFoundException;
import com.edu360.api.rbac.PermissionEvaluatorService;
import com.edu360.api.rbac.RbacPrincipal;
import com.edu360.api.rbac.RbacScope;
import com.edu360.api.rbac.RbacTarget;
import com.edu360.api.tenant.TenantContext;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Result publication, withdrawal approval and marksheet read model over the existing V4 result tables. */
@Service
public class ResultPublicationService implements ApprovalOutcomeHandler {
    private final JdbcTemplate jdbc;
    private final PermissionEvaluatorService permissions;
    private final ApprovalRequestRepository approvalRequests;
    private final ApprovalStepRepository approvalSteps;

    public ResultPublicationService(JdbcTemplate jdbc, PermissionEvaluatorService permissions,
            ApprovalRequestRepository approvalRequests, ApprovalStepRepository approvalSteps) {
        this.jdbc=jdbc; this.permissions=permissions; this.approvalRequests=approvalRequests; this.approvalSteps=approvalSteps;
    }

    @Transactional(readOnly=true)
    public List<Map<String,Object>> exams(UUID tenantId,TenantPrincipal actor,UUID institutionId) {
        authorizeAny(tenantId,actor,institutionId,"RESULT_VIEW","RESULT_PUBLISH","RESULT_WITHDRAW");
        return jdbc.queryForList("SELECT exam_id,exam_name,exam_type,start_date,end_date,status FROM app.exam WHERE tenant_id=? AND institution_id=? ORDER BY start_date DESC,exam_name",tenantId,institutionId);
    }

    @Transactional(readOnly=true)
    public List<Map<String,Object>> publications(UUID tenantId,TenantPrincipal actor,UUID institutionId) {
        authorizeAny(tenantId,actor,institutionId,"RESULT_VIEW","RESULT_PUBLISH","RESULT_WITHDRAW");
        return jdbc.queryForList("""
                SELECT rp.result_publication_id,rp.exam_id,e.exam_name,rp.section_id,s.section_name,
                       rp.status,rp.published_at,rp.withdrawn_at,rp.publisher_basis
                  FROM app.result_publication rp
                  JOIN app.exam e ON e.tenant_id=rp.tenant_id AND e.exam_id=rp.exam_id
                  LEFT JOIN app.section s ON s.tenant_id=rp.tenant_id AND s.institution_id=rp.institution_id AND s.section_id=rp.section_id
                 WHERE rp.tenant_id=? AND rp.institution_id=?
                 ORDER BY rp.published_at DESC
                """,tenantId,institutionId);
    }

    @Transactional(readOnly=true)
    public Map<String,Object> marksheet(UUID tenantId,TenantPrincipal actor,UUID institutionId,UUID examId,String admissionNumber) {
        authorize(tenantId,actor,"RESULT_VIEW",institutionId);
        Map<String,Object> result;
        try {
            result=jdbc.queryForMap("""
                    SELECT r.result_id,r.institution_id,r.exam_id,r.enrollment_id,p.full_name,p.student_code,p.admission_id,
                           x.exam_name,r.total_marks,r.max_total_marks,r.percentage,r.overall_outcome,
                           r.semester_gpa,r.cgpa,r.status,r.calculated_at,gsv.scheme_name
                      FROM app.result r
                      JOIN app.student_enrollment e ON e.tenant_id=r.tenant_id AND e.institution_id=r.institution_id AND e.enrollment_id=r.enrollment_id
                      JOIN app.student_profile p ON p.tenant_id=e.tenant_id AND p.institution_id=e.institution_id AND p.student_profile_id=e.student_profile_id
                      JOIN app.exam x ON x.tenant_id=r.tenant_id AND x.institution_id=r.institution_id AND x.exam_id=r.exam_id
                      JOIN app.grading_scheme_version gsv ON gsv.tenant_id=r.tenant_id AND gsv.grading_scheme_version_id=r.grading_scheme_version_id
                     WHERE r.tenant_id=? AND r.institution_id=? AND r.exam_id=? AND r.status='PUBLISHED'
                       AND (p.admission_id=? OR p.student_code=?)
                       AND EXISTS (
                         SELECT 1 FROM app.result_publication rp
                          WHERE rp.tenant_id=r.tenant_id AND rp.institution_id=r.institution_id
                            AND rp.exam_id=r.exam_id AND rp.status='PUBLISHED'
                            AND (rp.section_id IS NULL OR rp.section_id=e.section_id)
                       )
                    """,tenantId,institutionId,examId,admissionNumber,admissionNumber);
        } catch(org.springframework.dao.EmptyResultDataAccessException ex) {
            throw new ResourceNotFoundException("No result was found for that admission number and exam.");
        }
        List<Map<String,Object>> lines=jdbc.queryForList("""
                SELECT s.subject_name,rl.marks_obtained,rl.grade_label,rl.grade_points,rl.credits,rl.is_pass,rl.special_code
                  FROM app.result_line rl JOIN app.subject s
                    ON s.tenant_id=rl.tenant_id AND s.institution_id=rl.institution_id AND s.subject_id=rl.subject_id
                 WHERE rl.tenant_id=? AND rl.institution_id=? AND rl.result_id=?
                 ORDER BY s.subject_name
                """,tenantId,institutionId,result.get("result_id"));
        result.put("lines",lines);
        return result;
    }

    @Transactional
    public Map<String,Object> withdraw(UUID tenantId,TenantPrincipal actor,UUID publicationId,String reason) {
        if(reason==null||reason.isBlank()) throw new BusinessRuleViolationException("RESULT_WITHDRAW_REASON_REQUIRED","Enter a reason before withdrawing published results.");
        if(reason.length()>1000) throw new BusinessRuleViolationException("RESULT_WITHDRAW_REASON_TOO_LONG","Keep the withdrawal reason within 1,000 characters.");
        Map<String,Object> publication=publication(tenantId,publicationId);
        UUID institutionId=(UUID)publication.get("institution_id");
        authorize(tenantId,actor,"RESULT_WITHDRAW",institutionId);
        if(!"PUBLISHED".equals(publication.get("status"))) throw new BusinessRuleViolationException("RESULT_NOT_PUBLISHED","Only a currently published result can be withdrawn.");
        String role=TenantContext.currentActiveRoleCode();
        if(role==null||role.isBlank()) throw new BusinessRuleViolationException("ACTIVE_ROLE_REQUIRED","Select your active role before withdrawing results.");
        Map<String,Object> mode=jdbc.queryForMap("SELECT institution_type,under_university,external_university_mode FROM app.institution WHERE tenant_id=? AND institution_id=?",tenantId,institutionId);
        boolean college="COLLEGE".equalsIgnoreCase(String.valueOf(mode.get("institution_type")));
        boolean underUniversity=Boolean.TRUE.equals(mode.get("under_university"));
        boolean external=Boolean.TRUE.equals(mode.get("external_university_mode"));
        if(college && underUniversity && !external && !"CONTROLLER_OF_EXAMINATIONS".equalsIgnoreCase(role))
            throw new BusinessRuleViolationException("WRONG_WITHDRAWER_FOR_MODE","For a university-affiliated college, the Controller of Examinations must withdraw results.");
        if(college && (!underUniversity || external) && !"COLLEGE_ADMIN".equalsIgnoreCase(role))
            throw new BusinessRuleViolationException("WRONG_WITHDRAWER_FOR_MODE","For a standalone or external-university college, the College Admin must request withdrawal.");
        if(!college && !"SCHOOL_PRINCIPAL".equalsIgnoreCase(role))
            throw new BusinessRuleViolationException("WRONG_WITHDRAWER_FOR_MODE","Only the School Principal can withdraw school results.");
        boolean requiresApproval=college && "COLLEGE_ADMIN".equalsIgnoreCase(role) && (!underUniversity || external);
        UUID requestId=UUID.randomUUID(),approvalId=null;
        if(requiresApproval) {
            approvalId=UUID.randomUUID();
            Instant now=Instant.now();
            approvalRequests.save(ApprovalRequest.builder().id(new ApprovalRequestId(tenantId,approvalId)).institutionId(institutionId)
                    .processCode("RESULT_WITHDRAW_STANDALONE").subjectType("RESULT_WITHDRAWAL_REQUEST").subjectId(requestId)
                    .requestedByUserId(actor.userAccountId()).requesterActiveRole(role).status("PENDING").currentStepNo((short)1)
                    .createdAt(now).createdBy(actor.userAccountId()).updatedAt(now).updatedBy(actor.userAccountId()).rowVersion(1).build());
            approvalSteps.save(ApprovalStep.builder().id(new ApprovalStepId(tenantId,UUID.randomUUID()))
                    .approvalRequestId(approvalId).stepNo((short)1).approverRoleCode("Principal").decision("PENDING")
                    .createdAt(now).createdBy(actor.userAccountId()).updatedAt(now).updatedBy(actor.userAccountId()).rowVersion(1).build());
        }
        jdbc.update("""
                INSERT INTO app.result_withdrawal_request
                (tenant_id,result_withdrawal_request_id,institution_id,result_publication_id,requested_by_user_id,
                 requested_active_role,reason,requires_approval,approval_request_id,status,created_by,updated_by)
                VALUES (?,?,?,?,?,?,?,?,?, 'REQUESTED',?,?)
                """,tenantId,requestId,institutionId,publicationId,actor.userAccountId(),role,reason.trim(),
                requiresApproval,approvalId,actor.userAccountId(),actor.userAccountId());
        if(!requiresApproval) executeWithdrawal(tenantId,requestId,actor.userAccountId());
        return jdbc.queryForMap("SELECT result_withdrawal_request_id,status,requires_approval,approval_request_id,reason FROM app.result_withdrawal_request WHERE tenant_id=? AND result_withdrawal_request_id=?",tenantId,requestId);
    }

    @Transactional
    public Map<String,Object> republish(UUID tenantId,TenantPrincipal actor,UUID publicationId) {
        Map<String,Object> old=publication(tenantId,publicationId);
        UUID institutionId=(UUID)old.get("institution_id");
        authorize(tenantId,actor,"RESULT_PUBLISH",institutionId);
        if(!"WITHDRAWN".equals(old.get("status"))) throw new BusinessRuleViolationException("RESULT_REPUBLISH_REQUIRES_WITHDRAWAL","Withdraw the published result before publishing it again.");
        String role=TenantContext.currentActiveRoleCode();
        if(role==null||role.isBlank()) throw new BusinessRuleViolationException("ACTIVE_ROLE_REQUIRED","Select your active publishing role.");
        Map<String,Object> mode=jdbc.queryForMap("SELECT institution_type,under_university,external_university_mode FROM app.institution WHERE tenant_id=? AND institution_id=?",tenantId,institutionId);
        String basis=publisherBasis(role,String.valueOf(mode.get("institution_type")),Boolean.TRUE.equals(mode.get("under_university")),Boolean.TRUE.equals(mode.get("external_university_mode")));
        UUID newId=UUID.randomUUID();
        try {
            jdbc.update("""
                    INSERT INTO app.result_publication
                    (tenant_id,result_publication_id,institution_id,exam_id,section_id,published_by_user_id,
                     published_active_role,publisher_basis,status,created_by,updated_by)
                    VALUES (?,?,?,?,?,?,?,?, 'PUBLISHED',?,?)
                    """,tenantId,newId,institutionId,old.get("exam_id"),old.get("section_id"),
                    actor.userAccountId(),role,basis,actor.userAccountId(),actor.userAccountId());
        } catch(DataAccessException ex) {
            throw publishGateMessage(ex);
        }
        return publication(tenantId,newId);
    }

    @Override public boolean supports(ApprovalRequest request) {
        return request!=null && "RESULT_WITHDRAWAL_REQUEST".equalsIgnoreCase(request.getSubjectType());
    }

    @Override @Transactional public void apply(UUID tenantId,ApprovalRequest request,boolean approved,UUID actorUserId) {
        if(!supports(request)) return;
        if(approved) executeWithdrawal(tenantId,request.getSubjectId(),actorUserId);
        else jdbc.update("UPDATE app.result_withdrawal_request SET status='REJECTED',updated_by=? WHERE tenant_id=? AND result_withdrawal_request_id=? AND status='REQUESTED'",actorUserId,tenantId,request.getSubjectId());
    }

    private void executeWithdrawal(UUID tenantId,UUID requestId,UUID actor) {
        Map<String,Object> request=jdbc.queryForMap("SELECT result_publication_id FROM app.result_withdrawal_request WHERE tenant_id=? AND result_withdrawal_request_id=? AND status='REQUESTED'",tenantId,requestId);
        int withdrawn=jdbc.update("""
                UPDATE app.result_publication SET status='WITHDRAWN',withdrawal_request_id=?,withdrawn_at=now(),updated_at=now(),updated_by=?,row_version=row_version+1
                 WHERE tenant_id=? AND result_publication_id=? AND status='PUBLISHED'
                """,requestId,actor,tenantId,request.get("result_publication_id"));
        if(withdrawn!=1) throw new BusinessRuleViolationException("RESULT_WITHDRAWAL_STALE","This result publication is no longer published. Refresh the results list before continuing.");
        jdbc.update("UPDATE app.result_withdrawal_request SET status='EXECUTED',executed_at=now(),updated_by=? WHERE tenant_id=? AND result_withdrawal_request_id=? AND status IN ('REQUESTED','APPROVED')",actor,tenantId,requestId);
    }

    private Map<String,Object> publication(UUID tenantId,UUID publicationId) {
        try{return jdbc.queryForMap("SELECT result_publication_id,institution_id,exam_id,section_id,status,published_at,withdrawn_at FROM app.result_publication WHERE tenant_id=? AND result_publication_id=?",tenantId,publicationId);}
        catch(org.springframework.dao.EmptyResultDataAccessException ex){throw new ResourceNotFoundException("Result publication not found.");}
    }

    private String publisherBasis(String role,String institutionType,boolean underUniversity,boolean external) {
        if("SCHOOL".equalsIgnoreCase(institutionType)) {
            if("SCHOOL_PRINCIPAL".equalsIgnoreCase(role)) return "SCHOOL_PRINCIPAL";
            if("SCHOOL_ADMIN".equalsIgnoreCase(role)) return "SCHOOL_ADMIN";
        } else {
            if(underUniversity&&!external&&"CONTROLLER_OF_EXAMINATIONS".equalsIgnoreCase(role)) return "CONTROLLER";
            if((!underUniversity||external)&&"COLLEGE_ADMIN".equalsIgnoreCase(role)) return "COLLEGE_ADMIN";
        }
        throw new BusinessRuleViolationException("WRONG_PUBLISHER_FOR_MODE","Your active role is not the designated publisher for this institution.");
    }

    private BusinessRuleViolationException publishGateMessage(DataAccessException ex) {
        String message=ex.getMostSpecificCause()==null?ex.getMessage():ex.getMostSpecificCause().getMessage();
        if(message!=null&&message.contains("RESULT_NOT_APPROVED")) return new BusinessRuleViolationException("RESULT_NOT_APPROVED","Results are not ready to publish. Complete the required marks approval steps first.");
        if(message!=null&&message.contains("WRONG_PUBLISHER_FOR_MODE")) return new BusinessRuleViolationException("WRONG_PUBLISHER_FOR_MODE","Your role is not authorized to publish results for this institution.");
        return new BusinessRuleViolationException("RESULT_PUBLISH_BLOCKED","The result publish gate did not pass. Check marks approval and publisher authority, then contact the examination office.");
    }

    private void authorizeAny(UUID tenantId,TenantPrincipal actor,UUID institutionId,String... actions) {
        RbacPrincipal principal=new RbacPrincipal(tenantId,actor.userAccountId());
        for(String action:actions) if(permissions.can(principal,action,RbacScope.institution(institutionId),RbacTarget.NONE).allowed()) return;
        throw new com.edu360.api.exception.UnauthorizedException("You do not have permission to view result publications for this institution.");
    }

    private void authorize(UUID tenantId,TenantPrincipal actor,String action,UUID institutionId) {
        permissions.authorize(new RbacPrincipal(tenantId,actor.userAccountId()),action,RbacScope.institution(institutionId),RbacTarget.NONE);
    }
}
