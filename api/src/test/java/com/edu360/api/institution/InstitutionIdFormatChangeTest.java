package com.edu360.api.institution;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.ResultSetExtractor;

import com.edu360.api.audit.AuditEntry;
import com.edu360.api.audit.AuditLogService;
import com.edu360.api.exception.BusinessRuleViolationException;
import com.edu360.api.exception.UnauthorizedException;
import com.edu360.api.identity.StudentProfileRepository;
import com.edu360.api.rbac.PermissionEvaluatorService;
import com.edu360.api.rbac.RbacPrincipal;

/**
 * Product decision 2026-12-13, "new IDs only": a Student or Staff ID style may change after IDs were made from
 * it, with a reason kept in the audit log. Existing IDs are never rewritten, and the number counter is kept, so
 * the next code cannot collide with an existing one. School/College Admins set the Student ID style through
 * STUDENT_RECORD_EDIT, the student counterpart of STAFF_RECORD_MANAGE.
 */
class InstitutionIdFormatChangeTest {
    private final UUID tenantId = UUID.randomUUID();
    private final UUID institutionId = UUID.randomUUID();
    private final RbacPrincipal actor = new RbacPrincipal(tenantId, UUID.randomUUID());
    private JdbcTemplate jdbc;
    private InstitutionRepository institutions;
    private PermissionEvaluatorService permissions;
    private AuditLogService audit;
    private StudentProfileRepository students;
    private InstitutionIdFormatService service;

    @BeforeEach
    void setUp() {
        jdbc = mock(JdbcTemplate.class);
        institutions = mock(InstitutionRepository.class);
        permissions = mock(PermissionEvaluatorService.class);
        audit = mock(AuditLogService.class);
        students = mock(StudentProfileRepository.class);
        Institution institution = mock(Institution.class);
        when(institution.getInstitutionCode()).thenReturn("ABC");
        when(institutions.findByIdTenantIdAndIdInstitutionId(tenantId, institutionId))
                .thenReturn(Optional.of(institution));
        service = new InstitutionIdFormatService(jdbc, institutions, permissions, audit, students,
                mock(StaffProfileRepository.class));
    }

    private void inUse(boolean value) {
        when(jdbc.queryForObject(contains("institution_code_format_locked"), eq(Boolean.class), any(Object[].class)))
                .thenReturn(value);
    }

    private void currentPattern(String table, String pattern) {
        doReturn(pattern).when(jdbc).query(contains("SELECT pattern FROM " + table), any(ResultSetExtractor.class),
                any(Object[].class));
    }

    @Test
    void changingAStaffStyleInUseWithoutAReasonIsRefusedOnTheReasonField() {
        inUse(true);
        currentPattern("app.staff_code_sequence", "{INST}-ST-{YY}-{SEQ:4}");

        assertThatThrownBy(() -> service.setStaffFormat(actor, institutionId, "{INST}-EMP-{SEQ:4}", "  "))
                .isInstanceOf(BusinessRuleViolationException.class)
                .satisfies(ex -> {
                    BusinessRuleViolationException rule = (BusinessRuleViolationException) ex;
                    assertThat(rule.getErrorCode()).isEqualTo("ID_FORMAT_REASON_REQUIRED");
                    assertThat(rule.getFieldName()).isEqualTo("reason");
                })
                .hasMessageContaining("Existing IDs stay the same");
        verify(jdbc, never()).update(contains("app.staff_code_sequence"), any(Object[].class));
        verifyNoInteractions(audit);
    }

    @Test
    void aReasonShorterThanFiveCharactersIsRefused() {
        inUse(true);
        currentPattern("app.staff_code_sequence", "{INST}-ST-{YY}-{SEQ:4}");

        assertThatThrownBy(() -> service.setStaffFormat(actor, institutionId, "{INST}-EMP-{SEQ:4}", "abc"))
                .hasMessageContaining("5 to 500 characters");
    }

    @Test
    void changingAStaffStyleInUseWithAReasonSavesItAuditsTheReasonAndNeverTouchesExistingIds() {
        inUse(true);
        currentPattern("app.staff_code_sequence", "{INST}-ST-{YY}-{SEQ:4}");

        service.setStaffFormat(actor, institutionId, "{INST}-EMP-{SEQ:4}", "  New HR numbering policy  ");

        // Saved as the pattern for new staff (no existing row in the mock, so it is inserted)...
        verify(jdbc).update(contains("INSERT INTO app.staff_code_sequence"), any(Object[].class));
        // ...and existing people keep their IDs: the profile tables are never written.
        verify(jdbc, never()).update(contains("app.staff_profile"), any(Object[].class));
        verify(jdbc, never()).update(contains("app.student_profile"), any(Object[].class));
        // The counter is kept (only "CREATE SEQUENCE IF NOT EXISTS" via ensure_...), never reset.
        verify(jdbc, never()).update(contains("last_value=0"), any(Object[].class));
        verify(jdbc, never()).update(contains("setval"), any(Object[].class));

        ArgumentCaptor<AuditEntry> entry = ArgumentCaptor.forClass(AuditEntry.class);
        verify(audit).record(entry.capture());
        assertThat(entry.getValue().actionCode()).isEqualTo("STAFF_RECORD_MANAGE");
        assertThat(entry.getValue().newValues())
                .containsEntry("staff_id_format", "{INST}-EMP-{SEQ:4}")
                .containsEntry("reason", "New HR numbering policy")
                .containsEntry("applies_to", "NEW_IDS_ONLY");
    }

    @Test
    void noReasonIsNeededWhileTheStyleIsNotYetInUse() {
        inUse(false);
        currentPattern("app.staff_code_sequence", "{INST}-ST-{YY}-{SEQ:4}");

        service.setStaffFormat(actor, institutionId, "{INST}-EMP-{SEQ:4}", null);

        ArgumentCaptor<AuditEntry> entry = ArgumentCaptor.forClass(AuditEntry.class);
        verify(audit).record(entry.capture());
        assertThat(entry.getValue().newValues()).doesNotContainKey("reason");
    }

    @Test
    void savingTheSameInUseStyleAgainNeedsNoReason() {
        inUse(true);
        currentPattern("app.staff_code_sequence", "{INST}-ST-{YY}-{SEQ:4}");

        service.setStaffFormat(actor, institutionId, "{inst}-st-{yy}-{seq:4}", null);

        verify(audit).record(any(AuditEntry.class));
    }

    @Test
    void schoolAdminSetsTheStudentStyleThroughStudentRecordEdit() {
        inUse(true);
        currentPattern("app.student_code_sequence", "{INST}-{YYYY}-{SEQ:4}");

        service.setStudentFormat(actor, institutionId, "{INST}-S-{YY}-{SEQ:5}", "Board asked for shorter IDs");

        // Authorized for the write, and again by the read-back (getStudentFormat) that returns the result.
        verify(permissions, atLeastOnce()).authorize(eq(actor), eq("STUDENT_RECORD_EDIT"), any(), any());
        verify(jdbc).update(contains("INSERT INTO app.student_code_sequence"), any(Object[].class));
        verify(jdbc, never()).update(contains("app.student_profile"), any(Object[].class));
        ArgumentCaptor<AuditEntry> entry = ArgumentCaptor.forClass(AuditEntry.class);
        verify(audit).record(entry.capture());
        assertThat(entry.getValue().actionCode()).isEqualTo("STUDENT_RECORD_EDIT");
        assertThat(entry.getValue().newValues()).containsEntry("reason", "Board asked for shorter IDs");
    }

    @Test
    void studentStyleInUseWithoutAReasonIsRefused() {
        inUse(true);
        currentPattern("app.student_code_sequence", "{INST}-{YYYY}-{SEQ:4}");

        assertThatThrownBy(() -> service.setStudentFormat(actor, institutionId, "{INST}-S-{YY}-{SEQ:5}", null))
                .hasMessageContaining("The Student ID style is already in use");
        verifyNoInteractions(audit);
    }

    @Test
    void studentStyleCannotBeCleared() {
        assertThatThrownBy(() -> service.setStudentFormat(actor, institutionId, " ", null))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("Enter a Student ID style");
    }

    @Test
    void someoneWithoutStudentRecordEditCannotReadOrChangeTheStudentStyle() {
        doThrow(new UnauthorizedException("Not allowed")).when(permissions)
                .authorize(eq(actor), eq("STUDENT_RECORD_EDIT"), any(), any());

        assertThatThrownBy(() -> service.getStudentFormat(actor, institutionId))
                .isInstanceOf(UnauthorizedException.class);
        assertThatThrownBy(() -> service.setStudentFormat(actor, institutionId, "{INST}-S-{SEQ:4}", "reason text"))
                .isInstanceOf(UnauthorizedException.class);
        verifyNoInteractions(jdbc, audit);
    }

    @Test
    void theInstitutionWideSaveAlsoNeedsAReasonForAnInUseStudentStyle() {
        inUse(true);
        currentPattern("app.student_code_sequence", "{INST}-{YYYY}-{SEQ:4}");

        assertThatThrownBy(() -> service.set(actor, institutionId,
                new InstitutionIdFormatsRequest("{INST}-S-{YY}-{SEQ:5}", null)))
                .hasMessageContaining("already in use");
    }

    @Test
    void afterAStyleChangeTheNextCodeContinuesTheCounterAndSkipsAnyCodeAlreadyIssued() {
        currentPattern("app.student_code_sequence", "{INST}-S-{SEQ:4}");
        when(jdbc.queryForObject(contains("next_institution_code_value"), eq(Long.class), any(Object[].class)))
                .thenReturn(7L, 8L);
        when(students.existsByTenantIdAndStudentCode(eq(tenantId), anyString())).thenAnswer(inv ->
                "ABC-S-0007".equals(inv.getArgument(1)));

        assertThat(service.nextStudentCode(tenantId, institutionId, 2026)).isEqualTo("ABC-S-0008");
    }
}
