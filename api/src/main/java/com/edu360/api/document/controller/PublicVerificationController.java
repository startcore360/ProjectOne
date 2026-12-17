package com.edu360.api.document.controller;

import org.springframework.http.CacheControl;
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
        if (rateLimits != null) rateLimits.checkPublicCertificate(httpRequest.getServerName(), httpRequest.getRemoteAddr());
        CertificateService.PublicVerification result = certificates.verifyPublic(code);
        if (result == null) throw new ResourceNotFoundException("Certificate not found.");
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(result);
    }
    @GetMapping("/id-cards/verify/{token}")
    public ResponseEntity<IdCardService.PublicVerification> verifyIdCard(@PathVariable String token) {
        IdCardService.PublicVerification result=idCards.verifyPublic(token);
        if(result==null) throw new ResourceNotFoundException("Identity card not found.");
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(result);
    }
}
