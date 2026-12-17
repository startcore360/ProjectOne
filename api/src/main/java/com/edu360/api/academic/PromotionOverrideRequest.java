package com.edu360.api.academic;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record PromotionOverrideRequest(
        @NotNull String decision,
        @NotBlank @Size(max = 500) String reason) {}
