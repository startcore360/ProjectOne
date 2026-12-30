package com.edu360.api.academic.service;
import java.time.LocalDate;import java.util.List;import java.util.Map;import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;import org.springframework.jdbc.core.JdbcTemplate;import org.springframework.stereotype.Service;import org.springframework.transaction.annotation.Transactional;
import com.edu360.api.academic.calculator.AttendancePercentageCalculator;import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.exception.BusinessRuleViolationException;
import com.edu360.api.exception.ResourceNotFoundException;import com.edu360.api.exception.UnauthorizedException;
import com.edu360.api.rbac.PermissionEvaluatorService;import com.edu360.api.rbac.RbacPrincipal;import com.edu360.api.rbac.RbacScope;import com.edu360.api.rbac.RbacTarget;import com.edu360.api.rbac.UserRoleAssignment;
@Service public class AttendanceService{
 private final JdbcTemplate jdbc;private final PermissionEvaluatorService permissions;private final AttendancePercentageCalculator calculator;
 private AttendanceMessagePort messagePort=AttendanceMessagePort.NO_OP;
 private com.edu360.api.student.TeacherSectionAccess teacherAccess;
 private SubstituteCovers covers;
 @Autowired(required=false) public void setCovers(SubstituteCovers covers){this.covers=covers;}
 @Autowired(required=false) public void setTeacherAccess(com.edu360.api.student.TeacherSectionAccess access){this.teacherAccess=access;}
 @Autowired(required=false) public void setMessagePort(AttendanceMessagePort port){this.messagePort=port==null?AttendanceMessagePort.NO_OP:port;}
 public AttendanceService(JdbcTemplate jdbc,PermissionEvaluatorService permissions,AttendancePercentageCalculator calculator){this.jdbc=jdbc;this.permissions=permissions;this.calculator=calculator;}
 @Transactional public Map<String,Object> createSession(UUID tenant,TenantPrincipal actor,UUID institution,UUID section,UUID group,UUID slot,UUID allocation,LocalDate date,String kind,boolean notHeld,List<AttendanceItem> entries){
  assertRecordableDate(tenant,institution,date);
  UUID session=academicSessionForScope(tenant,institution,section,group);if(session==null)throw new ResourceNotFoundException("Active section or subject group not found.");
  UUID dept=section!=null?departmentForSection(tenant,institution,section):departmentForGroup(tenant,institution,group);
  Marker marker=marker(tenant,actor,allocation,section,date);
  authorize(tenant,actor,notHeld?"ATTENDANCE_NOT_HELD":"ATTENDANCE_MARK",institution,marker.cover()!=null?ownDepartment(tenant,actor,dept):dept);
  Short year=jdbc.queryForObject("SELECT academic_year FROM app.academic_session WHERE tenant_id=? AND academic_session_id=?",Short.class,tenant,session);
  // The register for this class, slot, kind and date is unique (ux_attendance_session_1). Continue our own unsent draft;
  // refuse clearly when it is already submitted or another person started it, instead of failing on the index.
  List<Map<String,Object>> found=jdbc.queryForList("""
   SELECT attendance_session_id,submitted_at,marked_by_user_id FROM app.attendance_session
    WHERE tenant_id=? AND institution_id=? AND attendance_date=? AND session_kind=?
      AND section_id IS NOT DISTINCT FROM ? AND subject_group_id IS NOT DISTINCT FROM ? AND timetable_slot_id IS NOT DISTINCT FROM ?
   """,tenant,institution,date,kind,section,group,slot);
  if(!found.isEmpty()){
   Map<String,Object> row=found.get(0);
   if(row.get("submitted_at")!=null)throw new BusinessRuleViolationException("ATTENDANCE_ALREADY_SUBMITTED",
    "Attendance for this class and date is already submitted. To change it, raise an attendance correction request.");
   if(!actor.userAccountId().equals(row.get("marked_by_user_id")))throw new BusinessRuleViolationException("ATTENDANCE_IN_PROGRESS",
    "Someone else has already started this register. Ask them to finish it, or ask the school admin to step in.");
   UUID existing=(UUID)row.get("attendance_session_id");
   jdbc.update("UPDATE app.attendance_session SET held_status=?,updated_by=?,row_version=row_version+1 WHERE tenant_id=? AND attendance_session_id=? AND held_status<>?",
    notHeld?"NOT_HELD":"HELD",actor.userAccountId(),tenant,existing,notHeld?"NOT_HELD":"HELD");
   return jdbc.queryForMap("SELECT attendance_session_id,institution_id,section_id,subject_group_id,session_kind,attendance_date,academic_year,held_status,submitted_at,row_version FROM app.attendance_session WHERE tenant_id=? AND attendance_session_id=?",tenant,existing);
  }
  if(section!=null)assertMarkingPattern(tenant,institution,kind);
  UUID id=UUID.randomUUID();
  jdbc.update("""
   INSERT INTO app.attendance_session(tenant_id,attendance_session_id,institution_id,section_id,subject_group_id,timetable_slot_id,
    subject_allocation_id,session_kind,attendance_date,academic_year,held_status,marked_by_user_id,marked_as,substitute_assignment_id,sync_source,created_by,updated_by)
   VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,'ONLINE',?,?)
   """,tenant,id,institution,section,group,slot,allocation,kind,date,year,notHeld?"NOT_HELD":"HELD",actor.userAccountId(),marker.as(),marker.cover(),actor.userAccountId(),actor.userAccountId());
  if(entries!=null)for(AttendanceItem item:entries)jdbc.update("""
   INSERT INTO app.attendance_entry(tenant_id,attendance_entry_id,institution_id,attendance_session_id,enrollment_id,academic_year,
    status,recorded_via,recorded_by_user_id,created_by,updated_by) VALUES (?,?,?,?,?,?,?,'MANUAL',?,?,?)
   """,tenant,UUID.randomUUID(),institution,id,item.enrollmentId(),year,notHeld?"NOT_HELD":item.status(),actor.userAccountId(),actor.userAccountId(),actor.userAccountId());
  // One-shot callers that send the entries with the session get a submitted register, as before.
  if(entries!=null&&!entries.isEmpty())jdbc.update("UPDATE app.attendance_session SET submitted_at=now(),updated_by=?,row_version=row_version+1 WHERE tenant_id=? AND attendance_session_id=? AND submitted_at IS NULL",actor.userAccountId(),tenant,id);
  if(!notHeld&&entries!=null&&!entries.isEmpty())messagePort.attendanceRecorded(tenant,institution,id,entries.stream().map(AttendanceItem::enrollmentId).filter(java.util.Objects::nonNull).distinct().toList());
  return jdbc.queryForMap("SELECT attendance_session_id,institution_id,section_id,subject_group_id,session_kind,attendance_date,academic_year,held_status,submitted_at,row_version FROM app.attendance_session WHERE tenant_id=? AND attendance_session_id=?",tenant,id);
 }
 /**
  * BLK-02: a register may not be opened for a future date, a weekly off day, or a holiday. The register
  * carries the date, so blocking it here also blocks the bulk upload, which can only fill a register that
  * already exists. Weekly-off reads app.weekly_off_rule (full OFF days, not half-days); holidays read
  * app.academic_calendar_event (institution and tenant-wide), the same sources the calendar feed uses.
  */
 private void assertRecordableDate(UUID tenant,UUID institution,LocalDate date){
  if(date==null)throw new IllegalArgumentException("Attendance date is required.");
  if(date.isAfter(LocalDate.now()))throw new BusinessRuleViolationException("ATTENDANCE_FUTURE_DATE",
   "Attendance cannot be recorded for a date in the future. Choose today or an earlier date.");
  Integer off=jdbc.queryForObject("""
   SELECT count(*) FROM app.weekly_off_rule
    WHERE tenant_id=? AND institution_id=? AND day_type='OFF' AND occurrence='ALL'
      AND day_of_week=? AND effective_from<=? AND (effective_to IS NULL OR effective_to>=?)
   """,Integer.class,tenant,institution,date.getDayOfWeek().getValue(),date,date);
  if(off!=null&&off>0)throw new BusinessRuleViolationException("ATTENDANCE_WEEKLY_OFF",
   "Attendance cannot be recorded on a weekly off day. Pick a working day.");
  Integer holiday=jdbc.queryForObject("""
   SELECT count(*) FROM app.academic_calendar_event
    WHERE tenant_id=? AND (institution_id=? OR institution_id IS NULL)
      AND event_type LIKE '%HOLIDAY' AND start_date<=? AND end_date>=?
   """,Integer.class,tenant,institution,date,date);
  if(holiday!=null&&holiday>0)throw new BusinessRuleViolationException("ATTENDANCE_HOLIDAY",
   "Attendance cannot be recorded on a holiday. Pick a working day.");
 }
 /** The school may fix how its daily register is taken (attendance rules). A register already open can always be finished. */
 private void assertMarkingPattern(UUID tenant,UUID institution,String kind){
  if("PERIOD".equals(kind))return;
  String pattern=AttendanceRulesService.markingPattern(jdbc,tenant,institution);
  if("FULL_DAY".equals(pattern)&&!"DAILY".equals(kind))throw new BusinessRuleViolationException("ATTENDANCE_PATTERN_FULL_DAY",
   "Your school takes one register for the full day. Choose Full day.");
  if("TWICE_DAILY".equals(pattern)&&"DAILY".equals(kind))throw new BusinessRuleViolationException("ATTENDANCE_PATTERN_TWICE_DAILY",
   "Your school takes the register twice a day. Choose First half or Second half.");
 }
 @Transactional
 public int recordEntries(UUID tenant,TenantPrincipal actor,UUID institution,UUID sessionId,List<AttendanceItem> entries){
  Map<String,Object> session;
  try{session=jdbc.queryForMap("SELECT section_id,subject_group_id,academic_year,held_status,submitted_at,marked_as,marked_by_user_id FROM app.attendance_session WHERE tenant_id=? AND institution_id=? AND attendance_session_id=?",tenant,institution,sessionId);}
  catch(org.springframework.dao.EmptyResultDataAccessException ex){throw new ResourceNotFoundException("Attendance session not found.");}
  UUID section=(UUID)session.get("section_id"),group=(UUID)session.get("subject_group_id");
  UUID dept=section!=null?departmentForSection(tenant,institution,section):departmentForGroup(tenant,institution,group);
  if("SUBSTITUTE".equals(session.get("marked_as"))&&actor.userAccountId().equals(session.get("marked_by_user_id")))dept=ownDepartment(tenant,actor,dept);
  authorize(tenant,actor,"ATTENDANCE_MARK",institution,dept);
  if(session.get("submitted_at")!=null)throw new com.edu360.api.exception.BusinessRuleViolationException("ATTENDANCE_ALREADY_SUBMITTED","Submitted attendance cannot be changed.");
  if(entries==null||entries.isEmpty())throw new IllegalArgumentException("At least one attendance entry is required.");
  if(entries.stream().map(AttendanceItem::enrollmentId).distinct().count()!=entries.size())throw new IllegalArgumentException("An enrollment may appear only once in a bulk attendance request.");
  String held=String.valueOf(session.get("held_status"));short year=((Number)session.get("academic_year")).shortValue();
  for(AttendanceItem item:entries){
   if(item.enrollmentId()==null)throw new IllegalArgumentException("Enrollment ID is required.");
   if(!List.of("PRESENT","ABSENT","ON_APPROVED_LEAVE","NOT_HELD").contains(item.status()))throw new IllegalArgumentException("Unsupported attendance status.");
   if("NOT_HELD".equals(held)&&!"NOT_HELD".equals(item.status()))throw new IllegalArgumentException("A session marked not held only accepts NOT_HELD entries.");
   if("HELD".equals(held)&&"NOT_HELD".equals(item.status()))throw new IllegalArgumentException("NOT_HELD entries require a session marked not held.");
   jdbc.update("""
    INSERT INTO app.attendance_entry(tenant_id,attendance_entry_id,institution_id,attendance_session_id,enrollment_id,academic_year,status,recorded_via,recorded_by_user_id,created_by,updated_by)
    VALUES (?,?,?,?,?,?,?,'MANUAL',?,?,?)
    ON CONFLICT (tenant_id,institution_id,attendance_session_id,enrollment_id,academic_year)
    DO UPDATE SET status=EXCLUDED.status,recorded_via=EXCLUDED.recorded_via,leave_request_id=EXCLUDED.leave_request_id,status_before_leave_adjustment=EXCLUDED.status_before_leave_adjustment,recorded_by_user_id=EXCLUDED.recorded_by_user_id,updated_by=EXCLUDED.updated_by
    """,tenant,UUID.randomUUID(),institution,sessionId,item.enrollmentId(),year,item.status(),actor.userAccountId(),actor.userAccountId(),actor.userAccountId());
  }
  if("HELD".equals(held))messagePort.attendanceRecorded(tenant,institution,sessionId,entries.stream().map(AttendanceItem::enrollmentId).distinct().toList());
  return entries.size();
 }

 @Transactional public Map<String,Object> submitSession(UUID tenant,TenantPrincipal actor,UUID institution,UUID sessionId){
  Map<String,Object> session;
  try{session=jdbc.queryForMap("SELECT section_id,subject_group_id,submitted_at,marked_as,marked_by_user_id FROM app.attendance_session WHERE tenant_id=? AND institution_id=? AND attendance_session_id=?",tenant,institution,sessionId);}
  catch(org.springframework.dao.EmptyResultDataAccessException ex){throw new ResourceNotFoundException("Attendance session not found.");}
  if(session.get("submitted_at")!=null)return jdbc.queryForMap("SELECT attendance_session_id,submitted_at,row_version FROM app.attendance_session WHERE tenant_id=? AND attendance_session_id=?",tenant,sessionId);
  UUID section=(UUID)session.get("section_id"),group=(UUID)session.get("subject_group_id");
  UUID dept=section!=null?departmentForSection(tenant,institution,section):departmentForGroup(tenant,institution,group);
  if("SUBSTITUTE".equals(session.get("marked_as"))&&actor.userAccountId().equals(session.get("marked_by_user_id")))dept=ownDepartment(tenant,actor,dept);
  authorize(tenant,actor,"ATTENDANCE_MARK",institution,dept);
  Boolean owner=jdbc.queryForObject("SELECT EXISTS(SELECT 1 FROM app.attendance_session WHERE tenant_id=? AND institution_id=? AND attendance_session_id=? AND marked_by_user_id=?)",Boolean.class,tenant,institution,sessionId,actor.userAccountId());
  if(!Boolean.TRUE.equals(owner))throw new UnauthorizedException("Only the teacher who marked this session can submit it.");
  Integer count=jdbc.queryForObject("SELECT count(*) FROM app.attendance_entry WHERE tenant_id=? AND institution_id=? AND attendance_session_id=?",Integer.class,tenant,institution,sessionId);
  if(count==null||count==0)throw new com.edu360.api.exception.BusinessRuleViolationException("ATTENDANCE_ENTRIES_REQUIRED","Add attendance for the enrolled students before submitting the register.");
  jdbc.update("UPDATE app.attendance_session SET submitted_at=now(),updated_by=?,row_version=row_version+1 WHERE tenant_id=? AND institution_id=? AND attendance_session_id=? AND submitted_at IS NULL",actor.userAccountId(),tenant,institution,sessionId);
  return jdbc.queryForMap("SELECT attendance_session_id,submitted_at,row_version FROM app.attendance_session WHERE tenant_id=? AND attendance_session_id=?",tenant,sessionId);
 }
 @Transactional(readOnly=true) public List<Map<String,Object>> roster(UUID tenant,TenantPrincipal actor,UUID institution,UUID section){
  return roster(tenant,actor,institution,section,LocalDate.now());
 }
 @Transactional(readOnly=true) public List<Map<String,Object>> roster(UUID tenant,TenantPrincipal actor,UUID institution,UUID section,LocalDate attendanceDate){
  authorizeReading(tenant,actor,institution,section,null,attendanceDate);
  return jdbc.queryForList("""
   SELECT e.enrollment_id,p.student_profile_id,p.student_code,p.full_name,
    EXISTS(SELECT 1 FROM app.attendance_medical_exemption mx WHERE mx.tenant_id=e.tenant_id AND mx.institution_id=e.institution_id
     AND mx.enrollment_id=e.enrollment_id AND mx.status='APPROVED' AND ? BETWEEN mx.start_date AND mx.end_date) AS has_medical_exemption
   FROM app.student_enrollment e
   JOIN app.student_profile p ON p.tenant_id=e.tenant_id AND p.institution_id=e.institution_id AND p.student_profile_id=e.student_profile_id
   WHERE e.tenant_id=? AND e.institution_id=? AND e.section_id=? AND e.outcome='IN_PROGRESS' AND e.ended_on IS NULL AND p.status='ACTIVE'
   ORDER BY p.full_name,p.student_code
   """,attendanceDate,tenant,institution,section);
 }
 @Transactional(readOnly=true) public List<Map<String,Object>> rosterForGroup(UUID tenant,TenantPrincipal actor,UUID institution,UUID group){
  authorizeReading(tenant,actor,institution,null,group,LocalDate.now());
  return jdbc.queryForList("""
   SELECT e.enrollment_id,p.student_profile_id,p.student_code,p.full_name FROM app.subject_group_member gm
   JOIN app.student_enrollment e ON e.tenant_id=gm.tenant_id AND e.institution_id=gm.institution_id AND e.enrollment_id=gm.enrollment_id
   JOIN app.student_profile p ON p.tenant_id=e.tenant_id AND p.institution_id=e.institution_id AND p.student_profile_id=e.student_profile_id
   WHERE gm.tenant_id=? AND gm.institution_id=? AND gm.subject_group_id=? AND e.outcome='IN_PROGRESS' AND e.ended_on IS NULL AND p.status='ACTIVE'
   ORDER BY p.full_name,p.student_code
   """,tenant,institution,group);
 }
 @Transactional(readOnly=true) public List<Map<String,Object>> subjectGroups(UUID tenant,TenantPrincipal actor,UUID institution){
  permissions.activeAssignment(new RbacPrincipal(tenant,actor.userAccountId())).orElseThrow(()->new UnauthorizedException("An active role is required to view subject groups."));
  List<Map<String,Object>> groups=jdbc.queryForList("""
   SELECT g.subject_group_id,g.group_name,pr.program_name,sm.label AS semester_label
   FROM app.subject_group g
   JOIN app.course_offering co ON co.tenant_id=g.tenant_id AND co.institution_id=g.institution_id AND co.course_offering_id=g.course_offering_id
   LEFT JOIN app.semester sm ON sm.tenant_id=co.tenant_id AND sm.semester_id=co.semester_id
   LEFT JOIN app.program_year py ON py.tenant_id=sm.tenant_id AND py.program_year_id=sm.program_year_id
   LEFT JOIN app.program pr ON pr.tenant_id=py.tenant_id AND pr.program_id=py.program_id
   WHERE g.tenant_id=? AND g.institution_id=? AND g.status='ACTIVE'
   ORDER BY pr.program_name,sm.label,g.group_name
   """,tenant,institution);
  return groups.stream().filter(group->{
   try { authorize(tenant,actor,"ATTENDANCE_VIEW",institution,departmentForGroup(tenant,institution,(UUID)group.get("subject_group_id"))); return true; }
   catch(UnauthorizedException denied) { return false; }
  }).toList();
 }
 @Transactional(readOnly=true) public List<Map<String,Object>> registerForGroup(UUID tenant,TenantPrincipal actor,UUID institution,UUID group,LocalDate date){
  authorizeReading(tenant,actor,institution,null,group,date);
  return jdbc.queryForList("""
   SELECT s.attendance_session_id,s.session_kind,s.attendance_date,s.held_status,s.submitted_at,
    CASE WHEN ts.period_no IS NOT NULL THEN 'Period '||ts.period_no||' · '||to_char(ts.start_time,'HH24:MI') ELSE s.session_kind END AS session_label,
    a.attendance_entry_id,e.enrollment_id,p.student_profile_id,p.student_code,p.admission_id,p.full_name,
    COALESCE(correction.new_status,a.status) AS attendance_status
   FROM app.attendance_session s
   LEFT JOIN app.attendance_entry a ON a.tenant_id=s.tenant_id AND a.institution_id=s.institution_id
    AND a.attendance_session_id=s.attendance_session_id AND a.academic_year=s.academic_year
   LEFT JOIN app.student_enrollment e ON e.tenant_id=a.tenant_id AND e.institution_id=a.institution_id AND e.enrollment_id=a.enrollment_id
   LEFT JOIN app.student_profile p ON p.tenant_id=e.tenant_id AND p.institution_id=e.institution_id AND p.student_profile_id=e.student_profile_id
   LEFT JOIN app.timetable_slot ts ON ts.tenant_id=s.tenant_id AND ts.institution_id=s.institution_id AND ts.timetable_slot_id=s.timetable_slot_id
   LEFT JOIN LATERAL (
    SELECT c.new_status FROM app.attendance_correction c
    JOIN app.attendance_correction_request r ON r.tenant_id=c.tenant_id AND r.attendance_correction_request_id=c.attendance_correction_request_id
    WHERE c.tenant_id=a.tenant_id AND c.institution_id=a.institution_id AND c.attendance_entry_id=a.attendance_entry_id
      AND c.academic_year=a.academic_year AND r.status='APPROVED' AND r.applied_at IS NOT NULL
    ORDER BY r.applied_at DESC,c.created_at DESC LIMIT 1
   ) correction ON true
   WHERE s.tenant_id=? AND s.institution_id=? AND s.subject_group_id=? AND s.attendance_date=?
   ORDER BY ts.period_no,p.full_name
   """,tenant,institution,group,date);
 }
 @Transactional(readOnly=true) public List<Map<String,Object>> register(UUID tenant,TenantPrincipal actor,UUID institution,UUID section,LocalDate date){
  authorizeReading(tenant,actor,institution,section,null,date);
  return jdbc.queryForList("""
   SELECT s.attendance_session_id,s.session_kind,s.attendance_date,s.held_status,s.submitted_at,a.attendance_entry_id,e.enrollment_id,p.student_profile_id,
    p.student_code,p.full_name,COALESCE(correction.new_status,a.status) AS attendance_status
   FROM app.attendance_session s
   LEFT JOIN app.attendance_entry a ON a.tenant_id=s.tenant_id AND a.institution_id=s.institution_id AND a.attendance_session_id=s.attendance_session_id AND a.academic_year=s.academic_year
   LEFT JOIN app.timetable_slot ts ON ts.tenant_id=s.tenant_id AND ts.institution_id=s.institution_id AND ts.timetable_slot_id=s.timetable_slot_id
   LEFT JOIN LATERAL (
    SELECT c.new_status FROM app.attendance_correction c
    JOIN app.attendance_correction_request r ON r.tenant_id=c.tenant_id AND r.attendance_correction_request_id=c.attendance_correction_request_id
    WHERE c.tenant_id=a.tenant_id AND c.institution_id=a.institution_id AND c.attendance_entry_id=a.attendance_entry_id
      AND c.academic_year=a.academic_year AND r.status='APPROVED' AND r.applied_at IS NOT NULL
    ORDER BY r.applied_at DESC,c.created_at DESC LIMIT 1
   ) correction ON true
   LEFT JOIN app.student_enrollment e ON e.tenant_id=a.tenant_id AND e.institution_id=a.institution_id AND e.enrollment_id=a.enrollment_id
   LEFT JOIN app.student_profile p ON p.tenant_id=e.tenant_id AND p.institution_id=e.institution_id AND p.student_profile_id=e.student_profile_id
   WHERE s.tenant_id=? AND s.institution_id=? AND s.section_id=? AND s.attendance_date=? ORDER BY s.session_kind,p.full_name
   """,tenant,institution,section,date);
 }
 @Transactional(readOnly=true) public Map<String,Object> percentage(UUID tenant,TenantPrincipal actor,UUID institution,UUID enrollment){
  authorize(tenant,actor,"ATTENDANCE_VIEW",institution,departmentForEnrollment(tenant,institution,enrollment)); if(teacherAccess!=null)teacherAccess.requireEnrollment(tenant,actor.userAccountId(),institution,enrollment);
  try{return calculator.calculate(tenant,institution,enrollment);}catch(org.springframework.dao.EmptyResultDataAccessException ex){throw new ResourceNotFoundException("Attendance percentage not found.");}
 }
 @Transactional(readOnly=true) public Map<String,Object> eligibility(UUID tenant,TenantPrincipal actor,UUID institution,UUID enrollment){
  authorize(tenant,actor,"ATTENDANCE_VIEW",institution,departmentForEnrollment(tenant,institution,enrollment)); if(teacherAccess!=null)teacherAccess.requireEnrollment(tenant,actor.userAccountId(),institution,enrollment);
  try{return calculator.eligibility(tenant,institution,enrollment);}catch(org.springframework.dao.EmptyResultDataAccessException ex){throw new ResourceNotFoundException("Exam eligibility could not be calculated; verify an active threshold policy.");}
 }
 @Transactional(readOnly=true) public List<Map<String,Object>> shortage(UUID tenant,TenantPrincipal actor,UUID institution,UUID classId,UUID programId){
  UUID department=programId==null?null:jdbc.query("SELECT department_id FROM app.program WHERE tenant_id=? AND institution_id=? AND program_id=?",rs->rs.next()?rs.getObject(1,UUID.class):null,tenant,institution,programId);
  authorize(tenant,actor,"ATTENDANCE_VIEW",institution,department);
  if(teacherAccess!=null&&teacherAccess.isRestricted())throw new UnauthorizedException("The institution-wide attendance shortage list is not available to teachers.");
  if(classId!=null&&programId!=null)throw new BusinessRuleViolationException("ATTENDANCE_SHORTAGE_SCOPE_INVALID","Choose either a school class or a college program, not both.");
  return jdbc.queryForList("""
   SELECT p.full_name,p.student_code,p.admission_id,sec.section_name,
          sc.class_name,pr.program_name,sem.label AS semester_label,
          eligibility.attendance_percentage,eligibility.threshold_percentage
     FROM app.student_enrollment e
     JOIN app.student_profile p ON p.tenant_id=e.tenant_id AND p.institution_id=e.institution_id AND p.student_profile_id=e.student_profile_id
     JOIN app.section sec ON sec.tenant_id=e.tenant_id AND sec.institution_id=e.institution_id AND sec.section_id=e.section_id
     LEFT JOIN app.school_class sc ON sc.tenant_id=sec.tenant_id AND sc.institution_id=sec.institution_id AND sc.class_id=sec.class_id
     LEFT JOIN app.semester sem ON sem.tenant_id=sec.tenant_id AND sem.institution_id=sec.institution_id AND sem.semester_id=sec.semester_id
     LEFT JOIN app.program_year py ON py.tenant_id=sem.tenant_id AND py.institution_id=sem.institution_id AND py.program_year_id=sem.program_year_id
     LEFT JOIN app.program pr ON pr.tenant_id=py.tenant_id AND pr.institution_id=py.institution_id AND pr.program_id=py.program_id
     CROSS JOIN LATERAL app.fn_attendance_exam_eligibility(?,?,e.enrollment_id) eligibility
    WHERE e.tenant_id=? AND e.institution_id=? AND e.outcome='IN_PROGRESS' AND e.ended_on IS NULL
      AND p.status='ACTIVE' AND NOT eligibility.eligible
      AND (?::uuid IS NULL OR sec.class_id=?::uuid)
      AND (?::uuid IS NULL OR pr.program_id=?::uuid)
    ORDER BY COALESCE(sc.class_name,pr.program_name),sec.section_name,p.full_name
   """,tenant,institution,tenant,institution,classId,classId,programId,programId);
 }
 @Transactional(readOnly=true) public String shortageCsv(UUID tenant,TenantPrincipal actor,UUID institution,UUID classId,UUID programId){
  List<Map<String,Object>> rows=shortage(tenant,actor,institution,classId,programId);
  StringBuilder csv=new StringBuilder("Student name,Admission number,Student code,Class or Program,Section or Semester,Attendance percentage,Required threshold\n");
  for(Map<String,Object> row:rows){
   csv.append(csv(row.get("full_name"))).append(',').append(csv(row.get("admission_id"))).append(',')
    .append(csv(row.get("student_code"))).append(',').append(csv(row.get("class_name")!=null?row.get("class_name"):row.get("program_name"))).append(',')
    .append(csv(row.get("section_name")!=null?row.get("section_name"):row.get("semester_label"))).append(',')
    .append(csv(row.get("attendance_percentage"))).append(',').append(csv(row.get("threshold_percentage"))).append('\n');
  }
  return csv.toString();
 }
 private static String csv(Object value){String s=value==null?"":String.valueOf(value);return "\""+s.replace("\"","\"\"")+"\"";}
 @Transactional(readOnly=true) public Map<String,Object> threshold(UUID tenant,TenantPrincipal actor,UUID institution,UUID department){
  authorize(tenant,actor,"ATTENDANCE_VIEW",institution,department);
  try{return jdbc.queryForMap("""
   SELECT * FROM app.attendance_threshold_policy WHERE tenant_id=? AND institution_id=? AND is_active
    AND (department_id IS NOT DISTINCT FROM ? OR department_id IS NULL) AND effective_from<=CURRENT_DATE AND (effective_to IS NULL OR effective_to>=CURRENT_DATE)
   ORDER BY (department_id IS NOT NULL) DESC,effective_from DESC LIMIT 1
   """,tenant,institution,department);}catch(org.springframework.dao.EmptyResultDataAccessException ex){throw new ResourceNotFoundException("Attendance threshold settings not found.");}
 }
 private UUID academicSessionForScope(UUID tenant,UUID institution,UUID section,UUID group){
  if(section!=null)return jdbc.query("SELECT academic_session_id FROM app.section WHERE tenant_id=? AND institution_id=? AND section_id=?",rs->rs.next()?rs.getObject(1,UUID.class):null,tenant,institution,section);
  return jdbc.query("SELECT co.academic_session_id FROM app.subject_group g JOIN app.course_offering co ON co.tenant_id=g.tenant_id AND co.institution_id=g.institution_id AND co.course_offering_id=g.course_offering_id WHERE g.tenant_id=? AND g.institution_id=? AND g.subject_group_id=?",rs->rs.next()?rs.getObject(1,UUID.class):null,tenant,institution,group);
 }
 private UUID departmentForSection(UUID tenant,UUID institution,UUID section){
  return jdbc.query("SELECT pr.department_id FROM app.section s LEFT JOIN app.semester sm ON sm.tenant_id=s.tenant_id AND sm.semester_id=s.semester_id LEFT JOIN app.program_year py ON py.tenant_id=sm.tenant_id AND py.program_year_id=sm.program_year_id LEFT JOIN app.program pr ON pr.tenant_id=py.tenant_id AND pr.program_id=py.program_id WHERE s.tenant_id=? AND s.institution_id=? AND s.section_id=?",rs->rs.next()?rs.getObject(1,UUID.class):null,tenant,institution,section);
 }
 private UUID departmentForGroup(UUID tenant,UUID institution,UUID group){
  return jdbc.query("SELECT pr.department_id FROM app.subject_group g JOIN app.course_offering co ON co.tenant_id=g.tenant_id AND co.institution_id=g.institution_id AND co.course_offering_id=g.course_offering_id LEFT JOIN app.semester sm ON sm.tenant_id=co.tenant_id AND sm.semester_id=co.semester_id LEFT JOIN app.program_year py ON py.tenant_id=sm.tenant_id AND py.program_year_id=sm.program_year_id LEFT JOIN app.program pr ON pr.tenant_id=py.tenant_id AND pr.program_id=py.program_id WHERE g.tenant_id=? AND g.institution_id=? AND g.subject_group_id=?",rs->rs.next()?rs.getObject(1,UUID.class):null,tenant,institution,group);
 }
 private UUID departmentForEnrollment(UUID tenant,UUID institution,UUID enrollment){
  UUID section=jdbc.query("SELECT section_id FROM app.student_enrollment WHERE tenant_id=? AND institution_id=? AND enrollment_id=?",rs->rs.next()?rs.getObject(1,UUID.class):null,tenant,institution,enrollment);
  return section==null?null:departmentForSection(tenant,institution,section);
 }
 private record Marker(String as,UUID cover){}
 /**
  * Who marks: an owner post who stepped in (with a recorded reason, under 30 minutes) as STEP_IN; the substitute of this
  * subject or of the class teacher's register, on the covered dates, as SUBSTITUTE (UD-55); everyone else as ASSIGNED.
  * The database checks it again (fn_attendance_session_scope_guard).
  */
 private Marker marker(UUID tenant,TenantPrincipal actor,UUID allocation,UUID section,LocalDate date){
  Integer open=jdbc.queryForObject("""
   SELECT count(*) FROM app.tenant_step_in WHERE tenant_id=? AND actor_user_id=? AND action_code='ATTENDANCE_MARK'
    AND started_at<=now() AND expires_at>now()
   """,Integer.class,tenant,actor.userAccountId());
  if(open!=null&&open>0)return new Marker("STEP_IN",null);
  UUID cover=covers==null?null:covers.forRegister(tenant,actor.userAccountId(),allocation,section,date);
  return new Marker(cover==null?"ASSIGNED":"SUBSTITUTE",cover);
 }
 /** A substitute may come from another department: the right is then checked where the substitute works. */
 private UUID ownDepartment(UUID tenant,TenantPrincipal actor,UUID otherwise){
  return permissions.activeAssignment(new RbacPrincipal(tenant,actor.userAccountId())).map(UserRoleAssignment::getDepartmentId).orElse(otherwise);
 }
 /** Reading a class list or register: the permission, then the teacher's own classes or the ones covered that day. */
 private void authorizeReading(UUID tenant,TenantPrincipal actor,UUID institution,UUID section,UUID group,LocalDate date){
  UUID department=section!=null?departmentForSection(tenant,institution,section):departmentForGroup(tenant,institution,group);
  boolean covered=covers!=null&&covers.mayOpen(tenant,actor.userAccountId(),section,group,date);
  authorize(tenant,actor,"ATTENDANCE_VIEW",institution,covered?ownDepartment(tenant,actor,department):department);
  if(teacherAccess==null||covered)return;
  if(section!=null)teacherAccess.requireSection(tenant,actor.userAccountId(),section);else teacherAccess.requireGroup(tenant,actor.userAccountId(),group);
 }
 private void authorize(UUID tenant,TenantPrincipal actor,String action,UUID institution,UUID department){
  RbacPrincipal principal=new RbacPrincipal(tenant,actor.userAccountId());
  UserRoleAssignment active=permissions.activeAssignment(principal).orElseThrow(()->new UnauthorizedException("An active role is required for attendance access."));
  RbacScope scope=switch(active.getScopeType()){case TENANT->RbacScope.tenant();case INSTITUTION->RbacScope.institution(institution);case DEPARTMENT->{if(department==null)throw new UnauthorizedException("This attendance operation requires a department-scoped target.");yield RbacScope.department(institution,department);}};
  permissions.authorize(principal,action,scope,RbacTarget.NONE);
 }
 public record AttendanceItem(UUID enrollmentId,String status){}
}