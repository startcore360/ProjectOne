package com.edu360.api.community;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.ResultSetExtractor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.edu360.api.exception.UnauthorizedException;
import com.edu360.api.rbac.PermissionEvaluatorService;
import com.edu360.api.rbac.RbacPrincipal;
import com.edu360.api.rbac.RbacScope;
import com.edu360.api.rbac.RbacTarget;
import com.edu360.api.tenant.TenantContext;

/**
 * Resolves Community visibility from authenticated identity and persisted C2 structure.
 * No caller-supplied audience identifiers are used to establish membership.
 */
@Service
public class CommunityAudienceResolver {
    public record Audience(UUID institutionId, String kind, UUID targetId) {}

    private static final Set<String> SCHOOL_STUDENT_ROLES = Set.of("STUDENT_SCHOOL");
    private static final Set<String> COLLEGE_STUDENT_ROLES = Set.of("STUDENT_COLLEGE");
    private static final Set<String> PARENT_ROLES = Set.of("PARENT_SCHOOL", "PARENT_COLLEGE");
    private static final Set<String> COMMUNITY_ACTIONS = Set.of(
            "COMMUNITY_LIKE_COMMENT", "COMMUNITY_POST_DIRECT", "COMMUNITY_POST_SUBMIT",
            "COMMUNITY_POST_APPROVE", "COMMUNITY_COMMENT_HIDE", "EVENT_PROPOSE", "EVENT_APPROVE", "EVENT_RSVP");

    private final JdbcTemplate jdbc;
    private final PermissionEvaluatorService permissions;

    public CommunityAudienceResolver(JdbcTemplate jdbc, PermissionEvaluatorService permissions) {
        this.jdbc = jdbc;
        this.permissions = permissions;
    }

    @Transactional(readOnly = true)
    public List<Audience> resolve(RbacPrincipal principal, UUID institutionId) {
        if (principal == null || principal.tenantId() == null || principal.userAccountId() == null
                || !principal.tenantId().equals(TenantContext.currentTenantId())) {
            throw new UnauthorizedException("Your signed-in session could not be verified because it may be missing or expired. Next: sign in again and retry. Contact your Admin if the issue continues.");
        }
        String role = TenantContext.currentActiveRoleCode();
        if (role != null && SCHOOL_STUDENT_ROLES.contains(role.toUpperCase())) {
            throw new UnauthorizedException("School students do not have Community access under the institution policy. Next: use an institution-approved school communication channel. Contact your School Admin if your role is incorrect.");
        }

        Set<UUID> institutions = new LinkedHashSet<>();
        if (institutionId != null) {
            if (!TenantContext.currentInstitutionIds().contains(institutionId)
                    && !"ALL".equalsIgnoreCase(TenantContext.currentInstitutionScope())) {
                throw new UnauthorizedException("This institution is unavailable because it is outside your active role scope. Next: choose an institution assigned to your role. Contact your Admin if it should be available.");
            }
            institutions.add(institutionId);
        } else if ("ALL".equalsIgnoreCase(TenantContext.currentInstitutionScope())) {
            institutions.addAll(jdbc.query("select institution_id from app.institution where tenant_id=? and status='ACTIVE'",
                    (rs, n) -> rs.getObject(1, UUID.class), principal.tenantId()));
        } else {
            institutions.addAll(TenantContext.currentInstitutionIds());
        }
        if (institutions.isEmpty()) {
            throw new UnauthorizedException("Community is unavailable because no institution is assigned to your current role. Next: ask your Admin to assign an institution and retry.");
        }

        Set<UUID> permittedInstitutions=new LinkedHashSet<>();
        for(UUID id:institutions){
            RbacScope scope=RbacScope.institution(id);
            for(String action:COMMUNITY_ACTIONS){
                if(permissions.can(principal,action,scope,RbacTarget.NONE).allowed()){
                    permittedInstitutions.add(id);
                    break;
                }
            }
        }
        if(permittedInstitutions.isEmpty())
            throw new UnauthorizedException("Community is unavailable because your current role has no Community action in this institution. Next: switch to an authorised role or request access. Contact your Admin if the role assignment is incorrect.");

        Set<Audience> result = new LinkedHashSet<>();
        for (UUID id : permittedInstitutions) {
            String institutionType=jdbc.queryForObject("select institution_type from app.institution where tenant_id=? and institution_id=?",
                    String.class,principal.tenantId(),id);
            boolean school="SCHOOL".equalsIgnoreCase(institutionType);
            boolean college="COLLEGE".equalsIgnoreCase(institutionType);
            Integer staffMember=jdbc.queryForObject("select count(*) from app.staff_profile sf join app.staff_assignment sa on sa.tenant_id=sf.tenant_id and sa.staff_profile_id=sf.staff_profile_id where sf.tenant_id=? and sf.user_account_id=? and sf.employment_status='ACTIVE' and sa.status='ACTIVE' and sa.effective_from<=current_date and (sa.effective_to is null or sa.effective_to>=current_date) and sa.institution_id=?",Integer.class,principal.tenantId(),principal.userAccountId(),id);
            Integer studentMember=jdbc.queryForObject("select count(*) from app.student_profile sp join app.student_enrollment e on e.tenant_id=sp.tenant_id and e.student_profile_id=sp.student_profile_id where sp.tenant_id=? and sp.user_account_id=? and sp.institution_id=? and sp.status='ACTIVE' and e.outcome='IN_PROGRESS' and e.started_on<=current_date and (e.ended_on is null or e.ended_on>=current_date)",Integer.class,principal.tenantId(),principal.userAccountId(),id);
            Integer parentMember=jdbc.queryForObject("select count(*) from app.guardian_profile gp join app.student_guardian_link gl on gl.tenant_id=gp.tenant_id and gl.guardian_profile_id=gp.guardian_profile_id join app.student_profile sp on sp.tenant_id=gl.tenant_id and sp.student_profile_id=gl.student_profile_id where gp.tenant_id=? and gp.user_account_id=? and gl.status='ACTIVE' and sp.institution_id=? and sp.status='ACTIVE'",Integer.class,principal.tenantId(),principal.userAccountId(),id);
            if(role!=null&&COLLEGE_STUDENT_ROLES.contains(role.toUpperCase())&&(studentMember==null||studentMember==0))
                throw new UnauthorizedException("College student Community access is unavailable because no current enrolment was found. Next: check your active programme enrolment. Contact your College Admin if your enrolment is current.");
            if(role!=null&&PARENT_ROLES.contains(role.toUpperCase())&&(parentMember==null||parentMember==0))
                throw new UnauthorizedException("Parent Community access is unavailable because no active linked child was found. Next: check the guardian link. Contact your institution Admin if the link is missing.");
            result.add(new Audience(id,"INSTITUTION",null));
            if(staffMember!=null&&staffMember>0) result.add(new Audience(id,"STAFF",null));
            if(parentMember!=null&&parentMember>0) result.add(new Audience(id,"PARENTS",null));

            jdbc.query("select distinct e.section_id,s.class_id,s.semester_id,py.program_id,pr.department_id " +
                    "from app.student_profile sp join app.student_enrollment e on e.tenant_id=sp.tenant_id and e.student_profile_id=sp.student_profile_id " +
                    "join app.section s on s.tenant_id=e.tenant_id and s.section_id=e.section_id " +
                    "left join app.semester sem on sem.tenant_id=s.tenant_id and sem.semester_id=s.semester_id " +
                    "left join app.program_year py on py.tenant_id=sem.tenant_id and py.program_year_id=sem.program_year_id " +
                    "left join app.program pr on pr.tenant_id=py.tenant_id and pr.program_id=py.program_id " +
                    "where sp.tenant_id=? and sp.institution_id=? and sp.user_account_id=? and sp.status='ACTIVE' " +
                    "and e.outcome='IN_PROGRESS' and e.started_on<=current_date and (e.ended_on is null or e.ended_on>=current_date) and s.status='ACTIVE'",
                    (ResultSetExtractor<Object>) rs -> {
                        while (rs.next()) {
                            UUID section=rs.getObject("section_id",UUID.class);
                            UUID clazz=rs.getObject("class_id",UUID.class);
                            UUID semester=rs.getObject("semester_id",UUID.class);
                            UUID program=rs.getObject("program_id",UUID.class);
                            UUID department=rs.getObject("department_id",UUID.class);
                            if(school){result.add(new Audience(id,"SECTION",section));if(clazz!=null)result.add(new Audience(id,"CLASS",clazz));}
                            if(college&&semester!=null) result.add(new Audience(id,"SEMESTER",semester));
                            if(college&&program!=null) result.add(new Audience(id,"PROGRAM",program));
                            if(department!=null) result.add(new Audience(id,"DEPARTMENT",department));
                        } return null;
                    },principal.tenantId(),id,principal.userAccountId());

            jdbc.query("select distinct s.section_id,s.class_id,s.semester_id,py.program_id,pr.department_id from app.staff_profile sf " +
                    "join app.staff_assignment sa on sa.tenant_id=sf.tenant_id and sa.staff_profile_id=sf.staff_profile_id " +
                    "join (select tenant_id,staff_assignment_id,section_id from app.class_teacher_assignment where effective_from<=current_date and (effective_to is null or effective_to>=current_date) " +
                    "union select tenant_id,staff_assignment_id,section_id from app.mentor_assignment where effective_from<=current_date and (effective_to is null or effective_to>=current_date) " +
                    "union select tenant_id,staff_assignment_id,section_id from app.subject_allocation where status='ACTIVE' and section_id is not null) scope_section " +
                    "on scope_section.tenant_id=sa.tenant_id and scope_section.staff_assignment_id=sa.staff_assignment_id " +
                    "join app.section s on s.tenant_id=scope_section.tenant_id and s.section_id=scope_section.section_id " +
                    "left join app.semester sem on sem.tenant_id=s.tenant_id and sem.semester_id=s.semester_id " +
                    "left join app.program_year py on py.tenant_id=sem.tenant_id and py.program_year_id=sem.program_year_id " +
                    "left join app.program pr on pr.tenant_id=py.tenant_id and pr.program_id=py.program_id " +
                    "where sf.tenant_id=? and sf.user_account_id=? and sf.employment_status='ACTIVE' and sa.status='ACTIVE' " +
                    "and (sa.effective_to is null or sa.effective_to>=current_date) and sa.institution_id=? and s.status='ACTIVE'",
                    (ResultSetExtractor<Object>) rs -> { while (rs.next()) {
                        UUID section=rs.getObject("section_id",UUID.class);
                        UUID clazz=rs.getObject("class_id",UUID.class);
                        UUID semester=rs.getObject("semester_id",UUID.class);
                        UUID program=rs.getObject("program_id",UUID.class);
                        UUID department=rs.getObject("department_id",UUID.class);
                        if(school){result.add(new Audience(id,"SECTION",section));if(clazz!=null)result.add(new Audience(id,"CLASS",clazz));}
                        if(college&&semester!=null) result.add(new Audience(id,"SEMESTER",semester));
                        if(college&&program!=null) result.add(new Audience(id,"PROGRAM",program));
                        if(department!=null) result.add(new Audience(id,"DEPARTMENT",department));
                    } return null; },principal.tenantId(),principal.userAccountId(),id);

            jdbc.query("select distinct sa.department_id from app.staff_profile sf " +
                    "join app.staff_assignment sa on sa.tenant_id=sf.tenant_id and sa.staff_profile_id=sf.staff_profile_id " +
                    "where sf.tenant_id=? and sf.user_account_id=? and sf.employment_status='ACTIVE' " +
                    "and sa.status='ACTIVE' and sa.effective_from<=current_date and (sa.effective_to is null or sa.effective_to>=current_date) " +
                    "and sa.institution_id=?",
                    (ResultSetExtractor<Object>) rs -> { while (rs.next()) {
                        UUID department = rs.getObject(1, UUID.class);
                        if (department != null) result.add(new Audience(id, "DEPARTMENT", department));
                    } return null; }, principal.tenantId(), principal.userAccountId(), id);

            jdbc.query("select distinct s.section_id,s.class_id,s.semester_id,py.program_id,pr.department_id " +
                    "from app.guardian_profile gp join app.student_guardian_link gl on gl.tenant_id=gp.tenant_id " +
                    "and gl.guardian_profile_id=gp.guardian_profile_id " +
                    "join app.student_profile sp on sp.tenant_id=gl.tenant_id and sp.student_profile_id=gl.student_profile_id " +
                    "join app.student_enrollment e on e.tenant_id=sp.tenant_id and e.student_profile_id=sp.student_profile_id " +
                    "join app.section s on s.tenant_id=e.tenant_id and s.section_id=e.section_id " +
                    "left join app.semester sem on sem.tenant_id=s.tenant_id and sem.semester_id=s.semester_id " +
                    "left join app.program_year py on py.tenant_id=sem.tenant_id and py.program_year_id=sem.program_year_id " +
                    "left join app.program pr on pr.tenant_id=py.tenant_id and pr.program_id=py.program_id " +
                    "where gp.tenant_id=? and gp.user_account_id=? and gl.status='ACTIVE' " +
                    "and sp.institution_id=? and sp.status='ACTIVE' and e.outcome='IN_PROGRESS' and e.started_on<=current_date and (e.ended_on is null or e.ended_on>=current_date)",
                    (ResultSetExtractor<Object>) rs -> { while (rs.next()) {
                        UUID section = rs.getObject("section_id", UUID.class);
                        UUID clazz = rs.getObject("class_id", UUID.class);
                        UUID semester = rs.getObject("semester_id", UUID.class);
                        UUID program=rs.getObject("program_id",UUID.class);
                        UUID department=rs.getObject("department_id",UUID.class);
                        if(school){result.add(new Audience(id,"SECTION",section));if(clazz!=null)result.add(new Audience(id,"CLASS",clazz));}
                        if(college&&semester!=null) result.add(new Audience(id,"SEMESTER",semester));
                        if(college&&program!=null) result.add(new Audience(id,"PROGRAM",program));
                        if(department!=null) result.add(new Audience(id,"DEPARTMENT",department));
                    } return null; }, principal.tenantId(), principal.userAccountId(), id);
        }
        return List.copyOf(result);
    }

    public boolean canSee(RbacPrincipal principal, UUID institutionId, String kind, UUID targetId) {
        return resolve(principal, institutionId).stream().anyMatch(a ->
                a.institutionId().equals(institutionId) && a.kind().equals(kind)
                        && java.util.Objects.equals(a.targetId(), targetId));
    }
}
