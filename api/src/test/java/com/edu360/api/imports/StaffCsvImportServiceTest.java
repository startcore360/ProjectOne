package com.edu360.api.imports;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.UUID;
import java.lang.reflect.Field;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

import com.edu360.api.files.FileObjectRepository;
import com.edu360.api.files.LocalFileStorage;
import com.edu360.api.rbac.PermissionEvaluatorService;
import com.edu360.api.rbac.RbacPrincipal;

class StaffCsvImportServiceTest {
    @Test void schoolTemplateUsesTheExactStaffImportColumns() {
        JdbcTemplate jdbc=mock(JdbcTemplate.class);
        when(jdbc.queryForObject(anyString(),eq(String.class),any(Object[].class))).thenReturn("SCHOOL");
        when(jdbc.queryForObject(anyString(),eq(Integer.class),any(Object[].class))).thenReturn(2026);
        StaffCsvImportService service=new StaffCsvImportService(mock(ImportJobRepository.class),
                mock(ImportRowErrorRepository.class),mock(FileObjectRepository.class),mock(LocalFileStorage.class),
                mock(PermissionEvaluatorService.class),mock(StaffCsvRowValidator.class),
                mock(StaffBulkImportExecutor.class),jdbc);
        var template=service.template(new RbacPrincipal(UUID.randomUUID(),UUID.randomUUID()),UUID.randomUUID());
        assertThat(template.importKind()).isEqualTo("STAFF");
        assertThat(template.headers()).containsExactly("fullName","email","mobile","role","subjects","classes",
                "department","joiningDate","employmentType","qualification","experienceYears","academicYear");
        assertThat(template.filename()).contains("school");
        assertThat(template.csvTemplate()).contains("Class 8/A").contains("academicYear").contains("2026");
        try {
            Field field=StaffCsvImportService.class.getDeclaredField("REQUIRED_HEADERS");
            field.setAccessible(true);
            @SuppressWarnings("unchecked")
            List<String> required=(List<String>)field.get(null);
            assertThat(required).doesNotContain("academicYear");
        } catch (ReflectiveOperationException ex) { throw new AssertionError(ex); }
    }

    @Test void collegeTemplateOffersHodAndCollegeFormat() {
        JdbcTemplate jdbc=mock(JdbcTemplate.class);
        when(jdbc.queryForObject(anyString(),eq(String.class),any(Object[].class))).thenReturn("COLLEGE");
        when(jdbc.queryForObject(anyString(),eq(Integer.class),any(Object[].class))).thenReturn(2026);
        StaffCsvImportService service=new StaffCsvImportService(mock(ImportJobRepository.class),
                mock(ImportRowErrorRepository.class),mock(FileObjectRepository.class),mock(LocalFileStorage.class),
                mock(PermissionEvaluatorService.class),mock(StaffCsvRowValidator.class),
                mock(StaffBulkImportExecutor.class),jdbc);
        var template=service.template(new RbacPrincipal(UUID.randomUUID(),UUID.randomUUID()),UUID.randomUUID());
        assertThat(template.filename()).contains("college");
        assertThat(template.csvTemplate()).contains("HOD").contains("BSc Computer Science/Semester 1/A").contains("academicYear").contains("2026");
    }
}
