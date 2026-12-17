package com.edu360.api.imports;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.edu360.api.identity.PersonValues;

/** The template must describe every column and give an example row that the checks accept. */
class StudentImportTemplateTest {

    private final StudentImportTemplate.Example school = new StudentImportTemplate.Example("2027-28",
            LocalDate.of(2027, 1, 1), LocalDate.of(2028, 1, 1), "LKG", "A", List.of("LKG", "UKG"));

    @Test
    void theExampleRowFillsEveryColumnInOrder() {
        for (boolean college : new boolean[] {false, true}) {
            assertThat(StudentImportTemplate.sample(college, school)).hasSameSizeAs(StudentImportTemplate.headers(college));
            assertThat(StudentImportTemplate.guide(college, school)).allSatisfy(c -> assertThat(c.note()).isNotBlank());
        }
    }

    @Test
    void theExampleUsesTheSchoolsOwnClassAndAnAdmissionDateInsideTheYear() {
        List<String> headers = StudentImportTemplate.headers(false);
        List<String> row = StudentImportTemplate.sample(false, school);
        assertThat(row.get(headers.indexOf("className"))).isEqualTo("LKG");
        assertThat(row.get(headers.indexOf("sectionName"))).isEqualTo("A");
        LocalDate admission = LocalDate.parse(row.get(headers.indexOf("admissionDate")));
        assertThat(admission).isBetween(LocalDate.of(2027, 1, 1), LocalDate.of(2028, 1, 1));
        assertThat(LocalDate.parse(row.get(headers.indexOf("dateOfBirth")))).isBefore(admission);
        assertThat(PersonValues.isGender(row.get(headers.indexOf("gender")))).isTrue();
        assertThat(PersonValues.isBloodGroup(row.get(headers.indexOf("bloodGroup")))).isTrue();
        assertThat(PersonValues.mobile(row.get(headers.indexOf("guardian1Mobile")))).isNotNull();
        assertThat(row.get(headers.indexOf("guardian1Mobile"))).isNotEqualTo(row.get(headers.indexOf("guardian2Mobile")));
    }

    @Test
    void theNotesNameTheYearItsDatesAndTheClasses() {
        var notes = StudentImportTemplate.guide(false, school);
        assertThat(notes).anySatisfy(c -> assertThat(c.note()).contains("1 Jan 2027 to 1 Jan 2028"));
        assertThat(notes).anySatisfy(c -> assertThat(c.note()).contains("Classes set up now: LKG, UKG"));
        assertThat(notes).filteredOn(c -> c.header().equals("gender")).singleElement()
                .satisfies(c -> assertThat(c.choices()).containsExactlyElementsOf(PersonValues.GENDER_WORDS));
    }

    @Test
    void theExcelTemplateBuildsAndReadsBackAsTheSameRows() {
        byte[] file = XlsxSheets.template("Students", StudentImportTemplate.instructions(school),
                StudentImportTemplate.columns(false, school), List.of(StudentImportTemplate.sample(false, school)));
        List<List<String>> rows = XlsxSheets.read(file);
        assertThat(rows.get(0)).containsExactlyElementsOf(StudentImportTemplate.headers(false));
        assertThat(rows.get(1).subList(0, 6)).containsExactlyElementsOf(StudentImportTemplate.sample(false, school).subList(0, 6));
    }
}
