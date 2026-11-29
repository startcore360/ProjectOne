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
        if (!List.of("DRAFT", "PENDING_APPROVAL").contains(run.getStatus())) {
            throw new BusinessRuleViolationException("PROMOTION_PREVIEW_LOCKED", "This promotion run can no longer be previewed. Create a new draft or contact the institution administrator.");
        }
        BigDecimal passMark = resolvePassMark(tenantId, run.getInstitutionId());
        items.deleteByIdTenantIdAndPromotionRunId(tenantId, runId);
        List<Map<String,Object>> rows = jdbc.query("""
            SELECT e.enrollment_id,e.student_profile_id,e.section_id,e.roll_number,
                   s.section_name,s.class_id,s.semester_id,p.full_name,p.student_code
              FROM app.student_enrollment e
              JOIN app.section s ON s.tenant_id=e.tenant_id AND s.section_id=e.section_id
              JOIN app.student_profile p ON p.tenant_id=e.tenant_id AND p.student_profile_id=e.student_profile_id
             WHERE e.tenant_id=? AND e.institution_id=? AND e.academic_session_id=?
               AND e.outcome='IN_PROGRESS' AND e.ended_on IS NULL
               AND s.status='ACTIVE' AND p.status='ACTIVE'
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
            }, tenantId, run.getInstitutionId(), run.getFromSessionId());
        Map<UUID,List<PromotionPreviewResponse.StudentDecision>> bySection=new LinkedHashMap<>();
        int promoted=0,detained=0,held=0,graduating=0;
        for(Map<String,Object> row:rows) {
            UUID enrollmentId=(UUID)row.get("enrollmentId");
            UUID sectionId=(UUID)row.get("sectionId");
            UUID targetSection=findTargetSection(tenantId,run,(UUID)row.get("classId"),(UUID)row.get("semesterId"),(String)row.get("sectionName"));
            BigDecimal percentage=resultPercentage(tenantId,run.getInstitutionId(),run.getFromSessionId(),(UUID)row.get("studentProfileId"));
            String decision;
            String reason;
            if(targetSection==null) {
                decision="LEFT_OUT"; reason="No matching active section exists in the next academic year. Resolve the section structure before applying this run."; held++;
            } else if(percentage.compareTo(passMark)>=0) {
                decision="PROMOTE"; reason="Result meets the institution's configured promotion threshold."; promoted++;
            } else {
                decision="DETAIN"; reason="Result is below the institution's configured promotion threshold; the student remains in the same class or semester."; detained++;
            }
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
                    (String)row.get("studentName"),(String)row.get("studentCode"),decision,percentage,reason,targetSection,false);
            bySection.computeIfAbsent(sectionId,k->new ArrayList<>()).add(student);
        }
        List<PromotionPreviewResponse.SectionPreview> sections=new ArrayList<>();
        bySection.forEach((sectionId,students)->{
            String sectionName=rows.stream().filter(r->sectionId.equals(r.get("sectionId"))).map(r->(String)r.get("sectionName")).findFirst().orElse("Section");
            sections.add(new PromotionPreviewResponse.SectionPreview(sectionId,sectionName,students));
        });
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
        if(("PROMOTE".equals(decision)||"DETAIN".equals(decision)) && item.getTargetSectionId()==null)
            throw new BusinessRuleViolationException("TARGET_SECTION_REQUIRED","Create the next-year section before promoting or detaining this student.");
        item.setDecision(decision); item.setDecisionReason(request.reason().trim()); item.setLeftOutReason("PROMOTE".equals(decision)?null:request.reason().trim());
        item.setOverridden(true); item.setUpdatedAt(Instant.now()); item.setUpdatedBy(actor.userAccountId());
        items.save(item);
        return new PromotionPreviewResponse.StudentDecision(itemId,item.getEnrollmentId(),null,null,null,decision,
                item.getResultPercentage(),item.getDecisionReason(),item.getTargetSectionId(),true);
    }

    private BigDecimal resolvePassMark(UUID tenantId,UUID institutionId) {
        List<String> rules=jdbc.query("SELECT rules::text FROM app.program_rule_set WHERE tenant_id=? AND institution_id=? AND status='ACTIVE' AND effective_from<=CURRENT_DATE ORDER BY effective_from DESC,version_no DESC LIMIT 1",
                (rs,n)->rs.getString(1),tenantId,institutionId);
        if(rules.isEmpty()) return new BigDecimal("35.00");
        try {
            JsonNode node=mapper.readTree(rules.get(0));
            for(String key:List.of("promotionPassPercentage","passPercentage","minimumPassPercentage","pass_percentage","minimum_percentage"))
                if(node.has(key)&&node.get(key).isNumber()) return node.get(key).decimalValue();
            return new BigDecimal("35.00");
        } catch(Exception ex) {
            throw new BusinessRuleViolationException("PROMOTION_RULE_INVALID","The active promotion rule could not be read. Correct the institution's program rules and preview again.");
        }
    }

    private UUID findTargetSection(UUID tenantId,PromotionRun run,UUID classId,UUID semesterId,String sectionName) {
        List<UUID> ids=jdbc.query("""
            SELECT section_id FROM app.section
             WHERE tenant_id=? AND institution_id=? AND academic_session_id=?
               AND class_id IS NOT DISTINCT FROM ? AND semester_id IS NOT DISTINCT FROM ?
               AND section_name=? AND status='ACTIVE'
             ORDER BY section_id LIMIT 1
            """,(rs,n)->rs.getObject(1,UUID.class),tenantId,run.getInstitutionId(),run.getToSessionId(),classId,semesterId,sectionName);
        return ids.isEmpty()?null:ids.get(0);
    }

    private BigDecimal resultPercentage(UUID tenantId,UUID institutionId,UUID sessionId,UUID studentId) {
        return jdbc.queryForObject("""
            SELECT CASE WHEN COALESCE(SUM(es.max_marks),0)=0 THEN 0
                        ELSE ROUND(100.0*SUM(COALESCE(em.moderated_marks,em.marks_obtained))/SUM(es.max_marks),2) END
              FROM app.exam_mark em
              JOIN app.exam_schedule es ON es.tenant_id=em.tenant_id AND es.exam_schedule_id=em.exam_schedule_id
              JOIN app.exam_cycle ec ON ec.tenant_id=es.tenant_id AND ec.exam_cycle_id=es.exam_cycle_id
             WHERE em.tenant_id=? AND em.student_profile_id=? AND ec.institution_id=?
               AND ec.academic_session_id=? AND ec.status='COMPLETED' AND em.status='APPROVED'
            """,BigDecimal.class,tenantId,studentId,institutionId,sessionId);
    }
}
