package com.edu360.api.academic;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.edu360.api.academic.CollegeMarksSubmissionService.Chain;
import com.edu360.api.academic.CollegeMarksSubmissionService.Paper;
import com.edu360.api.academic.CollegeMarksSubmissionService.Section;
import com.edu360.api.academic.ExternalMarksUploadService.RowError;
import com.edu360.api.academic.ExternalMarksUploadService.UploadRequest;
import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.exception.BusinessRuleViolationException;
import com.edu360.api.exception.UnauthorizedException;
import com.edu360.api.rbac.PermissionEvaluatorService;
import com.edu360.api.rbac.ScopeType;
import com.edu360.api.tenant.IsolationMode;
import com.edu360.api.tenant.TenantContext;
import java.math.BigDecimal;
import java.sql.ResultSet;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

/** The Examination Clerk's outside marks file: every problem is reported, and nothing is saved unless all of it is right. */
class ExternalMarksUploadServiceTest {
    private final UUID tenant = UUID.randomUUID(), institution = UUID.randomUUID(), sectionId = UUID.randomUUID(), markId = UUID.randomUUID(), clerk = UUID.randomUUID();
    private final TenantPrincipal actor = new TenantPrincipal(tenant, clerk, null, "Clerk", false);
    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    private final PermissionEvaluatorService permissions = mock(PermissionEvaluatorService.class);
    private final CollegeMarksSubmissionService college = spy(new CollegeMarksSubmissionService(jdbc, permissions));
    private final ExamPatternService patterns = mock(ExamPatternService.class);
    private final ExternalMarksUploadService service = new ExternalMarksUploadService(jdbc, permissions, college, patterns);
    private Paper paper;

    @BeforeEach
    void ready() {
        TenantContext.set(tenant, IsolationMode.SHARED, null, "LIST", Set.of(institution), "EXAMINATION_CLERK", ScopeType.INSTITUTION);
        paperIs("COLLEGE", LocalDate.of(2026, 1, 1), null);
        sectionIs(new Section(sectionId, "A", 2, 2, 0, 0, 0));
        doReturn(null).when(college).latest(any(), any(), any());
        doReturn(new Chain(List.of(UUID.randomUUID()), null, "PRINCIPAL_COLLEGE")).when(college).chain(any(), any(), any());
        students("S1", "Asha", "=cmd()", "@Bala \"B\"");
        when(jdbc.queryForList(contains("INSERT INTO app.exam_mark"), eq(UUID.class), any(Object[].class))).thenReturn(List.of(markId));
    }

    @AfterEach
    void clear() { TenantContext.clear(); }

    private void paperIs(String type, LocalDate date, UUID pattern) {
        paper = new Paper(UUID.randomUUID(), institution, type, UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(),
                pattern, date, new BigDecimal("50.00"), "Optics", "Semester 1", "Final");
        doReturn(paper).when(college).paper(any(), any());
    }

    private void sectionIs(Section section) { doReturn(List.of(section)).when(college).sections(any(), any()); }

    /** code, name, code, name ... */
    @SuppressWarnings("unchecked")
    private void students(String... codeAndName) {
        when(jdbc.query(contains("FROM app.student_enrollment e"), any(RowMapper.class), any(Object[].class))).thenAnswer(call -> {
            List<Object> rows = new ArrayList<>();
            for (int i = 0; i < codeAndName.length; i += 2) {
                ResultSet rs = mock(ResultSet.class);
                doReturn(UUID.randomUUID()).when(rs).getObject(1, UUID.class);
                doReturn(codeAndName[i]).when(rs).getString(2);
                doReturn(codeAndName[i + 1]).when(rs).getString(3);
                rows.add(((RowMapper<Object>) call.getArgument(1)).mapRow(rs, i));
            }
            return rows;
        });
    }

    private Map<String, Object> run(String csv, boolean checkOnly) {
        return service.upload(tenant, actor, new UploadRequest(paper.scheduleId(), sectionId, "C:\\files\\board.csv", csv, checkOnly));
    }

    @SuppressWarnings("unchecked")
    private List<RowError> errors(String csv) { return (List<RowError>) run(csv, true).get("errors"); }

    private void refused(String code, String csv, boolean checkOnly) {
        assertThatThrownBy(() -> run(csv, checkOnly)).isInstanceOfSatisfying(BusinessRuleViolationException.class,
                e -> assertThat(e.getErrorCode()).isEqualTo(code));
        nothingSaved();
    }

    private void nothingSaved() { 
        verify(jdbc, never()).update(any(String.class), any(Object[].class));
        verify(jdbc, never()).queryForList(contains("INSERT INTO"), eq(UUID.class), any(Object[].class));
    }

    private static final String GOOD = "student_code,marks\r\ns1,41.5\r\n=cmd(),ab\r\n";

    @Test
    void checkingSavesNothing() {
        assertThat(run(GOOD, true)).containsEntry("errorCount", 0).containsEntry("rows", 2).doesNotContainKey("message");
        nothingSaved();
    }

    @Test
    void aGoodFileIsSavedAndSentWithItsName() {
        assertThat(run(GOOD, false)).extracting("message").asString().contains("2 marks were saved", "Head of Department, then the Principal");
        verify(jdbc, times(2)).queryForList(contains("INSERT INTO app.exam_mark"), eq(UUID.class), any(Object[].class));
        verify(jdbc, never()).update(contains("exam_mark_component"), any(Object[].class));
        verify(college).lock(tenant, paper.scheduleId());
        verify(college).create(eq(tenant), eq(paper), any(), eq(clerk), eq("EXAMINATION_CLERK"), any(), eq("MARKS_EXTERNAL"), eq("board.csv"));
    }

    @Test
    void everyProblemIsReportedWithItsRow() {
        assertThat(errors("student_code,marks\nS1,51\nS1,4\nX9,4\n,4\n\n=cmd(),-3")).extracting(RowError::row).containsExactly(2, 3, 4, 5, 7);
        assertThat(errors("student_code,marks\nS1,")).extracting(RowError::message)
                .containsExactly("Marks are missing for S1. Enter marks, or AB for absent.", "@Bala \"B\" (=cmd()) is not in the file.");
        assertThat(errors("student_code,marks\nS1,1.234\n=cmd(),1e1")).hasSize(2);
        nothingSaved();
    }

    @Test
    void oneBadRowMeansNothingIsSaved() { refused("EXTERNAL_MARKS_HAVE_ERRORS", "student_code,marks\nS1,40\n=cmd(),60\n", false); }

    @Test
    void theFileItselfIsChecked() {
        refused("EXTERNAL_MARKS_FILE_EMPTY", " ", true);
        refused("EXTERNAL_MARKS_FILE_EMPTY", "student_code,marks\n", true);
        assertThat(errors("code,marks\nS1,4")).singleElement().satisfies(e -> assertThat(e.message()).contains("student_code, marks"));
        assertThat(errors("student_code,marks,marks\nS1,4,5")).extracting(RowError::row).containsExactly(1);
        refused("EXTERNAL_MARKS_FILE_TYPE", "student_code,marks\nS1,\"4", true);
        refused("PAYLOAD_TOO_LARGE", "student_code,marks\n" + "S1,4\n".repeat(1001), true);
        refused("PAYLOAD_TOO_LARGE", "student_code,marks\n" + "x".repeat(ExternalMarksUploadService.MAX_BYTES), true);
        assertThatThrownBy(() -> ExternalMarksUploadService.fileName("marks.xlsx")).hasMessage("Choose a CSV file.");
    }

    @Test
    void aClosedPaperIsRefused() {
        doReturn(Map.of("status", "SUBMITTED")).when(college).latest(any(), any(), any());
        refused("MARKS_ALREADY_SUBMITTED", GOOD, true);
        doReturn(null).when(college).latest(any(), any(), any());
        sectionIs(new Section(sectionId, "A", 2, 0, 1, 0, 0));
        refused("MARKS_ALREADY_SUBMITTED", GOOD, false);
        sectionIs(new Section(sectionId, "A", 2, 0, 0, 1, 0));
        refused("MARKS_WITH_EXAMINER", GOOD, false);
    }

    @Test
    void aFuturePaperAndASchoolPaperAreRefused() {
        paperIs("COLLEGE", LocalDate.now().plusDays(3), null);
        refused("MARKS_BEFORE_EXAM_DATE", GOOD, true);
        paperIs("SCHOOL", LocalDate.of(2026, 1, 1), null);
        refused("MARKS_COLLEGE_ONLY", GOOD, true);
    }

    @Test
    void someoneWithoutTheRightIsRefusedBeforeAnythingIsRead() {
        doThrow(new UnauthorizedException("no")).when(permissions).authorize(any(), eq("MARKS_EXTERNAL_UPLOAD"), any(), any());
        assertThatThrownBy(() -> run(GOOD, true)).isInstanceOf(UnauthorizedException.class);
        verify(college, never()).sections(any(), any());
    }

    @Test
    void theTemplateNeverHoldsAFormulaAndCanBeSentBack() {
        String csv = String.valueOf(service.template(tenant, actor, paper.scheduleId(), sectionId).get("csv"));
        assertThat(csv).contains("\"S1\",\"Asha\",").contains("\"'=cmd()\",\"'@Bala \"\"B\"\"\",");
        assertThat(errors(csv.replace(",\r\n", ",10\r\n"))).isEmpty();
        assertThat(ExternalMarksUploadService.cell("  +1")).isEqualTo("\"'  +1\"");
        assertThat(ExternalMarksUploadService.cell("\tx")).startsWith("\"'");
    }

    private final UUID theory = UUID.randomUUID(), practical = UUID.randomUUID();

    /** Theory out of 30 and "=Lab, final" out of 20. */
    private void paperHasParts() {
        UUID pattern = UUID.randomUUID();
        paperIs("COLLEGE", LocalDate.of(2026, 1, 1), pattern);
        when(patterns.parts(tenant, pattern)).thenReturn(List.of(
                new ExamPatternService.Part(theory, "Theory", false, new BigDecimal("30.00"), null),
                new ExamPatternService.Part(practical, "=Lab, final", true, new BigDecimal("20.00"), null)));
    }

    @Test
    void aPaperWithPartsHasOneColumnPerPartAndTheTotalIsAddedUp() {
        paperHasParts();
        String header = "student_code,\"'=Lab, final\",theory\n";
        assertThat(run(header + "S1,20,21.5\n=cmd(),AB,AB", true)).containsEntry("errorCount", 0)
                .containsEntry("expectedHeaders", List.of("student_code", "Theory", "=Lab, final"));
        nothingSaved();
        run(header + "S1,20,21.5\n=cmd(),AB,", false);
        verify(jdbc).queryForList(contains("INSERT INTO app.exam_mark"), eq(UUID.class), any(), any(), any(), any(), eq(new BigDecimal("41.5")),
                eq(false), any(), any(), any());
        verify(jdbc).update(contains("INSERT INTO app.exam_mark_component"), any(), any(), eq(institution), eq(markId), eq(theory),
                eq(new BigDecimal("21.5")), eq(clerk), eq(clerk));
        verify(jdbc).update(contains("INSERT INTO app.exam_mark_component"), any(), any(), eq(institution), eq(markId), eq(practical),
                eq(new BigDecimal("20")), eq(clerk), eq(clerk));
        verify(jdbc).update(contains("DELETE FROM app.exam_mark_component"), eq(tenant), eq(markId));
    }

    @Test
    void everyPartIsCheckedOnItsOwn() {
        paperHasParts();
        assertThat(errors("student_code,marks\nS1,40")).singleElement()
                .satisfies(e -> assertThat(e.message()).contains("student_code, Theory, =Lab, final"));
        String header = "student_code,Theory,\"=Lab, final\"\n";
        assertThat(errors(header + "S1,31,\n=cmd(),AB,5")).extracting(RowError::message).satisfiesExactly(
                m -> assertThat(m).startsWith("Theory marks for S1 must be a number from 0 to 30"),
                m -> assertThat(m).startsWith("=Lab, final marks are missing for S1"),
                m -> assertThat(m).contains("absent (AB) in one part and has marks in another"));
        refused("EXTERNAL_MARKS_HAVE_ERRORS", header + "S1,31,4\n=cmd(),AB,AB", false);
        String template = String.valueOf(service.template(tenant, actor, paper.scheduleId(), sectionId).get("csv"));
        assertThat(template).startsWith("student_code,student_name,\"Theory\",\"'=Lab, final\"\r\n");
        assertThat(errors(template.replace(",,\r\n", ",10,5\r\n"))).isEmpty();
    }
}
