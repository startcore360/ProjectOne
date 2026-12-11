package com.edu360.api.academic.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

import com.edu360.api.attendance.SubstitutePlanningAttendanceReadPort;
import com.edu360.api.exception.BusinessRuleViolationException;
import com.edu360.api.rbac.PermissionEvaluatorService;
import com.edu360.api.selfservice.StaffLeaveReadPort;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import java.util.Set;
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

    @Test
    void teachersWorkEveryDayExceptTheInstitutionsWeeklyOffDays() {
        // Nothing set up: the usual Monday to Friday.
        assertThat(TimetableGenerationService.defaultWorkingDays(Set.of())).containsExactly(1, 2, 3, 4, 5);
        // Sunday off: Monday to Saturday.
        assertThat(TimetableGenerationService.defaultWorkingDays(Set.of(7))).containsExactly(1, 2, 3, 4, 5, 6);
        // Saturday and Sunday off.
        assertThat(TimetableGenerationService.defaultWorkingDays(Set.of(6, 7))).containsExactly(1, 2, 3, 4, 5);
        // A midweek holiday is respected too.
        assertThat(List.copyOf(TimetableGenerationService.defaultWorkingDays(Set.of(3, 7)))).containsExactly(1, 2, 4, 5, 6);
    }

    private static TimetableGenerationService service(JdbcTemplate jdbc) {
        return new TimetableGenerationService(jdbc, mock(PermissionEvaluatorService.class), mock(StaffLeaveReadPort.class),
                mock(SubstitutePlanningAttendanceReadPort.class), new ObjectMapper());
    }

    private static TimetableGenerationService.BulkRequirementItem item(UUID allocation, int periods) {
        return new TimetableGenerationService.BulkRequirementItem(allocation, periods, null, false, "ANY", null);
    }

    @Test
    void bulkWeeklyPeriodsRefuseAnEmptyListOrATeacherListedTwice() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        TimetableGenerationService service = service(jdbc);
        UUID tenant = UUID.randomUUID(), institution = UUID.randomUUID(), session = UUID.randomUUID();
        UUID allocation = UUID.randomUUID();
        assertThatThrownBy(() -> service.saveRequirements(tenant, null, institution, session, List.of()))
                .hasMessageContaining("no weekly periods");
        assertThatThrownBy(() -> service.saveRequirements(tenant, null, institution, session,
                List.of(item(allocation, 3), item(allocation, 3))))
                .hasMessageContaining("only once");
        verifyNoInteractions(jdbc);
    }

    @Test
    void weeklyPeriodsAllowZeroToLeaveATeacherOutButNotOutsideZeroToForty() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        TimetableGenerationService service = service(jdbc);
        UUID tenant = UUID.randomUUID(), institution = UUID.randomUUID(), session = UUID.randomUUID();
        for (int bad : new int[] {-1, 41}) {
            assertThatThrownBy(() -> service.saveRequirement(tenant, null, new TimetableGenerationService.RequirementInput(
                    institution, session, UUID.randomUUID(), bad, null, false, "ANY", null)))
                    .hasMessageContaining("between 0 and 40");
        }
        verifyNoInteractions(jdbc);
    }
}
