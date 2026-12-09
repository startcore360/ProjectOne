package com.edu360.api.imports;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import com.edu360.api.identity.PersonValues;
import com.edu360.api.identity.StudentEnrollmentService;
import com.edu360.api.imports.dto.ImportTemplateResponse;

/**
 * WHAT: the one definition of the "students and guardians" file: every column, whether it is required, what to
 * write in it, the accepted words, and an example row that passes every check.
 * WHY: the CSV template, the Excel template and the on-screen column guide were three places that could disagree
 * with the row checks (the old example used class "8" and an admission date outside the current year). They are all
 * built from here, and the notes repeat the rules the check step enforces, so the template says what will pass.
 * HOW: {@link Example} carries what is known about the school (current year, a real class and section), so the
 * example row and the notes name the school's own values; without it, generic values are used.
 */
public final class StudentImportTemplate {

    private static final DateTimeFormatter SHOWN = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH);

    /** What the school has set up, for the example row and the notes. Any value may be null. */
    public record Example(String yearLabel, LocalDate yearStart, LocalDate yearEnd, String className,
            String sectionName, List<String> classNames) {
        public static final Example GENERIC = new Example(null, null, null, null, null, List.of());
    }

    private StudentImportTemplate() {}

    public static List<XlsxSheets.Column> columns(boolean college, Example ex) {
        String year = ex.yearLabel() == null ? "the current year" : ex.yearLabel();
        String range = ex.yearStart() == null || ex.yearEnd() == null ? ""
                : " (" + ex.yearStart().format(SHOWN) + " to " + ex.yearEnd().format(SHOWN) + ")";
        List<XlsxSheets.Column> c = new ArrayList<>();
        c.add(col("studentName", true, "The student's full name as on official records, 2 to 100 characters. Example: Asha Rao."));
        if (college) {
            c.add(col("programName", true, "The program exactly as in Setup > Academic structure, for example B.Tech Computer Science."));
            c.add(col("programYear", false, "The year of the program, for example 1. Fill programYear or semester (or both)."));
            c.add(col("semester", false, "The semester, for example 1. Fill programYear or semester (or both)."));
            c.add(col("sectionName", true, "The section in that semester, for example A."));
        } else {
            String classes = ex.classNames() == null || ex.classNames().isEmpty() ? ""
                    : " Classes set up now: " + String.join(", ", ex.classNames()) + ".";
            c.add(col("className", true, "The class exactly as in Setup > Academic structure, for example "
                    + (ex.className() == null ? "LKG or 8" : ex.className()) + "." + classes));
            c.add(col("sectionName", true, "The section in that class, for example "
                    + (ex.sectionName() == null ? "A" : ex.sectionName()) + ". It must exist in " + year + "."));
        }
        c.add(col("academicYear", false, "Leave empty to use " + year + ". Or write an active year exactly as shown in Setup, for example "
                + (ex.yearLabel() == null ? "2027-28" : ex.yearLabel()) + "."));
        c.add(col("dateOfBirth", false, "Year-month-day, for example 2014-05-12. Must be in the past and before the admission date."));
        c.add(col("admissionDate", false, "Year-month-day, for example " + exampleAdmission(ex) + ". Must be inside the academic year"
                + range + ". Empty means today, which must also be inside the year."));
        c.add(col("rollNumber", false, "Up to " + StudentEnrollmentService.MAX_ROLL_NUMBER_LENGTH
                + " characters. Each student in a section needs a different roll number. You can leave it empty and add it later."));
        c.add(col("admissionNumber", false, "Leave empty and one is made for you. If you write one: up to 40 characters, and never used before in this school (it is also the student's sign-in name)."));
        for (int g = 1; g <= 2; g++) {
            String who = g == 1 ? "Main guardian" : "Second guardian (optional)";
            c.add(col("guardian" + g + "Name", false, who + ": full name, up to 150 characters. Fill name and mobile together, or leave all guardian " + g + " columns empty."));
            c.add(new XlsxSheets.Column("guardian" + g + "Relation", false,
                    "Father, Mother, Legal guardian, Local sponsor or Other. Anything else (for example Grandfather) is saved as Other.",
                    PersonValues.RELATIONSHIP_WORDS));
            c.add(col("guardian" + g + "Mobile", false, "10 digits such as 9876543210, or with country code such as +919876543210."
                    + " A guardian already in the school (for example a brother's or sister's parent) is found by mobile and reused."
                    + (g == 2 ? " Must be different from Guardian 1's mobile." : "")));
            c.add(col("guardian" + g + "Email", false, "Needed for a new guardian, because guardians sign in with email. One email belongs to one guardian only. Can be empty for a guardian already in the school."));
        }
        c.add(new XlsxSheets.Column("gender", false, "Female, Male, Non binary or Undisclosed (F and M also work). Can be empty.", PersonValues.GENDER_WORDS));
        c.add(new XlsxSheets.Column("bloodGroup", false, "A+, A-, B+, B-, AB+, AB-, O+ or O- (B positive and B+ve also work). Can be empty.", PersonValues.BLOOD_GROUPS));
        c.add(col("allergies", false, "Up to 2000 characters. Only what the school needs to know."));
        c.add(col("medicalNote", false, "Up to 4000 characters. Only what the school needs to know."));
        c.add(col("category", false, "For example General, OBC, SC or ST. Up to 80 characters."));
        c.add(col("quota", false, "For example Regular or Management. Up to 80 characters."));
        c.add(col("previousInstitution", false, "The last school attended. Up to 200 characters."));
        c.add(col("addressLine1", false, "House and street. Up to 250 characters."));
        c.add(col("addressLine2", false, "Area or landmark. Up to 250 characters."));
        c.add(col("city", false, "City or town. Up to 100 characters."));
        c.add(col("stateRegion", false, "State or region. Up to 100 characters."));
        c.add(col("postalCode", false, "PIN or postal code. Up to 20 characters."));
        c.add(col("countryCode", false, "Two letters, for example IN for India."));
        c.add(col("emergencyContactName", false, "Who to call in an emergency. Fill name and mobile together, or leave both empty."));
        c.add(col("emergencyContactMobile", false, "10 digits such as 9876543210, or with country code such as +919876543210."));
        c.add(col("emergencyContactRelationship", false, "For example Uncle or Neighbour. Up to 60 characters."));
        return List.copyOf(c);
    }

    /** A row that passes every check for this school (given a class and section that exist). */
    public static List<String> sample(boolean college, Example ex) {
        List<String> row = new ArrayList<>();
        row.add("Asha Rao");
        if (college) {
            row.addAll(List.of("B.Tech Computer Science", "1", "1", "A"));
        } else {
            row.add(ex.className() == null ? "LKG" : ex.className());
            row.add(ex.sectionName() == null ? "A" : ex.sectionName());
        }
        LocalDate admission = LocalDate.parse(exampleAdmission(ex));
        row.addAll(List.of("", admission.minusYears(college ? 18 : 5).toString(), admission.toString(), "1", "",
                "Ramesh Rao", "Father", "9876543210", "ramesh.rao@example.com",
                "Meera Rao", "Mother", "9876543211", "meera.rao@example.com",
                "Female", "B+", "", "", "General", "Regular", "", "12 Lake View Road", "Near City Park",
                "Bengaluru", "Karnataka", "560001", "IN", "Ramesh Rao", "9876543210", "Father"));
        return List.copyOf(row);
    }

    public static List<String> headers(boolean college) {
        return columns(college, Example.GENERIC).stream().map(XlsxSheets.Column::header).toList();
    }

    public static List<ImportTemplateResponse.ColumnGuide> guide(boolean college, Example ex) {
        return columns(college, ex).stream()
                .map(c -> new ImportTemplateResponse.ColumnGuide(c.header(), c.required(), c.note(), c.choices()))
                .toList();
    }

    /** The lines at the top of the Excel "Instructions" sheet. */
    public static List<String> instructions(Example ex) {
        return List.of(
                "How to fill this file",
                "1. One student per row, from row 2. Keep the header row as it is. Put the guardians on the same row as the student.",
                "2. Orange columns are required. Grey columns are optional: leave them empty if you do not know.",
                "3. Dates as year-month-day, for example 2014-05-12. Every cell is set to Text, so Excel keeps them as you type them.",
                "4. Mobiles as 10 digits (9876543210) or with country code (+919876543210).",
                "5. Use the dropdowns where a column has one.",
                "6. Upload this .xlsx file as it is. Nothing is added until you check the file and press Add.",
                ex.yearLabel() == null ? "" : "7. The current academic year is " + ex.yearLabel()
                        + (ex.yearStart() == null ? "" : ", from " + ex.yearStart().format(SHOWN) + " to " + ex.yearEnd().format(SHOWN)) + ".",
                "");
    }

    /** The year's start (or today when that is inside the year), else a fixed example date. */
    private static String exampleAdmission(Example ex) {
        if (ex.yearStart() == null) return "2027-06-01";
        LocalDate today = LocalDate.now();
        boolean todayInside = !today.isBefore(ex.yearStart()) && (ex.yearEnd() == null || !today.isAfter(ex.yearEnd()));
        return (todayInside ? today : ex.yearStart()).toString();
    }

    private static XlsxSheets.Column col(String header, boolean required, String note) {
        return new XlsxSheets.Column(header, required, note, List.of());
    }
}
