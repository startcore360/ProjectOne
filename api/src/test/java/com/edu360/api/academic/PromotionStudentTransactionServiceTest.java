package com.edu360.api.academic;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.edu360.api.exception.BusinessRuleViolationException;
import com.edu360.api.identity.StudentEnrollment;
import com.edu360.api.identity.StudentEnrollmentId;
import com.edu360.api.identity.StudentEnrollmentRepository;
import com.edu360.api.identity.StudentProfile;
import com.edu360.api.identity.StudentProfileRepository;
import com.edu360.api.institution.AcademicSession;
import com.edu360.api.institution.AcademicSessionRepository;
import com.edu360.api.institution.Section;
import com.edu360.api.institution.SectionRepository;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@ExtendWith(MockitoExtension.class)
class PromotionStudentTransactionServiceTest {
    @Mock PromotionRunRepository runs;
    @Mock PromotionRunItemRepository items;
    @Mock StudentEnrollmentRepository enrollments;
    @Mock StudentProfileRepository students;
    @Mock AcademicSessionRepository sessions;
    @Mock SectionRepository sections;
    @Mock JdbcTemplate jdbc;
    PromotionStudentTransactionService service;

    UUID tenant=UUID.randomUUID(),institution=UUID.randomUUID(),actor=UUID.randomUUID(),requester=UUID.randomUUID();
    UUID runId=UUID.randomUUID(),itemId=UUID.randomUUID(),studentId=UUID.randomUUID(),oldEnrollmentId=UUID.randomUUID();
    UUID oldSectionId=UUID.randomUUID(),targetSectionId=UUID.randomUUID(),fromSessionId=UUID.randomUUID(),toSessionId=UUID.randomUUID();

    @BeforeEach void setup(){service=new PromotionStudentTransactionService(runs,items,enrollments,students,sessions,sections,jdbc);}

    private PromotionRun run(String status){
        return PromotionRun.builder().id(new PromotionRunId(tenant,runId)).institutionId(institution)
                .fromSessionId(fromSessionId).toSessionId(toSessionId).status(status)
                .createdBy(requester).approvedBy(actor).createdAt(Instant.now()).updatedAt(Instant.now())
                .build();
    }
    private PromotionRunItem item(String decision){
        PromotionRunItem i=new PromotionRunItem();i.setId(new PromotionRunItemId(tenant,itemId));
        i.setInstitutionId(institution);i.setPromotionRunId(runId);i.setEnrollmentId(oldEnrollmentId);
        i.setDecision(decision);i.setTargetSectionId(targetSectionId);i.setExecutionStatus("PENDING");
        i.setCreatedAt(Instant.now());i.setUpdatedAt(Instant.now());return i;
    }
    private StudentEnrollment oldEnrollment(){
        StudentEnrollment e=new StudentEnrollment();e.setId(new StudentEnrollmentId(tenant,oldEnrollmentId));
        e.setStudentProfileId(studentId);e.setInstitutionId(institution);e.setAcademicSessionId(fromSessionId);
        e.setSectionId(oldSectionId);e.setRollNumber("12");e.setOutcome("IN_PROGRESS");
        e.setStartedOn(LocalDate.of(2026,4,1));e.setCreatedBy(actor);e.setUpdatedBy(actor);return e;
    }
    private StudentProfile student(){
        StudentProfile p=new StudentProfile(studentId,tenant,institution,null,"S-12","ACTIVE");
        p.setFullName("Test Student");p.setCreatedBy(actor);p.setUpdatedBy(actor);return p;
    }
    private void common(String decision){
        when(runs.findByIdTenantIdAndIdPromotionRunId(tenant,runId)).thenReturn(Optional.of(run("APPROVED")));
        when(items.findByIdTenantIdAndPromotionRunIdAndIdPromotionRunItemId(tenant,runId,itemId)).thenReturn(Optional.of(item(decision)));
        when(enrollments.findById(new StudentEnrollmentId(tenant,oldEnrollmentId))).thenReturn(Optional.of(oldEnrollment()));
        when(students.findById(studentId)).thenReturn(Optional.of(student()));
        when(sessions.findByTenantIdAndAcademicSessionId(tenant,fromSessionId)).thenReturn(Optional.of(
                AcademicSession.builder().academicSessionId(fromSessionId).tenantId(tenant).institutionId(institution)
                        .startDate(LocalDate.of(2026,4,1)).endDate(LocalDate.of(2027,3,31)).status("CLOSED").build()));
        when(sessions.findByTenantIdAndAcademicSessionId(tenant,toSessionId)).thenReturn(Optional.of(
                AcademicSession.builder().academicSessionId(toSessionId).tenantId(tenant).institutionId(institution)
                        .startDate(LocalDate.of(2027,4,1)).endDate(LocalDate.of(2028,3,31)).status("ACTIVE").build()));
        when(enrollments.save(any(StudentEnrollment.class))).thenAnswer(call->call.getArgument(0));
        when(items.save(any(PromotionRunItem.class))).thenAnswer(call->call.getArgument(0));
    }

    @Test void detainedStudentRemainsInSameClassInNextYear(){
        common("DETAIN");
        Section oldSection=Section.builder().sectionId(oldSectionId).institutionId(institution).classId(UUID.fromString("00000000-0000-0000-0000-000000000011")).sectionName("A").status("ACTIVE").build();
        Section target=Section.builder().sectionId(targetSectionId).institutionId(institution).academicSessionId(toSessionId).classId(oldSection.getClassId()).sectionName("A").status("ACTIVE").build();
        when(sections.findByTenantIdAndSectionId(tenant,oldSectionId)).thenReturn(Optional.of(oldSection),Optional.of(oldSection));
        when(sections.findByTenantIdAndSectionId(tenant,targetSectionId)).thenReturn(Optional.of(target));
        service.applyOne(tenant,runId,itemId,actor);
        ArgumentCaptor<StudentEnrollment> captor=ArgumentCaptor.forClass(StudentEnrollment.class);
        verify(enrollments,times(2)).save(captor.capture());
        StudentEnrollment next=captor.getAllValues().get(1);
        assertEquals(oldSection.getClassId(),target.getClassId());
        assertEquals(targetSectionId,next.getSectionId());
        assertEquals(toSessionId,next.getAcademicSessionId());
        assertEquals("DETAINED",captor.getAllValues().get(0).getOutcome());
        verify(items).save(argThat(x->"SUCCEEDED".equals(x.getExecutionStatus())));
    }

    @Test void heldBackDecisionIsRecordedWithoutFailingTheRun(){
        common("LEFT_OUT");
        PromotionRunItem held=item("LEFT_OUT");held.setTargetSectionId(null);
        when(items.findByIdTenantIdAndPromotionRunIdAndIdPromotionRunItemId(tenant,runId,itemId)).thenReturn(Optional.of(held));
        String result=service.applyOne(tenant,runId,itemId,actor);
        assertTrue(result.contains("held back"));
        verify(items).save(argThat(x->"SUCCEEDED".equals(x.getExecutionStatus())&&x.getNewEnrollmentId()==null));
        verify(enrollments,never()).save(any(StudentEnrollment.class));
    }

    @Test void finalYearPassOutBecomesAlumni(){
        common("GRADUATE");
        PromotionRunItem graduate=item("GRADUATE");graduate.setTargetSectionId(null);
        when(items.findByIdTenantIdAndPromotionRunIdAndIdPromotionRunItemId(tenant,runId,itemId)).thenReturn(Optional.of(graduate));
        service.applyOne(tenant,runId,itemId,actor);
        verify(students).save(argThat(p->"ALUMNI".equals(p.getStatus())));
        verify(enrollments).save(argThat(e->"GRADUATED".equals(e.getOutcome())));
        verify(enrollments,never()).save(argThat(e->toSessionId.equals(e.getAcademicSessionId())));
    }

    @Test void undoRefusesWhenNewYearAttendanceMarksOrInvoicesExist(){
        common("PROMOTE");
        PromotionRun run=run("EXECUTED");run.setUndoUntil(Instant.now().plusSeconds(3600));
        when(runs.findByIdTenantIdAndIdPromotionRunId(tenant,runId)).thenReturn(Optional.of(run));
        PromotionRunItem applied=item("PROMOTE");applied.setExecutionStatus("SUCCEEDED");applied.setNewEnrollmentId(UUID.randomUUID());
        applied.setPreviousOutcome("IN_PROGRESS");applied.setPreviousEndedOn(null);
        when(items.findByIdTenantIdAndPromotionRunIdAndIdPromotionRunItemId(tenant,runId,itemId)).thenReturn(Optional.of(applied));
        when(jdbc.queryForObject(anyString(),eq(Integer.class),any(Object[].class))).thenReturn(1);
        BusinessRuleViolationException error=assertThrows(BusinessRuleViolationException.class,
                ()->service.undoOne(tenant,runId,itemId,actor));
        assertTrue(error.getMessage().contains("attendance record"));
        assertTrue(error.getMessage().contains("mark record"));
        assertTrue(error.getMessage().contains("invoice installment"));
        verify(enrollments,never()).save(any(StudentEnrollment.class));
    }

    @Test void tenantScopedRunLookupPreventsCrossTenantMutation(){
        when(runs.findByIdTenantIdAndIdPromotionRunId(tenant,runId)).thenReturn(Optional.empty());
        assertThrows(BusinessRuleViolationException.class,()->service.applyOne(tenant,runId,itemId,actor));
        verifyNoInteractions(items,enrollments,students,sessions,sections);
    }

    @Test void everyStudentTransactionUsesRequiresNew(){
        try {
            Transactional annotation=PromotionStudentTransactionService.class.getMethod("applyOne",UUID.class,UUID.class,UUID.class,UUID.class).getAnnotation(Transactional.class);
            assertNotNull(annotation);assertEquals(Propagation.REQUIRES_NEW,annotation.propagation());
        } catch(NoSuchMethodException e){fail(e);}
    }
}
