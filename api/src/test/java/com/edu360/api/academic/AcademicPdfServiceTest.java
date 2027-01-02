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

    private static String text(byte[] pdf) throws Exception {
        try (org.apache.pdfbox.pdmodel.PDDocument document=org.apache.pdfbox.Loader.loadPDF(pdf)) {
            return new org.apache.pdfbox.text.PDFTextStripper().getText(document);
        }
    }

    private static Map<String,Object> line(String subject,Object marks,boolean absent,boolean pass) {
        Map<String,Object> line=new java.util.HashMap<>();
        line.put("exam_name","Mid-term"); line.put("subject_name",subject); line.put("marks_obtained",marks);
        line.put("max_marks",new java.math.BigDecimal("50.00")); line.put("pass_marks",new java.math.BigDecimal("20.00"));
        line.put("is_absent",absent); line.put("is_pass",pass);
        return line;
    }

    private static Map<String,Object> school() {
        Map<String,Object> m=new java.util.HashMap<>();
        m.put("institution_name","Green Valley School"); m.put("institution_type","SCHOOL"); m.put("full_name","Asha Rao");
        m.put("student_code","GV-2026-0001"); m.put("class_section","LKG-A"); m.put("class_name","LKG"); m.put("section_name","A");
        m.put("exam_name","Mid-term"); m.put("status","PUBLISHED");
        m.put("published_at",java.sql.Timestamp.from(java.time.Instant.parse("2026-12-25T20:00:00Z")));
        m.put("total_marks",new java.math.BigDecimal("44.50")); m.put("max_total_marks",new java.math.BigDecimal("100.00"));
        m.put("percentage",new java.math.BigDecimal("44.50")); m.put("overall_outcome","FAIL"); m.put("total_credits",0);
        m.put("lines",List.of(line("English",new java.math.BigDecimal("44.50"),false,true),line("Mathematics",null,true,false)));
        return m;
    }

    @Test
    void schoolReportCardShowsSubjectsTotalAndResultButNoCollegeFields() throws Exception {
        String text=text(service.renderReportCard(school()));
        assertThat(text).contains("Green Valley School","Report card","Asha Rao","GV-2026-0001","LKG-A","English","44.5",
                "Mathematics","Absent","Total: 44.5 out of 100","Percentage: 44.5%","Result: Not passed","Published on: 26 December 2026");
        assertThat(text).doesNotContain("SGPA","CGPA","credits","FAIL","2026-12-25");
    }

    @Test
    void marksheetFallsBackToTheStudentCodeAndUsesTheScreenWords() throws Exception {
        String text=text(service.renderMarksheet(school()));
        assertThat(text).contains("Green Valley School","Marksheet","Admission number: GV-2026-0001","Class: LKG-A","Exam: Mid-term","Not passed");
        assertThat(text).doesNotContain("Admission number: -","FAIL"," | ","Grade");
    }

    @Test
    void aLongReportRunsOverSeveralPagesWithTheHeadingRepeated() throws Exception {
        Map<String,Object> card=school();
        List<Map<String,Object>> lines=new java.util.ArrayList<>();
        for(int i=0;i<90;i++) lines.add(line("Subject "+i+" with a very long name that does not fit in the column",10,false,false));
        card.put("lines",lines);
        byte[] pdf=service.renderReportCard(card);
        try (org.apache.pdfbox.pdmodel.PDDocument document=org.apache.pdfbox.Loader.loadPDF(pdf)) {
            assertThat(document.getNumberOfPages()).isGreaterThan(2);
        }
        assertThat(text(pdf).split("Out of",-1).length-1).isEqualTo(3);
        assertThat(text(pdf)).contains("Subject 89");
    }
}
