package com.edu360.api.tenant;

import java.util.UUID;

import org.springframework.stereotype.Component;

/**
 * WHAT: the one question every standalone-school approval rule asks first: "is this tenant a
 * STANDALONE_SCHOOL?" (platform.tenant.tenant_type).
 *
 * WHY: the standalone-school approval hierarchy (Principal, Vice Principal, Management and
 * Governing Body Approver chains) must not change what colleges, universities and
 * university-group schools get. Every new rule is behind this check, so those tenants keep the
 * existing code path exactly as it was.
 *
 * HOW: reads the tenant row through {@link TenantRepository}. TenantContext does not carry the
 * tenant type. An unknown tenant, or a missing tenant type, is NOT a standalone school (fail
 * closed toward the old behaviour).
 */
@Component
public class StandaloneSchoolPolicy {

    public static final String STANDALONE_SCHOOL = "STANDALONE_SCHOOL";

    private final TenantRepository tenantRepository;

    public StandaloneSchoolPolicy(TenantRepository tenantRepository) {
        this.tenantRepository = tenantRepository;
    }

    public boolean isStandaloneSchool(UUID tenantId) {
        if (tenantId == null) {
            return false;
        }
        return tenantRepository.findById(tenantId)
                .map(Tenant::getTenantType)
                .map(STANDALONE_SCHOOL::equals)
                .orElse(false);
    }
}
