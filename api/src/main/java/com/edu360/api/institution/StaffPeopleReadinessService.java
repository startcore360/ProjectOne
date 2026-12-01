package com.edu360.api.institution;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import com.edu360.api.rbac.PermissionEvaluatorService;
import com.edu360.api.rbac.RbacPrincipal;
import com.edu360.api.rbac.RbacScope;
import com.edu360.api.rbac.RbacTarget;

/** Institution-scoped staff and academic readiness counts, with actionable gap routes. */
@Service
public class StaffPeopleReadinessService {
    private final JdbcTemplate jdbc;
    private final PermissionEvaluatorService permissions;
    public StaffPeopleReadinessService(JdbcTemplate jdbc, PermissionEvaluatorService permissions) {
        this.jdbc=jdbc; this.permissions=permissions;
    }

    public record Gap(String code, String message, String route) {}
    public record Readiness(long staffCount, long onboardingPending, long gapCount, List<Gap> gaps) {}

    public Readiness get(RbacPrincipal actor, UUID institutionId) {
        permissions.authorize(actor,"STAFF_RECORD_VIEW",RbacScope.institution(institutionId),RbacTarget.NONE);
        String type=jdbc.queryForObject("select upper(institution_type) from app.institution where tenant_id=? and institution_id=?",
                String.class,actor.tenantId(),institutionId);
        long staff=jdbc.queryForObject("""
                select count(distinct sp.staff_profile_id) from app.staff_profile sp
                join app.staff_assignment sa on sa.tenant_id=sp.tenant_id and sa.staff_profile_id=sp.staff_profile_id
                where sp.tenant_id=? and sa.institution_id=? and sa.status='ACTIVE'
                """,Long.class,actor.tenantId(),institutionId);
        long pending=jdbc.queryForObject("""
                select count(*) from app.staff_onboarding_checklist c
                join app.staff_profile sp on sp.tenant_id=c.tenant_id and sp.staff_profile_id=c.staff_profile_id
                where c.tenant_id=? and c.institution_id=? and c.is_enabled=true and c.status='PENDING'
                """,Long.class,actor.tenantId(),institutionId);
        List<Gap> gaps=new ArrayList<>();
        Boolean hasPrincipal=jdbc.queryForObject("""
                select exists(select 1 from app.user_role_assignment ura
                join app.role_definition rd on rd.tenant_id=ura.tenant_id and rd.role_definition_id=ura.role_definition_id
                where ura.tenant_id=? and ura.institution_id=? and ura.status='ACTIVE'
                  and rd.role_code in ('SCHOOL_PRINCIPAL','PRINCIPAL_COLLEGE'))
                """,Boolean.class,actor.tenantId(),institutionId);
        if(!Boolean.TRUE.equals(hasPrincipal)) gaps.add(new Gap("NO_PRINCIPAL",
                "This institution has no active Principal. Assign a Principal to keep leadership responsibilities covered.",
                "/university/staff"));
        if("SCHOOL".equals(type)) {
            jdbc.query("""
                    select sc.class_name,sec.section_name from app.section sec
                    join app.academic_session ac on ac.tenant_id=sec.tenant_id and ac.academic_session_id=sec.academic_session_id and ac.status='ACTIVE'
                    join app.school_class sc on sc.tenant_id=sec.tenant_id and sc.class_id=sec.class_id
                    left join app.class_teacher_assignment cta on cta.tenant_id=sec.tenant_id
                      and cta.section_id=sec.section_id and cta.institution_id=sec.institution_id
                      and cta.effective_to is null
                    where sec.tenant_id=? and sec.institution_id=? and sec.status='ACTIVE'
                      and cta.class_teacher_assignment_id is null
                    order by sc.display_order,sec.section_name
                    """,(org.springframework.jdbc.core.RowCallbackHandler) rs->gaps.add(new Gap("CLASS_WITHOUT_TEACHER",
                    "Class "+rs.getString(1)+", section "+rs.getString(2)+" has no Class Teacher. Assign one in class and section setup.",
                    "/university/setup/class-teacher")),actor.tenantId(),institutionId);
        }
        jdbc.query("""
                select distinct s.subject_name,coalesce(sc.class_name,sm.label,'the selected group')
                from app.subject s join app.course_offering co on co.tenant_id=s.tenant_id and co.subject_id=s.subject_id
                left join app.section sec on sec.tenant_id=co.tenant_id and sec.academic_session_id=co.academic_session_id
                  and sec.status='ACTIVE' and (sec.class_id=co.class_id or sec.semester_id=co.semester_id)
                join app.academic_session ac on ac.tenant_id=sec.tenant_id and ac.academic_session_id=sec.academic_session_id and ac.status='ACTIVE'
                left join app.school_class sc on sc.tenant_id=sec.tenant_id and sc.class_id=sec.class_id
                left join app.semester sm on sm.tenant_id=sec.tenant_id and sm.semester_id=sec.semester_id
                left join app.subject_allocation sa on sa.tenant_id=co.tenant_id and sa.course_offering_id=co.course_offering_id
                  and sa.status='ACTIVE' and (sa.section_id=sec.section_id or sa.subject_group_id is not null)
                where s.tenant_id=? and s.institution_id=? and s.status='ACTIVE'
                  and sa.subject_allocation_id is null
                """,(org.springframework.jdbc.core.RowCallbackHandler) rs->gaps.add(new Gap("SUBJECT_WITHOUT_TEACHER",
                "Subject "+rs.getString(1)+" in "+rs.getString(2)+" has no teacher. Assign a teacher in subject allocation.",
                "/university/setup/structure")),actor.tenantId(),institutionId);
        if("COLLEGE".equals(type)) {
            jdbc.query("""
                    select department_name from app.department where tenant_id=? and institution_id=?
                      and status='ACTIVE' and hod_staff_assignment_id is null order by department_name
                    """,(org.springframework.jdbc.core.RowCallbackHandler) rs->gaps.add(new Gap("PROGRAM_WITHOUT_HOD",
                    "Department "+rs.getString(1)+" has no HOD. Assign a Head of Department in department setup.",
                    "/university/setup/structure")),actor.tenantId(),institutionId);
        }
        return new Readiness(staff,pending,gaps.size(),List.copyOf(gaps));
    }
}
