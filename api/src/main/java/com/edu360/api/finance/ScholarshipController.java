package com.edu360.api.finance;

import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.exception.UnauthorizedException;
import com.edu360.api.idempotency.IdempotencyService;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Scholarship schemes and award lists (D5). One operation differs from the specification: {@code eligibility-runs}
 * takes the students picked by hand and answers with the draft list at once, because UD-62 has no automatic rules and
 * so there is no job to wait for.
 */
@RestController
@RequiredArgsConstructor
@RequestMapping({"/v1/tenants/{tenantId}", "/api/tenants/{tenantId}"})
public class ScholarshipController {
    private final ScholarshipService service;
    private final IdempotencyService idempotency;

    @GetMapping("/scholarship-options")
    public Map<String, Object> options(@PathVariable UUID tenantId, @RequestParam UUID institutionId, Authentication authentication) {
        return service.options(tenantId, principal(authentication, tenantId), institutionId);
    }

    @GetMapping("/scholarship-schemes")
    public List<Map<String, Object>> schemes(@PathVariable UUID tenantId, @RequestParam UUID institutionId,
            Authentication authentication) {
        return service.listSchemes(tenantId, principal(authentication, tenantId), institutionId);
    }

    @PostMapping("/scholarship-schemes")
    public ResponseEntity<Map<String, Object>> createScheme(@PathVariable UUID tenantId,
            @RequestHeader(value = "Idempotency-Key", required = false) String key,
            @RequestBody ScholarshipService.SchemeRequest request, Authentication authentication) {
        TenantPrincipal actor = principal(authentication, tenantId);
        if (key == null) {
            return ResponseEntity.status(HttpStatus.CREATED).body(service.createScheme(tenantId, actor, request, null));
        }
        return once(tenantId, actor, "CREATE_SCHOLARSHIP_SCHEME", key, request,
                claimId -> service.createScheme(tenantId, actor, request, claimId));
    }

    @GetMapping("/scholarship-schemes/{schemeId}")
    public Map<String, Object> scheme(@PathVariable UUID tenantId, @PathVariable UUID schemeId, Authentication authentication) {
        return service.getScheme(tenantId, principal(authentication, tenantId), schemeId);
    }

    @PatchMapping("/scholarship-schemes/{schemeId}")
    public Map<String, Object> updateScheme(@PathVariable UUID tenantId, @PathVariable UUID schemeId,
            @RequestHeader(value = "If-Match", required = false) String ifMatch,
            @RequestBody ScholarshipService.SchemeRequest request, Authentication authentication) {
        return service.updateScheme(tenantId, principal(authentication, tenantId), schemeId, ifMatch, request);
    }

    @GetMapping("/scholarship-schemes/{schemeId}/candidates")
    public Map<String, Object> candidates(@PathVariable UUID tenantId, @PathVariable UUID schemeId,
            @RequestParam(required = false) String q, @RequestParam(required = false) UUID sectionId,
            Authentication authentication) {
        return service.candidates(tenantId, principal(authentication, tenantId), schemeId, q, sectionId);
    }

    @PostMapping("/scholarship-schemes/{schemeId}/eligibility-runs")
    public ResponseEntity<Map<String, Object>> pickStudents(@PathVariable UUID tenantId, @PathVariable UUID schemeId,
            @RequestHeader(value = "Idempotency-Key", required = false) String key,
            @RequestBody ScholarshipService.PickRequest request, Authentication authentication) {
        TenantPrincipal actor = principal(authentication, tenantId);
        return once(tenantId, actor, "SCHOLARSHIP_RUN", key, Map.of("schemeId", schemeId, "request", request),
                claimId -> service.pickStudents(tenantId, actor, schemeId, request, claimId));
    }

    @GetMapping("/scholarship-award-lists")
    public List<Map<String, Object>> awardLists(@PathVariable UUID tenantId, @RequestParam UUID institutionId,
            Authentication authentication) {
        return service.listAwardLists(tenantId, principal(authentication, tenantId), institutionId);
    }

    @GetMapping("/scholarship-award-lists/{listId}")
    public Map<String, Object> awardList(@PathVariable UUID tenantId, @PathVariable UUID listId, Authentication authentication) {
        return service.getAwardList(tenantId, principal(authentication, tenantId), listId);
    }

    @PutMapping("/scholarship-award-lists/{listId}/awards")
    public Map<String, Object> replaceStudents(@PathVariable UUID tenantId, @PathVariable UUID listId,
            @RequestBody ScholarshipService.PickRequest request, Authentication authentication) {
        return service.replaceStudents(tenantId, principal(authentication, tenantId), listId, request);
    }

    @PostMapping("/scholarship-award-lists/{listId}/submission")
    public Map<String, Object> submit(@PathVariable UUID tenantId, @PathVariable UUID listId, Authentication authentication) {
        return service.submit(tenantId, principal(authentication, tenantId), listId);
    }

    /** Does the work once per key. A repeat with the same key gets the first answer again. */
    private ResponseEntity<Map<String, Object>> once(UUID tenantId, TenantPrincipal actor, String scope, String key, Object body,
            Function<UUID, Map<String, Object>> work) {
        IdempotencyService.Claim claim = idempotency.claim(tenantId, actor.userAccountId(), scope, key, body);
        if (claim.replay()) {
            @SuppressWarnings("unchecked")
            Map<String, Object> stored = new ObjectMapper().convertValue(claim.responseBody(), Map.class);
            return ResponseEntity.status(claim.responseStatus()).body(stored);
        }
        try {
            return ResponseEntity.status(HttpStatus.CREATED).body(work.apply(claim.id()));
        } catch (RuntimeException ex) {
            idempotency.release(tenantId, actor.userAccountId(), claim.id());
            throw ex;
        }
    }

    private static TenantPrincipal principal(Authentication authentication, UUID tenantId) {
        if (authentication == null || !(authentication.getPrincipal() instanceof TenantPrincipal principal)
                || !tenantId.equals(principal.tenantId())) {
            throw new UnauthorizedException("Authenticated tenant principal required.");
        }
        return principal;
    }
}
