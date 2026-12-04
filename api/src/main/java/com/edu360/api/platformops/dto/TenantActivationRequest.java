package com.edu360.api.platformops.dto;

import java.util.UUID;

import jakarta.validation.constraints.NotNull;

public record TenantActivationRequest(
        @NotNull UUID invoiceId,
        String note) {
}
