package com.edu360.api.tenant;

import java.util.UUID;

import org.springframework.stereotype.Component;

/**
 * WHAT: the one question every standalone-college approval rule asks first: "is this tenant a
 * STANDALONE_COLLEGE?" (platform.tenant.tenant_type). The college twin of {@link StandaloneSchoolPolicy}.
 *
 * WHY: the standalone-college approval ladder (Principal (College), Vice Principal (College), Management and
 * Governing Body Approver, decision TPA-16) must not change what standalone schools, universities and
 * university-group colleges get. Every college rule is behind this check.
 *
 * HOW: reads the tenant row through {@link TenantRepository}; TenantContext does not carry the tenant type.
 * An unknown tenant, or a missing tenant type, is NOT a standalone college (fail closed toward the old path).
 */
@Component
public class StandaloneCollegePolicy {

    public static final String STANDALONE_COLLEGE = "STANDALONE_COLLEGE";

    private final TenantRepository tenantRepository;

    public StandaloneCollegePolicy(TenantRepository tenantRepository) {
        this.tenantRepository = tenantRepository;
    }

    public boolean isStandaloneCollege(UUID tenantId) {
        if (tenantId == null) {
            return false;
        }
        return tenantRepository.findById(tenantId)
                .map(Tenant::getTenantType)
                .map(STANDALONE_COLLEGE::equals)
                .orElse(false);
    }
}
