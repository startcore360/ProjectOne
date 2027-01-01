package com.edu360.api.finance;

import com.edu360.api.document.design.TextSheet;
import com.edu360.api.document.design.TextSheet.Align;
import com.edu360.api.document.design.TextSheet.Weight;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** The A4 paper of one issued fee receipt. The same facts as the receipt on the screen. */
final class FeeReceiptPdf {
    private static final String INK = "#0F172A", MUTED = "#64748B", LINE = "#CBD5E1", BAND = "#F1F5F9";
    private static final double LEFT = 20, WIDTH = 170, LAST_ROW = 255;
    private static final ZoneId INDIA = ZoneId.of("Asia/Kolkata");
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH);

    private FeeReceiptPdf() {}

    static byte[] render(Map<String, Object> receipt) {
        TextSheet sheet = new TextSheet();
        double y = 20;
        sheet.text(LEFT, y, 100, "Fee receipt", 10, Weight.BOLD, MUTED, Align.LEFT);
        sheet.text(130, y, 60, "Receipt number", 9, Weight.NORMAL, MUTED, Align.RIGHT);
        y += 6;
        double name = sheet.text(LEFT, y, 105, text(receipt, "institutionName"), 18, Weight.BOLD, INK, Align.LEFT);
        double number = sheet.text(130, y, 60, text(receipt, "receiptLabel"), 13, Weight.BOLD, INK, Align.RIGHT);
        y += Math.max(name, number) + 5;
        sheet.rule(LEFT, y, WIDTH, LINE);
        y += 6;

        String student = text(receipt, "studentName");
        if (!text(receipt, "studentCode").isEmpty()) student += " (" + text(receipt, "studentCode") + ")";
        double left = field(sheet, LEFT, y, "Received from", student);
        double right = field(sheet, 110, y, "Payment date", DAY.format(Instant.parse(text(receipt, "paidAt")).atZone(INDIA)));
        y += Math.max(left, right) + 4;
        left = field(sheet, LEFT, y, "Paid by", method(text(receipt, "paymentMethod")));
        right = field(sheet, 110, y, "Amount received", rupees((BigDecimal) receipt.get("amount")));
        y += Math.max(left, right) + 8;

        y = header(sheet, y);
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> rows = (List<Map<String, Object>>) receipt.get("allocations");
        for (Map<String, Object> row : rows) {
            if (y > LAST_ROW) {
                sheet.newPage();
                y = header(sheet, 20);
            }
            String label = Boolean.TRUE.equals(row.get("libraryFine")) ? "Library fine" : "Instalment " + row.get("installmentNumber");
            sheet.text(LEFT + 3, y, 75, label, 10, Weight.NORMAL, INK, Align.LEFT);
            sheet.text(100, y, 40, DAY.format(LocalDate.parse(String.valueOf(row.get("dueDate")))), 10, Weight.NORMAL, INK, Align.LEFT);
            sheet.text(140, y, 47, rupees((BigDecimal) row.get("amount")), 10, Weight.NORMAL, INK, Align.RIGHT);
            y += 8;
            sheet.rule(LEFT, y - 1.5, WIDTH, LINE);
        }
        y += 2;
        sheet.text(LEFT + 3, y, 100, "Total received", 11, Weight.BOLD, INK, Align.LEFT);
        sheet.text(120, y, 67, rupees((BigDecimal) receipt.get("amount")), 11, Weight.BOLD, INK, Align.RIGHT);
        y += 16;
        sheet.text(LEFT, y, WIDTH, "This receipt was made by computer and needs no signature. "
                + "Check the receipt number with the institution before you rely on a printed copy.", 8.5, Weight.NORMAL, MUTED, Align.LEFT);
        return sheet.toPdf("Fee receipt " + text(receipt, "receiptLabel"));
    }

    private static double header(TextSheet sheet, double y) {
        sheet.band(LEFT, y, WIDTH, 8, BAND);
        sheet.text(LEFT + 3, y + 1.8, 75, "Paid for", 9, Weight.BOLD, MUTED, Align.LEFT);
        sheet.text(100, y + 1.8, 40, "Due date", 9, Weight.BOLD, MUTED, Align.LEFT);
        sheet.text(140, y + 1.8, 47, "Amount", 9, Weight.BOLD, MUTED, Align.RIGHT);
        return y + 11;
    }

    private static double field(TextSheet sheet, double x, double y, String label, String value) {
        sheet.text(x, y, 80, label, 9, Weight.NORMAL, MUTED, Align.LEFT);
        return 5 + sheet.text(x, y + 5, 80, value, 11, Weight.MEDIUM, INK, Align.LEFT);
    }

    private static String text(Map<String, Object> receipt, String key) {
        Object value = receipt.get(key);
        return value == null ? "" : value.toString();
    }

    /** CASH, CHEQUE or the online provider, in plain words. */
    static String method(String code) {
        return switch (code) {
            case "CASH" -> "Cash";
            case "CHEQUE" -> "Cheque";
            case "RAZORPAY" -> "Online (Razorpay)";
            case "STRIPE" -> "Online (Stripe)";
            default -> "Online";
        };
    }

    /** ₹1,23,456.05: the last three digits, then pairs. Java has no format for this. */
    static String rupees(BigDecimal amount) {
        String[] parts = amount.abs().setScale(2, RoundingMode.HALF_UP).toPlainString().split("\\.");
        String whole = parts[0].replaceAll("(\\d)(?=(\\d\\d)+\\d$)", "$1,");
        return (amount.signum() < 0 ? "-" : "") + "₹" + whole + "." + parts[1];
    }
}
