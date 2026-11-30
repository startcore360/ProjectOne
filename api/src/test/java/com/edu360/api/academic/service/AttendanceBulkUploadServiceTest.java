package com.edu360.api.academic.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

import com.edu360.api.approval.ApprovalRequestRepository;
import com.edu360.api.approval.ApprovalStepRepository;
import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.files.FileObjectRepository;
import com.edu360.api.files.FileScanner;
import com.edu360.api.files.LocalFileStorage;
import com.edu360.api.imports.ImportJobRepository;
import com.edu360.api.imports.ImportRowErrorRepository;
import com.edu360.api.rbac.PermissionEvaluatorService;

class AttendanceBulkUploadServiceTest {
    private AttendanceBulkUploadService service(JdbcTemplate jdbc) {
        return new AttendanceBulkUploadService(jdbc,mock(PermissionEvaluatorService.class),
                mock(ImportJobRepository.class),mock(ImportRowErrorRepository.class),
                mock(FileObjectRepository.class),mock(LocalFileStorage.class),mock(FileScanner.class),
                mock(ApprovalRequestRepository.class),mock(ApprovalStepRepository.class));
    }

    @Test
    void schoolTemplateUsesTheNamedFiveColumnCsvContract() {
        UUID tenant=UUID.randomUUID(),user=UUID.randomUUID(),institution=UUID.randomUUID();
        JdbcTemplate jdbc=mock(JdbcTemplate.class);
        when(jdbc.queryForObject(anyString(),eq(String.class),any(Object[].class))).thenReturn("SCHOOL");

        var template=service(jdbc).template(tenant,new TenantPrincipal(tenant,user,null,"School staff",false),institution);

        assertThat(template.get("filename")).isEqualTo("attendance_upload_template.csv");
        assertThat(template.get("headers")).isEqualTo(List.of(
                "class","section","date","student_admission_number","status"));
        assertThat(template.get("csv").toString()).startsWith(
                "class,section,date,student_admission_number,status\\nClass 8,A,");
    }

    @Test
    void collegeTemplateUsesProgramAndSemesterNamesInTheSameCsvContract() {
        UUID tenant=UUID.randomUUID(),user=UUID.randomUUID(),institution=UUID.randomUUID();
        JdbcTemplate jdbc=mock(JdbcTemplate.class);
        when(jdbc.queryForObject(anyString(),eq(String.class),any(Object[].class))).thenReturn("COLLEGE");

        var template=service(jdbc).template(tenant,new TenantPrincipal(tenant,user,null,"College staff",false),institution);

        assertThat(template.get("headers")).isEqualTo(List.of(
                "class","section","date","student_admission_number","status"));
        assertThat(template.get("csv").toString()).contains("B.Sc. Physics,Semester 1,");
    }
}
