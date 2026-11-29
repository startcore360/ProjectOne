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
        if (List.of("APPROVED","PENDING_APPROVAL","EXECUTED","PARTIAL_EXECUTED","REVERTED").contains(run.getStatus())) return loadSavedPreview(tenantId,runId,run.getInstitutionId(),run.getFromSessionId());
        if (!"DRAFT".equals(run.getStatus())) {
            throw new BusinessRuleViolationException("PROMOTION_PREVIEW_LOCKED", "This promotion run can no longer be previewed. Create a new draft or contact the institution administrator.");
        }
        if(items.existsByIdTenantIdAndPromotionRunId(tenantId,runId)) return loadSavedPreview(tenantId,runId,run.getInstitutionId());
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
               AND (e.enrollment_id IS NULL OR p.student_profile_id IS NOT NULL)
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
            if(enrollmentId==null) continue;
            BigDecimal percentage=resultPercentage(tenantId,run.getInstitutionId(),run.getFromSessionId(),(UUID)row.get("studentProfileId"));
            TargetPlacement placement;
            if(percentage==null) {
                TargetPlacement hold=resolveTargetPlacement(tenantId,run,(UUID)row.get("classId"),(UUID)row.get("semesterId"),(String)row.get("sectionName"),false);
                placement="DETAIN".equals(hold.decision())
                        ?new TargetPlacement("DETAIN",hold.targetSectionId(),"No approved final result is recorded. Hold the student in the same class or semester until results are approved.")
                        :hold;
            } else {
                UUID programId=programForSection(tenantId,(UUID)row.get("semesterId"));
                BigDecimal studentPassMark=resolvePassMark(tenantId,run.getInstitutionId(),programId);
                boolean passed=percentage.compareTo(studentPassMark)>=0;
                placement=resolveTargetPlacement(tenantId,run,(UUID)row.get("classId"),(UUID)row.get("semesterId"),(String)row.get("sectionName"),passed);
            }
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
        sectionNames.forEach((sectionId,sectionName)->sections.add(
                new PromotionPreviewResponse.SectionPreview(sectionId,sectionName,bySection.getOrDefault(sectionId,List.of()))));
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


    private PromotionPreviewResponse loadSavedPreview(UUID tenantId,UUID runId,UUID institutionId) {
        List<Map<String,Object>> saved=jdbc.query("""
            SELECT i.promotion_run_item_id,i.enrollment_id,e.student_profile_id,e.section_id,s.section_name,
                   p.full_name,p.student_code,i.decision,i.result_percentage,i.decision_reason,
                   i.target_section_id,i.overridden,i.execution_status,i.execution_message
              FROM app.promotion_run_item i
              JOIN app.student_enrollment e ON e.tenant_id=i.tenant_id AND e.enrollment_id=i.enrollment_id
              JOIN app.student_profile p ON p.tenant_id=e.tenant_id AND p.student_profile_id=e.student_profile_id
              JOIN app.section s ON s.tenant_id=e.tenant_id AND s.section_id=e.section_id
             WHERE i.tenant_id=? AND i.institution_id=? AND i.promotion_run_id=?
             ORDER BY s.section_name,e.roll_number NULLS LAST,p.student_code
            """,(rs,n)->{
                Map<String,Object> row=new LinkedHashMap<>();
                row.put("itemId",rs.getObject("promotion_run_item_id",UUID.class));
                row.put("enrollmentId",rs.getObject("enrollment_id",UUID.class));
                row.put("studentId",rs.getObject("student_profile_id",UUID.class));
                row.put("sectionId",rs.getObject("section_id",UUID.class));
                row.put("sectionName",rs.getString("section_name"));
                row.put("name",rs.getString("full_name"));row.put("code",rs.getString("student_code"));
                row.put("decision",rs.getString("decision"));row.put("percentage",rs.getBigDecimal("result_percentage"));
                row.put("reason",rs.getString("decision_reason"));row.put("target",rs.getObject("target_section_id",UUID.class));
                row.put("overridden",rs.getBoolean("overridden"));row.put("executionStatus",rs.getString("execution_status"));row.put("executionMessage",rs.getString("execution_message"));return row;
            },tenantId,institutionId,runId);
        Map<UUID,List<PromotionPreviewResponse.StudentDecision>> grouped=new LinkedHashMap<>();
        Map<UUID,String> names=new LinkedHashMap<>();
        int promote=0,detain=0,held=0,graduate=0;
        for(Map<String,Object> row:saved){
            UUID section=(UUID)row.get("sectionId");names.put(section,(String)row.get("sectionName"));
            String decision=(String)row.get("decision");
            switch(decision){case "PROMOTE"->promote++;case "DETAIN"->detain++;case "GRADUATE"->graduate++;default->held++;}
            grouped.computeIfAbsent(section,k->new ArrayList<>()).add(new PromotionPreviewResponse.StudentDecision(
                    (UUID)row.get("itemId"),(UUID)row.get("enrollmentId"),(UUID)row.get("studentId"),
                    (String)row.get("name"),(String)row.get("code"),decision,(BigDecimal)row.get("percentage"),
                    (String)row.get("reason"),(UUID)row.get("target"),(Boolean)row.get("overridden"),(String)row.get("executionStatus"),(String)row.get("executionMessage")));
        }
        List<PromotionPreviewResponse.SectionPreview> sections=new ArrayList<>();
        grouped.forEach((id,students)->sections.add(new PromotionPreviewResponse.SectionPreview(id,names.get(id),students)));
        return new PromotionPreviewResponse(runId,sections,promote,detain,held,graduate);
    }

    private BigDecimal resolvePassMark(UUID tenantId,UUID institutionId,UUID programId) {
        List<String> rules=jdbc.query("SELECT rules::text FROM app.program_rule_set WHERE tenant_id=? AND (institution_id=? OR institution_id IS NULL) AND (program_id=? OR program_id IS NULL) AND status='ACTIVE' AND effective_from<=CURRENT_DATE ORDER BY (program_id IS NOT NULL) DESC,(institution_id IS NOT NULL) DESC,effective_from DESC,version_no DESC LIMIT 1",
                (rs,n)->rs.getString(1),tenantId,institutionId,programId);
        if(rules.isEmpty()) throw new BusinessRuleViolationException("PROMOTION_RULE_MISSING","No active promotion rule is configured for this institution or programme. Set the pass percentage in Program Rules, then preview again.");
        try {
            JsonNode node=mapper.readTree(rules.get(0));
            for(String key:List.of("promotionPassPercentage","passPercentage","minimumPassPercentage","pass_percentage","minimum_percentage"))
                if(node.has(key)&&node.get(key).isNumber()) {
                    BigDecimal value=node.get(key).decimalValue();
                    if(value.compareTo(BigDecimal.ZERO)<0||value.compareTo(new BigDecimal("100"))>0)
                        throw new BusinessRuleViolationException("PROMOTION_RULE_INVALID","The configured pass percentage must be between 0 and 100. Correct the institution's program rules and preview again.");
                    return value;
                }
            throw new BusinessRuleViolationException("PROMOTION_RULE_INVALID","The active promotion rule does not define a supported pass percentage. Update the institution or programme rule before previewing.");
        } catch(BusinessRuleViolationException ex) {
            throw ex;
        } catch(Exception ex) {
            throw new BusinessRuleViolationException("PROMOTION_RULE_INVALID","The active promotion rule could not be read. Correct the institution's program rules and preview again.");
        }
    }

    private UUID programForSection(UUID tenantId,UUID semesterId) {
        if(semesterId==null)return null;
        List<UUID> ids=jdbc.query("SELECT py.program_id FROM app.semester s JOIN app.program_year py ON py.tenant_id=s.tenant_id AND py.program_year_id=s.program_year_id WHERE s.tenant_id=? AND s.semester_id=?",
                (rs,n)->rs.getObject(1,UUID.class),tenantId,semesterId);
        return ids.isEmpty()?null:ids.get(0);
    }

    private TargetPlacement resolveTargetPlacement(UUID tenantId,PromotionRun run,UUID classId,UUID semesterId,String sectionName,boolean passed) {
        if(classId!=null) {
            UUID destinationClass=classId;
            if(passed) {
                List<UUID> next=jdbc.query("""
                    SELECT next.class_id FROM app.school_class current
                    JOIN app.school_class next ON next.tenant_id=current.tenant_id AND next.institution_id=current.institution_id
                     WHERE current.tenant_id=? AND current.institution_id=? AND current.class_id=?
                       AND next.status='ACTIVE' AND next.display_order>current.display_order
                     ORDER BY next.display_order LIMIT 1
                    """,(rs,n)->rs.getObject(1,UUID.class),tenantId,run.getInstitutionId(),classId);
                if(next.isEmpty()) return new TargetPlacement("GRADUATE",null,"The student passed the final configured school class and will become an alumnus.");
                destinationClass=next.get(0);
            }
            UUID target=findSection(tenantId,run,destinationClass,null,sectionName);
            if(target==null)return new TargetPlacement("LEFT_OUT",null,"No active section is configured for the destination class in the next academic year. Create the section and preview again.");
            return passed?new TargetPlacement("PROMOTE",target,"Result meets the institution's promotion threshold; place the student in the next class.")
                    :new TargetPlacement("DETAIN",target,"Result is below the institution's promotion threshold; repeat the same class.");
        }
        if(semesterId!=null) {
            UUID destinationSemester=semesterId;
            if(passed) {
                List<UUID> next=jdbc.query("""
                    SELECT n.semester_id FROM app.semester current
                    JOIN app.program_year current_year ON current_year.tenant_id=current.tenant_id AND current_year.program_year_id=current.program_year_id
                    JOIN app.semester n ON n.tenant_id=current.tenant_id
                    JOIN app.program_year next_year ON next_year.tenant_id=n.tenant_id AND next_year.program_year_id=n.program_year_id AND next_year.program_id=current_year.program_id
                     WHERE current.tenant_id=? AND current.institution_id=? AND current.semester_id=?
                       AND n.semester_number=current.semester_number+1
                     ORDER BY n.semester_number LIMIT 1
                    """,(rs,n)->rs.getObject(1,UUID.class),tenantId,run.getInstitutionId(),semesterId);
                if(next.isEmpty()) {
                    Integer finalSemester=jdbc.queryForObject("""
                        SELECT CASE WHEN s.semester_number >= p.duration_years*p.semesters_per_year THEN 1 ELSE 0 END
                          FROM app.semester s JOIN app.program_year py ON py.tenant_id=s.tenant_id AND py.program_year_id=s.program_year_id
                          JOIN app.program p ON p.tenant_id=py.tenant_id AND p.program_id=py.program_id
                         WHERE s.tenant_id=? AND s.semester_id=?
                        """,Integer.class,tenantId,semesterId);
                    if(finalSemester!=null&&finalSemester==1)return new TargetPlacement("GRADUATE",null,"The student passed the final configured programme semester and will become an alumnus.");
                    return new TargetPlacement("LEFT_OUT",null,"The next programme semester is not configured. Resolve the programme structure and preview again.");
                }
                destinationSemester=next.get(0);
            }
            UUID target=findSection(tenantId,run,null,destinationSemester,sectionName);
            if(target==null)return new TargetPlacement("LEFT_OUT",null,"No active section is configured for the destination semester in the next academic year. Create the section and preview again.");
            return passed?new TargetPlacement("PROMOTE",target,"Result meets the institution's promotion threshold; place the student in the next semester.")
                    :new TargetPlacement("DETAIN",target,"Result is below the institution's promotion threshold; repeat the same semester.");
        }
        return new TargetPlacement("LEFT_OUT",null,"The current section has no class or semester mapping. Correct the section structure before applying promotion.");
    }

    private UUID findSection(UUID tenantId,PromotionRun run,UUID classId,UUID semesterId,String sectionName) {
        List<UUID> ids=jdbc.query("""
            SELECT section_id FROM app.section
             WHERE tenant_id=? AND institution_id=? AND academic_session_id=?
               AND class_id IS NOT DISTINCT FROM ? AND semester_id IS NOT DISTINCT FROM ?
               AND status='ACTIVE'
             ORDER BY CASE WHEN section_name=? THEN 0 ELSE 1 END,section_name,section_id LIMIT 1
            """,(rs,n)->rs.getObject(1,UUID.class),tenantId,run.getInstitutionId(),run.getToSessionId(),classId,semesterId,sectionName);
        return ids.isEmpty()?null:ids.get(0);
    }
    private record TargetPlacement(String decision,UUID targetSectionId,String reason) {}

    private BigDecimal resultPercentage(UUID tenantId,UUID institutionId,UUID sessionId,UUID studentId) {
        return jdbc.queryForObject("""
            SELECT CASE WHEN COUNT(em.exam_mark_id)=0 OR COALESCE(SUM(es.max_marks),0)=0 THEN NULL
                        ELSE ROUND(100.0*SUM(COALESCE(em.moderated_marks,em.marks_obtained))/SUM(es.max_marks),2) END
              FROM app.exam_mark em
              JOIN app.exam_schedule es ON es.tenant_id=em.tenant_id AND es.exam_schedule_id=em.exam_schedule_id
              JOIN app.exam_cycle ec ON ec.tenant_id=es.tenant_id AND ec.exam_cycle_id=es.exam_cycle_id
             WHERE em.tenant_id=? AND em.student_profile_id=? AND ec.institution_id=?
               AND ec.academic_session_id=? AND ec.status='COMPLETED' AND em.status='APPROVED'
            """,BigDecimal.class,tenantId,studentId,institutionId,sessionId);
    }
}
