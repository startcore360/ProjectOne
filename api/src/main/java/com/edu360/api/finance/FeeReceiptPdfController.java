package com.edu360.api.finance;

import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.exception.UnauthorizedException;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class FeeReceiptPdfController {
    private final FeeReceiptService receipts;

    @GetMapping({"/v1/tenants/{tenantId}/payments/{paymentId}/receipt.pdf",
                 "/api/tenants/{tenantId}/payments/{paymentId}/receipt.pdf"})
    public ResponseEntity<byte[]> receipt(@PathVariable UUID tenantId, @PathVariable UUID paymentId,
            Authentication authentication) throws IOException {
        if (authentication == null || !(authentication.getPrincipal() instanceof TenantPrincipal principal)
                || !tenantId.equals(principal.tenantId())) {
            throw new UnauthorizedException("Authenticated tenant principal required.");
        }
        Map<String,Object> receipt = receipts.getReceipt(tenantId, principal, paymentId);
        byte[] bytes = render(receipt);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=fee-receipt.pdf")
                .contentType(MediaType.APPLICATION_PDF).body(bytes);
    }

    private byte[] render(Map<String,Object> receipt) throws IOException {
        try (PDDocument document = new PDDocument(); ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            PDPage page = new PDPage(PDRectangle.A4);
            document.addPage(page);
            try (PDPageContentStream stream = new PDPageContentStream(document, page)) {
                text(stream, new PDType1Font(Standard14Fonts.FontName.HELVETICA_BOLD), 18, 50, 780, "EDU 360 — Fee receipt");
                text(stream, new PDType1Font(Standard14Fonts.FontName.HELVETICA), 11, 50, 744, "Receipt: " + receipt.get("receiptLabel"));
                text(stream, new PDType1Font(Standard14Fonts.FontName.HELVETICA), 11, 50, 720, "Institution: " + receipt.get("institutionName"));
                text(stream, new PDType1Font(Standard14Fonts.FontName.HELVETICA), 11, 50, 696, "Student: " + receipt.get("studentName"));
                text(stream, new PDType1Font(Standard14Fonts.FontName.HELVETICA), 11, 50, 672, "Paid at: " + receipt.get("paidAt"));
                text(stream, new PDType1Font(Standard14Fonts.FontName.HELVETICA), 11, 50, 648, "Method: " + receipt.get("paymentMethod"));
                BigDecimal amount = (BigDecimal) receipt.get("amount");
                text(stream, new PDType1Font(Standard14Fonts.FontName.HELVETICA_BOLD), 14, 50, 612,
                        "Amount received: INR " + amount.toPlainString());
                text(stream, new PDType1Font(Standard14Fonts.FontName.HELVETICA), 9, 50, 80,
                        "This receipt reflects a confirmed payment recorded by EDU 360.");
            }
            document.save(output);
            return output.toByteArray();
        }
    }

    private void text(PDPageContentStream stream, PDType1Font font, float size, float x, float y, String value)
            throws IOException {
        stream.beginText();
        stream.setFont(font, size);
        stream.newLineAtOffset(x, y);
        stream.showText(value.replaceAll("[^\\x20-\\x7E]", " "));
        stream.endText();
    }
}
