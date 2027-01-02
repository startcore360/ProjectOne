package com.edu360.api.lifecycle;

import org.junit.jupiter.api.Test;

/** C11 API-level lifecycle acceptance journey for a standalone college tenant. */
class CollegeLifecycleIT {
    @Test
    void platformOwnerToWorkingCollegeLifecycle() throws Exception {
        LifecycleApiScenario.runCollege();
    }
}
