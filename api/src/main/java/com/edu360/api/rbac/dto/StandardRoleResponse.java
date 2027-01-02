package com.edu360.api.rbac.dto;

import java.util.List;

/** One standard role as this tenant holds it, and what the caller may change. */
public record StandardRoleResponse(
        String roleCode,
        String roleName,
        boolean editable,
        String reason,
        List<String> actionCodes,
        List<String> editableActionCodes,
        boolean changedFromDefault,
        long holderCount
) {
}
