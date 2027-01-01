package com.edu360.api.community;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.edu360.api.audit.AuditEntry;
import com.edu360.api.audit.AuditEventType;
import com.edu360.api.audit.AuditLogService;
import com.edu360.api.exception.BusinessRuleViolationException;
import com.edu360.api.exception.ResourceNotFoundException;
import com.edu360.api.exception.UnauthorizedException;
import com.edu360.api.institution.AcademicCalendarEvent;
import com.edu360.api.institution.AcademicCalendarEventRepository;
import com.edu360.api.rbac.PermissionEvaluatorService;
import com.edu360.api.rbac.RbacPrincipal;
import com.edu360.api.rbac.RbacScope;
import com.edu360.api.rbac.RbacTarget;
import com.edu360.api.tenant.TenantContext;

/** Transactional C18 community and event use cases. Every audience decision is server-resolved. */
@Service
public class CommunityService {
    public record PostCommand(UUID institutionId, String text, String audienceKind, UUID audienceTargetId,
            List<UUID> fileIds, List<UUID> studentTags, boolean direct, boolean photoConsentDeclaration) {}
    public record EventCommand(UUID institutionId, String title, String description, Instant startsAt,
            Instant endsAt, String place, String audienceKind, UUID audienceTargetId,
            Integer capacity, java.math.BigDecimal feeAmount, Map<String,Object> registrationForm) {}

    private final JdbcTemplate jdbc;
    private final CommunityAudienceResolver audiences;
    private final PermissionEvaluatorService permissions;
    private final AuditLogService audit;
    private final AcademicCalendarEventRepository calendar;
    @org.springframework.beans.factory.annotation.Autowired(required=false)
    private CommunityMessagePort messages;

    public CommunityService(JdbcTemplate jdbc, CommunityAudienceResolver audiences,
            PermissionEvaluatorService permissions, AuditLogService audit,
            AcademicCalendarEventRepository calendar) {
        this.jdbc=jdbc; this.audiences=audiences; this.permissions=permissions; this.audit=audit; this.calendar=calendar;
    }

    private void authorize(RbacPrincipal p, UUID institution, String action, UUID record) {
        permissions.authorize(p, action, RbacScope.institution(institution),
                record == null ? RbacTarget.NONE : RbacTarget.of(record));
    }

    private void requireInstitution(RbacPrincipal p, UUID institution) {
        if (institution == null || !p.tenantId().equals(TenantContext.currentTenantId())
                || (!TenantContext.currentInstitutionIds().contains(institution)
                    && !"ALL".equalsIgnoreCase(TenantContext.currentInstitutionScope()))) {
            throw new ResourceNotFoundException("The requested institution is unavailable because it is outside your current access scope. Next: choose an institution assigned to your role. Contact your Admin if this seems incorrect.");
        }
        Integer count=jdbc.queryForObject("select count(*) from app.institution where tenant_id=? and institution_id=? and status='ACTIVE'",
                Integer.class,p.tenantId(),institution);
        if(count==null||count==0) throw new ResourceNotFoundException("The institution is unavailable because it is inactive or outside your access scope. Next: choose an active assigned institution. Contact your Admin if it should be available.");
    }

    private void requireAudience(UUID tenant, UUID institution, String kind, UUID target) {
        Set<String> allowed=Set.of("INSTITUTION","CLASS","SECTION","DEPARTMENT","PROGRAM","SEMESTER","STAFF","PARENTS");
        if(kind==null||!allowed.contains(kind)||(("INSTITUTION".equals(kind)||"STAFF".equals(kind)||"PARENTS".equals(kind))!=(target==null)))
            throw new IllegalArgumentException("The audience was not accepted because it is not valid for this institution. Next: choose one of the listed audiences. Contact your Admin if the list is incorrect.");
        if(target!=null){
            String table=switch(kind){case "CLASS"->"school_class";case "SECTION"->"section";case "DEPARTMENT"->"department";case "PROGRAM"->"program";case "SEMESTER"->"semester";default->null;};
            if(table==null) throw new IllegalArgumentException("The audience was not accepted because its type is unsupported. Next: choose a listed audience type. Contact your Admin if the list is incorrect.");
            Integer count=jdbc.queryForObject("select count(*) from app."+table+" where tenant_id=? and institution_id=? and "+kind.toLowerCase()+"_id=?",
                    Integer.class,tenant,institution,target);
            if(count==null||count==0) throw new ResourceNotFoundException("The audience was not accepted because it does not belong to this institution. Next: choose a target from the current audience list. Contact your Admin if the structure is incorrect.");
        }
    }

    @Transactional(readOnly=true)
    public List<Map<String,Object>> studentTagCandidates(RbacPrincipal p,UUID institution,
            String audienceKind,UUID audienceTargetId) {
        RbacScope scope=RbacScope.institution(institution);
        boolean canPost=permissions.can(p,"COMMUNITY_POST_DIRECT",scope,RbacTarget.NONE).allowed()
                ||permissions.can(p,"COMMUNITY_POST_SUBMIT",scope,RbacTarget.NONE).allowed();
        if(!canPost) throw new UnauthorizedException("Student tags were not shown because your role cannot create a Community post. Next: use a permitted role or ask your institution Admin to review the assignment.");
        return resolveStudentTagCandidates(p,institution,audienceKind,audienceTargetId,"COMMUNITY");
    }

    @Transactional(readOnly=true)
    public List<Map<String,Object>> eventStudentTagCandidates(RbacPrincipal p,UUID institution,UUID event) {
        authorizeEventManager(p,institution,event);
        List<Map<String,Object>> rows=jdbc.queryForList(
                "select audience_kind,audience_target_id from app.event where tenant_id=? and institution_id=? and community_event_id=? and status in('APPROVED','COMPLETED')",
                p.tenantId(),institution,event);
        if(rows.isEmpty()) throw new ResourceNotFoundException("The event is unavailable for student tagging. Next: choose an approved or completed event. Contact your institution Admin if the event should be visible.");
        return resolveStudentTagCandidates(p,institution,String.valueOf(rows.get(0).get("audience_kind")),
                (UUID)rows.get(0).get("audience_target_id"),"EVENT_GALLERY");
    }

    private List<Map<String,Object>> resolveStudentTagCandidates(RbacPrincipal p,UUID institution,
            String audienceKind,UUID audienceTargetId,String consentScope) {
        requireInstitution(p,institution);
        audiences.resolve(p,institution);
        requireAudience(p.tenantId(),institution,audienceKind,audienceTargetId);
        if(!Set.of("INSTITUTION","STAFF","PARENTS").contains(audienceKind)
                && !audiences.canSee(p,institution,audienceKind,audienceTargetId))
            throw new UnauthorizedException("Student tags were not shown because the selected audience is outside your current role scope. Next: choose an assigned audience. Contact your institution Admin if the assignment is incorrect.");
        if(!Set.of("COMMUNITY","EVENT_GALLERY").contains(consentScope))
            throw new IllegalArgumentException("The photo-consent scope is invalid. Contact your institution Admin.");

        String audiencePredicate=switch(audienceKind) {
            case "INSTITUTION" -> "";
            case "STAFF" -> " AND 1=0";
            case "PARENTS" -> """
                 AND EXISTS(SELECT 1 FROM app.student_guardian_link gl
                              WHERE gl.tenant_id=sp.tenant_id AND gl.student_profile_id=sp.student_profile_id
                                AND gl.status='ACTIVE')
                """;
            case "CLASS" -> " AND sec.class_id=?";
            case "SECTION" -> " AND e.section_id=?";
            case "DEPARTMENT" -> " AND pr.department_id=?";
            case "PROGRAM" -> " AND pr.program_id=?";
            case "SEMESTER" -> " AND sem.semester_id=?";
            default -> throw new IllegalArgumentException("Choose a supported student audience.");
        };
        String sql="""
            SELECT sp.student_profile_id,
                   split_part(btrim(sp.full_name),' ',1) AS first_name,
                   CASE WHEN inst.institution_type='SCHOOL'
                        THEN COALESCE(concat_ws(' · ',sc.class_name,sec.section_name),'')
                        ELSE COALESCE(concat_ws(' · ',pr.program_name,sem.label),pr.program_name,sem.label,'')
                   END AS class_name,
                   app.fn_community_has_photo_consent(sp.tenant_id,sp.institution_id,sp.student_profile_id,?) AS photo_consent
              FROM app.student_profile sp
              JOIN app.institution inst ON inst.tenant_id=sp.tenant_id AND inst.institution_id=sp.institution_id
              JOIN app.student_enrollment e ON e.tenant_id=sp.tenant_id
                AND e.student_profile_id=sp.student_profile_id AND e.institution_id=sp.institution_id
              JOIN app.section sec ON sec.tenant_id=e.tenant_id AND sec.institution_id=e.institution_id
                AND sec.section_id=e.section_id
              LEFT JOIN app.school_class sc ON sc.tenant_id=sec.tenant_id
                AND sc.institution_id=sec.institution_id AND sc.class_id=sec.class_id
              LEFT JOIN app.semester sem ON sem.tenant_id=sec.tenant_id
                AND sem.institution_id=sec.institution_id AND sem.semester_id=sec.semester_id
              LEFT JOIN app.program_year py ON py.tenant_id=sem.tenant_id
                AND py.institution_id=sem.institution_id AND py.program_year_id=sem.program_year_id
              LEFT JOIN app.program pr ON pr.tenant_id=py.tenant_id
                AND pr.institution_id=py.institution_id AND pr.program_id=py.program_id
             WHERE sp.tenant_id=? AND sp.institution_id=? AND sp.status='ACTIVE'
               AND e.outcome='IN_PROGRESS' AND e.started_on<=current_date
               AND (e.ended_on IS NULL OR e.ended_on>=current_date)
            """+audiencePredicate+"""
             ORDER BY first_name,class_name
             LIMIT 500
            """;
        List<Object> params=new ArrayList<>();
        params.add(consentScope);params.add(p.tenantId());params.add(institution);
        if(Set.of("CLASS","SECTION","DEPARTMENT","PROGRAM","SEMESTER").contains(audienceKind))
            params.add(audienceTargetId);
        String activeRole=TenantContext.currentActiveRoleCode();
        if(Set.of("PARENT_SCHOOL","PARENT_COLLEGE").contains(activeRole==null?"":activeRole)) {
            sql=sql.replace("ORDER BY first_name,class_name", """
                AND EXISTS(SELECT 1 FROM app.student_guardian_link own_link
                  JOIN app.guardian_profile own_guardian ON own_guardian.tenant_id=own_link.tenant_id
                    AND own_guardian.guardian_profile_id=own_link.guardian_profile_id
                 WHERE own_link.tenant_id=sp.tenant_id AND own_link.student_profile_id=sp.student_profile_id
                   AND own_link.status='ACTIVE' AND own_guardian.user_account_id=?)
                ORDER BY first_name,class_name
                """);
            params.add(p.userAccountId());
        }
        return jdbc.queryForList(sql,params.toArray());
    }

    private void requireStudentTagConsent(RbacPrincipal p,UUID institution,String audienceKind,
            UUID audienceTargetId,UUID student,String consentScope) {
        if(student==null) throw new BusinessRuleViolationException("COMMUNITY_STUDENT_TAG_INVALID",
                "The student tag was not saved because the student reference is missing. Next: choose a student from the audience picker. Contact your institution Admin if the list is incorrect.");
        Map<String,Object> candidate=resolveStudentTagCandidates(p,institution,audienceKind,audienceTargetId,consentScope)
                .stream().filter(row->student.equals(row.get("student_profile_id"))).findFirst().orElse(null);
        if(candidate==null) throw new BusinessRuleViolationException("COMMUNITY_STUDENT_TAG_OUT_OF_AUDIENCE",
                "The student tag was not saved because the student is outside the post or event audience. Next: choose a student from the current audience picker. Contact your institution Admin if the audience is incorrect.");
        if(!Boolean.TRUE.equals(candidate.get("photo_consent")))
            throw new BusinessRuleViolationException("CHILD_PHOTO_CONSENT_REQUIRED",
                    "The student tag was blocked because current guardian photo consent is missing. Next: ask a linked guardian to grant consent or remove the tag. Contact your institution Admin if the guardian link is incorrect.");
    }

    @Transactional(readOnly=true)
    public List<Map<String,Object>> linkedChildrenPhotoConsent(RbacPrincipal p,UUID institution){
        String role=TenantContext.currentActiveRoleCode();
        if(role==null||!Set.of("PARENT_SCHOOL","PARENT_COLLEGE").contains(role))
            throw new UnauthorizedException("Photo consent was not shown because this account is not an active linked parent or guardian. Next: sign in with the linked guardian account or ask the institution Admin to correct the link.");
        requireInstitution(p,institution);
        return jdbc.queryForList("select sp.student_profile_id,sp.full_name,"+
                "app.fn_community_has_photo_consent(sp.tenant_id,sp.institution_id,sp.student_profile_id,'COMMUNITY') AS photo_consent "+
                "from app.guardian_profile gp join app.student_guardian_link gl on gl.tenant_id=gp.tenant_id and gl.guardian_profile_id=gp.guardian_profile_id "+
                "join app.student_profile sp on sp.tenant_id=gl.tenant_id and sp.student_profile_id=gl.student_profile_id "+
                "where gp.tenant_id=? and gp.user_account_id=? and gl.status='ACTIVE' and sp.institution_id=? and sp.status='ACTIVE' order by sp.full_name",
                p.tenantId(),p.userAccountId(),institution);
    }

    @Transactional
    public void recordPhotoConsent(RbacPrincipal p,UUID institution,UUID student,String scope,String status,String reason){
        String role=TenantContext.currentActiveRoleCode();
        if(role==null||!Set.of("PARENT_SCHOOL","PARENT_COLLEGE").contains(role))
            throw new UnauthorizedException("Photo consent was not changed because this account is not an active linked parent or guardian. Next: use the linked guardian account or ask the institution Admin to correct the link.");
        requireInstitution(p,institution);
        if(!Set.of("COMMUNITY","EVENT_GALLERY").contains(scope)||!Set.of("GRANTED","WITHDRAWN").contains(status))
            throw new IllegalArgumentException("Photo consent was not recorded because the scope or decision is invalid. Next: choose Community or Event gallery and Grant or Withdraw. Contact your Admin if the linked-child record is incorrect.");
        if("WITHDRAWN".equals(status)&&(reason==null||reason.isBlank()))
            throw new IllegalArgumentException("Photo consent was not withdrawn because a reason is required. Next: enter the guardian's reason and retry. Contact your Admin if the linked-child record is incorrect.");
        jdbc.update("insert into app.community_photo_consent_event(tenant_id,consent_event_id,institution_id,student_profile_id,consent_giver_user_id,consent_status,consent_scope,recorded_by_user_id,reason) values(?,?,?,?,?,?,?,?,?)",
                p.tenantId(),UUID.randomUUID(),institution,student,p.userAccountId(),status,scope,p.userAccountId(),reason);
    }

    @Transactional
    public Map<String,Object> createPost(RbacPrincipal p, PostCommand command) {
        requireInstitution(p,command.institutionId());
        audiences.resolve(p,command.institutionId());
        String action=command.direct()?"COMMUNITY_POST_DIRECT":"COMMUNITY_POST_SUBMIT";
        authorize(p,command.institutionId(),action,null);
        requireAudience(p.tenantId(),command.institutionId(),command.audienceKind(),command.audienceTargetId());
        if(!Set.of("INSTITUTION","STAFF","PARENTS").contains(command.audienceKind())
                && !audiences.canSee(p,command.institutionId(),command.audienceKind(),command.audienceTargetId()))
            throw new UnauthorizedException("Your current role is not assigned to that class, section, department, program or semester. Choose an assigned audience or contact your Admin.");
        if(command.text()==null||command.text().isBlank()||command.text().length()>5000)
            throw new IllegalArgumentException("The post was not created because its text is empty or exceeds 5,000 characters. Next: enter post text within the limit. Contact your Admin if the limit appears incorrect.");
        int photoFileCount=0;
        if(command.fileIds()!=null) for(UUID fileId:command.fileIds()){
            if(fileId==null) throw new IllegalArgumentException("The attachment was not added because its file reference is invalid. Next: upload the file again through Community. Contact your Admin if the upload still fails.");
            List<String> contentTypes=jdbc.queryForList("select content_type from app.file_object where tenant_id=? and institution_id=? and file_id=? and purpose='COMMUNITY_MEDIA' and status='ACTIVE'",
                    String.class,p.tenantId(),command.institutionId(),fileId);
            if(contentTypes.isEmpty()) throw new IllegalArgumentException("The attachment was not added because it is not available in this institution. Next: upload it again through Community. Contact your Admin if the file should be available.");
            if(contentTypes.get(0)!=null&&contentTypes.get(0).toLowerCase(java.util.Locale.ROOT).startsWith("image/")) photoFileCount++;
        }
        if(photoFileCount>0&&!command.photoConsentDeclaration())
            throw new BusinessRuleViolationException("PHOTO_DECLARATION_REQUIRED","The post was not created because an image is attached without the required photo declaration. Next: remove the images or confirm every child has consent, or none is identifiable. Contact your institution Admin if you need help.");
        UUID id=UUID.randomUUID(); Instant now=Instant.now();
        String status=command.direct()?"PUBLISHED":"PENDING_APPROVAL";
        UUID approvalId=command.direct()?null:createApproval(p,command.institutionId(),"COMMUNITY_POST","COMMUNITY_POST",id);
        jdbc.update("insert into app.community_post(tenant_id,community_post_id,institution_id,author_user_id,post_kind,body,post_text,publish_path,status,approval_request_id,audience_kind,audience_target_id,submitted_at,published_at,created_by,updated_by) values(?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)",
                p.tenantId(),id,command.institutionId(),p.userAccountId(),"ANNOUNCEMENT",command.text().trim(),command.text().trim(),
                command.direct()?"DIRECT":"APPROVAL",status,approvalId,command.audienceKind(),command.audienceTargetId(),
                command.direct()?null:com.edu360.api.time.SqlTime.utc(now),command.direct()?com.edu360.api.time.SqlTime.utc(now):null,p.userAccountId(),p.userAccountId());
        if(photoFileCount>0&&command.photoConsentDeclaration()){
            audit.record(new AuditEntry(AuditEventType.CREATE,action,"COMMUNITY_PHOTO_DECLARATION",id,command.institutionId(),
                    null,Map.of("confirmed",true,"photo_consent_declaration",true,"photo_file_count",photoFileCount,
                    "actor",p.userAccountId().toString(),"recorded_at",now.toString()),1,"P","SUCCESS"));
        }
        if(command.fileIds()!=null) for(UUID file:command.fileIds()){
            if(file==null) throw new IllegalArgumentException("The attachment was not added because the file reference is invalid. Next: upload the file again through Community. Contact your Admin if the upload still fails.");
            jdbc.update("insert into app.community_post_attachment(tenant_id,community_post_attachment_id,community_post_id,institution_id,file_id,created_by) values(?,?,?,?,?,?)",
                    p.tenantId(),UUID.randomUUID(),id,command.institutionId(),file,p.userAccountId());
        }
        if(command.studentTags()!=null) {
            if(new HashSet<>(command.studentTags()).size()!=command.studentTags().size())
                throw new BusinessRuleViolationException("COMMUNITY_STUDENT_TAG_DUPLICATE","The same student was selected more than once. Next: remove duplicate tags and retry.");
            for(UUID student:command.studentTags()) {
                requireStudentTagConsent(p,command.institutionId(),command.audienceKind(),command.audienceTargetId(),student,"COMMUNITY");
                jdbc.update("insert into app.community_post_student_tag(tenant_id,community_post_student_tag_id,community_post_id,institution_id,student_profile_id,created_by) values(?,?,?,?,?,?)",
                        p.tenantId(),UUID.randomUUID(),id,command.institutionId(),student,p.userAccountId());
            }
        }
        return Map.of("postId",id,"status",status,"message",command.direct()?"Your post is published because your role permits direct publishing. Next: review it in the selected audience feed. Contact your institution Admin if the audience or visibility is incorrect.":"Your post was submitted because your role requires approval before publishing. Next: wait for the approval decision; it will appear to the selected audience after approval. Contact your institution Admin if the decision is delayed.");
    }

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

    /** Standalone-school approval chain (decision TPA-16). Optional so existing construction is unchanged. */
    @org.springframework.beans.factory.annotation.Autowired(required=false)
    public void setStandaloneSchoolApprovals(com.edu360.api.approval.StandaloneSchoolApprovals approvals){this.standaloneApprovals=approvals;}

    private UUID createApproval(RbacPrincipal p, UUID institution, String process, String subjectType, UUID subject) {
        String role=TenantContext.currentActiveRoleCode();
        if(role==null||role.isBlank()) throw new UnauthorizedException("The item was not submitted because no active role is selected. Next: select an active role and retry. Contact your Admin if no role is available.");
        List<String> standaloneRoles=ladderStepRoles(p.tenantId(),institution,
                        com.edu360.api.approval.StandaloneSchoolApprovalChain.Kind.PRINCIPAL,role);
        if(standaloneRoles!=null) {
            // Standalone school (TPA-16): Principal, or Management when the Principal posts.
            UUID standaloneRequest=UUID.randomUUID();
            jdbc.update("insert into app.approval_request(tenant_id,approval_request_id,institution_id,process_code,subject_type,subject_id,requested_by_user_id,requester_active_role,status,current_step_no,created_by,updated_by) values(?,?,?,?,?,?,?,?, 'PENDING',1,?,?)",
                    p.tenantId(),standaloneRequest,institution,process,subjectType,subject,p.userAccountId(),role,p.userAccountId(),p.userAccountId());
            insertLadderSteps(p.tenantId(),standaloneRequest,standaloneRoles,p.userAccountId(),
                    java.time.OffsetDateTime.now(java.time.ZoneOffset.UTC));
            return standaloneRequest;
        }
        List<Map<String,Object>> steps=jdbc.queryForList("select step_no,action_code,approver_rule from ref.approval_chain_step where process_code=? order by step_no",process);
        if(steps.isEmpty()) throw new BusinessRuleViolationException("APPROVAL_CHAIN_UNAVAILABLE","The approval route is not configured. Contact your Admin; the item has not been submitted.");
        UUID request=UUID.randomUUID(); Instant now=Instant.now();
        jdbc.update("insert into app.approval_request(tenant_id,approval_request_id,institution_id,process_code,subject_type,subject_id,requested_by_user_id,requester_active_role,status,current_step_no,created_by,updated_by) values(?,?,?,?,?,?,?,?, 'PENDING',1,?,?)",
                p.tenantId(),request,institution,process,subjectType,subject,p.userAccountId(),role,p.userAccountId(),p.userAccountId());
        for(Map<String,Object> step:steps){
            String approver=String.valueOf(step.get("approver_rule"));
            String institutionType=jdbc.queryForObject("select institution_type from app.institution where tenant_id=? and institution_id=?",String.class,p.tenantId(),institution);
            String approverRole=approver.toUpperCase().contains("PRINCIPAL")
                    ?("SCHOOL".equals(institutionType)?"SCHOOL_PRINCIPAL":"PRINCIPAL_COLLEGE")
                    :approver.replaceAll("[^A-Za-z0-9_ ]","");
            jdbc.update("insert into app.approval_step(tenant_id,approval_step_id,approval_request_id,step_no,approver_role_code,decision,created_by,updated_by) values(?,?,?,?,?,'PENDING',?,?)",
                    p.tenantId(),UUID.randomUUID(),request,((Number)step.get("step_no")).shortValue(),approverRole,p.userAccountId(),p.userAccountId());
        }
        return request;
    }

    private String audiencePredicate(List<CommunityAudienceResolver.Audience> membership,String alias,List<Object> parameters){
        if(membership.isEmpty()) return "1=0";
        List<String> predicates=new ArrayList<>();
        for(CommunityAudienceResolver.Audience audience:membership){
            if(audience.targetId()==null){
                predicates.add("("+alias+".audience_kind=? AND "+alias+".audience_target_id IS NULL)");
                parameters.add(audience.kind());
            }else{
                predicates.add("("+alias+".audience_kind=? AND "+alias+".audience_target_id=?)");
                parameters.add(audience.kind());parameters.add(audience.targetId());
            }
        }
        return String.join(" OR ",predicates);
    }

    @Transactional(readOnly=true)
    public List<Map<String,Object>> feed(RbacPrincipal p, UUID institution) {
        requireInstitution(p,institution);
        List<CommunityAudienceResolver.Audience> membership=audiences.resolve(p,institution);
        List<Object> parameters=new ArrayList<>(List.of(p.tenantId(),institution));
        String predicate=audiencePredicate(membership,"p",parameters);
        parameters.add(200);
        return jdbc.queryForList("select p.community_post_id,p.author_user_id,p.post_text,p.status,p.audience_kind,p.audience_target_id,p.published_at,p.created_at,p.is_pinned,"+
                "(select count(*) from app.community_post_reaction r where r.tenant_id=p.tenant_id and r.community_post_id=p.community_post_id) as likes,"+
                "(select count(*) from app.community_comment c where c.tenant_id=p.tenant_id and c.community_post_id=p.community_post_id and c.status='VISIBLE') as comments, "+
                "coalesce((select jsonb_agg(jsonb_build_object('file_id',a.file_id,'original_filename',f.original_filename,'content_type',f.content_type)) from app.community_post_attachment a join app.file_object f on f.tenant_id=a.tenant_id and f.file_id=a.file_id where a.tenant_id=p.tenant_id and a.community_post_id=p.community_post_id and f.scan_status='CLEAN' and f.status='ACTIVE' and not exists(select 1 from app.community_post_student_tag t where t.tenant_id=p.tenant_id and t.community_post_id=p.community_post_id and not app.fn_community_has_photo_consent(t.tenant_id,p.institution_id,t.student_profile_id,'COMMUNITY'))),'[]'::jsonb) as attachments "+
                "from app.community_post p where p.tenant_id=? and p.institution_id=? and p.status='PUBLISHED' and ("+predicate+") "+
                "order by p.is_pinned desc,p.published_at desc limit ?",parameters.toArray());
    }

    @Transactional
    public void pin(RbacPrincipal p, UUID institution, UUID post, boolean pinned, String reason) {
        UUID author=jdbc.query("select author_user_id from app.community_post where tenant_id=? and institution_id=? and community_post_id=?",
                rs->rs.next()?rs.getObject(1,UUID.class):null,p.tenantId(),institution,post);
        if(author==null) throw new ResourceNotFoundException("The post was not available because it may have been removed from the feed or is outside your institution. Next: refresh the feed and choose an available post. Contact your Admin if it should be visible.");
        permissions.authorize(p,"COMMUNITY_POST_APPROVE",RbacScope.institution(institution),RbacTarget.of(author));
        if(reason==null||reason.isBlank()) throw new IllegalArgumentException("The post pin state was not changed because a reason is required. Next: enter a reason and retry. Contact your institution Admin if you lack approval access.");
        int changed=jdbc.update("update app.community_post set is_pinned=?,pinned_by_user_id=?,pinned_at=?,pin_reason=?,updated_by=?,row_version=row_version+1 where tenant_id=? and institution_id=? and community_post_id=? and status='PUBLISHED'",
                pinned,pinned?p.userAccountId():null,pinned?com.edu360.api.time.SqlTime.nowUtc():null,reason,p.userAccountId(),p.tenantId(),institution,post);
        if(changed==0) throw new ResourceNotFoundException("The pin change was not saved because the post is no longer published or available. Next: refresh the feed and retry on a published post. Contact your Admin if the post should be available.");
    }

    @Transactional
    public void like(RbacPrincipal p, UUID institution, UUID post) {
        authorize(p,institution,"COMMUNITY_LIKE_COMMENT",post);
        if(!visiblePost(p,institution,post)) throw new ResourceNotFoundException("The post is not available because it is outside your permitted audience or is no longer published. Next: choose a post shown in your feed. Contact your institution Admin if it should be visible.");
        jdbc.update("insert into app.community_post_reaction(tenant_id,community_post_reaction_id,community_post_id,institution_id,user_id) values(?,?,?,?,?) on conflict(tenant_id,community_post_id,user_id) do nothing",
                p.tenantId(),UUID.randomUUID(),post,institution,p.userAccountId());
    }

    @Transactional
    public UUID comment(RbacPrincipal p, UUID institution, UUID post, String text) {
        authorize(p,institution,"COMMUNITY_LIKE_COMMENT",post);
        if(!visiblePost(p,institution,post)) throw new ResourceNotFoundException("The post is not available because it is outside your current audience or is no longer published. Next: choose a post shown in your feed. Contact your institution Admin if it should be visible.");
        if(text==null||text.isBlank()||text.length()>3000) throw new IllegalArgumentException("The comment was not added because it is empty or exceeds 3,000 characters. Next: enter a shorter comment and retry. Contact your institution Admin if the limit appears incorrect.");
        UUID id=UUID.randomUUID();
        jdbc.update("insert into app.community_comment(tenant_id,community_comment_id,community_post_id,institution_id,author_user_id,comment_text,created_by,updated_by) values(?,?,?,?,?,?,?,?)",
                p.tenantId(),id,post,institution,p.userAccountId(),text.trim(),p.userAccountId(),p.userAccountId());
        return id;
    }

    private boolean visiblePost(RbacPrincipal p,UUID institution,UUID post){
        List<Map<String,Object>> rows=jdbc.queryForList("select audience_kind,audience_target_id from app.community_post where tenant_id=? and institution_id=? and community_post_id=? and status='PUBLISHED'",p.tenantId(),institution,post);
        if(rows.isEmpty()) throw new ResourceNotFoundException("The post is not available because it is outside your current audience or is no longer published. Next: choose a post shown in your feed. Contact your institution Admin if it should be visible.");
        Map<String,Object> row=rows.get(0);
        return audiences.resolve(p,institution).stream().anyMatch(a->a.kind().equals(row.get("audience_kind"))&&java.util.Objects.equals(a.targetId(),row.get("audience_target_id")));
    }

    @Transactional
    public void hideComment(RbacPrincipal p,UUID institution,UUID comment,String reason,boolean hidden){
        authorize(p,institution,"COMMUNITY_COMMENT_HIDE",comment);
        if(reason==null||reason.isBlank()) throw new IllegalArgumentException("The comment visibility was not changed because a moderation reason is required. Next: enter the reason and retry. Contact your institution Admin if you lack moderation access.");
        int changed=jdbc.update("update app.community_comment set status=?,hidden_by_user_id=?,hidden_at=?,hide_reason=?,moderation_reason=?,updated_by=?,row_version=row_version+1 where tenant_id=? and institution_id=? and community_comment_id=?",
                hidden?"HIDDEN":"VISIBLE",hidden?p.userAccountId():null,hidden?com.edu360.api.time.SqlTime.nowUtc():null,hidden?reason:null,reason,p.userAccountId(),p.tenantId(),institution,comment);
        if(changed==0) throw new ResourceNotFoundException("The comment was not available because it may have changed or is outside your institution. Next: refresh the post and retry. Contact your institution Admin if it should be visible.");
    }

    @Transactional
    public UUID report(RbacPrincipal p,UUID institution,UUID post,String reason){
        authorize(p,institution,"COMMUNITY_LIKE_COMMENT",post);
        if(!visiblePost(p,institution,post)) throw new ResourceNotFoundException("The post is not available because it is outside your current audience or is no longer published. Next: choose a post shown in your feed. Contact your institution Admin if it should be visible.");
        if(reason==null||reason.isBlank()) throw new IllegalArgumentException("The post was not reported because a reason is required. Next: enter a short explanation and retry. Contact your institution Admin if you need help.");
        UUID id=UUID.randomUUID();
        jdbc.update("insert into app.community_post_report(tenant_id,community_post_report_id,community_post_id,institution_id,reported_by_user_id,report_reason) values(?,?,?,?,?,?)",
                p.tenantId(),id,post,institution,p.userAccountId(),reason.trim());
        return id;
    }

    @Transactional
    public UUID reportComment(RbacPrincipal p,UUID institution,UUID comment,String reason){
        authorize(p,institution,"COMMUNITY_LIKE_COMMENT",comment);
        UUID post=jdbc.query("select community_post_id from app.community_comment where tenant_id=? and institution_id=? and community_comment_id=? and status='VISIBLE'",
                rs->rs.next()?rs.getObject(1,UUID.class):null,p.tenantId(),institution,comment);
        if(post==null||!visiblePost(p,institution,post))
            throw new ResourceNotFoundException("The comment was not available because its post is outside your current audience. Next: open a post shown in your feed and retry. Contact your institution Admin if it should be visible.");
        if(reason==null||reason.isBlank()||reason.length()>1000)
            throw new IllegalArgumentException("The comment was not reported because a reason is missing or too long. Next: enter a reason of up to 1,000 characters and retry. Contact your institution Admin if you need help.");
        UUID id=UUID.randomUUID();
        jdbc.update("insert into app.community_comment_report(tenant_id,community_comment_report_id,institution_id,community_comment_id,reported_by_user_id,report_reason) values(?,?,?,?,?,?)",
                p.tenantId(),id,institution,comment,p.userAccountId(),reason.trim());
        return id;
    }

    @Transactional(readOnly=true)
    public List<Map<String,Object>> comments(RbacPrincipal p,UUID institution,UUID post){
        authorize(p,institution,"COMMUNITY_LIKE_COMMENT",post);
        if(!visiblePost(p,institution,post)) throw new ResourceNotFoundException("The post is not available because it is outside your current audience or is no longer published. Next: choose a post shown in your feed. Contact your institution Admin if it should be visible.");
        return jdbc.queryForList("select community_comment_id,comment_text,created_at from app.community_comment where tenant_id=? and institution_id=? and community_post_id=? and status='VISIBLE' order by created_at",
                p.tenantId(),institution,post);
    }

    @Transactional(readOnly=true)
    public List<Map<String,Object>> hiddenComments(RbacPrincipal p,UUID institution){
        authorize(p,institution,"COMMUNITY_COMMENT_HIDE",null);
        return jdbc.queryForList("select community_comment_id,comment_text,hidden_at,hide_reason from app.community_comment where tenant_id=? and institution_id=? and status='HIDDEN' order by hidden_at desc",
                p.tenantId(),institution);
    }

    @Transactional
    public void resolveReport(RbacPrincipal p,UUID institution,UUID report,String decision,String reason){
        authorize(p,institution,"COMMUNITY_COMMENT_HIDE",report);
        if(!Set.of("ACTIONED","DISMISSED").contains(decision)||reason==null||reason.isBlank())
            throw new IllegalArgumentException("The report outcome was not saved because an outcome or reason is missing. Next: choose Actioned or Dismissed and enter a reason. Contact your institution Admin if you need help.");
        int n=jdbc.update("update app.community_post_report set status=?,outcome_reason=?,resolved_by_user_id=?,resolved_at=? where tenant_id=? and institution_id=? and community_post_report_id=? and status='OPEN'",
                decision,reason.trim(),p.userAccountId(),com.edu360.api.time.SqlTime.nowUtc(),p.tenantId(),institution,report);
        if(n==0) n=jdbc.update("update app.community_comment_report set status=?,outcome_reason=?,resolved_by_user_id=?,resolved_at=? where tenant_id=? and institution_id=? and community_comment_report_id=? and status='OPEN'",
                decision,reason.trim(),p.userAccountId(),com.edu360.api.time.SqlTime.nowUtc(),p.tenantId(),institution,report);
        if(n==0) throw new ResourceNotFoundException("The report outcome was not saved because the report is closed or outside your institution. Next: refresh the moderation queue. Contact your institution Admin if it should remain open.");
    }

    @Transactional
    public void rejectModeratedPost(RbacPrincipal p,UUID institution,UUID post,String reason){
        UUID author=jdbc.query("select author_user_id from app.community_post where tenant_id=? and institution_id=? and community_post_id=?",
                rs->rs.next()?rs.getObject(1,UUID.class):null,p.tenantId(),institution,post);
        if(author==null) throw new ResourceNotFoundException("The post was not available because it may have been removed or is outside your institution. Next: refresh the moderation queue and choose an available post. Contact your institution Admin if it should be visible.");
        permissions.authorize(p,"COMMUNITY_POST_APPROVE",RbacScope.institution(institution),RbacTarget.of(author));
        if(reason==null||reason.isBlank()) throw new IllegalArgumentException("The post was not rejected because a reason is required. Next: enter the moderation decision reason and retry. Contact your institution Admin if you lack post-approval access.");
        int n=jdbc.update("update app.community_post set status='REJECTED',approved_by_user_id=?,approved_at=?,approval_reason=?,updated_by=?,row_version=row_version+1 where tenant_id=? and institution_id=? and community_post_id=? and status='PUBLISHED' and author_user_id<>?",
                p.userAccountId(),com.edu360.api.time.SqlTime.nowUtc(),reason.trim(),p.userAccountId(),p.tenantId(),institution,post,p.userAccountId());
        if(n==0) throw new ResourceNotFoundException("The post was not rejected because it is no longer published or your account lacks post-approval authority. Next: refresh the moderation queue and retry if it remains eligible. Contact your institution Admin if access is incorrect.");
    }

    @Transactional(readOnly=true)
    public List<Map<String,Object>> moderationQueue(RbacPrincipal p,UUID institution){
        authorize(p,institution,"COMMUNITY_COMMENT_HIDE",null);
        return jdbc.queryForList("select q.object_type,q.object_id,q.flag_reason,q.status,q.created_at,q.object_type as target_type,q.object_id as target_id,"+
                "case when q.object_type='POST' then (select post_text from app.community_post x where x.tenant_id=q.tenant_id and x.institution_id=q.institution_id and x.community_post_id=q.object_id) "+
                "else (select comment_text from app.community_comment x where x.tenant_id=q.tenant_id and x.institution_id=q.institution_id and x.community_comment_id=q.object_id) end as content_excerpt "+
                "from app.community_moderation_queue q where q.tenant_id=? and q.institution_id=? and q.status='OPEN' "+
                "union all select 'REPORT' as object_type,r.community_post_report_id as object_id,r.report_reason as flag_reason,r.status,r.created_at,'POST' as target_type,r.community_post_id as target_id,"+
                "(select post_text from app.community_post x where x.tenant_id=r.tenant_id and x.institution_id=r.institution_id and x.community_post_id=r.community_post_id) as content_excerpt "+
                "from app.community_post_report r where r.tenant_id=? and r.institution_id=? and r.status='OPEN' "+
                "union all select 'REPORT' as object_type,r.community_comment_report_id as object_id,r.report_reason as flag_reason,r.status,r.created_at,'COMMENT' as target_type,r.community_comment_id as target_id,"+
                "(select comment_text from app.community_comment x where x.tenant_id=r.tenant_id and x.institution_id=r.institution_id and x.community_comment_id=r.community_comment_id) as content_excerpt "+
                "from app.community_comment_report r where r.tenant_id=? and r.institution_id=? and r.status='OPEN' order by created_at",
                p.tenantId(),institution,p.tenantId(),institution,p.tenantId(),institution);
    }

    @Transactional
    public void setWordFilter(RbacPrincipal p,UUID institution,String word,boolean active){
        authorize(p,institution,"COMMUNITY_COMMENT_HIDE",null);
        if(word==null||word.trim().length()<2||word.trim().length()>100) throw new IllegalArgumentException("The moderation filter was not saved because the term must contain 2 to 100 characters. Next: correct the term and retry. Contact your institution Admin if the limit appears incorrect.");
        jdbc.update("insert into app.community_word_filter(tenant_id,institution_id,word_filter_id,match_text,is_active,created_by,updated_by) values(?,?,?,?,?,?,?) on conflict(tenant_id,institution_id,match_text) do update set is_active=excluded.is_active,updated_at=now(),updated_by=excluded.updated_by",
                p.tenantId(),institution,UUID.randomUUID(),word.trim(),active,p.userAccountId(),p.userAccountId());
    }

    @Transactional
    public UUID proposeEvent(RbacPrincipal p,EventCommand c){
        requireInstitution(p,c.institutionId()); audiences.resolve(p,c.institutionId()); authorize(p,c.institutionId(),"EVENT_PROPOSE",null);
        requireAudience(p.tenantId(),c.institutionId(),c.audienceKind(),c.audienceTargetId());
        if(!Set.of("INSTITUTION","STAFF","PARENTS").contains(c.audienceKind())
                && !audiences.canSee(p,c.institutionId(),c.audienceKind(),c.audienceTargetId()))
            throw new UnauthorizedException("Your current role is not assigned to that class, section, department, program or semester. Choose an assigned audience or contact your Admin.");
        if(c.title()==null||c.title().isBlank()||c.title().length()>200||c.startsAt()==null||c.endsAt()==null
                ||!c.endsAt().isAfter(c.startsAt())||c.place()==null||c.place().isBlank()||c.place().length()>200
                ||(c.description()!=null&&c.description().length()>5000)||(c.capacity()!=null&&(c.capacity()<1||c.capacity()>100000))
                ||(c.feeAmount()!=null&&c.feeAmount().signum()<0))
            throw new IllegalArgumentException("The event proposal was not created because the title, description, place, schedule, capacity or fee is outside the allowed limits. Next: use a title up to 200 characters, description up to 5,000 characters, place up to 200 characters, a valid time range, capacity from 1 to 100,000 and a non-negative fee. Contact your institution Admin if the limits appear incorrect.");
        UUID id=UUID.randomUUID();
        UUID approvalId=createApproval(p,c.institutionId(),"EVENT","EVENT",id);
        jdbc.update("insert into app.event(tenant_id,community_event_id,institution_id,proposed_by_user_id,title,description,starts_at,ends_at,place,audience_kind,audience_target_id,capacity,fee_amount,registration_form,status,approval_request_id,created_by,updated_by) values(?,?,?,?,?,?,?,?,?,?,?,?,?,?::jsonb,'PENDING_APPROVAL',?,?,?)",
                p.tenantId(),id,c.institutionId(),p.userAccountId(),c.title().trim(),c.description()==null?"":c.description(),
                com.edu360.api.time.SqlTime.utc(c.startsAt()),com.edu360.api.time.SqlTime.utc(c.endsAt()),c.place().trim(),c.audienceKind(),c.audienceTargetId(),c.capacity(),c.feeAmount(),
                c.registrationForm()==null?null:new com.fasterxml.jackson.databind.ObjectMapper().valueToTree(c.registrationForm()).toString(),
                approvalId,p.userAccountId(),p.userAccountId());
        return id;
    }

    @Transactional(readOnly=true)
    public List<Map<String,Object>> events(RbacPrincipal p,UUID institution){
        requireInstitution(p,institution);
        List<CommunityAudienceResolver.Audience> membership=audiences.resolve(p,institution);
        List<Object> parameters=new ArrayList<>(List.of(p.userAccountId(),p.tenantId(),institution));
        String predicate=audiencePredicate(membership,"e",parameters);
        return jdbc.queryForList("select e.community_event_id,e.proposed_by_user_id,e.title,e.description,e.starts_at,e.ends_at,e.place,e.audience_kind,e.audience_target_id,e.capacity,e.status,e.fee_amount,e.calendar_event_id,"+
                "(select count(*) from app.event_rsvp r where r.tenant_id=e.tenant_id and r.community_event_id=e.community_event_id and r.status='CONFIRMED') as confirmed_rsvp_count,"+
                "(select count(*) from app.event_rsvp r where r.tenant_id=e.tenant_id and r.community_event_id=e.community_event_id and r.status='WAITLISTED') as waitlist_count,"+
                "(select r.status from app.event_rsvp r where r.tenant_id=e.tenant_id and r.community_event_id=e.community_event_id and r.user_id=?) as my_rsvp_status "+
                "from app.event e where e.tenant_id=? and e.institution_id=? and e.status in('APPROVED','COMPLETED') and ("+predicate+") order by e.starts_at",
                parameters.toArray());
    }

    @Transactional
    public String rsvp(RbacPrincipal p,UUID institution,UUID event){
        authorize(p,institution,"EVENT_RSVP",event);
        if(!canSeeEvent(p,institution,event)) throw new ResourceNotFoundException("The event is not available because it is outside your permitted audience or is no longer open. Next: choose an event shown in your calendar. Contact your institution Admin if it should be visible.");
        String eventStatus=jdbc.queryForObject("select status from app.event where tenant_id=? and institution_id=? and community_event_id=?",
                String.class,p.tenantId(),institution,event);
        if(!"APPROVED".equals(eventStatus)) throw new BusinessRuleViolationException("COMMUNITY_EVENT_NOT_OPEN","RSVP is available only for approved upcoming events. Next: choose an approved event in the calendar. Contact your institution Admin if the event status looks incorrect.");
        List<String> existing=jdbc.query("select status from app.event_rsvp where tenant_id=? and community_event_id=? and user_id=?",
                rs->{List<String> values=new ArrayList<>();while(rs.next())values.add(rs.getString(1));return values;},p.tenantId(),event,p.userAccountId());
        if(!existing.isEmpty()&&!"CANCELLED".equals(existing.get(0))) return existing.get(0);
        UUID rsvp=UUID.randomUUID();
        jdbc.update("insert into app.event_rsvp(tenant_id,event_rsvp_id,institution_id,event_id,user_account_id,status,created_by,updated_by) values(?,?,?,?,?,'WAITLISTED',?,?) on conflict(tenant_id,community_event_id,user_id) do update set status='WAITLISTED',waitlist_position=null,cancelled_at=null,registered_at=now(),updated_at=now(),updated_by=excluded.updated_by",
                p.tenantId(),rsvp,institution,event,p.userAccountId(),p.userAccountId(),p.userAccountId());
        return jdbc.queryForObject("select status from app.event_rsvp where tenant_id=? and community_event_id=? and user_id=?",String.class,p.tenantId(),event,p.userAccountId());
    }

    private boolean canSeeEvent(RbacPrincipal p,UUID institution,UUID event){
        Map<String,Object> row=jdbc.queryForMap("select audience_kind,audience_target_id from app.event where tenant_id=? and institution_id=? and community_event_id=? and status in('APPROVED','COMPLETED')",p.tenantId(),institution,event);
        return audiences.resolve(p,institution).stream().anyMatch(a->a.kind().equals(row.get("audience_kind"))&&java.util.Objects.equals(a.targetId(),row.get("audience_target_id")));
    }

    @Transactional
    public void cancelRsvp(RbacPrincipal p,UUID institution,UUID event){
        authorize(p,institution,"EVENT_RSVP",event);
        if(!canSeeEvent(p,institution,event)) throw new ResourceNotFoundException("The event is not available to your audience. Next: choose an event in your permitted calendar. Contact your institution Admin if the event should be visible.");
        int n=jdbc.update("update app.event_rsvp set status='CANCELLED',waitlist_position=NULL,cancelled_at=?,updated_at=?,updated_by=? where tenant_id=? and institution_id=? and community_event_id=? and user_id=? and status in('CONFIRMED','WAITLISTED')",
                com.edu360.api.time.SqlTime.nowUtc(),com.edu360.api.time.SqlTime.nowUtc(),p.userAccountId(),p.tenantId(),institution,event,p.userAccountId());
        if(n==0) throw new ResourceNotFoundException("Your registration was not cancelled because no active RSVP was found. Next: refresh the event details and check your registration status. Contact your institution Admin if it is still shown as active.");
        if(messages!=null) messages.enqueue(p.tenantId(),institution,event,"WAITLIST_PROMOTED",p.userAccountId());
    }

    @Transactional
    public void sendEventReminder(RbacPrincipal p,UUID institution,UUID event){
        authorizeEventManager(p,institution,event);
        List<Map<String,Object>> eventRows=jdbc.queryForList("select status,starts_at from app.event where tenant_id=? and institution_id=? and community_event_id=?",
                p.tenantId(),institution,event);
        if(eventRows.isEmpty()||!"APPROVED".equals(eventRows.get(0).get("status"))
                ||!((java.sql.Timestamp)eventRows.get(0).get("starts_at")).toInstant().isAfter(Instant.now()))
            throw new BusinessRuleViolationException("COMMUNITY_EVENT_REMINDER_WINDOW","Reminders were not queued because the event is not approved and upcoming. Next: choose an approved future event. Contact your institution Admin if its status or schedule is incorrect.");
        List<UUID> recipients=jdbc.query("select user_id from app.event_rsvp where tenant_id=? and institution_id=? and community_event_id=? and status='CONFIRMED'",
                rs->{List<UUID> values=new ArrayList<>();while(rs.next())values.add(rs.getObject(1,UUID.class));return values;},
                p.tenantId(),institution,event);
        if(recipients.isEmpty()) throw new BusinessRuleViolationException("COMMUNITY_EVENT_NO_CONFIRMED_RSVPS","Reminders were not queued because the event has no confirmed attendees. Next: check the RSVP list and retry when registrations are confirmed. Contact your institution Admin if the list is incorrect.");
        for(UUID recipient:recipients) {
            UUID notificationId=UUID.nameUUIDFromBytes(("EDU360_C18_EVENT_REMINDER_V1:"+p.tenantId()+":"+event+":"+recipient)
                    .getBytes(StandardCharsets.UTF_8));
            jdbc.update("insert into app.community_event_notification(tenant_id,notification_id,institution_id,community_event_id,recipient_user_id,notification_kind) values(?,?,?,?,?,'EVENT_REMINDER') on conflict(tenant_id,notification_id) do nothing",
                    p.tenantId(),notificationId,institution,event,recipient);
        }
        if(messages!=null) messages.enqueue(p.tenantId(),institution,event,"EVENT_REMINDER",p.userAccountId());
    }

    @Transactional(readOnly=true)
    public List<Map<String,Object>> eventAttendees(RbacPrincipal p,UUID institution,UUID event){
        authorizeEventManager(p,institution,event);
        return jdbc.queryForList("select r.user_id as user_account_id,u.display_name,r.status from app.event_rsvp r join app.user_account u on u.tenant_id=r.tenant_id and u.user_account_id=r.user_id where r.tenant_id=? and r.institution_id=? and r.community_event_id=? and r.status='CONFIRMED' order by u.display_name",
                p.tenantId(),institution,event);
    }

    @Transactional
    public void markAttendance(RbacPrincipal p,UUID institution,UUID event,UUID attendee,String status){
        authorizeEventManager(p,institution,event);
        Integer confirmed=jdbc.queryForObject("select count(*) from app.event_rsvp where tenant_id=? and institution_id=? and community_event_id=? and user_id=? and status='CONFIRMED'",Integer.class,p.tenantId(),institution,event,attendee);
        if(confirmed==null||confirmed==0) throw new BusinessRuleViolationException("COMMUNITY_EVENT_RSVP_REQUIRED","Attendance was not recorded because the selected person has no confirmed RSVP. Next: choose a confirmed attendee. Contact your institution Admin if the registration is correct.");
        if(!Set.of("PRESENT","ABSENT","EXCUSED").contains(status)) throw new IllegalArgumentException("Attendance was not saved because the status is invalid. Next: choose Present, Absent or Excused and retry. Contact your institution Admin if the options are incorrect.");
        jdbc.update("insert into app.community_event_attendance(tenant_id,attendance_id,institution_id,community_event_id,user_id,attendance_status,marked_by_user_id) values(?,?,?,?,?,?,?) on conflict(tenant_id,community_event_id,user_id) do update set attendance_status=excluded.attendance_status,marked_by_user_id=excluded.marked_by_user_id,marked_at=now()",
                p.tenantId(),UUID.randomUUID(),institution,event,attendee,status,p.userAccountId());
    }

    @Transactional(readOnly=true)
    public List<Map<String,Object>> gallery(RbacPrincipal p,UUID institution,UUID event){
        if(!canSeeEvent(p,institution,event)) throw new ResourceNotFoundException("The event is not available to your audience. Next: choose an event shown in your permitted calendar. Contact your institution Admin if the event should be visible.");
        return jdbc.queryForList("select g.gallery_item_id,g.file_id,g.caption,f.original_filename,f.content_type from app.community_event_gallery_item g "+
                "join app.file_object f on f.tenant_id=g.tenant_id and f.file_id=g.file_id "+
                "join app.event e on e.tenant_id=g.tenant_id and e.community_event_id=g.community_event_id "+
                "where g.tenant_id=? and g.institution_id=? and g.community_event_id=? and e.status='COMPLETED' and f.scan_status='CLEAN' and f.status='ACTIVE' "+
                "and not exists(select 1 from app.community_event_gallery_student_tag t where t.tenant_id=g.tenant_id and t.gallery_item_id=g.gallery_item_id "+
                "and not app.fn_community_has_photo_consent(t.tenant_id,g.institution_id,t.student_profile_id,'EVENT_GALLERY')) order by g.created_at",
                p.tenantId(),institution,event);
    }

    @Transactional
    public UUID addGalleryItem(RbacPrincipal p,UUID institution,UUID event,UUID file,String caption,boolean photoConsentDeclaration){
        authorizeEventManager(p,institution,event);
        if(!photoConsentDeclaration) throw new BusinessRuleViolationException("PHOTO_DECLARATION_REQUIRED","The gallery photo was not added because the uploader declaration is missing. Next: confirm every child has consent, or none is identifiable. Contact your institution Admin if you need help.");
        Map<String,Object> fileMetadata;
        try {
            fileMetadata=jdbc.queryForMap("select content_type,scan_status,status from app.file_object where tenant_id=? and file_id=? and institution_id=? and purpose='COMMUNITY_MEDIA'",
                    p.tenantId(),file,institution);
        } catch (org.springframework.dao.EmptyResultDataAccessException ex) {
            throw new ResourceNotFoundException("The selected gallery file is unavailable. Upload it again or contact your institution Admin.");
        }
        String scanStatus=String.valueOf(fileMetadata.get("scan_status"));
        if("PENDING".equals(scanStatus)) throw new BusinessRuleViolationException("FILE_SCAN_PENDING",
                "Files are waiting for the virus check. The gallery item was not added. Wait for the check and try again; contact your institution Admin if the message continues.");
        if("INFECTED".equals(scanStatus)||"QUARANTINED".equals(fileMetadata.get("status"))) throw new BusinessRuleViolationException("FILE_INFECTED",
                "The gallery file was blocked because the virus check found a threat. Do not upload it again; contact your institution Admin.");
        if(!"CLEAN".equals(scanStatus)||!"ACTIVE".equals(fileMetadata.get("status"))) throw new BusinessRuleViolationException("FILE_NOT_AVAILABLE",
                "The gallery file is not available yet. Wait for the security check and try again; contact your institution Admin if the message continues.");
        String contentType=fileMetadata.get("content_type") instanceof String value ? value : "";
        if(!contentType.toLowerCase(Locale.ROOT).startsWith("image/"))
            throw new BusinessRuleViolationException("COMMUNITY_GALLERY_IMAGE_REQUIRED","The gallery accepts only CLEAN image files. Choose an image that passed scanning; contact your institution Admin if the file type is incorrect.");
        UUID id=UUID.randomUUID(); Instant now=Instant.now();
        jdbc.update("insert into app.community_event_gallery_item(tenant_id,gallery_item_id,institution_id,community_event_id,file_id,caption,created_by) values(?,?,?,?,?,?,?)",
                p.tenantId(),id,institution,event,file,caption,p.userAccountId());
        UUID organiser=jdbc.query("select proposed_by_user_id from app.event where tenant_id=? and institution_id=? and community_event_id=?",
                rs->rs.next()?rs.getObject(1,UUID.class):null,p.tenantId(),institution,event);
        String action=p.userAccountId().equals(organiser)?"EVENT_PROPOSE":"EVENT_APPROVE";
        audit.record(new AuditEntry(AuditEventType.CREATE,action,"COMMUNITY_EVENT_PHOTO_DECLARATION",id,institution,
                null,Map.of("confirmed",true,"actor",p.userAccountId().toString(),"recorded_at",now.toString()),1,"P","SUCCESS"));
        return id;
    }

    @Transactional
    public void tagGalleryStudent(RbacPrincipal p,UUID institution,UUID galleryItem,UUID student){
        Map<String,Object> row=jdbc.queryForMap("select community_event_id from app.community_event_gallery_item where tenant_id=? and institution_id=? and gallery_item_id=?",p.tenantId(),institution,galleryItem);
        UUID event=(UUID)row.get("community_event_id");
        authorizeEventManager(p,institution,event);
        List<Map<String,Object>> eventRows=jdbc.queryForList("select audience_kind,audience_target_id from app.event where tenant_id=? and institution_id=? and community_event_id=?",p.tenantId(),institution,event);
        if(eventRows.isEmpty()) throw new ResourceNotFoundException("The event is unavailable. Next: refresh the event details. Contact your institution Admin if the event should be visible.");
        requireStudentTagConsent(p,institution,String.valueOf(eventRows.get(0).get("audience_kind")),
                (UUID)eventRows.get(0).get("audience_target_id"),student,"EVENT_GALLERY");
        jdbc.update("insert into app.community_event_gallery_student_tag(tenant_id,gallery_student_tag_id,institution_id,gallery_item_id,student_profile_id,created_by) values(?,?,?,?,?,?) on conflict(tenant_id,gallery_item_id,student_profile_id) do nothing",
                p.tenantId(),UUID.randomUUID(),institution,galleryItem,student,p.userAccountId());
    }

    @Transactional
    public void completeEvent(RbacPrincipal p,UUID institution,UUID event){
        authorizeEventManager(p,institution,event);
        int n=jdbc.update("update app.event set status='COMPLETED',completed_at=?,updated_by=?,row_version=row_version+1 where tenant_id=? and institution_id=? and community_event_id=? and status='APPROVED' and ends_at<=?",
                com.edu360.api.time.SqlTime.nowUtc(),p.userAccountId(),p.tenantId(),institution,event,com.edu360.api.time.SqlTime.nowUtc());
        if(n==0) throw new BusinessRuleViolationException("COMMUNITY_EVENT_NOT_ENDED","The event was not marked complete because its scheduled end time has not passed. Next: wait until the event ends and retry. Contact your institution Admin if the schedule is incorrect.");
    }

    private void authorizeEventManager(RbacPrincipal p,UUID institution,UUID event){
        List<UUID> organisers=jdbc.query("select proposed_by_user_id from app.event where tenant_id=? and institution_id=? and community_event_id=?",
                rs->{List<UUID> values=new ArrayList<>();while(rs.next())values.add(rs.getObject(1,UUID.class));return values;},
                p.tenantId(),institution,event);
        if(organisers.isEmpty()) throw new ResourceNotFoundException("The event is unavailable because it may have changed or is outside your institution. Next: refresh your permitted event calendar. Contact your Admin if it should be available.");
        boolean organiser=p.userAccountId().equals(organisers.get(0))
                &&permissions.can(p,"EVENT_PROPOSE",RbacScope.institution(institution),RbacTarget.NONE).allowed();
        boolean approver=permissions.can(p,"EVENT_APPROVE",RbacScope.institution(institution),RbacTarget.of(organisers.get(0))).allowed();
        if(!organiser&&!approver) throw new UnauthorizedException("Attendance and gallery were not changed because your account is neither the event organiser nor an event approver. Next: ask the organiser or approver to make the change. Contact your Admin if your role is incorrect.");
    }

    @Transactional(readOnly=true)
    public List<Map<String,Object>> upcoming(RbacPrincipal p,UUID institution,int limit){
        return events(p,institution).stream().filter(e->{
            Object value=e.get("starts_at");
            Instant start=value instanceof java.sql.Timestamp ts?ts.toInstant():value instanceof Instant instant?instant:Instant.MIN;
            return start.isAfter(Instant.now());
        }).limit(Math.max(1,Math.min(limit,10))).toList();
    }
}
