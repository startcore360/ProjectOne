package com.edu360.api.campusops;

import com.edu360.api.audit.AuditEventType;
import com.edu360.api.audit.AuditLogService;
import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.exception.BusinessRuleViolationException;
import com.edu360.api.rbac.PermissionEvaluatorService;
import com.edu360.api.rbac.RbacPrincipal;
import com.edu360.api.rbac.RbacScope;
import com.edu360.api.rbac.RbacTarget;
import com.edu360.api.rbac.ScopeType;
import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDate;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class CampusOperationsService {
    private final JdbcTemplate jdbc;
    private final PermissionEvaluatorService permissions;
    private final AuditLogService audit;
    private final List<DispatchProvider> dispatchProviders;
    @Autowired(required=false)
    private FeeAccountExtraChargePort feeAccountExtraChargePort;
    @Autowired(required=false)
    private com.edu360.api.student.TeacherSectionAccess teacherAccess;
    @Autowired(required=false)
    private com.edu360.api.selfservice.InAppNotifier inAppNotifier;
    @Autowired
    public CampusOperationsService(@Qualifier("jdbcTemplate") JdbcTemplate jdbc,PermissionEvaluatorService permissions,
            AuditLogService audit,List<DispatchProvider> dispatchProviders) {
        this.jdbc=jdbc; this.permissions=permissions; this.audit=audit;
        this.dispatchProviders=List.copyOf(dispatchProviders);
    }
    public CampusOperationsService(@Qualifier("jdbcTemplate") JdbcTemplate jdbc,PermissionEvaluatorService permissions,
            AuditLogService audit) {
        this(jdbc,permissions,audit,List.of());
    }
    private void allowAny(UUID tenant,UUID user,UUID institution,String... actions) {
        ScopeType active=com.edu360.api.tenant.TenantContext.currentActiveScopeType();
        RbacScope scope=active==ScopeType.TENANT?RbacScope.tenant():RbacScope.institution(institution);
        RbacPrincipal principal=new RbacPrincipal(tenant,user);
        for(String action:actions) if(permissions.can(principal,action,scope,RbacTarget.NONE).allowed()) return;
        permissions.authorize(principal,actions[0],scope,RbacTarget.NONE);
    }
    private void allow(UUID tenant,UUID user,String action,UUID institution) {
        ScopeType active= com.edu360.api.tenant.TenantContext.currentActiveScopeType();
        RbacScope scope=active==ScopeType.TENANT?RbacScope.tenant():RbacScope.institution(institution);
        permissions.authorize(new RbacPrincipal(tenant,user),action,scope,RbacTarget.NONE);
    }
    @Transactional(readOnly=true)
    public List<Map<String,Object>> listNotices(UUID tenant,TenantPrincipal p,UUID institution) {
        allowAny(tenant,p.userAccountId(),institution,"SELF_SERVICE_VIEW","NOTICE_PUBLISH_INSTITUTION","NOTICE_PUBLISH_CLASS_DEPT","NOTICE_PUBLISH_UNIVERSITY","NOTICE_EMERGENCY","NOTICE_SUBMIT");
        boolean guardian=p.userType()!=null && "GUARDIAN".equals(p.userType().name());
        // FN-48: the audience rule lives in NoticeAudienceFilter so the self-service notice list uses the same one.
        NoticeAudienceFilter.Clause audience=NoticeAudienceFilter.forViewer(p.userType(),p.userAccountId());
        String audienceSql=audience.sql();
        String sql="""
            SELECT n.id AS notice_id,n.title,n.body,n.is_urgent,n.requires_acknowledgment,n.published_at,
                   n.expires_at,n.status,n.audience_kind,n.approval_required,n.created_by,n.rejected_reason,n.rejected_at,
                   """+NoticeAudienceFilter.AUDIENCE_LABEL+""" 
                   AS audience_label,
                   (SELECT count(*) FROM app.notice_acknowledgment a
                     WHERE a.tenant_id=n.tenant_id AND a.institution_id=n.institution_id
                       AND a.notice_id=n.id) AS read_receipt_count,
                   EXISTS(SELECT 1 FROM app.notice_acknowledgment a WHERE a.tenant_id=n.tenant_id
                     AND a.notice_id=n.id AND a.user_id=?) AS acknowledged
              FROM app.notice_bulletin n
             WHERE n.tenant_id=? AND n.institution_id=?
               AND (n.status='PUBLISHED'
                    OR (n.created_by=? AND n.status IN ('DRAFT','PENDING_APPROVAL','REJECTED'))
                    OR (?::boolean AND n.status='PENDING_APPROVAL'))
               AND (n.expires_at IS NULL OR n.expires_at>now())
               AND (?::boolean OR n.created_by=? OR (
                    (n.target_roles_json='[]'::jsonb OR jsonb_exists(n.target_roles_json, ?))
            """+audienceSql+"""
               ))
             ORDER BY n.is_urgent DESC,n.published_at DESC NULLS LAST,n.created_at DESC
            """;
        String role=Objects.toString(com.edu360.api.tenant.TenantContext.currentActiveRoleCode(),"");
        // Whoever runs notices for the whole institution sees every published notice and every one waiting for approval,
        // so they can check what went out and approve what a colleague prepared. The person who wrote a notice always sees it.
        ScopeType activeScope=com.edu360.api.tenant.TenantContext.currentActiveScopeType();
        RbacScope scope=activeScope==ScopeType.TENANT?RbacScope.tenant():RbacScope.institution(institution);
        String publishAction=noticePublishAction();
        var decision=permissions.can(new RbacPrincipal(tenant,p.userAccountId()),publishAction,scope,RbacTarget.NONE);
        boolean manage=!guardian && decision!=null && decision.allowed() && !"NOTICE_PUBLISH_CLASS_DEPT".equals(publishAction);
        List<Object> args=new ArrayList<>(List.of(p.userAccountId(),tenant,institution,p.userAccountId(),manage,manage,p.userAccountId(),role));
        args.addAll(audience.params());
        List<Map<String,Object>> rows=jdbc.queryForList(sql,args.toArray());
        // UX-37: tell the screen whether this caller may approve each waiting notice, so it never offers a button the server refuses.
        for(Map<String,Object> row:rows) {
            if("PENDING_APPROVAL".equals(row.get("status")))
                row.put("can_approve",principalRuleAllows(tenant,institution,(UUID)row.get("created_by")));
        }
        return rows;
    }

    @Transactional(readOnly=true)
    public List<Map<String,Object>> noticeAudienceOptions(UUID tenant,TenantPrincipal p,UUID institution,String kind) {
        allowAny(tenant,p.userAccountId(),institution,"NOTICE_PUBLISH_INSTITUTION","NOTICE_PUBLISH_CLASS_DEPT","NOTICE_PUBLISH_UNIVERSITY","NOTICE_SUBMIT");
        if("INSTITUTION".equals(kind)) {
            // R-5: the institution audience is the institution itself; no scope list to choose from.
            return jdbc.queryForList("SELECT institution_id AS value,institution_name AS label FROM app.institution WHERE tenant_id=? AND institution_id=?",tenant,institution);
        }
        if("STAFF".equals(kind)||"PARENTS".equals(kind)) return List.of();
        return groupAudienceOptions(tenant,p,institution,kind);
    }

    /**
     * The classes, sections and other groups a person may choose as an audience. Archived ones are left out, a section
     * is shown with its class ("Grade 2 - B"), and a teacher sees only their own (CT-11, TPA-29).
     */
    private List<Map<String,Object>> groupAudienceOptions(UUID tenant,TenantPrincipal p,UUID institution,String kind) {
        String sql=switch(kind==null?"":kind) {
            case "CLASS" -> "SELECT class_id AS value,class_name AS label FROM app.school_class WHERE tenant_id=? AND institution_id=? AND status='ACTIVE' ORDER BY class_name";
            case "SECTION" -> """
                SELECT s.section_id AS value,concat_ws(' - ',c.class_name,s.section_name) AS label FROM app.section s
                  LEFT JOIN app.school_class c ON c.tenant_id=s.tenant_id AND c.class_id=s.class_id
                 WHERE s.tenant_id=? AND s.institution_id=? AND s.status='ACTIVE' AND (c.class_id IS NULL OR c.status='ACTIVE')
                 ORDER BY label""";
            case "DEPARTMENT" -> "SELECT department_id AS value,department_name AS label FROM app.department WHERE tenant_id=? AND institution_id=? AND status='ACTIVE' ORDER BY department_name";
            case "PROGRAM" -> "SELECT program_id AS value,program_name AS label FROM app.program WHERE tenant_id=? AND institution_id=? AND status='ACTIVE' ORDER BY program_name";
            case "SEMESTER" -> "SELECT semester_id AS value,label FROM app.semester WHERE tenant_id=? AND institution_id=? ORDER BY label";
            default -> null;
        };
        if(sql==null) return List.of();
        List<Map<String,Object>> options=jdbc.queryForList(sql,tenant,institution);
        if(teacherAccess==null || !teacherAccess.isRestricted()) return options;
        Set<UUID> own=ownGroups(tenant,p.userAccountId(),kind);
        return options.stream().filter(option->own.contains(option.get("value"))).toList();
    }

    /**
     * TPA-29: the groups a teacher may write to. Sections: the ones they teach or are class teacher of. A whole class,
     * semester or programme: only when every section with students in it is their own, so a message never reaches
     * another teacher's section. Department: their own (NOTICE_PUBLISH_CLASS_DEPT allows it).
     */
    private Set<UUID> ownGroups(UUID tenant,UUID user,String kind) {
        if("DEPARTMENT".equals(kind)) return new HashSet<>(jdbc.query("""
            SELECT DISTINCT sa.department_id FROM app.staff_assignment sa
              JOIN app.staff_profile sp ON sp.tenant_id=sa.tenant_id AND sp.staff_profile_id=sa.staff_profile_id
             WHERE sa.tenant_id=? AND sp.user_account_id=? AND sa.status='ACTIVE' AND sa.department_id IS NOT NULL
            """,(rs,n)->rs.getObject(1,UUID.class),tenant,user));
        Set<UUID> sections=teacherAccess.listableSections(tenant,user);
        if("SECTION".equals(kind) || sections.isEmpty()) return sections;
        String sql=switch(kind) {
            case "CLASS" -> """
                SELECT s.class_id FROM app.section s
                 WHERE s.tenant_id=? AND s.class_id IS NOT NULL
                   AND EXISTS(SELECT 1 FROM app.student_enrollment e WHERE e.tenant_id=s.tenant_id AND e.section_id=s.section_id AND e.outcome='IN_PROGRESS')
                 GROUP BY s.class_id HAVING bool_and(s.section_id = ANY (?))""";
            case "SEMESTER" -> """
                SELECT s.semester_id FROM app.section s
                 WHERE s.tenant_id=? AND s.semester_id IS NOT NULL
                   AND EXISTS(SELECT 1 FROM app.student_enrollment e WHERE e.tenant_id=s.tenant_id AND e.section_id=s.section_id AND e.outcome='IN_PROGRESS')
                 GROUP BY s.semester_id HAVING bool_and(s.section_id = ANY (?))""";
            case "PROGRAM" -> """
                SELECT py.program_id FROM app.section s
                  JOIN app.semester sem ON sem.tenant_id=s.tenant_id AND sem.semester_id=s.semester_id
                  JOIN app.program_year py ON py.tenant_id=sem.tenant_id AND py.program_year_id=sem.program_year_id
                 WHERE s.tenant_id=?
                   AND EXISTS(SELECT 1 FROM app.student_enrollment e WHERE e.tenant_id=s.tenant_id AND e.section_id=s.section_id AND e.outcome='IN_PROGRESS')
                 GROUP BY py.program_id HAVING bool_and(s.section_id = ANY (?))""";
            default -> null;
        };
        if(sql==null) return Set.of();
        return new HashSet<>(jdbc.query(sql,(rs,n)->rs.getObject(1,UUID.class),tenant,sections.toArray(new UUID[0])));
    }

    /** Refuses a teacher who writes to a class, section, department, programme or semester that is not their own (TPA-29). */
    private void requireOwnGroup(UUID tenant,TenantPrincipal p,String kind,UUID audienceId) {
        if(teacherAccess==null || !teacherAccess.isRestricted() || audienceId==null
                || !Set.of("CLASS","SECTION","DEPARTMENT","PROGRAM","SEMESTER").contains(Objects.toString(kind,""))) return;
        if(!ownGroups(tenant,p.userAccountId(),kind).contains(audienceId))
            throw new BusinessRuleViolationException("AUDIENCE_NOT_OWN_CLASS","You can write only to the classes you teach or are class teacher of. Choose one of them from the list.");
    }

    /** Refuses a teacher who writes to a student, or a student's parent, outside their own classes (TPA-29). Staff are not limited. Every guardian link counts, whatever its status: a parent who is still waiting to be activated is a parent, not staff. */
    private void requireOwnStudentOrStaff(UUID tenant,TenantPrincipal p,UUID studentProfile,UUID recipientUser) {
        if(teacherAccess==null || !teacherAccess.isRestricted()) return;
        List<UUID> students=studentProfile!=null?List.of(studentProfile):jdbc.query("""
            SELECT student_profile_id FROM app.student_profile WHERE tenant_id=? AND user_account_id=?
            UNION SELECT gl.student_profile_id FROM app.student_guardian_link gl
              JOIN app.guardian_profile gp ON gp.tenant_id=gl.tenant_id AND gp.guardian_profile_id=gl.guardian_profile_id
             WHERE gl.tenant_id=? AND gp.user_account_id=?
            """,(rs,n)->rs.getObject(1,UUID.class),tenant,recipientUser,tenant,recipientUser);
        if(!students.isEmpty() && students.stream().allMatch(id->
                teacherAccess.studentLevel(tenant,p.userAccountId(),id)==com.edu360.api.student.TeacherSectionAccess.Level.NONE))
            throw new BusinessRuleViolationException("RECIPIENT_NOT_OWN_CLASS","You can write only to students and parents of the classes you teach or are class teacher of.");
    }

    /** C8 seam: post an assessed C16 charge to the canonical student fee account; never write ledger_entry here. */
    public interface FeeAccountExtraChargePort {
        void postExtraCharge(UUID tenantId,UUID institutionId,UUID studentProfileId,BigDecimal amount,
                String feeStructureReference,String sourceType,UUID sourceId,UUID actorUserId);
        /** Puts a student's fine on the fee account, or answers why it stays with the library. Missing fee setup never throws. */
        com.edu360.api.finance.FeeAssignmentService.LibraryFinePosting postLibraryFine(UUID tenantId,UUID institutionId,
                UUID studentProfileId,BigDecimal amount,UUID fineId,UUID actorUserId);
        boolean postReversalCredit(UUID tenantId,String sourceType,UUID sourceId,UUID referenceId,UUID actorUserId);
        /** The fee installment of each source record that has one. Records without a fee charge are left out. */
        Map<UUID,LinkedInstallment> linkedInstallments(UUID tenantId,String sourceType,java.util.Collection<UUID> sourceIds);
    }
    /** A fee installment raised for a library or transport charge: UNPAID, PAID or CANCELLED. */
    public record LinkedInstallment(UUID installmentId,String status) {}

    /**
     * True when the caller may publish a notice straight away. False when they may only write one for approval:
     * NOTICE_SUBMIT ("Write a notice for Principal approval"), for example the School Admin of a standalone school
     * (decision TPA-16). Such a notice always waits for another person who can publish here; self-approval stays blocked.
     * Throws AccessDenied when the caller has neither.
     */
    /**
     * Rule A (QA-064): a teacher or department role holds only the "class or department" publish action, so it may publish
     * straight away only to a class, section, department, program or semester audience. A notice to the whole institution,
     * staff or parents must wait for Principal approval.
     */
    private boolean mayPublishNoticeDirectly(UUID tenant,UUID user,UUID institution,String audienceKind) {
        boolean direct=mayPublishNoticeDirectly(tenant,user,institution);
        if(!direct) return false;
        if(!"NOTICE_PUBLISH_CLASS_DEPT".equals(noticePublishAction())) return direct;
        return Set.of("CLASS","SECTION","DEPARTMENT","PROGRAM","SEMESTER").contains(audienceKind==null?"INSTITUTION":audienceKind);
    }

    private boolean mayPublishNoticeDirectly(UUID tenant,UUID user,UUID institution) {
        ScopeType active=com.edu360.api.tenant.TenantContext.currentActiveScopeType();
        RbacScope scope=active==ScopeType.TENANT?RbacScope.tenant():RbacScope.institution(institution);
        RbacPrincipal principal=new RbacPrincipal(tenant,user);
        String publishAction=noticePublishAction();
        var publish=permissions.can(principal,publishAction,scope,RbacTarget.NONE);
        if(publish!=null && publish.allowed()) return true;
        var submit=permissions.can(principal,"NOTICE_SUBMIT",scope,RbacTarget.NONE);
        if(submit!=null && submit.allowed()) return false;
        permissions.authorize(principal,publishAction,scope,RbacTarget.NONE);
        return true;
    }

    private String noticePublishAction() {
        String role=Objects.toString(com.edu360.api.tenant.TenantContext.currentActiveRoleCode(),"");
        return role.equals("UNIVERSITY_ADMIN")?"NOTICE_PUBLISH_UNIVERSITY":
            Set.of("PROFESSOR","ASSOCIATE_PROFESSOR","ASSISTANT_PROFESSOR","HEAD_OF_DEPARTMENT","CLASS_TEACHER","SUBJECT_TEACHER","DEPARTMENT_COORDINATOR").contains(role)
                ?"NOTICE_PUBLISH_CLASS_DEPT":"NOTICE_PUBLISH_INSTITUTION";
    }

    private void validateNoticeAudience(UUID tenant,UUID institution,String kind,UUID audienceId) {
        if(kind==null || !Set.of("INSTITUTION","CLASS","SECTION","DEPARTMENT","PROGRAM","SEMESTER","STAFF","PARENTS").contains(kind))
            throw new BusinessRuleViolationException("NOTICE_AUDIENCE_INVALID","Choose a supported institution, class, section, department, program, staff or parent audience.");
        if(Set.of("INSTITUTION","STAFF","PARENTS").contains(kind)) {
            if(audienceId!=null && !"INSTITUTION".equals(kind))
                throw new BusinessRuleViolationException("NOTICE_AUDIENCE_INVALID","This audience does not require an additional scope.");
            if("INSTITUTION".equals(kind) && audienceId!=null && !institution.equals(audienceId))
                throw new BusinessRuleViolationException("NOTICE_AUDIENCE_INVALID","The institution audience must match the selected institution.");
            return;
        }
        if(audienceId==null) throw new BusinessRuleViolationException("NOTICE_AUDIENCE_REQUIRED","Choose the class, section, department or program for this notice.");
        String table=switch(kind) {
            case "CLASS" -> "school_class";
            case "SECTION" -> "section";
            case "DEPARTMENT" -> "department";
            case "PROGRAM" -> "program";
            case "SEMESTER" -> "semester";
            default -> throw new BusinessRuleViolationException("NOTICE_AUDIENCE_INVALID","Unsupported notice audience.");
        };
        String idColumn=switch(kind) {
            case "CLASS" -> "class_id";
            case "SECTION" -> "section_id";
            case "DEPARTMENT" -> "department_id";
            case "PROGRAM" -> "program_id";
            case "SEMESTER" -> "semester_id";
            default -> throw new IllegalStateException("Unsupported notice audience.");
        };
        Integer exists=jdbc.queryForObject("SELECT count(*) FROM app."+table+" WHERE tenant_id=? AND institution_id=? AND "+idColumn+"=?",
            Integer.class,tenant,institution,audienceId);
        if(exists==null||exists==0) throw new BusinessRuleViolationException("NOTICE_AUDIENCE_OUT_OF_SCOPE","The selected audience does not belong to this institution.");
    }

    @Transactional
    public Map<String,Object> saveNoticeDraft(UUID tenant,TenantPrincipal p,NoticeBulletinController.NoticeRequest r) {
        if(r.institutionId()==null || r.title()==null || r.title().isBlank() || r.title().length()>160
                || r.body()==null || r.body().isBlank() || r.body().length()>4000)
            throw new BusinessRuleViolationException("VALIDATION_FAILED","Institution, title and message up to 4,000 characters are required.");
        String kind=r.audienceKind()==null?"INSTITUTION":r.audienceKind();
        UUID audienceId=r.audienceId();
        // FN-48 (23 Dec): the chosen audience is kept. Roles are only an extra filter on top of it. Before, a role
        // target replaced every audience with INSTITUTION, so a "Staff only" notice reached students and parents.
        validateNoticeAudience(tenant,r.institutionId(),kind,audienceId);
        requireOwnGroup(tenant,p,kind,audienceId);
        boolean direct=mayPublishNoticeDirectly(tenant,p.userAccountId(),r.institutionId(),kind);
        boolean approvalRequired=r.approvalRequired() || !direct;
        if(r.urgent()) allow(tenant,p.userAccountId(),"NOTICE_EMERGENCY",r.institutionId());
        if(r.expiresAt()!=null && !r.expiresAt().isAfter(java.time.LocalDateTime.now()))
            throw new BusinessRuleViolationException("NOTICE_EXPIRY_INVALID","Expiry must be in the future.");
        UUID id=UUID.randomUUID();
        String targetRolesJson;
        try { targetRolesJson=new com.fasterxml.jackson.databind.ObjectMapper().writeValueAsString(r.targetRoles()==null?List.of():r.targetRoles()); }
        catch(Exception ex) { throw new IllegalArgumentException("Notice audience roles could not be read.",ex); }
        jdbc.update("""
          INSERT INTO app.notice_bulletin(id,tenant_id,institution_id,title,body,target_roles_json,is_urgent,
            requires_acknowledgment,status,created_by,audience_kind,audience_id,approval_required,expires_at)
          VALUES (?,?,?,?,?,?::jsonb,?,?,'DRAFT',?,?,?, ?,?)
          """,id,tenant,r.institutionId(),r.title().trim(),r.body().trim(),targetRolesJson,
          r.urgent(),r.requiresAcknowledgment(),p.userAccountId(),kind,audienceId,approvalRequired,
          r.expiresAt()==null?null:r.expiresAt());
        if(r.targetRoles()!=null) for(String targetRole:r.targetRoles())
            jdbc.update("INSERT INTO app.notice_target(id,tenant_id,institution_id,notice_id,target_kind,role_code) VALUES (?,?,?,?,'ROLE',?)",
                UUID.randomUUID(),tenant,r.institutionId(),id,targetRole);
        audit.record(AuditEventType.CREATE,null,p.userAccountId().toString(),tenant.toString(),"Notice draft saved for "+kind+" audience.");
        return Map.of("noticeId",id,"status","DRAFT");
    }

    @Transactional
    public Map<String,Object> publishNoticeDraft(UUID tenant,TenantPrincipal p,UUID institution,UUID notice) {
        Map<String,Object> row=jdbc.query("""
          SELECT created_by,approval_required,status,is_urgent,audience_kind,audience_id FROM app.notice_bulletin
           WHERE tenant_id=? AND institution_id=? AND id=? FOR UPDATE
          """,rs->rs.next()?Map.of("createdBy",rs.getObject(1,UUID.class),"approvalRequired",rs.getBoolean(2),
             "status",rs.getString(3),"urgent",rs.getBoolean(4),"kind",Objects.toString(rs.getString(5),"INSTITUTION"),"audienceId",Optional.ofNullable(rs.getObject(6,UUID.class))):null,tenant,institution,notice);
        if(row==null) throw new com.edu360.api.exception.ResourceNotFoundException("Notice not found.");
        boolean direct=mayPublishNoticeDirectly(tenant,p.userAccountId(),institution,(String)row.get("kind"));
        if(!p.userAccountId().equals(row.get("createdBy"))) throw new BusinessRuleViolationException("NOTICE_DRAFT_OWNER_REQUIRED","Only the person who prepared this draft can submit it for publication.");
        if(!"DRAFT".equals(row.get("status"))) throw new BusinessRuleViolationException("NOTICE_NOT_DRAFT","Only a saved draft can be submitted.");
        if(row.get("audienceId") instanceof Optional<?> audience && audience.isPresent())
            requireOwnGroup(tenant,p,(String)row.get("kind"),(UUID)audience.get());
        if(Boolean.TRUE.equals(row.get("urgent"))) allow(tenant,p.userAccountId(),"NOTICE_EMERGENCY",institution);
        String status=Boolean.TRUE.equals(row.get("approvalRequired")) || !direct?"PENDING_APPROVAL":"PUBLISHED";
        jdbc.update("UPDATE app.notice_bulletin SET status=?,published_at=CASE WHEN ?='PUBLISHED' THEN now() ELSE NULL END WHERE tenant_id=? AND institution_id=? AND id=?",
            status,status,tenant,institution,notice);
        audit.record(AuditEventType.EDIT,null,p.userAccountId().toString(),tenant.toString(),"Notice submitted for publication; status "+status+".");
        return Map.of("noticeId",notice,"status",status);
    }

    /**
     * QA-071 (owner decision, option 1): the Principal approves notices. Management (or the Governing Body Approver) may
     * approve only a notice the Principal prepared, or when the institution has no active Principal at all.
     */
    private void requirePrincipalForNoticeApproval(UUID tenant,UUID institution,UUID createdBy) {
        if(!principalRuleAllows(tenant,institution,createdBy))
            throw new BusinessRuleViolationException("NOTICE_PRINCIPAL_APPROVAL_REQUIRED","The Principal approves notices. Management can approve only a notice the Principal wrote.");
    }

    /** True unless the caller is Management or a Governing Body Approver and an active Principal exists who did not write the notice. */
    private boolean principalRuleAllows(UUID tenant,UUID institution,UUID createdBy) {
        String role=Objects.toString(com.edu360.api.tenant.TenantContext.currentActiveRoleCode(),"");
        if(!Set.of("MANAGEMENT","GOVERNING_BODY_APPROVER").contains(role)) return true;
        String principalSql="""
            SELECT count(*) FROM app.user_role_assignment ura
              JOIN app.role_definition rd ON rd.tenant_id=ura.tenant_id AND rd.role_definition_id=ura.role_definition_id
             WHERE ura.tenant_id=? AND ura.status='ACTIVE' AND rd.role_code IN ('SCHOOL_PRINCIPAL','PRINCIPAL_COLLEGE')
               AND ura.effective_from<=now() AND (ura.effective_to IS NULL OR ura.effective_to>now())
               AND (ura.scope_type='TENANT' OR ura.institution_id=?)""";
        Integer holders=jdbc.queryForObject(principalSql,Integer.class,tenant,institution);
        if(holders==null || holders==0) return true;
        Integer byPrincipal=jdbc.queryForObject(principalSql+" AND ura.user_account_id=?",Integer.class,tenant,institution,createdBy);
        return byPrincipal!=null && byPrincipal>0;
    }

    @Transactional
    public Map<String,Object> approveNotice(UUID tenant,TenantPrincipal p,UUID institution,UUID notice,String reason) {
        allow(tenant,p.userAccountId(),noticePublishAction(),institution);
        if(reason==null||reason.isBlank()||reason.length()>1000)
            throw new BusinessRuleViolationException("NOTICE_APPROVAL_REASON_REQUIRED","A reason is required to approve publication.");
        Map<String,Object> row=jdbc.query("""
          SELECT created_by,status FROM app.notice_bulletin
           WHERE tenant_id=? AND institution_id=? AND id=? FOR UPDATE
          """,rs->rs.next()?Map.of("createdBy",rs.getObject(1,UUID.class),"status",rs.getString(2)):null,tenant,institution,notice);
        if(row==null) throw new com.edu360.api.exception.ResourceNotFoundException("Notice not found.");
        if(p.userAccountId().equals(row.get("createdBy"))) throw new BusinessRuleViolationException("NOTICE_SELF_APPROVAL_FORBIDDEN","The person who prepared a notice cannot approve its publication.");
        requirePrincipalForNoticeApproval(tenant,institution,(UUID)row.get("createdBy"));
        if(!"PENDING_APPROVAL".equals(row.get("status"))) throw new BusinessRuleViolationException("NOTICE_NOT_PENDING_APPROVAL","This notice is not awaiting approval.");
        jdbc.update("UPDATE app.notice_bulletin SET status='PUBLISHED',published_at=now(),approved_by_user_id=?,approved_at=now(),approved_reason=? WHERE tenant_id=? AND institution_id=? AND id=?",
            p.userAccountId(),reason.trim(),tenant,institution,notice);
        audit.record(new com.edu360.api.audit.AuditEntry(AuditEventType.APPROVAL,"NOTICE_PUBLISH_INSTITUTION","NOTICE_BULLETIN",notice,institution,
            Map.<String,Object>of("status","PENDING_APPROVAL"),Map.<String,Object>of("status","PUBLISHED","reason",reason.trim()),1,"P","SUCCESS"));
        return Map.of("noticeId",notice,"status","PUBLISHED");
    }

    /**
     * QA TC-23 (owner decision 22 Dec 2026): the approver may reject a waiting notice with a reason. The rejection is
     * final (status REJECTED); the author writes a new notice. Same permission and separation-of-duties rules as approval.
     */
    @Transactional
    public Map<String,Object> rejectNotice(UUID tenant,TenantPrincipal p,UUID institution,UUID notice,String reason) {
        allow(tenant,p.userAccountId(),noticePublishAction(),institution);
        if(reason==null||reason.isBlank()||reason.trim().length()>1000)
            throw new BusinessRuleViolationException("NOTICE_REJECTION_REASON_REQUIRED","Add a reason so the author knows why the notice was rejected.");
        Map<String,Object> row=jdbc.query("""
          SELECT created_by,status,title FROM app.notice_bulletin
           WHERE tenant_id=? AND institution_id=? AND id=? FOR UPDATE
          """,rs->rs.next()?Map.of("createdBy",rs.getObject(1,UUID.class),"status",rs.getString(2),"title",Objects.toString(rs.getString(3),"")):null,tenant,institution,notice);
        if(row==null) throw new com.edu360.api.exception.ResourceNotFoundException("Notice not found.");
        if(p.userAccountId().equals(row.get("createdBy"))) throw new BusinessRuleViolationException("NOTICE_SELF_REJECTION_FORBIDDEN","The person who prepared a notice cannot reject it. Withdraw it instead.");
        requirePrincipalForNoticeApproval(tenant,institution,(UUID)row.get("createdBy"));
        if(!"PENDING_APPROVAL".equals(row.get("status"))) throw new BusinessRuleViolationException("NOTICE_NOT_PENDING_APPROVAL","This notice is not awaiting approval.");
        jdbc.update("UPDATE app.notice_bulletin SET status='REJECTED',rejected_by_user_id=?,rejected_at=now(),rejected_reason=? WHERE tenant_id=? AND institution_id=? AND id=?",
            p.userAccountId(),reason.trim(),tenant,institution,notice);
        audit.record(new com.edu360.api.audit.AuditEntry(AuditEventType.APPROVAL,noticePublishAction(),"NOTICE_BULLETIN",notice,institution,
            Map.<String,Object>of("status","PENDING_APPROVAL"),Map.<String,Object>of("status","REJECTED","reason",reason.trim()),1,"P","SUCCESS"));
        if(inAppNotifier!=null) {
            inAppNotifier.notify(tenant,(UUID)row.get("createdBy"),institution,"APPROVAL_REJECTED",
                "Your notice was rejected: "+row.get("title"),
                "Reason: "+reason.trim()+". The notice will not be published. Write a new notice if it is still needed.",
                "NOTICE_BULLETIN",notice,p.userAccountId(),"NORMAL","notice-rejected-"+notice);
        }
        return Map.of("noticeId",notice,"status","REJECTED");
    }

    /** QA TC-23: the author may withdraw a notice that is still waiting for approval; it returns to their drafts. */
    @Transactional
    public Map<String,Object> withdrawNotice(UUID tenant,TenantPrincipal p,UUID institution,UUID notice) {
        Map<String,Object> row=jdbc.query("""
          SELECT created_by,status FROM app.notice_bulletin
           WHERE tenant_id=? AND institution_id=? AND id=? FOR UPDATE
          """,rs->rs.next()?Map.of("createdBy",rs.getObject(1,UUID.class),"status",rs.getString(2)):null,tenant,institution,notice);
        if(row==null) throw new com.edu360.api.exception.ResourceNotFoundException("Notice not found.");
        if(!p.userAccountId().equals(row.get("createdBy"))) throw new BusinessRuleViolationException("NOTICE_WITHDRAW_OWNER_REQUIRED","Only the person who prepared this notice can withdraw it.");
        if(!"PENDING_APPROVAL".equals(row.get("status"))) throw new BusinessRuleViolationException("NOTICE_NOT_PENDING_APPROVAL","Only a notice that is waiting for approval can be withdrawn.");
        jdbc.update("UPDATE app.notice_bulletin SET status='DRAFT',published_at=NULL WHERE tenant_id=? AND institution_id=? AND id=?",
            tenant,institution,notice);
        audit.record(new com.edu360.api.audit.AuditEntry(AuditEventType.EDIT,"NOTICE_SUBMIT","NOTICE_BULLETIN",notice,institution,
            Map.<String,Object>of("status","PENDING_APPROVAL"),Map.<String,Object>of("status","DRAFT"),1,"P","SUCCESS"));
        return Map.of("noticeId",notice,"status","DRAFT");
    }

    /**
     * FN-45: the author corrects a DRAFT notice (title, message, read acknowledgement). Audience, urgency
     * and expiry are fixed once saved: to change them, discard the draft and write a new one.
     */
    @Transactional
    public Map<String,Object> updateNoticeDraft(UUID tenant,TenantPrincipal p,UUID notice,NoticeBulletinController.NoticeDraftUpdate r) {
        if(r.institutionId()==null || r.title()==null || r.title().isBlank() || r.title().length()>160
                || r.body()==null || r.body().isBlank() || r.body().length()>4000)
            throw new BusinessRuleViolationException("VALIDATION_FAILED","Give the notice a title (up to 160 characters) and a message (up to 4,000 characters).");
        requireOwnDraft(tenant,p,r.institutionId(),notice,"edit");
        jdbc.update("""
          UPDATE app.notice_bulletin SET title=?,body=?,requires_acknowledgment=?
           WHERE tenant_id=? AND institution_id=? AND id=? AND status='DRAFT'
          """,r.title().trim(),r.body().trim(),r.requiresAcknowledgment(),tenant,r.institutionId(),notice);
        audit.record(new com.edu360.api.audit.AuditEntry(AuditEventType.EDIT,"NOTICE_SUBMIT","NOTICE_BULLETIN",notice,r.institutionId(),
            null,Map.<String,Object>of("status","DRAFT","change","draft edited"),1,"P","SUCCESS"));
        return Map.of("noticeId",notice,"status","DRAFT");
    }

    /** FN-45: the author discards a DRAFT notice. It is archived (kept for the audit trail), never deleted. */
    @Transactional
    public Map<String,Object> discardNoticeDraft(UUID tenant,TenantPrincipal p,UUID institution,UUID notice) {
        requireOwnDraft(tenant,p,institution,notice,"discard");
        jdbc.update("UPDATE app.notice_bulletin SET status='ARCHIVED' WHERE tenant_id=? AND institution_id=? AND id=? AND status='DRAFT'",
            tenant,institution,notice);
        audit.record(new com.edu360.api.audit.AuditEntry(AuditEventType.EDIT,"NOTICE_SUBMIT","NOTICE_BULLETIN",notice,institution,
            Map.<String,Object>of("status","DRAFT"),Map.<String,Object>of("status","ARCHIVED"),1,"P","SUCCESS"));
        return Map.of("noticeId",notice,"status","ARCHIVED");
    }

    private void requireOwnDraft(UUID tenant,TenantPrincipal p,UUID institution,UUID notice,String verb) {
        Map<String,Object> row=jdbc.query("""
          SELECT created_by,status FROM app.notice_bulletin
           WHERE tenant_id=? AND institution_id=? AND id=? FOR UPDATE
          """,rs->rs.next()?Map.of("createdBy",rs.getObject(1,UUID.class),"status",rs.getString(2)):null,tenant,institution,notice);
        if(row==null) throw new com.edu360.api.exception.ResourceNotFoundException("Notice not found.");
        if(!p.userAccountId().equals(row.get("createdBy")))
            throw new BusinessRuleViolationException("NOTICE_DRAFT_OWNER_REQUIRED","Only the person who prepared this draft can "+verb+" it.");
        if(!"DRAFT".equals(row.get("status")))
            throw new BusinessRuleViolationException("NOTICE_NOT_DRAFT","Only a draft can be changed. Withdraw a waiting notice first; a published or rejected notice cannot be changed.");
    }

    @Transactional
    public Map<String,Object> publishNotice(UUID tenant,TenantPrincipal p,NoticeBulletinController.NoticeRequest r) {
        Map<String,Object> draft=saveNoticeDraft(tenant,p,r);
        return publishNoticeDraft(tenant,p,r.institutionId(),(UUID)draft.get("noticeId"));
    }

    @Transactional
    public void acknowledgeNotice(UUID tenant,TenantPrincipal p,UUID institution,UUID notice) {
        allowAny(tenant,p.userAccountId(),institution,"SELF_SERVICE_VIEW","NOTICE_PUBLISH_INSTITUTION","NOTICE_PUBLISH_CLASS_DEPT","NOTICE_PUBLISH_UNIVERSITY","NOTICE_EMERGENCY","NOTICE_SUBMIT");
        boolean visible=listNotices(tenant,p,institution).stream()
            .anyMatch(item->notice.equals(item.get("notice_id")) && Boolean.TRUE.equals(item.get("requires_acknowledgment")));
        if(!visible) throw new com.edu360.api.exception.ResourceNotFoundException("Notice not found.");
        jdbc.update("""
          INSERT INTO app.notice_acknowledgment(id,tenant_id,institution_id,notice_id,user_id)
          VALUES (?,?,?,?,?) ON CONFLICT(tenant_id,notice_id,user_id) DO NOTHING
          """,UUID.randomUUID(),tenant,institution,notice,p.userAccountId());
    }
    /** A student chosen by their student record: always the record, plus the sign-in account when they have a working one. */
    record StudentRef(UUID studentProfileId,UUID userAccountId,String fullName,String email,String mobile) {}

    /** The active student of this institution, found by the student record (148). Students do not need a sign-in account. */
    StudentRef activeStudent(UUID tenant,UUID institution,UUID studentProfileId) {
        List<StudentRef> rows=jdbc.query("""
            SELECT sp.student_profile_id,
                   CASE WHEN ua.status IS NOT NULL AND ua.status<>'DEACTIVATED' THEN sp.user_account_id END AS user_account_id,
                   sp.full_name,COALESCE(ua.email,sp.email) AS email,COALESCE(ua.mobile,sp.mobile) AS mobile
              FROM app.student_profile sp
              LEFT JOIN app.user_account ua ON ua.tenant_id=sp.tenant_id AND ua.user_account_id=sp.user_account_id
             WHERE sp.tenant_id=? AND sp.institution_id=? AND sp.student_profile_id=? AND sp.status='ACTIVE'
            """,(rs,n)->new StudentRef(rs.getObject(1,UUID.class),rs.getObject(2,UUID.class),rs.getString(3),rs.getString(4),rs.getString(5)),
            tenant,institution,studentProfileId);
        if(rows.isEmpty()) throw new BusinessRuleViolationException("STUDENT_NOT_ACTIVE","This student was not found or is not active in this institution. Choose another student.");
        return rows.get(0);
    }

    /**
     * Students of one institution for the Library, Transport and Messages pickers (148): name, code, class and
     * section, and whether they have a sign-in account. Uses the pickers' own permissions, not STUDENT_SEARCH,
     * so a librarian or transport manager can choose a student. At most 50 rows; q matches name or code.
     */
    @Transactional(readOnly=true)
    public List<Map<String,Object>> studentChoices(UUID tenant,TenantPrincipal p,UUID institution,String q) {
        allowAny(tenant,p.userAccountId(),institution,"BOOK_ISSUE_RETURN","RESERVATION_MANAGE","TRANSPORT_MANAGE","MESSAGE_SEND");
        String like=q==null||q.isBlank()?"%":"%"+q.trim().toLowerCase().replace("\\","").replace("%","").replace("_","")+"%";
        // QA-081 / QA-067: this list names students, so it is limited to the caller's own students.
        // A parent sees only their own children; a teacher only the sections they teach or are class teacher of.
        StringBuilder scope=new StringBuilder();
        List<Object> args=new ArrayList<>(List.of(tenant,institution,like,like));
        boolean guardian=p.userType()!=null && "GUARDIAN".equals(p.userType().name());
        if(guardian) {
            scope.append(" AND sp.student_profile_id IN (SELECT gl.student_profile_id FROM app.student_guardian_link gl"
                +" JOIN app.guardian_profile gp ON gp.tenant_id=gl.tenant_id AND gp.guardian_profile_id=gl.guardian_profile_id"
                +" WHERE gl.tenant_id=? AND gp.user_account_id=? AND gl.status='ACTIVE')");
            args.add(tenant); args.add(p.userAccountId());
        } else if(teacherAccess!=null && teacherAccess.isRestricted()) {
            Set<UUID> sections=teacherAccess.listableSections(tenant,p.userAccountId());
            if(sections.isEmpty()) return List.of();
            scope.append(" AND e.section_id = ANY (?)");
            args.add(sections.toArray(new UUID[0]));
        }
        return jdbc.queryForList("""
            SELECT sp.student_profile_id AS "studentProfileId",sp.full_name AS "fullName",sp.student_code AS "studentCode",
                   NULLIF(concat_ws(' - ',sc.class_name,sec.section_name),'') AS "classLabel",
                   (sp.user_account_id IS NOT NULL) AS "hasSignIn",
                   (sp.email IS NOT NULL OR sp.mobile IS NOT NULL OR sp.user_account_id IS NOT NULL OR g.found IS NOT NULL) AS "reachable",
                   (sp.email IS NULL AND sp.mobile IS NULL AND sp.user_account_id IS NULL AND g.found IS NOT NULL) AS "viaGuardian"
              FROM app.student_profile sp
              LEFT JOIN LATERAL (SELECT true AS found FROM app.student_guardian_link gl
                 JOIN app.guardian_profile gp ON gp.tenant_id=gl.tenant_id AND gp.guardian_profile_id=gl.guardian_profile_id
                 WHERE gl.tenant_id=sp.tenant_id AND gl.student_profile_id=sp.student_profile_id AND gl.status<>'BLOCKED'
                   AND gl.contact_authorized AND (gp.email IS NOT NULL OR gp.mobile IS NOT NULL) LIMIT 1) g ON true
              LEFT JOIN LATERAL (SELECT se.section_id FROM app.student_enrollment se
                 WHERE se.tenant_id=sp.tenant_id AND se.student_profile_id=sp.student_profile_id AND se.outcome='IN_PROGRESS'
                 ORDER BY se.started_on DESC LIMIT 1) e ON true
              LEFT JOIN app.section sec ON sec.tenant_id=sp.tenant_id AND sec.section_id=e.section_id
              LEFT JOIN app.school_class sc ON sc.tenant_id=sec.tenant_id AND sc.class_id=sec.class_id
             WHERE sp.tenant_id=? AND sp.institution_id=? AND sp.status='ACTIVE'
               AND (lower(sp.full_name) LIKE ? OR lower(sp.student_code) LIKE ?)
            """+scope+"""
             ORDER BY sp.full_name
             LIMIT 50
            """,args.toArray());
    }

    private static boolean blank(String value) { return value==null||value.isBlank(); }

    record Contact(UUID userAccountId,String email,String mobile) {}

    /** The guardian to write to for a student: the main one first. The account is given only once they have signed in. */
    private Contact guardianContact(UUID tenant,UUID studentProfile) {
        List<Contact> rows=jdbc.query("""
            SELECT CASE WHEN gl.status='ACTIVE' AND ua.status='ACTIVE' THEN gp.user_account_id END,gp.email,gp.mobile
              FROM app.student_guardian_link gl
              JOIN app.guardian_profile gp ON gp.tenant_id=gl.tenant_id AND gp.guardian_profile_id=gl.guardian_profile_id
              LEFT JOIN app.user_account ua ON ua.tenant_id=gp.tenant_id AND ua.user_account_id=gp.user_account_id
             WHERE gl.tenant_id=? AND gl.student_profile_id=? AND gl.status<>'BLOCKED' AND gl.contact_authorized
               AND (gp.email IS NOT NULL OR gp.mobile IS NOT NULL)
             ORDER BY gl.is_primary DESC,gl.created_at LIMIT 1
            """,(rs,n)->new Contact(rs.getObject(1,UUID.class),rs.getString(2),rs.getString(3)),tenant,studentProfile);
        return rows.isEmpty()?null:rows.get(0);
    }

    /** The student record behind a sign-in account, or null when the account is not a student's. */
    private UUID studentRecordOf(UUID tenant,UUID institution,UUID userAccountId) {
        if(userAccountId==null) return null;
        List<UUID> ids=jdbc.queryForList("SELECT student_profile_id FROM app.student_profile WHERE tenant_id=? AND institution_id=? AND user_account_id=? AND status='ACTIVE'",
            UUID.class,tenant,institution,userAccountId);
        return ids.isEmpty()?null:ids.get(0);
    }

    @Transactional
    public Map<String,Object> dispatch(UUID tenant,TenantPrincipal p,CommunicationDispatchController.DispatchRequest r) {
        allow(tenant,p.userAccountId(),"MESSAGE_SEND",r.institutionId());
        boolean byStudent=r.recipientStudentId()!=null;
        if(r.body()==null || r.body().isBlank() || (r.recipientUserId()==null && !byStudent))
            throw new BusinessRuleViolationException("VALIDATION_FAILED","Recipient and message body are required.");
        if(r.recipientUserId()!=null && byStudent)
            throw new BusinessRuleViolationException("VALIDATION_FAILED","Choose one recipient: a person or a student, not both.");
        UUID recipientUser; final UUID recipientStudent; String recipientEmail; String recipientPhone;
        if(byStudent) {
            // A student without a sign-in account is reached by the email or mobile on their student record.
            StudentRef student=activeStudent(tenant,r.institutionId(),r.recipientStudentId());
            recipientUser=student.userAccountId(); recipientStudent=student.studentProfileId();
            recipientEmail=student.email(); recipientPhone=student.mobile();
            requireOwnStudentOrStaff(tenant,p,recipientStudent,null);
            // CT-12: a young student has no contact of their own, so the message goes to the guardian on the record.
            Contact guardian=recipientUser==null&&blank(recipientEmail)&&blank(recipientPhone)?guardianContact(tenant,recipientStudent):null;
            if(guardian!=null) { recipientUser=guardian.userAccountId(); recipientEmail=guardian.email(); recipientPhone=guardian.mobile(); }
        } else {
            Map<String,Object> recipient;
            try {
                recipient=jdbc.queryForMap("SELECT email,mobile FROM app.user_account WHERE tenant_id=? AND user_account_id=? AND status<>'DEACTIVATED'",
                    tenant,r.recipientUserId());
            } catch(org.springframework.dao.EmptyResultDataAccessException ex) {
                throw new BusinessRuleViolationException("RECIPIENT_NOT_ACTIVE","This person was not found or their account is switched off. Choose another recipient.");
            }
            requireOwnStudentOrStaff(tenant,p,null,r.recipientUserId());
            recipientUser=r.recipientUserId(); recipientStudent=studentRecordOf(tenant,r.institutionId(),recipientUser);
            recipientEmail=(String)recipient.get("email"); recipientPhone=(String)recipient.get("mobile");
        }
        List<String> chain=List.of("IN_APP","PUSH","SMS","EMAIL");
        List<String> requested=r.channels()==null||r.channels().isEmpty()?chain:r.channels();
        final String email=recipientEmail, phone=recipientPhone; final UUID account=recipientUser;
        // In-app and push need a sign-in account; SMS and email need a mobile or email.
        List<String> selected=chain.stream().filter(requested::contains)
            .filter(channel -> account!=null || ("SMS".equals(channel) && phone!=null && !phone.isBlank())
                || ("EMAIL".equals(channel) && email!=null && !email.isBlank()))
            .toList();
        if(selected.isEmpty() && byStudent && account==null && (!blank(email) || !blank(phone)))
            throw new BusinessRuleViolationException("STUDENT_NOT_REACHABLE",
                "This student or guardian has not signed in to the app yet, so an in-app message cannot reach them. Choose SMS or email.");
        if(selected.isEmpty() && byStudent && account==null)
            throw new BusinessRuleViolationException("STUDENT_NOT_REACHABLE",
                "This student has no sign-in account and no email or mobile on record, and no guardian to contact. Ask the School Admin to add a guardian or a contact.");
        if(selected.isEmpty()) throw new BusinessRuleViolationException("CHANNEL_REQUIRED","Choose at least one supported channel.");
        List<String> permitted=new ArrayList<>();
        for(String channel:selected) {
            boolean optedOut=recipientUser!=null && Boolean.TRUE.equals(jdbc.queryForObject("""
                SELECT EXISTS(SELECT 1 FROM app.communication_opt_out
                 WHERE tenant_id=? AND institution_id=? AND user_id=? AND channel=?
                   AND purpose='GENERAL' AND opted_out=true)
                """,Boolean.class,tenant,r.institutionId(),recipientUser,channel));
            if(!optedOut) permitted.add(channel);
        }
        if(permitted.isEmpty()) throw new BusinessRuleViolationException("RECIPIENT_OPTED_OUT",
                "The recipient has opted out of every selected delivery channel. Choose another permitted channel or ask your Admin.");
        List<String> configured=permitted.stream().filter(channel -> dispatchProviders.stream()
                .anyMatch(provider -> provider.supports(channel) && provider.isConfigured(channel))).toList();
        UUID campaign=UUID.randomUUID();
        if(configured.isEmpty()) {
            jdbc.update("INSERT INTO app.communication_campaign(id,tenant_id,institution_id,name,target_roles_json,channels_json,status,created_by) VALUES (?,?,?,'Saved message','[]'::jsonb,?::jsonb,'WAITING_PROVIDER',?)",
                campaign,tenant,r.institutionId(),json(permitted),p.userAccountId());
            for(int i=0;i<permitted.size();i++) {
                String channel=permitted.get(i);
                jdbc.update("""
                    INSERT INTO app.message_dispatch(id,tenant_id,institution_id,campaign_id,channel,attempt_order,
                        recipient_user_id,phone,email,message_body,status,dispatched_by_user_id,provider_state,recipient_student_profile_id)
                    VALUES (?,?,?,?,?,?,?,?,?,?,'WAITING',?,'NOT_CONFIGURED',?)
                    """,UUID.randomUUID(),tenant,r.institutionId(),campaign,channel,i+1,recipientUser,
                        recipientPhone,recipientEmail,r.body(),p.userAccountId(),recipientStudent);
            }
            audit.record(AuditEventType.CREATE,null,null,null,"Communication campaign "+campaign+" saved pending provider");
            return Map.of("campaignId",campaign,"status","WAITING_PROVIDER",
                    "message","Messages are saved but not sent yet. Connect a messaging provider in Settings, then send again.");
        }
        jdbc.update("INSERT INTO app.communication_campaign(id,tenant_id,institution_id,name,target_roles_json,channels_json,status,created_by) VALUES (?,?,?,'Direct dispatch','[]'::jsonb,?::jsonb,'QUEUED',?)",
            campaign,tenant,r.institutionId(),json(configured),p.userAccountId());
        UUID first=null;
        for(int i=0;i<configured.size();i++) {
            String channel=configured.get(i);
            UUID id=UUID.randomUUID(); if(first==null) first=id;
            jdbc.update("""
                INSERT INTO app.message_dispatch(id,tenant_id,institution_id,campaign_id,channel,attempt_order,
                    recipient_user_id,phone,email,message_body,status,dispatched_by_user_id,provider_state,recipient_student_profile_id)
                VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?)
                """,id,tenant,r.institutionId(),campaign,channel,i+1,recipientUser,recipientPhone,
                    recipientEmail,r.body(),i==0?"QUEUED":"WAITING",p.userAccountId(),"PENDING",recipientStudent);
        }
        audit.record(AuditEventType.CREATE,null,null,null,"Communication campaign "+campaign+" queued");
        return Map.of("campaignId",campaign,"firstDispatchId",first,"status","QUEUED","fallbackOrder",configured);
    }
    @Transactional(readOnly=true)
    public List<Map<String,Object>> messageAudienceOptions(UUID tenant,TenantPrincipal p,UUID institution,String kind) {
        allow(tenant,p.userAccountId(),"MESSAGE_SEND",institution);
        return groupAudienceOptions(tenant,p,institution,kind);
    }

    @Transactional(readOnly=true)
    public List<Map<String,Object>> messageTemplates(UUID tenant,TenantPrincipal p,UUID institution) {
        allow(tenant,p.userAccountId(),"MESSAGE_SEND",institution);
        return jdbc.queryForList("""
            SELECT id,template_code,channel,subject,body,supported_variables
              FROM app.message_template
             WHERE tenant_id=? AND institution_id=? AND active=true
             ORDER BY template_code,channel
            """,tenant,institution);
    }

    @Transactional
    public Map<String,Object> saveMessageTemplate(UUID tenant,TenantPrincipal p,CommunicationDispatchController.TemplateRequest r) {
        allow(tenant,p.userAccountId(),"MESSAGE_SEND",r.institutionId());
        if(r.templateCode()==null||!r.templateCode().matches("[A-Z0-9_-]{2,50}"))
            throw new BusinessRuleViolationException("MESSAGE_TEMPLATE_NAME_INVALID","Use 2 to 50 letters, numbers, - or _ in the template name, with no spaces. For example PARENT_MEETING.","templateCode");
        if(!List.of("IN_APP","PUSH","SMS","EMAIL").contains(r.channel())
                || r.body()==null||r.body().isBlank()||r.body().length()>4000)
            throw new BusinessRuleViolationException("MESSAGE_TEMPLATE_INVALID","Choose a channel and write a message of up to 4,000 characters.");
        Set<String> allowed=Set.of("child_name","class_name","program_name","semester_name");
        java.util.regex.Matcher matcher=java.util.regex.Pattern.compile("\\{\\{([^{}]+)}}").matcher(r.body());
        while(matcher.find()) if(!allowed.contains(matcher.group(1)))
            throw new BusinessRuleViolationException("MESSAGE_TEMPLATE_VARIABLE_INVALID","Only child_name, class_name, program_name and semester_name template variables are supported.");
        UUID id=UUID.randomUUID();
        jdbc.update("""
            INSERT INTO app.message_template(id,tenant_id,institution_id,template_code,channel,subject,body,active,supported_variables)
            VALUES (?,?,?,?,?,?,?,true,'["child_name","class_name","program_name","semester_name"]'::jsonb)
            ON CONFLICT(tenant_id,institution_id,template_code,channel) DO UPDATE SET
              subject=EXCLUDED.subject,body=EXCLUDED.body,active=true,
              supported_variables=EXCLUDED.supported_variables
            """,id,tenant,r.institutionId(),r.templateCode(),r.channel(),r.subject(),r.body().trim());
        audit.record(AuditEventType.EDIT,null,p.userAccountId().toString(),tenant.toString(),
            "Message template "+r.templateCode()+" saved for channel "+r.channel()+".");
        return Map.of("templateCode",r.templateCode(),"channel",r.channel(),"status","SAVED");
    }

    static String renderMessageTemplate(String template,Map<String,Object> values) {
        if(template==null) throw new IllegalArgumentException("Message template body is required.");
        return template.replace("{{child_name}}",Objects.toString(values.get("child_name"),""))
            .replace("{{class_name}}",Objects.toString(values.get("class_name"),""))
            .replace("{{program_name}}",Objects.toString(values.get("program_name"),""))
            .replace("{{semester_name}}",Objects.toString(values.get("semester_name"),""));
    }

    @Transactional
    public Map<String,Object> dispatchGroup(UUID tenant,TenantPrincipal p,CommunicationDispatchController.GroupDispatchRequest r) {
        allow(tenant,p.userAccountId(),"MESSAGE_SEND",r.institutionId());
        if(!Set.of("PARENT","STAFF").contains(Objects.toString(r.groupType(),""))
                || !Set.of("CLASS","SECTION","DEPARTMENT","PROGRAM","SEMESTER").contains(Objects.toString(r.audienceKind(),""))
                || r.audienceId()==null)
            throw new BusinessRuleViolationException("MESSAGE_GROUP_SCOPE_INVALID","Choose a parent or staff group and a valid class, section, department, program or semester.");
        validateNoticeAudience(tenant,r.institutionId(),r.audienceKind(),r.audienceId());
        requireOwnGroup(tenant,p,r.audienceKind(),r.audienceId());
        Map<String,Object> template=jdbc.query("""
            SELECT template_code,channel,subject,body FROM app.message_template
             WHERE tenant_id=? AND institution_id=? AND id=? AND active=true
            """,rs->rs.next()?Map.of("templateCode",rs.getString(1),"channel",rs.getString(2),
                "subject",Objects.toString(rs.getString(3),""),"body",rs.getString(4)):null,
            tenant,r.institutionId(),r.templateId());
        if(template==null) throw new com.edu360.api.exception.ResourceNotFoundException("Message template not found.");
        String audiencePredicate=switch(r.audienceKind()) {
            case "CLASS" -> "sec.class_id=?";
            case "SECTION" -> "sec.section_id=?";
            case "DEPARTMENT" -> "PARENT".equals(r.groupType()) ? "pr.department_id=?" : "sa.department_id=?";
            case "PROGRAM" -> "pr.program_id=?";
            case "SEMESTER" -> "sem.semester_id=?";
            default -> throw new BusinessRuleViolationException("MESSAGE_GROUP_SCOPE_INVALID","Unsupported group audience.");
        };
        List<Map<String,Object>> recipients;
        if("PARENT".equals(r.groupType())) {
            recipients=jdbc.queryForList("""
                SELECT DISTINCT gp.user_account_id AS recipient_user_id,ua.email,ua.mobile,
                       sp.full_name AS child_name,COALESCE(NULLIF(concat_ws(' · ',sc.class_name,sec.section_name),''),'') AS class_name,
                       COALESCE(pr.program_name,'') AS program_name,COALESCE(sem.label,'') AS semester_name
                  FROM app.student_guardian_link gl
                  JOIN app.guardian_profile gp ON gp.tenant_id=gl.tenant_id AND gp.guardian_profile_id=gl.guardian_profile_id
                  JOIN app.user_account ua ON ua.tenant_id=gp.tenant_id AND ua.user_account_id=gp.user_account_id AND ua.status<>'DEACTIVATED'
                  JOIN app.student_profile sp ON sp.tenant_id=gl.tenant_id AND sp.student_profile_id=gl.student_profile_id
                  JOIN app.student_enrollment se ON se.tenant_id=sp.tenant_id AND se.student_profile_id=sp.student_profile_id
                    AND se.institution_id=sp.institution_id AND se.outcome='IN_PROGRESS'
                  JOIN app.section sec ON sec.tenant_id=se.tenant_id AND sec.institution_id=se.institution_id AND sec.section_id=se.section_id
                  LEFT JOIN app.school_class sc ON sc.tenant_id=sec.tenant_id AND sc.institution_id=sec.institution_id AND sc.class_id=sec.class_id
                  LEFT JOIN app.semester sem ON sem.tenant_id=sec.tenant_id AND sem.institution_id=sec.institution_id AND sem.semester_id=sec.semester_id
                  LEFT JOIN app.program_year py ON py.tenant_id=sem.tenant_id AND py.institution_id=sem.institution_id AND py.program_year_id=sem.program_year_id
                  LEFT JOIN app.program pr ON pr.tenant_id=py.tenant_id AND pr.institution_id=py.institution_id AND pr.program_id=py.program_id
                 WHERE gl.tenant_id=? AND gl.status='ACTIVE' AND sp.institution_id=?
                   AND\s"""+audiencePredicate+"""
                 ORDER BY gp.user_account_id,child_name
                """,tenant,r.institutionId(),r.audienceId());
        } else if("CLASS".equals(r.audienceKind())||"SECTION".equals(r.audienceKind())) {
            recipients=jdbc.queryForList("""
                SELECT DISTINCT sp.user_account_id AS recipient_user_id,ua.email,ua.mobile,
                       '' AS child_name,'' AS class_name,'' AS program_name,'' AS semester_name
                  FROM app.staff_assignment sa
                  JOIN app.staff_profile sp ON sp.tenant_id=sa.tenant_id AND sp.staff_profile_id=sa.staff_profile_id
                  JOIN app.user_account ua ON ua.tenant_id=sp.tenant_id AND ua.user_account_id=sp.user_account_id AND ua.status<>'DEACTIVATED'
                 WHERE sa.tenant_id=? AND sa.institution_id=? AND sa.status='ACTIVE'
                   AND sa.effective_from<=current_date AND (sa.effective_to IS NULL OR sa.effective_to>=current_date)
                   AND (
                     EXISTS(SELECT 1 FROM app.class_teacher_assignment cta
                       JOIN app.section sec ON sec.tenant_id=cta.tenant_id AND sec.institution_id=cta.institution_id AND sec.section_id=cta.section_id
                      WHERE cta.tenant_id=sa.tenant_id AND cta.institution_id=sa.institution_id
                        AND cta.staff_assignment_id=sa.staff_assignment_id AND cta.effective_from<=current_date
                        AND (cta.effective_to IS NULL OR cta.effective_to>=current_date)
                        AND\s"""+audiencePredicate+"""
                     )
                     OR EXISTS(SELECT 1 FROM app.subject_allocation al
                       JOIN app.section sec ON sec.tenant_id=al.tenant_id AND sec.institution_id=al.institution_id AND sec.section_id=al.section_id
                      WHERE al.tenant_id=sa.tenant_id AND al.institution_id=sa.institution_id
                        AND al.staff_assignment_id=sa.staff_assignment_id AND al.status='ACTIVE'
                        AND\s"""+audiencePredicate+"""
                     )
                   )
                 ORDER BY sp.user_account_id
                """,tenant,r.institutionId(),r.audienceId(),r.audienceId());
        } else {
            recipients=jdbc.queryForList("""
                SELECT DISTINCT sp.user_account_id AS recipient_user_id,ua.email,ua.mobile,
                       '' AS child_name,'' AS class_name,COALESCE(pr.program_name,'') AS program_name,
                       COALESCE(sem.label,'') AS semester_name
                  FROM app.staff_assignment sa
                  JOIN app.staff_profile sp ON sp.tenant_id=sa.tenant_id AND sp.staff_profile_id=sa.staff_profile_id
                  JOIN app.user_account ua ON ua.tenant_id=sp.tenant_id AND ua.user_account_id=sp.user_account_id AND ua.status<>'DEACTIVATED'
                  LEFT JOIN app.program pr ON pr.tenant_id=sa.tenant_id AND pr.institution_id=sa.institution_id AND pr.department_id=sa.department_id
                  LEFT JOIN app.program_year py ON py.tenant_id=pr.tenant_id AND py.institution_id=pr.institution_id AND py.program_id=pr.program_id
                  LEFT JOIN app.semester sem ON sem.tenant_id=py.tenant_id AND sem.institution_id=py.institution_id AND sem.program_year_id=py.program_year_id
                 WHERE sa.tenant_id=? AND sa.institution_id=? AND sa.status='ACTIVE'
                   AND sa.effective_from<=current_date AND (sa.effective_to IS NULL OR sa.effective_to>=current_date)
                   AND\s"""+audiencePredicate+"""
                 ORDER BY sp.user_account_id
                """,tenant,r.institutionId(),r.audienceId());
        }
        if(recipients.isEmpty()) throw new BusinessRuleViolationException("MESSAGE_GROUP_EMPTY","PARENT".equals(r.groupType())
            ?"No parent of this group can be reached yet. A parent is included only after they have signed in to the app once."
            :"No active staff member is linked to this group. Choose another group.");
        List<String> chain=List.of("IN_APP","PUSH","SMS","EMAIL");
        List<String> requested=r.channels()==null||r.channels().isEmpty()?List.of((String)template.get("channel")):r.channels();
        List<String> selected=chain.stream().filter(requested::contains).toList();
        if(selected.isEmpty()) throw new BusinessRuleViolationException("CHANNEL_REQUIRED","Choose at least one supported delivery channel.");
        int saved=0,queued=0,skipped=0;
        for(Map<String,Object> recipient:recipients) {
            UUID recipientId=(UUID)recipient.get("recipient_user_id");
            List<String> permitted=new ArrayList<>();
            for(String channel:selected) {
                boolean optedOut=Boolean.TRUE.equals(jdbc.queryForObject("""
                    SELECT EXISTS(SELECT 1 FROM app.communication_opt_out
                     WHERE tenant_id=? AND institution_id=? AND user_id=? AND channel=?
                       AND purpose='GENERAL' AND opted_out=true)
                    """,Boolean.class,tenant,r.institutionId(),recipientId,channel));
                if(!optedOut) permitted.add(channel);
            }
            if(permitted.isEmpty()) { skipped++; continue; }
            String message=renderMessageTemplate((String)template.get("body"),recipient);
            List<String> configured=permitted.stream().filter(channel->dispatchProviders.stream()
                .anyMatch(provider->provider.supports(channel)&&provider.isConfigured(channel))).toList();
            UUID campaign=UUID.randomUUID();
            String campaignStatus=configured.isEmpty()?"WAITING_PROVIDER":"QUEUED";
            jdbc.update("""
                INSERT INTO app.communication_campaign(id,tenant_id,institution_id,name,template_id,target_roles_json,channels_json,status,created_by)
                VALUES (?,?,?,?,?,'[]'::jsonb,?::jsonb,?,?)
                """,campaign,tenant,r.institutionId(),r.groupType()+" group message",r.templateId(),
                json(permitted),campaignStatus,p.userAccountId());
            List<String> dispatchChannels=configured.isEmpty()?permitted:configured;
            for(int i=0;i<dispatchChannels.size();i++) {
                String channel=dispatchChannels.get(i);
                jdbc.update("""
                    INSERT INTO app.message_dispatch(id,tenant_id,institution_id,campaign_id,channel,attempt_order,
                      recipient_user_id,phone,email,message_body,status,dispatched_by_user_id,provider_state,recipient_group)
                    VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?)
                    """,UUID.randomUUID(),tenant,r.institutionId(),campaign,channel,i+1,recipientId,
                    recipient.get("mobile"),recipient.get("email"),message,
                    configured.isEmpty()?"WAITING":(i==0?"QUEUED":"WAITING"),p.userAccountId(),
                    configured.isEmpty()?"NOT_CONFIGURED":"PENDING",
                    "PARENT".equals(r.groupType())?"PARENT_GROUP":"STAFF_GROUP");
            }
            saved++;
            if(configured.isEmpty()) continue;
            queued++;
        }
        if(saved==0) throw new BusinessRuleViolationException("MESSAGE_GROUP_OPTED_OUT","All matching recipients opted out of the selected channels. Nothing was sent; choose another permitted channel or contact your Admin.");
        return Map.of("status",queued==0?"WAITING_PROVIDER":"QUEUED","recipientsSaved",saved,
            "recipientsQueued",queued,"recipientsSkippedOptOut",skipped,
            "message",queued==0?"Messages are saved but not sent yet. Connect a messaging provider in Settings, then send again.":"Group messages were saved to the dispatch queue. Delivery is pending and is not yet confirmed.");
    }

    @Transactional
    public Map<String,Object> recordDispatchOutcome(UUID tenant,TenantPrincipal p,UUID institution,UUID dispatchId,String status,String failureReason,String carrierMessageId) {
        allow(tenant,p.userAccountId(),"MESSAGE_SEND",institution);
        if(!Set.of("SENT","DELIVERED","FAILED").contains(Objects.toString(status,"")))
            throw new BusinessRuleViolationException("INVALID_DISPATCH_STATUS","Outcome must be SENT, DELIVERED or FAILED.");
        Map<String,Object> row=jdbc.queryForMap("SELECT campaign_id,attempt_order FROM app.message_dispatch WHERE id=? AND tenant_id=? AND institution_id=? AND status='QUEUED' FOR UPDATE",dispatchId,tenant,institution);
        int changed=jdbc.update("""
            UPDATE app.message_dispatch SET status=?,failure_reason=?,carrier_message_id=?,
              provider_state=CASE WHEN ?='FAILED' THEN 'FAILED' WHEN ?='DELIVERED' THEN 'DELIVERED' ELSE 'ACCEPTED' END,
              sent_at=CASE WHEN ? IN ('SENT','DELIVERED') THEN now() ELSE sent_at END,
              delivered_at=CASE WHEN ?='DELIVERED' THEN now() ELSE delivered_at END
            WHERE id=? AND tenant_id=? AND institution_id=? AND status='QUEUED'
            """,status,failureReason,carrierMessageId,status,status,status,status,dispatchId,tenant,institution);
        if(changed!=1) throw new BusinessRuleViolationException("DISPATCH_NOT_QUEUED","Dispatch is no longer awaiting a delivery outcome.");
        UUID campaign=(UUID)row.get("campaign_id");
        UUID next=null;
        if("FAILED".equals(status)) {
            List<Map<String,Object>> pending=jdbc.queryForList("""
                SELECT id FROM app.message_dispatch WHERE tenant_id=? AND campaign_id=? AND status='WAITING'
                 ORDER BY attempt_order LIMIT 1 FOR UPDATE
                """,tenant,campaign);
            if(!pending.isEmpty()) {
                next=(UUID)pending.get(0).get("id");
                jdbc.update("UPDATE app.message_dispatch SET status='QUEUED' WHERE id=? AND tenant_id=?",next,tenant);
            } else jdbc.update("UPDATE app.communication_campaign SET status='FAILED' WHERE id=? AND tenant_id=?",campaign,tenant);
        } else {
            jdbc.update("UPDATE app.message_dispatch SET status='CANCELLED' WHERE tenant_id=? AND campaign_id=? AND status='WAITING'",tenant,campaign);
            jdbc.update("UPDATE app.communication_campaign SET status='SENT' WHERE id=? AND tenant_id=?",campaign,tenant);
        }
        return Map.of("campaignId",campaign,"status",status,"nextDispatchId",next==null?"":next.toString());
    }

    @Transactional(readOnly=true)
    public List<Map<String,Object>> dispatchHistory(UUID tenant,TenantPrincipal p,UUID institution) {
        allow(tenant,p.userAccountId(),"DELIVERY_FAILURES_VIEW",institution);
        return jdbc.queryForList("""
                SELECT d.id,d.channel,d.status,
                       COALESCE(actor.display_name,'Staff account') AS dispatched_by,
                       COALESCE(recipient.display_name,student.full_name,'Recipient') AS recipient,
                       d.message_body,d.failure_reason,d.sent_at,d.delivered_at,d.created_at
                  FROM app.message_dispatch d
                  LEFT JOIN app.user_account actor ON actor.tenant_id=d.tenant_id
                   AND actor.user_account_id=d.dispatched_by_user_id
                  LEFT JOIN app.user_account recipient ON recipient.tenant_id=d.tenant_id
                   AND recipient.user_account_id=d.recipient_user_id
                  LEFT JOIN app.student_profile student ON student.tenant_id=d.tenant_id
                   AND student.student_profile_id=d.recipient_student_profile_id
                 WHERE d.tenant_id=? AND d.institution_id=?
                 ORDER BY d.created_at DESC LIMIT 200
                """,tenant,institution);
    }
    /**
     * Messages the caller sent themselves, with each delivery's status (retest 22 Dec: a Class Teacher
     * had no way to see whether a message went out). Only the caller's own rows, so MESSAGE_SEND is enough;
     * the institution-wide history above still needs DELIVERY_FAILURES_VIEW.
     */
    @Transactional(readOnly=true)
    public List<Map<String,Object>> myDispatches(UUID tenant,TenantPrincipal p,UUID institution) {
        allow(tenant,p.userAccountId(),"MESSAGE_SEND",institution);
        return jdbc.queryForList("""
                SELECT d.id,d.channel,d.status,
                       COALESCE(recipient.display_name,student.full_name,'Recipient') AS recipient,
                       d.message_body,d.failure_reason,d.sent_at,d.delivered_at,d.created_at
                  FROM app.message_dispatch d
                  LEFT JOIN app.user_account recipient ON recipient.tenant_id=d.tenant_id
                   AND recipient.user_account_id=d.recipient_user_id
                  LEFT JOIN app.student_profile student ON student.tenant_id=d.tenant_id
                   AND student.student_profile_id=d.recipient_student_profile_id
                 WHERE d.tenant_id=? AND d.institution_id=? AND d.dispatched_by_user_id=?
                 ORDER BY d.created_at DESC LIMIT 100
                """,tenant,institution,p.userAccountId());
    }
    @Transactional(readOnly=true)
    public List<Map<String,Object>> libraryCatalog(UUID tenant,TenantPrincipal p,UUID institution,String q) {
        allowAny(tenant,p.userAccountId(),institution,"BOOK_SEARCH_RESERVE","BOOK_ISSUE_RETURN","CATALOG_MANAGE");
        String term=q==null?"":q.trim();
        return jdbc.queryForList("SELECT id,isbn,title,author,category,total_copies,available_copies FROM app.library_catalog WHERE tenant_id=? AND institution_id=? AND (?='' OR title ILIKE '%'||?||'%' OR isbn ILIKE '%'||?||'%') ORDER BY title LIMIT 200",tenant,institution,term,term,term);
    }
    @Transactional(readOnly=true)
    public List<Map<String,Object>> libraryCopies(UUID tenant,TenantPrincipal p,UUID institution,UUID bookId) {
        allowAny(tenant,p.userAccountId(),institution,"BOOK_SEARCH_RESERVE","BOOK_ISSUE_RETURN","CATALOG_MANAGE");
        return jdbc.queryForList("""
            SELECT id,accession_number,status FROM app.book_copy
             WHERE tenant_id=? AND institution_id=? AND book_id=? ORDER BY accession_number
            """,tenant,institution,bookId);
    }
    @Transactional(readOnly=true)
    public List<Map<String,Object>> libraryCirculations(UUID tenant,TenantPrincipal p,UUID institution) {
        allow(tenant,p.userAccountId(),"BOOK_ISSUE_RETURN",institution);
        return jdbc.queryForList("""
            SELECT c.id,c.book_id,b.title,c.copy_id,cp.accession_number,c.borrower_user_id,
                   c.borrower_student_profile_id,COALESCE(st.full_name,ua.display_name) AS borrower_name,
                   c.borrower_role,c.issued_at,c.due_date,c.returned_at,c.status,
                   CASE WHEN c.returned_at IS NULL THEN app.fn_library_fine_amount(c.tenant_id,c.institution_id,c.due_date,
                            CASE WHEN c.borrower_role='STUDENT' THEN 'STUDENT' ELSE 'STAFF' END)
                        ELSE c.accrued_fine END AS current_fine
              FROM app.book_circulation c
              JOIN app.library_catalog b ON b.id=c.book_id AND b.tenant_id=c.tenant_id
              LEFT JOIN app.book_copy cp ON cp.id=c.copy_id AND cp.tenant_id=c.tenant_id
              LEFT JOIN app.student_profile st ON st.tenant_id=c.tenant_id AND st.student_profile_id=c.borrower_student_profile_id
              LEFT JOIN app.user_account ua ON ua.tenant_id=c.tenant_id AND ua.user_account_id=c.borrower_user_id
             WHERE c.tenant_id=? AND c.institution_id=?
             ORDER BY c.returned_at NULLS FIRST,c.due_date
             LIMIT 500
            """,tenant,institution);
    }
    @Transactional(readOnly=true)
    public List<Map<String,Object>> libraryFines(UUID tenant,TenantPrincipal p,UUID institution) {
        allowAny(tenant,p.userAccountId(),institution,"FINE_COLLECT","CONCESSION_REQUEST","CONCESSION_APPROVE");
        List<Map<String,Object>> fines=jdbc.queryForList("""
            SELECT f.id,f.circulation_id,f.amount,f.amount_paid,f.waived_amount,
                   (f.amount-f.amount_paid-f.waived_amount) AS outstanding,f.status,f.assessed_at,c.borrower_user_id,b.title,
                   c.borrower_student_profile_id,COALESCE(st.full_name,ua.display_name) AS borrower_name
              FROM app.library_fine f
              JOIN app.book_circulation c ON c.id=f.circulation_id AND c.tenant_id=f.tenant_id
              JOIN app.library_catalog b ON b.id=c.book_id AND b.tenant_id=c.tenant_id
              LEFT JOIN app.student_profile st ON st.tenant_id=c.tenant_id AND st.student_profile_id=c.borrower_student_profile_id
              LEFT JOIN app.user_account ua ON ua.tenant_id=c.tenant_id AND ua.user_account_id=c.borrower_user_id
             WHERE f.tenant_id=? AND f.institution_id=? AND f.status='OUTSTANDING'
               AND (f.amount-f.amount_paid-f.waived_amount)>0
             ORDER BY f.assessed_at DESC
             LIMIT 200
            """,tenant,institution);
        // Tells the screen whether the fine is on the student's fee account (UNPAID, PAID, CANCELLED) or not (null).
        Map<UUID,LinkedInstallment> linked=linkedFineInstallments(tenant,fines.stream().map(f->(UUID)f.get("id")).toList());
        for(Map<String,Object> fine:fines) {
            LinkedInstallment installment=linked.get(fine.get("id"));
            fine.put("fee_installment_status",installment==null?null:installment.status());
        }
        return fines;
    }
    private Map<UUID,LinkedInstallment> linkedFineInstallments(UUID tenant,List<UUID> fineIds) {
        if(feeAccountExtraChargePort==null||fineIds.isEmpty()) return Map.of();
        return feeAccountExtraChargePort.linkedInstallments(tenant,"LIBRARY_FINE",fineIds);
    }
    @Transactional(readOnly=true)
    public List<Map<String,Object>> libraryReservations(UUID tenant,TenantPrincipal p,UUID institution) {
        allow(tenant,p.userAccountId(),"RESERVATION_MANAGE",institution);
        return jdbc.queryForList("""
            SELECT r.id,r.book_id,b.title,r.borrower_user_id,r.queue_position,r.status,r.created_at,
                   r.borrower_student_profile_id,COALESCE(st.full_name,ua.display_name) AS borrower_name
              FROM app.library_reservation r JOIN app.library_catalog b
                ON b.id=r.book_id AND b.tenant_id=r.tenant_id
              LEFT JOIN app.student_profile st ON st.tenant_id=r.tenant_id AND st.student_profile_id=r.borrower_student_profile_id
              LEFT JOIN app.user_account ua ON ua.tenant_id=r.tenant_id AND ua.user_account_id=r.borrower_user_id
             WHERE r.tenant_id=? AND r.institution_id=? AND r.status='WAITING'
             ORDER BY b.title,r.queue_position
            """,tenant,institution);
    }
    @Transactional
    public Map<String,Object> addBook(UUID tenant,TenantPrincipal p,LibraryController.BookRequest r) {
        allow(tenant,p.userAccountId(),"CATALOG_MANAGE",r.institutionId());
        if(r.title()==null||r.title().isBlank()||r.copies()<0) throw new BusinessRuleViolationException("VALIDATION_FAILED","A title and non-negative copy count are required.");
        UUID id=UUID.randomUUID();
        jdbc.update("INSERT INTO app.library_catalog(id,tenant_id,institution_id,isbn,title,author,category,total_copies,available_copies) VALUES (?,?,?,?,?,?,?,?,?)",
          id,tenant,r.institutionId(),r.isbn(),r.title().trim(),r.author(),r.category(),r.copies(),r.copies());
        for(int i=1;i<=r.copies();i++) jdbc.update("INSERT INTO app.book_copy(id,tenant_id,institution_id,book_id,accession_number) VALUES (?,?,?,?,?)",
          UUID.randomUUID(),tenant,r.institutionId(),id,id.toString().substring(0,8)+"-"+i);
        return Map.of("bookId",id,"copies",r.copies());
    }
    @Transactional
    public Map<String,Object> addBookCopy(UUID tenant,TenantPrincipal p,UUID institution,UUID bookId,String accessionNumber) {
        allow(tenant,p.userAccountId(),"CATALOG_MANAGE",institution);
        if(accessionNumber==null||accessionNumber.isBlank()||accessionNumber.length()>80) throw new BusinessRuleViolationException("INVALID_ACCESSION","A unique accession number is required.");
        jdbc.queryForObject("SELECT id FROM app.library_catalog WHERE id=? AND tenant_id=? AND institution_id=? FOR UPDATE",UUID.class,bookId,tenant,institution);
        UUID copy=UUID.randomUUID();
        jdbc.update("INSERT INTO app.book_copy(id,tenant_id,institution_id,book_id,accession_number,status) VALUES (?,?,?,?,?,'AVAILABLE')",copy,tenant,institution,bookId,accessionNumber.trim());
        jdbc.update("UPDATE app.library_catalog SET total_copies=total_copies+1,available_copies=available_copies+1 WHERE id=? AND tenant_id=? AND institution_id=?",bookId,tenant,institution);
        return Map.of("copyId",copy,"status","AVAILABLE");
    }
    @Transactional
    public Map<String,Object> withdrawBookCopy(UUID tenant,TenantPrincipal p,UUID institution,UUID copyId) {
        allow(tenant,p.userAccountId(),"CATALOG_MANAGE",institution);
        Map<String,Object> copy=jdbc.queryForMap("SELECT book_id FROM app.book_copy WHERE id=? AND tenant_id=? AND institution_id=? AND status='AVAILABLE' FOR UPDATE",copyId,tenant,institution);
        int changed=jdbc.update("UPDATE app.book_copy SET status='WITHDRAWN' WHERE id=? AND tenant_id=? AND institution_id=? AND status='AVAILABLE'",copyId,tenant,institution);
        if(changed!=1) throw new BusinessRuleViolationException("COPY_NOT_AVAILABLE","Only an available copy can be withdrawn.");
        int catalogChanged=jdbc.update("UPDATE app.library_catalog SET total_copies=total_copies-1,available_copies=available_copies-1 WHERE id=? AND tenant_id=? AND institution_id=? AND total_copies>0 AND available_copies>0",copy.get("book_id"),tenant,institution);
        if(catalogChanged!=1) throw new BusinessRuleViolationException("CATALOG_COPY_COUNT_INVALID","Catalog copy counts are inconsistent; withdrawal was rolled back.");
        return Map.of("copyId",copyId,"status","WITHDRAWN");
    }
    @Transactional
    public Map<String,Object> issueBook(UUID tenant,TenantPrincipal p,LibraryController.IssueRequest r) {
        allow(tenant,p.userAccountId(),"BOOK_ISSUE_RETURN",r.institutionId());
        if((r.borrowerUserId()==null)==(r.borrowerStudentId()==null))
            throw new BusinessRuleViolationException("VALIDATION_FAILED","Choose one borrower: a student or a staff member.");
        UUID borrowerUser; UUID borrowerStudent; String actualRole;
        if(r.borrowerStudentId()!=null) {
            // A student borrows by their student record; a sign-in account is optional (148).
            StudentRef student=activeStudent(tenant,r.institutionId(),r.borrowerStudentId());
            jdbc.queryForList("SELECT 1 FROM app.student_profile WHERE tenant_id=? AND student_profile_id=? FOR UPDATE",tenant,student.studentProfileId());
            borrowerUser=student.userAccountId(); borrowerStudent=student.studentProfileId(); actualRole="STUDENT";
        } else {
            // Not signed in yet (PENDING_ACTIVATION) still counts; only a switched-off account is refused.
            List<String> types=jdbc.queryForList("SELECT user_type FROM app.user_account WHERE tenant_id=? AND user_account_id=? AND status<>'DEACTIVATED' FOR UPDATE",String.class,tenant,r.borrowerUserId());
            if(types.isEmpty()) throw new BusinessRuleViolationException("BORROWER_NOT_FOUND","This borrower was not found or their account is switched off. Choose another person.");
            borrowerUser=r.borrowerUserId();
            borrowerStudent=studentRecordOf(tenant,r.institutionId(),borrowerUser);
            if("STUDENT".equalsIgnoreCase(types.get(0))) {
                if(borrowerStudent==null) throw new BusinessRuleViolationException("BORROWER_OUT_OF_SCOPE","Student is not active in this institution.");
                actualRole="STUDENT";
            } else {
                // Any working staff member of this institution borrows on the staff limit. Before, only college
                // Professor roles counted, so a school Class Teacher or Subject Teacher was always refused.
                Integer linked=jdbc.queryForObject("""
                    SELECT count(*) FROM app.staff_profile p JOIN app.staff_assignment a ON a.tenant_id=p.tenant_id AND a.staff_profile_id=p.staff_profile_id
                     WHERE p.tenant_id=? AND a.institution_id=? AND p.user_account_id=? AND p.employment_status='ACTIVE'
                       AND a.status='ACTIVE' AND a.effective_from<=current_date AND (a.effective_to IS NULL OR a.effective_to>=current_date)
                    """,Integer.class,tenant,r.institutionId(),borrowerUser);
                if(linked==null||linked==0) throw new BusinessRuleViolationException("BORROWER_OUT_OF_SCOPE","Only students and working staff of this institution can borrow books.");
                actualRole="FACULTY";
                borrowerStudent=null;
            }
        }
        Integer limit=switch(actualRole){case "STUDENT"->3;case "FACULTY"->10;default->throw new BusinessRuleViolationException("BORROW_ROLE_UNSUPPORTED","Borrow limits are defined for Student (3) and Faculty (10).");};
        // A student's open loans are counted by the student record, so loans made before and after they got an account add up.
        Integer active=borrowerStudent!=null
            ? jdbc.queryForObject("SELECT count(*) FROM app.book_circulation WHERE tenant_id=? AND institution_id=? AND borrower_student_profile_id=? AND returned_at IS NULL",Integer.class,tenant,r.institutionId(),borrowerStudent)
            : jdbc.queryForObject("SELECT count(*) FROM app.book_circulation WHERE tenant_id=? AND institution_id=? AND borrower_user_id=? AND returned_at IS NULL",Integer.class,tenant,r.institutionId(),borrowerUser);
        if(active!=null&&active>=limit) throw new BusinessRuleViolationException("BORROW_LIMIT_REACHED","Borrow limit reached for role "+actualRole+": "+limit);
        if(r.dueDate()==null || r.dueDate().isBefore(java.time.LocalDate.now())) throw new BusinessRuleViolationException("INVALID_DUE_DATE","Due date must be today or later.");
        UUID id=UUID.randomUUID();
        int changed=jdbc.update("UPDATE app.book_copy SET status='ISSUED' WHERE id=? AND tenant_id=? AND institution_id=? AND book_id=? AND status='AVAILABLE'",r.copyId(),tenant,r.institutionId(),r.bookId());
        if(changed!=1) throw new BusinessRuleViolationException("COPY_UNAVAILABLE","Book copy is not available.");
        int availableChanged=jdbc.update("UPDATE app.library_catalog SET available_copies=available_copies-1 WHERE id=? AND tenant_id=? AND institution_id=? AND available_copies>0",r.bookId(),tenant,r.institutionId());
        if(availableChanged!=1) throw new BusinessRuleViolationException("COPY_UNAVAILABLE","Catalog availability is exhausted.");
        jdbc.update("INSERT INTO app.book_circulation(id,tenant_id,institution_id,book_id,copy_id,borrower_user_id,borrower_role,due_date,status,borrower_student_profile_id) VALUES (?,?,?,?,?,?,?,?, 'ISSUED',?)",
          id,tenant,r.institutionId(),r.bookId(),r.copyId(),borrowerUser,actualRole,r.dueDate(),borrowerStudent);
        return Map.of("circulationId",id,"status","ISSUED","borrowLimit",limit);
    }
    @Transactional
    public Map<String,Object> returnBook(UUID tenant,TenantPrincipal p,UUID institution,UUID circulation) {
        allow(tenant,p.userAccountId(),"BOOK_ISSUE_RETURN",institution);
        List<Map<String,Object>> rows=jdbc.queryForList("SELECT book_id,copy_id,due_date,borrower_user_id,borrower_role,borrower_student_profile_id FROM app.book_circulation WHERE id=? AND tenant_id=? AND institution_id=? AND returned_at IS NULL FOR UPDATE",circulation,tenant,institution);
        if(rows.isEmpty()) throw new BusinessRuleViolationException("CIRCULATION_NOT_OPEN","Open circulation not found.");
        Map<String,Object> row=rows.get(0);
        jdbc.update("UPDATE app.book_circulation SET returned_at=now(),status='RETURNED' WHERE id=? AND tenant_id=? AND institution_id=?",circulation,tenant,institution);
        if(row.get("copy_id")!=null) jdbc.update("UPDATE app.book_copy SET status='AVAILABLE' WHERE id=? AND tenant_id=? AND institution_id=?",row.get("copy_id"),tenant,institution);
        int catalogChanged=jdbc.update("UPDATE app.library_catalog SET available_copies=LEAST(total_copies,available_copies+1) WHERE id=? AND tenant_id=? AND institution_id=?",row.get("book_id"),tenant,institution);
        if(catalogChanged!=1) throw new BusinessRuleViolationException("CATALOG_ITEM_NOT_FOUND","The circulation catalog item is no longer available.");
        BigDecimal fine=jdbc.queryForObject("SELECT app.fn_library_fine_amount(?,?,?,?)",BigDecimal.class,tenant,institution,row.get("due_date"),"STUDENT".equals(row.get("borrower_role"))?"STUDENT":"STAFF");
        String feePostingStatus="NOT_REQUIRED";
        String message=fine==null||fine.signum()<=0
                ? "The book was returned. No overdue fine was due."
                : "The book was returned and the fine was recorded in the Library register.";
        if(fine!=null&&fine.signum()>0) {
            UUID fineId=UUID.randomUUID();
            jdbc.update("INSERT INTO app.library_fine(id,tenant_id,institution_id,circulation_id,amount,status) VALUES (?,?,?, ?,?,'OUTSTANDING')",fineId,tenant,institution,circulation,fine);
            jdbc.update("UPDATE app.book_circulation SET accrued_fine=? WHERE id=?",fine,circulation);
            if ("STUDENT".equals(row.get("borrower_role"))) {
                // The fine goes to the student's fee account through the student record (148); old rows fall back to the account.
                UUID studentProfileId=(UUID)row.get("borrower_student_profile_id");
                if(studentProfileId==null) studentProfileId=jdbc.query("""
                    SELECT student_profile_id FROM app.student_profile
                     WHERE tenant_id=? AND institution_id=? AND user_account_id=?
                    """,rs->rs.next()?rs.getObject(1,UUID.class):null,tenant,institution,row.get("borrower_user_id"));
                if(feeAccountExtraChargePort==null) {
                    feePostingStatus="PENDING_C8_ADAPTER";
                    message += " It has not been added to the student's fee account because fee-account posting is not configured. Connect fee-account posting in Settings, or contact EDU 360 support from the Support page.";
                } else {
                    // UD-43: a missing fee setup never stops a return. The fine then stays with the library.
                    String kept=studentProfileId==null ? "the student record was not found"
                        : keptInLibraryReason(feeAccountExtraChargePort.postLibraryFine(tenant,institution,studentProfileId,fine,fineId,p.userAccountId()));
                    if(kept==null) {
                        feePostingStatus="POSTED";
                        message += " The fine was added to the student's fee account through the fee-account service.";
                    } else {
                        feePostingStatus="KEPT_IN_LIBRARY";
                        message += " It was not added to the student's fee account because "+kept+". Collect it here, under Outstanding assessed fines.";
                    }
                }
            } else {
                feePostingStatus="NOT_APPLICABLE";
                message += " No student fee account was charged because the borrower is a staff member.";
            }
        }
        return Map.of("circulationId",circulation,"status","RETURNED","fineAssessed",fine==null?BigDecimal.ZERO:fine,
                "feePostingStatus",feePostingStatus,"message",message);
    }
    /** Why a fine stays with the library, in plain words, or null when it is on the fee account. */
    private static String keptInLibraryReason(com.edu360.api.finance.FeeAssignmentService.LibraryFinePosting posting) {
        return switch(posting) {
            case POSTED -> null;
            case NO_FEE_ACCOUNT -> "the student has no fee account yet";
            case ACCOUNT_CLOSED -> "the student's fee account is closed";
            case NO_ASSIGNED_FEES -> "no approved fees are assigned to the student";
            case NO_LIBRARY_HEAD -> "the school has no fee item of the type Library";
            case PERIOD_LOCKED -> "this month's accounts are locked";
        };
    }
    @Transactional
    public Map<String,Object> renewBook(UUID tenant,TenantPrincipal p,UUID institution,UUID circulation,LocalDate newDueDate) {
        allow(tenant,p.userAccountId(),"BOOK_ISSUE_RETURN",institution);
        if(newDueDate==null||!newDueDate.isAfter(LocalDate.now()))
            throw new BusinessRuleViolationException("INVALID_DUE_DATE","Renewal due date must be after today.");
        Map<String,Object> row=jdbc.query("""
            SELECT book_id,borrower_role,renewal_count FROM app.book_circulation
             WHERE id=? AND tenant_id=? AND institution_id=? AND returned_at IS NULL
             FOR UPDATE
            """,rs->rs.next()?Map.of("bookId",rs.getObject("book_id",UUID.class),
                "borrowerRole",rs.getString("borrower_role"),"renewalCount",rs.getInt("renewal_count")):null,
                circulation,tenant,institution);
        if(row==null) throw new BusinessRuleViolationException("CIRCULATION_NOT_OPEN","Only an open circulation can be renewed.");
        String memberType="STUDENT".equals(row.get("borrowerRole"))?"STUDENT":"STAFF";
        Integer maximum=jdbc.query("""
            SELECT max_renewals FROM app.library_member_fine_policy
             WHERE tenant_id=? AND institution_id=? AND member_type=?
            """,rs->rs.next()?rs.getInt(1):0,tenant,institution,memberType);
        if(((Number)row.get("renewalCount")).intValue()>=maximum)
            throw new BusinessRuleViolationException("RENEWAL_LIMIT_REACHED","The renewal limit for this borrower type has been reached. Ask the Library Admin for help.");
        Integer waiting=jdbc.queryForObject("SELECT count(*) FROM app.library_reservation WHERE tenant_id=? AND institution_id=? AND book_id=? AND status='WAITING'",Integer.class,tenant,institution,row.get("bookId"));
        if(waiting!=null&&waiting>0) throw new BusinessRuleViolationException("BOOK_RESERVED_BY_ANOTHER_MEMBER","This title is reserved by another member and cannot be renewed.");
        jdbc.update("UPDATE app.book_circulation SET due_date=?,renewal_count=renewal_count+1 WHERE id=? AND tenant_id=? AND institution_id=?",newDueDate,circulation,tenant,institution);
        return Map.of("status","RENEWED","dueDate",newDueDate);
    }
    @Transactional(readOnly=true)
    public List<Map<String,Object>> libraryOverdue(UUID tenant,TenantPrincipal p,UUID institution) {
        allow(tenant,p.userAccountId(),"BOOK_ISSUE_RETURN",institution);
        return jdbc.queryForList("SELECT o.circulation_id,o.title,o.copy_id,o.borrower_user_id,o.borrower_role,o.due_date,o.calendar_days_overdue,o.accrued_fine,o.borrower_student_profile_id,COALESCE(st.full_name,ua.display_name) AS borrower_name FROM app.v_library_overdue o LEFT JOIN app.student_profile st ON st.tenant_id=o.tenant_id AND st.student_profile_id=o.borrower_student_profile_id LEFT JOIN app.user_account ua ON ua.tenant_id=o.tenant_id AND ua.user_account_id=o.borrower_user_id WHERE o.tenant_id=? AND o.institution_id=? ORDER BY o.due_date",tenant,institution);
    }
    @Transactional(readOnly=true)
    public List<Map<String,Object>> memberFinePolicies(UUID tenant,TenantPrincipal p,UUID institution) {
        allow(tenant,p.userAccountId(),"LIBRARY_SETTINGS_SET",institution);
        return jdbc.queryForList("SELECT member_type,grace_period_days,daily_amount,maximum_amount,max_renewals FROM app.library_member_fine_policy WHERE tenant_id=? AND institution_id=? ORDER BY member_type",tenant,institution);
    }
    @Transactional
    public Map<String,Object> updateMemberFinePolicy(UUID tenant,TenantPrincipal p,LibraryController.MemberFinePolicyRequest r) {
        allow(tenant,p.userAccountId(),"LIBRARY_SETTINGS_SET",r.institutionId());
        if(!List.of("STUDENT","STAFF").contains(r.memberType())||r.gracePeriodDays()<0||r.dailyAmount()==null||r.dailyAmount().signum()<0||r.maximumAmount()==null||r.maximumAmount().signum()<0||r.maxRenewals()<0)
            throw new BusinessRuleViolationException("INVALID_MEMBER_FINE_POLICY","Borrower type, grace days, daily fine, maximum fine and renewal limit must be valid.");
        jdbc.update("""
            INSERT INTO app.library_member_fine_policy(id,tenant_id,institution_id,member_type,grace_period_days,daily_amount,maximum_amount,max_renewals,updated_by)
            VALUES (?,?,?,?,?,?,?,?,?)
            ON CONFLICT(tenant_id,institution_id,member_type) DO UPDATE SET grace_period_days=EXCLUDED.grace_period_days,daily_amount=EXCLUDED.daily_amount,maximum_amount=EXCLUDED.maximum_amount,max_renewals=EXCLUDED.max_renewals,updated_at=now(),updated_by=EXCLUDED.updated_by
            """,UUID.randomUUID(),tenant,r.institutionId(),r.memberType(),r.gracePeriodDays(),r.dailyAmount(),r.maximumAmount(),r.maxRenewals(),p.userAccountId());
        return Map.of("memberType",r.memberType(),"gracePeriodDays",r.gracePeriodDays(),"dailyAmount",r.dailyAmount(),"maximumAmount",r.maximumAmount(),"maxRenewals",r.maxRenewals());
    }
    @Transactional
    public Map<String,Object> requestLibraryFineWaiver(UUID tenant,TenantPrincipal p,UUID institution,UUID fineId,String reason) {
        allow(tenant,p.userAccountId(),"CONCESSION_REQUEST",institution);
        if(reason==null||reason.isBlank()||reason.length()>1000)
            throw new BusinessRuleViolationException("LIBRARY_FINE_WAIVER_REASON_REQUIRED","A reason of 1–1,000 characters is required for a fine waiver.");
        Map<String,Object> fine=jdbc.query("""
            SELECT id,amount,amount_paid,waived_amount,status
              FROM app.library_fine
             WHERE id=? AND tenant_id=? AND institution_id=?
             FOR UPDATE
            """,rs->rs.next()?Map.of("amount",rs.getBigDecimal("amount"),"amountPaid",rs.getBigDecimal("amount_paid"),
                "waivedAmount",rs.getBigDecimal("waived_amount"),"status",rs.getString("status")):null,
            fineId,tenant,institution);
        if(fine==null) throw new com.edu360.api.exception.ResourceNotFoundException("Library fine not found.");
        BigDecimal outstanding=((BigDecimal)fine.get("amount")).subtract((BigDecimal)fine.get("amountPaid"))
            .subtract((BigDecimal)fine.get("waivedAmount"));
        if(outstanding.signum()<=0||!"OUTSTANDING".equals(fine.get("status")))
            throw new BusinessRuleViolationException("LIBRARY_FINE_NOT_OUTSTANDING","This library fine has no outstanding balance to waive.");
        Integer pending=jdbc.queryForObject("""
            SELECT count(*) FROM app.library_fine_waiver
             WHERE tenant_id=? AND institution_id=? AND fine_id=? AND status='PENDING'
            """,Integer.class,tenant,institution,fineId);
        if(pending!=null&&pending>0)
            throw new BusinessRuleViolationException("LIBRARY_FINE_WAIVER_PENDING","A waiver request is already awaiting approval for this fine.");
        String activeRole=com.edu360.api.tenant.TenantContext.currentActiveRoleCode();
        if(activeRole==null||activeRole.isBlank())
            throw new BusinessRuleViolationException("ACTIVE_ROLE_REQUIRED","Select an active institution role before requesting a fine waiver.");
        UUID waiverId=UUID.randomUUID(),approvalId=UUID.randomUUID();
        jdbc.update("""
            INSERT INTO app.approval_request(tenant_id,approval_request_id,institution_id,process_code,subject_type,
              subject_id,requested_by_user_id,requester_active_role,status,current_step_no,created_by,updated_by)
            VALUES (?,?,?,'LIBRARY_FINE_WAIVER','LIBRARY_FINE_WAIVER',?,?,?,'PENDING',1,?,?)
            """,tenant,approvalId,institution,waiverId,p.userAccountId(),activeRole,p.userAccountId(),p.userAccountId());
        jdbc.update("""
            INSERT INTO app.library_fine_waiver(id,tenant_id,institution_id,fine_id,approval_request_id,
              requested_by_user_id,reason,status)
            VALUES (?,?,?,?,?,?,?,'PENDING')
            """,waiverId,tenant,institution,fineId,approvalId,p.userAccountId(),reason.trim());
        String approverRole=jdbc.query("""
            SELECT rd.role_code FROM app.user_role_assignment ura
              JOIN app.role_definition rd ON rd.tenant_id=ura.tenant_id AND rd.role_definition_id=ura.role_definition_id
             WHERE ura.tenant_id=? AND ura.scope_type='TENANT' AND ura.status='ACTIVE' AND rd.status='ACTIVE'
               AND rd.role_code IN ('MANAGEMENT','GOVERNING_BODY_APPROVER')
               AND (ura.effective_from IS NULL OR ura.effective_from<=now())
               AND (ura.effective_to IS NULL OR ura.effective_to>now())
             ORDER BY CASE rd.role_code WHEN 'MANAGEMENT' THEN 1 ELSE 2 END LIMIT 1
            """,rs->rs.next()?rs.getString(1):null,tenant);
        if(approverRole==null) approverRole="MANAGEMENT";
        jdbc.update("""
            INSERT INTO app.approval_step(tenant_id,approval_step_id,approval_request_id,step_no,
              approver_role_code,decision,created_by,updated_by)
            VALUES (?,?,?,1,?,'PENDING',?,?)
            """,tenant,UUID.randomUUID(),approvalId,approverRole,p.userAccountId(),p.userAccountId());
        audit.record(AuditEventType.CREATE,null,p.userAccountId().toString(),tenant.toString(),
            "Library fine waiver request submitted with a reason for independent approval.");
        return Map.of("status","PENDING","approvalRequestId",approvalId,"message","The waiver request was saved and sent to the existing approval inbox.");
    }

    @Transactional(readOnly=true)
    public List<Map<String,Object>> libraryFineWaivers(UUID tenant,TenantPrincipal p,UUID institution) {
        allowAny(tenant,p.userAccountId(),institution,"CONCESSION_REQUEST","CONCESSION_APPROVE","BOOK_ISSUE_RETURN");
        return jdbc.queryForList("""
            SELECT w.reason,w.status,w.requested_at,w.decided_at,
                   b.title,c.borrower_role,f.amount,f.amount_paid,f.waived_amount,
                   (f.amount-f.amount_paid-f.waived_amount) AS outstanding_balance,
                   w.requested_by_user_id,w.decided_by_user_id
              FROM app.library_fine_waiver w
              JOIN app.library_fine f ON f.id=w.fine_id AND f.tenant_id=w.tenant_id AND f.institution_id=w.institution_id
              JOIN app.book_circulation c ON c.id=f.circulation_id AND c.tenant_id=f.tenant_id
              JOIN app.library_catalog b ON b.id=c.book_id AND b.tenant_id=c.tenant_id
             WHERE w.tenant_id=? AND w.institution_id=?
             ORDER BY w.requested_at DESC
            """,tenant,institution);
    }

    @Transactional
    public Map<String,Object> reserveBook(UUID tenant,TenantPrincipal p,LibraryController.ReservationRequest r) {
        allow(tenant,p.userAccountId(),"RESERVATION_MANAGE",r.institutionId());
        if((r.borrowerUserId()==null)==(r.borrowerStudentId()==null))
            throw new BusinessRuleViolationException("VALIDATION_FAILED","Choose one borrower: a student or a staff member.");
        UUID borrowerUser; UUID borrowerStudent;
        if(r.borrowerStudentId()!=null) {
            StudentRef student=activeStudent(tenant,r.institutionId(),r.borrowerStudentId());
            borrowerUser=student.userAccountId(); borrowerStudent=student.studentProfileId();
        } else {
            Integer eligible=jdbc.queryForObject("""
                SELECT count(*) FROM app.user_account u
                 WHERE u.tenant_id=? AND u.user_account_id=? AND u.status<>'DEACTIVATED'
                   AND (EXISTS(SELECT 1 FROM app.student_profile s WHERE s.tenant_id=u.tenant_id AND s.institution_id=? AND s.user_account_id=u.user_account_id AND s.status='ACTIVE')
                     OR EXISTS(SELECT 1 FROM app.staff_profile p JOIN app.staff_assignment a ON a.tenant_id=p.tenant_id AND a.staff_profile_id=p.staff_profile_id
                                WHERE p.tenant_id=u.tenant_id AND p.user_account_id=u.user_account_id AND p.employment_status='ACTIVE'
                                  AND a.institution_id=? AND a.status='ACTIVE' AND a.effective_from<=current_date AND (a.effective_to IS NULL OR a.effective_to>=current_date)))
                """,Integer.class,tenant,r.borrowerUserId(),r.institutionId(),r.institutionId());
            if(eligible==null||eligible==0) throw new BusinessRuleViolationException("BORROWER_OUT_OF_SCOPE","Reservation borrower must be an active student or staff member of this institution.");
            borrowerUser=r.borrowerUserId(); borrowerStudent=studentRecordOf(tenant,r.institutionId(),borrowerUser);
        }
        jdbc.queryForObject("SELECT id FROM app.library_catalog WHERE id=? AND tenant_id=? AND institution_id=? FOR UPDATE",UUID.class,r.bookId(),tenant,r.institutionId());
        Long next=jdbc.queryForObject("SELECT COALESCE(max(queue_position),0)+1 FROM app.library_reservation WHERE tenant_id=? AND institution_id=? AND book_id=? AND status='WAITING'",Long.class,tenant,r.institutionId(),r.bookId());
        UUID id=UUID.randomUUID();
        jdbc.update("INSERT INTO app.library_reservation(id,tenant_id,institution_id,book_id,borrower_user_id,queue_position,borrower_student_profile_id) VALUES (?,?,?,?,?,?,?)",id,tenant,r.institutionId(),r.bookId(),borrowerUser,next,borrowerStudent);
        return Map.of("reservationId",id,"queuePosition",next);
    }
    @Transactional
    public Map<String,Object> finePolicy(UUID tenant,TenantPrincipal p,UUID institution) {
        allow(tenant,p.userAccountId(),"LIBRARY_SETTINGS_SET",institution);
        jdbc.update("INSERT INTO app.library_fine_policy(id,tenant_id,institution_id) VALUES (?,?,?) ON CONFLICT(tenant_id,institution_id) DO NOTHING",
                UUID.randomUUID(),tenant,institution);
        return jdbc.queryForMap("SELECT grace_period_days,calculation_mode,daily_amount,day_basis,fine_cap,working_days::text AS working_days,is_placeholder_default FROM app.library_fine_policy WHERE tenant_id=? AND institution_id=?",tenant,institution);
    }
    @Transactional
    public Map<String,Object> updateFinePolicy(UUID tenant,TenantPrincipal p,LibraryController.FinePolicyRequest r) {
        allow(tenant,p.userAccountId(),"LIBRARY_SETTINGS_SET",r.institutionId());
        if(r.gracePeriodDays()<0||r.dailyAmount()==null||r.dailyAmount().signum()<0||r.fineCap()==null||r.fineCap().signum()<0||
           !List.of("FLAT_DAILY_AMOUNT").contains(r.calculationMode())||!List.of("CALENDAR_DAYS","WORKING_DAYS").contains(r.dayBasis())||
           (r.workingDays()==null||r.workingDays().isEmpty()||r.workingDays().stream().anyMatch(d->d<1||d>7)))
            throw new BusinessRuleViolationException("INVALID_FINE_POLICY","Fine policy values are invalid.");
        jdbc.update("UPDATE app.library_fine_policy SET grace_period_days=?,calculation_mode=?,daily_amount=?,day_basis=?,fine_cap=?,working_days=?::jsonb,is_placeholder_default=false,updated_at=now(),updated_by=? WHERE tenant_id=? AND institution_id=?",
          r.gracePeriodDays(),r.calculationMode(),r.dailyAmount(),r.dayBasis(),r.fineCap(),json(r.workingDays()),p.userAccountId(),tenant,r.institutionId());
        return finePolicy(tenant,p,r.institutionId());
    }
    /**
     * Closes a fine at the library. A student fine that is on the fee account is refused while it is unpaid there: it is
     * collected on the fee screens, with a receipt, and LibraryFineSettlement then closes it. Otherwise the student
     * could be asked to pay twice.
     */
    @Transactional
    public Map<String,Object> payFine(UUID tenant,TenantPrincipal p,UUID institution,UUID fine) {
        allow(tenant,p.userAccountId(),"FINE_COLLECT",institution);
        // Lock the fine before looking at the installment: the same order as a waiver and a fee payment.
        UUID open=jdbc.query("SELECT id FROM app.library_fine WHERE id=? AND tenant_id=? AND institution_id=? AND status='OUTSTANDING' FOR UPDATE",
                rs->rs.next()?rs.getObject(1,UUID.class):null,fine,tenant,institution);
        if(open==null) throw new BusinessRuleViolationException("FINE_NOT_OUTSTANDING","Fine not found or already paid.");
        LinkedInstallment installment=linkedFineInstallments(tenant,List.of(fine)).get(fine);
        String feeStatus=installment==null?null:installment.status();
        if("UNPAID".equals(feeStatus))
            throw new BusinessRuleViolationException("LIBRARY_FINE_ON_FEE_ACCOUNT",
                    "This fine is on the student's fee account. Ask the Accountant or School Admin to collect it on the Collect fees page.");
        if("PAID".equals(feeStatus)) {
            // Already paid on the fee screens, for example before fines were closed automatically. No money is taken here.
            jdbc.update("UPDATE app.library_fine SET amount_paid=amount-waived_amount,status='PAID' WHERE id=? AND tenant_id=? AND institution_id=? AND status='OUTSTANDING'",fine,tenant,institution);
            audit.record(AuditEventType.EDIT,null,p.userAccountId().toString(),tenant.toString(),
                    "A library fine was marked paid because its fee installment was already paid on the student fee account. No money was collected at the library.");
            return Map.of("fineId",fine,"status","PAID");
        }
        int changed=jdbc.update("UPDATE app.library_fine SET amount_paid=amount,status='PAID' WHERE id=? AND tenant_id=? AND institution_id=? AND status='OUTSTANDING'",fine,tenant,institution);
        if(changed!=1) throw new BusinessRuleViolationException("FINE_NOT_OUTSTANDING","Fine not found or already paid.");
        return Map.of("fineId",fine,"status","PAID");
    }
    @Transactional(readOnly=true)
    public List<Map<String,Object>> transportRoutes(UUID tenant,TenantPrincipal p,UUID institution) {
        allowAny(tenant,p.userAccountId(),institution,"DRIVER_ROUTE_VIEW","TRANSPORT_MANAGE");
        return jdbc.queryForList("""
          SELECT r.id,r.route_name,r.vehicle_number,r.driver_name,r.driver_phone,r.total_capacity,r.active,
                 r.allocated_seats,r.transport_fee_code
            FROM app.transport_route r
           WHERE r.tenant_id=? AND r.institution_id=? ORDER BY r.route_name
          """,tenant,institution);
    }
    @Transactional(readOnly=true)
    public List<Map<String,Object>> transportStops(UUID tenant,TenantPrincipal p,UUID institution,UUID routeId) {
        allowAny(tenant,p.userAccountId(),institution,"DRIVER_ROUTE_VIEW","TRANSPORT_MANAGE");
        return jdbc.queryForList("""
            SELECT id,route_id,stop_name,pickup_time,drop_time,fee_amount,stop_order
              FROM app.route_stop WHERE tenant_id=? AND institution_id=? AND route_id=?
             ORDER BY stop_order
            """,tenant,institution,routeId);
    }
    @Transactional(readOnly=true)
    public List<Map<String,Object>> transportManifest(UUID tenant,TenantPrincipal p,UUID institution,UUID routeId) {
        allowAny(tenant,p.userAccountId(),institution,"DRIVER_ROUTE_VIEW","TRANSPORT_MANAGE");
        boolean staffAccess=permissions.can(new RbacPrincipal(tenant,p.userAccountId()),
            "TRANSPORT_MANAGE",RbacScope.institution(institution),RbacTarget.NONE).allowed();
        return jdbc.queryForList("""
            SELECT m.route_name,m.vehicle_number,m.driver_name,m.driver_phone,m.total_capacity,m.allocated_seats,
                   m.stop_id,m.stop_order,m.stop_name,m.pickup_time,m.drop_time,m.passenger_user_id,
                   sp.full_name AS student_name,m.pickup_stop_id,m.drop_stop_id,
                   CASE WHEN ? THEN guardian.mobile ELSE NULL END AS parent_phone,
                   m.passenger_student_profile_id,COALESCE(sp.full_name,ua.display_name) AS passenger_name
              FROM app.v_transport_route_manifest m
              -- A student passenger is found by the student record (148), with or without a sign-in account.
              LEFT JOIN app.student_profile sp ON sp.tenant_id=m.tenant_id
                AND sp.institution_id=m.institution_id AND sp.student_profile_id=m.passenger_student_profile_id
              LEFT JOIN app.user_account ua ON ua.tenant_id=m.tenant_id AND ua.user_account_id=m.passenger_user_id
              LEFT JOIN LATERAL (
                SELECT gp.mobile FROM app.student_guardian_link gl
                JOIN app.guardian_profile gp ON gp.tenant_id=gl.tenant_id AND gp.guardian_profile_id=gl.guardian_profile_id
                WHERE gl.tenant_id=sp.tenant_id AND gl.student_profile_id=sp.student_profile_id
                  AND gl.status='ACTIVE' AND gp.mobile_verified_at IS NOT NULL
                ORDER BY gl.is_primary DESC,gl.created_at LIMIT 1
              ) guardian ON true
             WHERE m.tenant_id=? AND m.institution_id=? AND m.route_id=?
             ORDER BY m.stop_order,passenger_name
            """,staffAccess,tenant,institution,routeId);
    }
    @Transactional(readOnly=true)
    public List<Map<String,Object>> transportAllocations(UUID tenant,TenantPrincipal p,UUID institution) {
        allow(tenant,p.userAccountId(),"TRANSPORT_MANAGE",institution);
        return jdbc.queryForList("""
            SELECT a.id,a.route_id,r.route_name,a.stop_id,s.stop_name,a.passenger_user_id,
                   a.status,a.allocated_at,s.fee_amount,r.transport_fee_code,
                   a.passenger_student_profile_id,COALESCE(st.full_name,ua.display_name) AS passenger_name
              FROM app.transport_allocation a
              JOIN app.transport_route r ON r.id=a.route_id AND r.tenant_id=a.tenant_id
              JOIN app.route_stop s ON s.id=a.stop_id AND s.tenant_id=a.tenant_id
              LEFT JOIN app.student_profile st ON st.tenant_id=a.tenant_id AND st.student_profile_id=a.passenger_student_profile_id
              LEFT JOIN app.user_account ua ON ua.tenant_id=a.tenant_id AND ua.user_account_id=a.passenger_user_id
             WHERE a.tenant_id=? AND a.institution_id=?
             ORDER BY a.allocated_at DESC LIMIT 500
            """,tenant,institution);
    }
    @Transactional
    public Map<String,Object> cancelTransportAllocation(UUID tenant,TenantPrincipal p,UUID institution,UUID allocationId) {
        allow(tenant,p.userAccountId(),"TRANSPORT_MANAGE",institution);
        UUID linkedStudent=jdbc.query("SELECT student_profile_id FROM app.transport_fee_link WHERE tenant_id=? AND institution_id=? AND transport_allocation_id=?",
                rs->rs.next()?rs.getObject(1,UUID.class):null,tenant,institution,allocationId);
        boolean creditPosted=false;
        if(linkedStudent!=null) {
            if(feeAccountExtraChargePort==null)
                throw new BusinessRuleViolationException("TRANSPORT_CREDIT_ADAPTER_MISSING",
                        "The transport allocation was not cancelled because its fee reversal credit could not be posted. Next: restore fee-account posting and retry. Contact the institution Accounts office.");
            creditPosted=feeAccountExtraChargePort.postReversalCredit(tenant,"TRANSPORT_STOP",allocationId,allocationId,p.userAccountId());
            if(!creditPosted)
                throw new BusinessRuleViolationException("TRANSPORT_CREDIT_NOT_POSTED",
                        "The transport allocation was not cancelled because its original fee charge could not be found for reversal. Next: reconcile the fee link and retry. Contact the institution Accounts office.");
        }
        int changed=jdbc.update("""
            UPDATE app.transport_allocation SET status='CANCELLED'
             WHERE id=? AND tenant_id=? AND institution_id=? AND status='ACTIVE'
            """,allocationId,tenant,institution);
        if(changed!=1) throw new BusinessRuleViolationException("ALLOCATION_NOT_ACTIVE","Active transport allocation not found.");
        return Map.of("allocationId",allocationId,"status","CANCELLED",
                "feeCreditStatus",linkedStudent==null?"NOT_APPLICABLE":"POSTED",
                "message",creditPosted?"The transport allocation was cancelled as requested. Why: its linked C8 charge was reversed and the unpaid installment was cancelled. Next: review the student fee account and confirm the invoice is closed. Contact the institution Accounts office if the balance is unexpected."
                        :"The transport allocation was cancelled as requested. Why: no fee charge was linked, so no reversal credit was required. Next: review the allocation status. Contact your institution Admin if a fee should have been linked.");
    }
    @Transactional
    public Map<String,Object> cancelTransportRoute(UUID tenant,TenantPrincipal p,UUID institution,UUID routeId) {
        allow(tenant,p.userAccountId(),"TRANSPORT_MANAGE",institution);
        List<UUID> linkedAllocations=jdbc.query("SELECT a.id FROM app.transport_allocation a JOIN app.transport_fee_link l ON l.tenant_id=a.tenant_id AND l.transport_allocation_id=a.id WHERE a.tenant_id=? AND a.institution_id=? AND a.route_id=? AND a.status='ACTIVE' ORDER BY a.id",
                (rs,n)->rs.getObject(1,UUID.class),tenant,institution,routeId);
        if(!linkedAllocations.isEmpty()&&feeAccountExtraChargePort==null)
            throw new BusinessRuleViolationException("TRANSPORT_CREDIT_ADAPTER_MISSING",
                    "The transport route was not cancelled because fee reversal credits could not be posted for its linked student charges. Next: restore fee-account posting and retry. Contact the institution Accounts office.");
        for(UUID allocation:linkedAllocations) {
            boolean posted=feeAccountExtraChargePort.postReversalCredit(tenant,"TRANSPORT_STOP",allocation,allocation,p.userAccountId());
            if(!posted) throw new BusinessRuleViolationException("TRANSPORT_CREDIT_NOT_POSTED",
                    "The transport route was not cancelled because a linked fee charge could not be reversed. Next: reconcile the fee link and retry. Contact the institution Accounts office.");
        }
        int changed=jdbc.update("UPDATE app.transport_route SET active=false WHERE id=? AND tenant_id=? AND institution_id=? AND active=true",routeId,tenant,institution);
        if(changed!=1) throw new BusinessRuleViolationException("ROUTE_NOT_ACTIVE","Active transport route not found.");
        jdbc.update("UPDATE app.transport_allocation SET status='CANCELLED' WHERE route_id=? AND tenant_id=? AND institution_id=? AND status='ACTIVE'",routeId,tenant,institution);
        return Map.of("routeId",routeId,"status","CANCELLED","feeCreditsPosted",linkedAllocations.size(),
                "message",linkedAllocations.isEmpty()?"The transport route was cancelled as requested. Why: no linked fee charges required reversal credits. Next: review the route status. Contact your institution Admin if a fee should have been linked."
                        :"The transport route was cancelled as requested and "+linkedAllocations.size()+" C8 reversal credit(s) were posted. Why: each linked unpaid installment was reversed and cancelled. Next: review the affected student fee accounts and confirm the invoices are closed. Contact the institution Accounts office if a balance is unexpected.");
    }
    @Transactional
    public Map<String,Object> createRoute(UUID tenant,TenantPrincipal p,TransportController.RouteRequest r) {
        allow(tenant,p.userAccountId(),"TRANSPORT_MANAGE",r.institutionId());
        if(r.capacity()<1||r.stops()==null||r.stops().isEmpty()||r.routeName()==null||r.routeName().isBlank()
            ||r.vehicleNumber()==null||r.vehicleNumber().isBlank()||r.driverName()==null||r.driverName().isBlank())
            throw new BusinessRuleViolationException("INVALID_ROUTE","Route, vehicle, driver, capacity and at least one stop are required.");
        if(r.stops().stream().anyMatch(s->s.name()==null||s.name().isBlank()||s.order()<0||s.feeAmount()==null||s.feeAmount().signum()<0)
            ||r.stops().stream().map(TransportController.StopRequest::order).distinct().count()!=r.stops().size())
            throw new BusinessRuleViolationException("INVALID_ROUTE_STOPS","Stops require unique non-negative order, name and non-negative fee.");
        if(r.transportFeeCode()!=null&&!r.transportFeeCode().isBlank()) {
            Integer feeHead=jdbc.queryForObject("SELECT count(*) FROM app.fee_head WHERE tenant_id=? AND fee_head_code=? AND category='TRANSPORT' AND status='ACTIVE'",
                Integer.class,tenant,r.transportFeeCode());
            if(feeHead==null||feeHead==0) throw new BusinessRuleViolationException("TRANSPORT_FEE_HEAD_NOT_FOUND","Choose an active TRANSPORT fee head code.");
        }
        UUID vehicleId=UUID.randomUUID();
        jdbc.update("INSERT INTO app.vehicle(id,tenant_id,institution_id,registration_number,vehicle_type,capacity) VALUES (?,?,?,?,'BUS',?)",
          vehicleId,tenant,r.institutionId(),r.vehicleNumber(),r.capacity());
        UUID id=UUID.randomUUID();
        jdbc.update("INSERT INTO app.transport_route(id,tenant_id,institution_id,route_name,vehicle_id,vehicle_number,driver_name,driver_phone,total_capacity,transport_fee_code) VALUES (?,?,?,?,?,?,?,?,?,?)",
          id,tenant,r.institutionId(),r.routeName(),vehicleId,r.vehicleNumber(),r.driverName(),r.driverPhone(),r.capacity(),r.transportFeeCode());
        for(var s:r.stops()) jdbc.update("INSERT INTO app.route_stop(id,tenant_id,institution_id,route_id,stop_name,pickup_time,drop_time,fee_amount,stop_order,fee_structure_reference) VALUES (?,?,?,?,?,?,?,?,?,?)",
          UUID.randomUUID(),tenant,r.institutionId(),id,s.name(),s.pickupTime(),s.dropTime(),s.feeAmount(),s.order(),s.feeStructureReference());
        return Map.of("routeId",id,"capacity",r.capacity(),"stops",r.stops().size());
    }
    @Transactional
    public Map<String,Object> allocateTransport(UUID tenant,TenantPrincipal p,TransportController.AllocationRequest r) {
        allow(tenant,p.userAccountId(),"TRANSPORT_MANAGE",r.institutionId());
        UUID pickupStopId=r.pickupStopId()==null?r.stopId():r.pickupStopId();
        UUID dropStopId=r.dropStopId()==null?pickupStopId:r.dropStopId();
        if((r.passengerUserId()==null && r.passengerStudentId()==null)||r.routeId()==null||pickupStopId==null||dropStopId==null)
            throw new BusinessRuleViolationException("INVALID_ALLOCATION","Route, pickup stop, drop stop and passenger are required.");
        if(r.passengerUserId()!=null && r.passengerStudentId()!=null)
            throw new BusinessRuleViolationException("INVALID_ALLOCATION","Choose one passenger: a student or a staff member.");
        Integer stopCount=jdbc.queryForObject("""
            SELECT count(*) FROM app.route_stop
             WHERE tenant_id=? AND institution_id=? AND route_id=? AND id IN (?,?)
            """,Integer.class,tenant,r.institutionId(),r.routeId(),pickupStopId,dropStopId);
        int expectedStops=pickupStopId.equals(dropStopId)?1:2;
        if(stopCount==null||stopCount!=expectedStops)
            throw new BusinessRuleViolationException("TRANSPORT_STOP_OUT_OF_ROUTE","Pickup and drop stops must belong to the selected route.");
        UUID passengerUser; UUID passengerStudent;
        if(r.passengerStudentId()!=null) {
            // A student takes a seat by their student record; a sign-in account is optional (148).
            StudentRef student=activeStudent(tenant,r.institutionId(),r.passengerStudentId());
            passengerUser=student.userAccountId(); passengerStudent=student.studentProfileId();
        } else {
            Integer activeUser=jdbc.queryForObject("""
                SELECT count(*) FROM app.user_account u
                 WHERE u.tenant_id=? AND u.user_account_id=? AND u.status<>'DEACTIVATED'
                   AND (EXISTS(SELECT 1 FROM app.student_profile s WHERE s.tenant_id=u.tenant_id AND s.institution_id=? AND s.user_account_id=u.user_account_id AND s.status='ACTIVE')
                     OR EXISTS(SELECT 1 FROM app.staff_profile p JOIN app.staff_assignment a ON a.tenant_id=p.tenant_id AND a.staff_profile_id=p.staff_profile_id
                                WHERE p.tenant_id=u.tenant_id AND p.user_account_id=u.user_account_id AND p.employment_status='ACTIVE'
                                  AND a.institution_id=? AND a.status='ACTIVE' AND a.effective_from<=current_date AND (a.effective_to IS NULL OR a.effective_to>=current_date)))
                """,Integer.class,tenant,r.passengerUserId(),r.institutionId(),r.institutionId());
            if(activeUser==null||activeUser==0) throw new BusinessRuleViolationException("PASSENGER_OUT_OF_SCOPE","Passenger must be an active student or staff member of this institution.");
            passengerUser=r.passengerUserId(); passengerStudent=studentRecordOf(tenant,r.institutionId(),passengerUser);
        }
        if(passengerStudent!=null) {
            Integer seated=jdbc.queryForObject("SELECT count(*) FROM app.transport_allocation WHERE tenant_id=? AND institution_id=? AND passenger_student_profile_id=? AND status='ACTIVE'",
                Integer.class,tenant,r.institutionId(),passengerStudent);
            if(seated!=null&&seated>0) throw new BusinessRuleViolationException("PASSENGER_ALREADY_ALLOCATED",
                "This student already has a seat. Cancel the current seat first, then allocate the new one.");
        }
        Map<String,Object> pickupStop=jdbc.query("""
            SELECT fee_amount,fee_structure_reference FROM app.route_stop
             WHERE tenant_id=? AND institution_id=? AND route_id=? AND id=?
            """,rs->rs.next()?Map.of("feeAmount",rs.getBigDecimal("fee_amount"),
                "feeStructureReference",Objects.toString(rs.getString("fee_structure_reference"),"")):null,
            tenant,r.institutionId(),r.routeId(),pickupStopId);
        if(pickupStop==null) throw new BusinessRuleViolationException("TRANSPORT_PICKUP_STOP_NOT_FOUND",
                "The selected pickup stop is no longer available. Refresh the route and try again.");
        BigDecimal transportFee=(BigDecimal)pickupStop.get("feeAmount");
        String feeReference=(String)pickupStop.get("feeStructureReference");
        if(transportFee!=null&&transportFee.signum()>0&&(feeReference==null||feeReference.isBlank()))
            throw new BusinessRuleViolationException("TRANSPORT_FEE_STRUCTURE_REQUIRED",
                    "Add the fee-structure reference to this pickup stop before allocating a fee-paying student.");
        UUID id=UUID.randomUUID();
        jdbc.update("""
            INSERT INTO app.transport_allocation
              (id,tenant_id,institution_id,route_id,stop_id,pickup_stop_id,drop_stop_id,passenger_user_id,passenger_student_profile_id)
            VALUES (?,?,?,?,?,?,?,?,?)
            """,id,tenant,r.institutionId(),r.routeId(),pickupStopId,pickupStopId,dropStopId,passengerUser,passengerStudent);
        String feePostingStatus="NOT_REQUIRED";
        String message="The passenger was allocated to the route.";
        if(transportFee!=null&&transportFee.signum()>0) {
            UUID studentProfileId=passengerStudent;
            if(studentProfileId==null) {
                feePostingStatus="NOT_APPLICABLE";
                message += " No student fee account was charged because this passenger is not a student.";
            } else if(feeAccountExtraChargePort==null) {
                feePostingStatus="PENDING_C8_ADAPTER";
                message += " The stop fee has not been added to the student's fee account because fee-account posting is not configured. Connect fee-account posting in Settings, or contact EDU 360 support from the Support page.";
            } else {
                feeAccountExtraChargePort.postExtraCharge(tenant,r.institutionId(),
                        studentProfileId,transportFee,feeReference,"TRANSPORT_STOP",id,p.userAccountId());
                feePostingStatus="POSTED";
                message += " The stop fee was added to the student's fee account through the fee-account service.";
            }
        }
        return Map.of("allocationId",id,"status","ACTIVE","feePostingStatus",feePostingStatus,"message",message);
    }
    private String json(Object value) {
        try{return new com.fasterxml.jackson.databind.ObjectMapper().writeValueAsString(value);}
        catch(Exception e){throw new IllegalArgumentException("Unable to encode JSON",e);}
    }
}

@org.springframework.stereotype.Component
class LibraryFineWaiverApprovalOutcomeHandler implements com.edu360.api.approval.ApprovalOutcomeHandler {
    private final JdbcTemplate jdbc;
    private final AuditLogService audit;
    private final CampusOperationsService.FeeAccountExtraChargePort feeAccountExtraChargePort;
    LibraryFineWaiverApprovalOutcomeHandler(JdbcTemplate jdbc,AuditLogService audit,
            CampusOperationsService.FeeAccountExtraChargePort feeAccountExtraChargePort) {
        this.jdbc=jdbc; this.audit=audit; this.feeAccountExtraChargePort=feeAccountExtraChargePort;
    }
    @Override
    public boolean supports(com.edu360.api.approval.ApprovalRequest request) {
        return "LIBRARY_FINE_WAIVER".equalsIgnoreCase(request.getProcessCode())
            && "LIBRARY_FINE_WAIVER".equalsIgnoreCase(request.getSubjectType());
    }
    @Override
    @Transactional
    public void apply(UUID tenant,com.edu360.api.approval.ApprovalRequest request,boolean approved,UUID actor) {
        UUID waiverId=request.getSubjectId();
        Map<String,Object> waiver=jdbc.query("""
            SELECT institution_id,fine_id,requested_by_user_id,status
              FROM app.library_fine_waiver WHERE tenant_id=? AND approval_request_id=? AND id=? FOR UPDATE
            """,rs->rs.next()?Map.of("institutionId",rs.getObject("institution_id",UUID.class),
                "fineId",rs.getObject("fine_id",UUID.class),"requestedBy",rs.getObject("requested_by_user_id",UUID.class),
                "status",rs.getString("status")):null,tenant,request.getId().getApprovalRequestId(),waiverId);
        if(waiver==null||!"PENDING".equals(waiver.get("status")))
            throw new BusinessRuleViolationException("LIBRARY_FINE_WAIVER_NOT_PENDING","This fine waiver is no longer awaiting approval.");
        if(actor.equals(waiver.get("requestedBy")))
            throw new BusinessRuleViolationException("LIBRARY_FINE_WAIVER_SELF_APPROVAL","The requester cannot approve their own library fine waiver.");
        UUID institution=(UUID)waiver.get("institutionId"),fineId=(UUID)waiver.get("fineId");
        String approvalRemark=jdbc.query("""
            SELECT remark FROM app.approval_step
             WHERE tenant_id=? AND approval_request_id=? AND acted_by_user_id=?
             ORDER BY step_no DESC LIMIT 1
            """,rs->rs.next()?rs.getString(1):null,tenant,request.getId().getApprovalRequestId(),actor);
        String decisionReason=approvalRemark==null||approvalRemark.isBlank()
            ?(approved?"Approved through the PO-T04 fee concession approval action.":"Rejected through the approval inbox.")
            :approvalRemark.trim();
        String creditOutcome="No fee credit was posted because the waiver was rejected. Next: review the decision reason. Contact the institution Accounts office if the decision is incorrect.";
        if(approved) {
            Map<String,Object> fine=jdbc.query("""
                SELECT f.amount,f.amount_paid,f.waived_amount,c.borrower_role
                  FROM app.library_fine f
                  JOIN app.book_circulation c
                    ON c.tenant_id=f.tenant_id AND c.institution_id=f.institution_id AND c.id=f.circulation_id
                 WHERE f.id=? AND f.tenant_id=? AND f.institution_id=? FOR UPDATE OF f
                """,rs->rs.next()?Map.of("amount",rs.getBigDecimal(1),"paid",rs.getBigDecimal(2),
                    "waived",rs.getBigDecimal(3),"borrowerRole",rs.getString(4)):null,
                fineId,tenant,institution);
            if(fine==null) throw new com.edu360.api.exception.ResourceNotFoundException("Library fine not found.");
            BigDecimal balance=((BigDecimal)fine.get("amount")).subtract((BigDecimal)fine.get("paid")).subtract((BigDecimal)fine.get("waived"));
            if(balance.signum()<=0) throw new BusinessRuleViolationException("LIBRARY_FINE_NOT_OUTSTANDING","The library fine no longer has an outstanding balance.");
            String borrowerRole=String.valueOf(fine.get("borrowerRole"));
            if("STUDENT".equalsIgnoreCase(borrowerRole)) {
                if(((BigDecimal)fine.get("paid")).signum()>0) {
                    throw new BusinessRuleViolationException("LIBRARY_FINE_PAID_AMOUNT",
                            "The library fine waiver was not approved because a payment has already been applied and the current C8 reversal path only cancels unpaid source installments. Next: ask Finance to approve the refund or account-credit treatment, then retry. Contact the institution Accounts office.");
                }
                if(feeAccountExtraChargePort!=null
                        && feeAccountExtraChargePort.linkedInstallments(tenant,"LIBRARY_FINE",List.of(fineId)).isEmpty()) {
                    // The fine never reached the fee account (UD-43), so there is no fee charge to take back.
                    creditOutcome="No fee credit was needed because this fine was never added to the student's fee account. The fine is waived in the library register.";
                } else {
                if(feeAccountExtraChargePort==null || !feeAccountExtraChargePort.postReversalCredit(
                        tenant,"LIBRARY_FINE",fineId,waiverId,actor)) {
                    throw new BusinessRuleViolationException("LIBRARY_FINE_CREDIT_NOT_POSTED",
                            "The library fine waiver was not approved because its fee reversal credit could not be posted. Next: reconcile the original fee charge and fee-account service, then retry approval. Contact the institution Accounts office.");
                }
                creditOutcome="The linked student C8 reversal credit was posted. Why: the approved waiver reversed the original unpaid fee charge. Next: review the student fee account and confirm the invoice is cancelled. Contact the institution Accounts office if the balance is unexpected.";
                }
            } else if("STAFF".equalsIgnoreCase(borrowerRole)) {
                creditOutcome="No student fee credit was required because the borrower is staff. Next: review the waiver decision. Contact the institution Accounts office if the account should be linked.";
            } else {
                throw new BusinessRuleViolationException("LIBRARY_FINE_BORROWER_UNKNOWN",
                        "The library fine waiver was not approved because its borrower type could not be confirmed. Next: reconcile the circulation record. Contact the institution Admin.");
            }
            jdbc.update("UPDATE app.library_fine SET waived_amount=waived_amount+? WHERE id=? AND tenant_id=? AND institution_id=?",
                balance,fineId,tenant,institution);
        }
        int maxReasonLength=Math.max(0,1000-creditOutcome.length()-1);
        String baseReason=decisionReason.length()>maxReasonLength
                ?decisionReason.substring(0,maxReasonLength).trim():decisionReason;
        String finalDecisionReason=(baseReason+" "+creditOutcome).trim();
        jdbc.update("""
            UPDATE app.library_fine_waiver SET status=?,decided_by_user_id=?,decided_at=now(),decision_reason=?
             WHERE id=? AND tenant_id=? AND institution_id=? AND status='PENDING'
            """,approved?"APPROVED":"REJECTED",actor,finalDecisionReason,waiverId,tenant,institution);
        audit.record(AuditEventType.APPROVAL,null,actor.toString(),tenant.toString(),
            approved?"Library fine waiver approved. "+creditOutcome:"Library fine waiver rejected. "+creditOutcome);
    }
}

