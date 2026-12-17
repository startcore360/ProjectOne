package com.edu360.api.document;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

@SpringBootTest
@ActiveProfiles("test")
@EnabledIfEnvironmentVariable(named = "SPRING_DATASOURCE_URL", matches = "jdbc:postgresql:.*")
class NoDuesClearanceIT {
    @Autowired JdbcTemplate jdbc;

    @Test
    void feeLibraryAndDepartmentEquipmentIntegrationsArePresent() {
        for (String relation : new String[]{"app.v_fee_invoice", "app.book_circulation",
                "app.library_fine", "app.v_student_library_dues_flag",
                "app.department_equipment_clearance", "app.transport_fee_link",
                "app.v_student_transport_dues_flag", "app.v_student_transport_unlinked_dues"}) {
            Boolean exists = jdbc.queryForObject("SELECT to_regclass(?) IS NOT NULL", Boolean.class, relation);
            assertThat(exists).as(relation + " is required for No-Dues").isTrue();
        }
    }

    @Test
    void libraryDuesReadModelUsesCirculationAndFineLedgerUnderInvokerSecurity() {
        String definition = jdbc.queryForObject(
                "SELECT pg_get_viewdef('app.v_student_library_dues_flag'::regclass,true)", String.class);
        assertThat(definition).contains("book_circulation", "library_fine", "returned_at", "outstanding");
        Boolean securityInvoker = jdbc.queryForObject("""
            SELECT COALESCE('security_invoker=true'=ANY(reloptions),false)
              FROM pg_class WHERE oid='app.v_student_library_dues_flag'::regclass
            """, Boolean.class);
        assertThat(securityInvoker).isTrue();
    }

    @Test
    void transportNoDuesUsesC8InstallmentsAndFailsClosedForUnlinkedAllocations() {
        for (String view : new String[]{"app.v_student_transport_dues_flag",
                "app.v_student_transport_unlinked_dues"}) {
            Boolean exists = jdbc.queryForObject("SELECT to_regclass(?) IS NOT NULL", Boolean.class, view);
            assertThat(exists).as(view + " is required for certificate No-Dues").isTrue();
            Boolean securityInvoker = jdbc.queryForObject("""
                SELECT COALESCE('security_invoker=true'=ANY(reloptions),false)
                  FROM pg_class WHERE oid=to_regclass(?)
                """, Boolean.class, view);
            assertThat(securityInvoker).as(view + " must respect caller RLS").isTrue();
        }
        String linkedDefinition = jdbc.queryForObject(
                "SELECT pg_get_viewdef('app.v_student_transport_dues_flag'::regclass,true)", String.class);
        assertThat(linkedDefinition).contains("v_fee_invoice", "outstanding_amount", "student_installment_id");
        String unlinkedDefinition = jdbc.queryForObject(
                "SELECT pg_get_viewdef('app.v_student_transport_unlinked_dues'::regclass,true)", String.class);
        assertThat(unlinkedDefinition).contains("transport_allocation", "fee_amount", "transport_fee_link");
    }

    @Test
    void departmentEquipmentClearanceIsForcedRlsAndInstitutionScoped() {
        Boolean forced = jdbc.queryForObject("""
            SELECT relrowsecurity AND relforcerowsecurity
              FROM pg_class WHERE oid='app.department_equipment_clearance'::regclass
            """, Boolean.class);
        Integer policy = jdbc.queryForObject("""
            SELECT count(*) FROM pg_policies
             WHERE schemaname='app' AND tablename='department_equipment_clearance'
               AND policyname='p_institution' AND permissive='RESTRICTIVE'
            """, Integer.class);
        assertThat(forced).isTrue();
        assertThat(policy).isEqualTo(1);
    }

    @Test
    void certificateNoDuesOverrideHasAnIndependentAuditTriggerAndThreeRequiredSources() {
        for (String relation : new String[]{"app.v_fee_invoice", "app.v_student_library_dues_flag",
                "app.v_student_transport_dues_flag", "app.v_student_transport_unlinked_dues",
                "app.certificate_no_dues_override_audit"}) {
            Boolean exists = jdbc.queryForObject("SELECT to_regclass(?) IS NOT NULL", Boolean.class, relation);
            assertThat(exists).as(relation + " is required before certificate clearance").isTrue();
        }
        Integer trigger = jdbc.queryForObject("""
            SELECT count(*) FROM pg_trigger
             WHERE tgrelid='app.certificate_request'::regclass
               AND tgname='trg_audit_certificate_no_dues_override' AND NOT tgisinternal
            """, Integer.class);
        assertThat(trigger).isEqualTo(1);
        Boolean auditForced = jdbc.queryForObject("""
            SELECT relrowsecurity AND relforcerowsecurity
              FROM pg_class WHERE oid='app.certificate_no_dues_override_audit'::regclass
            """, Boolean.class);
        assertThat(auditForced).isTrue();
    }

    @Test
    void bonafideAndTransferCertificateTemplatesAreSupported() {
        String check=jdbc.queryForObject("""
            SELECT pg_get_constraintdef(oid) FROM pg_constraint
             WHERE conrelid='app.certificate_template'::regclass
               AND contype='c' AND pg_get_constraintdef(oid) LIKE '%BONAFIDE%'
            """,String.class);
        assertThat(check).contains("BONAFIDE","TRANSFER_CERTIFICATE");
    }

    @Test
    void noDuesOverrideTriggerAuditsActorReasonAndCertificateRequestScope() {
        String function=jdbc.queryForObject("""
            SELECT pg_get_functiondef(tgfoid) FROM pg_trigger
             WHERE tgrelid='app.certificate_request'::regclass
               AND tgname='trg_audit_certificate_no_dues_override' AND NOT tgisinternal
            """,String.class);
        assertThat(function).contains("certificate_no_dues_override_audit",
                "no_dues_override_by_user_id","no_dues_override_reason");
        String auditColumns=jdbc.queryForObject("""
            SELECT string_agg(column_name,',') FROM information_schema.columns
             WHERE table_schema='app' AND table_name='certificate_no_dues_override_audit'
            """,String.class);
        assertThat(auditColumns).contains("tenant_id","institution_id","override_reason","overridden_by_user_id","student_id","certificate_request_id");
    }

    @Test
    void noDuesViewIsSecurityInvokerAndDoesNotTreatUnavailableFeeDataAsClear() {
        String definition = jdbc.queryForObject("""
            SELECT pg_get_viewdef('app.v_fee_invoice'::regclass,true)
            """, String.class);
        assertThat(definition).contains("outstanding_amount", "student_profile_id");
        Boolean securityInvoker = jdbc.queryForObject("""
            SELECT COALESCE('security_invoker=true'=ANY(reloptions),false)
              FROM pg_class WHERE oid='app.v_fee_invoice'::regclass
            """, Boolean.class);
        assertThat(securityInvoker).isTrue();
        Boolean helperExists = jdbc.queryForObject(
                "SELECT to_regprocedure('app.fn_no_dues_department_clearance(uuid,uuid,uuid)') IS NOT NULL", Boolean.class);
        assertThat(helperExists).isTrue();
        Long missingContextBlocker = jdbc.queryForObject(
                "SELECT pending_departments FROM app.fn_no_dues_department_clearance(?,?,?)",
                Long.class, java.util.UUID.randomUUID(), java.util.UUID.randomUUID(), java.util.UUID.randomUUID());
        assertThat(missingContextBlocker).isEqualTo(1L);
        Boolean equipmentTable = jdbc.queryForObject(
                "SELECT to_regclass('app.department_equipment_clearance') IS NOT NULL", Boolean.class);
        assertThat(equipmentTable).isTrue();
    }
}
