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
    void rendersSchoolGradeBandsAndCollegeGpaOnMarksheetPdf() {
        byte[] pdf=service.renderMarksheet(Map.of(
                "full_name","Sample Student","admission_id","ADM-001","exam_name","Term Exam",
                "total_marks",450,"max_total_marks",500,"percentage",90,"overall_outcome","PASS",
                "semester_gpa",8.7,"cgpa",8.4,"scheme_name","Institution Grade Scale",
                "lines",List.of(Map.of("subject_name","Mathematics","marks_obtained",95,
                        "grade_label","A+","grade_points",10,"is_pass",true))));
        assertThat(new String(pdf,0,5,StandardCharsets.US_ASCII)).isEqualTo("%PDF-");
        assertThat(pdf.length).isGreaterThan(500);
    }
}
