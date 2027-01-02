package com.edu360.api.attendance.staffcheckin.dto;

import java.time.Instant;
import java.util.List;

/**
 * A page of reviewed check-ins, newest decision first. Pass {@code nextBefore} back as
 * {@code before} for the next page; null means there is nothing older to show.
 */
public record CheckInReviewHistoryResponse(List<CheckInReviewedItemResponse> items, Instant nextBefore) {
}
