package com.edu360.api.platformops.landing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

@ExtendWith(MockitoExtension.class)
class PublicLandingControllerTest {
    @Mock private LandingCmsService landingService;
    @Mock private LandingMediaService mediaService;
    @Mock private PublicEnquiryRateLimiter rateLimiter;
    @InjectMocks private PublicLandingController controller;

    @Test
    void videoMediaSupportsByteRangeRequestsForBrowserPlaybackAndSeeking() {
        UUID mediaId = UUID.randomUUID();
        when(mediaService.loadPublicMedia(mediaId)).thenReturn(media(mediaId, new byte[] { 0, 1, 2, 3, 4 }));

        ResponseEntity<byte[]> response = controller.getMedia(mediaId, "bytes=1-3");

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.PARTIAL_CONTENT);
        assertThat(response.getHeaders().getFirst("Accept-Ranges")).isEqualTo("bytes");
        assertThat(response.getHeaders().getFirst("Content-Range")).isEqualTo("bytes 1-3/5");
        assertThat(response.getHeaders().getContentLength()).isEqualTo(3);
        assertThat(response.getBody()).containsExactly((byte) 1, (byte) 2, (byte) 3);
    }

    @Test
    void videoMediaSupportsSuffixByteRanges() {
        UUID mediaId = UUID.randomUUID();
        when(mediaService.loadPublicMedia(mediaId)).thenReturn(media(mediaId, new byte[] { 0, 1, 2, 3, 4 }));

        ResponseEntity<byte[]> response = controller.getMedia(mediaId, "bytes=-2");

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.PARTIAL_CONTENT);
        assertThat(response.getHeaders().getFirst("Content-Range")).isEqualTo("bytes 3-4/5");
        assertThat(response.getBody()).containsExactly((byte) 3, (byte) 4);
    }

    @Test
    void invalidByteRangeReturns416WithResourceLength() {
        UUID mediaId = UUID.randomUUID();
        when(mediaService.loadPublicMedia(mediaId)).thenReturn(media(mediaId, new byte[] { 0, 1, 2 }));

        ResponseEntity<byte[]> response = controller.getMedia(mediaId, "bytes=8-12");

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.REQUESTED_RANGE_NOT_SATISFIABLE);
        assertThat(response.getHeaders().getFirst("Content-Range")).isEqualTo("bytes */3");
    }

    @Test
    void mediaWithoutRangeStillReturnsFullContent() {
        UUID mediaId = UUID.randomUUID();
        byte[] content = new byte[] { 0, 1, 2 };
        when(mediaService.loadPublicMedia(mediaId)).thenReturn(media(mediaId, content));

        ResponseEntity<byte[]> response = controller.getMedia(mediaId, null);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getHeaders().getContentLength()).isEqualTo(3);
        assertThat(response.getBody()).containsExactly(content);
    }

    private static LandingMedia media(UUID mediaId, byte[] content) {
        return LandingMedia.builder()
                .mediaId(mediaId)
                .mediaKind("VIDEO")
                .fileName("testimonial.mp4")
                .contentType("video/mp4")
                .byteSize(content.length)
                .sha256("test")
                .scanStatus("CLEAN")
                .status("ACTIVE")
                .content(content)
                .createdBy(UUID.randomUUID())
                .build();
    }
}
