package com.edu360.api.finance;

import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class FeeSetupServiceQueryTest {

    @Test
    void previewAndBulkAssignmentExcludeAlreadyAssignedEnrollments() {
        String countSql = FeeSetupService.eligibleSql("COUNT(*)");
        String idsSql = FeeSetupService.eligibleSql("e.enrollment_id");

        for (String sql : new String[] { countSql, idsSql }) {
            assertTrue(sql.contains("NOT EXISTS"));
            assertTrue(sql.contains("existing.tenant_id=e.tenant_id"));
            assertTrue(sql.contains("existing.enrollment_id=e.enrollment_id"));
            assertTrue(sql.contains("existing.fee_structure_id=:structureId"));
            assertTrue(sql.contains("existing.status='ACTIVE'"));
        }
    }
}
