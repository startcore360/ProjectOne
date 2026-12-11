package com.edu360.api.academic;

import com.edu360.api.exception.BusinessRuleViolationException;
import com.edu360.api.rbac.PermissionEvaluatorService;
import com.edu360.api.rbac.RbacPrincipal;
import com.edu360.api.rbac.RbacScope;
import com.edu360.api.rbac.RbacTarget;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AcademicYearRolloverService {
    private final JdbcTemplate jdbc;
    private final PermissionEvaluatorService permissions;
    private final ObjectMapper mapper;
    public AcademicYearRolloverService(JdbcTemplate jdbc,PermissionEvaluatorService permissions,ObjectMapper mapper){
        this.jdbc=jdbc;this.permissions=permissions;this.mapper=mapper;
    }

    @Transactional(readOnly=true)
    public AcademicYearRolloverResponse preview(RbacPrincipal actor,OpenAcademicYearRequest r){
        authorize(actor,r.institutionId()); validateTargetDates(r); validateSource(actor.tenantId(),r);
        Map<String,Integer> counts=counts(actor.tenantId(),r.institutionId(),r.fromSessionId());
        return new AcademicYearRolloverResponse(null,null,true,counts,Map.of(),
                "Preview only. No new year or records have been created. Review the counts, then choose Open next academic year. Contact the institution administrator if a source item is missing.");
    }

    @Transactional
    public AcademicYearRolloverResponse open(RbacPrincipal actor,OpenAcademicYearRequest r){
        authorize(actor,r.institutionId()); validateSource(actor.tenantId(),r);
        validateTargetDates(r);
        UUID t=actor.tenantId(),i=r.institutionId(),to=findOrCreateSession(t,i,r,actor.userAccountId());
        jdbc.update("UPDATE app.academic_session SET is_current=false,updated_by=? WHERE tenant_id=? AND institution_id=? AND is_current=true AND academic_session_id<>?",
                actor.userAccountId(),t,i,to);
        jdbc.update("UPDATE app.academic_session SET status='ACTIVE',is_current=true,updated_by=? WHERE tenant_id=? AND academic_session_id=?",
                actor.userAccountId(),t,to);
        UUID rollover=jdbc.query("INSERT INTO app.academic_year_rollover(tenant_id,rollover_id,institution_id,from_session_id,to_session_id,status,created_by,updated_by) VALUES(?,?,?,?,?,'PREVIEWED',?,?) ON CONFLICT(tenant_id,institution_id,to_session_id) DO NOTHING RETURNING rollover_id",
                (rs,n)->rs.getObject(1,UUID.class),t,UUID.randomUUID(),i,r.fromSessionId(),to,actor.userAccountId(),actor.userAccountId())
                .stream().findFirst().orElseGet(()->jdbc.queryForObject("SELECT rollover_id FROM app.academic_year_rollover WHERE tenant_id=? AND institution_id=? AND to_session_id=?",UUID.class,t,i,to));
        String status=jdbc.queryForObject("SELECT status FROM app.academic_year_rollover WHERE tenant_id=? AND rollover_id=?",String.class,t,rollover);
        if("OPENED".equals(status)){
            String saved=jdbc.queryForObject("SELECT copied_counts::text FROM app.academic_year_rollover WHERE tenant_id=? AND rollover_id=?",String.class,t,rollover);
            return new AcademicYearRolloverResponse(rollover,to,false,read(saved),Map.of(),"This academic year was already opened. Nothing new was created. Review the saved summary or contact the institution administrator.");
        }
        Map<String,Integer> copied=new LinkedHashMap<>(),skipped=new LinkedHashMap<>();
        copySections(t,i,r.fromSessionId(),to,actor.userAccountId(),copied,skipped);
        copyOfferingsAndAllocations(t,i,r.fromSessionId(),to,r.startDate(),r.endDate(),actor.userAccountId(),copied,skipped);
        copyC2BellSchedule(t,i,r.fromSessionId(),to,actor.userAccountId(),copied,skipped);
        copyFeeDrafts(t,i,r.fromSessionId(),to,actor.userAccountId(),copied,skipped);
        copyTimetablePattern(t,i,r.fromSessionId(),to,r.startDate(),r.endDate(),actor.userAccountId(),copied,skipped);
        carryDues(t,i,rollover,r.fromSessionId(),to,copied,skipped);
        copied.put("studentPlacements",count("SELECT count(*) FROM app.student_enrollment WHERE tenant_id=? AND institution_id=? AND academic_session_id=? AND outcome='IN_PROGRESS' AND ended_on IS NULL",t,i,to));
        jdbc.update("UPDATE app.academic_year_rollover SET status='OPENED',copied_counts=?::jsonb,skipped_counts=?::jsonb,updated_by=? WHERE tenant_id=? AND rollover_id=?",write(copied),write(skipped),actor.userAccountId(),t,rollover);
        return new AcademicYearRolloverResponse(rollover,to,false,copied,skipped,
                "The next academic year is open. Sections, subject allocations, bell schedules and fee drafts were copied where available. Fee drafts remain unpublished. Unpaid balances remain on each student's existing fee account and were recorded as carried forward. Review the skipped items and copied drafts before use. Contact the institution administrator if you need help.");
    }

    private void validateTargetDates(OpenAcademicYearRequest r){
        if(r.startDate()==null||r.endDate()==null||!r.endDate().isAfter(r.startDate()))
            throw new BusinessRuleViolationException("ROLLOVER_DATES_INVALID","The next academic year's end date must be after its start date. Correct the dates and contact the institution administrator if they are unclear.");
        if(r.academicYear()==null||r.academicYear()<2000||r.academicYear()>2200)
            throw new BusinessRuleViolationException("ROLLOVER_YEAR_INVALID","Enter a valid academic year between 2000 and 2200. Contact the institution administrator if the year is not listed.");
    }
    private void authorize(RbacPrincipal actor,UUID institution){permissions.authorize(actor,"CALENDAR_MASTER_SET",RbacScope.institution(institution),RbacTarget.NONE);}
    private void validateSource(UUID t,OpenAcademicYearRequest r){
        if(count("SELECT count(*) FROM app.academic_session WHERE tenant_id=? AND academic_session_id=? AND (institution_id=? OR institution_id IS NULL)",t,r.fromSessionId(),r.institutionId())!=1)
            throw new BusinessRuleViolationException("SOURCE_YEAR_NOT_FOUND","The selected previous academic year does not belong to this institution. Choose the correct year or contact the institution administrator.");
        Integer sourceYear=jdbc.queryForObject("SELECT academic_year FROM app.academic_session WHERE tenant_id=? AND academic_session_id=? AND (institution_id=? OR institution_id IS NULL)",Integer.class,t,r.fromSessionId(),r.institutionId());
        if(r.academicYear()!=null&&sourceYear!=null&&r.academicYear()<=sourceYear)
            throw new BusinessRuleViolationException("ROLLOVER_YEAR_NOT_NEXT","Choose an academic year later than the current year. Contact the institution administrator if the academic-year sequence is incorrect.");
    }
    private UUID findOrCreateSession(UUID t,UUID i,OpenAcademicYearRequest r,UUID actor){
        var rows=jdbc.query("SELECT academic_session_id,start_date,end_date,academic_year FROM app.academic_session WHERE tenant_id=? AND institution_id=? AND session_label=?",
                (rs,n)->new Object[]{rs.getObject(1,UUID.class),rs.getDate(2).toLocalDate(),rs.getDate(3).toLocalDate(),rs.getInt(4)},t,i,r.sessionLabel());
        if(!rows.isEmpty()){Object[] x=rows.get(0);if(!r.startDate().equals(x[1])||!r.endDate().equals(x[2])||!java.util.Objects.equals(r.academicYear(),x[3]))throw new BusinessRuleViolationException("TARGET_YEAR_CONFLICT","An academic year with this label already exists with different dates. Review it or contact the institution administrator.");return (UUID)x[0];}
        UUID id=UUID.randomUUID();jdbc.update("INSERT INTO app.academic_session(tenant_id,academic_session_id,institution_id,session_label,start_date,end_date,academic_year,status,is_current,created_by,updated_by) VALUES(?,?,?,?,?,?,?,'ACTIVE',true,?,?)",t,id,i,r.sessionLabel(),r.startDate(),r.endDate(),r.academicYear(),actor,actor);return id;
    }
    private Map<String,Integer> counts(UUID t,UUID i,UUID s){
        Map<String,Integer> m=new LinkedHashMap<>();
        m.put("sections",count("SELECT count(*) FROM app.section WHERE tenant_id=? AND institution_id=? AND academic_session_id=?",t,i,s));
        m.put("courseOfferings",count("SELECT count(*) FROM app.course_offering WHERE tenant_id=? AND institution_id=? AND academic_session_id=?",t,i,s));
        m.put("subjectAllocations",count("SELECT count(*) FROM app.subject_allocation a JOIN app.course_offering o ON o.tenant_id=a.tenant_id AND o.course_offering_id=a.course_offering_id WHERE a.tenant_id=? AND a.institution_id=? AND o.academic_session_id=? AND a.status='ACTIVE'",t,i,s));
        m.put("classGroups",count("SELECT count(*) FROM app.class_group WHERE tenant_id=? AND institution_id=? AND academic_session_id=?",t,i,s));
        m.put("bellSchedules",count("SELECT count(*) FROM app.period_structure WHERE tenant_id=? AND institution_id=? AND academic_session_id=?",t,i,s));
        m.put("bellScheduleSlots",count("SELECT count(*) FROM app.period_slot ps JOIN app.period_structure p ON p.tenant_id=ps.tenant_id AND p.period_structure_id=ps.period_structure_id WHERE p.tenant_id=? AND p.institution_id=? AND p.academic_session_id=?",t,i,s));
        m.put("feeDrafts",count("SELECT count(*) FROM app.fee_structure WHERE tenant_id=? AND institution_id=? AND academic_session_id=? AND status='DRAFT'",t,i,s));
        m.put("feeDraftLines",count("SELECT count(*) FROM app.fee_structure_line l JOIN app.fee_structure f ON f.tenant_id=l.tenant_id AND f.fee_structure_id=l.fee_structure_id WHERE f.tenant_id=? AND f.institution_id=? AND f.academic_session_id=? AND f.status='DRAFT'",t,i,s));
        m.put("feeDraftInstallments",count("SELECT count(*) FROM app.fee_structure_installment x JOIN app.fee_structure f ON f.tenant_id=x.tenant_id AND f.fee_structure_id=x.fee_structure_id WHERE f.tenant_id=? AND f.institution_id=? AND f.academic_session_id=? AND f.status='DRAFT'",t,i,s));
        m.put("timetablePatterns",count("SELECT count(*) FROM app.timetable_slot WHERE tenant_id=? AND institution_id=? AND academic_session_id=? AND status IN ('DRAFT','PUBLISHED')",t,i,s));
        m.put("unpaidDues",count("SELECT count(*) FROM app.student_installment si JOIN app.fee_assignment fa ON fa.tenant_id=si.tenant_id AND fa.fee_assignment_id=si.fee_assignment_id JOIN app.fee_structure fs ON fs.tenant_id=fa.tenant_id AND fs.fee_structure_id=fa.fee_structure_id WHERE si.tenant_id=? AND fs.institution_id=? AND fs.academic_session_id=? AND si.status='UNPAID'",t,i,s));
        return m;
    }
    private int count(String sql,Object...args){Integer n=jdbc.queryForObject(sql,Integer.class,args);return n==null?0:n;}
    private void copySections(UUID t,UUID i,UUID from,UUID to,UUID actor,Map<String,Integer> c,Map<String,Integer>s){
        int src=count("SELECT count(*) FROM app.section WHERE tenant_id=? AND institution_id=? AND academic_session_id=?",t,i,from);
        int n=jdbc.update("INSERT INTO app.section(tenant_id,section_id,institution_id,academic_session_id,semester_id,class_id,section_name,capacity,class_teacher_user_id,status,created_by,updated_by) SELECT x.tenant_id,gen_random_uuid(),x.institution_id,?,x.semester_id,x.class_id,x.section_name,x.capacity,x.class_teacher_user_id,'ACTIVE',?,? FROM app.section x WHERE x.tenant_id=? AND x.institution_id=? AND x.academic_session_id=? AND NOT EXISTS(SELECT 1 FROM app.section y WHERE y.tenant_id=x.tenant_id AND y.institution_id=x.institution_id AND y.academic_session_id=? AND y.class_id IS NOT DISTINCT FROM x.class_id AND y.semester_id IS NOT DISTINCT FROM x.semester_id AND y.section_name=x.section_name)",to,actor,actor,t,i,from,to);
        c.put("sections",n);s.put("sections",Math.max(0,src-n));
    }
    private void copyOfferingsAndAllocations(UUID t,UUID i,UUID from,UUID to,LocalDate targetStart,LocalDate targetEnd,UUID actor,Map<String,Integer> c,Map<String,Integer>s){
        int src=count("SELECT count(*) FROM app.course_offering WHERE tenant_id=? AND institution_id=? AND academic_session_id=?",t,i,from);
        int n=jdbc.update("INSERT INTO app.course_offering(tenant_id,course_offering_id,institution_id,subject_id,academic_session_id,semester_id,class_id,created_by,updated_by) SELECT o.tenant_id,gen_random_uuid(),o.institution_id,o.subject_id,?,o.semester_id,o.class_id,?,? FROM app.course_offering o WHERE o.tenant_id=? AND o.institution_id=? AND o.academic_session_id=? AND NOT EXISTS(SELECT 1 FROM app.course_offering z WHERE z.tenant_id=o.tenant_id AND z.institution_id=o.institution_id AND z.academic_session_id=? AND z.subject_id=o.subject_id AND z.semester_id IS NOT DISTINCT FROM o.semester_id AND z.class_id IS NOT DISTINCT FROM o.class_id)",to,actor,actor,t,i,from,to);
        c.put("courseOfferings",n);s.put("courseOfferings",Math.max(0,src-n));
        int allocationSource=count("SELECT count(*) FROM app.subject_allocation a JOIN app.course_offering o ON o.tenant_id=a.tenant_id AND o.course_offering_id=a.course_offering_id WHERE a.tenant_id=? AND a.institution_id=? AND o.academic_session_id=? AND a.status='ACTIVE'",t,i,from);
        int sectionAllocations=jdbc.update("""
          INSERT INTO app.subject_allocation(tenant_id,subject_allocation_id,institution_id,course_offering_id,section_id,subject_group_id,staff_assignment_id,status,created_by,updated_by)
          SELECT a.tenant_id,gen_random_uuid(),a.institution_id,no.course_offering_id,ns.section_id,NULL,a.staff_assignment_id,'ACTIVE',?,?
            FROM app.subject_allocation a
            JOIN app.course_offering oo ON oo.tenant_id=a.tenant_id AND oo.course_offering_id=a.course_offering_id
            JOIN app.course_offering no ON no.tenant_id=oo.tenant_id AND no.institution_id=oo.institution_id AND no.academic_session_id=? AND no.subject_id=oo.subject_id AND no.semester_id IS NOT DISTINCT FROM oo.semester_id AND no.class_id IS NOT DISTINCT FROM oo.class_id
            JOIN app.section os ON os.tenant_id=a.tenant_id AND os.section_id=a.section_id
            JOIN app.section ns ON ns.tenant_id=os.tenant_id AND ns.institution_id=os.institution_id AND ns.academic_session_id=? AND ns.status='ACTIVE' AND ns.class_id IS NOT DISTINCT FROM os.class_id AND ns.semester_id IS NOT DISTINCT FROM os.semester_id AND ns.section_name=os.section_name
            JOIN app.staff_assignment st ON st.tenant_id=a.tenant_id AND st.staff_assignment_id=a.staff_assignment_id AND st.status='ACTIVE'
                 AND (st.institution_id IS NULL OR st.institution_id=a.institution_id) AND st.effective_from<=? AND (st.effective_to IS NULL OR st.effective_to>=?)
            JOIN app.staff_profile sp ON sp.tenant_id=st.tenant_id AND sp.staff_profile_id=st.staff_profile_id AND sp.employment_status='ACTIVE'
           WHERE a.tenant_id=? AND a.institution_id=? AND oo.academic_session_id=? AND a.section_id IS NOT NULL AND a.status='ACTIVE'
             AND NOT EXISTS(SELECT 1 FROM app.subject_allocation z WHERE z.tenant_id=a.tenant_id AND z.course_offering_id=no.course_offering_id AND z.section_id=ns.section_id AND z.staff_assignment_id=a.staff_assignment_id)
          """,actor,actor,to,to,targetEnd,targetStart,t,i,from);
        int groupAllocations=jdbc.update("""
          INSERT INTO app.subject_allocation(tenant_id,subject_allocation_id,institution_id,course_offering_id,section_id,subject_group_id,staff_assignment_id,status,created_by,updated_by)
          SELECT a.tenant_id,gen_random_uuid(),a.institution_id,no.course_offering_id,NULL,a.subject_group_id,a.staff_assignment_id,'ACTIVE',?,?
            FROM app.subject_allocation a
            JOIN app.course_offering oo ON oo.tenant_id=a.tenant_id AND oo.course_offering_id=a.course_offering_id
            JOIN app.course_offering no ON no.tenant_id=oo.tenant_id AND no.institution_id=oo.institution_id AND no.academic_session_id=? AND no.subject_id=oo.subject_id AND no.semester_id IS NOT DISTINCT FROM oo.semester_id AND no.class_id IS NOT DISTINCT FROM oo.class_id
            JOIN app.subject_group g ON g.tenant_id=a.tenant_id AND g.institution_id=a.institution_id AND g.subject_group_id=a.subject_group_id AND g.status='ACTIVE'
            JOIN app.staff_assignment st ON st.tenant_id=a.tenant_id AND st.staff_assignment_id=a.staff_assignment_id AND st.status='ACTIVE'
                 AND (st.institution_id IS NULL OR st.institution_id=a.institution_id) AND st.effective_from<=? AND (st.effective_to IS NULL OR st.effective_to>=?)
            JOIN app.staff_profile sp ON sp.tenant_id=st.tenant_id AND sp.staff_profile_id=st.staff_profile_id AND sp.employment_status='ACTIVE'
           WHERE a.tenant_id=? AND a.institution_id=? AND oo.academic_session_id=? AND a.section_id IS NULL AND a.subject_group_id IS NOT NULL AND a.status='ACTIVE'
             AND NOT EXISTS(SELECT 1 FROM app.subject_allocation z WHERE z.tenant_id=a.tenant_id AND z.course_offering_id=no.course_offering_id AND z.subject_group_id=a.subject_group_id AND z.staff_assignment_id=a.staff_assignment_id)
          """,actor,actor,to,targetEnd,targetStart,t,i,from);
        int copied=sectionAllocations+groupAllocations;
        c.put("subjectAllocations",copied);s.put("subjectAllocations",Math.max(0,allocationSource-copied));
    }
    private void copyC2BellSchedule(UUID t,UUID i,UUID from,UUID to,UUID actor,Map<String,Integer> c,Map<String,Integer>s){
        int src=count("SELECT count(*) FROM app.period_structure WHERE tenant_id=? AND institution_id=? AND academic_session_id=?",t,i,from);
        int groupSource=count("SELECT count(*) FROM app.class_group WHERE tenant_id=? AND institution_id=? AND academic_session_id=?",t,i,from);
        int groups=jdbc.update("""
          INSERT INTO app.class_group(tenant_id,class_group_id,institution_id,academic_session_id,group_name,display_order,created_by,updated_by)
          SELECT g.tenant_id,gen_random_uuid(),g.institution_id,?,g.group_name,g.display_order,?,?
            FROM app.class_group g WHERE g.tenant_id=? AND g.institution_id=? AND g.academic_session_id=?
             AND NOT EXISTS(SELECT 1 FROM app.class_group z WHERE z.tenant_id=g.tenant_id AND z.institution_id=g.institution_id AND z.academic_session_id=? AND z.group_name=g.group_name)
          """,to,actor,actor,t,i,from,to);
        c.put("classGroups",groups);s.put("classGroups",Math.max(0,groupSource-groups));
        int groupMembers=jdbc.update("""
          INSERT INTO app.class_group_member(tenant_id,class_group_member_id,institution_id,academic_session_id,class_group_id,class_id,created_by)
          SELECT m.tenant_id,gen_random_uuid(),m.institution_id,?,ng.class_group_id,m.class_id,?
            FROM app.class_group_member m
            JOIN app.class_group og ON og.tenant_id=m.tenant_id AND og.class_group_id=m.class_group_id
            JOIN app.class_group ng ON ng.tenant_id=og.tenant_id AND ng.institution_id=og.institution_id
                 AND ng.academic_session_id=? AND ng.group_name=og.group_name
           WHERE m.tenant_id=? AND m.institution_id=? AND m.academic_session_id=?
          ON CONFLICT DO NOTHING
          """,to,actor,to,t,i,from);
        c.put("classGroupMembers",groupMembers);
        int p=jdbc.update("""
          INSERT INTO app.period_structure(tenant_id,period_structure_id,institution_id,academic_session_id,structure_name,institution_type,class_group_id,program_id,program_year_id,semester_id,working_days,created_by,updated_by)
          SELECT x.tenant_id,gen_random_uuid(),x.institution_id,?,x.structure_name,x.institution_type,ng.class_group_id,x.program_id,x.program_year_id,x.semester_id,x.working_days,?,?
            FROM app.period_structure x
            LEFT JOIN app.class_group og ON og.tenant_id=x.tenant_id AND og.class_group_id=x.class_group_id
            LEFT JOIN app.class_group ng ON ng.tenant_id=og.tenant_id AND ng.institution_id=og.institution_id
                 AND ng.academic_session_id=? AND ng.group_name=og.group_name
           WHERE x.tenant_id=? AND x.institution_id=? AND x.academic_session_id=?
             AND (x.class_group_id IS NULL OR ng.class_group_id IS NOT NULL)
             AND NOT EXISTS(SELECT 1 FROM app.period_structure z WHERE z.tenant_id=x.tenant_id AND z.institution_id=x.institution_id AND z.academic_session_id=? AND ((x.class_group_id IS NOT NULL AND z.class_group_id=ng.class_group_id) OR (x.program_id IS NOT NULL AND z.program_id=x.program_id AND z.program_year_id IS NOT DISTINCT FROM x.program_year_id AND z.semester_id IS NOT DISTINCT FROM x.semester_id)))
          """,to,actor,actor,to,t,i,from,to);
        int slotSource=count("SELECT count(*) FROM app.period_slot ps JOIN app.period_structure p ON p.tenant_id=ps.tenant_id AND p.period_structure_id=ps.period_structure_id WHERE p.tenant_id=? AND p.institution_id=? AND p.academic_session_id=?",t,i,from);
        int slotCopied=jdbc.update("""
          INSERT INTO app.period_slot(tenant_id,period_slot_id,institution_id,period_structure_id,slot_order,period_no,start_time,end_time,is_break,break_label,created_by,updated_by)
          SELECT s.tenant_id,gen_random_uuid(),s.institution_id,np.period_structure_id,s.slot_order,s.period_no,s.start_time,s.end_time,s.is_break,s.break_label,?,?
            FROM app.period_slot s
            JOIN app.period_structure op ON op.tenant_id=s.tenant_id AND op.period_structure_id=s.period_structure_id
            LEFT JOIN app.class_group og ON og.tenant_id=op.tenant_id AND og.class_group_id=op.class_group_id
            LEFT JOIN app.class_group ng ON ng.tenant_id=og.tenant_id AND ng.institution_id=og.institution_id AND ng.academic_session_id=? AND ng.group_name=og.group_name
            JOIN app.period_structure np ON np.tenant_id=op.tenant_id AND np.institution_id=op.institution_id AND np.academic_session_id=?
                 AND ((op.class_group_id IS NOT NULL AND np.class_group_id=ng.class_group_id)
                   OR (op.program_id IS NOT NULL AND np.program_id=op.program_id AND np.program_year_id IS NOT DISTINCT FROM op.program_year_id AND np.semester_id IS NOT DISTINCT FROM op.semester_id))
           WHERE s.tenant_id=? AND op.institution_id=? AND op.academic_session_id=?
          ON CONFLICT DO NOTHING
          """,actor,actor,to,to,t,i,from);
        c.put("bellScheduleSlots",slotCopied);s.put("bellScheduleSlots",Math.max(0,slotSource-slotCopied));
        c.put("bellSchedules",p);s.put("bellSchedules",Math.max(0,src-p));
    }
    private void copyFeeDrafts(UUID t,UUID i,UUID from,UUID to,UUID actor,Map<String,Integer> c,Map<String,Integer>s){
        int src=count("SELECT count(*) FROM app.fee_structure WHERE tenant_id=? AND institution_id=? AND academic_session_id=? AND status='DRAFT'",t,i,from);
        int n=jdbc.update("INSERT INTO app.fee_structure(tenant_id,fee_structure_id,institution_id,academic_session_id,program_year_id,class_id,semester_id,fee_policy_id,version_no,status,created_by,updated_by) SELECT f.tenant_id,gen_random_uuid(),f.institution_id,?,f.program_year_id,f.class_id,f.semester_id,f.fee_policy_id,f.version_no,'DRAFT',?,? FROM app.fee_structure f WHERE f.tenant_id=? AND f.institution_id=? AND f.academic_session_id=? AND f.status='DRAFT' AND NOT EXISTS(SELECT 1 FROM app.fee_structure z WHERE z.tenant_id=f.tenant_id AND z.institution_id=f.institution_id AND z.academic_session_id=? AND z.program_year_id IS NOT DISTINCT FROM f.program_year_id AND z.class_id IS NOT DISTINCT FROM f.class_id AND z.semester_id IS NOT DISTINCT FROM f.semester_id AND z.fee_policy_id=f.fee_policy_id AND z.version_no=f.version_no)",to,actor,actor,t,i,from,to);
        int lineSource=count("SELECT count(*) FROM app.fee_structure_line l JOIN app.fee_structure f ON f.tenant_id=l.tenant_id AND f.fee_structure_id=l.fee_structure_id WHERE f.tenant_id=? AND f.institution_id=? AND f.academic_session_id=? AND f.status='DRAFT'",t,i,from);
        int lines=jdbc.update("INSERT INTO app.fee_structure_line(tenant_id,fee_structure_line_id,institution_id,fee_structure_id,fee_head_id,amount,fee_exception_id,created_by,updated_by) SELECT l.tenant_id,gen_random_uuid(),l.institution_id,n.fee_structure_id,l.fee_head_id,l.amount,l.fee_exception_id,?,? FROM app.fee_structure_line l JOIN app.fee_structure o ON o.tenant_id=l.tenant_id AND o.fee_structure_id=l.fee_structure_id JOIN app.fee_structure n ON n.tenant_id=o.tenant_id AND n.institution_id=o.institution_id AND n.academic_session_id=? AND n.program_year_id IS NOT DISTINCT FROM o.program_year_id AND n.class_id IS NOT DISTINCT FROM o.class_id AND n.semester_id IS NOT DISTINCT FROM o.semester_id AND n.fee_policy_id=o.fee_policy_id AND n.version_no=o.version_no WHERE l.tenant_id=? AND o.institution_id=? AND o.academic_session_id=? AND o.status='DRAFT' AND NOT EXISTS(SELECT 1 FROM app.fee_structure_line z WHERE z.tenant_id=l.tenant_id AND z.fee_structure_id=n.fee_structure_id AND z.fee_head_id=l.fee_head_id)",actor,actor,to,t,i,from);
        int installmentSource=count("SELECT count(*) FROM app.fee_structure_installment x JOIN app.fee_structure f ON f.tenant_id=x.tenant_id AND f.fee_structure_id=x.fee_structure_id WHERE f.tenant_id=? AND f.institution_id=? AND f.academic_session_id=? AND f.status='DRAFT'",t,i,from);
        int installments=jdbc.update("INSERT INTO app.fee_structure_installment(tenant_id,installment_template_id,institution_id,fee_structure_id,installment_no,due_date,amount,created_by,updated_by) SELECT x.tenant_id,gen_random_uuid(),x.institution_id,n.fee_structure_id,x.installment_no,x.due_date,x.amount,?,? FROM app.fee_structure_installment x JOIN app.fee_structure o ON o.tenant_id=x.tenant_id AND o.fee_structure_id=x.fee_structure_id JOIN app.fee_structure n ON n.tenant_id=o.tenant_id AND n.institution_id=o.institution_id AND n.academic_session_id=? AND n.program_year_id IS NOT DISTINCT FROM o.program_year_id AND n.class_id IS NOT DISTINCT FROM o.class_id AND n.semester_id IS NOT DISTINCT FROM o.semester_id AND n.fee_policy_id=o.fee_policy_id AND n.version_no=o.version_no WHERE x.tenant_id=? AND o.institution_id=? AND o.academic_session_id=? AND o.status='DRAFT' AND NOT EXISTS(SELECT 1 FROM app.fee_structure_installment z WHERE z.tenant_id=x.tenant_id AND z.fee_structure_id=n.fee_structure_id AND z.installment_no=x.installment_no)",actor,actor,to,t,i,from);
        c.put("feeDrafts",n);s.put("feeDrafts",Math.max(0,src-n));c.put("feeDraftLines",lines);s.put("feeDraftLines",Math.max(0,lineSource-lines));c.put("feeDraftInstallments",installments);s.put("feeDraftInstallments",Math.max(0,installmentSource-installments));
    }

    private void copyTimetablePattern(UUID t,UUID i,UUID from,UUID to,LocalDate start,LocalDate end,UUID actor,Map<String,Integer> c,Map<String,Integer>s){
        int src=count("SELECT count(*) FROM app.timetable_slot WHERE tenant_id=? AND institution_id=? AND academic_session_id=? AND status IN ('DRAFT','PUBLISHED')",t,i,from);
        int sectionSlots=jdbc.update("""
          INSERT INTO app.timetable_slot(tenant_id,timetable_slot_id,institution_id,academic_session_id,section_id,subject_group_id,subject_allocation_id,day_of_week,period_no,start_time,end_time,room_label,teacher_id,room_id,is_online,status,supersedes_slot_id,valid_from,valid_to,created_by,updated_by)
          SELECT ts.tenant_id,gen_random_uuid(),ts.institution_id,?,ns.section_id,NULL,na.subject_allocation_id,ts.day_of_week,ts.period_no,ts.start_time,ts.end_time,ts.room_label,ts.teacher_id,
                 CASE WHEN room.status='ACTIVE' THEN ts.room_id ELSE NULL END,ts.is_online,'DRAFT',NULL,?,?,?,?
            FROM app.timetable_slot ts
            JOIN app.section os ON os.tenant_id=ts.tenant_id AND os.section_id=ts.section_id
            JOIN app.section ns ON ns.tenant_id=os.tenant_id AND ns.institution_id=os.institution_id AND ns.academic_session_id=? AND ns.status='ACTIVE'
                 AND ns.class_id IS NOT DISTINCT FROM os.class_id AND ns.semester_id IS NOT DISTINCT FROM os.semester_id AND ns.section_name=os.section_name
            JOIN app.subject_allocation oa ON oa.tenant_id=ts.tenant_id AND oa.subject_allocation_id=ts.subject_allocation_id AND oa.status='ACTIVE'
            JOIN app.course_offering oo ON oo.tenant_id=oa.tenant_id AND oo.course_offering_id=oa.course_offering_id
            JOIN app.course_offering no ON no.tenant_id=oo.tenant_id AND no.institution_id=oo.institution_id AND no.academic_session_id=?
                 AND no.subject_id=oo.subject_id AND no.semester_id IS NOT DISTINCT FROM oo.semester_id AND no.class_id IS NOT DISTINCT FROM oo.class_id
            JOIN app.subject_allocation na ON na.tenant_id=oa.tenant_id AND na.course_offering_id=no.course_offering_id
                 AND na.section_id=ns.section_id AND na.staff_assignment_id=oa.staff_assignment_id AND na.status='ACTIVE'
            JOIN app.staff_assignment st ON st.tenant_id=oa.tenant_id AND st.staff_assignment_id=oa.staff_assignment_id
                 AND st.status='ACTIVE' AND (st.institution_id IS NULL OR st.institution_id=?)
                 AND st.effective_from<=? AND (st.effective_to IS NULL OR st.effective_to>=?)
            JOIN app.staff_profile sp ON sp.tenant_id=st.tenant_id AND sp.staff_profile_id=st.staff_profile_id AND sp.employment_status='ACTIVE'
            LEFT JOIN app.room room ON room.tenant_id=ts.tenant_id AND room.institution_id=ts.institution_id AND room.room_id=ts.room_id
           WHERE ts.tenant_id=? AND ts.institution_id=? AND ts.academic_session_id=? AND ts.status IN ('DRAFT','PUBLISHED')
             AND ts.section_id IS NOT NULL
             AND (ts.room_id IS NULL OR room.status='ACTIVE')
             AND NOT EXISTS(SELECT 1 FROM app.timetable_slot z WHERE z.tenant_id=ts.tenant_id AND z.academic_session_id=?
                  AND z.section_id=ns.section_id AND z.subject_allocation_id=na.subject_allocation_id
                  AND z.day_of_week=ts.day_of_week AND z.period_no=ts.period_no)
          """,to,start,end,actor,actor,to,to,i,end,start,t,i,from,to);
        int groupSlots=jdbc.update("""
          INSERT INTO app.timetable_slot(tenant_id,timetable_slot_id,institution_id,academic_session_id,section_id,subject_group_id,subject_allocation_id,day_of_week,period_no,start_time,end_time,room_label,teacher_id,room_id,is_online,status,supersedes_slot_id,valid_from,valid_to,created_by,updated_by)
          SELECT ts.tenant_id,gen_random_uuid(),ts.institution_id,?,NULL,ts.subject_group_id,na.subject_allocation_id,ts.day_of_week,ts.period_no,ts.start_time,ts.end_time,ts.room_label,ts.teacher_id,
                 CASE WHEN room.status='ACTIVE' THEN ts.room_id ELSE NULL END,ts.is_online,'DRAFT',NULL,?,?,?,?
            FROM app.timetable_slot ts
            JOIN app.subject_group g ON g.tenant_id=ts.tenant_id AND g.institution_id=ts.institution_id AND g.subject_group_id=ts.subject_group_id AND g.status='ACTIVE'
            JOIN app.subject_allocation oa ON oa.tenant_id=ts.tenant_id AND oa.subject_allocation_id=ts.subject_allocation_id
                 AND oa.section_id IS NULL AND oa.subject_group_id=ts.subject_group_id AND oa.status='ACTIVE'
            JOIN app.course_offering oo ON oo.tenant_id=oa.tenant_id AND oo.course_offering_id=oa.course_offering_id
            JOIN app.course_offering no ON no.tenant_id=oo.tenant_id AND no.institution_id=oo.institution_id AND no.academic_session_id=?
                 AND no.subject_id=oo.subject_id AND no.semester_id IS NOT DISTINCT FROM oo.semester_id AND no.class_id IS NOT DISTINCT FROM oo.class_id
            JOIN app.subject_allocation na ON na.tenant_id=oa.tenant_id AND na.course_offering_id=no.course_offering_id
                 AND na.section_id IS NULL AND na.subject_group_id=oa.subject_group_id
                 AND na.staff_assignment_id=oa.staff_assignment_id AND na.status='ACTIVE'
            JOIN app.staff_assignment st ON st.tenant_id=oa.tenant_id AND st.staff_assignment_id=oa.staff_assignment_id
                 AND st.status='ACTIVE' AND (st.institution_id IS NULL OR st.institution_id=?)
                 AND st.effective_from<=? AND (st.effective_to IS NULL OR st.effective_to>=?)
            JOIN app.staff_profile sp ON sp.tenant_id=st.tenant_id AND sp.staff_profile_id=st.staff_profile_id AND sp.employment_status='ACTIVE'
            LEFT JOIN app.room room ON room.tenant_id=ts.tenant_id AND room.institution_id=ts.institution_id AND room.room_id=ts.room_id
           WHERE ts.tenant_id=? AND ts.institution_id=? AND ts.academic_session_id=? AND ts.status IN ('DRAFT','PUBLISHED')
             AND ts.section_id IS NULL AND ts.subject_group_id IS NOT NULL
             AND (ts.room_id IS NULL OR room.status='ACTIVE')
             AND NOT EXISTS(SELECT 1 FROM app.timetable_slot z WHERE z.tenant_id=ts.tenant_id AND z.academic_session_id=?
                  AND z.subject_group_id=ts.subject_group_id AND z.subject_allocation_id=na.subject_allocation_id
                  AND z.day_of_week=ts.day_of_week AND z.period_no=ts.period_no)
          """,to,start,end,actor,actor,to,i,end,start,t,i,from,to);
        int copied=sectionSlots+groupSlots;
        c.put("timetablePatterns",copied);s.put("timetablePatterns",Math.max(0,src-copied));
    }

    private void carryDues(UUID t,UUID i,UUID run,UUID from,UUID to,Map<String,Integer> c,Map<String,Integer>s){
        int src=count("SELECT count(*) FROM app.student_installment si JOIN app.fee_assignment fa ON fa.tenant_id=si.tenant_id AND fa.fee_assignment_id=si.fee_assignment_id JOIN app.fee_structure fs ON fs.tenant_id=fa.tenant_id AND fs.fee_structure_id=fa.fee_structure_id WHERE si.tenant_id=? AND fs.institution_id=? AND fs.academic_session_id=? AND si.status='UNPAID'",t,i,from);
        int n=jdbc.update("INSERT INTO app.academic_year_dues_carry(tenant_id,dues_carry_id,institution_id,rollover_id,source_installment_id,target_session_id,student_fee_account_id) SELECT si.tenant_id,gen_random_uuid(),?, ?,si.student_installment_id,?,fa.student_fee_account_id FROM app.student_installment si JOIN app.fee_assignment fa ON fa.tenant_id=si.tenant_id AND fa.fee_assignment_id=si.fee_assignment_id JOIN app.fee_structure fs ON fs.tenant_id=fa.tenant_id AND fs.fee_structure_id=fa.fee_structure_id WHERE si.tenant_id=? AND fs.institution_id=? AND fs.academic_session_id=? AND si.status='UNPAID' ON CONFLICT(tenant_id,source_installment_id,target_session_id) DO NOTHING",i,run,to,t,i,from);
        c.put("unpaidDuesCarried",n);s.put("unpaidDuesAlreadyCarried",Math.max(0,src-n));
    }
    private String write(Map<String,Integer> m){try{return mapper.writeValueAsString(m);}catch(Exception e){throw new IllegalStateException("Unable to prepare rollover summary.");}}
    private Map<String,Integer> read(String j){try{return mapper.readValue(j,mapper.getTypeFactory().constructMapType(LinkedHashMap.class,String.class,Integer.class));}catch(Exception e){return Map.of();}}
}
