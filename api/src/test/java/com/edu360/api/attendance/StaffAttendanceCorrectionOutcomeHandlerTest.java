package com.edu360.api.attendance;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.UUID;

import org.junit.jupiter.api.Test;

class StaffAttendanceCorrectionOutcomeHandlerTest {
    @Test
    void requesterCannotApproveOwnCorrection() {
        UUID requester = UUID.randomUUID();
        assertThatThrownBy(() -> StaffAttendanceCorrectionOutcomeHandler.assertNotSelfApprover(requester, requester))
                .isInstanceOf(com.edu360.api.exception.BusinessRuleViolationException.class)
                .hasMessageContaining("own attendance correction");
    }

    @Test
    void aDifferentApproverCanDecideTheCorrection() {
        assertThatCode(() -> StaffAttendanceCorrectionOutcomeHandler.assertNotSelfApprover(
                UUID.randomUUID(), UUID.randomUUID())).doesNotThrowAnyException();
    }
}
