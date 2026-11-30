package com.edu360.api.academic.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.UUID;

import org.junit.jupiter.api.Test;

class TimetableServiceTeacherFilterTest {

    @Test
    void ignoresBrowserTeacherFilterForEveryTeachingRole() {
        UUID forgedTeacherId = UUID.randomUUID();
        for (String role : new String[] {
                "CLASS_TEACHER", "SUBJECT_TEACHER", "PROFESSOR",
                "ASSOCIATE_PROFESSOR", "ASSISTANT_PROFESSOR" }) {
            assertNull(TimetableService.teacherFilterForRole(role, forgedTeacherId), role);
        }
    }

    @Test
    void retainsTeacherFilterForNonTeachingAdministrativeViews() {
        UUID requestedTeacherId = UUID.randomUUID();
        assertEquals(requestedTeacherId,
                TimetableService.teacherFilterForRole("SCHOOL_ADMIN", requestedTeacherId));
    }
}
