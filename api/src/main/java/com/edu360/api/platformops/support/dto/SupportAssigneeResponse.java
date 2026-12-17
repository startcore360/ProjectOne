package com.edu360.api.platformops.support.dto;

import java.util.UUID;

public record SupportAssigneeResponse(UUID platformUserId, String fullName, String platformRole) {
}
