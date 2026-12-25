package com.edu360.api.academic;

import com.edu360.api.audit.AuditEventType;
import com.edu360.api.audit.AuditLogService;
import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.exception.BusinessRuleViolationException;
import com.edu360.api.rbac.PermissionEvaluatorService;
import com.edu360.api.rbac.RbacPrincipal;
import com.edu360.api.rbac.RbacScope;
import com.edu360.api.rbac.RbacTarget;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Slf4j
public class GradingSchemeService {

    private final GradingSchemeVersionRepository repository;
    private final PermissionEvaluatorService permissionEvaluatorService;
    private final AuditLogService auditLogService;
    /** Optional so the hand-built unit tests keep working; always present in the running app. */
    private GradeBandStore bandStore;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setBandStore(GradeBandStore bandStore) { this.bandStore = bandStore; }

    private boolean bandsAvailable() { return bandStore != null && bandStore.available(); }

    private GradingSchemeResponse view(UUID tenantId, GradingSchemeVersion scheme) {
        return GradingSchemeResponse.from(scheme, bandsAvailable()
                ? bandStore.bands(tenantId, scheme.getId().getGradingSchemeVersionId()) : List.of());
    }

    @Transactional(readOnly = true)
    public List<GradingSchemeResponse> listGradingSchemes(UUID tenantId, TenantPrincipal principal, UUID institutionId) {
        RbacPrincipal rbac = new RbacPrincipal(tenantId, principal.userAccountId());
        RbacScope scope = scopeFor(rbac, institutionId);
        permissionEvaluatorService.authorize(rbac, "GRADING_SCHEME_SET", scope, RbacTarget.NONE);
        // An institution-level caller sees its own institution's schemes and the university-wide ones.
        return repository.findByIdTenantId(tenantId).stream()
                .filter(s -> scope.scopeType() == com.edu360.api.rbac.ScopeType.TENANT
                        || s.getInstitutionId() == null
                        || s.getInstitutionId().equals(scope.institutionId()))
                .map(s -> view(tenantId, s))
                .toList();
    }

    @Transactional
    public GradingSchemeResponse createGradingScheme(UUID tenantId, TenantPrincipal principal, CreateGradingSchemeRequest request) {
        RbacPrincipal rbac = new RbacPrincipal(tenantId, principal.userAccountId());
        permissionEvaluatorService.authorize(rbac, "GRADING_SCHEME_SET", scopeFor(rbac, request.institutionId()), RbacTarget.NONE);

        if (request.bands() != null) GradeBandStore.validate(request.bands());
        UUID schemeId = UUID.randomUUID();
        String name = request.schemeName().trim();
        GradingSchemeVersion scheme = GradingSchemeVersion.builder()
                .id(new GradingSchemeVersionId(tenantId, schemeId))
                .institutionId(request.institutionId())
                .schemeName(name)
                // Re-using a name makes a new version of it (unique per tenant, institution, name, version).
                .versionNo(bandsAvailable() ? bandStore.nextVersionNo(tenantId, request.institutionId(), name) : 1)
                .status("DRAFT")
                .effectiveFrom(request.effectiveFrom())
                .createdAt(Instant.now())
                .createdBy(principal.userAccountId())
                .updatedAt(Instant.now())
                .updatedBy(principal.userAccountId())
                .rowVersion(1)
                .build();

        scheme = repository.save(scheme);
        repository.flush();
        if (bandsAvailable() && request.bands() != null) {
            bandStore.insert(tenantId, schemeId, request.bands(), principal.userAccountId());
        }

        auditLogService.record(
                AuditEventType.PLAN_CREATED,
                null,
                principal.userAccountId().toString(),
                tenantId.toString(),
                "Grading scheme " + schemeId + " created: " + request.schemeName()
        );

        if (bandsAvailable()) {
            bandStore.notifyPrincipals(tenantId, scheme.getInstitutionId(), schemeId, name, "created as a draft",
                    principal.userAccountId());
        }
        return view(tenantId, scheme);
    }

    @Transactional
    public GradingSchemeResponse activateGradingScheme(UUID tenantId, TenantPrincipal principal, UUID schemeId) {
        GradingSchemeVersion scheme = repository.findByIdTenantIdAndIdGradingSchemeVersionId(tenantId, schemeId)
                .orElseThrow(() -> new BusinessRuleViolationException("SCHEME_NOT_FOUND", "Grading scheme version not found"));

        // A-05: activation is checked at the scheme's own institution (College/School Admin) or the
        // university (Registrar), never as a blanket tenant-wide check.
        RbacPrincipal rbac = new RbacPrincipal(tenantId, principal.userAccountId());
        permissionEvaluatorService.authorize(rbac, "GRADING_SCHEME_SET", scopeFor(rbac, scheme.getInstitutionId()), RbacTarget.NONE);

        if (!"DRAFT".equals(scheme.getStatus())) {
            throw new BusinessRuleViolationException("SCHEME_NOT_DRAFT",
                    "Only a draft grading scheme can be made active. Create a new version to change an active one.");
        }
        if (bandsAvailable() && bandStore.bands(tenantId, schemeId).isEmpty()) {
            throw new BusinessRuleViolationException("GRADE_BANDS_REQUIRED",
                    "This grading scheme has no grade bands yet. Create a new version with its grades, then make it active.");
        }
        if (bandsAvailable()) {
            bandStore.retireOtherActive(tenantId, scheme.getInstitutionId(), schemeId, principal.userAccountId());
        }
        scheme.setStatus("ACTIVE");
        scheme.setUpdatedAt(Instant.now());
        scheme.setUpdatedBy(principal.userAccountId());
        scheme = repository.save(scheme);

        auditLogService.record(
                AuditEventType.PLAN_UPDATED,
                null,
                principal.userAccountId().toString(),
                tenantId.toString(),
                "Grading scheme " + schemeId + " activated"
        );
        if (bandsAvailable()) {
            bandStore.notifyPrincipals(tenantId, scheme.getInstitutionId(), schemeId, scheme.getSchemeName(),
                    "made active", principal.userAccountId());
        }

        return view(tenantId, scheme);
    }

    /** A-05 scope for a target record; the institution scope only if the evaluator gives none. */
    private RbacScope scopeFor(RbacPrincipal rbac, UUID institutionId) {
        RbacScope fallback = institutionId != null ? RbacScope.institution(institutionId) : RbacScope.tenant();
        return Objects.requireNonNullElse(permissionEvaluatorService.targetScope(rbac, institutionId, null), fallback);
    }
}
