package com.edu360.api.selfservice;

import java.util.UUID;
import java.util.Map;

import com.fasterxml.jackson.annotation.JsonInclude;

import org.springframework.http.ResponseEntity;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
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
 * Authenticated tenant dashboard endpoint. Counts are omitted for institution LIST scopes; all
 * scoped metric reads are constrained by the current tenant and institution database policies.
 */
@RestController
@RequestMapping({"/v1/tenants/{tenantId}/dashboard", "/api/tenants/{tenantId}/dashboard"})
@Tag(name = "Dashboard", description = "Role- and institution-scoped dashboard metrics for the signed-in user")
public class DashboardSummaryController {
    private static final Logger log = LoggerFactory.getLogger(DashboardSummaryController.class);

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record DashboardSummary(Long activeUsers, Long activeSections, Long totalStudents, Long totalStaff,
            OwnerSummaryService.Money money, java.util.List<OwnerSummaryService.SetupStep> setup,
            Map<String, OwnerSummaryService.MetricResult> metrics, UUID institutionId, String institutionScope) {
        public DashboardSummary(Long activeUsers, Long activeSections) {
            this(activeUsers, activeSections, null, null, null, null, null, null, null);
        }
        public DashboardSummary(Long activeUsers, Long activeSections, Long totalStudents, Long totalStaff,
                OwnerSummaryService.Money money, java.util.List<OwnerSummaryService.SetupStep> setup) {
            this(activeUsers, activeSections, totalStudents, totalStaff, money, setup, null, null, null);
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
        boolean tenantWide = "ALL".equals(TenantContext.currentInstitutionScope());
        Long activeUsers = null;
        Long activeSections = null;
        if (tenantWide) {
            try { activeUsers = userAccountService.currentUserLimit(tenantId).active(); }
            catch (RuntimeException ex) { log.warn("Dashboard active-user count unavailable: {}", ex.getMessage()); }
            try { activeSections = sectionRepository.countByTenantIdAndStatus(tenantId, "ACTIVE"); }
            catch (RuntimeException ex) { log.warn("Dashboard active-section count unavailable: {}", ex.getMessage()); }
        }
        if (ownerSummary == null) {
            return ResponseEntity.ok(new DashboardSummary(activeUsers, activeSections));
        }
        OwnerSummaryService.Extras extras = ownerSummary.compute(tenantId, principal, activeSections);
        UUID institutionId = ownerSummary == null ? null : ownerSummary.scopedInstitutionId(tenantId);
        String institutionScope = TenantContext.currentInstitutionScope();
        return ResponseEntity.ok(new DashboardSummary(activeUsers, activeSections,
                extras.totalStudents(), extras.totalStaff(), extras.money(), extras.setup(), extras.metrics(), institutionId, institutionScope));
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
