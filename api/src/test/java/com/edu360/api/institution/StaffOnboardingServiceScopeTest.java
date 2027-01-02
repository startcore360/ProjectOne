package com.edu360.api.institution;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

import com.edu360.api.exception.BusinessRuleViolationException;

/** R-9: a tenant-wide actor never gives a new staff member a tenant-wide scope. */
class StaffOnboardingServiceScopeTest {
    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    private final StaffOnboardingService service = new StaffOnboardingService(null, null, null, null, jdbc);
    private final UUID tenant = UUID.randomUUID();

    @SuppressWarnings("unchecked")
    private void institutions(UUID... ids) {
        when(jdbc.query(anyString(), any(RowMapper.class), eq(tenant))).thenReturn(List.of(ids));
    }

    @Test
    void onlyInstitutionIsUsedByDefault() {
        UUID only = UUID.randomUUID();
        institutions(only);
        assertEquals(only, service.resolveInstitution(tenant, null));
    }

    @Test
    void severalInstitutionsAndNoChoiceIsRefused() {
        institutions(UUID.randomUUID(), UUID.randomUUID());
        BusinessRuleViolationException ex = assertThrows(BusinessRuleViolationException.class,
                () -> service.resolveInstitution(tenant, null));
        assertEquals("INSTITUTION_REQUIRED", ex.getErrorCode());
    }

    @Test
    void namedInstitutionMustBelongToTheTenant() {
        UUID a = UUID.randomUUID(), b = UUID.randomUUID();
        institutions(a, b);
        assertEquals(b, service.resolveInstitution(tenant, b));
        assertThrows(BusinessRuleViolationException.class, () -> service.resolveInstitution(tenant, UUID.randomUUID()));
    }
}
