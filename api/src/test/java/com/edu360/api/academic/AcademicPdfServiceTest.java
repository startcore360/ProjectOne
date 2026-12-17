package com.edu360.api.academic;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class AcademicPdfServiceTest {
    private final AcademicPdfService service=new AcademicPdfService();

    @Test
    void rendersCollegeReportCardAsPdf() {
        byte[] pdf=service.renderReportCard(Map.of(
                "full_name","Sample Student","student_code","ST-001","sgpa",8.2,
                "cgpa",8.1,"total_credits",20,"grade_letter","A","status","PUBLISHED",
                "verification_hash","abc123"));
        assertThat(new String(pdf,0,5,StandardCharsets.US_ASCII)).isEqualTo("%PDF-");
        assertThat(pdf.length).isGreaterThan(500);
    }

    @Test
    void rendersSchoolReportCardWithoutCollegeGpaFields() throws Exception {
        java.util.Map<String,Object> schoolCard=new java.util.HashMap<>();
        schoolCard.put("full_name","Sample Student");
        schoolCard.put("student_code","ST-002");
        schoolCard.put("academic_session_label","2026-27");
        schoolCard.put("semester_label","Term 1");
        schoolCard.put("grade_letter","A");
        schoolCard.put("status","PUBLISHED");
        schoolCard.put("verification_hash","abc123");
        byte[] pdf=service.renderReportCard(schoolCard);
        try (org.apache.pdfbox.pdmodel.PDDocument document=org.apache.pdfbox.Loader.loadPDF(pdf)) {
            String text=new org.apache.pdfbox.text.PDFTextStripper().getText(document);
            assertThat(text).contains("Grade: A","Academic session: 2026-27");
            assertThat(text).doesNotContain("SGPA: null","CGPA: null");
        }
    }

    @Test
    void rendersSchoolGradeBandsAndCollegeGpaOnMarksheetPdf() {
        // Map.of allows at most 10 pairs; this marksheet has 11 fields, so build it from entries.
        byte[] pdf=service.renderMarksheet(Map.ofEntries(
                Map.entry("full_name","Sample Student"),Map.entry("admission_id","ADM-001"),Map.entry("exam_name","Term Exam"),
                Map.entry("total_marks",450),Map.entry("max_total_marks",500),Map.entry("percentage",90),
                Map.entry("overall_outcome","PASS"),Map.entry("semester_gpa",8.7),Map.entry("cgpa",8.4),
                Map.entry("scheme_name","Institution Grade Scale"),
                Map.entry("lines",List.of(Map.of("subject_name","Mathematics","marks_obtained",95,
                        "grade_label","A+","grade_points",10,"is_pass",true)))));
        assertThat(new String(pdf,0,5,StandardCharsets.US_ASCII)).isEqualTo("%PDF-");
        assertThat(pdf.length).isGreaterThan(500);
    }
}
