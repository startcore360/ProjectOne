package com.edu360.api.academic.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Base64;
import java.util.HexFormat;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.exception.BusinessRuleViolationException;
import com.edu360.api.exception.ResourceNotFoundException;
import com.edu360.api.exception.UnauthorizedException;
import com.edu360.api.rbac.PermissionEvaluatorService;
import com.edu360.api.rbac.RbacPrincipal;
import com.edu360.api.rbac.RbacScope;
import com.edu360.api.rbac.RbacTarget;
import com.edu360.api.rbac.UserRoleAssignment;

@Service
public class TimetableService {
    private final JdbcTemplate jdbc;
    private final PermissionEvaluatorService permissions;
    private final SecureRandom random = new SecureRandom();

    public TimetableService(JdbcTemplate jdbc, PermissionEvaluatorService permissions) {
        this.jdbc = jdbc;
        this.permissions = permissions;
    }

    private SubstituteCovers covers;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setCovers(SubstituteCovers covers) { this.covers = covers; }

    private static final String[] DAY_NAMES={"","Monday","Tuesday","Wednesday","Thursday","Friday","Saturday","Sunday"};

    /**
     * The school's weekly pattern decides which periods can exist (migrations 140/141): no period on a day that is
     * off EVERY week, and on a half day only periods 1..half_day_periods. A day that is off only on alternate weeks
     * (1st/3rd/5th or 2nd/4th) stays allowed: the other weeks are working days and the calendar marks the off ones.
     * The automatic draft (TimetableGenerationService) applies the same rule, so both ways of building agree.
     */
    void ensureSchoolDay(UUID tenantId,UUID institutionId,int dayOfWeek,int periodNo){
        List<Map<String,Object>> rules=jdbc.queryForList("""
            SELECT day_type,half_day_periods FROM app.weekly_off_rule
             WHERE tenant_id=? AND institution_id=? AND day_of_week=? AND occurrence='ALL'
               AND (effective_to IS NULL OR effective_to>=current_date)
            """,tenantId,institutionId,dayOfWeek);
        String day=dayOfWeek>=1&&dayOfWeek<=7?DAY_NAMES[dayOfWeek]:"This day";
        for(Map<String,Object> rule:rules){
            if("OFF".equals(rule.get("day_type")))
                throw new BusinessRuleViolationException("WEEKLY_OFF_DAY",
                    day+" is a weekly off, so no period can be added on it. Change the weekly off in Calendar if this is wrong.");
        }
        Integer limit=rules.stream().filter(r->"HALF_DAY".equals(r.get("day_type"))&&r.get("half_day_periods")!=null)
            .map(r->((Number)r.get("half_day_periods")).intValue()).min(Integer::compare).orElse(null);
        if(limit!=null&&periodNo>limit)
            throw new BusinessRuleViolationException("HALF_DAY_PERIOD_LIMIT",
                day+" is a half day: only periods 1 to "+limit+" are held. Pick an earlier period.");
    }

    @Transactional
    public Map<String,Object> createRoom(UUID tenantId,TenantPrincipal actor,UUID institutionId,String roomNumber,
            String building,int capacity,String roomType) {
        authorize(tenantId,actor,"STRUCTURE_MANAGE",institutionId,activeDepartmentScope(tenantId,actor));
        String name = building == null || building.isBlank() ? roomNumber.trim() : roomNumber.trim() + " (" + building.trim() + ")";
        String kind = switch (roomType) {
            case "LAB" -> "LAB";
            case "AUDITORIUM", "LECTURE_HALL" -> "HALL";
            default -> "CLASSROOM";
        };
        UUID id=UUID.randomUUID();
        jdbc.update("""
            INSERT INTO app.room(tenant_id,room_id,institution_id,name,kind,capacity,created_by,updated_by)
            VALUES (?,?,?,?,?,?,?,?)
            """,tenantId,id,institutionId,name,kind,capacity,actor.userAccountId(),actor.userAccountId());
        return jdbc.queryForMap("SELECT room_id,name AS room_number,NULL::text AS building,capacity,kind AS room_type,status FROM app.room WHERE tenant_id=? AND room_id=?",tenantId,id);
    }

    @Transactional(readOnly=true)
    public List<Map<String,Object>> listRooms(UUID tenantId,TenantPrincipal actor,UUID institutionId) {
        authorize(tenantId,actor,"TIMETABLE_VIEW",institutionId,activeDepartmentScope(tenantId,actor));
        return jdbc.queryForList("""
            SELECT room_id,name AS room_number,NULL::text AS building,capacity,kind AS room_type,status
              FROM app.room WHERE tenant_id=? AND institution_id=? AND status='ACTIVE'
             ORDER BY name
            """,tenantId,institutionId);
    }

    @Transactional
    public Map<String,Object> createSlot(UUID tenantId,TenantPrincipal actor,UUID institutionId,UUID sectionId,
            UUID subjectGroupId,UUID subjectAllocationId,int periodNo,int dayOfWeek,String startTime,String endTime,
            UUID roomId,boolean isOnline,LocalDate validFrom,LocalDate validTo) {
        UUID academicSessionId=jdbc.query("""
            SELECT co.academic_session_id FROM app.subject_allocation sa
              JOIN app.course_offering co ON co.tenant_id=sa.tenant_id AND co.institution_id=sa.institution_id
               AND co.course_offering_id=sa.course_offering_id
             WHERE sa.tenant_id=? AND sa.institution_id=? AND sa.subject_allocation_id=? AND sa.status='ACTIVE'
            """,rs->rs.next()?rs.getObject(1,UUID.class):null,tenantId,institutionId,subjectAllocationId);
        if(academicSessionId==null)throw new ResourceNotFoundException("Active subject allocation not found.");
        UUID departmentId=sectionId!=null?departmentForSection(tenantId,institutionId,sectionId)
            :departmentForAllocation(tenantId,institutionId,subjectAllocationId);
        authorize(tenantId,actor,"TIMETABLE_BUILD",institutionId,departmentId);
        ensureInsideSchoolYear(tenantId,institutionId,academicSessionId,validFrom,validTo);
        ensureSchoolDay(tenantId,institutionId,dayOfWeek,periodNo);
        ensureActiveRoom(tenantId,institutionId,roomId);
        ensureNoClash(tenantId,institutionId,academicSessionId,null,null,false,sectionId,subjectGroupId,
            subjectAllocationId,roomId,dayOfWeek,periodNo,LocalTime.parse(startTime),LocalTime.parse(endTime),validFrom,validTo);
        UUID id=UUID.randomUUID();
        jdbc.update("""
            INSERT INTO app.timetable_slot(tenant_id,timetable_slot_id,institution_id,academic_session_id,
             section_id,subject_group_id,subject_allocation_id,period_no,day_of_week,start_time,end_time,
             room_id,is_online,valid_from,valid_to,status,created_by,updated_by)
            VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,'DRAFT',?,?)
            """,tenantId,id,institutionId,academicSessionId,sectionId,subjectGroupId,subjectAllocationId,
            periodNo,dayOfWeek,LocalTime.parse(startTime),LocalTime.parse(endTime),roomId,isOnline,validFrom,validTo,
            actor.userAccountId(),actor.userAccountId());
        return slot(tenantId,id);
    }

    @Transactional
    public Map<String,Object> updateSlot(UUID tenantId,TenantPrincipal actor,UUID institutionId,UUID slotId,
            int dayOfWeek,int periodNo,String startTime,String endTime,UUID roomId) {
        Map<String,Object> existing;
        try{existing=jdbc.queryForMap("""
            SELECT section_id,subject_group_id,subject_allocation_id,status,academic_session_id,generation_run_id,
                   valid_from,valid_to FROM app.timetable_slot
             WHERE tenant_id=? AND institution_id=? AND timetable_slot_id=?
            """,tenantId,institutionId,slotId);}
        catch(org.springframework.dao.EmptyResultDataAccessException ex){throw new ResourceNotFoundException("Timetable slot not found.");}
        UUID sectionId=(UUID)existing.get("section_id");
        UUID allocationId=(UUID)existing.get("subject_allocation_id");
        UUID departmentId=sectionId!=null?departmentForSection(tenantId,institutionId,sectionId)
            :departmentForAllocation(tenantId,institutionId,allocationId);
        authorize(tenantId,actor,"TIMETABLE_BUILD",institutionId,departmentId);
        ensureSchoolDay(tenantId,institutionId,dayOfWeek,periodNo);
        ensureActiveRoom(tenantId,institutionId,roomId);
        if(!"DRAFT".equals(existing.get("status")))throw new BusinessRuleViolationException("PUBLISHED_SLOT_IMMUTABLE","Only draft timetable slots can be moved. Supersede and republish a published slot.");
        ensureNoClash(tenantId,institutionId,(UUID)existing.get("academic_session_id"),slotId,
            (UUID)existing.get("generation_run_id"),false,sectionId,(UUID)existing.get("subject_group_id"),allocationId,
            roomId,dayOfWeek,periodNo,LocalTime.parse(startTime),LocalTime.parse(endTime),
            toLocalDate(existing.get("valid_from")),toLocalDate(existing.get("valid_to")));
        int updated=jdbc.update("""
            UPDATE app.timetable_slot SET day_of_week=?,period_no=?,start_time=?,end_time=?,room_id=?,updated_by=?
             WHERE tenant_id=? AND institution_id=? AND timetable_slot_id=? AND status='DRAFT'
            """,dayOfWeek,periodNo,LocalTime.parse(startTime),LocalTime.parse(endTime),roomId,
            actor.userAccountId(),tenantId,institutionId,slotId);
        if(updated==0)throw new ResourceNotFoundException("Draft timetable slot not found.");
        // Moved to another weekday: links for the old day would open on a day without this class.
        jdbc.update("""
            UPDATE app.meeting_link SET status='CANCELLED',updated_by=? WHERE tenant_id=? AND timetable_slot_id=?
             AND status='CREATED' AND occurrence_date>=CURRENT_DATE AND EXTRACT(ISODOW FROM occurrence_date)<>?
            """,actor.userAccountId(),tenantId,slotId,dayOfWeek);
        return slot(tenantId,slotId);
    }

    /** A link is for one class, so its date must be a day on which the period is held. */
    void requireClassDay(int weekday,LocalDate date){
        if(date.getDayOfWeek().getValue()!=weekday)
            throw new BusinessRuleViolationException("MEETING_DATE_WRONG_DAY","This class is held on "+DAY_NAMES[weekday]+", but the chosen date is a "
                +DAY_NAMES[date.getDayOfWeek().getValue()]+". Choose a "+DAY_NAMES[weekday]+".","occurrenceDate");
    }

    /** The problems the timetable builder must fix, in plain words; see {@link TimetableProblemFinder}. */
    @Transactional(readOnly=true)
    public List<Map<String,Object>> problems(UUID tenantId,TenantPrincipal actor,UUID institutionId,UUID sessionId){
        authorize(tenantId,actor,"TIMETABLE_BUILD",institutionId,null);
        List<TimetableProblemFinder.Period> periods=jdbc.query("""
            SELECT ts.timetable_slot_id,ts.section_id,ts.subject_group_id,ts.room_id,
                   COALESCE(ts.teacher_id,st.staff_profile_id) AS teacher_id,ts.day_of_week,ts.period_no,
                   ts.start_time,ts.end_time,ts.valid_from,ts.valid_to,ts.status,ts.generation_run_id,gr.status AS run_status,
                   sub.subject_name,sp.full_name AS teacher_name,
                   COALESCE(NULLIF(trim(COALESCE(sc.class_name,'')||' - '||COALESCE(sec.section_name,'')),'-'),sg.group_name,'a class') AS class_name,
                   COALESCE(r.name,ts.room_label) AS room_name
              FROM app.timetable_slot ts
              JOIN app.subject_allocation sa ON sa.tenant_id=ts.tenant_id AND sa.subject_allocation_id=ts.subject_allocation_id
              JOIN app.course_offering co ON co.tenant_id=sa.tenant_id AND co.course_offering_id=sa.course_offering_id
              JOIN app.subject sub ON sub.tenant_id=co.tenant_id AND sub.subject_id=co.subject_id
              LEFT JOIN app.staff_assignment st ON st.tenant_id=sa.tenant_id AND st.staff_assignment_id=sa.staff_assignment_id
              LEFT JOIN app.staff_profile sp ON sp.tenant_id=ts.tenant_id AND sp.staff_profile_id=COALESCE(ts.teacher_id,st.staff_profile_id)
              LEFT JOIN app.section sec ON sec.tenant_id=ts.tenant_id AND sec.section_id=ts.section_id
              LEFT JOIN app.school_class sc ON sc.tenant_id=sec.tenant_id AND sc.class_id=sec.class_id
              LEFT JOIN app.subject_group sg ON sg.tenant_id=ts.tenant_id AND sg.subject_group_id=ts.subject_group_id
              LEFT JOIN app.room r ON r.tenant_id=ts.tenant_id AND r.room_id=ts.room_id
              LEFT JOIN app.timetable_generation_run gr ON gr.tenant_id=ts.tenant_id AND gr.generation_run_id=ts.generation_run_id
             WHERE ts.tenant_id=? AND ts.institution_id=? AND (?::uuid IS NULL OR ts.academic_session_id=?)
               AND ts.status IN ('DRAFT','PUBLISHED')
             ORDER BY ts.day_of_week,ts.start_time,ts.period_no
            """,(rs,n)->new TimetableProblemFinder.Period(rs.getObject("timetable_slot_id",UUID.class),
                rs.getObject("section_id",UUID.class),rs.getObject("subject_group_id",UUID.class),
                rs.getObject("room_id",UUID.class),rs.getObject("teacher_id",UUID.class),rs.getInt("day_of_week"),
                rs.getInt("period_no"),toLocalTime(rs.getObject("start_time")),toLocalTime(rs.getObject("end_time")),
                toLocalDate(rs.getObject("valid_from")),toLocalDate(rs.getObject("valid_to")),rs.getString("status"),
                rs.getObject("generation_run_id",UUID.class),rs.getString("run_status"),rs.getString("subject_name"),
                rs.getString("teacher_name"),rs.getString("class_name"),rs.getString("room_name")),
            tenantId,institutionId,sessionId,sessionId);
        List<TimetableProblemFinder.DraftRun> drafts=jdbc.query("""
            SELECT generation_run_id,COALESCE(unplaced_period_count,0) AS unplaced FROM app.timetable_generation_run
             WHERE tenant_id=? AND institution_id=? AND (?::uuid IS NULL OR academic_session_id=?) AND status='DRAFT'
            """,(rs,n)->new TimetableProblemFinder.DraftRun(rs.getObject("generation_run_id",UUID.class),rs.getInt("unplaced")),
            tenantId,institutionId,sessionId,sessionId);
        return TimetableProblemFinder.find(periods,drafts,LocalDate.now());
    }

    /**
     * Puts a period of a made timetable that was published on its own back into that timetable's draft, so it is
     * published with the whole timetable. Allowed only before the period starts (so no attendance can depend on
     * it) and only while its made timetable is still a draft.
     */
    @Transactional
    public Map<String,Object> returnToDraft(UUID tenantId,TenantPrincipal actor,UUID institutionId,UUID slotId){
        Map<String,Object> row;
        try{row=jdbc.queryForMap("""
            SELECT ts.section_id,ts.subject_allocation_id,ts.status,ts.valid_from,ts.generation_run_id,gr.status AS run_status
              FROM app.timetable_slot ts
              LEFT JOIN app.timetable_generation_run gr ON gr.tenant_id=ts.tenant_id AND gr.generation_run_id=ts.generation_run_id
             WHERE ts.tenant_id=? AND ts.institution_id=? AND ts.timetable_slot_id=?
            """,tenantId,institutionId,slotId);}
        catch(org.springframework.dao.EmptyResultDataAccessException ex){throw new ResourceNotFoundException("Timetable slot not found.");}
        UUID section=(UUID)row.get("section_id"), allocation=(UUID)row.get("subject_allocation_id");
        UUID department=section!=null?departmentForSection(tenantId,institutionId,section):departmentForAllocation(tenantId,institutionId,allocation);
        authorize(tenantId,actor,"TIMETABLE_BUILD",institutionId,department);
        if(!"PUBLISHED".equals(row.get("status"))||row.get("generation_run_id")==null||!"DRAFT".equals(row.get("run_status")))
            throw new BusinessRuleViolationException("TIMETABLE_NOT_PUBLISHED_ALONE","Only a period that was published on its own "
                +"while its made timetable is still a draft can be put back. Refresh the page to see the current timetable.");
        if(!toLocalDate(row.get("valid_from")).isAfter(LocalDate.now()))
            throw new BusinessRuleViolationException("TIMETABLE_PERIOD_STARTED","This period has already started, so it "
                +"can't be put back into the draft. Publish the whole timetable under Make the timetable to replace it.");
        int changed=jdbc.update("UPDATE app.timetable_slot SET status='DRAFT',updated_by=? WHERE tenant_id=? AND institution_id=? "
            +"AND timetable_slot_id=? AND status='PUBLISHED'",actor.userAccountId(),tenantId,institutionId,slotId);
        if(changed==0)throw new BusinessRuleViolationException("TIMETABLE_SLOT_CHANGED","This period was just changed by someone else. Refresh the page.");
        return slot(tenantId,slotId);
    }

    /**
     * The period's dates must sit inside its school year. The database refuses it anyway
     * (TIMETABLE_VALIDITY_OUTSIDE_SESSION), but only with a bare code; this says which dates to pick.
     */
    void ensureInsideSchoolYear(UUID tenantId,UUID institutionId,UUID sessionId,LocalDate from,LocalDate to){
        if(from==null)return;
        Map<String,Object> year;
        try{year=jdbc.queryForMap("""
            SELECT session_label,start_date,end_date FROM app.academic_session
             WHERE tenant_id=? AND academic_session_id=? AND (institution_id IS NULL OR institution_id=?)
            """,tenantId,sessionId,institutionId);}
        catch(org.springframework.dao.EmptyResultDataAccessException ex){return;}
        LocalDate start=toLocalDate(year.get("start_date")), end=toLocalDate(year.get("end_date"));
        if(start==null||end==null)return;
        boolean fromBad=from.isBefore(start)||from.isAfter(end);
        boolean toBad=to!=null&&(to.isBefore(from)||to.isAfter(end));
        if(!fromBad&&!toBad)return;
        java.time.format.DateTimeFormatter dmy=java.time.format.DateTimeFormatter.ofPattern("dd-MM-yyyy");
        String which=fromBad?"Starts from date ("+from.format(dmy)+")":"end date ("+to.format(dmy)+")";
        throw new BusinessRuleViolationException("TIMETABLE_VALIDITY_OUTSIDE_SESSION","The "+which
            +" is outside the school year "+year.get("session_label")+", which runs from "+start.format(dmy)
            +" to "+end.format(dmy)+". Open More options and pick a date in that range, for example "
            +start.format(dmy)+".");
    }

    @Transactional
    public Map<String,Object> publishSlot(UUID tenantId,TenantPrincipal actor,UUID institutionId,UUID slotId) {
        Map<String,Object> existing;
        try{existing=jdbc.queryForMap("""
            SELECT section_id,subject_group_id,subject_allocation_id,status,is_online,academic_session_id,
                   room_id,day_of_week,period_no,start_time,end_time,valid_from,valid_to,generation_run_id
              FROM app.timetable_slot WHERE tenant_id=? AND institution_id=? AND timetable_slot_id=?
            """,tenantId,institutionId,slotId);}
        catch(org.springframework.dao.EmptyResultDataAccessException ex){throw new ResourceNotFoundException("Timetable slot not found.");}
        UUID sectionId=(UUID)existing.get("section_id");
        UUID allocationId=(UUID)existing.get("subject_allocation_id");
        UUID departmentId=sectionId!=null?departmentForSection(tenantId,institutionId,sectionId)
            :departmentForAllocation(tenantId,institutionId,allocationId);
        authorize(tenantId,actor,"TIMETABLE_BUILD",institutionId,departmentId);
        if(!"DRAFT".equals(existing.get("status")))
            throw new BusinessRuleViolationException("TIMETABLE_SLOT_NOT_DRAFT","Only draft timetable slots can be published.");
        // A period from a made (generated) timetable is published only with its whole timetable, so the
        // completeness, clash, teacher-limit and confirmation checks of that publish always run and the old
        // timetable is replaced in one step. Publishing such periods one by one skipped all of that.
        if(existing.get("generation_run_id")!=null)
            throw new BusinessRuleViolationException("TIMETABLE_PUBLISH_WHOLE_DRAFT","This period belongs to a timetable "
                +"that was made automatically. Publish the whole timetable with Publish timetable under Make the timetable.");
        // Publishing one period: it must not clash with anything already published.
        ensureNoClash(tenantId,institutionId,(UUID)existing.get("academic_session_id"),slotId,null,true,sectionId,
            (UUID)existing.get("subject_group_id"),allocationId,(UUID)existing.get("room_id"),
            ((Number)existing.get("day_of_week")).intValue(),((Number)existing.get("period_no")).intValue(),
            toLocalTime(existing.get("start_time")),toLocalTime(existing.get("end_time")),
            toLocalDate(existing.get("valid_from")),toLocalDate(existing.get("valid_to")));
        if(Boolean.TRUE.equals(existing.get("is_online"))){
            Integer links=jdbc.queryForObject("""
                SELECT count(*) FROM app.meeting_link WHERE tenant_id=? AND institution_id=? AND timetable_slot_id=?
                 AND status='CREATED' AND access_token_hash IS NOT NULL AND token_expires_at>now()
                """,Integer.class,tenantId,institutionId,slotId);
            if(links==null||links==0)
                throw new BusinessRuleViolationException("ONLINE_MEETING_LINK_REQUIRED","An active online meeting link is required before publishing this slot.");
        }
        int updated=jdbc.update("""
            UPDATE app.timetable_slot SET status='PUBLISHED',updated_by=?
             WHERE tenant_id=? AND institution_id=? AND timetable_slot_id=? AND status='DRAFT'
            """,actor.userAccountId(),tenantId,institutionId,slotId);
        if(updated==0)throw new BusinessRuleViolationException("TIMETABLE_SLOT_NOT_DRAFT","The timetable slot is no longer a draft.");
        return slot(tenantId,slotId);
    }

    @Transactional(readOnly=true)
    public List<Map<String,Object>> list(UUID tenantId,TenantPrincipal actor,UUID institutionId,UUID sectionId,
            UUID subjectGroupId,UUID academicSessionId) {
        return list(tenantId,actor,institutionId,sectionId,subjectGroupId,academicSessionId,null);
    }

    /** With a day, a teacher also sees the periods they cover as substitute on that day (UD-55). */
    private List<Map<String,Object>> list(UUID tenantId,TenantPrincipal actor,UUID institutionId,UUID sectionId,
            UUID subjectGroupId,UUID academicSessionId,LocalDate day) {
        UserRoleAssignment active=permissions.activeAssignment(rbac(tenantId,actor))
            .orElseThrow(()->new UnauthorizedException("An active role is required for timetable access."));
        String roleCode=jdbc.queryForObject("SELECT role_code FROM app.role_definition WHERE tenant_id=? AND role_definition_id=?",
            String.class,tenantId,active.getRoleDefinitionId());
        if(active.getScopeType().name().equals("DEPARTMENT")&&(sectionId==null&&subjectGroupId==null))
            throw new UnauthorizedException("Select a section or subject group within your assigned department.");
        UUID departmentId=sectionId!=null?departmentForSection(tenantId,institutionId,sectionId)
            :subjectGroupId!=null?departmentForGroup(tenantId,institutionId,subjectGroupId):null;
        if(active.getScopeType().name().equals("DEPARTMENT")&&departmentId==null)
            throw new UnauthorizedException("The selected section or subject group is outside your department scope.");
        boolean covering=covers!=null&&day!=null&&(sectionId!=null||subjectGroupId!=null)
            &&covers.mayOpen(tenantId,actor.userAccountId(),sectionId,subjectGroupId,day);
        // A substitute may come from another department: the right is then checked where the substitute works.
        authorize(tenantId,actor,"TIMETABLE_VIEW",institutionId,covering&&active.getDepartmentId()!=null?active.getDepartmentId():departmentId);
        UUID[] covered=covering?covers.allocationsOn(tenantId,actor.userAccountId(),day).toArray(new UUID[0]):new UUID[0];

        String visibilitySql="";
        List<Object> params=new ArrayList<>();
        params.add(tenantId);params.add(institutionId);
        params.add(sectionId);params.add(sectionId);params.add(subjectGroupId);params.add(subjectGroupId);
        params.add(academicSessionId);params.add(academicSessionId);
        boolean buildView=List.of("COLLEGE_ADMIN","SCHOOL_ADMIN","HEAD_OF_DEPARTMENT","DEPARTMENT_COORDINATOR").contains(roleCode);
        switch(roleCode){
            case "STUDENT_COLLEGE","STUDENT_SCHOOL" -> {
                
                visibilitySql="""
                  AND EXISTS (
                   SELECT 1 FROM app.student_profile p
                    JOIN app.student_enrollment e ON e.tenant_id=p.tenant_id AND e.institution_id=p.institution_id
                     AND e.student_profile_id=p.student_profile_id
                   WHERE p.tenant_id=ts.tenant_id AND p.institution_id=ts.institution_id
                    AND p.user_account_id=? AND p.status='ACTIVE' AND e.outcome='IN_PROGRESS' AND e.ended_on IS NULL
                    AND (e.section_id=ts.section_id OR (ts.subject_group_id IS NOT NULL AND EXISTS(
                     SELECT 1 FROM app.subject_group_member gm WHERE gm.tenant_id=e.tenant_id
                      AND gm.institution_id=e.institution_id AND gm.enrollment_id=e.enrollment_id
                      AND gm.subject_group_id=ts.subject_group_id)))
                  )
                """;
                params.add(actor.userAccountId());
            }
            case "PARENT_COLLEGE","PARENT_SCHOOL" -> {
                
                visibilitySql="""
                  AND EXISTS (
                   SELECT 1 FROM app.guardian_profile gp
                    JOIN app.student_guardian_link gl ON gl.tenant_id=gp.tenant_id
                     AND gl.guardian_profile_id=gp.guardian_profile_id AND gl.status='ACTIVE'
                    JOIN app.student_enrollment e ON e.tenant_id=gl.tenant_id AND e.student_profile_id=gl.student_profile_id
                     AND e.outcome='IN_PROGRESS' AND e.ended_on IS NULL
                   WHERE gp.tenant_id=ts.tenant_id AND gp.user_account_id=?
                    AND ((e.institution_id=ts.institution_id AND e.section_id=ts.section_id)
                     OR (e.institution_id=ts.institution_id AND ts.subject_group_id IS NOT NULL AND EXISTS(
                      SELECT 1 FROM app.subject_group_member gm WHERE gm.tenant_id=e.tenant_id
                       AND gm.institution_id=e.institution_id AND gm.enrollment_id=e.enrollment_id
                       AND gm.subject_group_id=ts.subject_group_id)))
                  )
                """;
                params.add(actor.userAccountId());
            }
            case "PROFESSOR","ASSOCIATE_PROFESSOR","ASSISTANT_PROFESSOR","SUBJECT_TEACHER" -> {
                
                visibilitySql="""
                  AND ((sp.user_account_id=? AND sp.employment_status='ACTIVE') OR ts.subject_allocation_id=ANY(?::uuid[]))
                """;
                params.add(actor.userAccountId());params.add(covered);
            }
            case "CLASS_TEACHER" -> {
                
                visibilitySql="""
                  AND ((sp.user_account_id=? AND sp.employment_status='ACTIVE')
                   OR EXISTS (SELECT 1 FROM app.section s WHERE s.tenant_id=ts.tenant_id
                    AND s.institution_id=ts.institution_id AND s.section_id=ts.section_id
                    AND s.class_teacher_user_id=?) OR ts.subject_allocation_id=ANY(?::uuid[]))
                """;
                params.add(actor.userAccountId());params.add(actor.userAccountId());params.add(covered);
            }
            default -> { }
        }
        String statusFilter=buildView?"AND ts.status IN ('DRAFT','PUBLISHED')":"AND ts.status='PUBLISHED'";
        String sql="""
            SELECT ts.timetable_slot_id,ts.institution_id,ts.academic_session_id,ts.section_id,ts.subject_group_id,
                   ts.subject_allocation_id,ts.period_no,staff_sa.staff_profile_id AS teacher_id,sp.full_name AS teacher_name,
                   sa.course_offering_id,ts.room_id,COALESCE(r.name,ts.room_label) AS room_number,NULL::text AS building,ts.day_of_week,ts.start_time,ts.end_time,
                   ts.is_online,ts.valid_from,ts.valid_to,ts.status,ts.row_version,ts.generation_run_id,
                   ml.meeting_link_id,ml.provider,ml.occurrence_date,ml.status AS meeting_status
              FROM app.timetable_slot ts
              JOIN app.subject_allocation sa ON sa.tenant_id=ts.tenant_id AND sa.institution_id=ts.institution_id
               AND sa.subject_allocation_id=ts.subject_allocation_id
              JOIN app.staff_assignment staff_sa ON staff_sa.tenant_id=sa.tenant_id AND staff_sa.institution_id=sa.institution_id
               AND staff_sa.staff_assignment_id=sa.staff_assignment_id AND staff_sa.status='ACTIVE'
               AND CURRENT_DATE BETWEEN staff_sa.effective_from AND COALESCE(staff_sa.effective_to,DATE '9999-12-31')
              LEFT JOIN app.staff_profile sp ON sp.tenant_id=staff_sa.tenant_id AND sp.staff_profile_id=staff_sa.staff_profile_id
              LEFT JOIN app.room r ON r.tenant_id=ts.tenant_id AND r.institution_id=ts.institution_id AND r.room_id=ts.room_id
              LEFT JOIN LATERAL (
                SELECT m.meeting_link_id,m.provider,m.occurrence_date,m.status
                  FROM app.meeting_link m WHERE m.tenant_id=ts.tenant_id AND m.institution_id=ts.institution_id
                   AND m.timetable_slot_id=ts.timetable_slot_id ORDER BY m.occurrence_date DESC LIMIT 1
              ) ml ON true
             WHERE ts.tenant_id=? AND ts.institution_id=?
               AND (?::uuid IS NULL OR ts.section_id=?)
               AND (?::uuid IS NULL OR ts.subject_group_id=?)
               AND (?::uuid IS NULL OR ts.academic_session_id=?)
        """+statusFilter+" "+visibilitySql+" ORDER BY ts.day_of_week,ts.start_time,ts.period_no";
        List<Map<String,Object>> rows=jdbc.queryForList(sql,params.toArray());
        // Online periods say who gets a Join button; OnlinePeriodService checks it again when it is used.
        List<Map<String,Object>> onlineRows=rows.stream()
            .filter(row->Boolean.TRUE.equals(row.get("is_online"))&&"PUBLISHED".equals(row.get("status"))).toList();
        if(!onlineRows.isEmpty()){
            boolean everyClass=buildView||roleCode.startsWith("STUDENT_");
            List<UUID> own=jdbc.queryForList("SELECT staff_profile_id FROM app.staff_profile WHERE tenant_id=? AND user_account_id=?",
                UUID.class,tenantId,actor.userAccountId());
            for(Map<String,Object> row:onlineRows)row.put("can_join",everyClass||own.contains(row.get("teacher_id"))
                ||List.of(covered).contains(row.get("subject_allocation_id")));
        }
        return rows;
    }

    @Transactional(readOnly=true)
    public List<Map<String,Object>> listFiltered(UUID tenantId,TenantPrincipal actor,UUID institutionId,UUID sectionId,
            UUID subjectGroupId,UUID academicSessionId,UUID teacherId,UUID roomId,LocalDate date,Integer dayOfWeek) {
        // For teaching roles, discard the browser's teacherId completely. list(...) applies
        // the authoritative staff_profile.user_account_id predicate using actor.userAccountId().
        // A client-supplied staff/profile UUID must never select or impersonate another teacher.
        UUID effectiveTeacherFilter = teacherId;
        UserRoleAssignment active = permissions.activeAssignment(rbac(tenantId, actor))
                .orElseThrow(() -> new UnauthorizedException("An active role is required for timetable access."));
        String roleCode = jdbc.queryForObject(
                "SELECT role_code FROM app.role_definition WHERE tenant_id=? AND role_definition_id=?",
                String.class, tenantId, active.getRoleDefinitionId());
        effectiveTeacherFilter = teacherFilterForRole(roleCode, teacherId);
        final UUID teacherFilter = effectiveTeacherFilter;
        return list(tenantId,actor,institutionId,sectionId,subjectGroupId,academicSessionId,date).stream()
            .filter(row -> teacherFilter==null || teacherFilter.equals(row.get("teacher_id")))
            .filter(row -> roomId==null || roomId.equals(row.get("room_id")))
            .filter(row -> dayOfWeek==null || dayOfWeek.equals(((Number)row.get("day_of_week")).intValue()))
            // A day has only the periods of its own weekday; before, the register offered every period of the week.
            .filter(row -> date==null || ((Number)row.get("day_of_week")).intValue()==date.getDayOfWeek().getValue())
            .filter(row -> date==null || (!date.isBefore(asLocalDate(row.get("valid_from")))
                && (row.get("valid_to")==null || !date.isAfter(asLocalDate(row.get("valid_to"))))))
            .toList();
    }

    static UUID teacherFilterForRole(String roleCode, UUID requestedTeacherId) {
        return Set.of("CLASS_TEACHER", "SUBJECT_TEACHER", "PROFESSOR",
                "ASSOCIATE_PROFESSOR", "ASSISTANT_PROFESSOR").contains(roleCode)
                ? null : requestedTeacherId;
    }

    @Transactional
    public void deleteSlot(UUID tenantId,TenantPrincipal actor,UUID institutionId,UUID slotId) {
        Map<String,Object> row;
        try { row=jdbc.queryForMap("SELECT section_id,subject_allocation_id,status FROM app.timetable_slot WHERE tenant_id=? AND institution_id=? AND timetable_slot_id=?",tenantId,institutionId,slotId); }
        catch(org.springframework.dao.EmptyResultDataAccessException ex) { throw new ResourceNotFoundException("Timetable slot not found."); }
        UUID section=(UUID)row.get("section_id"), allocation=(UUID)row.get("subject_allocation_id");
        UUID department=section!=null?departmentForSection(tenantId,institutionId,section):departmentForAllocation(tenantId,institutionId,allocation);
        authorize(tenantId,actor,"TIMETABLE_BUILD",institutionId,department);
        if(!"DRAFT".equals(row.get("status"))) throw new BusinessRuleViolationException("PUBLISHED_SLOT_IMMUTABLE","Only draft slots can be removed; published slots must be superseded.");
        int changed=jdbc.update("UPDATE app.timetable_slot SET status='SUPERSEDED',updated_by=? WHERE tenant_id=? AND institution_id=? AND timetable_slot_id=? AND status='DRAFT'",actor.userAccountId(),tenantId,institutionId,slotId);
        if(changed==0) throw new BusinessRuleViolationException("TIMETABLE_SLOT_NOT_DRAFT","The timetable slot is no longer a draft.");
    }

    @Transactional
    public Map<String,Object> createMeetingLink(UUID tenantId,TenantPrincipal actor,UUID institutionId,UUID slotId,
            LocalDate occurrenceDate,String provider,String joinUrl,String externalMeetingId,Instant expiresAt) {
        Map<String,Object> existing;
        try{existing=jdbc.queryForMap("""
            SELECT section_id,subject_group_id,subject_allocation_id,academic_session_id,valid_from,valid_to,status,day_of_week
              FROM app.timetable_slot WHERE tenant_id=? AND institution_id=? AND timetable_slot_id=?
            """,tenantId,institutionId,slotId);}
        catch(org.springframework.dao.EmptyResultDataAccessException ex){throw new ResourceNotFoundException("Timetable slot not found.");}
        UUID sectionId=(UUID)existing.get("section_id");
        UUID allocationId=(UUID)existing.get("subject_allocation_id");
        UUID departmentId=sectionId!=null?departmentForSection(tenantId,institutionId,sectionId)
            :departmentForAllocation(tenantId,institutionId,allocationId);
        authorize(tenantId,actor,"ONLINE_PERIOD_SET",institutionId,departmentId);
        if(!List.of("DRAFT","PUBLISHED").contains(existing.get("status")))throw new BusinessRuleViolationException("TIMETABLE_SLOT_NOT_AVAILABLE","A superseded timetable slot cannot receive a meeting link.");
        if(occurrenceDate.isBefore(asLocalDate(existing.get("valid_from")))
          || (existing.get("valid_to")!=null && occurrenceDate.isAfter(asLocalDate(existing.get("valid_to")))))
            throw new BusinessRuleViolationException("MEETING_DATE_OUTSIDE_SLOT","Meeting date is outside the timetable slot validity.");
        requireClassDay(((Number)existing.get("day_of_week")).intValue(),occurrenceDate);
        if(!expiresAt.isAfter(Instant.now()))throw new BusinessRuleViolationException("MEETING_TOKEN_EXPIRY_INVALID","Meeting access token expiry must be in the future.");
        byte[] tokenBytes=new byte[32];random.nextBytes(tokenBytes);
        String token=Base64.getUrlEncoder().withoutPadding().encodeToString(tokenBytes);
        String tokenHash=sha256(token);
        // One link per class: saving again replaces the link and its code (also after the period was switched off and on).
        UUID id=jdbc.queryForObject("""
            INSERT INTO app.meeting_link(tenant_id,meeting_link_id,institution_id,timetable_slot_id,occurrence_date,
             provider,join_url,external_meeting_id,status,access_token_hash,token_expires_at,created_by,updated_by)
            VALUES (?,?,?,?,?,?,?,?,'CREATED',?,?,?,?)
            ON CONFLICT (tenant_id,timetable_slot_id,occurrence_date) DO UPDATE SET provider=EXCLUDED.provider,
             join_url=EXCLUDED.join_url,external_meeting_id=EXCLUDED.external_meeting_id,status='CREATED',
             access_token_hash=EXCLUDED.access_token_hash,token_expires_at=EXCLUDED.token_expires_at,updated_by=EXCLUDED.updated_by
            RETURNING meeting_link_id
            """,UUID.class,tenantId,UUID.randomUUID(),institutionId,slotId,occurrenceDate,provider,joinUrl,externalMeetingId,
            tokenHash,java.sql.Timestamp.from(expiresAt),actor.userAccountId(),actor.userAccountId());
        jdbc.update("UPDATE app.timetable_slot SET is_online=true,updated_by=? WHERE tenant_id=? AND institution_id=? AND timetable_slot_id=?",
            actor.userAccountId(),tenantId,institutionId,slotId);
        return Map.of("meetingLinkId",id,"accessToken",token,"tokenExpiresAt",expiresAt.toString(),"provider",provider);
    }

    @Transactional(noRollbackFor=BusinessRuleViolationException.class)
    public Map<String,Object> accessOnlineMeeting(UUID tenantId,TenantPrincipal actor,String accessToken) {
        String tokenHash=sha256(accessToken);
        List<Map<String,Object>> rows=jdbc.queryForList("""
            SELECT ml.meeting_link_id,ml.institution_id,ml.provider,ml.join_url,ml.occurrence_date,
                   (ts.status='PUBLISHED' AND ts.is_online AND ml.status='CREATED' AND ml.token_expires_at>now()) AS token_valid,
                   sp.student_profile_id,
                   CASE WHEN sp.student_profile_id IS NULL THEN false ELSE EXISTS(
                    SELECT 1 FROM app.student_enrollment e
                     WHERE e.tenant_id=ml.tenant_id AND e.institution_id=ml.institution_id
                      AND e.student_profile_id=sp.student_profile_id AND e.outcome='IN_PROGRESS' AND e.ended_on IS NULL
                      AND ((ts.section_id IS NOT NULL AND e.section_id=ts.section_id)
                       OR (ts.subject_group_id IS NOT NULL AND EXISTS(
                        SELECT 1 FROM app.subject_group_member gm WHERE gm.tenant_id=e.tenant_id
                         AND gm.institution_id=e.institution_id AND gm.enrollment_id=e.enrollment_id
                         AND gm.subject_group_id=ts.subject_group_id)))
                   ) END AS enrolled
              FROM app.meeting_link ml
              JOIN app.timetable_slot ts ON ts.tenant_id=ml.tenant_id AND ts.institution_id=ml.institution_id
               AND ts.timetable_slot_id=ml.timetable_slot_id
              LEFT JOIN app.student_profile sp ON sp.tenant_id=ml.tenant_id AND sp.institution_id=ml.institution_id
               AND sp.user_account_id=? AND sp.status='ACTIVE'
             WHERE ml.tenant_id=? AND ml.access_token_hash=?
            """,actor.userAccountId(),tenantId,tokenHash);
        if(rows.isEmpty())throw new BusinessRuleViolationException("ONLINE_SESSION_ACCESS_DENIED","The online meeting token is invalid.");
        Map<String,Object> row=rows.get(0);
        boolean allowed=Boolean.TRUE.equals(row.get("token_valid"))&&Boolean.TRUE.equals(row.get("enrolled"))&&row.get("student_profile_id")!=null;
        if(row.get("student_profile_id")!=null)jdbc.update("""
            INSERT INTO app.online_session_access_log(tenant_id,access_log_id,institution_id,meeting_link_id,
             student_profile_id,access_result) VALUES (?,?,?,?,?,?)
            """,tenantId,UUID.randomUUID(),row.get("institution_id"),row.get("meeting_link_id"),
            row.get("student_profile_id"),allowed?"ALLOWED":"DENIED");
        if(!allowed)throw new BusinessRuleViolationException("ONLINE_SESSION_ACCESS_DENIED","The online meeting is expired, cancelled or the student is not enrolled.");
        return Map.of("meetingUrl",row.get("join_url"),"provider",row.get("provider"),"occurrenceDate",row.get("occurrence_date").toString());
    }


    private static LocalDate toLocalDate(Object value){
        if(value==null)return null;
        if(value instanceof java.sql.Date d)return d.toLocalDate();
        if(value instanceof LocalDate d)return d;
        return LocalDate.parse(value.toString().substring(0,10));
    }

    private static LocalTime toLocalTime(Object value){
        if(value instanceof java.sql.Time t)return t.toLocalTime();
        if(value instanceof LocalTime t)return t;
        return LocalTime.parse(value.toString());
    }

    /**
     * Refuses a period that puts a class, elective group, teacher or room in two places at once, and says in plain
     * words who already has that time and what to do. The database only guards teachers and rooms (and not for
     * generated drafts), so a class could get two subjects in one period before this check.
     * Which periods count: a draft from a generated timetable is compared with its own draft only (publishing the
     * draft checks everything else); a manual draft is compared with the published timetable and other manual
     * drafts; publishing one period (publishedOnly) is compared with the published timetable.
     */
    void ensureNoClash(UUID tenantId,UUID institutionId,UUID sessionId,UUID slotId,UUID runId,boolean publishedOnly,
            UUID sectionId,UUID groupId,UUID allocationId,UUID roomId,int day,int periodNo,
            LocalTime start,LocalTime end,LocalDate validFrom,LocalDate validTo){
        UUID teacherId=jdbc.query("""
            SELECT st.staff_profile_id FROM app.subject_allocation sa
              JOIN app.staff_assignment st ON st.tenant_id=sa.tenant_id AND st.staff_assignment_id=sa.staff_assignment_id
             WHERE sa.tenant_id=? AND sa.subject_allocation_id=?
            """,rs->rs.next()?rs.getObject(1,UUID.class):null,tenantId,allocationId);
        String which=publishedOnly?"o.status='PUBLISHED'"
            :runId!=null?"o.status='DRAFT' AND o.generation_run_id=?"
            :"(o.status='PUBLISHED' OR (o.status='DRAFT' AND o.generation_run_id IS NULL))";
        List<Object> args=new ArrayList<>(List.of(tenantId,institutionId,sessionId,day));
        String sql="""
            SELECT sub.subject_name,
                   trim(COALESCE(sc.class_name,'')||' '||COALESCE(sec.section_name,'')) AS class_name,
                   sg.group_name,sp.full_name AS teacher_name,r.name AS room_name,
                   (o.section_id IS NOT NULL AND o.section_id IS NOT DISTINCT FROM ?::uuid) AS same_class,
                   (o.subject_group_id IS NOT NULL AND o.subject_group_id IS NOT DISTINCT FROM ?::uuid) AS same_group,
                   (COALESCE(o.teacher_id,st.staff_profile_id) IS NOT DISTINCT FROM ?::uuid AND ?::uuid IS NOT NULL) AS same_teacher,
                   (o.room_id IS NOT NULL AND o.room_id IS NOT DISTINCT FROM ?::uuid) AS same_room
              FROM app.timetable_slot o
              JOIN app.subject_allocation sa ON sa.tenant_id=o.tenant_id AND sa.subject_allocation_id=o.subject_allocation_id
              JOIN app.course_offering co ON co.tenant_id=sa.tenant_id AND co.course_offering_id=sa.course_offering_id
              JOIN app.subject sub ON sub.tenant_id=co.tenant_id AND sub.subject_id=co.subject_id
              LEFT JOIN app.staff_assignment st ON st.tenant_id=sa.tenant_id AND st.staff_assignment_id=sa.staff_assignment_id
              LEFT JOIN app.staff_profile sp ON sp.tenant_id=o.tenant_id
               AND sp.staff_profile_id=COALESCE(o.teacher_id,st.staff_profile_id)
              LEFT JOIN app.section sec ON sec.tenant_id=o.tenant_id AND sec.section_id=o.section_id
              LEFT JOIN app.school_class sc ON sc.tenant_id=sec.tenant_id AND sc.class_id=sec.class_id
              LEFT JOIN app.subject_group sg ON sg.tenant_id=o.tenant_id AND sg.subject_group_id=o.subject_group_id
              LEFT JOIN app.room r ON r.tenant_id=o.tenant_id AND r.room_id=o.room_id
             WHERE o.tenant_id=? AND o.institution_id=? AND o.academic_session_id=? AND o.day_of_week=?
               AND o.start_time<? AND o.end_time>?
               AND o.timetable_slot_id IS DISTINCT FROM ?::uuid
               AND o.valid_from<=COALESCE(?::date,'infinity'::date)
               AND (o.valid_to IS NULL OR ?::date IS NULL OR o.valid_to>=?::date)
            """
            // A text block drops the space at the end of its last line, so this AND lives in its own string.
            +"   AND "+which+"""

             ORDER BY same_class DESC,same_group DESC,same_teacher DESC
            """;
        List<Object> all=new ArrayList<>();
        all.add(sectionId);all.add(groupId);all.add(teacherId);all.add(teacherId);all.add(roomId);
        all.addAll(args);
        all.add(end);all.add(start);all.add(slotId);all.add(validTo);all.add(validFrom);all.add(validFrom);
        if(!publishedOnly&&runId!=null)all.add(runId);
        List<Map<String,Object>> rows=jdbc.queryForList(sql,all.toArray());
        String when=(day>=1&&day<=7?DAY_NAMES[day]:"That day")+", period "+periodNo;
        String subject=jdbc.query("""
            SELECT sub.subject_name FROM app.subject_allocation sa
              JOIN app.course_offering co ON co.tenant_id=sa.tenant_id AND co.course_offering_id=sa.course_offering_id
              JOIN app.subject sub ON sub.tenant_id=co.tenant_id AND sub.subject_id=co.subject_id
             WHERE sa.tenant_id=? AND sa.subject_allocation_id=?
            """,rs->rs.next()?rs.getString(1):"This lesson",tenantId,allocationId);
        for(Map<String,Object> o:rows){
            String other=String.valueOf(o.get("subject_name"));
            String otherClass=o.get("group_name")!=null?String.valueOf(o.get("group_name")):"class "+o.get("class_name");
            String teacher=o.get("teacher_name")==null?"the teacher":String.valueOf(o.get("teacher_name"));
            if(Boolean.TRUE.equals(o.get("same_class"))||Boolean.TRUE.equals(o.get("same_group"))){
                throw new BusinessRuleViolationException("TIMETABLE_CLASS_BUSY",subject+" can't go on "+when+": "
                    +otherClass+" already has "+other+" with "+teacher+" then. A class can have only one lesson at a time. "
                    +"Choose a free period for "+otherClass+", or move "+other+" somewhere else first.");
            }
            if(Boolean.TRUE.equals(o.get("same_teacher"))){
                throw new BusinessRuleViolationException("TIMETABLE_TEACHER_BUSY",subject+" can't go on "+when+": "
                    +teacher+" is teaching "+other+" to "+otherClass+" then. Choose another period, "
                    +"or move "+otherClass+"'s "+other+" to a different time first.");
            }
            if(Boolean.TRUE.equals(o.get("same_room"))){
                throw new BusinessRuleViolationException("TIMETABLE_ROOM_BUSY",subject+" can't go on "+when+": "
                    +o.get("room_name")+" is used by "+otherClass+" for "+other+" then. Choose another room or another period.");
            }
        }
    }

    private Map<String,Object> slot(UUID tenantId,UUID slotId){
        try{return jdbc.queryForMap("""
            SELECT ts.*,staff_sa.staff_profile_id AS teacher_id,sp.full_name AS teacher_name,COALESCE(r.name,ts.room_label) AS room_number,NULL::text AS building
              FROM app.timetable_slot ts
              JOIN app.subject_allocation sa ON sa.tenant_id=ts.tenant_id AND sa.institution_id=ts.institution_id
               AND sa.subject_allocation_id=ts.subject_allocation_id
              LEFT JOIN app.staff_assignment staff_sa ON staff_sa.tenant_id=sa.tenant_id AND staff_sa.institution_id=sa.institution_id
               AND staff_sa.staff_assignment_id=sa.staff_assignment_id
              LEFT JOIN app.staff_profile sp ON sp.tenant_id=staff_sa.tenant_id AND sp.staff_profile_id=staff_sa.staff_profile_id
              LEFT JOIN app.room r ON r.tenant_id=ts.tenant_id AND r.institution_id=ts.institution_id AND r.room_id=ts.room_id
             WHERE ts.tenant_id=? AND ts.timetable_slot_id=?
            """,tenantId,slotId);}
        catch(org.springframework.dao.EmptyResultDataAccessException ex){throw new ResourceNotFoundException("Timetable slot not found.");}
    }

    private void ensureActiveRoom(UUID tenantId, UUID institutionId, UUID roomId) {
        if (roomId == null) return;
        Integer count = jdbc.queryForObject(
            "SELECT count(*) FROM app.room WHERE tenant_id=? AND institution_id=? AND room_id=? AND status='ACTIVE'",
            Integer.class, tenantId, institutionId, roomId);
        if (count == null || count != 1) {
            throw new BusinessRuleViolationException("ROOM_NOT_ACTIVE",
                "The selected room is inactive or belongs to another institution. Choose an active room in this institution and contact your institution Admin if it should be available.");
        }
    }

    private UUID activeDepartmentScope(UUID tenantId,TenantPrincipal actor){
        return permissions.activeAssignment(rbac(tenantId,actor))
            .map(UserRoleAssignment::getDepartmentId).orElse(null);
    }

    void authorize(UUID tenantId,TenantPrincipal actor,String action,UUID institutionId,UUID departmentId){
        RbacPrincipal principal=rbac(tenantId,actor);
        UserRoleAssignment active=permissions.activeAssignment(principal)
            .orElseThrow(()->new UnauthorizedException("An active role is required for timetable access."));
        RbacScope scope=switch(active.getScopeType()){
            case TENANT -> RbacScope.tenant();
            case INSTITUTION -> RbacScope.institution(institutionId);
            case DEPARTMENT -> {
                if(departmentId==null)throw new UnauthorizedException("This timetable operation requires a department-scoped target.");
                yield RbacScope.department(institutionId,departmentId);
            }
        };
        permissions.authorize(principal,action,scope,RbacTarget.NONE);
    }

    UUID departmentForSection(UUID tenantId,UUID institutionId,UUID sectionId){
        return jdbc.query("""
            SELECT pr.department_id FROM app.section s
              LEFT JOIN app.semester sm ON sm.tenant_id=s.tenant_id AND sm.semester_id=s.semester_id
              LEFT JOIN app.program_year py ON py.tenant_id=sm.tenant_id AND py.program_year_id=sm.program_year_id
              LEFT JOIN app.program pr ON pr.tenant_id=py.tenant_id AND pr.program_id=py.program_id
             WHERE s.tenant_id=? AND s.institution_id=? AND s.section_id=?
            """,rs->rs.next()?rs.getObject(1,UUID.class):null,tenantId,institutionId,sectionId);
    }

    UUID departmentForAllocation(UUID tenantId,UUID institutionId,UUID allocationId){
        return jdbc.query("""
            SELECT pr.department_id FROM app.subject_allocation sa
              JOIN app.course_offering co ON co.tenant_id=sa.tenant_id AND co.institution_id=sa.institution_id
               AND co.course_offering_id=sa.course_offering_id
              LEFT JOIN app.semester sm ON sm.tenant_id=co.tenant_id AND sm.semester_id=co.semester_id
              LEFT JOIN app.program_year py ON py.tenant_id=sm.tenant_id AND py.program_year_id=sm.program_year_id
              LEFT JOIN app.program pr ON pr.tenant_id=py.tenant_id AND pr.program_id=py.program_id
             WHERE sa.tenant_id=? AND sa.institution_id=? AND sa.subject_allocation_id=?
            """,rs->rs.next()?rs.getObject(1,UUID.class):null,tenantId,institutionId,allocationId);
    }

    private UUID departmentForGroup(UUID tenantId,UUID institutionId,UUID groupId){
        return jdbc.query("""
            SELECT pr.department_id FROM app.subject_group g
              JOIN app.course_offering co ON co.tenant_id=g.tenant_id AND co.institution_id=g.institution_id AND co.course_offering_id=g.course_offering_id
              LEFT JOIN app.semester sm ON sm.tenant_id=co.tenant_id AND sm.semester_id=co.semester_id
              LEFT JOIN app.program_year py ON py.tenant_id=sm.tenant_id AND py.program_year_id=sm.program_year_id
              LEFT JOIN app.program pr ON pr.tenant_id=py.tenant_id AND pr.program_id=py.program_id
             WHERE g.tenant_id=? AND g.institution_id=? AND g.subject_group_id=?
            """,rs->rs.next()?rs.getObject(1,UUID.class):null,tenantId,institutionId,groupId);
    }

    private static LocalDate asLocalDate(Object value){
        if(value==null)return null;
        if(value instanceof LocalDate date)return date;
        if(value instanceof java.sql.Date date)return date.toLocalDate();
        return LocalDate.parse(value.toString());
    }

    private static String sha256(String value){
        try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)));}
        catch(Exception ex){throw new IllegalStateException("SHA-256 is unavailable.",ex);}
    }
    private static RbacPrincipal rbac(UUID tenantId,TenantPrincipal actor){return new RbacPrincipal(tenantId,actor.userAccountId());}
}