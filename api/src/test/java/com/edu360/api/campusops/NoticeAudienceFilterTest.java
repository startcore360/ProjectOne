package com.edu360.api.campusops;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.edu360.api.identity.UserType;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** FN-48: the shared notice audience rule, checked on its SQL text and parameters (no app.* tables under H2). */
class NoticeAudienceFilterTest {

    private static long marks(String sql) {
        return sql.chars().filter(c -> c == '?').count();
    }

    @Test
    void guardianSeesInstitutionParentsAndOnlyGroupsOfActivelyLinkedChildren() {
        UUID user = UUID.randomUUID();
        NoticeAudienceFilter.Clause c = NoticeAudienceFilter.forViewer(UserType.GUARDIAN, user);

        assertThat(c.sql()).startsWith("AND (");
        assertThat(c.sql()).contains("n.audience_kind IN ('INSTITUTION','PARENTS')",
                "gl.status='ACTIVE'", "gp.user_account_id=?", "sp.institution_id=n.institution_id",
                "se.outcome='IN_PROGRESS'", "sec.class_id=n.audience_id", "sec.section_id=n.audience_id",
                "sem.semester_id=n.audience_id", "pr.program_id=n.audience_id", "pr.department_id=n.audience_id");
        // A parent never matches a STAFF notice.
        assertThat(c.sql()).doesNotContain("'STAFF'");
        assertThat(c.params()).containsExactly(user);
        assertThat(marks(c.sql())).isEqualTo(c.params().size());
    }

    @Test
    void studentIsNotFlaggedAsStaffSoStaffOnlyNoticesAreHidden() {
        UUID user = UUID.randomUUID();
        NoticeAudienceFilter.Clause c = NoticeAudienceFilter.forViewer(UserType.STUDENT, user);

        assertThat(c.sql()).contains("n.audience_kind='INSTITUTION'", "n.audience_kind='STAFF' AND ?='STAFF'",
                "sp.user_account_id=?", "sp.institution_id=n.institution_id", "se.outcome='IN_PROGRESS'",
                "st.user_account_id=?", "sa.status='ACTIVE'", "n.audience_kind='DEPARTMENT' AND sa.department_id=n.audience_id");
        assertThat(c.sql()).doesNotContain("'PARENTS'");
        assertThat(c.params()).containsExactly("STUDENT", user, user);
        assertThat(marks(c.sql())).isEqualTo(c.params().size());
    }

    @Test
    void staffAreFlaggedAsStaff() {
        UUID user = UUID.randomUUID();
        assertThat(NoticeAudienceFilter.forViewer(UserType.STAFF, user).params()).containsExactly("STAFF", user, user);
    }

    @Test
    void otherOrMissingUserTypesAreNeverFlaggedAsStaff() {
        UUID user = UUID.randomUUID();
        for (UserType type : new UserType[] {UserType.APPLICANT, UserType.GOVERNANCE, UserType.SYSTEM}) {
            assertThat(NoticeAudienceFilter.forViewer(type, user).params().get(0)).isNotEqualTo("STAFF");
        }
        NoticeAudienceFilter.Clause none = NoticeAudienceFilter.forViewer(null, user);
        assertThat(none.sql()).isEqualTo(NoticeAudienceFilter.MEMBER_SQL);
        assertThat(none.params()).containsExactly("", user, user);
    }

    @Test
    void aUserIdIsRequired() {
        assertThatThrownBy(() -> NoticeAudienceFilter.forViewer(UserType.STUDENT, null))
                .isInstanceOf(NullPointerException.class);
    }
}
