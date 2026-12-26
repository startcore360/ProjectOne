package com.edu360.api.academic;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.sql.Timestamp;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

import com.edu360.api.exception.ResourceNotFoundException;
import com.edu360.api.identity.StudentProfile;

/** EX-27: a student downloads only what is in their own published list. */
class StudentResultPdfServiceTest {
    private final UUID tenant = UUID.randomUUID(), institution = UUID.randomUUID(), student = UUID.randomUUID();
    private final UUID card = UUID.randomUUID(), result = UUID.randomUUID(), exam = UUID.randomUUID();
    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    private final ReportCardService cards = mock(ReportCardService.class);
    private final ResultPublicationService results = mock(ResultPublicationService.class);
    private final AcademicPdfService pdf = mock(AcademicPdfService.class);
    private final StudentProfile profile = mock(StudentProfile.class);
    private final StudentResultPdfService service = new StudentResultPdfService(jdbc, cards, results, pdf);

    @BeforeEach
    void setUp() {
        when(profile.getInstitutionId()).thenReturn(institution);
        when(profile.getStudentProfileId()).thenReturn(student);
        when(profile.getStudentCode()).thenReturn("S-1");
        when(jdbc.queryForList(contains("FROM app.report_card rc"), any(Object[].class)))
                .thenReturn(List.of(row(card)));
        when(jdbc.queryForList(contains("JOIN app.result r"), any(Object[].class))).thenReturn(List.of(row(result)));
    }

    private static Map<String, Object> row(UUID key) {
        return new HashMap<>(Map.of("item_key", key, "published_at", new Timestamp(0)));
    }

    @Test
    void reportCardIsReadForThisStudentOnly() {
        Map<String, Object> loaded = Map.of("full_name", "Asha");
        when(cards.publishedCardOf(tenant, student, card)).thenReturn(loaded);
        when(pdf.renderReportCard(loaded)).thenReturn(new byte[] {1});
        assertThat(service.render(tenant, profile, card)).containsExactly(1);
    }

    @Test
    void examResultUsesTheStudentsOwnCode() {
        Map<String, Object> sheet = Map.of("full_name", "Asha", "student_code", "S-1");
        when(jdbc.queryForList(contains("result_publication_id=?"), eq(UUID.class), any(Object[].class))).thenReturn(List.of(exam));
        when(results.publishedMarksheet(tenant, institution, exam, "S-1")).thenReturn(sheet);
        when(pdf.renderMarksheet(sheet)).thenReturn(new byte[] {2});
        assertThat(service.render(tenant, profile, result)).containsExactly(2);
    }

    @Test
    void neverHandsOutAnotherStudentsSheetWhenNumbersCollide() {
        when(jdbc.queryForList(contains("result_publication_id=?"), eq(UUID.class), any(Object[].class))).thenReturn(List.of(exam));
        when(results.publishedMarksheet(tenant, institution, exam, "S-1"))
                .thenReturn(Map.of("full_name", "Someone else", "student_code", "S-9", "admission_id", "S-1"));
        assertThatThrownBy(() -> service.render(tenant, profile, result)).isInstanceOf(ResourceNotFoundException.class);
        verifyNoInteractions(pdf);
    }

    @Test
    void anythingNotInTheirPublishedListIsNotFound() {
        assertThatThrownBy(() -> service.render(tenant, profile, UUID.randomUUID())).isInstanceOf(ResourceNotFoundException.class);
        verifyNoInteractions(cards, results, pdf);
    }
}
