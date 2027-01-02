package com.edu360.api.imports;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.regex.Pattern;

import org.springframework.jdbc.core.JdbcTemplate;

/**
 * WHAT: the optional personal details a staff import row may carry: date of birth, gender, blood group, family name,
 * marital status, nationality, second email and mobile, full address, last 4 of an ID, emergency contact, allergies and
 * a medical note.
 * HOW: read by column name, so old files without these columns still import. Each value is checked in plain words and
 * written to app.staff_profile (migration 144 + 131). Blank means "not given" and never clears an existing value.
 * WHY: schools asked for one file that holds everything about a staff member. Salary and bank are deliberately NOT here:
 * they need approval (staff_salary_assignment / staff_payout_bank_revision) and are entered on the staff page.
 */
public record StaffImportDetails(
        String dateOfBirth, String gender, String bloodGroup, String fatherOrSpouseName, String maritalStatus,
        String nationality, String personalEmail, String alternateMobile, String addressLine1, String addressLine2,
        String city, String state, String postalCode, String country, String idLast4, String emergencyContactName,
        String emergencyContactRelationship, String emergencyContactMobile, String allergies, String medicalNote,
        String staffCategory) {

    /** Column name, then a short note for the instructions sheet. Order is the order in the template. */
    public static final List<Map.Entry<String, String>> COLUMNS = List.of(
            Map.entry("dateOfBirth", "Date as YYYY-MM-DD, e.g. 1988-04-21."),
            Map.entry("gender", "Female, Male, Non binary or Undisclosed (F and M also work)."),
            Map.entry("bloodGroup", "A+, A-, B+, B-, AB+, AB-, O+ or O- (B positive and B+ve also work)."),
            Map.entry("fatherOrSpouseName", "Father's or spouse's full name."),
            Map.entry("maritalStatus", "Single, Married, Widowed, Divorced or Undisclosed."),
            Map.entry("nationality", "For example Indian."),
            Map.entry("personalEmail", "A second email, if different from the sign-in email."),
            Map.entry("alternateMobile", "A second mobile: 10 digits such as 9876543210, or with country code such as +919876543210."),
            Map.entry("addressLine1", "House, street."),
            Map.entry("addressLine2", "Area, landmark."),
            Map.entry("city", "City or town."),
            Map.entry("state", "State or region."),
            Map.entry("postalCode", "PIN or postal code."),
            Map.entry("country", "Two-letter code, e.g. IN."),
            Map.entry("idLast4", "Only the LAST 4 characters of an ID such as Aadhaar. Never the full number."),
            Map.entry("emergencyContactName", "Who to call in an emergency."),
            Map.entry("emergencyContactRelationship", "For example Spouse, Father, Sister."),
            Map.entry("emergencyContactMobile", "10 digits such as 9876543210, or with country code such as +919876543210. Needs the name too."),
            Map.entry("allergies", "Optional. Only what the school needs to know."),
            Map.entry("medicalNote", "Optional. Only what the school needs to know."),
            Map.entry("staffCategory", "Teaching, Non-teaching or Contract. Used for leave and salary rules. Leave empty to set it from the role."));

    /** Dropdown words for the staff category (DOC-6). */
    public static final List<String> CATEGORIES = List.of("Teaching", "Non-teaching", "Contract");

    /** TEACHING, NON_TEACHING or CONTRACT; null when empty or not one of them. */
    public String categoryCode() {
        if (blank(staffCategory)) return null;
        String code = staffCategory.trim().toUpperCase(Locale.ROOT).replaceAll("[\\s_-]+", "_");
        return List.of("TEACHING", "NON_TEACHING", "CONTRACT").contains(code) ? code : null;
    }

    /** Dropdown words in the Excel template; PersonValues turns each into the stored value. */
    public static final List<String> GENDERS = com.edu360.api.identity.PersonValues.GENDER_WORDS;
    public static final List<String> BLOOD_GROUPS = com.edu360.api.identity.PersonValues.BLOOD_GROUPS;
    public static final List<String> MARITAL = com.edu360.api.identity.PersonValues.MARITAL_WORDS;

    private static final Pattern EMAIL = Pattern.compile("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$");
    private static final Pattern MOBILE = Pattern.compile("^\\+[1-9][0-9]{7,14}$");
    private static final Pattern POSTAL = Pattern.compile("^[0-9A-Za-z -]{3,12}$");
    private static final Pattern LAST4 = Pattern.compile("^[0-9A-Za-z]{4}$");

    /** Reads the details by column name; {@code get} returns null when the file has no such column. */
    public static StaffImportDetails read(Function<String, String> get) {
        return new StaffImportDetails(get.apply("dateOfBirth"), get.apply("gender"), get.apply("bloodGroup"),
                get.apply("fatherOrSpouseName"), get.apply("maritalStatus"), get.apply("nationality"),
                get.apply("personalEmail"), get.apply("alternateMobile"), get.apply("addressLine1"),
                get.apply("addressLine2"), get.apply("city"), get.apply("state"), get.apply("postalCode"),
                get.apply("country"), get.apply("idLast4"), get.apply("emergencyContactName"),
                get.apply("emergencyContactRelationship"), get.apply("emergencyContactMobile"),
                get.apply("allergies"), get.apply("medicalNote"), get.apply("staffCategory"));
    }

    /** Problems in plain words; empty when the row is fine. */
    public List<StaffCsvRowValidator.Issue> validate() {
        List<StaffCsvRowValidator.Issue> issues = new ArrayList<>();
        if (!blank(dateOfBirth)) {
            LocalDate dob = date(dateOfBirth);
            if (dob == null) issue(issues, "dateOfBirth", "INVALID_DATE", "Date of birth '" + dateOfBirth.trim() + "' is not in the right format. Write it as year-month-day, for example 1988-04-21. Excel often changes dates when you save a CSV: use the Excel template, or set the column to Text.");
            else if (dob.isAfter(LocalDate.now().minusYears(16)) || dob.isBefore(LocalDate.now().minusYears(100)))
                issue(issues, "dateOfBirth", "DATE_OF_BIRTH_OUT_OF_RANGE", "Check the date of birth: staff must be between 16 and 100 years old.");
        }
        if (!com.edu360.api.identity.PersonValues.isGender(gender))
            issue(issues, "gender", "INVALID_CHOICE", "Gender '" + gender.trim() + "' is not one we can save. " + com.edu360.api.identity.PersonValues.GENDER_HELP);
        if (!com.edu360.api.identity.PersonValues.isBloodGroup(bloodGroup))
            issue(issues, "bloodGroup", "INVALID_CHOICE", "Blood group '" + bloodGroup.trim() + "' is not one we can save. " + com.edu360.api.identity.PersonValues.BLOOD_GROUP_HELP);
        if (!com.edu360.api.identity.PersonValues.isMaritalStatus(maritalStatus))
            issue(issues, "maritalStatus", "INVALID_CHOICE", "Marital status '" + maritalStatus.trim() + "' is not one we can save. " + com.edu360.api.identity.PersonValues.MARITAL_HELP);
        if (!blank(staffCategory) && categoryCode() == null)
            issue(issues, "staffCategory", "INVALID_CHOICE", "Staff category '" + staffCategory.trim() + "' is not one we know. Use Teaching, Non-teaching or Contract, or leave it empty.");
        length(issues, "fatherOrSpouseName", fatherOrSpouseName, 150);
        length(issues, "nationality", nationality, 80);
        length(issues, "addressLine1", addressLine1, 200);
        length(issues, "addressLine2", addressLine2, 200);
        length(issues, "city", city, 100);
        length(issues, "state", state, 100);
        length(issues, "emergencyContactName", emergencyContactName, 150);
        length(issues, "emergencyContactRelationship", emergencyContactRelationship, 60);
        length(issues, "allergies", allergies, 500);
        length(issues, "medicalNote", medicalNote, 1000);
        if (!blank(personalEmail) && (!EMAIL.matcher(personalEmail.trim()).matches() || personalEmail.trim().length() > 254))
            issue(issues, "personalEmail", "INVALID_EMAIL", "Enter a valid second email, for example name@example.com.");
        if (!blank(alternateMobile) && mobile(alternateMobile) == null)
            issue(issues, "alternateMobile", "INVALID_MOBILE", "Second mobile '" + alternateMobile.trim() + "' is not a mobile number. " + com.edu360.api.identity.PersonValues.MOBILE_HELP);
        if (!blank(emergencyContactMobile) && mobile(emergencyContactMobile) == null)
            issue(issues, "emergencyContactMobile", "INVALID_MOBILE", "Emergency mobile '" + emergencyContactMobile.trim() + "' is not a mobile number. " + com.edu360.api.identity.PersonValues.MOBILE_HELP);
        if (!blank(emergencyContactMobile) && blank(emergencyContactName))
            issue(issues, "emergencyContactName", "REQUIRED_FIELD", "Add the emergency contact's name next to their mobile.");
        if (!blank(postalCode) && !POSTAL.matcher(postalCode.trim()).matches())
            issue(issues, "postalCode", "INVALID_POSTAL_CODE", "Enter a PIN or postal code of 3 to 12 letters or digits.");
        if (!blank(country) && !country.trim().matches("^[A-Za-z]{2}$"))
            issue(issues, "country", "INVALID_COUNTRY", "Use the two-letter country code, for example IN.");
        if (!blank(idLast4)) {
            String v = idLast4.trim().replaceAll("\\s", "");
            if (v.length() > 4) issue(issues, "idLast4", "FULL_ID_NOT_ALLOWED", "Enter only the last 4 characters of the ID, never the full number.");
            else if (!LAST4.matcher(v).matches()) issue(issues, "idLast4", "INVALID_ID_LAST4", "Enter exactly the last 4 letters or digits of the ID.");
        }
        return issues;
    }

    /** Writes only the values given. Call after the staff profile exists, inside the row's transaction. */
    public void save(JdbcTemplate jdbc, UUID tenantId, UUID staffProfileId, UUID actorId) {
        jdbc.update("""
                update app.staff_profile set
                  date_of_birth = coalesce(?, date_of_birth),
                  gender = coalesce(?, gender),
                  blood_group = coalesce(?, blood_group),
                  father_or_spouse_name = coalesce(?, father_or_spouse_name),
                  marital_status = coalesce(?, marital_status),
                  nationality = coalesce(?, nationality),
                  personal_email = coalesce(?, personal_email),
                  personal_mobile = coalesce(?, personal_mobile),
                  address_line1 = coalesce(?, address_line1),
                  address_line2 = coalesce(?, address_line2),
                  city = coalesce(?, city),
                  state_region = coalesce(?, state_region),
                  postal_code = coalesce(?, postal_code),
                  country_code = coalesce(?, country_code),
                  national_id_last4 = coalesce(?, national_id_last4),
                  emergency_contact_name = coalesce(?, emergency_contact_name),
                  emergency_contact_relationship = coalesce(?, emergency_contact_relationship),
                  emergency_contact_mobile = coalesce(?, emergency_contact_mobile),
                  allergies = coalesce(?, allergies),
                  medical_note = coalesce(?, medical_note),
                  updated_by = ?
                where tenant_id = ? and staff_profile_id = ?
                """,
                blank(dateOfBirth) ? null : date(dateOfBirth),
                com.edu360.api.identity.PersonValues.gender(gender), com.edu360.api.identity.PersonValues.bloodGroup(bloodGroup),
                text(fatherOrSpouseName), com.edu360.api.identity.PersonValues.maritalStatus(maritalStatus), text(nationality),
                blank(personalEmail) ? null : personalEmail.trim().toLowerCase(Locale.ROOT),
                blank(alternateMobile) ? null : mobile(alternateMobile),
                text(addressLine1), text(addressLine2), text(city), text(state), text(postalCode), upper(country),
                blank(idLast4) ? null : idLast4.trim().replaceAll("\\s", "").toUpperCase(Locale.ROOT),
                text(emergencyContactName), text(emergencyContactRelationship),
                blank(emergencyContactMobile) ? null : mobile(emergencyContactMobile),
                text(allergies), text(medicalNote), actorId, tenantId, staffProfileId);
    }

    /** "+91 98765-43210" or a 10-digit Indian number becomes +919876543210; anything else is null. */
    static String mobile(String value) {
        return com.edu360.api.identity.PersonValues.mobile(value);
    }

    static LocalDate date(String value) {
        try {
            return LocalDate.parse(value.trim());
        } catch (DateTimeParseException e) {
            return null;
        }
    }


    private static void length(List<StaffCsvRowValidator.Issue> issues, String field, String value, int max) {
        if (!blank(value) && value.trim().length() > max)
            issue(issues, field, "TOO_LONG", "This is too long: use at most " + max + " characters (it has " + value.trim().length() + ").");
    }

    private static void issue(List<StaffCsvRowValidator.Issue> issues, String field, String code, String message) {
        issues.add(new StaffCsvRowValidator.Issue(field, code, message));
    }

    private static boolean blank(String v) { return v == null || v.isBlank(); }
    private static String text(String v) { return blank(v) ? null : v.trim(); }
    private static String upper(String v) { return blank(v) ? null : v.trim().toUpperCase(Locale.ROOT); }
}
