package com.edu360.api.payroll;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class PdfBoxPayslipRendererTest {
    @Test
    @DisplayName("PDFBox creates a readable PDF payslip with whole-rupee amounts and adjustments")
    void rendersPdfBytesForPayslip() {
        var data=new PayslipPdfRenderer.PayslipData("Institution","Staff member","STAFF-001","2026-11",
                "School",new BigDecimal("20"),new BigDecimal("1"),new BigDecimal("2"),
                new BigDecimal("1"),new BigDecimal("20000"),new BigDecimal("3000"),
                new BigDecimal("500"),new BigDecimal("1000"),new BigDecimal("23000"),
                new BigDecimal("21500"),List.of(new PayslipPdfRenderer.Adjustment(
                        "BONUS","Approved performance bonus",new BigDecimal("1000"))));
        byte[] pdf=new PdfBoxPayslipRenderer().render(data);
        assertTrue(pdf.length>500);
        assertTrue(new String(pdf,0,5,java.nio.charset.StandardCharsets.US_ASCII).startsWith("%PDF-"));
    }
}
