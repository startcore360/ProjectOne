package com.edu360.api.academic;

import com.edu360.api.identity.StudentEnrollment;
import com.edu360.api.identity.StudentEnrollmentId;
import com.edu360.api.identity.StudentEnrollmentRepository;
import com.edu360.api.identity.StudentProfile;
import com.edu360.api.identity.StudentProfileRepository;
import com.edu360.api.institution.AcademicSession;
import com.edu360.api.institution.AcademicSessionRepository;
import com.edu360.api.institution.Section;
import com.edu360.api.institution.SectionRepository;
import com.edu360.api.exception.BusinessRuleViolationException;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class PromotionStudentTransactionService {
    private final PromotionRunRepository runs;
    private final PromotionRunItemRepository items;
    private final StudentEnrollmentRepository enrollments;
    private final StudentProfileRepository students;
    private final AcademicSessionRepository sessions;
    private final SectionRepository sections;
    private final JdbcTemplate jdbc;

    public PromotionStudentTransactionService(PromotionRunRepository runs, PromotionRunItemRepository items,
            StudentEnrollmentRepository enrollments, StudentProfileRepository students,
            AcademicSessionRepository sessions, SectionRepository sections, JdbcTemplate jdbc) {
        this.runs=runs; this.items=items; this.enrollments=enrollments;
        this.students=students; this.sessions=sessions; this.sections=sections; this.jdbc=jdbc;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public String applyOne(UUID tenantId, UUID runId, UUID itemId, UUID actorId) {
        PromotionRun run=runs.findByIdTenantIdAndIdPromotionRunId(tenantId,runId)
                .orElseThrow(()->new BusinessRuleViolationException("PROMOTION_RUN_NOT_FOUND","Promotion run not found."));
        PromotionRunItem item=items.findForUpdate(tenantId,runId,itemId)
                .orElseThrow(()->new BusinessRuleViolationException("PROMOTION_ITEM_NOT_FOUND","Promotion student was not found."));
        if(!"APPROVED".equals(run.getStatus()) || run.getApprovedBy()==null || run.getApprovedBy().equals(run.getCreatedBy()))
            throw new BusinessRuleViolationException("PROMOTION_APPROVAL_INVALID","A different authorised approver must approve this run before it can be applied.");
        if(!run.getInstitutionId().equals(item.getInstitutionId()))
            throw new BusinessRuleViolationException("PROMOTION_ITEM_SCOPE_MISMATCH","The student decision does not belong to this institution.");
        if("SUCCEEDED".equals(item.getExecutionStatus())) return "This student's decision was already applied by another request.";
        if(!"PENDING".equals(item.getExecutionStatus())) throw new BusinessRuleViolationException("PROMOTION_ITEM_ALREADY_PROCESSED","This student's decision was already failed or reversed. Reconcile the run before retrying and contact the institution administrator.");
        if("LEFT_OUT".equals(item.getDecision())) {
            item.setExecutionStatus("SUCCEEDED");
            item.setExecutionMessage("The student was held back for review. No new-year placement was created; assign a target section or contact the institution administrator.");
            item.setExecutedAt(Instant.now());item.setUpdatedAt(Instant.now());item.setUpdatedBy(actorId);
            items.save(item);
            return item.getExecutionMessage();
        }
        StudentEnrollment old=enrollments.findById(new StudentEnrollmentId(tenantId,item.getEnrollmentId()))
                .orElseThrow(()->new BusinessRuleViolationException("ENROLLMENT_NOT_FOUND","The student's current enrollment could not be found."));
        if(!run.getInstitutionId().equals(old.getInstitutionId()) || !run.getFromSessionId().equals(old.getAcademicSessionId()))
            throw new BusinessRuleViolationException("ENROLLMENT_SCOPE_MISMATCH","The student's enrollment no longer belongs to this promotion run.");
        AcademicSession from=sessions.findByTenantIdAndAcademicSessionId(tenantId,run.getFromSessionId())
                .orElseThrow(()->new BusinessRuleViolationException("SOURCE_YEAR_NOT_FOUND","The previous academic year could not be found."));
        AcademicSession to=sessions.findByTenantIdAndAcademicSessionId(tenantId,run.getToSessionId())
                .orElseThrow(()->new BusinessRuleViolationException("TARGET_YEAR_NOT_FOUND","The next academic year could not be found."));
        if((from.getInstitutionId()!=null&&!run.getInstitutionId().equals(from.getInstitutionId()))
                ||(to.getInstitutionId()!=null&&!run.getInstitutionId().equals(to.getInstitutionId())))
            throw new BusinessRuleViolationException("SESSION_INSTITUTION_MISMATCH","The academic year belongs to another institution.");
        if(!"ACTIVE".equals(to.getStatus()))
            throw new BusinessRuleViolationException("TARGET_SESSION_NOT_ACTIVE","Open the next academic year before applying promotion. Contact the institution administrator if the year is already open.");
        StudentProfile student=students.findById(old.getStudentProfileId())
                .filter(s->tenantId.equals(s.getTenantId()) && run.getInstitutionId().equals(s.getInstitutionId()))
                .orElseThrow(()->new BusinessRuleViolationException("STUDENT_NOT_FOUND","The student record could not be found."));
        item.setPreviousStudentStatus(student.getStatus());
        item.setPreviousStudentStatusReason(student.getStatusReason());
        item.setPreviousSectionId(old.getSectionId());
        item.setPreviousOutcome(old.getOutcome());
        item.setPreviousEndedOn(old.getEndedOn());
        LocalDate endDate=from.getEndDate()==null?LocalDate.now():from.getEndDate();
        old.setEndedOn(endDate);
        old.setUpdatedBy(actorId);
        if("GRADUATE".equals(item.getDecision())) {
            old.setOutcome("GRADUATED");
            student.setStatus("ALUMNI");
            student.setStatusReason("Completed the final academic year.");
            student.setStatusChangedAt(Instant.now());
            student.setUpdatedBy(actorId);
            students.save(student);
            enrollments.save(old);
            item.setExecutionMessage("The student completed the final year and is now an alumnus.");
        } else {
            if(!"PROMOTE".equals(item.getDecision()) && !"DETAIN".equals(item.getDecision()))
                throw new BusinessRuleViolationException("PROMOTION_DECISION_NOT_APPLICABLE","This student is held back and has no eligible next-year placement.");
            UUID targetId=item.getTargetSectionId();
            Section target=sections.findByTenantIdAndSectionId(tenantId,targetId)
                    .filter(s->"ACTIVE".equals(s.getStatus()) && run.getInstitutionId().equals(s.getInstitutionId()) && run.getToSessionId().equals(s.getAcademicSessionId()))
                    .orElseThrow(()->new BusinessRuleViolationException("TARGET_SECTION_INVALID","The target section is no longer available in the next academic year."));
            if("DETAIN".equals(item.getDecision())) {
                if(!java.util.Objects.equals(target.getClassId(),sections.findByTenantIdAndSectionId(tenantId,old.getSectionId()).orElseThrow().getClassId())
                    || !java.util.Objects.equals(target.getSemesterId(),sections.findByTenantIdAndSectionId(tenantId,old.getSectionId()).orElseThrow().getSemesterId()))
                    throw new BusinessRuleViolationException("DETAIN_TARGET_MISMATCH","A detained student must remain in the same class or semester.");
                old.setOutcome("DETAINED");
            } else old.setOutcome("PROMOTED");
            enrollments.save(old);
            StudentEnrollment next=new StudentEnrollment();
            next.setId(new StudentEnrollmentId(tenantId,UUID.randomUUID()));
            next.setStudentProfileId(old.getStudentProfileId());
            next.setInstitutionId(run.getInstitutionId());
            next.setAcademicSessionId(run.getToSessionId());
            next.setSectionId(targetId);
            next.setRollNumber(old.getRollNumber());
            next.setOutcome("IN_PROGRESS");
            next.setPromotedFromEnrollmentId(old.getEnrollmentId());
            next.setStartedOn(to.getStartDate()==null?LocalDate.now():to.getStartDate());
            next.setCreatedBy(actorId); next.setUpdatedBy(actorId);
            StudentEnrollment saved=enrollments.save(next);
            item.setNewEnrollmentId(saved.getEnrollmentId());
            item.setExecutionMessage("The student was placed in the next academic year.");
        }
        item.setExecutionStatus("SUCCEEDED");
        item.setExecutedAt(Instant.now());
        item.setUpdatedAt(Instant.now());
        item.setUpdatedBy(actorId);
        items.save(item);
        return item.getExecutionMessage();
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public String undoOne(UUID tenantId, UUID runId, UUID itemId, UUID actorId) {
        PromotionRun run=runs.findByIdTenantIdAndIdPromotionRunId(tenantId,runId)
                .orElseThrow(()->new BusinessRuleViolationException("PROMOTION_RUN_NOT_FOUND","Promotion run not found."));
        PromotionRunItem item=items.findForUpdate(tenantId,runId,itemId)
                .orElseThrow(()->new BusinessRuleViolationException("PROMOTION_ITEM_NOT_FOUND","Promotion student was not found."));
        if(!run.getInstitutionId().equals(item.getInstitutionId()))
            throw new BusinessRuleViolationException("PROMOTION_ITEM_SCOPE_MISMATCH","The student decision does not belong to this institution.");
        if(item.getUndoneAt()!=null || !"SUCCEEDED".equals(item.getExecutionStatus()))
            throw new BusinessRuleViolationException("PROMOTION_ITEM_NOT_UNDOABLE","This student's placement was not successfully applied or has already been reversed.");
        if(run.getUndoUntil()==null || Instant.now().isAfter(run.getUndoUntil()))
            throw new BusinessRuleViolationException("PROMOTION_UNDO_EXPIRED","The seven-day undo period has ended. Contact the institution administrator for a supported correction.");
        if("LEFT_OUT".equals(item.getDecision())) {
            item.setExecutionStatus("UNDONE");item.setUndoneAt(Instant.now());item.setUpdatedAt(Instant.now());item.setUpdatedBy(actorId);items.save(item);
            return "The held-back decision was reversed. No enrollment had been changed.";
        }
        StudentEnrollment old=enrollments.findById(new StudentEnrollmentId(tenantId,item.getEnrollmentId()))
                .orElseThrow(()->new BusinessRuleViolationException("OLD_ENROLLMENT_NOT_FOUND","The previous enrollment is unavailable; contact the institution administrator."));
        StudentProfile student=students.findById(old.getStudentProfileId())
                .filter(s->tenantId.equals(s.getTenantId()) && run.getInstitutionId().equals(s.getInstitutionId()))
                .orElseThrow(()->new BusinessRuleViolationException("STUDENT_NOT_FOUND","The student record is unavailable; contact the institution administrator."));
        int attendance=jdbc.queryForObject("""
            SELECT count(*) FROM app.attendance_entry a
              JOIN app.student_enrollment e ON e.tenant_id=a.tenant_id AND e.enrollment_id=a.enrollment_id
             WHERE a.tenant_id=? AND e.student_profile_id=? AND e.academic_session_id=?
            """,Integer.class,tenantId,old.getStudentProfileId(),run.getToSessionId());
        int marks=jdbc.queryForObject("""
            SELECT count(*) FROM app.exam_mark em
              JOIN app.exam_schedule es ON es.tenant_id=em.tenant_id AND es.exam_schedule_id=em.exam_schedule_id
              JOIN app.exam_cycle ec ON ec.tenant_id=es.tenant_id AND ec.exam_cycle_id=es.exam_cycle_id
             WHERE em.tenant_id=? AND em.student_profile_id=? AND ec.academic_session_id=?
            """,Integer.class,tenantId,old.getStudentProfileId(),run.getToSessionId());
        int invoices=jdbc.queryForObject("""
            SELECT count(*) FROM app.student_installment si
              JOIN app.fee_assignment fa ON fa.tenant_id=si.tenant_id AND fa.fee_assignment_id=si.fee_assignment_id
              JOIN app.student_fee_account sfa ON sfa.tenant_id=fa.tenant_id AND sfa.student_fee_account_id=fa.student_fee_account_id
              JOIN app.fee_structure fs ON fs.tenant_id=fa.tenant_id AND fs.fee_structure_id=fa.fee_structure_id
             WHERE si.tenant_id=? AND sfa.student_profile_id=? AND fs.academic_session_id=?
            """,Integer.class,tenantId,old.getStudentProfileId(),run.getToSessionId());
        if(attendance>0 || marks>0 || invoices>0) {
            StringBuilder blocked=new StringBuilder("Undo refused because new-year records already exist: ");
            if(attendance>0) blocked.append(attendance).append(" attendance record(s); ");
            if(marks>0) blocked.append(marks).append(" mark record(s); ");
            if(invoices>0) blocked.append(invoices).append(" invoice installment(s); ");
            blocked.append("reverse or correct those records through their owning modules, then contact the institution administrator.");
            throw new BusinessRuleViolationException("PROMOTION_UNDO_BLOCKED",blocked.toString());
        }
        if(item.getNewEnrollmentId()!=null) {
            StudentEnrollment next=enrollments.findById(new StudentEnrollmentId(tenantId,item.getNewEnrollmentId()))
                    .orElseThrow(()->new BusinessRuleViolationException("NEW_ENROLLMENT_NOT_FOUND","The next-year enrollment is unavailable; contact the institution administrator."));
            next.setOutcome("DROPPED"); next.setEndedOn(next.getStartedOn()); next.setUpdatedBy(actorId); enrollments.save(next);
        }
        old.setOutcome(item.getPreviousOutcome()); old.setEndedOn(item.getPreviousEndedOn()); old.setUpdatedBy(actorId);
        enrollments.save(old);
        if("GRADUATE".equals(item.getDecision())) {
            student.setStatus(item.getPreviousStudentStatus()==null?"ACTIVE":item.getPreviousStudentStatus());
            student.setStatusReason(item.getPreviousStudentStatusReason());
            student.setStatusChangedAt(Instant.now()); student.setUpdatedBy(actorId); students.save(student);
        }
        item.setExecutionStatus("UNDONE"); item.setUndoneAt(Instant.now());
        item.setExecutionMessage("The student's previous academic-year placement was restored.");
        item.setUpdatedAt(Instant.now()); item.setUpdatedBy(actorId); items.save(item);
        return item.getExecutionMessage();
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void markFailed(UUID tenantId,UUID runId,UUID itemId,UUID actorId,String safeMessage) {
        items.findByIdTenantIdAndPromotionRunIdAndIdPromotionRunItemId(tenantId,runId,itemId).ifPresent(item->{
            item.setExecutionStatus("FAILED");
            item.setExecutionMessage(safeMessage==null?"The student's placement could not be completed.":safeMessage.substring(0,Math.min(500,safeMessage.length())));
            item.setExecutedAt(Instant.now()); item.setUpdatedAt(Instant.now()); item.setUpdatedBy(actorId);
            items.save(item);
        });
    }
}
