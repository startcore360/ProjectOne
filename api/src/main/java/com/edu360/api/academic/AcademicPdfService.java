package com.edu360.api.academic;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.springframework.stereotype.Service;

/** Small, dependency-free academic PDF renderer backed by the project's existing PDFBox dependency. */
@Service
public class AcademicPdfService {
    public byte[] renderReportCard(Map<String,Object> card) {
        List<String> lines=new ArrayList<>();
        lines.add("EDU 360 - OFFICIAL REPORT CARD");
        lines.add("Student: "+value(card,"full_name"));
        lines.add("Student code: "+value(card,"student_code"));
        lines.add("Academic session: "+value(card,"academic_session_label"));
        if(card.get("semester_label")!=null) lines.add("Semester: "+value(card,"semester_label"));
        if(card.get("grade_letter")!=null) lines.add("Grade: "+value(card,"grade_letter"));
        if(card.get("sgpa")!=null) lines.add("SGPA: "+value(card,"sgpa"));
        if(card.get("cgpa")!=null) lines.add("CGPA: "+value(card,"cgpa"));
        if(card.get("total_credits")!=null) lines.add("Total credits: "+value(card,"total_credits"));
        lines.add("Status: "+value(card,"status"));
        lines.add("Published at: "+value(card,"published_at"));
        lines.add("Verification reference: "+value(card,"verification_hash"));
        return render(lines);
    }

    @SuppressWarnings("unchecked")
    public byte[] renderMarksheet(Map<String,Object> marksheet) {
        List<String> lines=new ArrayList<>();
        lines.add("EDU 360 - OFFICIAL MARKSHEET");
        lines.add("Student: "+value(marksheet,"full_name"));
        lines.add("Admission number: "+value(marksheet,"admission_id"));
        lines.add("Exam: "+value(marksheet,"exam_name"));
        lines.add("Total: "+value(marksheet,"total_marks")+" / "+value(marksheet,"max_total_marks"));
        lines.add("Percentage: "+value(marksheet,"percentage")+"%");
        lines.add("Outcome: "+value(marksheet,"overall_outcome"));
        if(marksheet.get("semester_gpa")!=null) lines.add("SGPA: "+value(marksheet,"semester_gpa"));
        if(marksheet.get("cgpa")!=null) lines.add("CGPA: "+value(marksheet,"cgpa"));
        lines.add("Grading scheme: "+value(marksheet,"scheme_name"));
        lines.add("");
        lines.add("SUBJECT | MARKS | GRADE BAND | GRADE POINTS | RESULT");
        Object raw=marksheet.get("lines");
        if(raw instanceof List<?> rows) {
            for(Object item:rows) if(item instanceof Map<?,?> row) {
                lines.add(value(row,"subject_name")+" | "+value(row,"marks_obtained")+" | "+value(row,"grade_label")
                        +" | "+value(row,"grade_points")+" | "+(Boolean.TRUE.equals(row.get("is_pass"))?"PASS":"NOT PASSED"));
            }
        }
        return render(lines);
    }

    private byte[] render(List<String> lines) {
        try(PDDocument document=new PDDocument(); ByteArrayOutputStream output=new ByteArrayOutputStream()) {
            PDType1Font font=new PDType1Font(Standard14Fonts.FontName.HELVETICA);
            PDType1Font bold=new PDType1Font(Standard14Fonts.FontName.HELVETICA_BOLD);
            PDPage page=new PDPage();
            document.addPage(page);
            PDPageContentStream stream=new PDPageContentStream(document,page);
            float y=750;
            for(int i=0;i<lines.size();i++) {
                if(y<55) {
                    stream.close();
                    page=new PDPage(); document.addPage(page);
                    stream=new PDPageContentStream(document,page); y=750;
                }
                stream.beginText();
                stream.setFont(i==0?bold:font,i==0?16:10);
                stream.newLineAtOffset(48,y);
                stream.showText(pdfText(lines.get(i)));
                stream.endText();
                y-=18;
            }
            stream.close();
            document.save(output);
            return output.toByteArray();
        } catch(Exception ex) {
            throw new IllegalStateException("The academic PDF could not be created. Contact the examination office.",ex);
        }
    }

    private static String value(Map<?,?> map,String key) {
        Object value=map.get(key); return value==null?"-":String.valueOf(value);
    }

    private static String pdfText(String value) {
        if(value==null) return "-";
        String ascii=value.replaceAll("[^\\x20-\\x7E]","?");
        return ascii.length()>150?ascii.substring(0,150):ascii;
    }
}
