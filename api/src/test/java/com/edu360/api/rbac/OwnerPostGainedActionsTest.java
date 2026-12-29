package com.edu360.api.rbac;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Set;

import org.junit.jupiter.api.Test;

/** F4 and R-9: owner posts gain staff, ID-format and user-creation actions; only five posts may hold tenant scope. */
class OwnerPostGainedActionsTest {
    @Test
    void staffAndIdFormatActionsAreGained() {
        for (String action : new String[] {"STAFF_RECORD_MANAGE", "STAFF_DOCUMENT_VERIFY", "INSTITUTION_CREATE_DRAFT", "USER_CREATE",
                "EXAM_RULES_SET"}) {
            assertTrue(PermissionEvaluatorService.TOP_POST_GAINED_ACTIONS.contains(action), action);
        }
    }

    @Test
    void lockedAndPersonalActionsAreNeverGained() {
        for (String action : PermissionEvaluatorService.TOP_POST_GAINED_ACTIONS) {
            assertFalse(PermissionEvaluatorService.LOCKED_ACTIONS.contains(action), action);
            assertFalse(PermissionEvaluatorService.PERSONAL_ACTIONS.contains(action), action);
        }
    }

    @Test
    void onlyTheFiveTenantWidePostsMayHoldTenantScope() {
        assertEquals(Set.of("MANAGEMENT", "UNIVERSITY_ADMIN", "VICE_CHANCELLOR", "GOVERNING_BODY_APPROVER", "FINANCE_DIRECTOR"),
                RoleAssignmentService.TENANT_WIDE_ROLE_CODES);
    }
}
