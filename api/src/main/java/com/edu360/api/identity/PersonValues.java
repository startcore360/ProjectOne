package com.edu360.api.identity;

import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * WHAT: one place that turns what people type ("Female", "b +ve", "98765 43210", "Legal guardian") into the
 * exact values the database accepts (FEMALE, B+, +919876543210, LEGAL_GUARDIAN), for students, guardians and staff.
 * WHY: the import check step and the save step used different rules, so a file could pass the check and then fail
 * at save time with a database error (gender 'Female' against ck_student_profile_gender, 2026-12-08). Both steps,
 * and the single-student form, now call these methods, so "ready" always means "will save".
 * HOW: each method returns the stored value, or null when the input is empty or not recognised; the is* methods
 * say whether a value is acceptable (empty counts as acceptable: every one of these columns is optional).
 */
public final class PersonValues {

    /** What the database accepts, in the order shown to people. */
    public static final List<String> GENDERS = List.of("FEMALE", "MALE", "NON_BINARY", "UNDISCLOSED");
    public static final List<String> BLOOD_GROUPS = List.of("A+", "A-", "B+", "B-", "AB+", "AB-", "O+", "O-");
    public static final List<String> MARITAL_STATUSES = List.of("SINGLE", "MARRIED", "WIDOWED", "DIVORCED", "UNDISCLOSED");
    public static final List<String> RELATIONSHIPS = List.of("FATHER", "MOTHER", "LEGAL_GUARDIAN", "LOCAL_SPONSOR", "OTHER");

    /** The words shown in templates and dropdowns. Every one of them is accepted on upload. */
    public static final List<String> GENDER_WORDS = List.of("Female", "Male", "Non binary", "Undisclosed");
    public static final List<String> MARITAL_WORDS = List.of("Single", "Married", "Widowed", "Divorced", "Undisclosed");
    public static final List<String> RELATIONSHIP_WORDS = List.of("Father", "Mother", "Legal guardian", "Local sponsor", "Other");

    public static final String GENDER_HELP = "Use Female, Male, Non binary or Undisclosed (F and M also work), or leave it empty.";
    public static final String BLOOD_GROUP_HELP = "Use one of A+, A-, B+, B-, AB+, AB-, O+ or O- (B positive and B+ve also work), or leave it empty.";
    public static final String MARITAL_HELP = "Use Single, Married, Widowed, Divorced or Undisclosed, or leave it empty.";
    public static final String MOBILE_HELP = "Write a 10-digit mobile such as 9876543210, or the full number with country code such as +919876543210.";

    private static final Map<String, String> GENDER_ALIASES = Map.ofEntries(
            Map.entry("FEMALE", "FEMALE"), Map.entry("F", "FEMALE"),
            Map.entry("MALE", "MALE"), Map.entry("M", "MALE"),
            Map.entry("NON_BINARY", "NON_BINARY"), Map.entry("NONBINARY", "NON_BINARY"),
            Map.entry("UNDISCLOSED", "UNDISCLOSED"), Map.entry("PREFER_NOT_TO_SAY", "UNDISCLOSED"),
            Map.entry("NOT_DISCLOSED", "UNDISCLOSED"));
    private static final Map<String, String> MARITAL_ALIASES = Map.ofEntries(
            Map.entry("SINGLE", "SINGLE"), Map.entry("UNMARRIED", "SINGLE"),
            Map.entry("MARRIED", "MARRIED"),
            Map.entry("WIDOWED", "WIDOWED"), Map.entry("WIDOW", "WIDOWED"), Map.entry("WIDOWER", "WIDOWED"),
            Map.entry("DIVORCED", "DIVORCED"),
            Map.entry("UNDISCLOSED", "UNDISCLOSED"), Map.entry("PREFER_NOT_TO_SAY", "UNDISCLOSED"));
    private static final Map<String, String> RELATIONSHIP_ALIASES = Map.ofEntries(
            Map.entry("FATHER", "FATHER"), Map.entry("MOTHER", "MOTHER"),
            Map.entry("LEGAL_GUARDIAN", "LEGAL_GUARDIAN"), Map.entry("GUARDIAN", "LEGAL_GUARDIAN"),
            Map.entry("LOCAL_SPONSOR", "LOCAL_SPONSOR"), Map.entry("SPONSOR", "LOCAL_SPONSOR"),
            Map.entry("LOCAL_GUARDIAN", "LOCAL_SPONSOR"), Map.entry("OTHER", "OTHER"));

    private PersonValues() {}

    /** FEMALE, MALE, NON_BINARY or UNDISCLOSED; null when empty or not recognised. */
    public static String gender(String raw) {
        return blank(raw) ? null : GENDER_ALIASES.get(word(raw));
    }

    public static boolean isGender(String raw) {
        return blank(raw) || gender(raw) != null;
    }

    /** One of the eight groups ("b +ve", "B positive" and "b+" all become B+); null when empty or not recognised. */
    public static String bloodGroup(String raw) {
        if (blank(raw)) return null;
        String v = raw.toUpperCase(Locale.ROOT).replaceAll("[\\s.]+", "")
                .replace("POSITIVE", "+").replace("NEGATIVE", "-")
                .replace("POS", "+").replace("NEG", "-")
                .replace("+VE", "+").replace("-VE", "-")
                .replace("VE", "");
        return BLOOD_GROUPS.contains(v) ? v : null;
    }

    public static boolean isBloodGroup(String raw) {
        return blank(raw) || bloodGroup(raw) != null;
    }

    /** SINGLE, MARRIED, WIDOWED, DIVORCED or UNDISCLOSED; null when empty or not recognised. */
    public static String maritalStatus(String raw) {
        return blank(raw) ? null : MARITAL_ALIASES.get(word(raw));
    }

    public static boolean isMaritalStatus(String raw) {
        return blank(raw) || maritalStatus(raw) != null;
    }

    /**
     * How a guardian is related to the student. Father, mother, legal guardian and local sponsor have their own
     * value; anything else (grandfather, uncle, empty) is stored as OTHER, which the database and screens accept.
     */
    public static String relationship(String raw) {
        if (blank(raw)) return "OTHER";
        return RELATIONSHIP_ALIASES.getOrDefault(word(raw), "OTHER");
    }

    /**
     * "+91 98765-43210", "919876543210" and a 10-digit Indian number all become +919876543210; another full
     * international number is kept. Null when empty or not a mobile number.
     */
    public static String mobile(String raw) {
        if (blank(raw)) return null;
        String cleaned = raw.trim().replaceAll("[\\s()\\-.]", "");
        if (cleaned.matches("^0?[6-9][0-9]{9}$")) cleaned = "+91" + cleaned.substring(cleaned.length() - 10);
        else if (cleaned.matches("^91[6-9][0-9]{9}$")) cleaned = "+" + cleaned;
        return cleaned.matches("^\\+[1-9][0-9]{7,14}$") ? cleaned : null;
    }

    /** Two capital letters such as IN; null when empty or not two letters. */
    public static String countryCode(String raw) {
        if (blank(raw)) return null;
        String v = raw.trim().toUpperCase(Locale.ROOT);
        return v.matches("^[A-Z]{2}$") ? v : null;
    }

    private static String word(String raw) {
        return raw.trim().toUpperCase(Locale.ROOT).replaceAll("[^A-Z]+", "_").replaceAll("^_|_$", "");
    }

    private static boolean blank(String v) {
        return v == null || v.isBlank();
    }
}
