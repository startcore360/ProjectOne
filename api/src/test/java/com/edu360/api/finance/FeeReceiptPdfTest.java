package com.edu360.api.finance;

import static org.assertj.core.api.Assertions.assertThat;

import java.awt.image.BufferedImage;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.junit.jupiter.api.Test;

class FeeReceiptPdfTest {
    private static Map<String, Object> receipt(String name, int instalments) {
        List<Map<String, Object>> rows = new ArrayList<>();
        for (int i = 1; i <= instalments; i++) {
            rows.add(Map.of("installmentNumber", i, "dueDate", "2026-12-01", "amount", new BigDecimal("0.01"), "libraryFine", i == 2));
        }
        return Map.of("receiptLabel", "R26/1", "institutionName", "Green Valley Public School", "studentName", name, "studentCode", "S-001",
                "paidAt", "2026-12-15T20:00:00Z", "paymentMethod", "RAZORPAY", "amount", new BigDecimal("123456.05"), "allocations", rows);
    }

    @Test
    void rupeesUseIndianGroupsAndKeepThePaise() {
        assertThat(FeeReceiptPdf.rupees(new BigDecimal("0.01"))).isEqualTo("₹0.01");
        assertThat(FeeReceiptPdf.rupees(new BigDecimal("999"))).isEqualTo("₹999.00");
        assertThat(FeeReceiptPdf.rupees(new BigDecimal("1000"))).isEqualTo("₹1,000.00");
        assertThat(FeeReceiptPdf.rupees(new BigDecimal("12345678.9"))).isEqualTo("₹1,23,45,678.90");
        assertThat(FeeReceiptPdf.rupees(new BigDecimal("-100000"))).isEqualTo("-₹1,00,000.00");
        assertThat(FeeReceiptPdf.method("STRIPE")).isEqualTo("Online (Stripe)");
    }

    @Test
    void oneSmallReceiptIsOnePageWithInkOnIt() throws Exception {
        byte[] pdf = FeeReceiptPdf.render(receipt("ಆಶಾ ರಾವ್ आशा " + "Venkatanarasimharajuvaripeta ".repeat(4), 2));
        try (PDDocument document = Loader.loadPDF(pdf)) {
            assertThat(document.getNumberOfPages()).isEqualTo(1);
            BufferedImage page = new PDFRenderer(document).renderImageWithDPI(0, 60);
            long dark = 0;
            for (int x = 0; x < page.getWidth(); x++) for (int y = 0; y < page.getHeight(); y++) if ((page.getRGB(x, y) & 0xFF) < 128) dark++;
            assertThat(dark).isGreaterThan(200);
        }
        java.nio.file.Files.write(java.nio.file.Path.of("target", "receipt-sample.pdf"), pdf); // to look at by eye
    }

    @Test
    void aLongReceiptContinuesOnTheNextPage() throws Exception {
        try (PDDocument document = Loader.loadPDF(FeeReceiptPdf.render(receipt("Asha", 40)))) {
            assertThat(document.getNumberOfPages()).isEqualTo(2);
        }
    }
}
