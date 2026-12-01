package com.edu360.api.academic;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.identity.UserType;
import com.edu360.api.rbac.PermissionEvaluatorService;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

class PromotionPreviewServiceSavedPreviewTest {
    @Test void repeatedPreviewReadsTheSavedDecisionSnapshotUsedByApply(){
        UUID tenant=UUID.randomUUID(),institution=UUID.randomUUID(),actor=UUID.randomUUID(),runId=UUID.randomUUID();
        PromotionRun run=PromotionRun.builder().id(new PromotionRunId(tenant,runId)).institutionId(institution)
                .fromSessionId(UUID.randomUUID()).toSessionId(UUID.randomUUID()).status("DRAFT")
                .createdBy(actor).createdAt(Instant.now()).updatedAt(Instant.now()).build();
        PromotionRunRepository runs=mock(PromotionRunRepository.class);
        PromotionRunItemRepository items=mock(PromotionRunItemRepository.class);
        JdbcTemplate jdbc=mock(JdbcTemplate.class);
        PermissionEvaluatorService permissions=mock(PermissionEvaluatorService.class);
        when(runs.findByIdTenantIdAndIdPromotionRunId(tenant,runId)).thenReturn(Optional.of(run));
        when(items.existsByIdTenantIdAndPromotionRunId(tenant,runId)).thenReturn(true);
        when(jdbc.query(anyString(),any(RowMapper.class),any(Object[].class))).thenReturn(List.of());
        PromotionPreviewService service=new PromotionPreviewService(runs,items,jdbc,permissions,new com.fasterxml.jackson.databind.ObjectMapper());
        TenantPrincipal principal=new TenantPrincipal(tenant,actor,UserType.STAFF,"Administrator",false);

        PromotionPreviewResponse response=service.preview(tenant,principal,runId);

        assertTrue(response.sections().isEmpty());
        verify(items).existsByIdTenantIdAndPromotionRunId(tenant,runId);
        verify(items,never()).deleteByIdTenantIdAndPromotionRunId(tenant,runId);
        verify(jdbc).query(contains("FROM app.promotion_run_item"),any(RowMapper.class),any(Object[].class));
    }
}
