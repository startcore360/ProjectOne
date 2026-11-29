package com.edu360.api.platformops.billing.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import com.edu360.api.platformops.billing.Invoice;

/** A verified paid invoice that may be selected for tenant activation. */
public record TenantActivationPaymentOptionResponse(
        UUID invoiceId,
        String invoiceNumber,
        String paymentReference,
        BigDecimal totalAmount,
        String currencyCode,
        Instant paidAt,
        String status) {

    public static TenantActivationPaymentOptionResponse from(Invoice invoice) {
        return new TenantActivationPaymentOptionResponse(
                invoice.getInvoiceId(),
                invoice.getInvoiceNumber(),
                invoice.getPaymentReference(),
                invoice.getTotalAmount(),
                invoice.getCurrencyCode(),
                invoice.getPaidAt(),
                invoice.getStatus());
    }
}
