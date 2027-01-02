package com.edu360.api.imports;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.UUID;

import org.junit.jupiter.api.Test;

/** A row problem saved without an explicit version must still get 1, or the NOT NULL column rejects the whole check. */
class ImportRowErrorTest {
    @Test
    void versionDefaultsToOne() {
        ImportRowError error = ImportRowError.builder()
                .id(new ImportRowErrorId(UUID.randomUUID(), UUID.randomUUID()))
                .importJobId(UUID.randomUUID()).rowNumber(2).fieldName("gender").errorCode("INVALID_CHOICE")
                .errorMessage("Choose one of the list.").rowData("{}").build();
        assertEquals(1, error.getRowVersion());
        assertEquals(1, new ImportRowError().getRowVersion());
    }

    @Test
    void severalProblemsInOneRowBecomeOneRecord() {
        var actor = new com.edu360.api.rbac.RbacPrincipal(UUID.randomUUID(), UUID.randomUUID());
        ImportRowError error = StaffCsvImportService.rowError(actor, UUID.randomUUID(), 3, java.util.List.of(
                new StaffCsvRowValidator.Issue("gender", "INVALID_CHOICE", "Choose one of: FEMALE, MALE."),
                new StaffCsvRowValidator.Issue("mobile", "INVALID_MOBILE", "Enter a mobile number.")));
        assertEquals("gender, mobile", error.getFieldName());
        assertEquals("MULTIPLE_PROBLEMS", error.getErrorCode());
        assertEquals("This row has 2 problems:\ngender: Choose one of: FEMALE, MALE.\nmobile: Enter a mobile number.", error.getErrorMessage());
        assertEquals(3, error.getRowNumber());
    }

    @Test
    void oneProblemKeepsItsOwnCodeAndMessage() {
        var actor = new com.edu360.api.rbac.RbacPrincipal(UUID.randomUUID(), UUID.randomUUID());
        ImportRowError error = StaffCsvImportService.rowError(actor, UUID.randomUUID(), 2, java.util.List.of(
                new StaffCsvRowValidator.Issue("email", "DUPLICATE_EMAIL", "This email is already used.")));
        assertEquals("DUPLICATE_EMAIL", error.getErrorCode());
        assertEquals("This email is already used.", error.getErrorMessage());
    }

    @Test
    void namesThePersonInTheRowDataAsSafeJson() {
        assertEquals("{\"fullName\":\"Asha Rao\"}", ImportRowError.nameData("  Asha Rao "));
        assertEquals("{\"fullName\":\"A \\\"Bee\\\" \\\\ C\"}", ImportRowError.nameData("A \"Bee\" \\ C"));
        assertEquals("{}", ImportRowError.nameData(" "));
        assertEquals("{}", ImportRowError.nameData(null));
    }
}
