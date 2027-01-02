package com.edu360.api.platformops.report;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.edu360.api.config.PlatformPrincipal;
import com.edu360.api.exception.UnauthorizedException;
import com.edu360.api.platform.PlatformRole;
import com.edu360.api.platformops.PlatformPermissionService;
import com.edu360.api.platformops.billing.Invoice;
import com.edu360.api.platformops.billing.InvoiceRepository;
import com.edu360.api.platformops.support.SupportAccessGrantRepository;
import com.edu360.api.platformops.support.SupportTicket;
import com.edu360.api.platformops.support.SupportTicketRepository;
import com.edu360.api.tenant.TenantRepository;
import com.edu360.api.tenant.TenantState;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping({"/v1/platform", "/api/platform"})
@Tag(name = "Platform Reports", description = "Platform and tenant financial and operational summary reporting")
public class PlatformReportController {

    private final PlatformPermissionService permissionService;
    private final InvoiceRepository invoiceRepository;
    private final SupportTicketRepository ticketRepository;
    private final SupportAccessGrantRepository grantRepository;
    private final TenantRepository tenantRepository;

    @org.springframework.beans.factory.annotation.Autowired
    public PlatformReportController(
            PlatformPermissionService permissionService,
            @org.springframework.beans.factory.annotation.Autowired(required = false) InvoiceRepository invoiceRepository,
            @org.springframework.beans.factory.annotation.Autowired(required = false) SupportTicketRepository ticketRepository,
            @org.springframework.beans.factory.annotation.Autowired(required = false) SupportAccessGrantRepository grantRepository,
            @org.springframework.beans.factory.annotation.Autowired(required = false) TenantRepository tenantRepository
    ) {
        this.permissionService = permissionService;
        this.invoiceRepository = invoiceRepository;
        this.ticketRepository = ticketRepository;
        this.grantRepository = grantRepository;
        this.tenantRepository = tenantRepository;
    }

    public PlatformReportController(PlatformPermissionService permissionService) {
        this(permissionService, null, null, null, null);
    }

    public record PlatformReportResponse(
            String reportCode,
            String reportName,
            Instant generatedAt,
            String currency,
            Map<String, Object> metrics
    ) {}

    @GetMapping("/reports/{reportCode}")
    @Operation(summary = "Get platform-wide operational or financial report")
    public ResponseEntity<PlatformReportResponse> getReport(
            @PathVariable String reportCode,
            Authentication auth
    ) {
        PlatformPrincipal principal = requirePlatformPrincipal(auth);
        permissionService.authorize(principal, "PLATFORM_REPORTS_VIEW");
        boolean revenueReport = "REVENUE".equalsIgnoreCase(reportCode) || "BILLING_REVENUE".equalsIgnoreCase(reportCode);
        if (revenueReport && principal.platformRole() != PlatformRole.BILLING_MANAGER
                && principal.platformRole() != PlatformRole.PRODUCT_OWNER) {
            throw new UnauthorizedException("Revenue reports are restricted to Billing Manager and Product Owner.");
        }

        Map<String, Object> metrics = new HashMap<>();
        if (principal.platformRole() == PlatformRole.BILLING_MANAGER) {
            if (invoiceRepository != null) {
                List<Invoice> paidInvoices = invoiceRepository.findByStatus("PAID");
                // L-06: year to date means paid since 1 January of this year (UTC), not every invoice ever paid.
                Instant startOfYear = LocalDate.now(ZoneOffset.UTC).withDayOfYear(1).atStartOfDay().toInstant(ZoneOffset.UTC);
                BigDecimal totalRevenueYtd = paidInvoices.stream()
                        .filter(i -> i.getPaidAt() != null && !i.getPaidAt().isBefore(startOfYear))
                        .map(Invoice::getTotalAmount)
                        .reduce(BigDecimal.ZERO, BigDecimal::add);

                Instant startOfMonth = LocalDate.now(ZoneOffset.UTC).withDayOfMonth(1).atStartOfDay().toInstant(ZoneOffset.UTC);
                BigDecimal totalCollectionsThisMonth = paidInvoices.stream()
                        .filter(i -> i.getPaidAt() != null && !i.getPaidAt().isBefore(startOfMonth))
                        .map(Invoice::getTotalAmount)
                        .reduce(BigDecimal.ZERO, BigDecimal::add);

                List<Invoice> outstanding = invoiceRepository.findByStatusIn(List.of("SENT", "OVERDUE"));
                BigDecimal outstandingAmount = outstanding.stream()
                        .map(Invoice::getTotalAmount)
                        .reduce(BigDecimal.ZERO, BigDecimal::add);

                metrics.put("totalRevenueYtd", totalRevenueYtd);
                metrics.put("totalCollectionsThisMonth", totalCollectionsThisMonth);
                metrics.put("outstandingInvoicesCount", outstanding.size());
                metrics.put("outstandingAmount", outstandingAmount);
            } else {
                metrics.put("totalRevenueYtd", BigDecimal.ZERO);
                metrics.put("totalCollectionsThisMonth", BigDecimal.ZERO);
                metrics.put("outstandingInvoicesCount", 0);
                metrics.put("outstandingAmount", BigDecimal.ZERO);
            }
        } else if (principal.platformRole() == PlatformRole.SUPPORT_MANAGER) {
            long openCount = 0;
            int activeGrants = 0;
            if (ticketRepository != null) {
                List<SupportTicket> allTickets = ticketRepository.findAllByOrderByCreatedAtDesc();
                openCount = allTickets.stream()
                        .filter(t -> !"CLOSED".equals(t.getStatus()) && !"RESOLVED".equals(t.getStatus()))
                        .count();
            }
            if (grantRepository != null) {
                activeGrants = grantRepository.findByExpiresAtAfterAndWithdrawnAtIsNull(Instant.now()).size();
            }

            metrics.put("openTicketsCount", (int) openCount);
            // L-06: figures that are not measured are reported as null, never as a made-up 0 or 100.
            metrics.put("avgResolutionHours", averageResolutionHours());
            metrics.put("activeSupportSessions", activeGrants);
            metrics.put("slaCompliancePercent", null);
            metrics.put("slaNote", "Not measured: there is no SLA in version 1.");
        } else {
            long activeTenants = (tenantRepository != null) ? tenantRepository.countByState(TenantState.ACTIVE) : 0;
            long totalTenants = (tenantRepository != null) ? tenantRepository.count() : 0;
            metrics.put("activeTenants", (int) activeTenants);
            metrics.put("totalTenants", (int) totalTenants);
            metrics.put("storageUsedGb", null);
            metrics.put("apiRequestsToday", null);
            metrics.put("usageNote", "Storage and API request totals are not measured yet.");
        }

        if (revenueReport) {
            if (principal.platformRole() == PlatformRole.PRODUCT_OWNER) {
                List<Invoice> paidInvoices = invoiceRepository != null
                        ? invoiceRepository.findByStatus("PAID") : List.of();
                Instant startOfYear = LocalDate.now(ZoneOffset.UTC).withDayOfYear(1)
                        .atStartOfDay().toInstant(ZoneOffset.UTC);
                BigDecimal totalRevenueYtd = paidInvoices.stream()
                        .filter(i -> i.getPaidAt() != null && !i.getPaidAt().isBefore(startOfYear))
                        .map(Invoice::getTotalAmount)
                        .reduce(BigDecimal.ZERO, BigDecimal::add);
                Instant startOfMonth = LocalDate.now(ZoneOffset.UTC).withDayOfMonth(1)
                        .atStartOfDay().toInstant(ZoneOffset.UTC);
                BigDecimal totalCollectionsThisMonth = paidInvoices.stream()
                        .filter(i -> i.getPaidAt() != null && !i.getPaidAt().isBefore(startOfMonth))
                        .map(Invoice::getTotalAmount)
                        .reduce(BigDecimal.ZERO, BigDecimal::add);
                metrics.put("totalRevenueYtd", totalRevenueYtd);
                metrics.put("totalCollectionsThisMonth", totalCollectionsThisMonth);
                // Unpaid invoices: every Sent invoice (overdue ones are Sent past their due date).
                List<Invoice> unpaid = invoiceRepository != null
                        ? invoiceRepository.findByStatusIn(List.of("SENT", "OVERDUE")) : List.of();
                metrics.put("outstandingInvoicesCount", unpaid.size());
                metrics.put("outstandingAmount", unpaid.stream()
                        .map(i -> i.getTotalAmount() == null ? BigDecimal.ZERO : i.getTotalAmount())
                        .reduce(BigDecimal.ZERO, BigDecimal::add));
            }
            addRevenueMetrics(metrics);
        }

        return ResponseEntity.ok(new PlatformReportResponse(
                reportCode,
                "Platform Report: " + reportCode,
                Instant.now(),
                "INR",
                metrics
        ));
    }

    @GetMapping("/tenants/{tenantId}/reports")
    @Operation(summary = "Get tenant-specific performance and billing report")
    public ResponseEntity<PlatformReportResponse> getTenantReport(
            @PathVariable UUID tenantId,
            Authentication auth
    ) {
        PlatformPrincipal principal = requirePlatformPrincipal(auth);
        permissionService.authorize(principal, "PLATFORM_REPORTS_VIEW");

        List<Invoice> tenantInvoices = (invoiceRepository != null)
                ? invoiceRepository.findByTenantIdOrderByCreatedAtDesc(tenantId)
                : List.of();
        List<SupportTicket> tenantTickets = (ticketRepository != null)
                ? ticketRepository.findByTenantIdOrderByCreatedAtDesc(tenantId)
                : List.of();

        BigDecimal billedAmount = tenantInvoices.stream()
                .map(Invoice::getTotalAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        Map<String, Object> metrics = Map.of(
                "totalInvoicesCount", tenantInvoices.size(),
                "totalBilledAmount", billedAmount,
                "totalTicketsCount", tenantTickets.size()
        );

        return ResponseEntity.ok(new PlatformReportResponse(
                "TENANT_SUMMARY_" + tenantId,
                "Tenant Performance Summary",
                Instant.now(),
                "INR",
                metrics
        ));
    }


    /**
     * E3-S7: paid revenue and tenant churn are grouped into the trailing twelve calendar months.
     * Empty months are emitted as zero so the Revenue tab has a stable twelve-month axis.
     */
    private void addRevenueMetrics(Map<String, Object> metrics) {
        YearMonth currentMonth = YearMonth.now(ZoneOffset.UTC);
        YearMonth firstMonth = currentMonth.minusMonths(11);
        Map<YearMonth, BigDecimal> revenueByMonth = new LinkedHashMap<>();
        Map<YearMonth, Integer> churnByMonth = new LinkedHashMap<>();
        for (int i = 0; i < 12; i++) {
            YearMonth month = firstMonth.plusMonths(i);
            revenueByMonth.put(month, BigDecimal.ZERO.setScale(2));
            churnByMonth.put(month, 0);
        }

        if (invoiceRepository != null) {
            for (Invoice invoice : invoiceRepository.findByStatus("PAID")) {
                if (invoice.getPaidAt() == null) continue;
                YearMonth paidMonth = YearMonth.from(invoice.getPaidAt().atZone(ZoneOffset.UTC));
                if (revenueByMonth.containsKey(paidMonth)) {
                    revenueByMonth.compute(paidMonth, (month, total) ->
                            total.add(invoice.getTotalAmount() == null ? BigDecimal.ZERO : invoice.getTotalAmount()));
                }
            }
        }

        if (tenantRepository != null) {
            for (com.edu360.api.tenant.Tenant tenant : tenantRepository.findAll()) {
                Instant churnedAt = tenant.getArchivedAt() != null ? tenant.getArchivedAt() : tenant.getDeletedAt();
                if (churnedAt == null) continue;
                YearMonth churnMonth = YearMonth.from(churnedAt.atZone(ZoneOffset.UTC));
                if (churnByMonth.containsKey(churnMonth)) {
                    churnByMonth.compute(churnMonth, (month, count) -> count + 1);
                }
            }
            LocalDate today = LocalDate.now(ZoneOffset.UTC);
            List<com.edu360.api.tenant.Tenant> renewals = tenantRepository.findByStateAndNextRenewalAtBetween(
                    TenantState.ACTIVE, today, today.plusDays(60));
            metrics.put("renewalsDueIn60Days", renewals.size());
            metrics.put("renewalsDue", renewals.stream().map(tenant -> Map.<String, Object>of(
                    "tenantId", tenant.getTenantId().toString(),
                    "tenantName", tenant.getTenantName(),
                    "renewalDate", tenant.getNextRenewalAt().toString())).toList());
        } else {
            metrics.put("renewalsDueIn60Days", 0);
            metrics.put("renewalsDue", List.of());
        }

        List<Map<String, Object>> monthlyRevenue = new ArrayList<>();
        List<Map<String, Object>> monthlyChurn = new ArrayList<>();
        revenueByMonth.forEach((month, amount) -> monthlyRevenue.add(Map.of(
                "month", month.toString(), "revenue", amount.setScale(2, java.math.RoundingMode.HALF_UP))));
        churnByMonth.forEach((month, count) -> monthlyChurn.add(Map.of(
                "month", month.toString(), "churn", count)));
        metrics.put("monthlyRevenue", monthlyRevenue);
        metrics.put("monthlyChurn", monthlyChurn);
    }

    /** Mean hours from raised to closed over closed tickets; null when no ticket has been closed. */
    private Double averageResolutionHours() {
        if (ticketRepository == null) {
            return null;
        }
        double[] hours = ticketRepository.findAllByOrderByCreatedAtDesc().stream()
                .filter(t -> t.getClosedAt() != null && t.getCreatedAt() != null)
                .mapToDouble(t -> java.time.Duration.between(t.getCreatedAt(), t.getClosedAt()).toMinutes() / 60.0)
                .toArray();
        return hours.length == 0 ? null : java.util.Arrays.stream(hours).average().getAsDouble();
    }

    private PlatformPrincipal requirePlatformPrincipal(Authentication authentication) {
        if (authentication == null || !(authentication.getPrincipal() instanceof PlatformPrincipal principal)) {
            throw new UnauthorizedException("Platform credentials required; no platform principal on this request.");
        }
        return principal;
    }
}
