package com.edu360.api.tenant;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;

class StandaloneCollegePolicyTest {

    private final TenantRepository repository = mock(TenantRepository.class);
    private final StandaloneCollegePolicy policy = new StandaloneCollegePolicy(repository);

    private void tenantOfType(UUID id, String type) {
        Tenant tenant = new Tenant();
        tenant.setTenantId(id);
        tenant.setTenantType(type);
        when(repository.findById(id)).thenReturn(Optional.of(tenant));
    }

    @Test
    void standaloneCollegeIsRecognised() {
        UUID id = UUID.randomUUID();
        tenantOfType(id, "STANDALONE_COLLEGE");
        assertTrue(policy.isStandaloneCollege(id));
    }

    @Test
    void otherTenantKindsKeepTheOldBehaviour() {
        for (String type : new String[] {"STANDALONE_SCHOOL", "UNIVERSITY_GROUP", "", "standalone_college"}) {
            UUID id = UUID.randomUUID();
            tenantOfType(id, type);
            assertFalse(policy.isStandaloneCollege(id), type);
        }
    }

    @Test
    void unknownOrMissingTenantFailsClosed() {
        UUID id = UUID.randomUUID();
        when(repository.findById(id)).thenReturn(Optional.empty());
        assertFalse(policy.isStandaloneCollege(id));
        assertFalse(policy.isStandaloneCollege(null));
    }
}
