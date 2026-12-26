package com.edu360.api.campusops;

import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.security.RateLimitService;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.beans.factory.annotation.Autowired;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
@RequestMapping({"/v1/tenants/{tenantId}/communications", "/api/tenants/{tenantId}/communications"})
public class CommunicationDispatchController {
    private final CampusOperationsService service;
    @Autowired(required = false)
    private RateLimitService rateLimits;
    @PostMapping("/dispatch") public Map<String,Object> dispatch(@PathVariable UUID tenantId,@RequestBody DispatchRequest request,Authentication auth) {
        TenantPrincipal actor = principal(auth,tenantId);
        if (rateLimits != null) rateLimits.checkMessageDispatch(tenantId, actor.userAccountId(), remoteAddress());
        return service.dispatch(tenantId,actor,request);
    }
    @PostMapping("/dispatch/groups")
    public Map<String,Object> dispatchGroup(@PathVariable UUID tenantId,@RequestBody GroupDispatchRequest request,Authentication auth) {
        TenantPrincipal actor = principal(auth,tenantId);
        if (rateLimits != null) rateLimits.checkMessageDispatch(tenantId, actor.userAccountId(), remoteAddress());
        return service.dispatchGroup(tenantId,actor,request);
    }
    @GetMapping("/templates")
    public List<Map<String,Object>> templates(@PathVariable UUID tenantId,@RequestParam UUID institutionId,Authentication auth) {
        return service.messageTemplates(tenantId,principal(auth,tenantId),institutionId);
    }
    @GetMapping("/group-audiences")
    public List<Map<String,Object>> groupAudiences(@PathVariable UUID tenantId,@RequestParam UUID institutionId,
            @RequestParam String kind,Authentication auth) {
        return service.messageAudienceOptions(tenantId,principal(auth,tenantId),institutionId,kind);
    }
    @PostMapping("/templates")
    public Map<String,Object> saveTemplate(@PathVariable UUID tenantId,@RequestBody TemplateRequest request,Authentication auth) {
        return service.saveMessageTemplate(tenantId,principal(auth,tenantId),request);
    }
    @PostMapping("/dispatch/{dispatchId}/outcome") public Map<String,Object> outcome(@PathVariable UUID tenantId,@PathVariable UUID dispatchId,@RequestBody OutcomeRequest request,Authentication auth) {
        return service.recordDispatchOutcome(tenantId,principal(auth,tenantId),request.institutionId(),dispatchId,request.status(),request.failureReason(),request.carrierMessageId());
    }
    @GetMapping("/dispatch/mine") public List<Map<String,Object>> mine(@PathVariable UUID tenantId,@RequestParam UUID institutionId,Authentication auth) {
        return service.myDispatches(tenantId,principal(auth,tenantId),institutionId);
    }
    @GetMapping("/dispatch") public List<Map<String,Object>> history(@PathVariable UUID tenantId,@RequestParam UUID institutionId,Authentication auth) {
        return service.dispatchHistory(tenantId,principal(auth,tenantId),institutionId);
    }
    private static String remoteAddress() {
        if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attributes) {
            return com.edu360.api.security.ApiRateLimitFilter.clientIp(attributes.getRequest());
        }
        return "UNKNOWN";
    }

    private TenantPrincipal principal(Authentication a,UUID t) {
        if(a==null || !(a.getPrincipal() instanceof TenantPrincipal p)) throw new AccessDeniedException("Tenant authentication required");
        if(!t.equals(p.tenantId())) throw new AccessDeniedException("Cross-tenant access forbidden");
        return p;
    }
    /** recipientUserId: a person with a sign-in account. recipientStudentId: a student by their student record (148); give one of the two. */
    public record DispatchRequest(UUID institutionId,UUID recipientUserId,String phone,String email,String subject,String body,List<String> channels,Boolean urgent,UUID recipientStudentId) {
        public DispatchRequest(UUID institutionId,UUID recipientUserId,String phone,String email,String subject,String body,List<String> channels,Boolean urgent) {
            this(institutionId,recipientUserId,phone,email,subject,body,channels,urgent,null);
        }
    }
    public record GroupDispatchRequest(UUID institutionId,String groupType,String audienceKind,UUID audienceId,UUID templateId,List<String> channels) {}
    public record TemplateRequest(UUID institutionId,String templateCode,String channel,String subject,String body) {}
    public record OutcomeRequest(UUID institutionId,String status,String failureReason,String carrierMessageId) {}
}
