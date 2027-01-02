package com.edu360.api.academic;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import com.edu360.api.tenant.TenantContext;
import com.edu360.api.time.TenantClock;

/**
 * WHAT: the marksheet and report card PDF: school name, student details, a table of subjects, then the result.
 *
 * WHY (EX-18, EX-23): the old files were plain lines of text. A report card had no subjects or marks, and a marksheet
 * had no school, class or admission number. The words match the screen ("Not passed", never "FAIL").
 */
@Service
public class AcademicPdfService {
    private static final float MARGIN = 48;
    private static final float WIDTH = PDRectangle.A4.getWidth() - 2 * MARGIN;
    private static final float ROW = 20;

    private TenantClock tenantClock;

    @Autowired(required = false)
    public void setTenantClock(TenantClock clock) { this.tenantClock = clock; }

    /** One table column: its heading, share of the width, and whether it holds numbers (right aligned). */
    private record Column(String heading, float share, boolean number) {}

    public byte[] renderReportCard(Map<String, Object> card) {
        boolean school = "SCHOOL".equals(card.get("institution_type"));
        List<String> details = new ArrayList<>();
        add(details, "Student", card.get("full_name"));
        add(details, "Admission number", first(card, "admission_id", "student_code"));
        add(details, "Class", card.get("class_section"));
        add(details, "Academic session", card.get("academic_session_label"));
        add(details, "Semester", card.get("semester_label"));
        if ("PUBLISHED".equals(card.get("status"))) add(details, "Published on", day(card.get("published_at")));
        else add(details, "Status", "Draft, not published");

        List<Map<?, ?>> lines = lines(card);
        boolean exams = lines.stream().anyMatch(l -> l.get("exam_name") != null);
        boolean grades = lines.stream().anyMatch(l -> l.get("grade_label") != null);
        List<String> summary = summary(card);
        add(summary, "Grade", card.get("grade_letter"));
        if (!school) {
            add(summary, "SGPA", card.get("sgpa"));
            add(summary, "CGPA", card.get("cgpa"));
            add(summary, "Total credits", card.get("total_credits"));
        }
        return render(text(card, "institution_name"), "Report card", details, columns(exams, grades, false),
                rows(lines, exams, grades, false), summary, card.get("verification_hash"));
    }

    public byte[] renderMarksheet(Map<String, Object> sheet) {
        List<String> details = new ArrayList<>();
        add(details, "Student", sheet.get("full_name"));
        add(details, "Admission number", first(sheet, "admission_id", "student_code"));
        Object cls = sheet.get("class_name"), section = sheet.get("section_name");
        add(details, "Class", cls == null ? section : section == null ? cls : cls + "-" + section);
        add(details, "Academic session", sheet.get("academic_session_label"));
        add(details, "Exam", sheet.get("exam_name"));
        add(details, "Published on", day(first(sheet, "published_at", "calculated_at")));

        List<Map<?, ?>> lines = lines(sheet);
        boolean grades = lines.stream().anyMatch(l -> l.get("grade_label") != null);
        boolean points = lines.stream().anyMatch(l -> l.get("grade_points") != null);
        List<String> summary = summary(sheet);
        add(summary, "Grade", sheet.get("grade_letter"));
        add(summary, "SGPA", sheet.get("semester_gpa"));
        add(summary, "CGPA", sheet.get("cgpa"));
        if (grades) add(summary, "Grading scheme", sheet.get("scheme_name"));
        return render(text(sheet, "institution_name"), "Marksheet", details, columns(false, grades, points),
                rows(lines, false, grades, points), summary, null);
    }

    private static List<String> summary(Map<String, Object> source) {
        List<String> out = new ArrayList<>();
        if (source.get("total_marks") != null) {
            add(out, "Total", number(source.get("total_marks")) + " out of " + number(source.get("max_total_marks")));
        }
        if (source.get("percentage") != null) add(out, "Percentage", number(source.get("percentage")) + "%");
        Object outcome = source.get("overall_outcome");
        if (outcome != null) add(out, "Result", "PASS".equals(outcome) ? "Passed" : "FAIL".equals(outcome) ? "Not passed" : outcome);
        return out;
    }

    private static List<Column> columns(boolean exams, boolean grades, boolean points) {
        List<Column> out = new ArrayList<>();
        if (exams) out.add(new Column("Exam", 2.2f, false));
        out.add(new Column("Subject", 2.6f, false));
        out.add(new Column("Marks", 1, true));
        out.add(new Column("Out of", 1, true));
        out.add(new Column("Pass marks", 1.2f, true));
        if (grades) out.add(new Column("Grade", 0.9f, false));
        if (points) out.add(new Column("Points", 0.9f, true));
        out.add(new Column("Result", 1.3f, false));
        return out;
    }

    private static List<List<String>> rows(List<Map<?, ?>> lines, boolean exams, boolean grades, boolean points) {
        List<List<String>> out = new ArrayList<>();
        for (Map<?, ?> line : lines) {
            boolean absent = Boolean.TRUE.equals(line.get("is_absent")) || "AB".equals(line.get("special_code"));
            List<String> row = new ArrayList<>();
            if (exams) row.add(text(line, "exam_name"));
            row.add(text(line, "subject_name"));
            row.add(absent ? "Absent" : number(line.get("marks_obtained")));
            row.add(number(line.get("max_marks")));
            row.add(number(line.get("pass_marks")));
            if (grades) row.add(text(line, "grade_label"));
            if (points) row.add(number(line.get("grade_points")));
            row.add(absent ? "Absent" : Boolean.TRUE.equals(line.get("is_pass")) ? "Passed" : "Not passed");
            out.add(row);
        }
        return out;
    }

    private byte[] render(String school, String title, List<String> details, List<Column> columns, List<List<String>> rows,
            List<String> summary, Object verification) {
        try (PDDocument document = new PDDocument(); ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            Canvas c = new Canvas(document);
            if (!"-".equals(school)) c.line(school, c.bold, 16, MARGIN, 24);
            c.line(title, c.bold, 13, MARGIN, 14);
            c.rule();
            c.y -= 18;
            for (int i = 0; i < details.size(); i += 2) {
                c.room(16);
                c.text(details.get(i), c.regular, 10, MARGIN, WIDTH / 2 - 10);
                if (i + 1 < details.size()) c.text(details.get(i + 1), c.regular, 10, MARGIN + WIDTH / 2, WIDTH / 2);
                c.y -= 16;
            }
            c.y -= 12;
            if (rows.isEmpty()) {
                c.line("No approved marks yet.", c.regular, 10, MARGIN, 20);
            } else {
                c.tableRow(columns, columns.stream().map(Column::heading).toList(), true);
                for (List<String> row : rows) {
                    if (c.room(ROW + 10)) c.tableRow(columns, columns.stream().map(Column::heading).toList(), true);
                    c.tableRow(columns, row, false);
                }
            }
            c.y -= 8;
            for (String item : summary) { c.room(16); c.line(item, c.bold, 10, MARGIN, 16); }
            c.y -= 10;
            if (verification != null) { c.room(14); c.line("Verification reference: " + verification, c.regular, 7, MARGIN, 12); }
            c.room(14);
            c.line("This document was made by computer and needs no signature.", c.regular, 8, MARGIN, 12);
            c.stream.close();
            document.save(output);
            return output.toByteArray();
        } catch (IOException ex) {
            throw new IllegalStateException("The academic PDF could not be created. Contact the examination office.", ex);
        }
    }

    /** The page being written, and how far down it we are. */
    private static final class Canvas {
        final PDDocument document;
        final PDType1Font regular = new PDType1Font(Standard14Fonts.FontName.HELVETICA);
        final PDType1Font bold = new PDType1Font(Standard14Fonts.FontName.HELVETICA_BOLD);
        PDPageContentStream stream;
        float y;

        Canvas(PDDocument document) throws IOException { this.document = document; newPage(); }

        void newPage() throws IOException {
            if (stream != null) stream.close();
            PDPage page = new PDPage(PDRectangle.A4);
            document.addPage(page);
            stream = new PDPageContentStream(document, page);
            y = PDRectangle.A4.getHeight() - 64;
        }

        /** Starts a new page when {@code height} does not fit; true when it did. */
        boolean room(float height) throws IOException {
            if (y - height >= MARGIN) return false;
            newPage();
            return true;
        }

        void text(String value, PDType1Font font, float size, float x, float max) throws IOException {
            stream.beginText();
            stream.setFont(font, size);
            stream.newLineAtOffset(x, y);
            stream.showText(fit(value, font, size, max));
            stream.endText();
        }

        void line(String value, PDType1Font font, float size, float x, float drop) throws IOException {
            text(value, font, size, x, WIDTH);
            y -= drop;
        }

        void rule() throws IOException {
            stream.setLineWidth(0.6f);
            stream.moveTo(MARGIN, y);
            stream.lineTo(MARGIN + WIDTH, y);
            stream.stroke();
        }

        void tableRow(List<Column> columns, List<String> cells, boolean heading) throws IOException {
            PDType1Font font = heading ? bold : regular;
            float total = 0;
            for (Column column : columns) total += column.share();
            float x = MARGIN;
            for (int i = 0; i < columns.size(); i++) {
                float width = WIDTH * columns.get(i).share() / total, inner = width - 10;
                String value = fit(cells.get(i), font, 9.5f, inner);
                float left = columns.get(i).number() ? x + 5 + inner - font.getStringWidth(value) / 1000 * 9.5f : x + 5;
                text(value, font, 9.5f, left, inner);
                x += width;
            }
            y -= 7;
            rule();
            y -= ROW - 7;
        }

        /** Shortens a value that is wider than its column. */
        static String fit(String value, PDType1Font font, float size, float max) throws IOException {
            String shown = printable(value);
            if (font.getStringWidth(shown) / 1000 * size <= max) return shown;
            while (shown.length() > 1 && font.getStringWidth(shown + "...") / 1000 * size > max) shown = shown.substring(0, shown.length() - 1);
            return shown + "...";
        }
    }

    private static List<Map<?, ?>> lines(Map<String, Object> source) {
        List<Map<?, ?>> out = new ArrayList<>();
        if (source.get("lines") instanceof List<?> raw) for (Object item : raw) if (item instanceof Map<?, ?> line) out.add(line);
        return out;
    }

    private static void add(List<String> out, String label, Object value) {
        if (value != null && !String.valueOf(value).isBlank()) out.add(label + ": " + value);
    }

    private static Object first(Map<String, Object> source, String key, String other) {
        Object value = source.get(key);
        return value == null || String.valueOf(value).isBlank() ? source.get(other) : value;
    }

    private static String text(Map<?, ?> source, String key) {
        Object value = source.get(key);
        return value == null ? "-" : String.valueOf(value);
    }

    /** 44.00 is printed as 44, and 37.50 as 37.5. */
    private static String number(Object value) {
        if (value == null) return "-";
        if (!(value instanceof Number)) return String.valueOf(value);
        BigDecimal plain = new BigDecimal(value.toString()).stripTrailingZeros();
        return plain.scale() < 0 ? plain.setScale(0).toPlainString() : plain.toPlainString();
    }

    /** The school's own calendar day, for example 25 December 2026. */
    private String day(Object value) {
        Instant at = value instanceof java.sql.Timestamp t ? t.toInstant() : value instanceof OffsetDateTime o ? o.toInstant()
                : value instanceof Instant i ? i : null;
        if (at == null) return null;
        java.time.ZoneId zone = tenantClock != null && TenantContext.isSet()
                ? tenantClock.zoneFor(TenantContext.currentTenantId()) : TenantClock.DEFAULT_ZONE;
        return ExaminationService.words(LocalDate.ofInstant(at, zone));
    }

    /** The built-in PDF fonts hold Latin letters only; anything else becomes "?" instead of failing the file. */
    private static String printable(String value) {
        return value == null ? "-" : value.replaceAll("[^\\x20-\\x7E\\xA0-\\xFF]", "?");
    }
}
