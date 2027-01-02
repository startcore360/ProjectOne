package com.edu360.api.identity;

import java.util.UUID;

/** Returned only by the audited sensitive-detail endpoint. Aadhaar remains last-four only. */
public record StudentSensitiveDetailsResponse(UUID id, String gender, String bloodGroup, String allergies,
        String medicalNote, String category, String quota, String previousInstitution,
        String addressLine1, String addressLine2, String city, String stateRegion, String postalCode,
        String countryCode, String emergencyContactName, String emergencyContactMobile,
        String emergencyContactRelationship, String nationalIdLast4) {
    public static StudentSensitiveDetailsResponse from(StudentProfile s) {
        return new StudentSensitiveDetailsResponse(s.getStudentProfileId(), s.getGender(), s.getBloodGroup(),
                s.getAllergies(), s.getMedicalNote(), s.getCategory(), s.getQuota(), s.getPreviousInstitution(),
                s.getAddressLine1(), s.getAddressLine2(), s.getCity(), s.getStateRegion(), s.getPostalCode(),
                s.getCountryCode(), s.getEmergencyContactName(), s.getEmergencyContactMobile(),
                s.getEmergencyContactRelationship(), s.getNationalIdLast4());
    }
}
