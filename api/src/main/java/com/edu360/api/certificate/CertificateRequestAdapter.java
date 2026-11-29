package com.edu360.api.certificate;

import com.edu360.api.config.TenantPrincipal;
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

@Service
public class CertificateRequestAdapter implements YearEndCertificatePort {
    private final JdbcTemplate jdbc;
    private final NoDuesVerificationService noDues;
    private final PermissionEvaluatorService permissions;

    public CertificateRequestAdapter(JdbcTemplate jdbc,NoDuesVerificationService noDues,PermissionEvaluatorService permissions){
        this.jdbc=jdbc;this.noDues=noDues;this.permissions=permissions;
    }

    @Override
    @Transactional
    public Map<String,Object> requestTransferCertificate(TenantPrincipal actor,UUID studentId,String details,String overrideReason){
        Map<String,Object> student=student(actor.tenantId(),studentId);
        UUID institution=(UUID)student.get("institution_id");
        RbacPrincipal principal=new RbacPrincipal(actor.tenantId(),actor.userAccountId());
        permissions.authorize(principal,"CERTIFICATE_REQUEST",RbacScope.institution(institution),RbacTarget.NONE);
        if(details==null||details.isBlank()||details.trim().length()>2000)
            throw new BusinessRuleViolationException("CERTIFICATE_DETAILS_REQUIRED","Enter a reason for the transfer certificate or year-end withdrawal.");
        NoDuesVerificationService.ClearanceResult clearance=noDues.verifyClearance(studentId);
        boolean overridden=!clearance.clear()&&overrideReason!=null&&!overrideReason.isBlank();
        if(!clearance.clear()&&!overridden){
            String blockers=clearance.items().stream().filter(NoDuesVerificationService.DuesItem::blocking)
                    .map(item->item.description()+" ("+item.itemCount()+" item(s), "+item.outstandingAmount()+")")
                    .collect(java.util.stream.Collectors.joining("; "));
            throw new BusinessRuleViolationException("NO_DUES_PENDING","Transfer certificate and withdrawal are on hold because these dues or clearances remain: "+(blockers.isBlank()?"the no-dues check could not confirm clearance":blockers)+". Clear them through the owning department or ask the Principal to use the existing no-dues override. Contact the institution office for help.");
        }
        if(overridden) permissions.authorize(principal,"NO_DUES_OVERRIDE",RbacScope.institution(institution),RbacTarget.NONE);
        UUID requestId=UUID.randomUUID();
        jdbc.update("""
          INSERT INTO app.certificate_request(tenant_id,certificate_request_id,student_profile_id,institution_id,
            requested_by_user_id,requester_kind,request_type,details,no_dues_result,no_dues_override_by,
            no_dues_override_at,no_dues_override_reason,status,created_by,updated_by)
          VALUES(?,?,?,?,?,'INSTITUTION_ADMIN','TRANSFER_CERTIFICATE',?,?,?,?,?,'REQUESTED',?,?)
          """,actor.tenantId(),requestId,studentId,institution,actor.userAccountId(),details.trim(),
                clearance.clear()?"CLEAR":"DUES_PENDING",overridden?actor.userAccountId():null,
                overridden?Instant.now():null,overridden?overrideReason.trim():null,actor.userAccountId(),actor.userAccountId());
        return jdbc.queryForMap("SELECT certificate_request_id,request_type,status,no_dues_result,created_at FROM app.certificate_request WHERE tenant_id=? AND certificate_request_id=?",actor.tenantId(),requestId);
    }

    @Override
    @Transactional
    public Map<String,Object> completeYearEndWithdrawal(TenantPrincipal actor,UUID requestId,String reason,String noDuesOverrideReason){
        Map<String,Object> request=jdbc.query("SELECT * FROM app.certificate_request WHERE tenant_id=? AND certificate_request_id=? FOR UPDATE",
                rs->{ if(!rs.next()) return null; Map<String,Object> row=new java.util.HashMap<>(); java.sql.ResultSetMetaData md=rs.getMetaData(); for(int n=1;n<=md.getColumnCount();n++) row.put(md.getColumnLabel(n),rs.getObject(n)); return row; },
                actor.tenantId(),requestId);
        if(request==null) throw new BusinessRuleViolationException("CERTIFICATE_REQUEST_NOT_FOUND","The transfer certificate request was not found.");
        UUID institution=(UUID)request.get("institution_id"),studentId=(UUID)request.get("student_profile_id");
        RbacPrincipal principal=new RbacPrincipal(actor.tenantId(),actor.userAccountId());
        permissions.authorize(principal,"CERTIFICATE_PREPARE",RbacScope.institution(institution),RbacTarget.NONE);
        permissions.authorize(principal,"STUDENT_STATUS_CHANGE",RbacScope.institution(institution),RbacTarget.NONE);
        if(!"TRANSFER_CERTIFICATE".equals(request.get("request_type"))||!"PREPARED".equals(request.get("status"))||request.get("file_id")==null)
            throw new BusinessRuleViolationException("CERTIFICATE_NOT_PREPARED","Prepare the transfer certificate through the existing certificate workflow before withdrawing the student.");
        if(request.get("withdrawal_applied_at")!=null)
            throw new BusinessRuleViolationException("WITHDRAWAL_ALREADY_APPLIED","This year-end withdrawal has already been applied.");
        NoDuesVerificationService.ClearanceResult clearance=noDues.verifyClearance(studentId);
        String savedOverride=(String)request.get("no_dues_override_reason");
        String overrideReason=noDuesOverrideReason!=null&&!noDuesOverrideReason.isBlank()?noDuesOverrideReason.trim():savedOverride;
        boolean hasSavedOverride=request.get("no_dues_override_by")!=null&&savedOverride!=null&&!savedOverride.isBlank();
        if(!clearance.clear()&&!hasSavedOverride&&(overrideReason==null||overrideReason.isBlank())) {
            String blockers=clearance.items().stream().filter(NoDuesVerificationService.DuesItem::blocking)
                    .map(item->item.description()+" ("+item.itemCount()+" item(s), "+item.outstandingAmount()+")")
                    .collect(java.util.stream.Collectors.joining("; "));
            throw new BusinessRuleViolationException("NO_DUES_PENDING","Year-end withdrawal is blocked by: "+(blockers.isBlank()?"an unconfirmed no-dues clearance":blockers)+". Clear the dues or provide a reason for the existing Principal no-dues override, then contact the institution office if the balance is disputed.");
        }
        boolean newOverride=!clearance.clear()&&!hasSavedOverride&&overrideReason!=null&&!overrideReason.isBlank();
        if(newOverride) permissions.authorize(principal,"NO_DUES_OVERRIDE",RbacScope.institution(institution),RbacTarget.NONE);
        jdbc.update("UPDATE app.certificate_request SET no_dues_result=?,no_dues_override_by=CASE WHEN ? THEN ? ELSE no_dues_override_by END,no_dues_override_at=CASE WHEN ? THEN now() ELSE no_dues_override_at END,no_dues_override_reason=CASE WHEN ? THEN ? ELSE no_dues_override_reason END,updated_by=? WHERE tenant_id=? AND certificate_request_id=?",
                clearance.clear()?"CLEAR":"DUES_PENDING",newOverride,newOverride?actor.userAccountId():null,newOverride,newOverride, newOverride?overrideReason:null,
                actor.userAccountId(),actor.tenantId(),requestId);
        if(reason==null||reason.isBlank()||reason.trim().length()>500)
            throw new BusinessRuleViolationException("WITHDRAWAL_REASON_REQUIRED","Enter a year-end withdrawal reason of up to 500 characters.");
        Map<String,Object> enrollment=jdbc.query("SELECT e.enrollment_id,s.end_date FROM app.student_enrollment e JOIN app.academic_session s ON s.tenant_id=e.tenant_id AND s.academic_session_id=e.academic_session_id WHERE e.tenant_id=? AND e.institution_id=? AND e.student_profile_id=? AND e.outcome='IN_PROGRESS' AND e.ended_on IS NULL ORDER BY e.started_on DESC LIMIT 1 FOR UPDATE OF e",
                rs->rs.next()?Map.of("enrollment_id",rs.getObject("enrollment_id",UUID.class),"end_date",rs.getDate("end_date")):null,
                actor.tenantId(),institution,studentId);
        if(enrollment==null) throw new BusinessRuleViolationException("ACTIVE_ENROLLMENT_NOT_FOUND","No current enrollment was found. Review the student record and contact the institution administrator.");
        jdbc.update("UPDATE app.student_enrollment SET outcome='WITHDRAWN',ended_on=?,updated_by=? WHERE tenant_id=? AND enrollment_id=?",
                enrollment.get("end_date"),actor.userAccountId(),actor.tenantId(),enrollment.get("enrollment_id"));
        jdbc.update("UPDATE app.student_profile SET status='WITHDRAWN',status_reason=?,status_changed_at=now(),updated_by=? WHERE tenant_id=? AND student_profile_id=?",
                reason.trim(),actor.userAccountId(),actor.tenantId(),studentId);
        jdbc.update("UPDATE app.certificate_request SET withdrawal_applied_by_user_id=?,withdrawal_applied_at=now(),updated_by=? WHERE tenant_id=? AND certificate_request_id=? AND withdrawal_applied_at IS NULL",
                actor.userAccountId(),actor.userAccountId(),actor.tenantId(),requestId);
        return Map.of("status","WITHDRAWN","message","The student was withdrawn at the end of the academic year. The transfer certificate remains available in the existing certificate workflow.");
    }

    private Map<String,Object> student(UUID tenant,UUID id){
        Map<String,Object> result=jdbc.query("SELECT student_profile_id,institution_id FROM app.student_profile WHERE tenant_id=? AND student_profile_id=?",
                rs->rs.next()?Map.of("student_profile_id",rs.getObject(1,UUID.class),"institution_id",rs.getObject(2,UUID.class)):null,tenant,id);
        if(result==null) throw new BusinessRuleViolationException("STUDENT_NOT_FOUND","The student record was not found in this institution.");
        return result;
    }
}
