package com.edu360.api.payroll;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.edu360.api.approval.ApprovalCountPublisher;
import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.exception.BusinessRuleViolationException;
import com.edu360.api.exception.ResourceNotFoundException;
import com.edu360.api.exception.UnauthorizedException;
import com.edu360.api.rbac.PermissionEvaluatorService;
import com.edu360.api.rbac.RbacPrincipal;
import com.edu360.api.rbac.RbacScope;
import com.edu360.api.rbac.RbacTarget;
import com.edu360.api.tenant.TenantContext;

/** Staff-owned payout account requests and masked institution Admin read models. */
@Service
public class StaffPayoutBankAccountService {
    private final JdbcTemplate jdbc;
    private final PayrollOwnerAccessGuard access;
    private final PermissionEvaluatorService permissions;
    private final StaffPayoutBankAccessAudit audit;
    private final BankAccountFieldEncryption encryption;
    private ApprovalCountPublisher approvalCounts;

    public StaffPayoutBankAccountService(JdbcTemplate jdbc, PayrollOwnerAccessGuard access,
            PermissionEvaluatorService permissions, StaffPayoutBankAccessAudit audit,
            BankAccountFieldEncryption encryption) {
        this.jdbc=jdbc; this.access=access; this.permissions=permissions; this.audit=audit;
        this.encryption=encryption;
    }

    @Autowired(required=false)
    public void setApprovalCountPublisher(ApprovalCountPublisher publisher) { this.approvalCounts=publisher; }

    private com.edu360.api.approval.StandaloneSchoolApprovals standaloneApprovals;

    private com.edu360.api.approval.StandaloneCollegeApprovals collegeApprovals;

    /** Standalone-college approval ladder (decision TPA-16). Optional so existing callers and tests are unchanged. */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setStandaloneCollegeApprovals(com.edu360.api.approval.StandaloneCollegeApprovals approvals) {
        this.collegeApprovals = approvals;
    }

    /** Standalone school ladder, else standalone college ladder, else null (the existing path for every other tenant). */
    private java.util.List<String> ladderStepRoles(UUID tenantId, UUID institutionId,
            com.edu360.api.approval.StandaloneSchoolApprovalChain.Kind kind, String requesterRole) {
        java.util.List<String> roles = standaloneApprovals == null ? null
                : standaloneApprovals.stepRoles(tenantId, institutionId, kind, requesterRole);
        if (roles == null && collegeApprovals != null) {
            roles = collegeApprovals.stepRoles(tenantId, institutionId, kind, requesterRole);
        }
        return roles;
    }

    private void insertLadderSteps(UUID tenantId, UUID approvalRequestId, java.util.List<String> roles, UUID actor,
            java.time.OffsetDateTime now) {
        if (standaloneApprovals != null) {
            standaloneApprovals.insertSteps(tenantId, approvalRequestId, roles, actor, now);
        } else {
            collegeApprovals.insertSteps(tenantId, approvalRequestId, roles, actor, now);
        }
    }

    /** Standalone-school approval chain (decision TPA-16). Optional so existing callers and tests are unchanged. */
    @Autowired(required=false)
    public void setStandaloneSchoolApprovals(com.edu360.api.approval.StandaloneSchoolApprovals approvals) { this.standaloneApprovals=approvals; }

    /** Full number is returned only to the owning staff user; each such disclosure is audited. */
    @Transactional
    public List<OwnBankAccountView> ownAccounts(UUID tenantId,TenantPrincipal principal) {
        RbacPrincipal caller=new RbacPrincipal(tenantId,principal.userAccountId());
        List<StaffInstitution> institutions=jdbc.query("""
                SELECT DISTINCT sp.staff_profile_id,sa.institution_id,i.institution_name
                  FROM app.staff_profile sp
                  JOIN app.staff_assignment sa ON sa.tenant_id=sp.tenant_id
                   AND sa.staff_profile_id=sp.staff_profile_id AND sa.status='ACTIVE'
                  JOIN app.institution i ON i.tenant_id=sa.tenant_id AND i.institution_id=sa.institution_id
                 WHERE sp.tenant_id=? AND sp.user_account_id=? AND sp.employment_status='ACTIVE'
                   AND sa.institution_id IS NOT NULL
                 ORDER BY i.institution_name
                """,(rs,row)->new StaffInstitution(rs.getObject("staff_profile_id",UUID.class),
                    rs.getObject("institution_id",UUID.class),rs.getString("institution_name")),
                tenantId,principal.userAccountId());
        if(institutions.isEmpty()) throw new ResourceNotFoundException(
                "No active staff institution is linked to this account. Contact your institution Admin.");
        java.util.ArrayList<OwnBankAccountView> result=new java.util.ArrayList<>();
        for(StaffInstitution staff:institutions) {
            permissions.authorize(caller,"SELF_SERVICE_VIEW",RbacScope.institution(staff.institutionId()),
                    RbacTarget.of(principal.userAccountId()));
            BankRevision bank=jdbc.query("""
                    SELECT b.account_holder_name,b.bank_name,b.account_number,b.account_number_ciphertext,
                           b.account_number_key_id,b.account_number_last4,b.ifsc_code,b.effective_from
                      FROM app.staff_payout_bank_revision b
                      JOIN app.staff_payout_bank_decision d
                        ON d.tenant_id=b.tenant_id AND d.institution_id=b.institution_id
                       AND d.staff_payout_bank_revision_id=b.staff_payout_bank_revision_id
                       AND d.approval_request_id=b.approval_request_id AND d.decision='APPROVED'
                     WHERE b.tenant_id=? AND b.institution_id=? AND b.staff_profile_id=?
                       AND b.effective_from<=CURRENT_DATE
                     ORDER BY b.effective_from DESC,b.revision_no DESC LIMIT 1
                    """,rs->rs.next()?new BankRevision(rs.getString("account_holder_name"),
                        rs.getString("bank_name"),rs.getString("account_number"),
                        rs.getBytes("account_number_ciphertext"),rs.getString("account_number_key_id"),
                        rs.getString("account_number_last4"),rs.getString("ifsc_code"),
                        rs.getDate("effective_from").toLocalDate()):null,
                    tenantId,staff.institutionId(),staff.staffProfileId());
            String status=jdbc.query("""
                    SELECT CASE WHEN ar.status='PENDING' THEN 'PENDING' ELSE 'NONE' END
                      FROM app.staff_payout_bank_revision b
                      JOIN app.approval_request ar ON ar.tenant_id=b.tenant_id
                       AND ar.approval_request_id=b.approval_request_id
                     WHERE b.tenant_id=? AND b.institution_id=? AND b.staff_profile_id=?
                       AND ar.status='PENDING' ORDER BY b.created_at DESC LIMIT 1
                    """,rs->rs.next()?rs.getString(1):"NONE",tenantId,staff.institutionId(),staff.staffProfileId());
            if(bank!=null) audit.record(tenantId,staff.institutionId(),staff.staffProfileId(),
                    principal.userAccountId(),"STAFF_SELF_VIEW");
            String fullAccountNumber = bank == null ? null
                    : bank.ciphertext() != null ? encryption.decrypt(bank.ciphertext(), bank.keyId())
                    : bank.legacyAccountNumber();
            result.add(new OwnBankAccountView(staff.institutionId(),staff.institutionName(),
                    bank==null?null:bank.accountHolder(),bank==null?null:bank.bankName(),
                    fullAccountNumber,bank==null?null:bank.ifscCode(),
                    bank==null?null:bank.effectiveFrom(),bank==null?"MISSING":"AVAILABLE",
                    "PENDING".equals(status)));
        }
        return List.copyOf(result);
    }

    @Transactional
    public BankChangeSubmitted requestChange(UUID tenantId,TenantPrincipal principal,UUID institutionId,
            BankChangeCommand command) {
        validate(command);
        String activeRole=TenantContext.currentActiveRoleCode();
        if(activeRole==null || activeRole.isBlank()) throw new UnauthorizedException(
                "Choose your active staff role before requesting a bank account change.");
        permissions.authorize(new RbacPrincipal(tenantId,principal.userAccountId()),"SELF_SERVICE_VIEW",
                RbacScope.institution(institutionId),RbacTarget.of(principal.userAccountId()));
        UUID staffProfileId=jdbc.query("""
                SELECT sp.staff_profile_id FROM app.staff_profile sp
                  JOIN app.staff_assignment sa ON sa.tenant_id=sp.tenant_id
                   AND sa.staff_profile_id=sp.staff_profile_id
                 WHERE sp.tenant_id=? AND sp.user_account_id=? AND sp.employment_status='ACTIVE'
                   AND sa.institution_id=? AND sa.status='ACTIVE'
                 ORDER BY sa.effective_from DESC LIMIT 1
                """,rs->rs.next()?rs.getObject(1,UUID.class):null,
                tenantId,principal.userAccountId(),institutionId);
        if(staffProfileId==null) throw new UnauthorizedException(
                "You can request bank details only for your own active staff account.");
        Integer pending=jdbc.queryForObject("""
                SELECT count(*) FROM app.staff_payout_bank_revision b
                  JOIN app.approval_request ar ON ar.tenant_id=b.tenant_id
                   AND ar.approval_request_id=b.approval_request_id
                 WHERE b.tenant_id=? AND b.institution_id=? AND b.staff_profile_id=? AND ar.status='PENDING'
                """,Integer.class,tenantId,institutionId,staffProfileId);
        if(pending!=null && pending>0) throw new BusinessRuleViolationException(
                "BANK_CHANGE_ALREADY_PENDING","A bank account change is already waiting for approval. Contact your institution Admin if it needs attention.");

        String institutionType=jdbc.query("""
                SELECT institution_type FROM app.institution WHERE tenant_id=? AND institution_id=?
                """,rs->rs.next()?rs.getString(1):null,tenantId,institutionId);
        if(institutionType==null) throw new ResourceNotFoundException("The selected institution could not be found.");
        java.util.List<String> standaloneRoles=ladderStepRoles(tenantId,institutionId,
                        com.edu360.api.approval.StandaloneSchoolApprovalChain.Kind.MONEY,activeRole);
        String approverRole;
        if(standaloneRoles!=null) {
            approverRole=standaloneRoles.get(0);
        } else {
        approverRole="SCHOOL".equalsIgnoreCase(institutionType)?"SCHOOL_PRINCIPAL":"PRINCIPAL_COLLEGE";
        if(approverRole.equalsIgnoreCase(activeRole)) approverRole="FINANCE_DIRECTOR";
        if(approverRole.equalsIgnoreCase(activeRole)) approverRole="MANAGEMENT";
        if(approverRole.equalsIgnoreCase(activeRole)) throw new BusinessRuleViolationException(
                "INDEPENDENT_BANK_APPROVER_REQUIRED","A different authorised approver is required. Ask the institution Management post to review this request.");
        }

        Integer revisionNo=jdbc.queryForObject("""
                SELECT COALESCE(max(revision_no),0)+1 FROM app.staff_payout_bank_revision
                 WHERE tenant_id=? AND institution_id=? AND staff_profile_id=?
                """,Integer.class,tenantId,institutionId,staffProfileId);
        UUID revisionId=UUID.randomUUID(),approvalId=UUID.randomUUID();
        java.time.OffsetDateTime now=com.edu360.api.time.SqlTime.nowUtc();
        LocalDate effectiveFrom=command.effectiveFrom()==null?LocalDate.now():command.effectiveFrom();
        BankAccountFieldEncryption.EncryptedValue encrypted = encryption.encrypt(command.accountNumber());
        jdbc.update("""
                INSERT INTO app.staff_payout_bank_revision
                  (tenant_id,staff_payout_bank_revision_id,institution_id,staff_profile_id,revision_no,
                   account_holder_name,bank_name,account_number,account_number_ciphertext,
                   account_number_key_id,account_number_last4,ifsc_code,effective_from,approval_request_id,created_by)
                VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)
                """,tenantId,revisionId,institutionId,staffProfileId,revisionNo,
                command.accountHolderName().trim(),command.bankName().trim(),null,encrypted.ciphertext(),
                encrypted.keyId(),BankAccountFieldEncryption.lastFour(command.accountNumber()),
                command.ifscCode().trim().toUpperCase(java.util.Locale.ROOT),effectiveFrom,approvalId,principal.userAccountId());
        jdbc.update("""
                INSERT INTO app.approval_request
                  (tenant_id,approval_request_id,institution_id,process_code,subject_type,subject_id,
                   requested_by_user_id,requester_active_role,status,current_step_no,created_at,created_by,
                   updated_at,updated_by,row_version)
                VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,1)
                """,tenantId,approvalId,institutionId,"STAFF_BANK_CHANGE","STAFF_BANK_ACCOUNT_CHANGE",
                revisionId,principal.userAccountId(),activeRole,"PENDING",1,now,
                principal.userAccountId(),now,principal.userAccountId());
        if(standaloneRoles!=null) {
            insertLadderSteps(tenantId,approvalId,standaloneRoles,principal.userAccountId(),now);
        } else {
        jdbc.update("""
                INSERT INTO app.approval_step
                  (tenant_id,approval_step_id,approval_request_id,step_no,approver_role_code,decision,
                   created_at,created_by,updated_at,updated_by,row_version)
                VALUES (?,?,?,?,?,?,?,?,?,?,1)
                """,tenantId,UUID.randomUUID(),approvalId,1,approverRole,"PENDING",
                now,principal.userAccountId(),now,principal.userAccountId());
        }
        if(approvalCounts!=null) approvalCounts.publishForRole(tenantId,institutionId,approverRole);
        return new BankChangeSubmitted(revisionId,"PENDING",
                standaloneRoles!=null
                        ?"Your bank account change was sent for approval to "+com.edu360.api.approval.StandaloneSchoolApprovals.chainWords(standaloneRoles)
                                +". It will be used for payroll only after approval and its effective date."
                        :"Your bank account change has been sent for independent approval. It will be used for payroll only after approval and its effective date.");
    }

    /** Admin read model deliberately contains only the last four account digits. */
    @Transactional(readOnly=true)
    public List<AdminBankAccountView> adminAccounts(UUID tenantId,TenantPrincipal principal,UUID institutionId) {
        RbacPrincipal caller=new RbacPrincipal(tenantId,principal.userAccountId());
        List<AdminBankAccountView> rows=jdbc.query("""
                SELECT sp.staff_profile_id,sp.staff_code,sp.full_name,b.account_holder_name,b.bank_name,
                       b.ifsc_code,COALESCE(b.account_number_last4,right(b.account_number,4)) AS account_last4,b.effective_from
                  FROM app.staff_assignment sa
                  JOIN app.staff_profile sp ON sp.tenant_id=sa.tenant_id AND sp.staff_profile_id=sa.staff_profile_id
                  LEFT JOIN LATERAL (
                    SELECT b.* FROM app.staff_payout_bank_revision b
                    JOIN app.staff_payout_bank_decision d
                      ON d.tenant_id=b.tenant_id AND d.institution_id=b.institution_id
                     AND d.staff_payout_bank_revision_id=b.staff_payout_bank_revision_id
                     AND d.approval_request_id=b.approval_request_id AND d.decision='APPROVED'
                    WHERE b.tenant_id=sa.tenant_id AND b.institution_id=sa.institution_id
                      AND b.staff_profile_id=sa.staff_profile_id AND b.effective_from<=CURRENT_DATE
                    ORDER BY b.effective_from DESC,b.revision_no DESC LIMIT 1
                  ) b ON true
                 WHERE sa.tenant_id=? AND sa.institution_id=? AND sa.status='ACTIVE'
                   AND sa.effective_from<=CURRENT_DATE AND (sa.effective_to IS NULL OR sa.effective_to>=CURRENT_DATE)
                   AND sp.employment_status='ACTIVE'
                 ORDER BY sp.staff_code
                """,(rs,row)->{
                    String lastFour=rs.getString("account_last4");
                    String masked=lastFour==null?null:"•••• "+lastFour;
                    return new AdminBankAccountView(rs.getObject("staff_profile_id",UUID.class),
                        rs.getString("staff_code"),rs.getString("full_name"),rs.getString("account_holder_name"),
                        rs.getString("bank_name"),masked,rs.getString("ifsc_code"),
                        rs.getDate("effective_from")==null?null:rs.getDate("effective_from").toLocalDate(),
                        lastFour==null?"MISSING":"AVAILABLE");
                },tenantId,institutionId);
        for(AdminBankAccountView row:rows) access.authorizeSalaryView(caller,institutionId,row.staffProfileId());
        return rows;
    }

    /** Bank export checklist is scoped to the exact locked payroll run, including former staff on its lines. */
    @Transactional(readOnly=true)
    public List<AdminBankAccountView> adminAccountsForRun(UUID tenantId,TenantPrincipal principal,
            UUID institutionId,UUID runId) {
        RbacPrincipal caller=new RbacPrincipal(tenantId,principal.userAccountId());
        List<AdminBankAccountView> rows=jdbc.query("""
                SELECT sp.staff_profile_id,sp.staff_code,sp.full_name,b.account_holder_name,b.bank_name,
                       b.ifsc_code,COALESCE(b.account_number_last4,right(b.account_number,4)) AS account_last4,b.effective_from
                  FROM app.payroll_line l
                  JOIN app.payroll_run r ON r.tenant_id=l.tenant_id AND r.institution_id=l.institution_id
                   AND r.payroll_run_id=l.payroll_run_id
                  JOIN app.staff_profile sp ON sp.tenant_id=l.tenant_id AND sp.staff_profile_id=l.staff_profile_id
                  LEFT JOIN LATERAL (
                    SELECT b.* FROM app.staff_payout_bank_revision b
                    JOIN app.staff_payout_bank_decision d
                      ON d.tenant_id=b.tenant_id AND d.institution_id=b.institution_id
                     AND d.staff_payout_bank_revision_id=b.staff_payout_bank_revision_id
                     AND d.approval_request_id=b.approval_request_id AND d.decision='APPROVED'
                    WHERE b.tenant_id=l.tenant_id AND b.institution_id=l.institution_id
                      AND b.staff_profile_id=l.staff_profile_id
                      AND b.effective_from<=(r.payroll_month + interval '1 month' - interval '1 day')::date
                    ORDER BY b.effective_from DESC,b.revision_no DESC LIMIT 1
                  ) b ON true
                 WHERE l.tenant_id=? AND l.institution_id=? AND l.payroll_run_id=?
                 ORDER BY sp.staff_code
                """,(rs,row)->{
                    String lastFour=rs.getString("account_last4");
                    return new AdminBankAccountView(rs.getObject("staff_profile_id",UUID.class),
                        rs.getString("staff_code"),rs.getString("full_name"),rs.getString("account_holder_name"),
                        rs.getString("bank_name"),lastFour==null?null:"•••• "+lastFour,
                        rs.getString("ifsc_code"),
                        rs.getDate("effective_from")==null?null:rs.getDate("effective_from").toLocalDate(),
                        lastFour==null?"MISSING":"AVAILABLE");
                },tenantId,institutionId,runId);
        for(AdminBankAccountView row:rows) access.authorizeSalaryView(caller,institutionId,row.staffProfileId());
        return rows;
    }

    private static void validate(BankChangeCommand command) {
        if(command==null || command.accountHolderName()==null || command.accountHolderName().trim().length()<2
                || command.accountHolderName().trim().length()>160 || command.bankName()==null
                || command.bankName().trim().length()<2 || command.bankName().trim().length()>120
                || command.accountNumber()==null || !command.accountNumber().matches("[0-9]{6,34}")
                || command.ifscCode()==null || !command.ifscCode().trim().toUpperCase(java.util.Locale.ROOT)
                    .matches("[A-Z]{4}0[A-Z0-9]{6}")) {
            throw new IllegalArgumentException("Enter the account holder, bank name, 6–34 digit account number and valid 11-character IFSC code.");
        }
    }

    public record BankChangeCommand(String accountHolderName,String bankName,String accountNumber,
            String ifscCode,LocalDate effectiveFrom) {}
    public record BankChangeSubmitted(UUID revisionId,String approvalStatus,String message) {}
    public record OwnBankAccountView(UUID institutionId,String institutionName,String accountHolderName,
            String bankName,String accountNumber,String ifscCode,LocalDate effectiveFrom,String status,
            boolean changePending) {}
    public record AdminBankAccountView(UUID staffProfileId,String staffCode,String staffName,
            String accountHolderName,String bankName,String maskedAccountNumber,String ifscCode,
            LocalDate effectiveFrom,String status) {}
    private record StaffInstitution(UUID staffProfileId,UUID institutionId,String institutionName) {}
    private record BankRevision(String accountHolder,String bankName,String legacyAccountNumber,
            byte[] ciphertext,String keyId,String lastFour,String ifscCode,LocalDate effectiveFrom) {}
}
