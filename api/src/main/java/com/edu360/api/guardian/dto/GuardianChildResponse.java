package com.edu360.api.guardian.dto;

import java.util.UUID;

/** Minimal, human-readable data for a parent's verified child switcher. */
public record GuardianChildResponse(
        UUID studentProfileId,
        UUID institutionId,
        String institutionType,
        String studentCode,
        String fullName,
        String status,
        boolean primaryGuardian) {}
