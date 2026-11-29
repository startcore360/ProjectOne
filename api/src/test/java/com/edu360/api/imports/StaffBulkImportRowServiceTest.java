package com.edu360.api.imports;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.*;

import java.time.LocalDate;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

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
