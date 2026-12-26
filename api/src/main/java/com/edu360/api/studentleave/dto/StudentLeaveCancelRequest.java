package com.edu360.api.studentleave.dto;

import jakarta.validation.constraints.Size;

/** Why the leave is being withdrawn; optional, at most 280 characters. */
public record StudentLeaveCancelRequest(@Size(max = 280, message = "Keep the reason under 280 characters.") String reason) {
}
