package com.edu360.api.finance;

import com.edu360.api.exception.BusinessRuleViolationException;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Late fee rules, the instalments with a late fee, and waiver requests. */
@RestController
@RequestMapping({"/v1/tenants/{tenantId}", "/api/tenants/{tenantId}"})
@RequiredArgsConstructor
public class LateFeeController {
    private final LateFeeRuleService rules;
    private final LateFeeWaiverService waivers;

    /** A rule can only be stopped, so RETIRED is the only change. */
    public record RuleChange(String status) { }

    @GetMapping("/late-fee-rules")
    public Map<String, Object> listRules(@PathVariable UUID tenantId, @RequestParam UUID institutionId, Authentication auth) {
        return rules.list(tenantId, LateFeeAccess.principal(auth, tenantId), institutionId);
    }

    @GetMapping("/late-fee-rules/{id}")
    public LateFeeRuleService.Rule getRule(@PathVariable UUID tenantId, @PathVariable UUID id, Authentication auth) {
        return rules.get(tenantId, LateFeeAccess.principal(auth, tenantId), id);
    }

    @PostMapping("/late-fee-rules")
    @ResponseStatus(HttpStatus.CREATED)
    public LateFeeRuleService.Rule createRule(@PathVariable UUID tenantId, @RequestBody LateFeeRuleService.RuleInput input,
            Authentication auth) {
        return rules.create(tenantId, LateFeeAccess.principal(auth, tenantId), input);
    }

    @PatchMapping("/late-fee-rules/{id}")
    public LateFeeRuleService.Rule stopRule(@PathVariable UUID tenantId, @PathVariable UUID id, @RequestBody RuleChange change,
            Authentication auth) {
        if (!"RETIRED".equals(change.status())) {
            throw new BusinessRuleViolationException("LATE_FEE_RULE_IMMUTABLE",
                    "A late fee rule can only be stopped. To change the late fee, add a rule with a new start date.");
        }
        return rules.retire(tenantId, LateFeeAccess.principal(auth, tenantId), id);
    }

    @GetMapping("/late-fees")
    public List<Map<String, Object>> listFines(@PathVariable UUID tenantId, @RequestParam UUID institutionId,
            @RequestParam(required = false) String q, Authentication auth) {
        return waivers.listFines(tenantId, LateFeeAccess.principal(auth, tenantId), institutionId, q);
    }

    @GetMapping("/late-fee-waivers")
    public List<Map<String, Object>> listWaivers(@PathVariable UUID tenantId, @RequestParam UUID institutionId, Authentication auth) {
        return waivers.listWaivers(tenantId, LateFeeAccess.principal(auth, tenantId), institutionId);
    }

    @PostMapping("/late-fee-waivers")
    @ResponseStatus(HttpStatus.CREATED)
    public Map<String, Object> requestWaiver(@PathVariable UUID tenantId, @RequestBody LateFeeWaiverService.WaiverInput input,
            Authentication auth) {
        return waivers.request(tenantId, LateFeeAccess.principal(auth, tenantId), input);
    }
}
