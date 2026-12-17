package com.edu360.api.institution;

import java.sql.ResultSet; import java.sql.SQLException; import java.time.LocalTime;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate; import org.springframework.stereotype.Service; import org.springframework.transaction.annotation.Transactional;
import com.edu360.api.exception.BusinessRuleViolationException; import com.edu360.api.exception.ResourceNotFoundException;
import com.edu360.api.institution.dto.PeriodStructureRequest; import com.edu360.api.institution.dto.PeriodStructureResponse;
import com.edu360.api.rbac.*;

@Service
public class PeriodStructureService {
 private final JdbcTemplate jdbc; private final InstitutionRepository institutions; private final PermissionEvaluatorService permissions;
 public PeriodStructureService(JdbcTemplate jdbc,InstitutionRepository institutions,PermissionEvaluatorService permissions){this.jdbc=jdbc;this.institutions=institutions;this.permissions=permissions;}

 @Transactional(readOnly=true) public List<PeriodStructureResponse> list(RbacPrincipal actor,UUID institutionId){
  authorizeRead(actor,institutionId);
  List<Map<String,Object>> rows=jdbc.queryForList("SELECT ps.*,cg.group_name,p.program_name FROM app.period_structure ps LEFT JOIN app.class_group cg ON cg.tenant_id=ps.tenant_id AND cg.class_group_id=ps.class_group_id LEFT JOIN app.program p ON p.tenant_id=ps.tenant_id AND p.program_id=ps.program_id WHERE ps.tenant_id=? AND ps.institution_id=? ORDER BY ps.academic_session_id,ps.structure_name",actor.tenantId(),institutionId);
  return rows.stream().map(row->mapStructure(actor.tenantId(),row)).toList();
 }

 @Transactional public PeriodStructureResponse create(RbacPrincipal actor,UUID institutionId,PeriodStructureRequest r){
  Institution inst=authorize(actor,institutionId); validateSlots(r.slots()); validateDays(r.workingDays()); String type=inst.getInstitutionType().toUpperCase(Locale.ROOT); UUID group=null;
  if(type.equals("SCHOOL")){
   if(r.programId()!=null||r.programYearId()!=null||r.semesterId()!=null) throw rule("SCHOOL_SCHEDULE_SCOPE","School schedules must be assigned to a class group.");
   group=r.classGroupId()==null?createGroup(actor,institutionId,r):r.classGroupId();
   Integer n=jdbc.queryForObject("SELECT count(*) FROM app.class_group WHERE tenant_id=? AND institution_id=? AND academic_session_id=? AND class_group_id=?",Integer.class,actor.tenantId(),institutionId,r.academicSessionId(),group);
   if(n==null||n!=1) throw new ResourceNotFoundException("The selected class group is not in this school and academic year. Reload the list and try again.");
   Integer existing=jdbc.queryForObject("SELECT count(*) FROM app.period_structure WHERE tenant_id=? AND institution_id=? AND academic_session_id=? AND class_group_id=?",Integer.class,actor.tenantId(),institutionId,r.academicSessionId(),group);
   if(existing!=null&&existing>0)throw rule("CLASS_GROUP_SCHEDULE_EXISTS","This class group already has a period structure. Choose Edit schedule from the saved structures list instead of creating another one.");
  } else if(type.equals("COLLEGE")){
   if(r.classGroupId()!=null||r.classGroupName()!=null||r.programId()==null) throw rule("COLLEGE_SCHEDULE_SCOPE","College schedules must be assigned to a program, with an optional year or semester override.");
   validateProgram(actor,institutionId,r);
   Integer existing=jdbc.queryForObject("SELECT count(*) FROM app.period_structure WHERE tenant_id=? AND institution_id=? AND academic_session_id=? AND program_id=? AND program_year_id IS NOT DISTINCT FROM ? AND semester_id IS NOT DISTINCT FROM ?",Integer.class,actor.tenantId(),institutionId,r.academicSessionId(),r.programId(),r.programYearId(),r.semesterId());
   if(existing!=null&&existing>0)throw rule("PROGRAM_SCHEDULE_EXISTS","A period structure already exists for this program scope. Choose Edit schedule from the saved structures list instead of creating another one.");
  } else throw rule("INSTITUTION_TYPE_UNSUPPORTED","This institution type cannot configure period schedules.");
  UUID id=UUID.randomUUID();
  jdbc.update("INSERT INTO app.period_structure(tenant_id,period_structure_id,institution_id,academic_session_id,structure_name,institution_type,class_group_id,program_id,program_year_id,semester_id,working_days,created_by,updated_by) VALUES(?,?,?,?,?,?,?,?,?,?,?::smallint[],?,?)",
   actor.tenantId(),id,institutionId,r.academicSessionId(),r.name().trim(),type,group,r.programId(),r.programYearId(),r.semesterId(),daysArray(r.workingDays()),actor.userAccountId(),actor.userAccountId());
  insertSlots(actor,institutionId,id,r.slots()); return list(actor,institutionId).stream().filter(x->x.periodStructureId().equals(id)).findFirst().orElseThrow();
 }

 @Transactional public PeriodStructureResponse replace(RbacPrincipal actor,UUID institutionId,UUID id,PeriodStructureRequest r){
  authorize(actor,institutionId); validateSlots(r.slots()); validateDays(r.workingDays());
  Map<String,Object> current=jdbc.queryForMap("SELECT * FROM app.period_structure WHERE tenant_id=? AND institution_id=? AND period_structure_id=?",actor.tenantId(),institutionId,id);
  if(!Objects.equals(r.academicSessionId().toString(),current.get("academic_session_id").toString())||!same(r.classGroupId(),current.get("class_group_id"))||!same(r.programId(),current.get("program_id"))||!same(r.programYearId(),current.get("program_year_id"))||!same(r.semesterId(),current.get("semester_id")))
   throw rule("PERIOD_SCOPE_IMMUTABLE","The academic year and class group or program scope cannot be changed. Create a separate schedule for the new scope.");
  List<String> affected=publishedNames(actor.tenantId(),institutionId,id);
  if(!affected.isEmpty()) throw rule("PUBLISHED_TIMETABLE_PROTECTED","This change was not saved because published timetable slots still use this structure for: "+String.join(", ",affected)+". Keep the current schedule or contact EDU 360 support from the Support page.");
  jdbc.update("UPDATE app.period_structure SET structure_name=?,working_days=?::smallint[],updated_by=? WHERE tenant_id=? AND institution_id=? AND period_structure_id=?",r.name().trim(),daysArray(r.workingDays()),actor.userAccountId(),actor.tenantId(),institutionId,id);
  jdbc.update("DELETE FROM app.period_slot WHERE tenant_id=? AND institution_id=? AND period_structure_id=?",actor.tenantId(),institutionId,id);
  insertSlots(actor,institutionId,id,r.slots()); return list(actor,institutionId).stream().filter(x->x.periodStructureId().equals(id)).findFirst().orElseThrow();
 }

 @Transactional(readOnly=true) public List<String> publishedNames(UUID tenant,UUID institution,UUID id){
  Map<String,Object> s=jdbc.queryForMap("SELECT * FROM app.period_structure WHERE tenant_id=? AND institution_id=? AND period_structure_id=?",tenant,institution,id);
  if(s.get("class_group_id")!=null) return jdbc.queryForList("""
   SELECT DISTINCT sc.class_name
     FROM app.timetable_slot ts
     LEFT JOIN app.section sec ON sec.tenant_id=ts.tenant_id AND sec.section_id=ts.section_id
     LEFT JOIN app.subject_group sg ON sg.tenant_id=ts.tenant_id AND sg.institution_id=ts.institution_id AND sg.subject_group_id=ts.subject_group_id
     LEFT JOIN app.course_offering co ON co.tenant_id=sg.tenant_id AND co.institution_id=sg.institution_id AND co.course_offering_id=sg.course_offering_id
     JOIN app.class_group_member gm ON gm.tenant_id=ts.tenant_id AND gm.institution_id=ts.institution_id
       AND gm.academic_session_id=ts.academic_session_id AND gm.class_id=COALESCE(sec.class_id,co.class_id) AND gm.class_group_id=?
     JOIN app.school_class sc ON sc.tenant_id=gm.tenant_id AND sc.class_id=gm.class_id
    WHERE ts.tenant_id=? AND ts.institution_id=? AND ts.academic_session_id=? AND ts.status='PUBLISHED'
   """,String.class,s.get("class_group_id"),tenant,institution,s.get("academic_session_id"));
  return jdbc.queryForList("""
   SELECT DISTINCT p.program_name
     FROM app.timetable_slot ts
     LEFT JOIN app.section sec ON sec.tenant_id=ts.tenant_id AND sec.section_id=ts.section_id
     LEFT JOIN app.subject_group sg ON sg.tenant_id=ts.tenant_id AND sg.institution_id=ts.institution_id AND sg.subject_group_id=ts.subject_group_id
     LEFT JOIN app.course_offering co ON co.tenant_id=sg.tenant_id AND co.institution_id=sg.institution_id AND co.course_offering_id=sg.course_offering_id
     JOIN app.semester sem ON sem.tenant_id=ts.tenant_id AND sem.semester_id=COALESCE(sec.semester_id,co.semester_id)
     JOIN app.program_year py ON py.tenant_id=sem.tenant_id AND py.program_year_id=sem.program_year_id
     JOIN app.program p ON p.tenant_id=py.tenant_id AND p.program_id=py.program_id
    WHERE ts.tenant_id=? AND ts.institution_id=? AND ts.academic_session_id=? AND ts.status='PUBLISHED' AND p.program_id=?
      AND (?::uuid IS NULL OR py.program_year_id=?) AND (?::uuid IS NULL OR sem.semester_id=?)
  """,String.class,tenant,institution,s.get("academic_session_id"),s.get("program_id"),s.get("program_year_id"),s.get("program_year_id"),s.get("semester_id"),s.get("semester_id"));
 }

 @Transactional(readOnly=true) public List<Map<String,Object>> rooms(RbacPrincipal actor,UUID institution){authorize(actor,institution);return jdbc.queryForList("SELECT room_id,name,kind,capacity,status,row_version FROM app.room WHERE tenant_id=? AND institution_id=? ORDER BY name",actor.tenantId(),institution);}
 @Transactional public Map<String,Object> createRoom(RbacPrincipal actor,UUID institution,String name,String kind,Integer capacity){
  authorize(actor,institution); String k=kind==null?"":kind.trim().toUpperCase(Locale.ROOT);
  if(!Set.of("CLASSROOM","LAB","GROUND","HALL","OTHER").contains(k))throw rule("ROOM_KIND_INVALID","Choose Classroom, Lab, Ground, Hall or Other.");
  if(name==null||name.isBlank())throw rule("ROOM_NAME_REQUIRED","Enter a room name before saving.");
  // ck_room_capacity: 1 to 10,000 (open item C7). Checked here so 0 gets a clear message, not a database error.
  if(capacity!=null&&(capacity<1||capacity>10000))throw rule("ROOM_CAPACITY_INVALID","Capacity must be from 1 to 10,000, or left blank.");
  UUID id=UUID.randomUUID();jdbc.update("INSERT INTO app.room(tenant_id,room_id,institution_id,name,kind,capacity,created_by,updated_by) VALUES(?,?,?,?,?,?,?,?)",actor.tenantId(),id,institution,name.trim(),k,capacity,actor.userAccountId(),actor.userAccountId());
  return jdbc.queryForMap("SELECT room_id,name,kind,capacity,status,row_version FROM app.room WHERE tenant_id=? AND room_id=?",actor.tenantId(),id);
 }
 /** Most rooms one bulk call may create. */
 public static final int MAX_BULK_ROOMS=500;
 private static final Set<String> ROOM_KINDS=Set.of("CLASSROOM","LAB","GROUND","HALL","OTHER");
 private static String roomKey(String name){return name.trim().replaceAll("\\s+"," ").toLowerCase(Locale.ROOT);}

 /**
  * WHAT: add many rooms in one call ("Add many rooms").
  * HOW: one permission check, every room checked first (type, name, seats, a name used twice in the list or
  * already saved), then one batch insert in one transaction. Any problem saves nothing and lists each room to fix.
  * WHY: one call per room was slow and could stop half way, leaving some rooms saved and some not.
  */
 @Transactional public List<Map<String,Object>> createRooms(RbacPrincipal actor,UUID institution,List<PeriodStructureController.RoomRequest> rooms){
  authorize(actor,institution);
  if(rooms==null||rooms.isEmpty())throw rule("ROOM_BULK_EMPTY","Add at least one room.");
  if(rooms.size()>MAX_BULK_ROOMS)throw rule("ROOM_BULK_TOO_MANY","Add at most "+MAX_BULK_ROOMS+" rooms at a time.");
  Set<String> saved=new HashSet<>();
  for(String n:jdbc.queryForList("SELECT name FROM app.room WHERE tenant_id=? AND institution_id=? AND name IS NOT NULL",String.class,actor.tenantId(),institution))saved.add(roomKey(n));
  List<String> problems=new ArrayList<>(); Set<String> seen=new HashSet<>(); List<Object[]> rows=new ArrayList<>(); List<UUID> ids=new ArrayList<>();
  for(int i=0;i<rooms.size();i++){
   var r=rooms.get(i); String name=r==null||r.name()==null?"":r.name().trim(); String who=name.isEmpty()?"Room "+(i+1):name;
   String kind=r==null||r.kind()==null?"":r.kind().trim().toUpperCase(Locale.ROOT); Integer capacity=r==null?null:r.capacity();
   if(name.isEmpty()){problems.add(who+": enter a name");continue;}
   if(name.length()>100){problems.add(who+": the name is longer than 100 letters");continue;}
   if(!ROOM_KINDS.contains(kind)){problems.add(who+": choose Classroom, Lab, Ground, Hall or Other");continue;}
   if(capacity!=null&&(capacity<1||capacity>10000)){problems.add(who+": seats must be from 1 to 10,000, or left empty");continue;}
   String key=roomKey(name);
   if(saved.contains(key)){problems.add(who+": a room with this name already exists");continue;}
   if(!seen.add(key)){problems.add(who+": this name is in the list twice");continue;}
   UUID id=UUID.randomUUID(); ids.add(id);
   rows.add(new Object[]{actor.tenantId(),id,institution,name,kind,capacity,actor.userAccountId(),actor.userAccountId()});
  }
  if(!problems.isEmpty()){
   String shown=String.join("; ",problems.subList(0,Math.min(20,problems.size())));
   String more=problems.size()>20?" and "+(problems.size()-20)+" more":"";
   throw rule("ROOM_BULK_INVALID","No rooms were saved. Fix these first: "+shown+more+".");
  }
  jdbc.batchUpdate("INSERT INTO app.room(tenant_id,room_id,institution_id,name,kind,capacity,created_by,updated_by) VALUES(?,?,?,?,?,?,?,?)",rows);
  List<Map<String,Object>> created=new ArrayList<>();
  for(UUID id:ids)created.add(jdbc.queryForMap("SELECT room_id,name,kind,capacity,status,row_version FROM app.room WHERE tenant_id=? AND room_id=?",actor.tenantId(),id));
  return created;
 }
 @Transactional public void roomStatus(RbacPrincipal actor,UUID institution,UUID room,String status){roomStatus(actor,institution,room,status,null);}
 /** Activate / deactivate. If-Match is optional here so older callers keep working; when sent, it is enforced. */
 @Transactional public void roomStatus(RbacPrincipal actor,UUID institution,UUID room,String status,String ifMatch){
  authorize(actor,institution);if(status==null||!Set.of("ACTIVE","INACTIVE").contains(status))throw rule("ROOM_STATUS_INVALID","Choose Active or Inactive.");
  if(ifMatch==null||ifMatch.isBlank()){
   if(jdbc.update("UPDATE app.room SET status=?,updated_by=? WHERE tenant_id=? AND institution_id=? AND room_id=?",status,actor.userAccountId(),actor.tenantId(),institution,room)!=1)throw roomNotFound();
   return;
  }
  int version=parseIfMatch(ifMatch);
  if(jdbc.update("UPDATE app.room SET status=?,updated_by=? WHERE tenant_id=? AND institution_id=? AND room_id=? AND row_version=?",status,actor.userAccountId(),actor.tenantId(),institution,room,version)!=1)throw missingOrChanged(actor,institution,room);
 }

 /**
  * WHAT: edit a room's name, type and seats (PUT /rooms/{id}).
  * HOW: STRUCTURE_MANAGE, If-Match row version (app.fn_touch bumps it), the same checks as Add room. A name another
  * room in this institution already uses (ignoring case and extra spaces, like Add many rooms) is a 409
  * DUPLICATE_ROOM_NAME keyed to "name"; uq_room_name is the database backstop.
  * WHY: renaming is safe because timetable_slot keeps the room id and reads the name live.
  */
 @Transactional public Map<String,Object> updateRoom(RbacPrincipal actor,UUID institution,UUID room,String ifMatch,String name,String kind,Integer capacity){
  authorize(actor,institution); int version=parseIfMatch(ifMatch);
  String k=kind==null?"":kind.trim().toUpperCase(Locale.ROOT);
  if(!ROOM_KINDS.contains(k))throw new BusinessRuleViolationException("ROOM_KIND_INVALID","Choose Classroom, Lab, Ground, Hall or Other.","kind");
  String n=name==null?"":name.trim();
  if(n.isEmpty())throw new BusinessRuleViolationException("ROOM_NAME_REQUIRED","Enter a room name before saving.","name");
  if(n.length()>100)throw new BusinessRuleViolationException("ROOM_NAME_TOO_LONG","Room name must be 100 characters or fewer.","name");
  if(capacity!=null&&(capacity<1||capacity>10000))throw new BusinessRuleViolationException("ROOM_CAPACITY_INVALID","Capacity must be from 1 to 10,000, or left blank.","capacity");
  String key=roomKey(n);
  for(String other:jdbc.queryForList("SELECT name FROM app.room WHERE tenant_id=? AND institution_id=? AND room_id<>? AND name IS NOT NULL",String.class,actor.tenantId(),institution,room))
   if(roomKey(other).equals(key))throw duplicateRoomName();
  int updated;
  try{updated=jdbc.update("UPDATE app.room SET name=?,kind=?,capacity=?,updated_by=? WHERE tenant_id=? AND institution_id=? AND room_id=? AND row_version=?",n,k,capacity,actor.userAccountId(),actor.tenantId(),institution,room,version);}
  catch(org.springframework.dao.DuplicateKeyException ex){throw duplicateRoomName();}
  if(updated!=1)throw missingOrChanged(actor,institution,room);
  return jdbc.queryForMap("SELECT room_id,name,kind,capacity,status,row_version FROM app.room WHERE tenant_id=? AND room_id=?",actor.tenantId(),room);
 }
 private static BusinessRuleViolationException duplicateRoomName(){return new BusinessRuleViolationException("DUPLICATE_ROOM_NAME","A room with this name already exists in this institution. Choose another name.","name");}
 private static ResourceNotFoundException roomNotFound(){return new ResourceNotFoundException("The selected room was not found. Reload the room list and contact EDU 360 support if it continues.");}
 private RuntimeException missingOrChanged(RbacPrincipal actor,UUID institution,UUID room){
  Integer n=jdbc.queryForObject("SELECT count(*) FROM app.room WHERE tenant_id=? AND institution_id=? AND room_id=?",Integer.class,actor.tenantId(),institution,room);
  if(n==null||n==0)return roomNotFound();
  return new BusinessRuleViolationException("VERSION_CONFLICT","This room was changed by someone else. Reload the room list and try again.");
 }
 /** Same rules as StructureService: a quoted or W/ positive row version; anything else is 400 IF_MATCH_REQUIRED. */
 static int parseIfMatch(String ifMatch){
  if(ifMatch==null||ifMatch.isBlank())throw new BusinessRuleViolationException("IF_MATCH_REQUIRED","This record may have changed since you opened it. Reload the page and try the change again.");
  String v=ifMatch.trim(); if(v.startsWith("W/"))v=v.substring(2).trim(); v=v.replace("\"","");
  try{int p=Integer.parseInt(v);if(p<1)throw new NumberFormatException();return p;}
  catch(NumberFormatException ex){throw new BusinessRuleViolationException("IF_MATCH_REQUIRED","This record could not be saved because its version could not be read. Reload the page and try again.");}
 }

 @Transactional(readOnly=true) public List<TemplateSlot> template(String key){
  int count,minutes,lunchAfter,lunchMinutes;String k=key.toUpperCase(Locale.ROOT);
  if(k.equals("SCHOOL_STANDARD")){count=8;minutes=40;lunchAfter=4;lunchMinutes=30;}
  else if(k.equals("SCHOOL_PRIMARY")){count=6;minutes=35;lunchAfter=3;lunchMinutes=30;}
  else if(k.equals("COLLEGE_STANDARD")){count=6;minutes=50;lunchAfter=3;lunchMinutes=40;}
  else throw rule("PERIOD_TEMPLATE_UNKNOWN","Choose School standard, School primary or College standard.");
  List<TemplateSlot> out=new ArrayList<>();LocalTime at=LocalTime.of(8,0);int order=1;
  for(int p=1;p<=count;p++){LocalTime end=at.plusMinutes(minutes);out.add(new TemplateSlot(order++,p,at.toString(),end.toString(),false,null));at=end;if(p==lunchAfter){LocalTime after=at.plusMinutes(lunchMinutes);out.add(new TemplateSlot(order++,null,at.toString(),after.toString(),true,"Lunch"));at=after;}}
  return out;
 }

 @Transactional(readOnly=true) public CopyPlan copyPreview(RbacPrincipal actor,UUID institution,UUID target){
  authorize(actor,institution);int year=academicYear(actor.tenantId(),institution,target);UUID source=previousSession(actor.tenantId(),institution,year-1);
  if(source==null)return new CopyPlan(List.of(),List.of("No previous academic year is available."));
  List<Map<String,Object>> rows=jdbc.queryForList("SELECT ps.*,ps.working_days::text AS working_days_text FROM app.period_structure ps WHERE ps.tenant_id=? AND ps.institution_id=? AND ps.academic_session_id=? ORDER BY ps.structure_name",actor.tenantId(),institution,source);
  List<String> copy=new ArrayList<>(),skip=new ArrayList<>();for(var row:rows){String label=scopeLabel(actor.tenantId(),row);if(existsTarget(actor.tenantId(),institution,target,row))skip.add(label+" — already configured");else if(row.get("class_group_id")!=null&&targetClassConflict(actor.tenantId(),institution,target,row.get("class_group_id")))skip.add(label+" — one or more classes already belong to another group");else copy.add(label);}
  return new CopyPlan(copy,skip);
 }
 @Transactional public CopyPlan copyPreviousYear(RbacPrincipal actor,UUID institution,UUID target){
  CopyPlan preview=copyPreview(actor,institution,target);int year=academicYear(actor.tenantId(),institution,target);UUID source=previousSession(actor.tenantId(),institution,year-1);
  if(source==null)return preview;List<Map<String,Object>> rows=jdbc.queryForList("SELECT ps.*,ps.working_days::text AS working_days_text FROM app.period_structure ps WHERE ps.tenant_id=? AND ps.institution_id=? AND ps.academic_session_id=? ORDER BY ps.structure_name",actor.tenantId(),institution,source);
  List<String> copied=new ArrayList<>(),skipped=new ArrayList<>();
  for(var row:rows){String label=scopeLabel(actor.tenantId(),row);if(existsTarget(actor.tenantId(),institution,target,row)){skipped.add(label+" — already exists");continue;}
   UUID group=null;if(row.get("class_group_id")!=null){Map<String,Object> g=jdbc.queryForMap("SELECT group_name FROM app.class_group WHERE tenant_id=? AND class_group_id=?",actor.tenantId(),row.get("class_group_id"));group=UUID.randomUUID();
    List<UUID> classes=jdbc.queryForList("SELECT class_id FROM app.class_group_member WHERE tenant_id=? AND class_group_id=?",UUID.class,actor.tenantId(),row.get("class_group_id"));
    boolean conflict=classes.stream().anyMatch(c->Optional.ofNullable(jdbc.queryForObject("SELECT count(*) FROM app.class_group_member WHERE tenant_id=? AND institution_id=? AND academic_session_id=? AND class_id=?",Integer.class,actor.tenantId(),institution,target,c)).orElse(0)>0);
    if(conflict){skipped.add(label+" — one or more classes already belong to another group");continue;}
    jdbc.update("INSERT INTO app.class_group(tenant_id,class_group_id,institution_id,academic_session_id,group_name,created_by,updated_by) VALUES(?,?,?,?,?,?,?)",actor.tenantId(),group,institution,target,g.get("group_name"),actor.userAccountId(),actor.userAccountId());
    for(UUID c:classes)jdbc.update("INSERT INTO app.class_group_member(tenant_id,class_group_member_id,institution_id,academic_session_id,class_group_id,class_id,created_by) VALUES(?,?,?,?,?,?,?)",actor.tenantId(),UUID.randomUUID(),institution,target,group,c,actor.userAccountId());
   }
   UUID newId=UUID.randomUUID();jdbc.update("INSERT INTO app.period_structure(tenant_id,period_structure_id,institution_id,academic_session_id,structure_name,institution_type,class_group_id,program_id,program_year_id,semester_id,working_days,created_by,updated_by) VALUES(?,?,?,?,?,?,?,?,?,?,?::smallint[],?,?)",
    actor.tenantId(),newId,institution,target,row.get("structure_name"),row.get("institution_type"),group,row.get("program_id"),row.get("program_year_id"),row.get("semester_id"),row.get("working_days_text").toString(),actor.userAccountId(),actor.userAccountId());
   jdbc.update("INSERT INTO app.period_slot(tenant_id,period_slot_id,institution_id,period_structure_id,slot_order,period_no,start_time,end_time,is_break,break_label,created_by,updated_by) SELECT tenant_id,gen_random_uuid(),institution_id,?,slot_order,period_no,start_time,end_time,is_break,break_label,?,? FROM app.period_slot WHERE tenant_id=? AND period_structure_id=? ORDER BY slot_order",newId,actor.userAccountId(),actor.userAccountId(),actor.tenantId(),row.get("period_structure_id"));
   copied.add(label);
  }return new CopyPlan(copied,skipped);
 }

 private UUID previousSession(UUID tenant,UUID institution,int year){return jdbc.query("SELECT academic_session_id FROM app.academic_session WHERE tenant_id=? AND academic_year=? AND (institution_id=? OR institution_id IS NULL) ORDER BY CASE WHEN institution_id=? THEN 0 ELSE 1 END LIMIT 1",rs->rs.next()?rs.getObject(1,UUID.class):null,tenant,year,institution,institution);}
 private int academicYear(UUID tenant,UUID institution,UUID session){Integer y=jdbc.query("SELECT academic_year FROM app.academic_session WHERE tenant_id=? AND academic_session_id=? AND (institution_id=? OR institution_id IS NULL)",rs->rs.next()?rs.getInt(1):null,tenant,session,institution);if(y==null)throw new ResourceNotFoundException("The selected academic year was not found in this institution or its tenant-wide calendar. Reload academic years and try again.");return y;}
 private boolean existsTarget(UUID tenant,UUID institution,UUID session,Map<String,Object> source){
  if(source.get("class_group_id")!=null){String name=jdbc.queryForObject("SELECT group_name FROM app.class_group WHERE tenant_id=? AND class_group_id=?",String.class,tenant,source.get("class_group_id"));Integer groups=jdbc.queryForObject("SELECT count(*) FROM app.class_group WHERE tenant_id=? AND institution_id=? AND academic_session_id=? AND group_name=?",Integer.class,tenant,institution,session,name);if(groups!=null&&groups>0)return true;Integer n=jdbc.queryForObject("SELECT count(*) FROM app.period_structure ps JOIN app.class_group cg ON cg.tenant_id=ps.tenant_id AND cg.class_group_id=ps.class_group_id WHERE ps.tenant_id=? AND ps.institution_id=? AND ps.academic_session_id=? AND cg.group_name=?",Integer.class,tenant,institution,session,name);return n!=null&&n>0;}
  Integer n=jdbc.queryForObject("SELECT count(*) FROM app.period_structure WHERE tenant_id=? AND institution_id=? AND academic_session_id=? AND program_id=? AND program_year_id IS NOT DISTINCT FROM ? AND semester_id IS NOT DISTINCT FROM ?",Integer.class,tenant,institution,session,source.get("program_id"),source.get("program_year_id"),source.get("semester_id"));return n!=null&&n>0;
 }
 private boolean targetClassConflict(UUID tenant,UUID institution,UUID session,Object sourceGroup){List<UUID> classes=jdbc.queryForList("SELECT class_id FROM app.class_group_member WHERE tenant_id=? AND class_group_id=?",UUID.class,tenant,sourceGroup);for(UUID c:classes){Integer n=jdbc.queryForObject("SELECT count(*) FROM app.class_group_member WHERE tenant_id=? AND institution_id=? AND academic_session_id=? AND class_id=?",Integer.class,tenant,institution,session,c);if(n!=null&&n>0)return true;}return false;}
 private String scopeLabel(UUID tenant,Map<String,Object> row){if(row.get("class_group_id")!=null)return jdbc.queryForObject("SELECT group_name FROM app.class_group WHERE tenant_id=? AND class_group_id=?",String.class,tenant,row.get("class_group_id"));return jdbc.queryForObject("SELECT program_name FROM app.program WHERE tenant_id=? AND program_id=?",String.class,tenant,row.get("program_id"));}
 private UUID createGroup(RbacPrincipal actor,UUID institution,PeriodStructureRequest r){
  if(r.classGroupName()==null||r.classGroupName().isBlank()||r.classIds()==null||r.classIds().isEmpty())throw rule("CLASS_GROUP_REQUIRED","Name the class group and select at least one class.");
  Integer named=jdbc.queryForObject("SELECT count(*) FROM app.class_group WHERE tenant_id=? AND institution_id=? AND academic_session_id=? AND group_name=?",Integer.class,actor.tenantId(),institution,r.academicSessionId(),r.classGroupName().trim());
  if(named!=null&&named>0)throw rule("CLASS_GROUP_NAME_EXISTS","A class group with this name already exists for the selected academic year. Choose a different name or edit its saved schedule.");
  UUID id=UUID.randomUUID();jdbc.update("INSERT INTO app.class_group(tenant_id,class_group_id,institution_id,academic_session_id,group_name,created_by,updated_by) VALUES(?,?,?,?,?,?,?)",actor.tenantId(),id,institution,r.academicSessionId(),r.classGroupName().trim(),actor.userAccountId(),actor.userAccountId());
  for(UUID c:r.classIds()){
   Integer n=jdbc.queryForObject("SELECT count(*) FROM app.school_class WHERE tenant_id=? AND institution_id=? AND class_id=? AND status='ACTIVE'",Integer.class,actor.tenantId(),institution,c);
   if(n==null||n!=1)throw rule("CLASS_NOT_IN_SCHOOL","A selected class is not active in this school.");
   Integer assigned=jdbc.queryForObject("SELECT count(*) FROM app.class_group_member WHERE tenant_id=? AND institution_id=? AND academic_session_id=? AND class_id=?",Integer.class,actor.tenantId(),institution,r.academicSessionId(),c);
   if(assigned!=null&&assigned>0){String className=jdbc.queryForObject("SELECT class_name FROM app.school_class WHERE tenant_id=? AND class_id=?",String.class,actor.tenantId(),c);throw rule("CLASS_ALREADY_GROUPED","The class "+className+" already belongs to another group in this academic year. Remove it from that group before continuing.");}
   jdbc.update("INSERT INTO app.class_group_member(tenant_id,class_group_member_id,institution_id,academic_session_id,class_group_id,class_id,created_by) VALUES(?,?,?,?,?,?,?)",actor.tenantId(),UUID.randomUUID(),institution,r.academicSessionId(),id,c,actor.userAccountId());
  }return id;
 }
 private void validateProgram(RbacPrincipal a,UUID i,PeriodStructureRequest r){if(r.programYearId()!=null&&r.semesterId()!=null)throw rule("PROGRAM_OVERRIDE_SCOPE","Choose either a program-year override or a semester override, not both.");Integer n=jdbc.queryForObject("SELECT count(*) FROM app.program WHERE tenant_id=? AND institution_id=? AND program_id=? AND status='ACTIVE'",Integer.class,a.tenantId(),i,r.programId());if(n==null||n!=1)throw new ResourceNotFoundException("The selected program is not active in this college. Reload programs and try again.");
  if(r.programYearId()!=null){n=jdbc.queryForObject("SELECT count(*) FROM app.program_year WHERE tenant_id=? AND institution_id=? AND program_id=? AND program_year_id=?",Integer.class,a.tenantId(),i,r.programId(),r.programYearId());if(n==null||n!=1)throw rule("PROGRAM_YEAR_MISMATCH","Choose a year belonging to the selected program.");}
  if(r.semesterId()!=null){n=jdbc.queryForObject("SELECT count(*) FROM app.semester s JOIN app.program_year y ON y.tenant_id=s.tenant_id AND y.program_year_id=s.program_year_id WHERE s.tenant_id=? AND s.institution_id=? AND y.program_id=? AND s.semester_id=?",Integer.class,a.tenantId(),i,r.programId(),r.semesterId());if(n==null||n!=1)throw rule("SEMESTER_MISMATCH","Choose a semester belonging to the selected program.");}
 }
 private void insertSlots(RbacPrincipal a,UUID i,UUID id,List<PeriodStructureRequest.Slot> slots){for(var s:slots)jdbc.update("INSERT INTO app.period_slot(tenant_id,period_slot_id,institution_id,period_structure_id,slot_order,period_no,start_time,end_time,is_break,break_label,created_by,updated_by) VALUES(?,?,?,?,?,?,?,?,?,?,?,?)",a.tenantId(),UUID.randomUUID(),i,id,s.slotOrder(),s.periodNo(),s.startTime(),s.endTime(),s.isBreak(),s.breakLabel(),a.userAccountId(),a.userAccountId());}
 void validateSlots(List<PeriodStructureRequest.Slot> slots){
  if(slots==null||slots.isEmpty()||slots.size()>40)throw rule("PERIOD_SLOTS_INVALID","Add between 1 and 40 ordered periods and breaks.");
  Set<Integer> orders=new HashSet<>(),nums=new HashSet<>();LocalTime end=null;int prev=0;
  for(var s:slots.stream().sorted(Comparator.comparing(PeriodStructureRequest.Slot::slotOrder,Comparator.nullsFirst(Integer::compareTo))).toList()){
   if(s.slotOrder()==null||s.slotOrder()<1||s.slotOrder()>40||!orders.add(s.slotOrder())||s.slotOrder()<=prev)throw rule("PERIOD_ORDER_INVALID","Give every slot a unique order from 1 to 40.");
   if(s.startTime()==null||s.endTime()==null||!s.endTime().isAfter(s.startTime()))throw rule("PERIOD_TIME_INVALID","Every period or break must end after it starts.");
   if(end!=null&&s.startTime().isBefore(end))throw rule("PERIOD_SLOT_OVERLAP","Periods and breaks overlap. Adjust the times so each slot starts after the previous slot ends.");
   if(s.isBreak()){if(s.periodNo()!=null)throw rule("BREAK_PERIOD_NUMBER_INVALID","Breaks do not use a period number.");}
   else if(s.periodNo()==null||s.periodNo()<1||s.periodNo()>20||!nums.add(s.periodNo()))throw rule("PERIOD_NUMBER_INVALID","Each teaching period needs a unique number from 1 to 20.");
   prev=s.slotOrder();end=s.endTime();
  }if(nums.isEmpty())throw rule("PERIOD_REQUIRED","Add at least one teaching period.");
 }
 void validateDays(List<Integer>d){if(d==null||d.isEmpty()||d.size()>7||d.stream().anyMatch(x->x==null||x<1||x>7)||new HashSet<>(d).size()!=d.size())throw rule("WORKING_DAYS_INVALID","Choose between one and seven different working days.");}
 private String daysArray(List<Integer>d){return "{"+String.join(",",d.stream().map(String::valueOf).toList())+"}";}
 private boolean same(UUID a,Object b){return a==null?b==null:b!=null&&a.toString().equals(b.toString());}
 private PeriodStructureResponse mapStructure(UUID tenant,Map<String,Object> row){
  UUID id=(UUID)row.get("period_structure_id");List<PeriodStructureResponse.Slot> slots=jdbc.query("SELECT * FROM app.period_slot WHERE tenant_id=? AND period_structure_id=? ORDER BY slot_order",(rs,n)->new PeriodStructureResponse.Slot(rs.getInt("slot_order"),(Integer)rs.getObject("period_no"),rs.getTime("start_time").toLocalTime().toString(),rs.getTime("end_time").toLocalTime().toString(),rs.getBoolean("is_break"),rs.getString("break_label")),tenant,id);
  Object[] arr;try{arr=(Object[])((java.sql.Array)row.get("working_days")).getArray();}catch(java.sql.SQLException ex){throw new IllegalStateException("The working days of this period structure could not be read.",ex);}List<Integer> days=Arrays.stream(arr).map(x->((Number)x).intValue()).toList();
  UUID groupId=(UUID)row.get("class_group_id");
  List<UUID> classIds=groupId==null?List.of():jdbc.queryForList("SELECT class_id FROM app.class_group_member WHERE tenant_id=? AND class_group_id=? ORDER BY class_id",UUID.class,tenant,groupId);
  return new PeriodStructureResponse(id,(String)row.get("structure_name"),(String)row.get("institution_type"),(UUID)row.get("academic_session_id"),groupId,(String)row.get("group_name"),classIds,(String)row.get("program_name"),(UUID)row.get("program_id"),(UUID)row.get("program_year_id"),(UUID)row.get("semester_id"),days,slots);
 }
 private Institution authorize(RbacPrincipal a,UUID i){permissions.authorize(a,"STRUCTURE_MANAGE",Objects.requireNonNullElse(permissions.targetScope(a,i,null),RbacScope.institution(i)),RbacTarget.NONE);return institutions.findById(new InstitutionId(a.tenantId(),i)).orElseThrow(()->new ResourceNotFoundException("The institution was not found. Reload the institution list and contact EDU 360 support if it continues."));}
 /** Reading the bell schedule: whoever may change it, or anyone who may view the timetable (its grid follows the
  *  bell schedule's periods). Same pattern as WeeklyOffRuleService#listRules. Changing it still needs STRUCTURE_MANAGE. */
 private void authorizeRead(RbacPrincipal a,UUID i){
  RbacScope scope=Objects.requireNonNullElse(permissions.targetScope(a,i,null),RbacScope.institution(i));
  try{permissions.authorize(a,"STRUCTURE_MANAGE",scope,RbacTarget.NONE);}
  catch(com.edu360.api.exception.UnauthorizedException denied){
   if(!permissions.can(a,"TIMETABLE_VIEW",scope,RbacTarget.NONE).allowed())throw denied;
  }
  institutions.findById(new InstitutionId(a.tenantId(),i)).orElseThrow(()->new ResourceNotFoundException("The institution was not found. Reload the institution list and contact EDU 360 support if it continues."));
 }
 private BusinessRuleViolationException rule(String code,String msg){return new BusinessRuleViolationException(code,msg+" If the issue continues, contact EDU 360 support from the Support page.");}
 public record TemplateSlot(int slotOrder,Integer periodNo,String startTime,String endTime,boolean isBreak,String breakLabel){}
 public record CopyPlan(List<String> copied,List<String> skipped){}
}
