package com.edu360.api.payroll;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.springframework.stereotype.Component;

import com.edu360.api.payroll.PayslipPdfRenderer.Adjustment;
import com.edu360.api.payroll.PayslipPdfRenderer.PayslipData;

/** PDFBox 3 renderer. Amounts use INR and Indian digit grouping because Standard-14 fonts lack the rupee glyph. */
@Component
public class PdfBoxPayslipRenderer implements PayslipPdfRenderer {
    @Override
    public byte[] render(PayslipData payslip) {
        try (PDDocument document = new PDDocument(); ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            PDPage page = new PDPage(PDRectangle.A4);
            document.addPage(page);
            try (PDPageContentStream stream = new PDPageContentStream(document, page)) {
                float y = 790;
                y = line(stream, 50, y, 16, true, "Salary payslip — " + payslip.month());
                y = line(stream, 50, y - 10, 11, false, payslip.institutionName());
                y = line(stream, 50, y - 8, 11, false, payslip.schoolOrCollegeLabel() + " staff");
                y = line(stream, 50, y - 8, 11, false, "Staff: " + safe(payslip.staffName()) + " (" + safe(payslip.staffCode()) + ")");
                y = line(stream, 50, y - 18, 12, true, "Attendance");
                y = line(stream, 50, y - 8, 10, false, "Present: " + payslip.presentDays()
                        + "    Half-days: " + payslip.halfDays() + "    Paid leave: " + payslip.paidLeaveDays()
                        + "    Loss of pay: " + payslip.lossOfPayDays());
                if (payslip.unpaidOffDays() != null && payslip.unpaidOffDays().signum() > 0) {
                    y = line(stream, 50, y - 4, 10, false, "Loss of pay includes "
                            + PayrollOrchestrationService.offDays(payslip.unpaidOffDays()) + " between unpaid leave days.");
                }
                y = line(stream, 50, y - 18, 12, true, "Earnings and deductions");
                y = amount(stream, y, "Basic pay", payslip.basic());
                y = amount(stream, y, "Other earnings", payslip.earnings());
                y = amount(stream, y, "Component deductions", payslip.deductions());
                y = amount(stream, y, "Loss of pay", payslip.lossOfPay());
                for (Adjustment adjustment : payslip.adjustments()) {
                    String label = adjustment.kind() + " — " + safe(adjustment.reason());
                    y = amount(stream, y, label, adjustment.amount());
                }
                y = line(stream, 50, y - 16, 12, true, "Gross pay: " + RupeeFormat.formatForPdf(payslip.gross()));
                y = line(stream, 50, y - 8, 14, true, "Net pay: " + RupeeFormat.formatForPdf(payslip.net()));
                line(stream, 50, y - 26, 9, false,
                        "Statutory deductions are calculated from institution-configured rules. Confirm rates with your accountant.");
            }
            document.save(output);
            return output.toByteArray();
        } catch (IOException ex) {
            throw new IllegalStateException("The payslip PDF could not be generated. Contact your institution Admin.", ex);
        }
    }

    private float amount(PDPageContentStream stream, float y, String label, java.math.BigDecimal value) throws IOException {
        return line(stream, 50, y - 7, 10, false, label + ": " + RupeeFormat.formatForPdf(value));
    }

    private float line(PDPageContentStream stream, float x, float y, int size, boolean bold, String value) throws IOException {
        stream.beginText();
        stream.setFont(new PDType1Font(bold ? Standard14Fonts.FontName.HELVETICA_BOLD
                : Standard14Fonts.FontName.HELVETICA), size);
        stream.newLineAtOffset(x, y);
        stream.showText(safe(value));
        stream.endText();
        return y - size - 2;
    }

    private static String safe(String value) {
        if (value == null) return "";
        return value.replaceAll("[^\\x20-\\x7E]", "?");
    }
}
