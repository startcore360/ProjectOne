package com.edu360.api.academic.service;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

import com.edu360.api.attendance.SubstitutePlanningAttendanceReadPort;
import com.edu360.api.exception.BusinessRuleViolationException;
import com.edu360.api.rbac.PermissionEvaluatorService;
import com.edu360.api.selfservice.StaffLeaveReadPort;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

class TimetableGenerationServiceTest {
    @Test
    void manualSwapRejectsTheSameDraftPeriodBeforeDatabaseAccess() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        TimetableGenerationService service = new TimetableGenerationService(jdbc,
                mock(PermissionEvaluatorService.class), mock(StaffLeaveReadPort.class),
                mock(SubstitutePlanningAttendanceReadPort.class), new ObjectMapper());
        UUID tenant = UUID.randomUUID();
        UUID institution = UUID.randomUUID();
        UUID run = UUID.randomUUID();
        UUID slot = UUID.randomUUID();
        assertThatThrownBy(() -> service.swapDraftSlots(tenant, null, institution, run, slot, slot))
                .isInstanceOf(BusinessRuleViolationException.class);
        verifyNoInteractions(jdbc);
    }
}
