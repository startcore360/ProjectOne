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

    public PromotionStudentTransactionService(PromotionRunRepository runs, PromotionRunItemRepository items,
            StudentEnrollmentRepository enrollments, StudentProfileRepository students,
            AcademicSessionRepository sessions, SectionRepository sections) {
        this.runs=runs; this.items=items; this.enrollments=enrollments;
        this.students=students; this.sessions=sessions; this.sections=sections;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public String applyOne(UUID tenantId, UUID runId, UUID itemId, UUID actorId) {
        PromotionRun run=runs.findByIdTenantIdAndIdPromotionRunId(tenantId,runId)
                .orElseThrow(()->new BusinessRuleViolationException("PROMOTION_RUN_NOT_FOUND","Promotion run not found."));
        PromotionRunItem item=items.findByIdTenantIdAndPromotionRunIdAndIdPromotionRunItemId(tenantId,runId,itemId)
                .orElseThrow(()->new BusinessRuleViolationException("PROMOTION_ITEM_NOT_FOUND","Promotion student was not found."));
        if(!"APPROVED".equals(run.getStatus()) || run.getApprovedBy()==null || run.getApprovedBy().equals(run.getCreatedBy()))
            throw new BusinessRuleViolationException("PROMOTION_APPROVAL_INVALID","A different authorised approver must approve this run before it can be applied.");
        if(!"PENDING".equals(item.getExecutionStatus())) return "This student's outcome was already processed.";
        StudentEnrollment old=enrollments.findById(new StudentEnrollmentId(tenantId,item.getEnrollmentId()))
                .orElseThrow(()->new BusinessRuleViolationException("ENROLLMENT_NOT_FOUND","The student's current enrollment could not be found."));
        if(!run.getInstitutionId().equals(old.getInstitutionId()) || !run.getFromSessionId().equals(old.getAcademicSessionId()))
            throw new BusinessRuleViolationException("ENROLLMENT_SCOPE_MISMATCH","The student's enrollment no longer belongs to this promotion run.");
        AcademicSession from=sessions.findByTenantIdAndAcademicSessionId(tenantId,run.getFromSessionId())
                .orElseThrow(()->new BusinessRuleViolationException("SOURCE_YEAR_NOT_FOUND","The previous academic year could not be found."));
        AcademicSession to=sessions.findByTenantIdAndAcademicSessionId(tenantId,run.getToSessionId())
                .orElseThrow(()->new BusinessRuleViolationException("TARGET_YEAR_NOT_FOUND","The next academic year could not be found."));
        StudentProfile student=students.findById(old.getStudentProfileId())
                .filter(s->tenantId.equals(s.getTenantId()) && run.getInstitutionId().equals(s.getInstitutionId()))
                .orElseThrow(()->new BusinessRuleViolationException("STUDENT_NOT_FOUND","The student record could not be found."));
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
                    .filter(s->run.getInstitutionId().equals(s.getInstitutionId()) && run.getToSessionId().equals(s.getAcademicSessionId()))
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
    public void markFailed(UUID tenantId,UUID runId,UUID itemId,UUID actorId,String safeMessage) {
        items.findByIdTenantIdAndPromotionRunIdAndIdPromotionRunItemId(tenantId,runId,itemId).ifPresent(item->{
            item.setExecutionStatus("FAILED");
            item.setExecutionMessage(safeMessage==null?"The student's placement could not be completed.":safeMessage.substring(0,Math.min(500,safeMessage.length())));
            item.setExecutedAt(Instant.now()); item.setUpdatedAt(Instant.now()); item.setUpdatedBy(actorId);
            items.save(item);
        });
    }
}
