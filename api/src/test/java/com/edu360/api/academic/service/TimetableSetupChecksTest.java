package com.edu360.api.academic.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import com.edu360.api.attendance.SubstitutePlanningAttendanceReadPort;
import com.edu360.api.rbac.PermissionEvaluatorService;
import com.edu360.api.selfservice.StaffLeaveReadPort;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

/** Setup checks with several classes and sections, as in a real school (LKG/UKG, sections A-D, 45-period week). */
class TimetableSetupChecksTest {
    private final TimetableGenerationService service = new TimetableGenerationService(mock(JdbcTemplate.class),
            mock(PermissionEvaluatorService.class), mock(StaffLeaveReadPort.class),
            mock(SubstitutePlanningAttendanceReadPort.class), new ObjectMapper());
    private final UUID ukgA = UUID.randomUUID();
    private final UUID ukgB = UUID.randomUUID();
    private final UUID aditya = UUID.randomUUID();
    private final UUID asha = UUID.randomUUID();
    private final UUID divya = UUID.randomUUID();

    /** A week of 5 days x 8 periods + Saturday 5 = 45 cells. */
    private static List<TimetableConstraintSolver.Cell> week() {
        List<TimetableConstraintSolver.Cell> cells = new ArrayList<>();
        for (int day = 1; day <= 6; day++) {
            int periods = day == 6 ? 5 : 8;
            for (int p = 1; p <= periods; p++) cells.add(new TimetableConstraintSolver.Cell(day, p, "08:00", "08:45"));
        }
        return cells;
    }

    private TimetableConstraintSolver.Demand demand(UUID allocation, UUID section, UUID teacher, String subject, int periods) {
        return new TimetableConstraintSolver.Demand(allocation, section, null, teacher, subject, periods, null, false, "ANY", null);
    }

    @Test
    void aClassNeedingMorePeriodsThanItsWeekIsBlockedAndNamed() {
        List<TimetableConstraintSolver.Demand> demands = new ArrayList<>();
        Map<UUID, List<TimetableConstraintSolver.Cell>> cells = new HashMap<>();
        // UKG A: 46 periods (one too many). UKG B: exactly 45 (fits).
        UUID a1 = UUID.randomUUID(), a2 = UUID.randomUUID(), b1 = UUID.randomUUID();
        demands.add(demand(a1, ukgA, aditya, "MATHEMATICS", 40));
        demands.add(demand(a2, ukgA, asha, "ENGLISH", 6));
        demands.add(demand(b1, ukgB, divya, "MATHEMATICS", 45));
        cells.put(a1, week()); cells.put(a2, week()); cells.put(b1, week());
        Map<UUID, String> labels = new HashMap<>(Map.of(ukgA, "UKG A", ukgB, "UKG B"));
        List<Map<String, Object>> issues = new ArrayList<>();

        List<Map<String, Object>> warnings = service.setupChecks(UUID.randomUUID(), List.of(), demands, cells,
                Map.of(), labels, issues);

        assertThat(warnings).isEmpty();
        assertThat(issues).singleElement().satisfies(issue -> {
            assertThat(issue.get("kind")).isEqualTo("SECTION_OVER_CAPACITY");
            assertThat(issue.get("targetName")).isEqualTo("UKG A");
            assertThat(issue.get("needed")).isEqualTo(46);
            assertThat(issue.get("available")).isEqualTo(45);
            assertThat((String) issue.get("message")).contains("UKG A needs 46 periods a week but its week has only 45")
                    .contains("by 1");
        });
    }

    @Test
    void oneSubjectWithSeveralTeachersInOneClassIsAWarningNotABlock() {
        UUID m1 = UUID.randomUUID(), m2 = UUID.randomUUID(), m3 = UUID.randomUUID(), other = UUID.randomUUID();
        List<TimetableConstraintSolver.Demand> demands = List.of(
                demand(m1, ukgA, aditya, "MATHEMATICS", 5),
                demand(m2, ukgA, asha, "MATHEMATICS", 5),
                demand(m3, ukgA, divya, "MATHEMATICS", 5),
                // Same subject in a different section by one teacher: not flagged.
                demand(other, ukgB, aditya, "MATHEMATICS", 5));
        Map<UUID, List<TimetableConstraintSolver.Cell>> cells = new HashMap<>();
        for (var d : demands) cells.put(d.allocationId(), week());
        List<Map<String, Object>> issues = new ArrayList<>();

        List<Map<String, Object>> warnings = service.setupChecks(UUID.randomUUID(), List.of(), demands, cells,
                Map.of(aditya, "Aditya Rao", asha, "Asha Rao", divya, "Divya Shetty"),
                new HashMap<>(Map.of(ukgA, "UKG A", ukgB, "UKG B")), issues);

        assertThat(issues).isEmpty();
        assertThat(warnings).singleElement().satisfies(w -> {
            assertThat(w.get("kind")).isEqualTo("SAME_SUBJECT_SEVERAL_TEACHERS");
            assertThat(w.get("targetName")).isEqualTo("UKG A");
            assertThat(w.get("teachers")).isEqualTo(List.of("Aditya Rao", "Asha Rao", "Divya Shetty"));
            assertThat(w.get("periods")).isEqualTo(15);
        });
    }
}
