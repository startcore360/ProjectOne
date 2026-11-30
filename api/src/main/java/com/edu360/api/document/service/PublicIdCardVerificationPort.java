package com.edu360.api.document.service;

import java.time.LocalDate;

/**
 * Integration seam for the public identity-card QR verification route.
 *
 * <p>The current branch contains public certificate verification only; no public
 * identity-card verification controller or route exists. Do not point an identity-card
 * QR code at the certificate verifier. A public-route owner must implement this port
 * using the signed QR token, stored token hash, active/revoked state and expiry.</p>
 */
public interface PublicIdCardVerificationPort {
    VerificationResult verify(String signedQrToken);

    record VerificationResult(
            String status,
            String cardNumber,
            String cardholderName,
            String institutionName,
            LocalDate issueDate,
            LocalDate expiryDate) {
    }
}
