package com.edu360.api.academic;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.edu360.api.audit.AuditLogService;
import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.exception.BusinessRuleViolationException;
import com.edu360.api.identity.UserType;
import com.edu360.api.rbac.PermissionEvaluatorService;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

class PromotionServiceExecutionTest {
    @Test void oneStudentFailureDoesNotStopOtherPlacements(){
        UUID tenant=UUID.randomUUID(),institution=UUID.randomUUID(),actor=UUID.randomUUID();
        UUID requester=UUID.randomUUID(),runId=UUID.randomUUID(),firstId=UUID.randomUUID(),secondId=UUID.randomUUID();
        PromotionRun run=PromotionRun.builder().id(new PromotionRunId(tenant,runId)).institutionId(institution)
                .fromSessionId(UUID.randomUUID()).toSessionId(UUID.randomUUID()).status("APPROVED")
                .createdBy(requester).approvedBy(actor).createdAt(Instant.now()).updatedAt(Instant.now()).build();
        PromotionRunItem first=new PromotionRunItem();first.setId(new PromotionRunItemId(tenant,firstId));
        PromotionRunItem second=new PromotionRunItem();second.setId(new PromotionRunItemId(tenant,secondId));
        PromotionRunRepository runs=mock(PromotionRunRepository.class);
        PromotionRunItemRepository items=mock(PromotionRunItemRepository.class);
        PromotionStudentTransactionService transactions=mock(PromotionStudentTransactionService.class);
        PermissionEvaluatorService permissions=mock(PermissionEvaluatorService.class);
        AuditLogService audit=mock(AuditLogService.class);
        when(runs.findByIdTenantIdAndIdPromotionRunId(tenant,runId)).thenReturn(Optional.of(run));
        when(items.findByIdTenantIdAndPromotionRunIdOrderByCreatedAt(tenant,runId)).thenReturn(List.of(first,second));
        when(runs.save(any(PromotionRun.class))).thenAnswer(call->call.getArgument(0));
        when(transactions.applyOne(tenant,runId,firstId,actor)).thenReturn("Student placement completed.");
        when(transactions.applyOne(tenant,runId,secondId,actor)).thenThrow(new BusinessRuleViolationException("TARGET_SECTION_INVALID","The target section is unavailable."));
        PromotionService service=new PromotionService(runs,permissions,audit);
        ReflectionTestUtils.setField(service,"promotionItems",items);
        ReflectionTestUtils.setField(service,"studentTransactions",transactions);
        TenantPrincipal principal=new TenantPrincipal(tenant,actor,UserType.STAFF,"Administrator",false);

        PromotionRunResponse result=service.executePromotionRun(tenant,principal,runId);

        assertEquals("PARTIAL_EXECUTED",result.status());
        assertTrue(result.message().contains("1 student decision(s) applied; 1"));
        verify(transactions).applyOne(tenant,runId,firstId,actor);
        verify(transactions).applyOne(tenant,runId,secondId,actor);
        verify(transactions).markFailed(eq(tenant),eq(runId),eq(secondId),eq(actor),contains("could not be completed"));
    }

    @Test void applyConsumesThePersistedStudentPreviewDecision() {
        UUID tenant=UUID.randomUUID(),institution=UUID.randomUUID(),actor=UUID.randomUUID();
        UUID requester=UUID.randomUUID(),runId=UUID.randomUUID(),itemId=UUID.randomUUID(),targetSection=UUID.randomUUID();
        PromotionRun run=PromotionRun.builder().id(new PromotionRunId(tenant,runId)).institutionId(institution)
                .fromSessionId(UUID.randomUUID()).toSessionId(UUID.randomUUID()).status("APPROVED")
                .createdBy(requester).approvedBy(actor).createdAt(Instant.now()).updatedAt(Instant.now()).build();
        PromotionRunItem savedPreview=new PromotionRunItem();
        savedPreview.setId(new PromotionRunItemId(tenant,itemId));
        savedPreview.setDecision("DETAIN");savedPreview.setTargetSectionId(targetSection);
        savedPreview.setDecisionReason("Published result below the configured pass mark.");
        savedPreview.setExecutionStatus("PENDING");
        PromotionRunRepository runs=mock(PromotionRunRepository.class);
        PromotionRunItemRepository items=mock(PromotionRunItemRepository.class);
        PromotionStudentTransactionService transactions=mock(PromotionStudentTransactionService.class);
        when(runs.findByIdTenantIdAndIdPromotionRunId(tenant,runId)).thenReturn(Optional.of(run));
        when(items.findByIdTenantIdAndPromotionRunIdOrderByCreatedAt(tenant,runId)).thenReturn(List.of(savedPreview));
        when(runs.save(any(PromotionRun.class))).thenAnswer(call->call.getArgument(0));
        when(transactions.applyOne(tenant,runId,itemId,actor)).thenReturn("Student repeated the same class in the new year.");
        PromotionService service=new PromotionService(runs,mock(PermissionEvaluatorService.class),mock(AuditLogService.class));
        ReflectionTestUtils.setField(service,"promotionItems",items);
        ReflectionTestUtils.setField(service,"studentTransactions",transactions);
        TenantPrincipal principal=new TenantPrincipal(tenant,actor,UserType.STAFF,"Administrator",false);

        PromotionRunResponse result=service.executePromotionRun(tenant,principal,runId);

        assertEquals("EXECUTED",result.status());
        assertEquals("DETAIN",savedPreview.getDecision());
        assertEquals(targetSection,savedPreview.getTargetSectionId());
        assertEquals("Published result below the configured pass mark.",savedPreview.getDecisionReason());
        verify(transactions).applyOne(tenant,runId,itemId,actor);
        verify(items).findByIdTenantIdAndPromotionRunIdOrderByCreatedAt(tenant,runId);
    }

    @Test void approvalIsRejectedWhenRequesterAndApproverAreSame(){
        UUID tenant=UUID.randomUUID(),institution=UUID.randomUUID(),actor=UUID.randomUUID(),runId=UUID.randomUUID();
        PromotionRun run=PromotionRun.builder().id(new PromotionRunId(tenant,runId)).institutionId(institution)
                .fromSessionId(UUID.randomUUID()).toSessionId(UUID.randomUUID()).status("PENDING_APPROVAL")
                .approvalRequestId(UUID.randomUUID()).createdBy(actor).updatedBy(actor).build();
        PromotionRunRepository runs=mock(PromotionRunRepository.class);
        when(runs.findByIdTenantIdAndIdPromotionRunId(tenant,runId)).thenReturn(Optional.of(run));
        PromotionService service=new PromotionService(runs,mock(PermissionEvaluatorService.class),mock(AuditLogService.class));
        TenantPrincipal principal=new TenantPrincipal(tenant,actor,UserType.STAFF,"Administrator",false);
        assertThrows(com.edu360.api.exception.UnauthorizedException.class,
                ()->service.decidePromotionRun(tenant,principal,runId,new PromotionDecisionRequest("APPROVED",null)));
        verify(runs,never()).save(any(PromotionRun.class));
    }
}
