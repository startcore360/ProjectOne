package com.edu360.api.imports;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

class StaffCsvRowValidatorTest {
    @Test void mapsSchoolClassTeacherAndAcceptsValidRow() {
        JdbcTemplate jdbc=mock(JdbcTemplate.class);
        when(jdbc.queryForObject(anyString(),eq(Boolean.class),any(Object[].class))).thenReturn(false);
        when(jdbc.queryForObject(anyString(),eq(Integer.class),any(Object[].class))).thenReturn(1);
        StaffCsvRowValidator validator=new StaffCsvRowValidator(jdbc);
        var result=validator.validate(new StaffCsvRowValidator.Row("Asha Rao","asha@example.edu","+919876543210",
                "Class Teacher","Mathematics","Class 8/A",null,"2026-06-01","PERMANENT","BEd","5"),
                UUID.randomUUID(),UUID.randomUUID(),new HashSet<>(),false);
        assertThat(result.valid()).isTrue();
        assertThat(result.roleCode()).isEqualTo("CLASS_TEACHER");
        assertThat(result.joinedOn()).hasToString("2026-06-01");
    }

    @Test void refusesOwnerPostAndHodOutsideCollege() {
        JdbcTemplate jdbc=mock(JdbcTemplate.class);
        when(jdbc.queryForObject(anyString(),eq(Boolean.class),any(Object[].class))).thenReturn(false);
        StaffCsvRowValidator validator=new StaffCsvRowValidator(jdbc);
        var base=new StaffCsvRowValidator.Row("Asha","asha@example.edu","+919876543210","Management",
                null,null,null,"2026-06-01","PERMANENT",null,null);
        var owner=validator.validate(base,UUID.randomUUID(),UUID.randomUUID(),new HashSet<>(),false);
        assertThat(owner.issues()).extracting(StaffCsvRowValidator.Issue::code).contains("OWNER_POST_NOT_ALLOWED");
        var hod=validator.validate(new StaffCsvRowValidator.Row("Asha","asha2@example.edu","+919876543210","HOD",
                null,null,null,"2026-06-01","PERMANENT",null,null),UUID.randomUUID(),UUID.randomUUID(),new HashSet<>(),false);
        assertThat(hod.issues()).extracting(StaffCsvRowValidator.Issue::code).contains("ROLE_NOT_AVAILABLE");
    }

    @Test void acceptsExplicitAcademicYearAndRejectsInvalidExperienceAndMissingHodDepartment() {
        JdbcTemplate jdbc=mock(JdbcTemplate.class);
        when(jdbc.queryForObject(anyString(),eq(Boolean.class),any(Object[].class))).thenReturn(false);
        when(jdbc.queryForObject(anyString(),eq(Integer.class),any(Object[].class))).thenReturn(1);
        StaffCsvRowValidator validator=new StaffCsvRowValidator(jdbc);
        var valid=validator.validate(new StaffCsvRowValidator.Row("Asha Rao","asha@example.edu","+919876543210",
                "Class Teacher","Mathematics","Class 8/A",null,"2026-06-01","PERMANENT","BEd","5","2025"),
                UUID.randomUUID(),UUID.randomUUID(),new HashSet<>(),false);
        assertThat(valid.valid()).isTrue();
        var invalid=validator.validate(new StaffCsvRowValidator.Row("Asha Rao","asha2@example.edu","+919876543210",
                "HOD",null,null,null,"2026-06-01","PERMANENT",null,"1000.0","2025"),
                UUID.randomUUID(),UUID.randomUUID(),new HashSet<>(),true);
        assertThat(invalid.issues()).extracting(StaffCsvRowValidator.Issue::code)
                .contains("HOD_DEPARTMENT_REQUIRED","INVALID_EXPERIENCE_YEARS");
    }

    @Test void detectsDuplicateEmailInFileAndInvalidEmploymentType() {
        JdbcTemplate jdbc=mock(JdbcTemplate.class);
        when(jdbc.queryForObject(anyString(),eq(Boolean.class),any(Object[].class))).thenReturn(false);
        StaffCsvRowValidator validator=new StaffCsvRowValidator(jdbc);
        Set<String> seen=new HashSet<>();
        var first=validator.validate(new StaffCsvRowValidator.Row("Asha","asha@example.edu","+919876543210","Teacher",
                null,null,null,"2026-06-01","PERMANENT",null,null),UUID.randomUUID(),UUID.randomUUID(),seen,false);
        var second=validator.validate(new StaffCsvRowValidator.Row("Arun","ASHA@example.edu","bad","Teacher",
                null,null,null,"2026-06-01","CASUAL",null,null),UUID.randomUUID(),UUID.randomUUID(),seen,false);
        assertThat(first.valid()).isTrue();
        assertThat(second.issues()).extracting(StaffCsvRowValidator.Issue::code)
                .contains("DUPLICATE_EMAIL","INVALID_MOBILE","INVALID_EMPLOYMENT_TYPE");
    }

    @Test void readsTheAcademicYearAsSchoolsWriteIt() {
        assertThat(StaffCsvRowValidator.yearOf("2026")).isEqualTo(2026);
        assertThat(StaffCsvRowValidator.yearOf(" 2026-27 ")).isEqualTo(2026);
        assertThat(StaffCsvRowValidator.yearOf("2026-2027")).isEqualTo(2026);
        assertThat(StaffCsvRowValidator.yearOf("2026 / 27")).isEqualTo(2026);
        assertThat(StaffCsvRowValidator.yearOf("2026–27")).isEqualTo(2026);
        assertThat(StaffCsvRowValidator.yearOf("26-27")).isNull();
        assertThat(StaffCsvRowValidator.yearOf("next year")).isNull();
    }
}
