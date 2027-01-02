package com.edu360.api.imports;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.*;

import java.time.LocalDate;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.math.BigDecimal;
import java.util.Map;
import org.springframework.jdbc.core.RowMapper;
import com.edu360.api.institution.StaffOnboardingResponse;
import com.edu360.api.institution.StaffProfileResponse;
import com.edu360.api.rbac.RoleAssignmentService;
import com.edu360.api.rbac.ScopeType;
import com.edu360.api.rbac.dto.CreateUserResponse;
import com.edu360.api.identity.UserType;

import org.junit.jupiter.api.Test;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.edu360.api.institution.StaffOnboardingChecklistService;
import com.edu360.api.institution.StaffOnboardingService;
import com.edu360.api.rbac.RbacPrincipal;
import org.springframework.jdbc.core.JdbcTemplate;

class StaffBulkImportRowServiceTest {
    @Test void hodRoleAssignmentIsDepartmentScoped() {
        UUID institutionId=UUID.randomUUID(),departmentId=UUID.randomUUID();
        var request=StaffBulkImportRowService.departmentHodAssignment(institutionId,departmentId);
        assertThat(request.roleCode()).isEqualTo("HEAD_OF_DEPARTMENT");
        assertThat(request.scopeType()).isEqualTo(com.edu360.api.rbac.ScopeType.DEPARTMENT);
        assertThat(request.institutionId()).isEqualTo(institutionId);
        assertThat(request.departmentId()).isEqualTo(departmentId);
    }

    @Test void persistsEmploymentFieldsAndCreatesHodOnlyAtDepartmentScope() {
        UUID tenant=UUID.randomUUID(),actorId=UUID.randomUUID(),institution=UUID.randomUUID();
        UUID department=UUID.randomUUID(),staffId=UUID.randomUUID(),userId=UUID.randomUUID(),assignmentId=UUID.randomUUID();
        RbacPrincipal actor=new RbacPrincipal(tenant,actorId);
        JdbcTemplate jdbc=mock(JdbcTemplate.class);
        StaffOnboardingService onboarding=mock(StaffOnboardingService.class);
        StaffOnboardingChecklistService checklist=mock(StaffOnboardingChecklistService.class);
        RoleAssignmentService roleAssignments=mock(RoleAssignmentService.class);
        when(jdbc.queryForObject(anyString(),eq(UUID.class),any(Object[].class))).thenReturn(institution,assignmentId);
        when(jdbc.queryForObject(anyString(),eq(Boolean.class),any(Object[].class))).thenReturn(true,false);
        doAnswer(invocation->{
            String sql=invocation.getArgument(0);
            if(sql.contains("role_definition")) return List.of("COLLEGE_ADMIN");
            if(sql.contains("department_name")) return List.of(department);
            return List.of();
        }).when(jdbc).query(anyString(),any(RowMapper.class),any(Object[].class));
        var profile=new StaffProfileResponse(staffId,userId,"STF-1","Asha Rao",null,null,null,null,null,
                "ACTIVE",LocalDate.parse("2026-06-01"),null,null,null,null,null,null,actorId,null,actorId,1);
        var login=new CreateUserResponse(userId,tenant,UserType.STAFF,"Asha Rao","asha@example.edu",
                "+919876543210",null,"temporary-password",null,Instant.now(),null);
        when(onboarding.onboard(eq(actor),any(),eq(true))).thenReturn(new StaffOnboardingResponse(profile,login,false));
        StaffBulkImportRowService service=new StaffBulkImportRowService(onboarding,checklist,roleAssignments,jdbc);
        var row=new StaffBulkImportRowService.Row("Asha Rao","asha@example.edu","+919876543210",
                "HEAD_OF_DEPARTMENT",null,null,"Science",LocalDate.parse("2026-06-01"),
                "PERMANENT","MSc Mathematics","8.5");
        service.create(actor,institution,row);
        org.mockito.ArgumentCaptor<com.edu360.api.institution.StaffProfileRequest> request=
                org.mockito.ArgumentCaptor.forClass(com.edu360.api.institution.StaffProfileRequest.class);
        verify(onboarding).onboard(eq(actor),request.capture(),eq(true));
        assertThat(request.getValue().initialRoleCode()).isNull();
        verify(roleAssignments).assignRole(eq(actor),eq(userId),argThat(r->r.scopeType()==ScopeType.DEPARTMENT
                && institution.equals(r.institutionId()) && department.equals(r.departmentId())));
        verify(jdbc).update(contains("employment_type"),eq("PERMANENT"),eq("MSc Mathematics"),eq(new BigDecimal("8.5")),org.mockito.ArgumentMatchers.isNull(),eq("TEACHING"),eq(actorId),eq(tenant),eq(staffId));
        verify(checklist).checklist(actor,institution,staffId);
    }

    @Test void rowCreationUsesItsOwnTransaction() throws Exception {
        var method=StaffBulkImportRowService.class.getMethod("create",RbacPrincipal.class,UUID.class,StaffBulkImportRowService.Row.class);
        var tx=method.getAnnotation(Transactional.class);
        assertThat(tx).isNotNull();
        assertThat(tx.propagation()).isEqualTo(Propagation.REQUIRES_NEW);
    }

    @Test void executorHandsOnlySuccessfulCredentialsToC1SheetService() {
        UUID tenant=UUID.randomUUID(),institution=UUID.randomUUID(),actorId=UUID.randomUUID(),jobId=UUID.randomUUID();
        RbacPrincipal actor=new RbacPrincipal(tenant,actorId);
        StaffBulkImportRowService rows=mock(StaffBulkImportRowService.class);
        ImportJobRepository jobs=mock(ImportJobRepository.class);
        ImportRowErrorRepository errors=mock(ImportRowErrorRepository.class);
        SignInSheetService sheets=mock(SignInSheetService.class);
        StaffBulkImportRowService.Row row=new StaffBulkImportRowService.Row("Asha Rao","asha@example.edu",
                "+919876543210","SCHOOL_PRINCIPAL",null,null,null,LocalDate.parse("2026-06-01"),"PERMANENT",null,null);
        when(rows.create(actor,institution,row)).thenReturn(new StaffBulkImportRowService.Created(
                UUID.randomUUID(),"Asha Rao","asha@example.edu","SCHOOL_PRINCIPAL","temporary-secret"));
        ImportJob job=ImportJob.builder().id(new ImportJobId(tenant,jobId)).institutionId(institution)
                .importKind("STAFF").uploadedBy(actorId).createdBy(actorId).updatedBy(actorId).status("IMPORTING")
                .createdAt(Instant.now()).updatedAt(Instant.now()).build();
        StaffBulkImportExecutor executor=new StaffBulkImportExecutor(rows,jobs,errors,sheets);
        var result=executor.execute(actor,job,List.of(new StaffBulkImportExecutor.NumberedRow(2,row)));
        assertThat(result.imported()).isEqualTo(1);
        assertThat(result.failed()).isZero();
        verify(sheets).prepare(eq(actor),eq(tenant),eq(job),argThat(entries->entries.size()==1
                && entries.get(0).displayName().equals("Asha Rao")
                && entries.get(0).signInName().equals("asha@example.edu")
                && entries.get(0).temporaryPassword().equals("temporary-secret")));
        verify(rows).create(actor,institution,row);
    }
}
