package com.edu360.api.imports;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.edu360.api.exception.BusinessRuleViolationException;
import com.edu360.api.files.FileObject;
import com.edu360.api.files.FileObjectId;
import com.edu360.api.files.FileObjectRepository;
import com.edu360.api.files.FileScanner;
import com.edu360.api.files.LocalFileStorage;
import com.edu360.api.imports.dto.ImportJobResponse;
import com.edu360.api.imports.dto.ImportRowErrorResponse;
import com.edu360.api.imports.dto.ImportTemplateResponse;
import com.edu360.api.rbac.PermissionEvaluatorService;
import com.edu360.api.rbac.RbacPrincipal;
import com.edu360.api.rbac.RbacScope;
import com.edu360.api.rbac.RbacTarget;

/** STAFF-specific adapter over C1's existing ImportJob, ImportRowError and sign-in-sheet workflow. */
@Service
public class StaffCsvImportService {
    private static final List<String> HEADERS=List.of("fullName","email","mobile","role","subjects","classes",
            "department","joiningDate","employmentType","qualification","experienceYears","academicYear");
    private static final List<String> REQUIRED_HEADERS=HEADERS.stream().filter(h->!"academicYear".equals(h)).toList();
    private final ImportJobRepository jobs;
    private final ImportRowErrorRepository errors;
    private final FileObjectRepository files;
    private final LocalFileStorage storage;
    private final PermissionEvaluatorService permissions;
    private final StaffCsvRowValidator validator;
    private final StaffBulkImportExecutor executor;
    private final org.springframework.jdbc.core.JdbcTemplate jdbc;
    private final FileScanner scanner;

    public StaffCsvImportService(ImportJobRepository jobs, ImportRowErrorRepository errors,
            FileObjectRepository files, LocalFileStorage storage, PermissionEvaluatorService permissions,
            StaffCsvRowValidator validator, StaffBulkImportExecutor executor,
            org.springframework.jdbc.core.JdbcTemplate jdbc, FileScanner scanner) {
        this.jobs=jobs;this.errors=errors;this.files=files;this.storage=storage;this.permissions=permissions;
        this.validator=validator;this.executor=executor;this.jdbc=jdbc;this.scanner=scanner;
    }

    public ImportTemplateResponse template(RbacPrincipal actor, UUID institutionId) {
        authorize(actor,institutionId);
        String type=jdbc.queryForObject("select upper(institution_type) from app.institution where tenant_id=? and institution_id=?",
                String.class,actor.tenantId(),institutionId);
        Integer activeYear=jdbc.queryForObject("select max(academic_year) from app.academic_session where tenant_id=? and (institution_id=? or institution_id is null) and status='ACTIVE'",
                Integer.class,actor.tenantId(),institutionId);
        String sampleYear=activeYear==null?"":activeYear.toString();
        List<List<String>> samples="COLLEGE".equals(type)
                ? List.of(List.of("Asha Rao","asha@example.edu","+919876543210","HOD","Mathematics;Physics","BSc Computer Science/Semester 1/A","Science","2026-06-01","PERMANENT","MSc Mathematics","8",sampleYear))
                : List.of(List.of("Asha Rao","asha@example.edu","+919876543210","Class Teacher","Mathematics","Class 8/A","", "2026-06-01","PERMANENT","BEd","5",sampleYear));
        String csv=String.join(",",HEADERS)+"\n"+String.join(",",samples.get(0))+"\n";
        return new ImportTemplateResponse("STAFF","staff_import_"+type.toLowerCase()+".csv",HEADERS,samples,csv);
    }

    @Transactional
    public ImportJobResponse check(RbacPrincipal actor, UUID institutionId, String csvContent) {
        authorize(actor,institutionId);
        if(csvContent==null||csvContent.isBlank()) throw new BusinessRuleViolationException("EMPTY_IMPORT_FILE",
                "Choose a staff CSV file before checking it. If you need a template, download it first.");
        FileScanner.ScanResult scanResult=scanner.scan(csvContent.getBytes(StandardCharsets.UTF_8));
        if(scanResult==FileScanner.ScanResult.PENDING) throw new BusinessRuleViolationException("FILE_SCAN_PENDING",
                "Files are waiting for the virus check. The import has not started. Wait for the check and try again; contact your institution Admin if the message continues.");
        if(scanResult==FileScanner.ScanResult.INFECTED) throw new BusinessRuleViolationException("FILE_INFECTED",
                "The file was blocked because the virus check found a threat. Do not upload it again; contact your institution Admin.");
        List<List<String>> parsed=parse(csvContent);
        if(parsed.size()<2) throw new BusinessRuleViolationException("EMPTY_IMPORT_FILE",
                "The CSV must contain the staff template header and at least one staff row.");
        Map<String,Integer> header=index(parsed.get(0));
        for(String required:REQUIRED_HEADERS) if(!header.containsKey(key(required)))
            throw new BusinessRuleViolationException("STAFF_TEMPLATE_HEADER_MISSING",
                    "The CSV is missing the '"+required+"' column. Download the current staff template and try again.");
        UUID tenantId=actor.tenantId(),fileId=UUID.randomUUID(),jobId=UUID.randomUUID();
        byte[] bytes=csvContent.getBytes(StandardCharsets.UTF_8);
        String storageKey=storage.store(tenantId,fileId,new ByteArrayInputStream(bytes));
        files.save(FileObject.builder().id(new FileObjectId(tenantId,fileId)).institutionId(institutionId)
                .purpose("IMPORT_SOURCE").storageKey(storageKey).originalFilename("staff_import.csv")
                .contentType("text/csv").sizeBytes((long)bytes.length).sha256("sha256-placeholder")
                .scanStatus("CLEAN").status("ACTIVE").uploadedBy(actor.userAccountId())
                .createdBy(actor.userAccountId()).updatedBy(actor.userAccountId()).build());
        ImportJob job=ImportJob.builder().id(new ImportJobId(tenantId,jobId)).institutionId(institutionId)
                .importKind("STAFF").uploadedBy(actor.userAccountId()).sourceFileId(fileId).status("VALIDATING")
                .totalRows((int)parsed.subList(1,parsed.size()).stream().filter(r->!r.stream().allMatch(String::isBlank)).count()).validRows(0).errorRows(0).createdAt(Instant.now())
                .createdBy(actor.userAccountId()).updatedAt(Instant.now()).updatedBy(actor.userAccountId()).rowVersion(1).build();
        jobs.save(job);
        Set<String> seen=new HashSet<>();int valid=0,invalid=0;
        boolean college="COLLEGE".equalsIgnoreCase(jdbc.queryForObject(
                "select institution_type from app.institution where tenant_id=? and institution_id=?",
                String.class,tenantId,institutionId));
        for(int i=1;i<parsed.size();i++) {
            List<String> cells=parsed.get(i);if(cells.stream().allMatch(String::isBlank))continue;
            StaffBulkImportRowService.Row raw=row(cells,header);
            StaffCsvRowValidator.Row row=new StaffCsvRowValidator.Row(raw.fullName(),raw.email(),raw.mobile(),
                    get(cells,header,"role"),raw.subjects(),raw.classes(),raw.department(),
                    get(cells,header,"joiningdate"),raw.employmentType(),raw.qualification(),raw.experienceYears(),
                    get(cells,header,"academicyear"));
            StaffCsvRowValidator.Result result=validator.validate(row,tenantId,institutionId,seen,college);
            if(result.valid()) valid++;
            else { invalid++; for(StaffCsvRowValidator.Issue issue:result.issues()) errors.save(ImportRowError.builder()
                    .id(new ImportRowErrorId(tenantId,UUID.randomUUID())).importJobId(jobId).rowNumber(i+1)
                    .fieldName(issue.field()).errorCode(issue.code()).errorMessage(issue.message()).rowData("{}")
                    .createdAt(Instant.now()).createdBy(actor.userAccountId()).updatedAt(Instant.now())
                    .updatedBy(actor.userAccountId()).build());}
        }
        job.setStatus("VALIDATED");job.setValidRows(valid);job.setErrorRows(invalid);jobs.save(job);
        return ImportJobResponse.from(job);
    }

    @Transactional
    public ImportJobResponse start(RbacPrincipal actor, UUID jobId, String mode) {
        ImportJob job=jobs.findByIdTenantIdAndIdImportJobId(actor.tenantId(),jobId)
                .orElseThrow(()->new com.edu360.api.exception.ResourceNotFoundException("Staff import not found."));
        authorize(actor,job.getInstitutionId());
        if(!"STAFF".equals(job.getImportKind())||!"VALIDATED".equals(job.getStatus()))
            throw new BusinessRuleViolationException("STAFF_IMPORT_NOT_READY","This staff import is not ready to start. Check the CSV again or contact your Admin.");
        if(!"CLEAN_ONLY".equalsIgnoreCase(mode)&&!"GOOD_ROWS_ONLY".equalsIgnoreCase(mode))
            throw new BusinessRuleViolationException("IMPORT_MODE_INVALID","Choose CLEAN_ONLY or GOOD_ROWS_ONLY.");
        if("CLEAN_ONLY".equalsIgnoreCase(mode)&&job.getErrorRows()>0)
            throw new BusinessRuleViolationException("IMPORT_HAS_ERRORS","Fix the listed staff rows before starting a clean import.");
        var file=files.findById(new FileObjectId(actor.tenantId(),job.getSourceFileId()))
                .orElseThrow(()->new com.edu360.api.exception.ResourceNotFoundException("The staff CSV source file is unavailable."));
        List<List<String>> parsed=parse(new String(storage.read(file.getStorageKey()),StandardCharsets.UTF_8));
        Map<String,Integer> header=index(parsed.get(0));Set<Integer> bad=new HashSet<>();
        errors.findByIdTenantIdAndImportJobIdOrderByRowNumberAsc(actor.tenantId(),jobId).forEach(e->bad.add(e.getRowNumber()));
        List<StaffBulkImportExecutor.NumberedRow> rows=new ArrayList<>();
        boolean college="COLLEGE".equalsIgnoreCase(jdbc.queryForObject(
                "select institution_type from app.institution where tenant_id=? and institution_id=?",
                String.class,actor.tenantId(),job.getInstitutionId()));
        Set<String> seenEmails=new HashSet<>();
        int lateValidationErrors=0;
        for(int i=1;i<parsed.size();i++) if(!bad.contains(i+1)&&!parsed.get(i).stream().allMatch(String::isBlank)) {
            StaffBulkImportRowService.Row raw=row(parsed.get(i),header);
            StaffCsvRowValidator.Result checked=validator.validate(
                    new StaffCsvRowValidator.Row(raw.fullName(),raw.email(),raw.mobile(),get(parsed.get(i),header,"role"),
                            raw.subjects(),raw.classes(),raw.department(),get(parsed.get(i),header,"joiningdate"),
                            raw.employmentType(),raw.qualification(),raw.experienceYears(),get(parsed.get(i),header,"academicyear")),
                    actor.tenantId(),job.getInstitutionId(),seenEmails,college);
            if(!checked.valid()) {
                lateValidationErrors++;
                for(StaffCsvRowValidator.Issue issue:checked.issues()) errors.save(ImportRowError.builder()
                        .id(new ImportRowErrorId(actor.tenantId(),UUID.randomUUID())).importJobId(jobId).rowNumber(i+1)
                        .fieldName(issue.field()).errorCode(issue.code()).errorMessage(issue.message()).rowData("{}")
                        .createdAt(Instant.now()).createdBy(actor.userAccountId()).updatedAt(Instant.now())
                        .updatedBy(actor.userAccountId()).build());
                continue;
            }
            rows.add(new StaffBulkImportExecutor.NumberedRow(i+1,new StaffBulkImportRowService.Row(
                    raw.fullName(),raw.email(),raw.mobile(),checked.roleCode(),raw.subjects(),raw.classes(),
                    raw.department(),raw.joiningDate(),raw.employmentType(),raw.qualification(),raw.experienceYears(),
                    get(parsed.get(i),header,"academicyear"))));
        }
        job.setImportMode(mode.toUpperCase());job.setStatus("IMPORTING");job.setStartedAt(Instant.now());
        job.setErrorRows((job.getErrorRows()==null?0:job.getErrorRows())+lateValidationErrors);
        return ImportJobResponse.from(job,executor.execute(actor,job,rows).signInSheetAvailable());
    }

    public List<ImportRowErrorResponse> errors(RbacPrincipal actor,UUID jobId) {
        ImportJob job=jobs.findByIdTenantIdAndIdImportJobId(actor.tenantId(),jobId)
                .orElseThrow(()->new com.edu360.api.exception.ResourceNotFoundException("Staff import not found."));
        authorize(actor,job.getInstitutionId());
        return errors.findByIdTenantIdAndImportJobIdOrderByRowNumberAsc(actor.tenantId(),jobId).stream()
                .map(ImportRowErrorResponse::from).toList();
    }

    private void authorize(RbacPrincipal actor,UUID institutionId) {
        if(actor==null||institutionId==null) throw new com.edu360.api.exception.UnauthorizedException("Choose an institution and sign in again. Contact your Admin if access should be available.");
        permissions.authorize(actor,"USER_BULK_UPLOAD",RbacScope.institution(institutionId),RbacTarget.NONE);
    }
    private static StaffBulkImportRowService.Row row(List<String> cells,Map<String,Integer> h) {
        return new StaffBulkImportRowService.Row(get(cells,h,"fullname"),get(cells,h,"email"),get(cells,h,"mobile"),
                null,get(cells,h,"subjects"),get(cells,h,"classes"),get(cells,h,"department"),
                parseDate(get(cells,h,"joiningdate")),get(cells,h,"employmenttype"),get(cells,h,"qualification"),get(cells,h,"experienceyears"),
                get(cells,h,"academicyear"));
    }
    private static java.time.LocalDate parseDate(String value) { try{return value==null||value.isBlank()?null:java.time.LocalDate.parse(value.trim());}catch(Exception e){return null;} }
    private static String get(List<String> c,Map<String,Integer> h,String name){Integer i=h.get(key(name));return i==null||i>=c.size()?null:c.get(i);}
    private static String key(String s){return s.toLowerCase().replaceAll("[_\\s]+","");}
    private static Map<String,Integer> index(List<String> header){Map<String,Integer> m=new HashMap<>();for(int i=0;i<header.size();i++)m.put(key(header.get(i)),i);return m;}
    private static List<List<String>> parse(String csv){
        List<List<String>> rows=new ArrayList<>();List<String> row=new ArrayList<>();StringBuilder cell=new StringBuilder();boolean quoted=false;
        for(int i=0;i<csv.length();i++){char ch=csv.charAt(i);if(ch=='"'&&(i+1<csv.length()&&csv.charAt(i+1)=='"')&&quoted){cell.append('"');i++;}
            else if(ch=='"')quoted=!quoted;else if(ch==','&&!quoted){row.add(cell.toString().trim());cell.setLength(0);}
            else if((ch=='\n'||ch=='\r')&&!quoted){if(ch=='\r'&&i+1<csv.length()&&csv.charAt(i+1)=='\n')i++;row.add(cell.toString().trim());rows.add(row);row=new ArrayList<>();cell.setLength(0);}
            else cell.append(ch);}
        if(cell.length()>0||!row.isEmpty()){row.add(cell.toString().trim());rows.add(row);}return rows;
    }
}
