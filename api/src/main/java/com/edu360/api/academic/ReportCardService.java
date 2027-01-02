package com.edu360.api.academic;

import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.exception.BusinessRuleViolationException;
import com.edu360.api.exception.ResourceNotFoundException;
import com.edu360.api.rbac.PermissionEvaluatorService;
import com.edu360.api.rbac.RbacPrincipal;
import com.edu360.api.rbac.RbacScope;
import com.edu360.api.rbac.RbacTarget;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ReportCardService {
    private final JdbcTemplate jdbc;
    private final PermissionEvaluatorService permissions;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.edu360.api.student.TeacherSectionAccess teacherAccess;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.edu360.api.audit.AuditLogService auditLogService;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private org.springframework.transaction.PlatformTransactionManager transactionManager;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.edu360.api.guardian.GuardianChildReadGuard guardianGuard;

    public ReportCardService(JdbcTemplate jdbc, PermissionEvaluatorService permissions) {
        this.jdbc = jdbc;
        this.permissions = permissions;
    }

    /** Report cards of one institution, newest session first, so staff pick one instead of typing a reference. */
    @Transactional(readOnly = true)
    public List<Map<String, Object>> list(UUID tenantId, TenantPrincipal actor, UUID institutionId) {
        permissions.authorize(new RbacPrincipal(tenantId, actor.userAccountId()), "RESULT_VIEW",
                RbacScope.institution(institutionId), RbacTarget.NONE);
        StringBuilder where = new StringBuilder();
        java.util.ArrayList<Object> args = new java.util.ArrayList<>();
        args.add(tenantId);
        args.add(institutionId);
        if (teacherAccess != null && teacherAccess.isRestricted()) {
            Set<UUID> sections = teacherAccess.listableSections(tenantId, actor.userAccountId());
            if (sections.isEmpty()) return List.of();
            where.append(" AND EXISTS (SELECT 1 FROM app.student_enrollment e WHERE e.tenant_id=rc.tenant_id"
                    + " AND e.student_profile_id=rc.student_profile_id AND e.academic_session_id=rc.academic_session_id"
                    + " AND e.section_id = ANY (?))");
            args.add(sections.toArray(new UUID[0]));
        }
        return jdbc.queryForList("""
                SELECT rc.report_card_id, sp.full_name, sp.student_code, asess.session_label AS academic_session_label,
                       sm.label AS semester_label, rc.grade_letter, rc.status
                  FROM app.report_card rc
                  JOIN app.student_profile sp ON sp.tenant_id=rc.tenant_id AND sp.student_profile_id=rc.student_profile_id
                  JOIN app.academic_session asess ON asess.tenant_id=rc.tenant_id AND asess.academic_session_id=rc.academic_session_id
                  LEFT JOIN app.semester sm ON sm.tenant_id=rc.tenant_id AND sm.semester_id=rc.semester_id
                 WHERE rc.tenant_id=? AND rc.institution_id=?
                """ + where + " ORDER BY asess.session_label DESC, sp.full_name LIMIT 500", args.toArray());
    }

    @Transactional(readOnly = true)
    public Map<String, Object> get(UUID tenantId, TenantPrincipal actor, UUID reportCardId) {
        Map<String, Object> card = head(tenantId, reportCardId);
        RbacPrincipal principal = new RbacPrincipal(tenantId, actor.userAccountId());
        RbacScope scope = RbacScope.institution((UUID) card.get("institution_id"));
        if (!permissions.can(principal, "RESULT_VIEW", scope, RbacTarget.NONE).allowed()) {
            if (!permissions.can(principal, "RESULT_VIEW_OWN", scope, RbacTarget.NONE).allowed()) {
                permissions.authorize(principal, "RESULT_VIEW", scope, RbacTarget.NONE);
            }
            // RESULT_VIEW_OWN only: the card must be the caller's own or a linked child's, and published.
            UUID studentId = (UUID) card.get("student_profile_id");
            if (!"PUBLISHED".equals(card.get("status")) || !isOwnOrLinkedChild(tenantId, actor, studentId)) {
                throw new ResourceNotFoundException("Report card not found.");
            }
        }
        return withMarks(tenantId, card);
    }

    /**
     * EX-27: one student's own PUBLISHED card, for the student portal download. The caller has already proven the
     * student is the signed-in person and authorized RESULT_VIEW_OWN.
     */
    @Transactional(readOnly = true)
    public Map<String, Object> publishedCardOf(UUID tenantId, UUID studentProfileId, UUID reportCardId) {
        Map<String, Object> card = head(tenantId, reportCardId);
        if (!"PUBLISHED".equals(card.get("status")) || !studentProfileId.equals(card.get("student_profile_id"))) {
            throw new ResourceNotFoundException("Report card not found.");
        }
        return withMarks(tenantId, card);
    }

    private Map<String, Object> head(UUID tenantId, UUID reportCardId) {
        try {
            return jdbc.queryForMap("""
                    SELECT rc.report_card_id, rc.institution_id, rc.student_profile_id, sp.full_name,
                           sp.student_code, rc.academic_session_id, rc.semester_id, asess.session_label AS academic_session_label,
                           sm.label AS semester_label, rc.sgpa, rc.cgpa,
                           rc.total_credits, rc.grade_letter, rc.verification_hash, rc.status, rc.published_at,
                           sp.admission_id, i.institution_name, i.institution_type,
                           (SELECT CONCAT_WS('-', COALESCE(sc.class_name, csm.label), s.section_name)
                              FROM app.student_enrollment e
                              JOIN app.section s ON s.tenant_id=e.tenant_id AND s.institution_id=e.institution_id AND s.section_id=e.section_id
                              LEFT JOIN app.school_class sc ON sc.tenant_id=s.tenant_id AND sc.class_id=s.class_id
                              LEFT JOIN app.semester csm ON csm.tenant_id=s.tenant_id AND csm.semester_id=s.semester_id
                             WHERE e.tenant_id=rc.tenant_id AND e.institution_id=rc.institution_id
                               AND e.student_profile_id=rc.student_profile_id AND e.academic_session_id=rc.academic_session_id
                               AND (rc.semester_id IS NULL OR s.semester_id=rc.semester_id)
                             ORDER BY (e.ended_on IS NULL) DESC, e.created_at DESC LIMIT 1) AS class_section
                      FROM app.report_card rc JOIN app.student_profile sp
                        ON sp.tenant_id = rc.tenant_id AND sp.student_profile_id = rc.student_profile_id
                      JOIN app.academic_session asess
                        ON asess.tenant_id=rc.tenant_id AND asess.academic_session_id=rc.academic_session_id
                      JOIN app.institution i ON i.tenant_id=rc.tenant_id AND i.institution_id=rc.institution_id
                      LEFT JOIN app.semester sm
                        ON sm.tenant_id=rc.tenant_id AND sm.semester_id=rc.semester_id
                     WHERE rc.tenant_id = ? AND rc.report_card_id = ?
                    """, tenantId, reportCardId);
        } catch (org.springframework.dao.EmptyResultDataAccessException ex) {
            throw new ResourceNotFoundException("Report card not found.");
        }
    }

    private Map<String, Object> withMarks(UUID tenantId, Map<String, Object> card) {
        java.util.Map<String, Object> withLines = new java.util.LinkedHashMap<>(card);
        java.util.Map<String, Object> summary = PublishedResultsReader.summarise(Map.of(), "REPORT_CARD",
                new PublishedResultsReader(jdbc).termLines(tenantId, (UUID) card.get("institution_id"),
                        (UUID) card.get("student_profile_id"), (UUID) card.get("academic_session_id"), (UUID) card.get("semester_id")));
        for (String key : List.of("total_marks", "max_total_marks", "percentage", "overall_outcome", "lines")) {
            withLines.put(key, summary.get(key));
        }
        if (!"PUBLISHED".equals(card.get("status"))) {
            withLines.put("grade_letter", gradeFor(tenantId, (UUID) card.get("institution_id"),
                    (java.math.BigDecimal) summary.get("percentage")));
        }
        return new PublishedResultsReader(jdbc).withLineGrades(withLines, tenantId, (UUID) card.get("institution_id"));
    }

    private boolean isOwnOrLinkedChild(UUID tenantId, TenantPrincipal actor, UUID studentProfileId) {
        Integer own = jdbc.queryForObject("""
                SELECT count(*) FROM app.student_profile
                 WHERE tenant_id=? AND student_profile_id=? AND user_account_id=?
                """, Integer.class, tenantId, studentProfileId, actor.userAccountId());
        if (own != null && own > 0) return true;
        if (guardianGuard == null) return false;
        try {
            guardianGuard.requireActiveGuardianChild(tenantId, actor, studentProfileId);
            return true;
        } catch (RuntimeException notLinked) {
            return false;
        }
    }

    /**
     * FN-10 (decision 23 Dec): the School Principal withdraws a PUBLISHED card back to DRAFT with a reason,
     * so it can be remade (for example with the grade from a scheme added later) and published again.
     * Same rule as withdrawing an exam result (RESULT_WITHDRAW, School Principal). Migration 160 refuses an
     * unpublish without this withdrawal record. Colleges are not covered yet: their result withdrawal goes
     * through the examination office and an approval, which report cards do not have.
     */
    @Transactional
    public Map<String, Object> withdraw(UUID tenantId, TenantPrincipal actor, UUID reportCardId, String reason) {
        if (reason == null || reason.isBlank()) {
            throw new BusinessRuleViolationException("RESULT_WITHDRAW_REASON_REQUIRED", "Enter a reason before withdrawing the report card.");
        }
        if (reason.length() > 1000) {
            throw new BusinessRuleViolationException("RESULT_WITHDRAW_REASON_TOO_LONG", "Keep the withdrawal reason within 1,000 characters.");
        }
        Map<String, Object> card;
        try {
            card = jdbc.queryForMap("""
                    SELECT rc.institution_id, rc.status, rc.student_profile_id, i.institution_type
                      FROM app.report_card rc
                      JOIN app.institution i ON i.tenant_id=rc.tenant_id AND i.institution_id=rc.institution_id
                     WHERE rc.tenant_id=? AND rc.report_card_id=? FOR UPDATE OF rc
                    """, tenantId, reportCardId);
        } catch (org.springframework.dao.EmptyResultDataAccessException ex) {
            throw new ResourceNotFoundException("Report card not found.");
        }
        UUID institutionId = (UUID) card.get("institution_id");
        permissions.authorize(new RbacPrincipal(tenantId, actor.userAccountId()), "RESULT_WITHDRAW",
                RbacScope.institution(institutionId), RbacTarget.NONE);
        if (!"SCHOOL".equalsIgnoreCase(String.valueOf(card.get("institution_type")))) {
            throw new BusinessRuleViolationException("REPORT_CARD_WITHDRAW_SCHOOL_ONLY",
                    "Withdrawing a published report card is available for schools only at the moment.");
        }
        String role = com.edu360.api.tenant.TenantContext.currentActiveRoleCode();
        if (!"SCHOOL_PRINCIPAL".equalsIgnoreCase(role)) {
            throw new BusinessRuleViolationException("WRONG_WITHDRAWER_FOR_MODE", "Only the School Principal can withdraw a published report card.");
        }
        if (!"PUBLISHED".equals(card.get("status"))) {
            throw new BusinessRuleViolationException("REPORT_CARD_NOT_PUBLISHED", "Only a published report card can be withdrawn.");
        }
        jdbc.update("""
                UPDATE app.report_card SET status='DRAFT', withdrawn_at=now(), withdrawn_by_user_id=?, withdrawn_reason=?,
                       updated_at=now(), updated_by=?, row_version=row_version+1
                 WHERE tenant_id=? AND report_card_id=? AND status='PUBLISHED'
                """, actor.userAccountId(), reason.trim(), actor.userAccountId(), tenantId, reportCardId);
        if (auditLogService != null) {
            auditLogService.record(new com.edu360.api.audit.AuditEntry(com.edu360.api.audit.AuditEventType.REPORT_CARD_WITHDRAWN,
                    "RESULT_WITHDRAW", "REPORT_CARD", reportCardId, institutionId,
                    Map.of("status", "PUBLISHED"), Map.of("status", "DRAFT", "reason", reason.trim()), 1, "P", "SUCCESS"));
        }
        Map<String, Object> result = new java.util.LinkedHashMap<>();
        result.put("report_card_id", reportCardId);
        result.put("status", "DRAFT");
        return result;
    }

    private com.edu360.api.time.TenantClock tenantClock;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setTenantClock(com.edu360.api.time.TenantClock clock) { this.tenantClock = clock; }

    /**
     * EX-14 (decided 25 Dec 2026): a report card covers every exam of the year (or semester), so it cannot be
     * published before the day of the last paper of the student's class.
     */
    private void requireExamsHeld(UUID tenantId, UUID institutionId, UUID studentProfileId, UUID sectionId,
            UUID sessionId, UUID semesterId) {
        java.time.LocalDate last = jdbc.queryForObject("""
                SELECT max(es.exam_date) FROM app.exam_schedule es
                  JOIN app.exam_cycle ec ON ec.tenant_id=es.tenant_id AND ec.exam_cycle_id=es.exam_cycle_id
                  JOIN app.course_offering co ON co.tenant_id=es.tenant_id AND co.course_offering_id=es.course_offering_id
                 WHERE ec.tenant_id=? AND ec.institution_id=? AND ec.academic_session_id=?
                   AND ec.semester_id IS NOT DISTINCT FROM ? AND ec.status<>'CANCELLED'
                   AND EXISTS (SELECT 1 FROM app.section s
                                WHERE s.tenant_id=es.tenant_id AND (s.class_id=co.class_id OR s.semester_id=co.semester_id)
                                  AND (s.section_id=?::uuid OR s.section_id IN (
                                       SELECT e.section_id FROM app.student_enrollment e
                                        WHERE e.tenant_id=es.tenant_id AND e.student_profile_id=?::uuid
                                          AND e.academic_session_id=ec.academic_session_id)))
                """, java.time.LocalDate.class, tenantId, institutionId, sessionId, semesterId, sectionId, studentProfileId);
        java.time.LocalDate today = tenantClock != null ? tenantClock.today(tenantId)
                : java.time.LocalDate.now(com.edu360.api.time.TenantClock.DEFAULT_ZONE);
        if (last != null && last.isAfter(today)) {
            throw new BusinessRuleViolationException("RESULT_BEFORE_EXAM_DATE",
                    "The last exam for this class is on " + ExaminationService.words(last)
                            + ". Report cards can be published from that day.");
        }
    }

    @Transactional
    public Map<String, Object> publish(UUID tenantId, TenantPrincipal actor, UUID reportCardId) {
        Map<String, Object> card;
        try {
            card = jdbc.queryForMap("""
                    SELECT institution_id, status, student_profile_id, academic_session_id, semester_id
                      FROM app.report_card WHERE tenant_id = ? AND report_card_id = ?
                    """, tenantId, reportCardId);
        } catch (org.springframework.dao.EmptyResultDataAccessException ex) {
            throw new ResourceNotFoundException("Report card not found.");
        }
        permissions.authorize(new RbacPrincipal(tenantId, actor.userAccountId()), "RESULT_PUBLISH",
                RbacScope.institution((UUID) card.get("institution_id")), RbacTarget.NONE);
        if ("PUBLISHED".equals(card.get("status"))) return get(tenantId, actor, reportCardId);
        requireExamsHeld(tenantId, (UUID) card.get("institution_id"), (UUID) card.get("student_profile_id"), null,
                (UUID) card.get("academic_session_id"), (UUID) card.get("semester_id"));
        // FN-10 (Round 4): the grade is fixed when the card is published, from the scheme active at that moment.
        UUID cardInstitution = (UUID) card.get("institution_id");
        String gradeAtPublish = gradeFor(tenantId, cardInstitution, (java.math.BigDecimal) PublishedResultsReader.summarise(
                Map.of(), "REPORT_CARD", new PublishedResultsReader(jdbc).termLines(tenantId, cardInstitution,
                        (UUID) card.get("student_profile_id"), (UUID) card.get("academic_session_id"),
                        (UUID) card.get("semester_id"))).get("percentage"));
        try {
            jdbc.update("""
                    UPDATE app.report_card SET status = 'PUBLISHED', grade_letter = COALESCE(?, grade_letter),
                           updated_at = now(), updated_by = ?, row_version = row_version + 1
                     WHERE tenant_id = ? AND report_card_id = ?
                    """, gradeAtPublish, actor.userAccountId(), tenantId, reportCardId);
        } catch (DataAccessException ex) {
            String message = ex.getMostSpecificCause() == null ? ex.getMessage() : ex.getMostSpecificCause().getMessage();
            if (message != null && message.contains("PUBLISH_GATE_BLOCKED_FEE_BALANCE_UNAVAILABLE")) {
                throw new BusinessRuleViolationException("PUBLISH_GATE_BLOCKED_FEE_BALANCE_UNAVAILABLE",
                        "We could not confirm the student's fee balance, so the result was not published. Try again when fee records are available, or contact the finance office.");
            }
            if (message != null && message.contains("PUBLISH_GATE_BLOCKED_FEE_DUES")) {
                throw new BusinessRuleViolationException("PUBLISH_GATE_BLOCKED_FEE_DUES",
                        "The result was not published because fees are still due. Contact the finance office to confirm payment.");
            }
            if (message != null && message.contains("PUBLISH_GATE_BLOCKED_MODERATION")) {
                throw new BusinessRuleViolationException("PUBLISH_GATE_BLOCKED_MODERATION",
                        "The result was not published because some marks still need approval. Ask the examination office to complete moderation.");
            }
            if (message != null && message.contains("TERM_LOCKED")) {
                throw new BusinessRuleViolationException("TERM_LOCKED", "The academic term is locked. Ask the Registrar or academic administrator to review the lock.");
            }
            throw ex;
        }
        return get(tenantId, actor, reportCardId);
    }

    // ------------------------------------------------------------- BLK-09: generate + publish a class

    /** The class section's term: school = academic session (no semester), college = the section's semester. */
    private Map<String, Object> sectionTerm(UUID tenantId, UUID institutionId, UUID sectionId) {
        try {
            return jdbc.queryForMap("""
                    SELECT s.section_id, s.academic_session_id, s.semester_id, s.class_id, i.institution_type
                      FROM app.section s
                      JOIN app.institution i ON i.tenant_id=s.tenant_id AND i.institution_id=s.institution_id
                     WHERE s.tenant_id=? AND s.institution_id=? AND s.section_id=?
                    """, tenantId, institutionId, sectionId);
        } catch (org.springframework.dao.EmptyResultDataAccessException ex) {
            throw new ResourceNotFoundException("Class section not found in this institution.");
        }
    }

    /**
     * Report-card view of one class section: each active student with their card (if any), totals
     * from APPROVED marks, how many of the term's papers are still waiting or missing, and the fee
     * balance the publish gate will check.
     */
    @Transactional(readOnly = true)
    public List<Map<String, Object>> classReport(UUID tenantId, TenantPrincipal actor, UUID institutionId, UUID sectionId) {
        RbacPrincipal principal = new RbacPrincipal(tenantId, actor.userAccountId());
        RbacScope scope = RbacScope.institution(institutionId);
        if (!permissions.can(principal, "RESULT_PUBLISH", scope, RbacTarget.NONE).allowed()) {
            permissions.authorize(principal, "RESULT_VIEW", scope, RbacTarget.NONE);
        }
        Map<String, Object> term = sectionTerm(tenantId, institutionId, sectionId);
        UUID sessionId = (UUID) term.get("academic_session_id");
        UUID semesterId = "SCHOOL".equals(term.get("institution_type")) ? null : (UUID) term.get("semester_id");
        List<Map<String, Object>> students = jdbc.queryForList("""
                SELECT sp.student_profile_id, sp.full_name AS student_name, sp.student_code,
                       rc.report_card_id, rc.status, rc.grade_letter, rc.published_at,
                       (SELECT count(*) FROM app.exam_schedule es
                          JOIN app.exam_cycle ec ON ec.tenant_id=es.tenant_id AND ec.exam_cycle_id=es.exam_cycle_id
                          JOIN app.course_offering co ON co.tenant_id=es.tenant_id AND co.course_offering_id=es.course_offering_id
                         WHERE ec.tenant_id=e.tenant_id AND ec.institution_id=e.institution_id
                           AND ec.academic_session_id=e.academic_session_id AND ec.semester_id IS NOT DISTINCT FROM ?
                           AND (co.class_id=s.class_id OR co.semester_id=s.semester_id)) AS papers,
                       (SELECT count(*) FROM app.exam_schedule es
                          JOIN app.exam_cycle ec ON ec.tenant_id=es.tenant_id AND ec.exam_cycle_id=es.exam_cycle_id
                          JOIN app.course_offering co ON co.tenant_id=es.tenant_id AND co.course_offering_id=es.course_offering_id
                          JOIN app.exam_mark em ON em.tenant_id=es.tenant_id AND em.exam_schedule_id=es.exam_schedule_id
                               AND em.student_profile_id=sp.student_profile_id AND em.status='APPROVED'
                         WHERE ec.tenant_id=e.tenant_id AND ec.institution_id=e.institution_id
                           AND ec.academic_session_id=e.academic_session_id AND ec.semester_id IS NOT DISTINCT FROM ?
                           AND (co.class_id=s.class_id OR co.semester_id=s.semester_id)) AS approved_papers
                  FROM app.student_enrollment e
                  JOIN app.section s ON s.tenant_id=e.tenant_id AND s.institution_id=e.institution_id AND s.section_id=e.section_id
                  JOIN app.student_profile sp ON sp.tenant_id=e.tenant_id AND sp.institution_id=e.institution_id
                       AND sp.student_profile_id=e.student_profile_id AND sp.status='ACTIVE'
                  LEFT JOIN app.report_card rc ON rc.tenant_id=e.tenant_id AND rc.institution_id=e.institution_id
                       AND rc.student_profile_id=sp.student_profile_id AND rc.academic_session_id=e.academic_session_id
                       AND rc.semester_id IS NOT DISTINCT FROM ?
                 WHERE e.tenant_id=? AND e.institution_id=? AND e.section_id=? AND e.academic_session_id=?
                   AND e.outcome='IN_PROGRESS' AND e.ended_on IS NULL
                 ORDER BY sp.full_name
                """, semesterId, semesterId, semesterId, tenantId, institutionId, sectionId, sessionId);
        PublishedResultsReader reader = new PublishedResultsReader(jdbc);
        List<Map<String, Object>> rows = new java.util.ArrayList<>();
        for (Map<String, Object> student : students) {
            UUID studentId = (UUID) student.get("student_profile_id");
            Map<String, Object> summary = PublishedResultsReader.summarise(Map.of(), "REPORT_CARD",
                    reader.termLines(tenantId, institutionId, studentId, sessionId, semesterId));
            Map<String, Object> row = new java.util.LinkedHashMap<>(student);
            row.put("total_marks", summary.get("total_marks"));
            row.put("max_total_marks", summary.get("max_total_marks"));
            row.put("percentage", summary.get("percentage"));
            // A published card keeps the grade it was published with; anything else shows the grade it would get now.
            if (!"PUBLISHED".equals(student.get("status"))) {
                row.put("grade_letter", gradeFor(tenantId, institutionId, (java.math.BigDecimal) summary.get("percentage")));
            }
            long papers = ((Number) student.get("papers")).longValue();
            long approved = ((Number) student.get("approved_papers")).longValue();
            row.put("waiting_papers", Math.max(0, papers - approved));
            row.put("fee_due", feeBalance(tenantId, studentId));
            rows.add(row);
        }
        return rows;
    }

    /**
     * Creates or refreshes the DRAFT report card of every active student in the section from their
     * APPROVED marks for the term. A PUBLISHED card is never changed.
     */
    @Transactional
    public List<Map<String, Object>> generate(UUID tenantId, TenantPrincipal actor, UUID institutionId, UUID sectionId) {
        permissions.authorize(new RbacPrincipal(tenantId, actor.userAccountId()), "RESULT_PUBLISH",
                RbacScope.institution(institutionId), RbacTarget.NONE);
        Map<String, Object> term = sectionTerm(tenantId, institutionId, sectionId);
        UUID sessionId = (UUID) term.get("academic_session_id");
        UUID semesterId = "SCHOOL".equals(term.get("institution_type")) ? null : (UUID) term.get("semester_id");
        if (!"SCHOOL".equals(term.get("institution_type")) && semesterId == null) {
            throw new BusinessRuleViolationException("EXAM_SEMESTER_REQUIRED", "This college section has no semester, so its report cards cannot be made.");
        }
        List<Map<String, Object>> report = classReport(tenantId, actor, institutionId, sectionId);
        PublishedResultsReader reader = new PublishedResultsReader(jdbc);
        int written = 0;
        for (Map<String, Object> row : report) {
            if ("PUBLISHED".equals(row.get("status"))) continue;
            UUID studentId = (UUID) row.get("student_profile_id");
            Map<String, Object> summary = PublishedResultsReader.summarise(Map.of(), "REPORT_CARD",
                    reader.termLines(tenantId, institutionId, studentId, sessionId, semesterId));
            String grade = gradeFor(tenantId, institutionId, (java.math.BigDecimal) summary.get("percentage"));
            String hash = sha256(tenantId + "|" + studentId + "|" + sessionId + "|" + semesterId + "|"
                    + summary.get("total_marks") + "/" + summary.get("max_total_marks") + "|" + summary.get("lines"));
            if (row.get("report_card_id") == null) {
                jdbc.update("""
                        INSERT INTO app.report_card (tenant_id, report_card_id, institution_id, student_profile_id,
                               academic_session_id, semester_id, grade_letter, verification_hash, status, created_by, updated_by)
                        VALUES (?,?,?,?,?,?,?,?, 'DRAFT', ?, ?)
                        """, tenantId, UUID.randomUUID(), institutionId, studentId, sessionId, semesterId, grade, hash,
                        actor.userAccountId(), actor.userAccountId());
            } else {
                jdbc.update("""
                        UPDATE app.report_card SET grade_letter=?, verification_hash=?, updated_at=now(), updated_by=?,
                               row_version=row_version+1
                         WHERE tenant_id=? AND report_card_id=? AND status<>'PUBLISHED'
                        """, grade, hash, actor.userAccountId(), tenantId, row.get("report_card_id"));
            }
            written++;
        }
        if (auditLogService != null) {
            auditLogService.record(new com.edu360.api.audit.AuditEntry(com.edu360.api.audit.AuditEventType.REPORT_CARDS_GENERATED,
                    "RESULT_PUBLISH", "SECTION", sectionId, institutionId, null,
                    Map.of("draft_cards", written, "status", "DRAFT"), written, "P", "SUCCESS"));
        }
        return classReport(tenantId, actor, institutionId, sectionId);
    }

    /**
     * Publishes every DRAFT card of the section, one at a time, each in its own transaction so one
     * refused card (fees due, marks waiting) never stops the others. Returns each student's outcome:
     * PUBLISHED, HELD_FEES_DUE (with fee_due), WAITING_FOR_MARKS, or BLOCKED (with a message).
     */
    public Map<String, Object> publishClass(UUID tenantId, TenantPrincipal actor, UUID institutionId, UUID sectionId) {
        permissions.authorize(new RbacPrincipal(tenantId, actor.userAccountId()), "RESULT_PUBLISH",
                RbacScope.institution(institutionId), RbacTarget.NONE);
        Map<String, Object> term = sectionTerm(tenantId, institutionId, sectionId);
        requireExamsHeld(tenantId, institutionId, null, sectionId, (UUID) term.get("academic_session_id"),
                "SCHOOL".equals(term.get("institution_type")) ? null : (UUID) term.get("semester_id"));
        org.springframework.transaction.support.TransactionTemplate tx = transactionManager == null ? null
                : new org.springframework.transaction.support.TransactionTemplate(transactionManager);
        if (tx != null) tx.setPropagationBehavior(org.springframework.transaction.TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        List<Map<String, Object>> outcomes = new java.util.ArrayList<>();
        int published = 0, held = 0, waiting = 0, blocked = 0;
        for (Map<String, Object> row : classReport(tenantId, actor, institutionId, sectionId)) {
            Object cardId = row.get("report_card_id");
            if (cardId == null || "PUBLISHED".equals(row.get("status"))) continue;
            Map<String, Object> outcome = new java.util.LinkedHashMap<>();
            outcome.put("student_profile_id", row.get("student_profile_id"));
            outcome.put("student_name", row.get("student_name"));
            outcome.put("report_card_id", cardId);
            final String gradeAtPublish = (String) row.get("grade_letter");
            try {
                Runnable publishOne = () -> {
                    // FN-10 (Round 4): store the grade shown in the class table (worked out now) on the published card.
                    jdbc.update("""
                            UPDATE app.report_card SET status='PUBLISHED', grade_letter=COALESCE(?, grade_letter),
                                   updated_at=now(), updated_by=?, row_version=row_version+1
                             WHERE tenant_id=? AND report_card_id=? AND status<>'PUBLISHED'
                            """, gradeAtPublish, actor.userAccountId(), tenantId, cardId);
                    if (auditLogService != null) {
                        auditLogService.record(new com.edu360.api.audit.AuditEntry(com.edu360.api.audit.AuditEventType.REPORT_CARD_PUBLISHED,
                                "RESULT_PUBLISH", "REPORT_CARD", (UUID) cardId, institutionId,
                                Map.of("status", "DRAFT"), Map.of("status", "PUBLISHED"), 1, "P", "SUCCESS"));
                    }
                };
                if (tx != null) tx.executeWithoutResult(status -> publishOne.run()); else publishOne.run();
                outcome.put("outcome", "PUBLISHED");
                published++;
            } catch (DataAccessException ex) {
                String message = ex.getMostSpecificCause() == null ? ex.getMessage() : ex.getMostSpecificCause().getMessage();
                if (message != null && message.contains("PUBLISH_GATE_BLOCKED_FEE_DUES")) {
                    outcome.put("outcome", "HELD_FEES_DUE");
                    outcome.put("fee_due", row.get("fee_due"));
                    held++;
                } else if (message != null && message.contains("PUBLISH_GATE_BLOCKED_MODERATION")) {
                    outcome.put("outcome", "WAITING_FOR_MARKS");
                    outcome.put("waiting_papers", row.get("waiting_papers"));
                    waiting++;
                } else {
                    outcome.put("outcome", "BLOCKED");
                    outcome.put("message", message != null && message.contains("TERM_LOCKED")
                            ? "The academic term is locked."
                            : "The publish check did not pass. Contact the examination office.");
                    blocked++;
                }
            }
            outcomes.add(outcome);
        }
        Map<String, Object> result = new java.util.LinkedHashMap<>();
        result.put("published", published);
        result.put("held_fees_due", held);
        result.put("waiting_for_marks", waiting);
        result.put("blocked", blocked);
        result.put("results", outcomes);
        result.put("students", classReport(tenantId, actor, institutionId, sectionId));
        return result;
    }

    private java.math.BigDecimal feeBalance(UUID tenantId, UUID studentProfileId) {
        try {
            return jdbc.queryForObject("SELECT app.fn_fee_balance(?, ?)", java.math.BigDecimal.class, tenantId, studentProfileId);
        } catch (DataAccessException ex) {
            return null;
        }
    }

    /** Grade label from the active grading scheme: the institution's own, else the tenant-wide one (FN-10). */
    private String gradeFor(UUID tenantId, UUID institutionId, java.math.BigDecimal percentage) {
        return new GradeLookup(jdbc).gradeFor(tenantId, institutionId, percentage);
    }

    private static String sha256(String value) {
        try {
            byte[] digest = java.security.MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            return java.util.HexFormat.of().formatHex(digest);
        } catch (java.security.NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 unavailable", ex);
        }
    }
}
