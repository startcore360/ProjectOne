package com.edu360.api.academic;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.edu360.api.exception.ResourceNotFoundException;
import com.edu360.api.identity.StudentProfile;

/**
 * WHAT: the PDF of one published result or report card, for the student it belongs to (EX-27) or their linked parent (TPA-25).
 *
 * HOW: itemKey must be in the student's own published list ({@link PublishedResultsReader#forStudent}), the same
 * list the Results page shows. So a draft, a withdrawn result or another student's result is always "not found".
 * The caller must already have proven the student is the signed-in person or their linked child, and authorized RESULT_VIEW_OWN.
 */
@Service
public class StudentResultPdfService {
    private final JdbcTemplate jdbc;
    private final ReportCardService reportCards;
    private final ResultPublicationService results;
    private final AcademicPdfService pdf;

    public StudentResultPdfService(JdbcTemplate jdbc, ReportCardService reportCards, ResultPublicationService results,
            AcademicPdfService pdf) {
        this.jdbc = jdbc;
        this.reportCards = reportCards;
        this.results = results;
        this.pdf = pdf;
    }

    @Transactional(readOnly = true)
    public byte[] render(UUID tenantId, StudentProfile student, UUID itemKey) {
        Map<String, Object> row = new PublishedResultsReader(jdbc)
                .forStudent(tenantId, student.getInstitutionId(), student.getStudentProfileId()).stream()
                .filter(r -> itemKey.equals(r.get("item_key"))).findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("This result is not published."));
        if ("REPORT_CARD".equals(row.get("kind"))) {
            return pdf.renderReportCard(reportCards.publishedCardOf(tenantId, student.getStudentProfileId(), itemKey));
        }
        // An exam row is keyed by its publication (exam cycle) or by the result itself (older results).
        List<UUID> exam = jdbc.queryForList("""
                SELECT exam_cycle_id FROM app.result_publication
                 WHERE tenant_id=? AND result_publication_id=? AND exam_cycle_id IS NOT NULL
                UNION ALL
                SELECT exam_id FROM app.result WHERE tenant_id=? AND result_id=?
                """, UUID.class, tenantId, itemKey, tenantId, itemKey);
        if (exam.isEmpty()) throw new ResourceNotFoundException("This result is not published.");
        java.util.Map<String, Object> sheet = results.publishedMarksheet(tenantId, student.getInstitutionId(), exam.get(0),
                student.getStudentCode());
        // That lookup also matches admission numbers, so another student's number could equal this student's code.
        if (!student.getStudentCode().equals(sheet.get("student_code"))) {
            throw new ResourceNotFoundException("This result is not published.");
        }
        return pdf.renderMarksheet(sheet);
    }
}
