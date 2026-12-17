package com.edu360.api.platformops.dto;

import java.util.List;
import java.util.UUID;

public record TenantActivationReadinessResponse(
        UUID tenantId,
        boolean ready,
        List<TenantActivationBlockerResponse> blockers) {
}
