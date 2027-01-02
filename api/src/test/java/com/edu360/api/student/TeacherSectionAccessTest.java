package com.edu360.api.student;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import com.edu360.api.exception.UnauthorizedException;
import com.edu360.api.rbac.ScopeType;
import com.edu360.api.tenant.TenantContext;

/** R-12: only teacher roles are limited; the limit is the sections and groups they teach. */
class TeacherSectionAccessTest {
    private final UUID tenant = UUID.randomUUID(), user = UUID.randomUUID();
    private final UUID sectionA = UUID.randomUUID(), sectionB = UUID.randomUUID();

    @AfterEach void clear() { TenantContext.clear(); }

    private void role(String code) {
        TenantContext.set(tenant, null, null, "LIST", Set.of(UUID.randomUUID()), code, ScopeType.INSTITUTION);
    }

    private static class Fake extends TeacherSectionAccess {
        final Set<UUID> classSections, teaching;
        Fake(Set<UUID> classSections, Set<UUID> teaching) { super(null); this.classSections = classSections; this.teaching = teaching; }
        @Override public Set<UUID> classTeacherSections(UUID t, UUID u) { return classSections; }
        @Override public Set<UUID> teachingSections(UUID t, UUID u) { return teaching; }
        @Override public Set<UUID> teachingGroups(UUID t, UUID u) { return Set.of(); }
    }

    @Test
    void onlyTeacherRolesAreRestricted() {
        for (String code : new String[] {"CLASS_TEACHER", "SUBJECT_TEACHER", "PROFESSOR", "ASSOCIATE_PROFESSOR", "ASSISTANT_PROFESSOR"})
            assertTrue(TeacherSectionAccess.isRestricted(code), code);
        for (String code : new String[] {"SCHOOL_PRINCIPAL", "SCHOOL_ADMIN", "HR_MANAGER", "SCHOOL_ACCOUNTANT", "SCHOOL_OFFICE_STAFF", "HEAD_OF_DEPARTMENT", null})
            assertFalse(TeacherSectionAccess.isRestricted(code), String.valueOf(code));
    }

    @Test
    void classTeacherSeesOwnSectionFullAndOtherSectionNotAtAll() {
        role("CLASS_TEACHER");
        TeacherSectionAccess access = new Fake(Set.of(sectionA), Set.of());
        assertEquals(TeacherSectionAccess.Level.FULL, access.sectionLevel(tenant, user, sectionA));
        assertEquals(TeacherSectionAccess.Level.NONE, access.sectionLevel(tenant, user, sectionB));
        assertThrows(UnauthorizedException.class, () -> access.requireSection(tenant, user, sectionB));
    }

    @Test
    void subjectTeacherGetsBasicOnTaughtSectionOnly() {
        role("SUBJECT_TEACHER");
        TeacherSectionAccess access = new Fake(Set.of(sectionA), Set.of(sectionB));
        assertEquals(TeacherSectionAccess.Level.BASIC, access.sectionLevel(tenant, user, sectionB));
        assertEquals(TeacherSectionAccess.Level.NONE, access.sectionLevel(tenant, user, sectionA));
    }

    @Test
    void principalIsNeverLimited() {
        role("SCHOOL_PRINCIPAL");
        TeacherSectionAccess access = new Fake(Set.of(), Set.of());
        assertEquals(TeacherSectionAccess.Level.FULL, access.sectionLevel(tenant, user, sectionB));
        access.requireSection(tenant, user, sectionB);
    }
}
