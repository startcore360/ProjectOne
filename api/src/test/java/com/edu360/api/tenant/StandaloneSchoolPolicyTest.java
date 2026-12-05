package com.edu360.api.tenant;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;

class StandaloneSchoolPolicyTest {

    private final TenantRepository repository = mock(TenantRepository.class);
    private final StandaloneSchoolPolicy policy = new StandaloneSchoolPolicy(repository);

    private void tenantOfType(UUID id, String type) {
        Tenant tenant = new Tenant();
        tenant.setTenantId(id);
        tenant.setTenantType(type);
        when(repository.findById(id)).thenReturn(Optional.of(tenant));
    }

    @Test
    void standaloneSchoolIsRecognised() {
        UUID id = UUID.randomUUID();
        tenantOfType(id, "STANDALONE_SCHOOL");
        assertTrue(policy.isStandaloneSchool(id));
    }

    @Test
    void otherTenantKindsKeepTheOldBehaviour() {
        for (String type : new String[] {"STANDALONE_COLLEGE", "UNIVERSITY_GROUP", "", "standalone_school"}) {
            UUID id = UUID.randomUUID();
            tenantOfType(id, type);
            assertFalse(policy.isStandaloneSchool(id), type);
        }
    }

    @Test
    void unknownOrMissingTenantFailsClosed() {
        UUID id = UUID.randomUUID();
        when(repository.findById(id)).thenReturn(Optional.empty());
        assertFalse(policy.isStandaloneSchool(id));
        assertFalse(policy.isStandaloneSchool(null));
    }
}
