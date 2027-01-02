package com.edu360.api.document.design;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** The student, staff and document details a design may print, with sample values for the design screen. */
public final class DesignFields {
    /** personal: a private detail. The screen warns before it is added, and no ready-made design uses it. */
    public record Field(String key, String label, boolean personal, String sample) { }

    private static final String STUDENT = "STUDENT", STAFF = "STAFF", BOTH = "BOTH";
    private record Definition(String key, String label, boolean personal, String holder, String sample) { }

    private static final List<Definition> PERSON = List.of(
            new Definition("fullName", "Full name", false, BOTH, "Aarav Mehta"),
            new Definition("profileCode", "Profile code", false, BOTH, "INT-STU-0001"),
            new Definition("institutionName", "Institution name", false, BOTH, "International School"),
            new Definition("institutionAddress", "Institution address", false, BOTH, "12 Lake Road, Bengaluru, Karnataka 560001"),
            new Definition("classSection", "Class and section", false, STUDENT, "Grade 8 - A"),
            new Definition("rollNumber", "Roll number", false, STUDENT, "14"),
            new Definition("academicYear", "Academic year", false, STUDENT, "2026-27"),
            new Definition("program", "Program", false, STUDENT, "B.Com"),
            new Definition("admissionNumber", "Admission number", false, STUDENT, "ADM-2026-014"),
            new Definition("department", "Department", false, BOTH, "Science"),
            new Definition("designation", "Designation", false, STAFF, "Senior Teacher"),
            new Definition("joinedOn", "Joining date", false, STAFF, "01 Jun 2022"),
            new Definition("dateOfBirth", "Date of birth", true, BOTH, "14 Aug 2013"),
            new Definition("bloodGroup", "Blood group", true, BOTH, "B+"),
            new Definition("gender", "Gender", true, BOTH, "Male"),
            new Definition("phone", "Phone number", true, BOTH, "+91 98765 43210"),
            new Definition("email", "Email", true, BOTH, "aarav@example.com"),
            new Definition("address", "Home address", true, BOTH, "44 Park Street, Bengaluru, Karnataka 560002"),
            new Definition("guardianName", "Parent or guardian name", true, STUDENT, "Rohan Mehta"),
            new Definition("guardianPhone", "Parent or guardian phone", true, STUDENT, "+91 98765 43211"),
            new Definition("emergencyContact", "Emergency contact", true, BOTH, "Rohan Mehta, +91 98765 43211"));
    private static final List<Definition> CARD = List.of(
            new Definition("cardNumber", "Card number", false, BOTH, "EDU-00000000"),
            new Definition("issueDate", "Issue date", false, BOTH, "22 Dec 2026"),
            new Definition("expiryDate", "Valid until", false, BOTH, "31 May 2027"));
    private static final List<Definition> CERTIFICATE = List.of(
            new Definition("certificateNumber", "Certificate number", false, STUDENT, "CERT-2026-12-22-1A2B3C4D"),
            new Definition("certificateType", "Certificate type", false, STUDENT, "Bonafide certificate"),
            new Definition("issueDate", "Issue date", false, STUDENT, "22 Dec 2026"),
            new Definition("verificationUrl", "Checking address (web link)", false, STUDENT,
                    "https://school.example.com/verify/certificate?code=CERT-2026-12-22-1A2B3C4D"),
            new Definition("programName", "Class or program", false, STUDENT, "Grade 8 / A"),
            new Definition("academicGroup", "Class or program (same as above)", false, STUDENT, "Grade 8 / A"),
            new Definition("academicGroupLabel", "Name of the class line", false, STUDENT, "Class / Section"));

    private DesignFields() { }

    private static List<Definition> definitions(String kind, String holderType) {
        List<Definition> all = new ArrayList<>(PERSON);
        boolean certificate = "CERTIFICATE".equals(kind);
        all.addAll(certificate ? CERTIFICATE : CARD);
        String holder = certificate ? STUDENT : holderType;
        return all.stream().filter(item -> item.holder().equals(BOTH) || item.holder().equals(holder)).toList();
    }

    public static List<Field> list(String kind, String holderType) {
        Map<String, String> samples = samples(kind, holderType);
        return definitions(kind, holderType).stream()
                .map(item -> new Field(item.key(), item.label(), item.personal(), samples.get(item.key()))).toList();
    }

    /** Every known key for this kind of document, whoever holds it: a design may be reused for the other group. */
    static Set<String> keys(String kind) {
        Set<String> keys = new java.util.HashSet<>();
        definitions(kind, STUDENT).forEach(item -> keys.add(item.key()));
        definitions(kind, STAFF).forEach(item -> keys.add(item.key()));
        return keys;
    }

    public static Map<String, String> samples(String kind, String holderType) {
        Map<String, String> values = new LinkedHashMap<>();
        definitions(kind, holderType).forEach(item -> values.put(item.key(), item.sample()));
        if (STAFF.equals(holderType) && !"CERTIFICATE".equals(kind)) {
            values.put("fullName", "Meera Nair");
            values.put("profileCode", "INT-STF-0001");
            values.put("dateOfBirth", "03 Mar 1988");
            values.put("gender", "Female");
            values.put("email", "meera@example.com");
        }
        return values;
    }
}
