package com.edu360.api.photo;

import java.io.IOException;
import java.util.UUID;

import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.document.design.DesignImage;
import com.edu360.api.exception.ResourceNotFoundException;
import com.edu360.api.exception.UnauthorizedException;

/** The profile photo of a student or staff member. {person} is "students" or "staff". */
@RestController
@RequestMapping({"/v1/tenants/{tenantId}/photos/{person}/{profileId}", "/api/tenants/{tenantId}/photos/{person}/{profileId}"})
@RequiredArgsConstructor
public class PersonPhotoController {
    private final PersonPhotoService photos;

    /** 204 when there is no photo, so an empty profile is not an error. Never cached: it is a photo of a child. */
    @GetMapping
    public ResponseEntity<byte[]> read(@PathVariable UUID tenantId, @PathVariable String person, @PathVariable UUID profileId,
            Authentication auth) {
        DesignImage photo = photos.read(principal(auth, tenantId), kind(person), profileId);
        if (photo == null) return ResponseEntity.noContent().cacheControl(CacheControl.noStore()).build();
        return ResponseEntity.ok().contentType(MediaType.parseMediaType(photo.contentType())).cacheControl(CacheControl.noStore())
                .header("X-Content-Type-Options", "nosniff").body(photo.bytes());
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public PersonPhotoService.Saved save(@PathVariable UUID tenantId, @PathVariable String person, @PathVariable UUID profileId,
            @RequestParam("file") MultipartFile file, HttpServletRequest request, Authentication auth) throws IOException {
        return photos.save(principal(auth, tenantId), kind(person), profileId, file.getBytes(), request.getRemoteAddr());
    }

    @DeleteMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void remove(@PathVariable UUID tenantId, @PathVariable String person, @PathVariable UUID profileId, Authentication auth) {
        photos.remove(principal(auth, tenantId), kind(person), profileId);
    }

    private static PersonPhotoService.Person kind(String person) {
        return switch (person) {
            case "students" -> PersonPhotoService.Person.STUDENT;
            case "staff" -> PersonPhotoService.Person.STAFF;
            default -> throw new ResourceNotFoundException("Person not found.");
        };
    }

    private static TenantPrincipal principal(Authentication auth, UUID tenantId) {
        if (auth == null || !(auth.getPrincipal() instanceof TenantPrincipal p)) {
            throw new UnauthorizedException("Tenant authentication is required.");
        }
        if (!tenantId.equals(p.tenantId())) throw new ResourceNotFoundException("Person not found.");
        return p;
    }
}
