package com.edu360.api.academic;

import java.util.Map;
import java.util.UUID;

public record AcademicYearRolloverResponse(
        UUID rolloverId, UUID academicSessionId, boolean preview,
        Map<String,Integer> copied, Map<String,Integer> skipped,
        String message) {}
