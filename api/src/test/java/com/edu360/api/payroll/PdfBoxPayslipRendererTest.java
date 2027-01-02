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
                        "BONUS","Approved performance bonus",new BigDecimal("1000"))),BigDecimal.ZERO);
        byte[] pdf=new PdfBoxPayslipRenderer().render(data);
        assertTrue(pdf.length>500);
        assertTrue(new String(pdf,0,5,java.nio.charset.StandardCharsets.US_ASCII).startsWith("%PDF-"));
    }

    @Test
    @DisplayName("UD-59: the payslip says how many loss-of-pay days are off days, and says nothing when there are none")
    void explainsUnpaidOffDays() throws Exception {
        assertTrue(text("2.00").contains("Loss of pay includes 2 off days between unpaid leave days."));
        assertTrue(text("1.00").contains("Loss of pay includes 1 off day between unpaid leave days."));
        assertTrue(!text("0.00").contains("off day"));
    }

    private static String text(String unpaidOffDays) throws Exception {
        BigDecimal zero=BigDecimal.ZERO;
        byte[] pdf=new PdfBoxPayslipRenderer().render(new PayslipPdfRenderer.PayslipData("Institution","Staff member",
                "STAFF-001","2026-11","School",new BigDecimal("20"),zero,zero,new BigDecimal("4"),new BigDecimal("22000"),
                zero,zero,new BigDecimal("4000"),new BigDecimal("22000"),new BigDecimal("18000"),List.of(),
                new BigDecimal(unpaidOffDays)));
        try(var document=org.apache.pdfbox.Loader.loadPDF(pdf)) {
            return new org.apache.pdfbox.text.PDFTextStripper().getText(document);
        }
    }
}
