package com.edu360.api.platformops.landing;

import java.util.Arrays;
import java.util.List;
import java.util.UUID;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

import com.edu360.api.platformops.landing.dto.PublicEnquiryRequest;
import com.edu360.api.platformops.landing.dto.PublicEnquiryResponse;
import com.edu360.api.platformops.landing.dto.PublicInstitutionItem;
import com.edu360.api.platformops.landing.dto.PublicLandingResponse;

import io.swagger.v3.oas.annotations.Operation;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping({"/v1/public", "/api/public"})
@RequiredArgsConstructor
public class PublicLandingController {
    private final LandingCmsService landingService;
    private final LandingMediaService mediaService;
    private final PublicEnquiryRateLimiter rateLimiter;

    @GetMapping("/institutions")
    @Operation(summary = "List active/trial institutions opted into the public sign-in directory")
    public ResponseEntity<List<PublicInstitutionItem>> listInstitutions(
            @RequestParam(value = "q", required = false) String query) {
        return ResponseEntity.ok(landingService.listPublicInstitutions(query));
    }

    @GetMapping("/landing")
    @Operation(summary = "Fetch public landing page configuration, published testimonials, and module catalog")
    public ResponseEntity<PublicLandingResponse> getLanding() {
        return ResponseEntity.ok(landingService.getPublicLanding());
    }

    @GetMapping("/landing/media/{mediaId}")
    @Operation(summary = "Stream a scanned public landing image or video asset, including byte-range requests")
    public ResponseEntity<byte[]> getMedia(
            @PathVariable UUID mediaId,
            @RequestHeader(value = HttpHeaders.RANGE, required = false) String range) {
        LandingMedia media = mediaService.loadPublicMedia(mediaId);
        byte[] content = media.getContent();
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.parseMediaType(media.getContentType()));
        headers.set("X-Content-Type-Options", "nosniff");
        headers.set(HttpHeaders.CACHE_CONTROL, "public, max-age=300");
        headers.set("Accept-Ranges", "bytes");

        if (range == null || range.isBlank()) {
            headers.setContentLength(content.length);
            return ResponseEntity.ok().headers(headers).body(content);
        }
        return byteRangeResponse(range, content, headers);
    }

    private static ResponseEntity<byte[]> byteRangeResponse(String range, byte[] content, HttpHeaders headers) {
        long size = content.length;
        if (!range.startsWith("bytes=") || range.contains(",")) {
            return rangeNotSatisfiable(size, headers);
        }
        String[] bounds = range.substring("bytes=".length()).split("-", -1);
        if (bounds.length != 2) return rangeNotSatisfiable(size, headers);

        try {
            long start;
            long end;
            if (bounds[0].isBlank()) {
                long suffixLength = Long.parseLong(bounds[1]);
                if (suffixLength <= 0 || size == 0) return rangeNotSatisfiable(size, headers);
                start = Math.max(0, size - suffixLength);
                end = size - 1;
            } else {
                start = Long.parseLong(bounds[0]);
                end = bounds[1].isBlank() ? size - 1 : Long.parseLong(bounds[1]);
            }
            if (start < 0 || start >= size || end < start) return rangeNotSatisfiable(size, headers);
            end = Math.min(end, size - 1);

            byte[] partial = Arrays.copyOfRange(content, Math.toIntExact(start), Math.toIntExact(end + 1));
            headers.set("Content-Range", "bytes " + start + "-" + end + "/" + size);
            headers.setContentLength(partial.length);
            return ResponseEntity.status(HttpStatus.PARTIAL_CONTENT).headers(headers).body(partial);
        } catch (NumberFormatException | ArithmeticException ex) {
            return rangeNotSatisfiable(size, headers);
        }
    }

    private static ResponseEntity<byte[]> rangeNotSatisfiable(long size, HttpHeaders headers) {
        headers.set("Content-Range", "bytes */" + size);
        headers.setContentLength(0);
        return ResponseEntity.status(HttpStatus.REQUESTED_RANGE_NOT_SATISFIABLE).headers(headers).build();
    }

    @PostMapping("/enquiries")
    @Operation(summary = "Submit a public quotation or demo request")
    public ResponseEntity<PublicEnquiryResponse> submitEnquiry(
            @Valid @RequestBody PublicEnquiryRequest request,
            HttpServletRequest httpRequest) {
        String forwarded = httpRequest.getHeader("X-Forwarded-For");
        String clientIp = (forwarded != null && !forwarded.isBlank())
                ? forwarded.split(",")[0].trim()
                : httpRequest.getRemoteAddr();
        rateLimiter.checkAllowed(clientIp);
        return ResponseEntity.status(HttpStatus.CREATED).body(landingService.submitPublicEnquiry(request));
    }
}
