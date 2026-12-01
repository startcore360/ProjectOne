package com.edu360.api.academic.service;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Test;

class AttendanceMessagePortTest {

    @Test
    void noOpDefaultAllowsAttendanceWithoutAConfiguredMessagingProvider() {
        assertThatCode(() -> AttendanceMessagePort.NO_OP.attendanceRecorded(
                UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), List.of(UUID.randomUUID())))
                .doesNotThrowAnyException();
    }

    @Test
    void portCarriesOnlyTenantSessionAndEnrollmentReferencesToTheAdapter() {
        record Event(UUID tenant, UUID institution, UUID session, List<UUID> enrollments) {}
        AtomicReference<Event> delivered = new AtomicReference<>();
        UUID tenant = UUID.randomUUID();
        UUID institution = UUID.randomUUID();
        UUID session = UUID.randomUUID();
        List<UUID> enrollments = List.of(UUID.randomUUID(), UUID.randomUUID());

        AttendanceMessagePort port = (t, i, s, ids) -> delivered.set(new Event(t, i, s, ids));
        port.attendanceRecorded(tenant, institution, session, enrollments);

        assertThat(delivered.get()).isEqualTo(new Event(tenant, institution, session, enrollments));
    }
}
