package com.edu360.api.document;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.ResultSetExtractor;

import com.edu360.api.audit.AuditLogService;
import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.document.design.DocumentDataReader;
import com.edu360.api.document.design.DocumentPrinter;
import com.edu360.api.document.service.IdCardService;
import com.edu360.api.exception.BusinessRuleViolationException;
import com.edu360.api.identity.UserType;
import com.edu360.api.rbac.PermissionEvaluatorService;
import com.edu360.api.rbac.RbacScope;

/**
 * User request 22 Dec 2026 (sql/154): an identity card identifies a person, so a student with no sign-in
 * account can be issued one; "one active card" is checked per student profile, not per account.
 */
class IdCardWithoutSignInTest {

    private final UUID tenant = UUID.randomUUID();
    private final UUID institution = UUID.randomUUID();
    private final UUID actor = UUID.randomUUID();
    private final UUID student = UUID.randomUUID();
    private final UUID template = UUID.randomUUID();

    @SuppressWarnings("unchecked")
    private JdbcTemplate jdbc(int activeCards) {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        when(jdbc.query(anyString(), any(ResultSetExtractor.class), any(Object[].class))).thenAnswer(invocation -> {
            String sql = invocation.getArgument(0);
            ResultSetExtractor<Object> extractor = invocation.getArgument(1);
            return extractor.extractData(resultFor(sql, activeCards));
        });
        return jdbc;
    }

    private ResultSet resultFor(String sql, int activeCards) throws SQLException {
        ResultSet rs = mock(ResultSet.class);
        when(rs.next()).thenReturn(true);
        if (sql.contains("FROM app.student_profile")) {
            when(rs.getObject(1, UUID.class)).thenReturn(null); // no sign-in account
            when(rs.getObject(2, UUID.class)).thenReturn(institution);
            when(rs.getObject(3, UUID.class)).thenReturn(student);
            when(rs.getString(4)).thenReturn("Aarav");
            when(rs.getString(5)).thenReturn("STU-001");
        } else if (sql.contains("FROM app.id_card_template")) {
            when(rs.getObject(1, UUID.class)).thenReturn(template);
            when(rs.getObject(2, UUID.class)).thenReturn(institution);
            when(rs.getString(3)).thenReturn("QA Standard Card");
            when(rs.getString(4)).thenReturn("PORTRAIT");
            when(rs.getString(6)).thenReturn("{}");
            when(rs.getString(7)).thenReturn("ACTIVE");
            when(rs.getInt(8)).thenReturn(1);
        } else if (sql.contains("count(*) FROM app.id_card_issuance")) {
            when(rs.getInt(1)).thenReturn(activeCards);
        } else {
            when(rs.getString(1)).thenReturn("Claude Institution");
        }
        return rs;
    }

    private IdCardService service(JdbcTemplate jdbc) {
        PermissionEvaluatorService permissions = mock(PermissionEvaluatorService.class);
        when(permissions.targetScope(any(), eq(institution), isNull())).thenReturn(RbacScope.institution(institution));
        return new IdCardService(jdbc, permissions, mock(AuditLogService.class), new DocumentPrinter(),
                mock(DocumentDataReader.class), "a".repeat(40));
    }

    private final TenantPrincipal admin = new TenantPrincipal(tenant, actor, UserType.STAFF, "Admin", false);

    @Test
    void studentWithoutSignInAccountGetsACard() {
        JdbcTemplate jdbc = jdbc(0);

        IdCardService.Card card = service(jdbc).issue(admin, institution, "STUDENT", student, template, null, java.util.List.of(student));

        assertThat(card.userId()).isNull();
        assertThat(card.status()).isEqualTo("ACTIVE");
        verify(jdbc).update(contains("INSERT INTO app.id_card_issuance"), eq(tenant), any(), eq(institution),
                isNull(), eq(student), isNull(), eq(template), anyString(), any(), isNull(), anyString(),
                eq(actor), eq(actor));
        verify(jdbc).query(contains("student_profile_id=? OR staff_profile_id=?"), any(ResultSetExtractor.class),
                eq(tenant), eq(institution), eq(student), isNull());
    }

    @Test
    void aCardWithoutAPhotoNeedsAYes() {
        JdbcTemplate jdbc = jdbc(0);
        for (java.util.List<UUID> accepted : java.util.Arrays.asList(null, java.util.List.<UUID>of(), java.util.List.of(UUID.randomUUID()))) {
            assertThatThrownBy(() -> service(jdbc).issue(admin, institution, "STUDENT", student, template, null, accepted))
                    .isInstanceOf(BusinessRuleViolationException.class).hasMessageContaining("1 person has no photo: Aarav");
        }
        verify(jdbc, never()).update(contains("INSERT INTO app.id_card_issuance"), any(Object[].class));
    }

    @Test
    void secondActiveCardForTheSameStudentIsRefused() {
        JdbcTemplate jdbc = jdbc(1);

        assertThatThrownBy(() -> service(jdbc).issue(admin, institution, "STUDENT", student, template, null, java.util.List.of(student)))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("already has an active identity card");
        verify(jdbc, never()).update(contains("INSERT INTO app.id_card_issuance"), any(Object[].class));
    }
}
