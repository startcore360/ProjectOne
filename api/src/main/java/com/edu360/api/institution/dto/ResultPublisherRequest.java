package com.edu360.api.institution.dto;

import jakarta.validation.constraints.NotBlank;

/** Who publishes a college's results: COLLEGE_ADMIN or CONTROLLER (Controller of Examinations). */
public record ResultPublisherRequest(
        @NotBlank(message = "Choose who publishes the results.")
        String resultPublisher
) {}
