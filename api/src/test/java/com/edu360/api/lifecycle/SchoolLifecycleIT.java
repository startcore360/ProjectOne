package com.edu360.api.lifecycle;

import org.junit.jupiter.api.Test;

/** C11 API-level lifecycle acceptance journey for a standalone school tenant. */
class SchoolLifecycleIT {
    @Test
    void platformOwnerToWorkingSchoolLifecycle() throws Exception {
        LifecycleApiScenario.runSchool();
    }
}
