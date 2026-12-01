package com.edu360.api.community;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.http.ResponseEntity;
import org.springframework.http.MediaType;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import com.edu360.api.config.PrincipalExtractor;
import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.files.FileService;
import com.edu360.api.files.FileUploadResponse;
import com.edu360.api.rbac.RbacPrincipal;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

@RestController
@RequestMapping({"/v1/tenants/{tenantId}/community","/api/tenants/{tenantId}/community"})
public class CommunityController {
    public record PostBody(@NotNull UUID institutionId,@NotBlank @Size(max=5000) String text,
            @NotBlank String audienceKind,UUID audienceTargetId,List<UUID> fileIds,List<UUID> studentTags,
            boolean direct,boolean photoConsentDeclaration) {}
    public record CommentBody(@NotBlank @Size(max=3000) String text) {}
    public record ReasonBody(@NotBlank @Size(max=1000) String reason) {}
    public record PinBody(boolean pinned,@NotBlank @Size(max=1000) String reason) {}
    public record WordFilterBody(@NotBlank @Size(min=2,max=100) String word,boolean active) {}
    public record EventBody(@NotNull UUID institutionId,@NotBlank @Size(max=200) String title,
            @Size(max=5000) String description,@NotNull java.time.Instant startsAt,@NotNull java.time.Instant endsAt,
            @NotBlank @Size(max=200) String place,@NotBlank String audienceKind,UUID audienceTargetId,
            Integer capacity,java.math.BigDecimal feeAmount,Map<String,Object> registrationForm) {}
    public record AttendanceBody(@NotNull UUID attendeeUserId,@NotBlank String status) {}
    public record GalleryBody(@NotNull UUID fileId,@Size(max=1000) String caption,boolean photoConsentDeclaration) {}
    public record GalleryTagBody(@NotNull UUID studentProfileId) {}
    public record PhotoConsentBody(@NotNull UUID studentProfileId,@NotBlank String scope,@NotBlank String status,@Size(max=1000) String reason) {}

    private final CommunityService service;
    private final CommunityAudienceResolver audiences;
    private final FileService files;

    public CommunityController(CommunityService service,CommunityAudienceResolver audiences,FileService files){this.service=service;this.audiences=audiences;this.files=files;}

    private RbacPrincipal principal(UUID tenantId,Authentication auth){
        return PrincipalExtractor.extractTenantOrSupportPrincipal(tenantId,auth,"Community access");
    }

    @PostMapping(value="/files",consumes=MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<FileUploadResponse> uploadCommunityFile(@PathVariable UUID tenantId,
            @RequestParam UUID institutionId,@RequestPart("file") MultipartFile file,Authentication auth){
        if(auth==null||!(auth.getPrincipal() instanceof TenantPrincipal tenantPrincipal)
                ||!tenantId.equals(tenantPrincipal.tenantId())){
            throw new com.edu360.api.exception.UnauthorizedException("A verified tenant sign-in is required to upload Community media. Sign in again or contact your Admin.");
        }
        RbacPrincipal caller=principal(tenantId,auth);
        audiences.resolve(caller,institutionId);
        return ResponseEntity.ok(files.upload(tenantPrincipal,file,"COMMUNITY_MEDIA",institutionId));
    }

    @GetMapping("/photo-consents")
    public List<Map<String,Object>> photoConsents(@PathVariable UUID tenantId,@RequestParam UUID institutionId,Authentication auth){
        return service.linkedChildrenPhotoConsent(principal(tenantId,auth),institutionId);
    }

    @PostMapping("/photo-consents")
    public ResponseEntity<Void> recordPhotoConsent(@PathVariable UUID tenantId,@RequestParam UUID institutionId,
            @Valid @RequestBody PhotoConsentBody body,Authentication auth){
        service.recordPhotoConsent(principal(tenantId,auth),institutionId,body.studentProfileId(),body.scope(),body.status(),body.reason());
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/audiences")
    public List<CommunityAudienceResolver.Audience> audiences(@PathVariable UUID tenantId,@RequestParam UUID institutionId,Authentication auth){
        return audiences.resolve(principal(tenantId,auth),institutionId);
    }

    @GetMapping("/student-tag-candidates")
    public List<Map<String,Object>> studentTagCandidates(@PathVariable UUID tenantId,@RequestParam UUID institutionId,
            @RequestParam String audienceKind,@RequestParam(required=false) UUID audienceTargetId,Authentication auth){
        return service.studentTagCandidates(principal(tenantId,auth),institutionId,audienceKind,audienceTargetId);
    }

    @GetMapping("/feed")
    public List<Map<String,Object>> feed(@PathVariable UUID tenantId,@RequestParam UUID institutionId,Authentication auth){
        return service.feed(principal(tenantId,auth),institutionId);
    }

    @PostMapping("/posts")
    public ResponseEntity<Map<String,Object>> createPost(@PathVariable UUID tenantId,@Valid @RequestBody PostBody body,Authentication auth){
        return ResponseEntity.ok(service.createPost(principal(tenantId,auth),new CommunityService.PostCommand(body.institutionId(),body.text(),
                body.audienceKind(),body.audienceTargetId(),body.fileIds(),body.studentTags(),body.direct(),body.photoConsentDeclaration())));
    }

    @PostMapping("/posts/{postId}/pin")
    public ResponseEntity<Void> pin(@PathVariable UUID tenantId,@PathVariable UUID postId,@RequestParam UUID institutionId,@Valid @RequestBody PinBody body,Authentication auth){
        service.pin(principal(tenantId,auth),institutionId,postId,body.pinned(),body.reason());return ResponseEntity.noContent().build();
    }

    @PostMapping("/posts/{postId}/like")
    public ResponseEntity<Void> like(@PathVariable UUID tenantId,@PathVariable UUID postId,@RequestParam UUID institutionId,Authentication auth){
        service.like(principal(tenantId,auth),institutionId,postId);return ResponseEntity.noContent().build();
    }

    @GetMapping("/posts/{postId}/comments")
    public List<Map<String,Object>> comments(@PathVariable UUID tenantId,@PathVariable UUID postId,@RequestParam UUID institutionId,Authentication auth){
        return service.comments(principal(tenantId,auth),institutionId,postId);
    }

    @PostMapping("/posts/{postId}/comments")
    public ResponseEntity<Map<String,UUID>> comment(@PathVariable UUID tenantId,@PathVariable UUID postId,@RequestParam UUID institutionId,@Valid @RequestBody CommentBody body,Authentication auth){
        return ResponseEntity.ok(Map.of("commentId",service.comment(principal(tenantId,auth),institutionId,postId,body.text())));
    }

    @PostMapping("/comments/{commentId}/visibility")
    public ResponseEntity<Void> hideComment(@PathVariable UUID tenantId,@PathVariable UUID commentId,@RequestParam UUID institutionId,@RequestParam(defaultValue="true") boolean hidden,@Valid @RequestBody ReasonBody body,Authentication auth){
        service.hideComment(principal(tenantId,auth),institutionId,commentId,body.reason(),hidden);return ResponseEntity.noContent().build();
    }

    @PostMapping("/posts/{postId}/reports")
    public ResponseEntity<Map<String,UUID>> report(@PathVariable UUID tenantId,@PathVariable UUID postId,@RequestParam UUID institutionId,@Valid @RequestBody ReasonBody body,Authentication auth){
        return ResponseEntity.ok(Map.of("reportId",service.report(principal(tenantId,auth),institutionId,postId,body.reason())));
    }

    @PostMapping("/comments/{commentId}/reports")
    public ResponseEntity<Map<String,UUID>> reportComment(@PathVariable UUID tenantId,@PathVariable UUID commentId,
            @RequestParam UUID institutionId,@Valid @RequestBody ReasonBody body,Authentication auth){
        return ResponseEntity.ok(Map.of("reportId",service.reportComment(principal(tenantId,auth),institutionId,commentId,body.reason())));
    }

    @PutMapping("/moderation/reports/{reportId}")
    public ResponseEntity<Void> resolveReport(@PathVariable UUID tenantId,@PathVariable UUID reportId,
            @RequestParam UUID institutionId,@RequestParam String decision,@Valid @RequestBody ReasonBody body,Authentication auth){
        service.resolveReport(principal(tenantId,auth),institutionId,reportId,decision,body.reason());return ResponseEntity.noContent().build();
    }

    @PutMapping("/moderation/posts/{postId}/reject")
    public ResponseEntity<Void> rejectPost(@PathVariable UUID tenantId,@PathVariable UUID postId,
            @RequestParam UUID institutionId,@Valid @RequestBody ReasonBody body,Authentication auth){
        service.rejectModeratedPost(principal(tenantId,auth),institutionId,postId,body.reason());return ResponseEntity.noContent().build();
    }

    @GetMapping("/moderation/hidden-comments")
    public List<Map<String,Object>> hiddenComments(@PathVariable UUID tenantId,@RequestParam UUID institutionId,Authentication auth){
        return service.hiddenComments(principal(tenantId,auth),institutionId);
    }

    @GetMapping("/moderation")
    public List<Map<String,Object>> moderation(@PathVariable UUID tenantId,@RequestParam UUID institutionId,Authentication auth){
        return service.moderationQueue(principal(tenantId,auth),institutionId);
    }

    @PutMapping("/moderation/word-filter")
    public ResponseEntity<Void> wordFilter(@PathVariable UUID tenantId,@RequestParam UUID institutionId,@Valid @RequestBody WordFilterBody body,Authentication auth){
        service.setWordFilter(principal(tenantId,auth),institutionId,body.word(),body.active());return ResponseEntity.noContent().build();
    }

    @GetMapping("/events")
    public List<Map<String,Object>> events(@PathVariable UUID tenantId,@RequestParam UUID institutionId,Authentication auth){
        return service.events(principal(tenantId,auth),institutionId);
    }

    @PostMapping("/events")
    public ResponseEntity<Map<String,UUID>> proposeEvent(@PathVariable UUID tenantId,@Valid @RequestBody EventBody body,Authentication auth){
        UUID id=service.proposeEvent(principal(tenantId,auth),new CommunityService.EventCommand(body.institutionId(),body.title(),body.description(),
                body.startsAt(),body.endsAt(),body.place(),body.audienceKind(),body.audienceTargetId(),body.capacity(),body.feeAmount(),body.registrationForm()));
        return ResponseEntity.ok(Map.of("eventId",id));
    }

    @PostMapping("/events/{eventId}/rsvp")
    public ResponseEntity<Map<String,String>> rsvp(@PathVariable UUID tenantId,@PathVariable UUID eventId,@RequestParam UUID institutionId,Authentication auth){
        return ResponseEntity.ok(Map.of("status",service.rsvp(principal(tenantId,auth),institutionId,eventId)));
    }

    @DeleteMapping("/events/{eventId}/rsvp")
    public ResponseEntity<Void> cancelRsvp(@PathVariable UUID tenantId,@PathVariable UUID eventId,@RequestParam UUID institutionId,Authentication auth){
        service.cancelRsvp(principal(tenantId,auth),institutionId,eventId);return ResponseEntity.noContent().build();
    }

    @PostMapping("/events/{eventId}/reminders")
    public ResponseEntity<Void> sendEventReminder(@PathVariable UUID tenantId,@PathVariable UUID eventId,@RequestParam UUID institutionId,Authentication auth){
        service.sendEventReminder(principal(tenantId,auth),institutionId,eventId);return ResponseEntity.noContent().build();
    }

    @GetMapping("/events/{eventId}/student-tag-candidates")
    public List<Map<String,Object>> eventStudentTagCandidates(@PathVariable UUID tenantId,@PathVariable UUID eventId,
            @RequestParam UUID institutionId,Authentication auth){
        return service.eventStudentTagCandidates(principal(tenantId,auth),institutionId,eventId);
    }

    @GetMapping("/events/{eventId}/attendees")
    public List<Map<String,Object>> eventAttendees(@PathVariable UUID tenantId,@PathVariable UUID eventId,@RequestParam UUID institutionId,Authentication auth){
        return service.eventAttendees(principal(tenantId,auth),institutionId,eventId);
    }

    @PostMapping("/events/{eventId}/complete")
    public ResponseEntity<Void> completeEvent(@PathVariable UUID tenantId,@PathVariable UUID eventId,@RequestParam UUID institutionId,Authentication auth){
        service.completeEvent(principal(tenantId,auth),institutionId,eventId);return ResponseEntity.noContent().build();
    }

    @PostMapping("/events/{eventId}/attendance")
    public ResponseEntity<Void> attendance(@PathVariable UUID tenantId,@PathVariable UUID eventId,@RequestParam UUID institutionId,@Valid @RequestBody AttendanceBody body,Authentication auth){
        service.markAttendance(principal(tenantId,auth),institutionId,eventId,body.attendeeUserId(),body.status());return ResponseEntity.noContent().build();
    }

    @GetMapping("/events/{eventId}/gallery")
    public List<Map<String,Object>> gallery(@PathVariable UUID tenantId,@PathVariable UUID eventId,@RequestParam UUID institutionId,Authentication auth){
        return service.gallery(principal(tenantId,auth),institutionId,eventId);
    }

    @PostMapping("/events/{eventId}/gallery")
    public ResponseEntity<Map<String,UUID>> gallery(@PathVariable UUID tenantId,@PathVariable UUID eventId,@RequestParam UUID institutionId,@Valid @RequestBody GalleryBody body,Authentication auth){
        return ResponseEntity.ok(Map.of("galleryItemId",service.addGalleryItem(principal(tenantId,auth),institutionId,eventId,body.fileId(),body.caption(),body.photoConsentDeclaration())));
    }

    @PostMapping("/gallery/{galleryItemId}/students")
    public ResponseEntity<Void> galleryTag(@PathVariable UUID tenantId,@PathVariable UUID galleryItemId,@RequestParam UUID institutionId,@Valid @RequestBody GalleryTagBody body,Authentication auth){
        service.tagGalleryStudent(principal(tenantId,auth),institutionId,galleryItemId,body.studentProfileId());return ResponseEntity.noContent().build();
    }
}
