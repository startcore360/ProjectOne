package com.edu360.api.imports;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.UUID;
import java.lang.reflect.Field;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

import com.edu360.api.files.FileObjectRepository;
import com.edu360.api.files.FileScanner;
import com.edu360.api.files.LocalFileStorage;
import com.edu360.api.rbac.PermissionEvaluatorService;
import com.edu360.api.exception.BusinessRuleViolationException;
import com.edu360.api.rbac.RbacPrincipal;

class StaffCsvImportServiceTest {
    @Test void staffImportDoesNotStoreOrParseAFileWhileScanIsPending() {
        var storage=mock(LocalFileStorage.class);
        var files=mock(FileObjectRepository.class);
        var scanner=mock(FileScanner.class);
        when(scanner.scan(any())).thenReturn(FileScanner.ScanResult.PENDING);
        StaffCsvImportService service=new StaffCsvImportService(mock(ImportJobRepository.class),
                mock(ImportRowErrorRepository.class),files,storage,mock(PermissionEvaluatorService.class),
                mock(StaffCsvRowValidator.class),mock(StaffBulkImportExecutor.class),mock(JdbcTemplate.class),scanner);
        var error=org.junit.jupiter.api.Assertions.assertThrows(BusinessRuleViolationException.class,
                () -> service.check(new RbacPrincipal(UUID.randomUUID(),UUID.randomUUID()),UUID.randomUUID(),
                        "fullName,email,mobile,role,subjects,classes,department,joiningDate,employmentType,qualification,experienceYears"));
        assertThat(error.getMessage()).contains("Files are waiting for the virus check");
        verify(storage,never()).store(any(),any(),any());
        verify(files,never()).save(any());
    }

    @Test void schoolTemplateUsesTheExactStaffImportColumns() {
        JdbcTemplate jdbc=mock(JdbcTemplate.class);
        when(jdbc.queryForObject(anyString(),eq(String.class),any(Object[].class))).thenReturn("SCHOOL");
        when(jdbc.queryForObject(anyString(),eq(Integer.class),any(Object[].class))).thenReturn(2026);
        StaffCsvImportService service=new StaffCsvImportService(mock(ImportJobRepository.class),
                mock(ImportRowErrorRepository.class),mock(FileObjectRepository.class),mock(LocalFileStorage.class),
                mock(PermissionEvaluatorService.class),mock(StaffCsvRowValidator.class),
                mock(StaffBulkImportExecutor.class),jdbc,mock(FileScanner.class));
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
                mock(StaffBulkImportExecutor.class),jdbc,mock(FileScanner.class));
        var template=service.template(new RbacPrincipal(UUID.randomUUID(),UUID.randomUUID()),UUID.randomUUID());
        assertThat(template.filename()).contains("college");
        assertThat(template.csvTemplate()).contains("HOD").contains("BSc Computer Science/Semester 1/A").contains("academicYear").contains("2026");
    }

    @Test void aFileWithoutTheOptionalDepartmentColumnPassesTheHeaderCheckButOtherMissingColumnsDoNot() {
        var scanner=mock(FileScanner.class);
        when(scanner.scan(any())).thenReturn(FileScanner.ScanResult.CLEAN);
        StaffCsvImportService service=new StaffCsvImportService(mock(ImportJobRepository.class),
                mock(ImportRowErrorRepository.class),mock(FileObjectRepository.class),mock(LocalFileStorage.class),
                mock(PermissionEvaluatorService.class),mock(StaffCsvRowValidator.class),mock(StaffBulkImportExecutor.class),
                mock(JdbcTemplate.class),scanner);
        var principal=new RbacPrincipal(UUID.randomUUID(),UUID.randomUUID());
        String noDepartment="fullName,email,mobile,role,subjects,classes,joiningDate,employmentType,qualification,experienceYears\nA B,a@b.in,9999999999,TEACHER,,,2026-06-01,PERMANENT,,";
        try { service.check(principal,UUID.randomUUID(),noDepartment); }
        catch (BusinessRuleViolationException ex) { assertThat(ex.getMessage()).doesNotContain("is missing the"); }
        catch (RuntimeException ignoredBecauseTheMocksStopHere) { /* the header check was passed */ }
        var missingRole=org.junit.jupiter.api.Assertions.assertThrows(BusinessRuleViolationException.class,
                () -> service.check(principal,UUID.randomUUID(),"fullName,email,mobile,subjects,classes\nA,b,c,d,e"));
        assertThat(missingRole.getMessage()).contains("'role'");
    }
}
