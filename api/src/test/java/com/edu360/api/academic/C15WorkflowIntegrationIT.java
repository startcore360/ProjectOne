package com.edu360.api.academic;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

/**
 * PostgreSQL-backed schema integration checks for the C15 workflows.
 * Focused service tests cover preview/apply, failure isolation, undo blockers
 * and repeat rollover behavior; this class verifies their persisted DB contract.
 */
@SpringBootTest
@ActiveProfiles("test")
@EnabledIfEnvironmentVariable(named = "SPRING_DATASOURCE_URL", matches = "jdbc:postgresql:.*")
class C15WorkflowIntegrationIT {
    @Autowired JdbcTemplate jdbc;

    @Test
    void promotionPreviewAndUndoBlockerRelationsArePresent() {
        for (String column : List.of("decision_reason", "result_percentage", "target_section_id",
                "overridden", "execution_status", "execution_message", "new_enrollment_id")) {
            Integer count = jdbc.queryForObject("""
                    SELECT count(*) FROM information_schema.columns
                     WHERE table_schema='app' AND table_name='promotion_run_item' AND column_name=?
                    """, Integer.class, column);
            assertThat(count).as("promotion_run_item.%s", column).isEqualTo(1);
        }
        for (String relation : List.of("app.attendance_entry", "app.exam_mark",
                "app.exam_schedule", "app.exam_cycle", "app.student_installment",
                "app.fee_assignment", "app.student_fee_account")) {
            Boolean exists = jdbc.queryForObject("SELECT to_regclass(?) IS NOT NULL", Boolean.class, relation);
            assertThat(exists).as("undo blocker relation %s", relation).isTrue();
        }
    }

    @Test
    void rolloverAndDuesCarryAreTenantScopedAndUniquePerTargetYear() {
        for (String table : List.of("academic_year_rollover", "academic_year_rollover_item",
                "academic_year_dues_carry")) {
            Boolean forced = jdbc.queryForObject("""
                    SELECT relrowsecurity AND relforcerowsecurity
                      FROM pg_class WHERE oid=to_regclass(?)
                    """, Boolean.class, "app." + table);
            assertThat(forced).as("forced RLS on %s", table).isTrue();
        }
        Integer rolloverUnique = jdbc.queryForObject("""
                SELECT count(*) FROM pg_constraint
                 WHERE conrelid='app.academic_year_rollover'::regclass
                   AND conname='uq_academic_year_rollover_target'
                """, Integer.class);
        Integer duesUnique = jdbc.queryForObject("""
                SELECT count(*) FROM pg_constraint
                 WHERE conrelid='app.academic_year_dues_carry'::regclass
                   AND conname='uq_academic_year_dues_carry_source'
                """, Integer.class);
        assertThat(rolloverUnique).isEqualTo(1);
        assertThat(duesUnique).isEqualTo(1);
    }

    @Test
    void admissionsAndYearEndCertificateRecordsStayInTheirExistingWorkflows() {
        for (String relation : List.of("app.admission_enquiry", "app.admission_document_checklist",
                "app.seat_allotment", "app.certificate_request", "app.certificate_issuance")) {
            Boolean exists = jdbc.queryForObject("SELECT to_regclass(?) IS NOT NULL", Boolean.class, relation);
            assertThat(exists).as("existing workflow relation %s", relation).isTrue();
        }
        Integer withdrawalColumn = jdbc.queryForObject("""
                SELECT count(*) FROM information_schema.columns
                 WHERE table_schema='app' AND table_name='certificate_request'
                   AND column_name='withdrawal_applied_at'
                """, Integer.class);
        Integer overrideColumn = jdbc.queryForObject("""
                SELECT count(*) FROM information_schema.columns
                 WHERE table_schema='app' AND table_name='certificate_request'
                   AND column_name='no_dues_override_at'
                """, Integer.class);
        assertThat(withdrawalColumn).isEqualTo(1);
        assertThat(overrideColumn).isEqualTo(1);
    }
}
