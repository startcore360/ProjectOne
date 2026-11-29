package com.edu360.api.platformops.dto;

public record TenantActivationBlockerResponse(
        String code,
        String title,
        String description,
        String requiredRole,
        String resolutionPath,
        String resolutionLabel) {
}
