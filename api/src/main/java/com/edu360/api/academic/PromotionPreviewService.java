package com.edu360.api.academic;

import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.exception.BusinessRuleViolationException;
import com.edu360.api.rbac.PermissionEvaluatorService;
import com.edu360.api.rbac.RbacPrincipal;
import com.edu360.api.rbac.RbacScope;
import com.edu360.api.rbac.RbacTarget;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class PromotionPreviewService {
    private final PromotionRunRepository runs;
    private final PromotionRunItemRepository items;
    private final JdbcTemplate jdbc;
    private final PermissionEvaluatorService permissions;
    private final ObjectMapper mapper;

    public PromotionPreviewService(PromotionRunRepository runs, PromotionRunItemRepository items,
            JdbcTemplate jdbc, PermissionEvaluatorService permissions, ObjectMapper mapper) {
        this.runs = runs; this.items = items; this.jdbc = jdbc;
        this.permissions = permissions; this.mapper = mapper;
    }

    @Transactional
    public PromotionPreviewResponse preview(UUID tenantId, TenantPrincipal actor, UUID runId) {
        PromotionRun run = runs.findByIdTenantIdAndIdPromotionRunId(tenantId, runId)
                .orElseThrow(() -> new BusinessRuleViolationException("PROMOTION_RUN_NOT_FOUND", "The promotion run was not found. Reload the academic year and contact your institution administrator if it continues."));
        permissions.authorize(new RbacPrincipal(tenantId, actor.userAccountId()), "PROMOTION_RUN",
                RbacScope.institution(run.getInstitutionId()), RbacTarget.NONE);
        if (!"DRAFT".equals(run.getStatus())) {
            if(!items.existsByIdTenantIdAndPromotionRunId(tenantId,runId))
                throw new BusinessRuleViolationException("PROMOTION_PREVIEW_MISSING","This older promotion run has no saved student-by-student preview and cannot be safely applied or undone. Create a new run and review its preview, or contact the institution administrator to reconcile the old run.");
            return loadSavedPreview(tenantId,runId,run.getInstitutionId(),run.getFromSessionId());
        }
        if(items.existsByIdTenantIdAndPromotionRunId(tenantId,runId))
            return loadSavedPreview(tenantId,runId,run.getInstitutionId(),run.getFromSessionId());
        items.deleteByIdTenantIdAndPromotionRunId(tenantId, runId);
        List<Map<String,Object>> rows = jdbc.query("""
            SELECT s.section_id,s.section_name,s.class_id,s.semester_id,e.enrollment_id,e.student_profile_id,
                   e.roll_number,p.full_name,p.student_code
              FROM app.section s
              LEFT JOIN app.student_enrollment e ON e.tenant_id=s.tenant_id AND e.institution_id=s.institution_id
                   AND e.section_id=s.section_id AND e.academic_session_id=?
                   AND e.outcome='IN_PROGRESS' AND e.ended_on IS NULL
              LEFT JOIN app.student_profile p ON p.tenant_id=e.tenant_id AND p.student_profile_id=e.student_profile_id
                   AND p.status='ACTIVE'
             WHERE s.tenant_id=? AND s.institution_id=? AND s.academic_session_id=? AND s.status='ACTIVE'
             ORDER BY s.section_name,e.roll_number NULLS LAST,p.student_code
            """, (rs, n) -> {
                Map<String,Object> row=new LinkedHashMap<>();
                row.put("enrollmentId",rs.getObject("enrollment_id",UUID.class));
                row.put("studentProfileId",rs.getObject("student_profile_id",UUID.class));
                row.put("sectionId",rs.getObject("section_id",UUID.class));
                row.put("rollNumber",rs.getString("roll_number"));
                row.put("sectionName",rs.getString("section_name"));
                row.put("classId",rs.getObject("class_id",UUID.class));
                row.put("semesterId",rs.getObject("semester_id",UUID.class));
                row.put("studentName",rs.getString("full_name"));
                row.put("studentCode",rs.getString("student_code"));
                return row;
            }, run.getFromSessionId(), tenantId, run.getInstitutionId(), run.getFromSessionId());
        Map<UUID,List<PromotionPreviewResponse.StudentDecision>> bySection=new LinkedHashMap<>();
        Map<UUID,String> sectionNames=new LinkedHashMap<>();
        int promoted=0,detained=0,held=0,graduating=0;
        for(Map<String,Object> row:rows) {
            UUID enrollmentId=(UUID)row.get("enrollmentId");
            UUID sectionId=(UUID)row.get("sectionId");
            sectionNames.putIfAbsent(sectionId,(String)row.get("sectionName"));
            bySection.computeIfAbsent(sectionId,k->new ArrayList<>());
            if(enrollmentId==null||row.get("studentProfileId")==null) continue;
            ResultOutcome result=resultOutcome(tenantId,run.getInstitutionId(),run.getFromSessionId(),enrollmentId);
            BigDecimal percentage=result==null?null:result.percentage();
            TargetPlacement placement;
            if(result==null||percentage==null||!List.of("PASS","FAIL").contains(result.outcome())) {
                TargetPlacement hold=resolveTargetPlacement(tenantId,run,(UUID)row.get("classId"),(UUID)row.get("semesterId"),(String)row.get("sectionName"),false);
                String reason=result==null?"No published final result is recorded. Hold the student in the same class or semester until results are published."
                        :"The latest published result is "+result.outcome().toLowerCase()+". Hold the student in the same class or semester until the result is resolved.";
                placement="DETAIN".equals(hold.decision())?new TargetPlacement("DETAIN",hold.targetSectionId(),reason):hold;
            } else {
                UUID programId=programForSection(tenantId,run.getInstitutionId(),(UUID)row.get("semesterId"));
                BigDecimal studentPassMark=resolvePassMark(tenantId,run.getInstitutionId(),programId,run.getFromSessionId());
                boolean passed="PASS".equals(result.outcome())&&percentage.compareTo(studentPassMark)>=0;
                placement=resolveTargetPlacement(tenantId,run,(UUID)row.get("classId"),(UUID)row.get("semesterId"),(String)row.get("sectionName"),passed);
            }
            if(result!=null) placement=new TargetPlacement(placement.decision(),placement.targetSectionId(),
                    "Latest published result: "+result.outcome()+" ("+(percentage==null?"percentage unavailable":percentage+"%")+"). "+placement.reason());
            UUID targetSection=placement.targetSectionId();
            String decision=placement.decision();
            String reason=placement.reason();
            switch(decision){case "PROMOTE"->promoted++;case "DETAIN"->detained++;case "GRADUATE"->graduating++;default->held++;}
            PromotionRunItem item=new PromotionRunItem();
            item.setId(new PromotionRunItemId(tenantId,UUID.randomUUID()));
            item.setInstitutionId(run.getInstitutionId()); item.setPromotionRunId(runId);
            item.setEnrollmentId(enrollmentId); item.setDecision(decision);
            item.setLeftOutReason("PROMOTE".equals(decision)?null:reason);
            item.setDecisionReason(reason); item.setResultPercentage(percentage);
            item.setTargetSectionId(targetSection); item.setExecutionStatus("PENDING");
            item.setCreatedAt(Instant.now()); item.setCreatedBy(actor.userAccountId());
            item.setUpdatedAt(Instant.now()); item.setUpdatedBy(actor.userAccountId());
            item.setRowVersion(1);
            PromotionRunItem saved=items.save(item);
            PromotionPreviewResponse.StudentDecision student=new PromotionPreviewResponse.StudentDecision(
                    saved.getId().getPromotionRunItemId(),enrollmentId,(UUID)row.get("studentProfileId"),
                    (String)row.get("studentName"),(String)row.get("studentCode"),decision,percentage,reason,targetSection,false,"PENDING",null);
            bySection.get(sectionId).add(student);
        }
        List<PromotionPreviewResponse.SectionPreview> sections=new ArrayList<>();
        sectionNames.forEach((sectionId,sectionName)->sections.add(sectionPreview(sectionId,sectionName,bySection.getOrDefault(sectionId,List.of()))));
        return new PromotionPreviewResponse(runId,sections,promoted,detained,held,graduating);
    }

    @Transactional
    public PromotionPreviewResponse.StudentDecision override(UUID tenantId,TenantPrincipal actor,UUID runId,UUID itemId,PromotionOverrideRequest request) {
        PromotionRun run=runs.findByIdTenantIdAndIdPromotionRunId(tenantId,runId)
                .orElseThrow(()->new BusinessRuleViolationException("PROMOTION_RUN_NOT_FOUND","The promotion run was not found."));
        permissions.authorize(new RbacPrincipal(tenantId,actor.userAccountId()),"PROMOTION_RUN",RbacScope.institution(run.getInstitutionId()),RbacTarget.NONE);
        if(!"DRAFT".equals(run.getStatus())) throw new BusinessRuleViolationException("PROMOTION_OVERRIDE_LOCKED","Student decisions can only be changed while the run is a draft.");
        String decision=request.decision().trim().toUpperCase();
        if(!List.of("PROMOTE","DETAIN","LEFT_OUT","GRADUATE").contains(decision))
            throw new BusinessRuleViolationException("INVALID_PROMOTION_DECISION","Choose Promote, Detain, Hold back or Graduate.");
        PromotionRunItem item=items.findByIdTenantIdAndPromotionRunIdAndIdPromotionRunItemId(tenantId,runId,itemId)
                .orElseThrow(()->new BusinessRuleViolationException("PROMOTION_STUDENT_NOT_FOUND","The student is not part of this promotion preview."));
        PromotionRunItem selected=item;
        if("PROMOTE".equals(decision)||"DETAIN".equals(decision)) {
            PromotionRun run=runs.findByIdTenantIdAndIdPromotionRunId(tenantId,runId)
                    .orElseThrow(()->new BusinessRuleViolationException("PROMOTION_RUN_NOT_FOUND","The promotion run was not found."));
            Map<String,Object> current=jdbc.queryForMap("""
                SELECT s.class_id,s.semester_id,s.section_name FROM app.student_enrollment e
                JOIN app.section s ON s.tenant_id=e.tenant_id AND s.section_id=e.section_id
                WHERE e.tenant_id=? AND e.enrollment_id=? AND e.institution_id=?
                """,tenantId,item.getEnrollmentId(),run.getInstitutionId());
            TargetPlacement target=resolveTargetPlacement(tenantId,run,(UUID)current.get("class_id"),
                    (UUID)current.get("semester_id"),(String)current.get("section_name"),"PROMOTE".equals(decision));
            if(!decision.equals(target.decision())||target.targetSectionId()==null)
                throw new BusinessRuleViolationException("TARGET_SECTION_REQUIRED",target.reason());
            selected.setTargetSectionId(target.targetSectionId());
        } else selected.setTargetSectionId(null);
        item.setDecision(decision); item.setDecisionReason(request.reason().trim()); item.setLeftOutReason("PROMOTE".equals(decision)?null:request.reason().trim());
        item.setOverridden(true); item.setUpdatedAt(Instant.now()); item.setUpdatedBy(actor.userAccountId());
        items.save(item);
        return new PromotionPreviewResponse.StudentDecision(itemId,item.getEnrollmentId(),null,null,null,decision,
                item.getResultPercentage(),item.getDecisionReason(),item.getTargetSectionId(),true,item.getExecutionStatus(),item.getExecutionMessage());
    }


    private PromotionPreviewResponse loadSavedPreview(UUID tenantId,UUID runId,UUID institutionId,UUID fromSessionId) {
        List<Map<String,Object>> saved=jdbc.query("""
            SELECT s.section_id,s.section_name,i.promotion_run_item_id,i.enrollment_id,e.student_profile_id,
                   p.full_name,p.student_code,i.decision,i.result_percentage,i.decision_reason,
                   i.target_section_id,i.overridden,i.execution_status,i.execution_message
              FROM app.section s
              LEFT JOIN app.student_enrollment e ON e.tenant_id=s.tenant_id AND e.institution_id=s.institution_id
                   AND e.section_id=s.section_id AND e.academic_session_id=?
                   AND e.outcome IN ('IN_PROGRESS','PROMOTED','DETAINED','GRADUATED')
              LEFT JOIN app.promotion_run_item i ON i.tenant_id=e.tenant_id AND i.enrollment_id=e.enrollment_id
                   AND i.promotion_run_id=?
              LEFT JOIN app.student_profile p ON p.tenant_id=e.tenant_id AND p.student_profile_id=e.student_profile_id
             WHERE s.tenant_id=? AND s.institution_id=? AND s.academic_session_id=? AND s.status='ACTIVE'
               AND (i.promotion_run_item_id IS NOT NULL OR e.enrollment_id IS NULL OR p.student_profile_id IS NULL OR p.status<>'ACTIVE')
             ORDER BY s.section_name,e.roll_number NULLS LAST,p.student_code
            """,(rs,n)->{
                Map<String,Object> row=new LinkedHashMap<>();
                row.put("sectionId",rs.getObject("section_id",UUID.class));row.put("sectionName",rs.getString("section_name"));
                row.put("itemId",rs.getObject("promotion_run_item_id",UUID.class));
                row.put("enrollmentId",rs.getObject("enrollment_id",UUID.class));
                row.put("studentId",rs.getObject("student_profile_id",UUID.class));
                row.put("name",rs.getString("full_name"));row.put("code",rs.getString("student_code"));
                row.put("decision",rs.getString("decision"));row.put("percentage",rs.getBigDecimal("result_percentage"));
                row.put("reason",rs.getString("decision_reason"));row.put("target",rs.getObject("target_section_id",UUID.class));
                row.put("overridden",rs.getObject("overridden")==null?false:rs.getBoolean("overridden"));
                row.put("executionStatus",rs.getString("execution_status"));row.put("executionMessage",rs.getString("execution_message"));
                return row;
            },fromSessionId,runId,tenantId,institutionId,fromSessionId);
        Map<UUID,List<PromotionPreviewResponse.StudentDecision>> grouped=new LinkedHashMap<>();
        Map<UUID,String> names=new LinkedHashMap<>();
        int promote=0,detain=0,held=0,graduate=0;
        for(Map<String,Object> row:saved){
            UUID section=(UUID)row.get("sectionId");names.put(section,(String)row.get("sectionName"));
            UUID itemId=(UUID)row.get("itemId");
            if(itemId==null) {grouped.computeIfAbsent(section,k->new ArrayList<>());continue;}
            String decision=(String)row.get("decision");
            switch(decision){case "PROMOTE"->promote++;case "DETAIN"->detain++;case "GRADUATE"->graduate++;default->held++;}
            grouped.computeIfAbsent(section,k->new ArrayList<>()).add(new PromotionPreviewResponse.StudentDecision(
                    itemId,(UUID)row.get("enrollmentId"),(UUID)row.get("studentId"),
                    (String)row.get("name"),(String)row.get("code"),decision,(BigDecimal)row.get("percentage"),
                    (String)row.get("reason"),(UUID)row.get("target"),(Boolean)row.get("overridden"),
                    (String)row.get("executionStatus"),(String)row.get("executionMessage")));
        }
        List<PromotionPreviewResponse.SectionPreview> sections=new ArrayList<>();
        names.forEach((sectionId,sectionName)->sections.add(sectionPreview(sectionId,sectionName,grouped.getOrDefault(sectionId,List.of()))));
        return new PromotionPreviewResponse(runId,sections,promote,detain,held,graduate);
    }

    private PromotionPreviewResponse.SectionPreview sectionPreview(UUID sectionId,String sectionName,
            List<PromotionPreviewResponse.StudentDecision> students) {
        int promoted=(int)students.stream().filter(s->"PROMOTE".equals(s.decision())).count();
        int detained=(int)students.stream().filter(s->"DETAIN".equals(s.decision())).count();
        int graduating=(int)students.stream().filter(s->"GRADUATE".equals(s.decision())).count();
        int held=students.size()-promoted-detained-graduating;
        return new PromotionPreviewResponse.SectionPreview(sectionId,sectionName,students,promoted,detained,held,graduating);
    }

    private ResultOutcome resultOutcome(UUID tenantId,UUID institutionId,UUID sessionId,UUID enrollmentId) {
        List<ResultOutcome> rows=jdbc.query("""
            SELECT r.percentage,r.overall_outcome
              FROM app.result r
              JOIN app.exam e ON e.tenant_id=r.tenant_id AND e.institution_id=r.institution_id AND e.exam_id=r.exam_id
              JOIN app.student_enrollment en ON en.tenant_id=r.tenant_id AND en.institution_id=r.institution_id AND en.enrollment_id=r.enrollment_id
              JOIN app.section s ON s.tenant_id=en.tenant_id AND s.institution_id=en.institution_id AND s.section_id=en.section_id
              JOIN app.result_publication rp ON rp.tenant_id=r.tenant_id AND rp.institution_id=r.institution_id
                   AND rp.exam_id=r.exam_id AND rp.status='PUBLISHED'
                   AND (rp.section_id IS NULL OR rp.section_id=en.section_id)
             WHERE r.tenant_id=? AND r.institution_id=? AND r.enrollment_id=?
               AND e.academic_session_id=? AND e.status='COMPLETED'
               AND e.class_id IS NOT DISTINCT FROM s.class_id
               AND e.semester_id IS NOT DISTINCT FROM s.semester_id
               AND r.status IN ('APPROVED','PUBLISHED')
             ORDER BY e.end_date DESC,r.version_no DESC,r.calculated_at DESC
             LIMIT 1
            """,(rs,n)->new ResultOutcome(rs.getBigDecimal("percentage"),rs.getString("overall_outcome")),
                tenantId,institutionId,enrollmentId,sessionId);
        return rows.isEmpty()?null:rows.get(0);
    }

    private UUID programForSection(UUID tenantId,UUID institutionId,UUID semesterId) {
        if(semesterId==null) return null;
        List<UUID> rows=jdbc.query("""
            SELECT py.program_id FROM app.semester sm
              JOIN app.program_year py ON py.tenant_id=sm.tenant_id AND py.institution_id=sm.institution_id AND py.program_year_id=sm.program_year_id
             WHERE sm.tenant_id=? AND sm.institution_id=? AND sm.semester_id=?
            """,(rs,n)->rs.getObject("program_id",UUID.class),tenantId,institutionId,semesterId);
        if(rows.isEmpty()) throw new BusinessRuleViolationException("PROMOTION_PROGRAM_NOT_FOUND","The college semester is not linked to a program. Correct the academic structure or contact the institution administrator.");
        return rows.get(0);
    }

    private BigDecimal resolvePassMark(UUID tenantId,UUID institutionId,UUID programId,UUID sourceSessionId) {
        List<String> rules=jdbc.query("""
            SELECT rules::text FROM app.program_rule_set
             WHERE tenant_id=? AND status='ACTIVE'
               AND (institution_id=? OR institution_id IS NULL)
               AND (program_id=? OR program_id IS NULL)
               AND effective_from<=(SELECT end_date FROM app.academic_session WHERE tenant_id=? AND academic_session_id=?)
             ORDER BY (CASE WHEN institution_id=? THEN 2 ELSE 0 END
                      +CASE WHEN program_id=? THEN 1 ELSE 0 END) DESC,version_no DESC
             LIMIT 1
            """,(rs,n)->rs.getString(1),tenantId,institutionId,programId,tenantId,sourceSessionId,institutionId,programId);
        if(rules.isEmpty()) throw new BusinessRuleViolationException("PROMOTION_RULE_MISSING","No active promotion rule is configured for this institution or program. Ask the Registrar or institution administrator to publish the rule before previewing promotion.");
        try {
            JsonNode root=mapper.readTree(rules.get(0));
            for(String key:List.of("promotionPassPercentage","passPercentage","minimumPassPercentage","pass_percentage","minimum_percentage")) {
                if(root.has(key)&&(root.get(key).isNumber()||root.get(key).isTextual())) {
                    BigDecimal value=new BigDecimal(root.get(key).asText());
                    if(value.compareTo(BigDecimal.ZERO)<0||value.compareTo(new BigDecimal("100"))>0)
                        throw new BusinessRuleViolationException("PROMOTION_RULE_INVALID","The configured pass percentage must be between 0 and 100. Correct the institution's program rules and preview again.");
                    return value;
                }
            }
            throw new BusinessRuleViolationException("PROMOTION_RULE_INVALID","The active promotion rule does not contain a supported pass-percentage field. Ask the Registrar to confirm the rule format.");
        } catch(BusinessRuleViolationException ex) {
            throw ex;
        } catch(Exception ex) {
            throw new BusinessRuleViolationException("PROMOTION_RULE_INVALID","The active promotion rule could not be read. Correct the institution's program rules and preview again.");
        }
    }


    private TargetPlacement resolveTargetPlacement(UUID tenantId,PromotionRun run,UUID classId,UUID semesterId,String sectionName,boolean passed) {
        if(classId!=null) {
            List<Map<String,Object>> current=jdbc.query("""
                SELECT class_id,display_order FROM app.school_class
                 WHERE tenant_id=? AND institution_id=? AND class_id=? AND status='ACTIVE'
                """,(rs,n)->Map.of("classId",rs.getObject("class_id",UUID.class),"displayOrder",rs.getInt("display_order")),
                tenantId,run.getInstitutionId(),classId);
            if(current.isEmpty()) return new TargetPlacement("LEFT_OUT",null,"The current school class is no longer active. Correct the class structure or contact the institution administrator.");
            UUID targetClass=classId;
            String decision="DETAIN";
            String reason="The student did not meet the published promotion rule and will remain in the same class.";
            if(passed) {
                List<UUID> next=jdbc.query("""
                    SELECT class_id FROM app.school_class
                     WHERE tenant_id=? AND institution_id=? AND status='ACTIVE' AND display_order>?
                     ORDER BY display_order,class_id LIMIT 1
                    """,(rs,n)->rs.getObject("class_id",UUID.class),tenantId,run.getInstitutionId(),current.get(0).get("displayOrder"));
                if(next.isEmpty()) return new TargetPlacement("GRADUATE",null,"The student passed the final school class and will become an alumnus.");
                targetClass=next.get(0);decision="PROMOTE";reason="The student met the published promotion rule and will move to the next class.";
            }
            UUID target=sectionForClass(tenantId,run.getInstitutionId(),run.getToSessionId(),targetClass,sectionName);
            if(target==null) return new TargetPlacement("LEFT_OUT",null,"The required next-year class section does not exist. Create the section, then create a new promotion run or contact the institution administrator.");
            return new TargetPlacement(decision,target,reason);
        }
        if(semesterId!=null) {
            List<Map<String,Object>> current=jdbc.query("""
                SELECT sm.semester_number,py.program_id,p.duration_years,p.semesters_per_year
                  FROM app.semester sm
                  JOIN app.program_year py ON py.tenant_id=sm.tenant_id AND py.institution_id=sm.institution_id AND py.program_year_id=sm.program_year_id
                  JOIN app.program p ON p.tenant_id=py.tenant_id AND p.institution_id=py.institution_id AND p.program_id=py.program_id
                 WHERE sm.tenant_id=? AND sm.institution_id=? AND sm.semester_id=? AND p.status='ACTIVE'
                """,(rs,n)->Map.of("semesterNumber",rs.getInt("semester_number"),"programId",rs.getObject("program_id",UUID.class),
                        "durationYears",rs.getInt("duration_years"),"semestersPerYear",rs.getInt("semesters_per_year")),
                tenantId,run.getInstitutionId(),semesterId);
            if(current.isEmpty()) return new TargetPlacement("LEFT_OUT",null,"The current college semester is not linked to an active program. Correct the academic structure or contact the Registrar.");
            int currentNumber=(Integer)current.get(0).get("semesterNumber");
            int finalSemester=(Integer)current.get(0).get("durationYears")*(Integer)current.get(0).get("semestersPerYear");
            if(passed&&currentNumber>=finalSemester)
                return new TargetPlacement("GRADUATE",null,"The student passed the final program semester and will become an alumnus.");
            int targetNumber=passed?currentNumber+1:currentNumber;
            List<UUID> targetSemesters=jdbc.query("""
                SELECT sm.semester_id FROM app.semester sm
                  JOIN app.program_year py ON py.tenant_id=sm.tenant_id AND py.institution_id=sm.institution_id AND py.program_year_id=sm.program_year_id
                 WHERE sm.tenant_id=? AND sm.institution_id=? AND py.program_id=? AND sm.semester_number=?
                """,(rs,n)->rs.getObject("semester_id",UUID.class),tenantId,run.getInstitutionId(),current.get(0).get("programId"),targetNumber);
            if(targetSemesters.isEmpty()) return new TargetPlacement("LEFT_OUT",null,"The next program semester has not been configured. Complete the program structure and contact the Registrar.");
            UUID target=sectionForSemester(tenantId,run.getInstitutionId(),run.getToSessionId(),targetSemesters.get(0),sectionName);
            if(target==null) return new TargetPlacement("LEFT_OUT",null,"The required next-year semester section does not exist. Create the section, then create a new promotion run or contact the institution administrator.");
            return new TargetPlacement(passed?"PROMOTE":"DETAIN",target,passed
                    ?"The student met the published promotion rule and will move to the next semester."
                    :"The student did not meet the published promotion rule and will remain in the same semester.");
        }
        return new TargetPlacement("LEFT_OUT",null,"The current section is not linked to a school class or college semester. Correct the academic structure and contact the institution administrator.");
    }

    private UUID sectionForClass(UUID tenantId,UUID institutionId,UUID sessionId,UUID classId,String sectionName) {
        List<UUID> rows=jdbc.query("""
            SELECT section_id FROM app.section
             WHERE tenant_id=? AND institution_id=? AND academic_session_id=? AND class_id=? AND section_name=? AND status='ACTIVE'
             ORDER BY section_id LIMIT 1
            """,(rs,n)->rs.getObject("section_id",UUID.class),tenantId,institutionId,sessionId,classId,sectionName);
        return rows.isEmpty()?null:rows.get(0);
    }

    private UUID sectionForSemester(UUID tenantId,UUID institutionId,UUID sessionId,UUID semesterId,String sectionName) {
        List<UUID> rows=jdbc.query("""
            SELECT section_id FROM app.section
             WHERE tenant_id=? AND institution_id=? AND academic_session_id=? AND semester_id=? AND section_name=? AND status='ACTIVE'
             ORDER BY section_id LIMIT 1
            """,(rs,n)->rs.getObject("section_id",UUID.class),tenantId,institutionId,sessionId,semesterId,sectionName);
        return rows.isEmpty()?null:rows.get(0);
    }

    private record ResultOutcome(BigDecimal percentage,String outcome) {}
    private record TargetPlacement(String decision,UUID targetSectionId,String reason) {}
}
