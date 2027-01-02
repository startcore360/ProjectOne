package com.edu360.api.campusops;

import com.edu360.api.config.TenantPrincipal;
import java.util.List;
import java.time.LocalDateTime;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
@RequestMapping({"/v1/tenants/{tenantId}/notice-bulletins", "/api/tenants/{tenantId}/notice-bulletins"})
public class NoticeBulletinController {
    private final CampusOperationsService service;
    @GetMapping public List<Map<String,Object>> list(@PathVariable UUID tenantId,@RequestParam(required=false) UUID institutionId,Authentication auth) {
        TenantPrincipal p = principal(auth,tenantId);
        if (institutionId == null) return List.of();
        return service.listNotices(tenantId, p, institutionId);
    }
    @GetMapping("/audiences")
    public List<Map<String,Object>> audiences(@PathVariable UUID tenantId,@RequestParam UUID institutionId,
            @RequestParam String kind,Authentication auth) {
        return service.noticeAudienceOptions(tenantId,principal(auth,tenantId),institutionId,kind);
    }
    
    @PostMapping public Map<String,Object> publish(@PathVariable UUID tenantId,@RequestBody NoticeRequest request,Authentication auth) {
        return service.publishNotice(tenantId, principal(auth,tenantId), request);
    }
    @PostMapping("/drafts") @ResponseStatus(HttpStatus.CREATED)
    public Map<String,Object> draft(@PathVariable UUID tenantId,@RequestBody NoticeRequest request,Authentication auth) {
        return service.saveNoticeDraft(tenantId,principal(auth,tenantId),request);
    }
    @PostMapping("/{noticeId}/publish")
    public Map<String,Object> publishDraft(@PathVariable UUID tenantId,@PathVariable UUID noticeId,
            @RequestParam UUID institutionId,Authentication auth) {
        return service.publishNoticeDraft(tenantId,principal(auth,tenantId),institutionId,noticeId);
    }
    @PostMapping("/{noticeId}/approve")
    public Map<String,Object> approve(@PathVariable UUID tenantId,@PathVariable UUID noticeId,
            @RequestParam UUID institutionId,@RequestBody NoticeApprovalRequest request,Authentication auth) {
        return service.approveNotice(tenantId,principal(auth,tenantId),institutionId,noticeId,request.reason());
    }
    /** QA TC-23: the approver rejects a waiting notice with a reason (final). */
    @PostMapping("/{noticeId}/reject")
    public Map<String,Object> reject(@PathVariable UUID tenantId,@PathVariable UUID noticeId,
            @RequestParam UUID institutionId,@RequestBody NoticeApprovalRequest request,Authentication auth) {
        return service.rejectNotice(tenantId,principal(auth,tenantId),institutionId,noticeId,request.reason());
    }
    /** QA TC-23: the author withdraws a waiting notice back to their drafts. */
    @PostMapping("/{noticeId}/withdraw")
    public Map<String,Object> withdraw(@PathVariable UUID tenantId,@PathVariable UUID noticeId,
            @RequestParam UUID institutionId,Authentication auth) {
        return service.withdrawNotice(tenantId,principal(auth,tenantId),institutionId,noticeId);
    }
    /** FN-45: the author edits a draft (title, message, read acknowledgement). */
    @PutMapping("/{noticeId}")
    public Map<String,Object> updateDraft(@PathVariable UUID tenantId,@PathVariable UUID noticeId,
            @RequestBody NoticeDraftUpdate request,Authentication auth) {
        return service.updateNoticeDraft(tenantId,principal(auth,tenantId),noticeId,request);
    }
    /** FN-45: the author discards a draft; it is archived, not deleted. */
    @PostMapping("/{noticeId}/discard")
    public Map<String,Object> discardDraft(@PathVariable UUID tenantId,@PathVariable UUID noticeId,
            @RequestParam UUID institutionId,Authentication auth) {
        return service.discardNoticeDraft(tenantId,principal(auth,tenantId),institutionId,noticeId);
    }
    @PostMapping("/{noticeId}/acknowledgment") @ResponseStatus(HttpStatus.NO_CONTENT)
    public void acknowledge(@PathVariable UUID tenantId,@PathVariable UUID noticeId,@RequestParam UUID institutionId,Authentication auth) {
        service.acknowledgeNotice(tenantId,principal(auth,tenantId),institutionId,noticeId);
    }
    private TenantPrincipal principal(Authentication a,UUID t) {
        if(a==null || !(a.getPrincipal() instanceof TenantPrincipal p)) throw new AccessDeniedException("Tenant authentication required");
        if(!t.equals(p.tenantId())) throw new AccessDeniedException("Cross-tenant access forbidden");
        return p;
    }
    public record NoticeRequest(UUID institutionId,String title,String body,List<String> targetRoles,String targetKind,UUID targetId,
            boolean urgent,boolean requiresAcknowledgment,String audienceKind,UUID audienceId,
            LocalDateTime expiresAt,boolean approvalRequired) {
        public NoticeRequest(UUID institutionId,String title,String body,List<String> targetRoles,String targetKind,
                UUID targetId,boolean urgent,boolean requiresAcknowledgment) {
            this(institutionId,title,body,targetRoles,targetKind,targetId,urgent,requiresAcknowledgment,
                    "INSTITUTION",null,null,false);
        }
    }
    public record NoticeApprovalRequest(String reason) {}
    public record NoticeDraftUpdate(UUID institutionId,String title,String body,boolean requiresAcknowledgment) {}
}
