package com.edu360.api.selfservice.dto;

import java.math.BigDecimal;
import java.util.UUID;

/** {@code reason}: why the days are given (required, up to 500 characters); it is kept in the audit log. */
public record LeaveBalanceCreditRequest(UUID leaveTypeId, short leaveYear, BigDecimal days, String reason) {}
