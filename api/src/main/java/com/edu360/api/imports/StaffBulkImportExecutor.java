package com.edu360.api.imports;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.edu360.api.exception.BusinessRuleViolationException;
import com.edu360.api.rbac.RbacPrincipal;

/** Executes already-validated STAFF rows and hands successful credentials to C1's in-memory sheet. */
@Service
public class StaffBulkImportExecutor {
    private final StaffBulkImportRowService rows;
    private final ImportJobRepository jobs;
    private final ImportRowErrorRepository errors;
    private final SignInSheetService signInSheets;

    public StaffBulkImportExecutor(StaffBulkImportRowService rows, ImportJobRepository jobs,
            ImportRowErrorRepository errors, SignInSheetService signInSheets) {
        this.rows=rows; this.jobs=jobs; this.errors=errors; this.signInSheets=signInSheets;
    }

    public record NumberedRow(int rowNumber, StaffBulkImportRowService.Row row) {}
    public record Result(int imported, int failed, boolean signInSheetAvailable) {}

    @Transactional
    public Result execute(RbacPrincipal actor, ImportJob job, List<NumberedRow> input) {
        UUID tenantId=job.getId().getTenantId();
        List<SignInSheetEntry> credentials=new ArrayList<>();
        int imported=0, failed=0;
        for (NumberedRow numbered:input) {
            try {
                StaffBulkImportRowService.Created created=rows.create(actor,job.getInstitutionId(),numbered.row());
                if (created.temporaryPassword()!=null && !created.temporaryPassword().isBlank())
                    credentials.add(new SignInSheetEntry(created.fullName(),created.roleCode(),created.email(),created.temporaryPassword()));
                imported++;
            } catch (Exception ex) {
                failed++;
                // Rule and duplicate messages are written for people; anything else stays generic.
                String message=ex instanceof BusinessRuleViolationException
                        || ex instanceof com.edu360.api.exception.DuplicateResourceException
                        ? ex.getMessage()
                        : "We could not add this staff row because of a system problem. Nothing was saved for this row. Try again later. If it continues, contact EDU 360 support and provide the row number.";
                errors.save(ImportRowError.builder()
                        .id(new ImportRowErrorId(tenantId,UUID.randomUUID())).importJobId(job.getId().getImportJobId())
                        .rowNumber(numbered.rowNumber())
                        .fieldName(ex instanceof BusinessRuleViolationException named && named.getFieldName()!=null
                                ? named.getFieldName() : "row")
                        .errorCode(ex instanceof BusinessRuleViolationException rule?rule.getErrorCode():"IMPORT_ROW_FAILED")
                        .errorMessage(message).rowData(ImportRowError.nameData(numbered.row().fullName())).createdAt(Instant.now()).createdBy(actor.userAccountId())
                        .updatedAt(Instant.now()).updatedBy(actor.userAccountId()).build());
            }
        }
        job.setValidRows(imported);
        job.setErrorRows((job.getErrorRows()==null?0:job.getErrorRows())+failed);
        job.setStatus("COMPLETED");
        job.setFinishedAt(Instant.now());
        job.setUpdatedAt(Instant.now());
        job.setUpdatedBy(actor.userAccountId());
        jobs.save(job);
        // C1 encrypts the PDF in process memory and never stores credential values in the database.
        signInSheets.prepare(actor,tenantId,job,credentials);
        return new Result(imported,failed,!credentials.isEmpty());
    }
}
