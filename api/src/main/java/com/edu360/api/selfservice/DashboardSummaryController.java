package com.edu360.api.selfservice;

import java.util.UUID;
import java.util.Map;

import com.fasterxml.jackson.annotation.JsonInclude;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.exception.UnauthorizedException;
import com.edu360.api.identity.UserAccountService;
import com.edu360.api.institution.SectionRepository;
import com.edu360.api.tenant.TenantContext;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;

/**
 * Tenant-wide counts for the signed-in user's own role dashboard (RoleWorkspace.tsx) - the same
 * two aggregates already computed elsewhere (TenantUserLimitController's active-user count,
 * SectionRepository's section rows), read together in one call. No RBAC action gate, same as
 * TenantUserLimitController: these are non-sensitive aggregate counts of the caller's own tenant,
 * not a record list.
 *
 * Tenant-wide, not institution-scoped: correct for a single-institution (School/College) tenant,
 * where the whole tenant is the one institution; would over-count for a UNIVERSITY_GROUP tenant
 * with several institutions. True per-institution scoping needs real institution_ids in the RLS
 * GUCs, which nothing in production code passes yet (see TenantUserLookup's own comment) - left
 * for that broader fix rather than solved here.
 */
@RestController
@RequestMapping({"/v1/tenants/{tenantId}/dashboard", "/api/tenants/{tenantId}/dashboard"})
@Tag(name = "Dashboard", description = "Tenant-wide counts for the signed-in user's own dashboard")
public class DashboardSummaryController {

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record DashboardSummary(Long activeUsers, Long activeSections, Long totalStudents, Long totalStaff,
            OwnerSummaryService.Money money, java.util.List<OwnerSummaryService.SetupStep> setup,
            Map<String, OwnerSummaryService.MetricResult> metrics) {
        public DashboardSummary(long activeUsers, long activeSections) {
            this(activeUsers, activeSections, null, null, null, null, null);
        }
        public DashboardSummary(long activeUsers, long activeSections, Long totalStudents, Long totalStaff,
                OwnerSummaryService.Money money, java.util.List<OwnerSummaryService.SetupStep> setup) {
            this(activeUsers, activeSections, totalStudents, totalStaff, money, setup, null);
        }
    }

    private final UserAccountService userAccountService;
    private final SectionRepository sectionRepository;
    private final OwnerSummaryService ownerSummary;

    public DashboardSummaryController(UserAccountService userAccountService, SectionRepository sectionRepository) {
        this(userAccountService, sectionRepository, null);
    }

    @org.springframework.beans.factory.annotation.Autowired
    public DashboardSummaryController(UserAccountService userAccountService, SectionRepository sectionRepository,
            OwnerSummaryService ownerSummary) {
        this.userAccountService = userAccountService;
        this.sectionRepository = sectionRepository;
        this.ownerSummary = ownerSummary;
    }

    @GetMapping("/summary")
    @Operation(summary = "Counts for the tenant dashboard. Money and the setup guide are included only for callers allowed to see them.")
    public ResponseEntity<DashboardSummary> summary(@PathVariable UUID tenantId, Authentication authentication) {
        if (authentication == null || !(authentication.getPrincipal() instanceof TenantPrincipal principal)
                || !tenantId.equals(principal.tenantId())) {
            throw new UnauthorizedException("The dashboard summary is available only to signed-in users of this tenant.");
        }
        boolean institutionScoped = "LIST".equals(TenantContext.currentInstitutionScope());
        Long activeUsers = institutionScoped ? null : userAccountService.currentUserLimit(tenantId).active();
        Long activeSections = institutionScoped ? null : sectionRepository.countByTenantIdAndStatus(tenantId, "ACTIVE");
        if (ownerSummary == null) {
            return ResponseEntity.ok(new DashboardSummary(activeUsers, activeSections));
        }
        OwnerSummaryService.Extras extras = ownerSummary.compute(tenantId, principal, activeSections);
        return ResponseEntity.ok(new DashboardSummary(activeUsers, activeSections,
                extras.totalStudents(), extras.totalStaff(), extras.money(), extras.setup(), extras.metrics()));
    }

    @GetMapping("/metrics/{metricKey}")
    @Operation(summary = "Refresh one independently loaded dashboard metric")
    public ResponseEntity<OwnerSummaryService.MetricResult> metric(@PathVariable UUID tenantId,
            @PathVariable String metricKey, Authentication authentication) {
        if (authentication == null || !(authentication.getPrincipal() instanceof TenantPrincipal principal)
                || !tenantId.equals(principal.tenantId())) {
            throw new UnauthorizedException("The dashboard metric is available only to signed-in users of this tenant.");
        }
        if (ownerSummary == null) return ResponseEntity.ok(OwnerSummaryService.MetricResult.error());
        return ResponseEntity.ok(ownerSummary.computeMetric(tenantId, principal, metricKey));
    }
}
