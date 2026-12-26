package com.edu360.api.document.controller;

import java.net.URI;

import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import com.edu360.api.document.service.CertificateService;
import com.edu360.api.document.service.IdCardService;
import com.edu360.api.exception.ResourceNotFoundException;
import com.edu360.api.security.RateLimitService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Autowired;
import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping("/api/public")
@RequiredArgsConstructor
public class PublicVerificationController {
    private final CertificateService certificates;
    private final IdCardService idCards;
    @Autowired(required = false)
    private RateLimitService rateLimits;

    @GetMapping("/certificates/verify/{code}")
    public ResponseEntity<CertificateService.PublicVerification> verify(@PathVariable String code, HttpServletRequest httpRequest) {
        if (rateLimits != null) rateLimits.checkPublicCertificate(httpRequest.getServerName(), com.edu360.api.security.ApiRateLimitFilter.clientIp(httpRequest));
        CertificateService.PublicVerification result = certificates.verifyPublic(code);
        if (result == null) throw new ResourceNotFoundException("Certificate not found.");
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(result);
    }
    /** Cards printed before 26 Dec 2026 carry this address. A phone browser is sent to the page made for people. */
    @GetMapping(value = "/id-cards/verify/{token}", produces = MediaType.TEXT_HTML_VALUE)
    public ResponseEntity<Void> openIdCardPage(@PathVariable String token) {
        if (!token.matches("[A-Za-z0-9_.-]{40,512}")) throw new ResourceNotFoundException("Identity card not found.");
        return ResponseEntity.status(HttpStatus.SEE_OTHER).cacheControl(CacheControl.noStore())
                .location(URI.create(IdCardService.VERIFY_PAGE + token)).build();
    }
    @GetMapping(value = "/id-cards/verify/{token}", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<IdCardService.PublicVerification> verifyIdCard(@PathVariable String token) {
        IdCardService.PublicVerification result=idCards.verifyPublic(token);
        if(result==null) throw new ResourceNotFoundException("Identity card not found.");
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(result);
    }
}
