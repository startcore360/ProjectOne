package com.edu360.api.academic;

import com.edu360.api.approval.ApprovalOutcomeHandler;
import com.edu360.api.approval.ApprovalRequest;
import com.edu360.api.approval.ApprovalRequestId;
import com.edu360.api.approval.ApprovalRequestRepository;
import com.edu360.api.approval.ApprovalStep;
import com.edu360.api.approval.ApprovalStepId;
import com.edu360.api.approval.ApprovalStepRepository;
import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.exception.BusinessRuleViolationException;
import com.edu360.api.exception.ResourceNotFoundException;
import com.edu360.api.rbac.PermissionEvaluatorService;
import com.edu360.api.rbac.RbacPrincipal;
import com.edu360.api.rbac.RbacScope;
import com.edu360.api.rbac.RbacTarget;
import com.edu360.api.tenant.TenantContext;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Result publication, withdrawal approval and marksheet read model over the existing V4 result tables. */
@Service
public class ResultPublicationService implements ApprovalOutcomeHandler {
    private final JdbcTemplate jdbc;
    private final PermissionEvaluatorService permissions;
    private final ApprovalRequestRepository approvalRequests;
    private final ApprovalStepRepository approvalSteps;

    public ResultPublicationService(JdbcTemplate jdbc, PermissionEvaluatorService permissions,
            ApprovalRequestRepository approvalRequests, ApprovalStepRepository approvalSteps) {
        this.jdbc=jdbc; this.permissions=permissions; this.approvalRequests=approvalRequests; this.approvalSteps=approvalSteps;
    }

    private com.edu360.api.audit.AuditLogService auditLogService;

    /** Optional so the narrow unit tests can build the service without the audit store. */
    @org.springframework.beans.factory.annotation.Autowired(required=false)
    public void setAuditLogService(com.edu360.api.audit.AuditLogService auditLogService) { this.auditLogService=auditLogService; }

    private com.edu360.api.approval.StandaloneCollegeApprovals collegeApprovals;

    /** Standalone-college approval ladder (decision TPA-16); null for every other tenant. */
    @org.springframework.beans.factory.annotation.Autowired(required=false)
    public void setStandaloneCollegeApprovals(com.edu360.api.approval.StandaloneCollegeApprovals approvals) { this.collegeApprovals=approvals; }

    /** Papers in scope x active students of the paper's class/semester, per exam cycle and section (BLK-09). */
    private static final String CYCLE_PAIRS = """
            WITH pairs AS (
              SELECT ec.exam_cycle_id, s.section_id, es.exam_schedule_id, es.exam_date, e.student_profile_id
                FROM app.exam_cycle ec
                JOIN app.exam_schedule es ON es.tenant_id=ec.tenant_id AND es.exam_cycle_id=ec.exam_cycle_id
                JOIN app.course_offering co ON co.tenant_id=es.tenant_id AND co.course_offering_id=es.course_offering_id
                JOIN app.section s ON s.tenant_id=co.tenant_id AND s.institution_id=co.institution_id
                     AND (s.class_id=co.class_id OR s.semester_id=co.semester_id)
                JOIN app.student_enrollment e ON e.tenant_id=s.tenant_id AND e.institution_id=s.institution_id
                     AND e.section_id=s.section_id AND e.academic_session_id=ec.academic_session_id
                     AND e.outcome='IN_PROGRESS' AND e.ended_on IS NULL
                JOIN app.student_profile sp ON sp.tenant_id=e.tenant_id AND sp.institution_id=e.institution_id
                     AND sp.student_profile_id=e.student_profile_id AND sp.status='ACTIVE'
               WHERE ec.tenant_id=? AND ec.institution_id=?
            )
            """;

    /**
     * BLK-09: every exam cycle of the institution with, per class section, how many marks are
     * approved, waiting or missing, and whether that section's result is already published.
     */
    @Transactional(readOnly=true)
    public List<Map<String,Object>> examCycleReadiness(UUID tenantId,TenantPrincipal actor,UUID institutionId) {
        authorizeAny(tenantId,actor,institutionId,"RESULT_VIEW","RESULT_PUBLISH","RESULT_WITHDRAW");
        List<Map<String,Object>> rows=jdbc.queryForList(CYCLE_PAIRS + """
                SELECT ec.exam_cycle_id, ec.cycle_name, ec.status AS cycle_status, ec.start_date, ec.end_date,
                       s.section_id, COALESCE(sc.class_name, sm.label, '') AS class_name, s.section_name,
                       count(DISTINCT pr.student_profile_id) AS students,
                       count(DISTINCT pr.exam_schedule_id) AS papers,
                       max(pr.exam_date) AS last_exam_date,
                       count(*) AS expected_marks,
                       count(em.exam_mark_id) FILTER (WHERE em.status='APPROVED') AS approved_marks,
                       count(em.exam_mark_id) FILTER (WHERE em.status<>'APPROVED') AS pending_marks,
                       count(*) FILTER (WHERE em.exam_mark_id IS NULL) AS missing_marks,
                       pub.result_publication_id AS publication_id, pub.published_at
                  FROM pairs pr
                  JOIN app.exam_cycle ec ON ec.tenant_id=? AND ec.exam_cycle_id=pr.exam_cycle_id
                  JOIN app.section s ON s.tenant_id=ec.tenant_id AND s.section_id=pr.section_id
                  LEFT JOIN app.school_class sc ON sc.tenant_id=s.tenant_id AND sc.class_id=s.class_id
                  LEFT JOIN app.semester sm ON sm.tenant_id=s.tenant_id AND sm.semester_id=s.semester_id
                  LEFT JOIN app.exam_mark em ON em.tenant_id=ec.tenant_id AND em.exam_schedule_id=pr.exam_schedule_id
                       AND em.student_profile_id=pr.student_profile_id
                  LEFT JOIN LATERAL (
                       SELECT rp.result_publication_id, rp.published_at FROM app.result_publication rp
                        WHERE rp.tenant_id=ec.tenant_id AND rp.exam_cycle_id=ec.exam_cycle_id AND rp.status='PUBLISHED'
                          AND (rp.section_id=s.section_id OR rp.section_id IS NULL)
                        ORDER BY rp.published_at DESC LIMIT 1) pub ON true
                 GROUP BY ec.exam_cycle_id, ec.cycle_name, ec.status, ec.start_date, ec.end_date, s.section_id,
                          sc.class_name, sm.label, s.section_name, pub.result_publication_id, pub.published_at
                 ORDER BY ec.start_date DESC, class_name, s.section_name
                """,tenantId,institutionId,tenantId);
        java.time.LocalDate today=today(tenantId);
        return rows.stream().map(row->{
            Map<String,Object> out=new java.util.LinkedHashMap<>(row);
            java.time.LocalDate last=ExaminationService.date(row.get("last_exam_date"));
            out.put("exams_held",last==null||!last.isAfter(today));
            return out;
        }).collect(java.util.stream.Collectors.toList());
    }

    private com.edu360.api.time.TenantClock tenantClock;

    @org.springframework.beans.factory.annotation.Autowired(required=false)
    public void setTenantClock(com.edu360.api.time.TenantClock clock) { this.tenantClock=clock; }

    private java.time.LocalDate today(UUID tenantId) {
        return tenantClock!=null?tenantClock.today(tenantId):java.time.LocalDate.now(com.edu360.api.time.TenantClock.DEFAULT_ZONE);
    }

    /** EX-14 (decided 25 Dec 2026): a result cannot be published before the day of its last paper. */
    private void requireExamsHeld(UUID tenantId,UUID examCycleId,UUID sectionId) {
        if(examCycleId==null) return;
        java.time.LocalDate last=jdbc.queryForObject("""
                SELECT max(es.exam_date) FROM app.exam_schedule es
                  JOIN app.course_offering co ON co.tenant_id=es.tenant_id AND co.course_offering_id=es.course_offering_id
                 WHERE es.tenant_id=? AND es.exam_cycle_id=?
                   AND (?::uuid IS NULL OR EXISTS (SELECT 1 FROM app.section s WHERE s.tenant_id=es.tenant_id AND s.section_id=?::uuid
                          AND (s.class_id=co.class_id OR s.semester_id=co.semester_id)))
                """,java.time.LocalDate.class,tenantId,examCycleId,sectionId,sectionId);
        if(last!=null&&last.isAfter(today(tenantId))) throw new BusinessRuleViolationException("RESULT_BEFORE_EXAM_DATE",
                "The last paper of this exam is on "+ExaminationService.words(last)+". Results can be published from that day.");
    }

    /**
     * D5 publishResults for an exam cycle (BLK-09): the mode-correct publisher publishes one exam for
     * one class section (or the whole exam). The DB trigger app.fn_publish_gate() is the real gate;
     * this pre-check only turns its refusal into a message that names what is missing.
     */
    @Transactional
    public Map<String,Object> publishExamCycle(UUID tenantId,TenantPrincipal actor,UUID institutionId,UUID examCycleId,UUID sectionId) {
        if(institutionId==null||examCycleId==null) throw new BusinessRuleViolationException("VALIDATION_FAILED","Choose the institution and the exam to publish.");
        authorize(tenantId,actor,"RESULT_PUBLISH",institutionId);
        Integer cycles=jdbc.queryForObject("SELECT count(*) FROM app.exam_cycle WHERE tenant_id=? AND institution_id=? AND exam_cycle_id=?",
                Integer.class,tenantId,institutionId,examCycleId);
        if(cycles==null||cycles==0) throw new ResourceNotFoundException("Exam not found in this institution.");
        if(sectionId!=null) {
            Integer sections=jdbc.queryForObject("SELECT count(*) FROM app.section WHERE tenant_id=? AND institution_id=? AND section_id=?",
                    Integer.class,tenantId,institutionId,sectionId);
            if(sections==null||sections==0) throw new ResourceNotFoundException("Class section not found in this institution.");
        }
        String role=TenantContext.currentActiveRoleCode();
        if(role==null||role.isBlank()) throw new BusinessRuleViolationException("ACTIVE_ROLE_REQUIRED","Select your active publishing role.");
        String basis=publisherBasis(role,publisher(tenantId,institutionId));
        requireExamsHeld(tenantId,examCycleId,sectionId);

        List<Map<String,Object>> problems=jdbc.queryForList(CYCLE_PAIRS + """
                SELECT sp.full_name AS student_name, sub.subject_name,
                       CASE WHEN em.exam_mark_id IS NULL THEN 'MISSING' ELSE em.status END AS mark_status
                  FROM pairs pr
                  JOIN app.student_profile sp ON sp.tenant_id=? AND sp.student_profile_id=pr.student_profile_id
                  JOIN app.exam_schedule es ON es.tenant_id=sp.tenant_id AND es.exam_schedule_id=pr.exam_schedule_id
                  JOIN app.course_offering co ON co.tenant_id=es.tenant_id AND co.course_offering_id=es.course_offering_id
                  JOIN app.subject sub ON sub.tenant_id=co.tenant_id AND sub.subject_id=co.subject_id
                  LEFT JOIN app.exam_mark em ON em.tenant_id=es.tenant_id AND em.exam_schedule_id=es.exam_schedule_id
                       AND em.student_profile_id=pr.student_profile_id
                 WHERE pr.exam_cycle_id=? AND (?::uuid IS NULL OR pr.section_id=?::uuid)
                   AND (em.exam_mark_id IS NULL OR em.status<>'APPROVED')
                 ORDER BY sp.full_name, sub.subject_name
                """,tenantId,institutionId,tenantId,examCycleId,sectionId,sectionId);
        if(!problems.isEmpty()) throw new BusinessRuleViolationException("RESULT_NOT_APPROVED",notReadyMessage(problems));

        UUID newId=UUID.randomUUID();
        try {
            jdbc.update("""
                    INSERT INTO app.result_publication
                    (tenant_id,result_publication_id,institution_id,exam_cycle_id,section_id,published_by_user_id,
                     published_active_role,publisher_basis,status,created_by,updated_by)
                    VALUES (?,?,?,?,?,?,?,?, 'PUBLISHED',?,?)
                    """,tenantId,newId,institutionId,examCycleId,sectionId,
                    actor.userAccountId(),role,basis,actor.userAccountId(),actor.userAccountId());
        } catch(org.springframework.dao.DuplicateKeyException ex) {
            throw new com.edu360.api.exception.ApiException(org.springframework.http.HttpStatus.CONFLICT,"ALREADY_PUBLISHED","These results are already published. Withdraw them first to publish a new version.");
        } catch(DataAccessException ex) {
            throw publishGateMessage(ex);
        }
        if(auditLogService!=null) {
            java.util.Map<String,Object> values=new java.util.LinkedHashMap<>();
            values.put("exam_cycle_id",examCycleId.toString());
            if(sectionId!=null) values.put("section_id",sectionId.toString());
            values.put("publisher_basis",basis);
            values.put("status","PUBLISHED");
            auditLogService.record(new com.edu360.api.audit.AuditEntry(com.edu360.api.audit.AuditEventType.RESULT_PUBLISHED,
                    "RESULT_PUBLISH","RESULT_PUBLICATION",newId,institutionId,null,values,1,"P","SUCCESS"));
        }
        return publication(tenantId,newId);
    }

    /** "Not ready to publish: ..." naming up to five student/subject pairs, then a count of the rest. */
    static String notReadyMessage(List<Map<String,Object>> problems) {
        long missing=problems.stream().filter(p->"MISSING".equals(p.get("mark_status"))).count();
        long waiting=problems.size()-missing;
        StringBuilder text=new StringBuilder("Not ready to publish. ");
        if(missing>0) text.append(missing).append(missing==1?" mark is not entered yet":" marks are not entered yet");
        if(missing>0&&waiting>0) text.append(" and ");
        if(waiting>0) text.append(waiting).append(waiting==1?" mark is not approved yet":" marks are not approved yet");
        text.append(": ");
        List<String> names=problems.stream().limit(5).map(p->p.get("student_name")+" - "+p.get("subject_name")
                +("MISSING".equals(p.get("mark_status"))?" (not entered)":"REJECTED".equals(p.get("mark_status"))?" (sent back)":" (waiting for approval)")).toList();
        text.append(String.join("; ",names));
        if(problems.size()>5) text.append("; and ").append(problems.size()-5).append(" more");
        text.append(". Enter an absent mark for a student who missed the paper.");
        return text.toString();
    }

    @Transactional(readOnly=true)
    public List<Map<String,Object>> exams(UUID tenantId,TenantPrincipal actor,UUID institutionId) {
        authorizeAny(tenantId,actor,institutionId,"RESULT_VIEW","RESULT_PUBLISH","RESULT_WITHDRAW");
        // FN-41: legacy D4 exams plus every exam cycle with at least one live publication (the marks model in use).
        return jdbc.queryForList("""
                SELECT exam_id,exam_name,exam_type,start_date,end_date,status FROM (
                  SELECT exam_id,exam_name,exam_type,start_date,end_date,status FROM app.exam
                   WHERE tenant_id=? AND institution_id=?
                  UNION ALL
                  SELECT ec.exam_cycle_id,ec.cycle_name,ec.cycle_type,ec.start_date,ec.end_date,'PUBLISHED'
                    FROM app.exam_cycle ec
                   WHERE ec.tenant_id=? AND ec.institution_id=?
                     AND EXISTS (SELECT 1 FROM app.result_publication rp WHERE rp.tenant_id=ec.tenant_id
                                   AND rp.exam_cycle_id=ec.exam_cycle_id AND rp.status='PUBLISHED')
                ) x ORDER BY start_date DESC NULLS LAST,exam_name
                """,tenantId,institutionId,tenantId,institutionId);
    }

    @Transactional(readOnly=true)
    public List<Map<String,Object>> publications(UUID tenantId,TenantPrincipal actor,UUID institutionId) {
        authorizeAny(tenantId,actor,institutionId,"RESULT_VIEW","RESULT_PUBLISH","RESULT_WITHDRAW");
        return jdbc.queryForList("""
                SELECT rp.result_publication_id,rp.exam_id,rp.exam_cycle_id,COALESCE(e.exam_name,ec.cycle_name) AS exam_name,
                       rp.section_id,s.section_name,COALESCE(sc.class_name,sm.label) AS class_name,
                       rp.status,rp.published_at,rp.withdrawn_at,rp.publisher_basis
                  FROM app.result_publication rp
                  LEFT JOIN app.exam e ON e.tenant_id=rp.tenant_id AND e.exam_id=rp.exam_id
                  LEFT JOIN app.exam_cycle ec ON ec.tenant_id=rp.tenant_id AND ec.exam_cycle_id=rp.exam_cycle_id
                  LEFT JOIN app.section s ON s.tenant_id=rp.tenant_id AND s.institution_id=rp.institution_id AND s.section_id=rp.section_id
                  LEFT JOIN app.school_class sc ON sc.tenant_id=s.tenant_id AND sc.class_id=s.class_id
                  LEFT JOIN app.semester sm ON sm.tenant_id=s.tenant_id AND sm.semester_id=s.semester_id
                 WHERE rp.tenant_id=? AND rp.institution_id=?
                 ORDER BY rp.published_at DESC
                """,tenantId,institutionId);
    }

    @Transactional(readOnly=true)
    public Map<String,Object> marksheet(UUID tenantId,TenantPrincipal actor,UUID institutionId,UUID examId,String admissionNumber) {
        authorize(tenantId,actor,"RESULT_VIEW",institutionId);
        return publishedMarksheet(tenantId,institutionId,examId,admissionNumber);
    }

    /**
     * EX-27: one student's own published marksheet, for the student portal download. The caller has already proven
     * the student is the signed-in person, authorized RESULT_VIEW_OWN and found the result in their published list.
     */
    @Transactional(readOnly=true)
    public Map<String,Object> publishedMarksheet(UUID tenantId,UUID institutionId,UUID examId,String admissionNumber) {
        Map<String,Object> result;
        try {
            result=jdbc.queryForMap("""
                    SELECT r.result_id,r.institution_id,r.exam_id,r.enrollment_id,p.full_name,p.student_code,p.admission_id,
                           x.exam_name,r.total_marks,r.max_total_marks,r.percentage,r.overall_outcome,
                           r.semester_gpa,r.cgpa,'PUBLISHED' AS status,r.calculated_at,gsv.scheme_name
                      FROM app.result r
                      JOIN app.student_enrollment e ON e.tenant_id=r.tenant_id AND e.institution_id=r.institution_id AND e.enrollment_id=r.enrollment_id
                      JOIN app.student_profile p ON p.tenant_id=e.tenant_id AND p.institution_id=e.institution_id AND p.student_profile_id=e.student_profile_id
                      JOIN app.exam x ON x.tenant_id=r.tenant_id AND x.institution_id=r.institution_id AND x.exam_id=r.exam_id
                      JOIN app.grading_scheme_version gsv ON gsv.tenant_id=r.tenant_id AND gsv.grading_scheme_version_id=r.grading_scheme_version_id
                     WHERE r.tenant_id=? AND r.institution_id=? AND r.exam_id=?
                       AND (p.admission_id=? OR p.student_code=?)
                       AND EXISTS (
                         SELECT 1 FROM app.result_publication rp
                          WHERE rp.tenant_id=r.tenant_id AND rp.institution_id=r.institution_id
                            AND rp.exam_id=r.exam_id AND rp.status='PUBLISHED'
                            AND (rp.section_id IS NULL OR rp.section_id=e.section_id)
                       )
                    """,tenantId,institutionId,examId,admissionNumber,admissionNumber);
        } catch(org.springframework.dao.EmptyResultDataAccessException ex) {
            Map<String,Object> cycleSheet=examCycleMarksheet(tenantId,institutionId,examId,admissionNumber);
            if(cycleSheet!=null) return cycleSheet;
            throw new ResourceNotFoundException("No result was found for that admission number and exam.");
        }
        List<Map<String,Object>> lines=jdbc.queryForList("""
                SELECT s.subject_name,rl.marks_obtained,rl.grade_label,rl.grade_points,rl.credits,rl.is_pass,rl.special_code
                  FROM app.result_line rl JOIN app.subject s
                    ON s.tenant_id=rl.tenant_id AND s.institution_id=rl.institution_id AND s.subject_id=rl.subject_id
                 WHERE rl.tenant_id=? AND rl.institution_id=? AND rl.result_id=?
                 ORDER BY s.subject_name
                """,tenantId,institutionId,result.get("result_id"));
        result.put("lines",lines);
        result.putAll(letterhead(tenantId,(UUID)result.get("enrollment_id")));
        return result;
    }

    /** The school, class and year printed at the top of a marksheet (EX-23). */
    private Map<String,Object> letterhead(UUID tenantId,UUID enrollmentId) {
        List<Map<String,Object>> rows=jdbc.queryForList("""
                SELECT i.institution_name,i.institution_type,COALESCE(sc.class_name,sm.label) AS class_name,s.section_name,
                       a.session_label AS academic_session_label
                  FROM app.student_enrollment e
                  JOIN app.institution i ON i.tenant_id=e.tenant_id AND i.institution_id=e.institution_id
                  LEFT JOIN app.section s ON s.tenant_id=e.tenant_id AND s.institution_id=e.institution_id AND s.section_id=e.section_id
                  LEFT JOIN app.school_class sc ON sc.tenant_id=s.tenant_id AND sc.class_id=s.class_id
                  LEFT JOIN app.semester sm ON sm.tenant_id=s.tenant_id AND sm.semester_id=s.semester_id
                  LEFT JOIN app.academic_session a ON a.tenant_id=e.tenant_id AND a.academic_session_id=e.academic_session_id
                 WHERE e.tenant_id=? AND e.enrollment_id=?
                """,tenantId,enrollmentId);
        return rows.isEmpty()?Map.of():rows.get(0);
    }

    /**
     * FN-41: marksheet for an exam cycle (T7 marks model) that is published for the student's section,
     * built from the student's APPROVED marks. Null when the exam is not a published cycle for them.
     */
    private Map<String,Object> examCycleMarksheet(UUID tenantId,UUID institutionId,UUID examCycleId,String admissionNumber) {
        List<Map<String,Object>> heads=jdbc.queryForList("""
                SELECT e.enrollment_id,p.student_profile_id,p.full_name,p.student_code,p.admission_id,ec.cycle_name AS exam_name,
                       rp.published_at
                  FROM app.exam_cycle ec
                  JOIN app.student_enrollment e ON e.tenant_id=ec.tenant_id AND e.institution_id=ec.institution_id
                       AND e.academic_session_id=ec.academic_session_id
                  JOIN app.student_profile p ON p.tenant_id=e.tenant_id AND p.institution_id=e.institution_id
                       AND p.student_profile_id=e.student_profile_id
                  JOIN app.result_publication rp ON rp.tenant_id=ec.tenant_id AND rp.exam_cycle_id=ec.exam_cycle_id
                       AND rp.institution_id=ec.institution_id AND rp.status='PUBLISHED'
                       AND (rp.section_id IS NULL OR rp.section_id=e.section_id)
                 WHERE ec.tenant_id=? AND ec.institution_id=? AND ec.exam_cycle_id=?
                   AND (p.admission_id=? OR p.student_code=?)
                 ORDER BY (p.student_code=?) DESC, rp.published_at DESC LIMIT 1
                """,tenantId,institutionId,examCycleId,admissionNumber,admissionNumber,admissionNumber);
        if(heads.isEmpty()) return null;
        Map<String,Object> head=heads.get(0);
        UUID studentId=(UUID)head.get("student_profile_id");
        PublishedResultsReader reader=new PublishedResultsReader(jdbc);
        List<Map<String,Object>> raw=reader.cycleLines(tenantId,studentId,examCycleId);
        if(raw.isEmpty()) return null;
        Map<String,Object> summary=reader.withLineGrades(PublishedResultsReader.summarise(Map.of(),"EXAM",raw),tenantId,institutionId);
        Map<String,Object> sheet=new java.util.LinkedHashMap<>();
        sheet.put("full_name",head.get("full_name"));
        sheet.put("admission_id",head.get("admission_id"));
        sheet.put("student_code",head.get("student_code"));
        sheet.put("exam_name",head.get("exam_name"));
        sheet.put("published_at",head.get("published_at"));
        sheet.putAll(letterhead(tenantId,(UUID)head.get("enrollment_id")));
        sheet.put("total_marks",summary.get("total_marks"));
        sheet.put("max_total_marks",summary.get("max_total_marks"));
        sheet.put("percentage",summary.get("percentage"));
        sheet.put("overall_outcome",summary.get("overall_outcome"));
        sheet.put("semester_gpa",null);
        sheet.put("cgpa",null);
        sheet.put("status","PUBLISHED");
        sheet.put("grade_letter",new GradeLookup(jdbc).gradeFor(tenantId,institutionId,(java.math.BigDecimal)summary.get("percentage")));
        List<String> scheme=jdbc.queryForList("""
                SELECT scheme_name FROM app.grading_scheme_version
                 WHERE tenant_id=? AND (institution_id=? OR institution_id IS NULL) AND status='ACTIVE'
                   AND (effective_from IS NULL OR effective_from<=current_date)
                 ORDER BY (institution_id IS NULL), effective_from DESC NULLS LAST, version_no DESC LIMIT 1
                """,String.class,tenantId,institutionId);
        sheet.put("scheme_name",scheme.isEmpty()?"No grading scheme":scheme.get(0));
        GradeLookup lookup=new GradeLookup(jdbc);
        List<Map<String,Object>> lines=new java.util.ArrayList<>();
        @SuppressWarnings("unchecked")
        List<Map<String,Object>> shaped=(List<Map<String,Object>>)summary.get("lines");
        for(Map<String,Object> line:shaped) {
            Map<String,Object> out=new java.util.LinkedHashMap<>();
            out.put("subject_name",line.get("subject_name"));
            out.put("marks_obtained",line.get("marks_obtained"));
            out.put("max_marks",line.get("max_marks"));
            out.put("pass_marks",line.get("pass_marks"));
            out.put("grade_label",line.get("grade_label"));
            // UX-43: the band's grade points for this subject's own percentage.
            Object got=line.get("marks_obtained"), max=line.get("max_marks");
            java.math.BigDecimal pct=got instanceof Number g && max instanceof Number m && m.doubleValue()>0
                    ? new java.math.BigDecimal(g.toString()).multiply(java.math.BigDecimal.valueOf(100))
                        .divide(new java.math.BigDecimal(m.toString()),2,java.math.RoundingMode.HALF_UP)
                    : null;
            out.put("grade_points",Boolean.TRUE.equals(line.get("is_absent"))?null:lookup.pointsFor(tenantId,institutionId,pct));
            out.put("credits",null);
            out.put("is_pass",line.get("is_pass"));
            out.put("special_code",Boolean.TRUE.equals(line.get("is_absent"))?"AB":null);
            lines.add(out);
        }
        sheet.put("lines",lines);
        return sheet;
    }

    @Transactional
    public Map<String,Object> withdraw(UUID tenantId,TenantPrincipal actor,UUID publicationId,String reason) {
        if(reason==null||reason.isBlank()) throw new BusinessRuleViolationException("RESULT_WITHDRAW_REASON_REQUIRED","Enter a reason before withdrawing published results.");
        if(reason.length()>1000) throw new BusinessRuleViolationException("RESULT_WITHDRAW_REASON_TOO_LONG","Keep the withdrawal reason within 1,000 characters.");
        Map<String,Object> publication=publication(tenantId,publicationId);
        UUID institutionId=(UUID)publication.get("institution_id");
        authorize(tenantId,actor,"RESULT_WITHDRAW",institutionId);
        if(!"PUBLISHED".equals(publication.get("status"))) throw new BusinessRuleViolationException("RESULT_NOT_PUBLISHED","Only a currently published result can be withdrawn.");
        String role=TenantContext.currentActiveRoleCode();
        if(role==null||role.isBlank()) throw new BusinessRuleViolationException("ACTIVE_ROLE_REQUIRED","Select your active role before withdrawing results.");
        Publisher publisher=publisher(tenantId,institutionId);
        if(publisher==Publisher.CONTROLLER && !"CONTROLLER_OF_EXAMINATIONS".equalsIgnoreCase(role))
            throw new BusinessRuleViolationException("WRONG_WITHDRAWER_FOR_MODE","The Controller of Examinations publishes and withdraws the results of this college. Ask them to withdraw this result.");
        if(publisher==Publisher.COLLEGE_ADMIN && !"COLLEGE_ADMIN".equalsIgnoreCase(role))
            throw new BusinessRuleViolationException("WRONG_WITHDRAWER_FOR_MODE","The College Admin publishes the results of this college and must request the withdrawal.");
        if(publisher==Publisher.SCHOOL && !"SCHOOL_PRINCIPAL".equalsIgnoreCase(role))
            throw new BusinessRuleViolationException("WRONG_WITHDRAWER_FOR_MODE","Only the School Principal can withdraw school results.");
        boolean requiresApproval=publisher==Publisher.COLLEGE_ADMIN;
        UUID requestId=UUID.randomUUID(),approvalId=null;
        if(requiresApproval) {
            // "Principal" was never a role, so nobody could decide these. A standalone college uses its own ladder.
            List<String> ladder=collegeApprovals==null?null:collegeApprovals.stepRoles(tenantId,institutionId,
                    com.edu360.api.approval.StandaloneSchoolApprovalChain.Kind.RECORDS,role);
            approvalId=UUID.randomUUID();
            Instant now=Instant.now();
            approvalRequests.saveAndFlush(ApprovalRequest.builder().id(new ApprovalRequestId(tenantId,approvalId)).institutionId(institutionId)
                    .processCode("RESULT_WITHDRAW_STANDALONE").subjectType("RESULT_WITHDRAWAL_REQUEST").subjectId(requestId)
                    .requestedByUserId(actor.userAccountId()).requesterActiveRole(role).status("PENDING").currentStepNo((short)1)
                    .createdAt(now).createdBy(actor.userAccountId()).updatedAt(now).updatedBy(actor.userAccountId()).rowVersion(1).build());
            if(ladder!=null) collegeApprovals.insertSteps(tenantId,approvalId,ladder,actor.userAccountId(),
                    java.time.OffsetDateTime.ofInstant(now,java.time.ZoneOffset.UTC));
            else approvalSteps.save(ApprovalStep.builder().id(new ApprovalStepId(tenantId,UUID.randomUUID()))
                    .approvalRequestId(approvalId).stepNo((short)1).approverRoleCode("PRINCIPAL_COLLEGE").decision("PENDING")
                    .createdAt(now).createdBy(actor.userAccountId()).updatedAt(now).updatedBy(actor.userAccountId()).rowVersion(1).build());
        }
        jdbc.update("""
                INSERT INTO app.result_withdrawal_request
                (tenant_id,result_withdrawal_request_id,institution_id,result_publication_id,requested_by_user_id,
                 requested_active_role,reason,requires_approval,approval_request_id,status,created_by,updated_by)
                VALUES (?,?,?,?,?,?,?,?,?, 'REQUESTED',?,?)
                """,tenantId,requestId,institutionId,publicationId,actor.userAccountId(),role,reason.trim(),
                requiresApproval,approvalId,actor.userAccountId(),actor.userAccountId());
        if(!requiresApproval) executeWithdrawal(tenantId,requestId,actor.userAccountId());
        return jdbc.queryForMap("SELECT result_withdrawal_request_id,status,requires_approval,approval_request_id,reason FROM app.result_withdrawal_request WHERE tenant_id=? AND result_withdrawal_request_id=?",tenantId,requestId);
    }

    @Transactional
    public Map<String,Object> republish(UUID tenantId,TenantPrincipal actor,UUID publicationId) {
        Map<String,Object> old=publication(tenantId,publicationId);
        UUID institutionId=(UUID)old.get("institution_id");
        authorize(tenantId,actor,"RESULT_PUBLISH",institutionId);
        if(!"WITHDRAWN".equals(old.get("status"))) throw new BusinessRuleViolationException("RESULT_REPUBLISH_REQUIRES_WITHDRAWAL","Withdraw the published result before publishing it again.");
        String role=TenantContext.currentActiveRoleCode();
        if(role==null||role.isBlank()) throw new BusinessRuleViolationException("ACTIVE_ROLE_REQUIRED","Select your active publishing role.");
        String basis=publisherBasis(role,publisher(tenantId,institutionId));
        requireExamsHeld(tenantId,(UUID)old.get("exam_cycle_id"),(UUID)old.get("section_id"));
        UUID newId=UUID.randomUUID();
        try {
            jdbc.update("""
                    INSERT INTO app.result_publication
                    (tenant_id,result_publication_id,institution_id,exam_id,exam_cycle_id,section_id,published_by_user_id,
                     published_active_role,publisher_basis,status,created_by,updated_by)
                    VALUES (?,?,?,?,?,?,?,?,?, 'PUBLISHED',?,?)
                    """,tenantId,newId,institutionId,old.get("exam_id"),old.get("exam_cycle_id"),old.get("section_id"),
                    actor.userAccountId(),role,basis,actor.userAccountId(),actor.userAccountId());
        } catch(DataAccessException ex) {
            throw publishGateMessage(ex);
        }
        return publication(tenantId,newId);
    }

    @Override public boolean supports(ApprovalRequest request) {
        return request!=null && "RESULT_WITHDRAWAL_REQUEST".equalsIgnoreCase(request.getSubjectType());
    }

    @Override @Transactional public void apply(UUID tenantId,ApprovalRequest request,boolean approved,UUID actorUserId) {
        if(!supports(request)) return;
        if(approved) executeWithdrawal(tenantId,request.getSubjectId(),actorUserId);
        else jdbc.update("UPDATE app.result_withdrawal_request SET status='REJECTED',updated_by=? WHERE tenant_id=? AND result_withdrawal_request_id=? AND status='REQUESTED'",actorUserId,tenantId,request.getSubjectId());
    }

    private void executeWithdrawal(UUID tenantId,UUID requestId,UUID actor) {
        Map<String,Object> request=jdbc.queryForMap("SELECT result_publication_id FROM app.result_withdrawal_request WHERE tenant_id=? AND result_withdrawal_request_id=? AND status='REQUESTED'",tenantId,requestId);
        int withdrawn=jdbc.update("""
                UPDATE app.result_publication SET status='WITHDRAWN',withdrawal_request_id=?,withdrawn_at=now(),updated_at=now(),updated_by=?,row_version=row_version+1
                 WHERE tenant_id=? AND result_publication_id=? AND status='PUBLISHED'
                """,requestId,actor,tenantId,request.get("result_publication_id"));
        if(withdrawn!=1) throw new BusinessRuleViolationException("RESULT_WITHDRAWAL_STALE","This result publication is no longer published. Refresh the results list before continuing.");
        jdbc.update("UPDATE app.result_withdrawal_request SET status='EXECUTED',executed_at=now(),updated_by=? WHERE tenant_id=? AND result_withdrawal_request_id=? AND status IN ('REQUESTED','APPROVED')",actor,tenantId,requestId);
    }

    private Map<String,Object> publication(UUID tenantId,UUID publicationId) {
        try{return jdbc.queryForMap("SELECT result_publication_id,institution_id,exam_id,exam_cycle_id,section_id,status,published_at,withdrawn_at FROM app.result_publication WHERE tenant_id=? AND result_publication_id=?",tenantId,publicationId);}
        catch(org.springframework.dao.EmptyResultDataAccessException ex){throw new ResourceNotFoundException("Result publication not found.");}
    }

    /** Who publishes and withdraws the results of an institution. Same rule as the database gate app.fn_publish_gate(). */
    private enum Publisher { SCHOOL, COLLEGE_ADMIN, CONTROLLER }

    /** NB-16: chosen per college (institution.result_publisher). With an external university it is always the College Admin. */
    private Publisher publisher(UUID tenantId,UUID institutionId) {
        Map<String,Object> row=jdbc.queryForMap("SELECT institution_type,result_publisher,external_university_mode FROM app.institution WHERE tenant_id=? AND institution_id=?",tenantId,institutionId);
        if(!"COLLEGE".equalsIgnoreCase(String.valueOf(row.get("institution_type")))) return Publisher.SCHOOL;
        boolean controller=com.edu360.api.institution.Institution.PUBLISHER_CONTROLLER.equals(row.get("result_publisher"))
                && !Boolean.TRUE.equals(row.get("external_university_mode"));
        return controller?Publisher.CONTROLLER:Publisher.COLLEGE_ADMIN;
    }

    private static String publisherBasis(String role,Publisher publisher) {
        switch(publisher) {
            case SCHOOL -> {
                if("SCHOOL_PRINCIPAL".equalsIgnoreCase(role)) return "SCHOOL_PRINCIPAL";
                if("SCHOOL_ADMIN".equalsIgnoreCase(role)) return "SCHOOL_ADMIN";
            }
            case COLLEGE_ADMIN -> { if("COLLEGE_ADMIN".equalsIgnoreCase(role)) return "COLLEGE_ADMIN"; }
            case CONTROLLER -> { if("CONTROLLER_OF_EXAMINATIONS".equalsIgnoreCase(role)) return "CONTROLLER"; }
        }
        throw new BusinessRuleViolationException("WRONG_PUBLISHER_FOR_MODE",switch(publisher) {
            case SCHOOL -> "Your role cannot publish these results. The School Principal or the School Admin publishes the results of this school.";
            case COLLEGE_ADMIN -> "Your role cannot publish these results. The College Admin publishes the results of this college.";
            case CONTROLLER -> "Your role cannot publish these results. The Controller of Examinations publishes the results of this college.";
        });
    }

    private BusinessRuleViolationException publishGateMessage(DataAccessException ex) {
        String message=ex.getMostSpecificCause()==null?ex.getMessage():ex.getMostSpecificCause().getMessage();
        if(message!=null&&message.contains("has no marks yet")) return new BusinessRuleViolationException("RESULT_NOT_APPROVED","Results are not ready to publish. Some students have no marks yet for a paper in this exam.");
        if(message!=null&&message.contains("RESULT_NOT_APPROVED")) return new BusinessRuleViolationException("RESULT_NOT_APPROVED","Results are not ready to publish. Complete the required marks approval steps first.");
        if(message!=null&&message.contains("WRONG_PUBLISHER_FOR_MODE")) return new BusinessRuleViolationException("WRONG_PUBLISHER_FOR_MODE","Your role is not authorized to publish results for this institution.");
        return new BusinessRuleViolationException("RESULT_PUBLISH_BLOCKED","The result publish gate did not pass. Check marks approval and publisher authority, then contact the examination office.");
    }

    private void authorizeAny(UUID tenantId,TenantPrincipal actor,UUID institutionId,String... actions) {
        RbacPrincipal principal=new RbacPrincipal(tenantId,actor.userAccountId());
        RbacScope scope=permissions.targetScope(principal,institutionId,null);
        for(String action:actions) if(permissions.can(principal,action,scope,RbacTarget.NONE).allowed()) return;
        throw new com.edu360.api.exception.UnauthorizedException("You do not have permission to view result publications for this institution.");
    }

    private void authorize(UUID tenantId,TenantPrincipal actor,String action,UUID institutionId) {
        // NB-14: a tenant-wide role (Controller of Examinations) is checked at the tenant, others at the institution.
        RbacPrincipal principal=new RbacPrincipal(tenantId,actor.userAccountId());
        permissions.authorize(principal,action,permissions.targetScope(principal,institutionId,null),RbacTarget.NONE);
    }
}
