package com.edu360.api.imports;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashMap;
import java.util.Map;

import org.junit.jupiter.api.Test;

class StaffImportDetailsTest {

    private static StaffImportDetails details(Map<String, String> values) {
        return StaffImportDetails.read(values::get);
    }

    @Test
    void acceptsAFullValidRow() {
        Map<String, String> v = new HashMap<>();
        v.put("dateOfBirth", "1988-04-21"); v.put("gender", "female"); v.put("bloodGroup", "O+");
        v.put("maritalStatus", "Married"); v.put("alternateMobile", "98765 00000"); v.put("postalCode", "560001");
        v.put("country", "in"); v.put("idLast4", "1234"); v.put("emergencyContactName", "Ravi Rao");
        v.put("emergencyContactMobile", "+919876511111"); v.put("personalEmail", "asha@example.com");
        assertTrue(details(v).validate().isEmpty());
    }

    @Test
    void oldFilesWithoutTheNewColumnsStillPass() {
        assertTrue(details(Map.of()).validate().isEmpty());
    }

    @Test
    void refusesAFullIdNumber() {
        var issues = details(Map.of("idLast4", "1234 5678 9012")).validate();
        assertEquals("FULL_ID_NOT_ALLOWED", issues.get(0).code());
    }

    @Test
    void refusesUnknownChoicesAndBadValues() {
        var issues = details(Map.of("gender", "X", "bloodGroup", "C+", "dateOfBirth", "21/04/1988",
                "emergencyContactMobile", "12345")).validate();
        assertTrue(issues.stream().anyMatch(i -> i.field().equals("gender")));
        assertTrue(issues.stream().anyMatch(i -> i.field().equals("bloodGroup")));
        assertTrue(issues.stream().anyMatch(i -> i.code().equals("INVALID_DATE")));
        assertTrue(issues.stream().anyMatch(i -> i.field().equals("emergencyContactMobile")));
        // A mobile without a name is also flagged.
        assertTrue(issues.stream().anyMatch(i -> i.field().equals("emergencyContactName")));
    }

    @Test
    void normalisesIndianMobiles() {
        assertEquals("+919876543210", StaffImportDetails.mobile("98765-43210"));
        assertEquals("+919876543210", StaffImportDetails.mobile("919876543210"));
        assertEquals("+447700900123", StaffImportDetails.mobile("+44 7700 900123"));
        assertNull(StaffImportDetails.mobile("12345"));
    }

    @Test
    void theOptionalStaffCategoryIsReadInPlainWordsAndCheckedOnlyWhenGiven() {
        org.assertj.core.api.Assertions.assertThat(StaffImportDetails.read(n -> "staffCategory".equals(n) ? "Non-teaching" : null).categoryCode()).isEqualTo("NON_TEACHING");
        org.assertj.core.api.Assertions.assertThat(StaffImportDetails.read(n -> "staffCategory".equals(n) ? "contract" : null).categoryCode()).isEqualTo("CONTRACT");
        org.assertj.core.api.Assertions.assertThat(StaffImportDetails.read(n -> null).validate()).isEmpty();
        org.assertj.core.api.Assertions.assertThat(StaffImportDetails.read(n -> "staffCategory".equals(n) ? "Boss" : null).validate())
                .extracting(StaffCsvRowValidator.Issue::field).containsExactly("staffCategory");
    }
}
