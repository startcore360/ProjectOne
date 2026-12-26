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
    /** Columns that must be present in the file but may be left empty in a row. */
    private static final List<String> OPTIONAL_CORE=List.of("subjects","classes","department","qualification","experienceYears","academicYear");
    /** Columns a file may leave out altogether, as the student import allows (QA-030). Reading a missing column gives an empty value. */
    private static final List<String> MAY_BE_ABSENT=List.of("department","qualification","experienceYears");
    private static final List<String> EMPLOYMENT_TYPES=List.of("PERMANENT","CONTRACT","PART_TIME","VISITING");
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
        boolean college="COLLEGE".equals(type);
        String joined=java.time.LocalDate.now().minusMonths(6).withDayOfMonth(1).toString();
        // A school's example uses a class, section and subject it really has in the current year, so it passes the check.
        List<String[]> real=college?List.of():jdbc.query("""
                select sc.class_name, sec.section_name, s.subject_name from app.section sec
                join app.academic_session ac on ac.tenant_id=sec.tenant_id and ac.academic_session_id=sec.academic_session_id
                join app.school_class sc on sc.tenant_id=sec.tenant_id and sc.class_id=sec.class_id
                left join app.course_offering co on co.tenant_id=sec.tenant_id and co.academic_session_id=sec.academic_session_id and co.class_id=sec.class_id
                left join app.subject s on s.tenant_id=co.tenant_id and s.subject_id=co.subject_id and s.status='ACTIVE'
                where sec.tenant_id=? and sec.institution_id=? and sec.status='ACTIVE' and ac.status='ACTIVE'
                order by sc.display_order, sec.section_name, s.subject_name nulls last limit 1
                """,(rs,n)->new String[]{rs.getString(1),rs.getString(2),rs.getString(3)},actor.tenantId(),institutionId);
        String schoolClass=real==null||real.isEmpty()?"Class 8/A":real.get(0)[0]+"/"+real.get(0)[1];
        String schoolSubject=real==null||real.isEmpty()||real.get(0)[2]==null?"Mathematics":real.get(0)[2];
        List<List<String>> samples=college
                ? List.of(List.of("Asha Rao","asha@example.edu","9876543210","HOD","Mathematics;Physics","BSc Computer Science/Semester 1/A","Science",joined,"PERMANENT","MSc Mathematics","8",sampleYear))
                : List.of(List.of("Asha Rao","asha@example.edu","9876543210","Teacher",schoolSubject,schoolClass,"",joined,"PERMANENT","BEd","5",sampleYear));
        String csv=XlsxSheets.toCsv(java.util.stream.Stream.concat(java.util.stream.Stream.of(HEADERS),samples.stream()).toList());
        List<ImportTemplateResponse.ColumnGuide> guide=columns(college,sampleYear).stream()
                .map(c->new ImportTemplateResponse.ColumnGuide(c.header(),c.required(),c.note(),c.choices())).toList();
        return new ImportTemplateResponse("STAFF","staff_import_"+type.toLowerCase()+".csv",HEADERS,samples,csv,guide);
    }

    /**
     * Every staff column with what to write in it. The notes repeat the rules the check step enforces (one Principal,
     * one class teacher per section, at most three teachers per subject), so the template says what will pass.
     */
    static List<XlsxSheets.Column> columns(boolean college, String sampleYear) {
        // The same labels StaffCsvRowValidator.mapRole accepts; HOD is college-only, Class Teacher school-only.
        List<String> roles=college
                ? List.of("Teacher","HOD","Principal","Accountant","Librarian","Office Staff")
                : List.of("Teacher","Class Teacher","Principal","Accountant","Librarian","Office Staff");
        int maxTeachers=com.edu360.api.academic.SubjectAllocationService.MAX_TEACHERS_PER_SUBJECT;
        Map<String,String> notes=Map.ofEntries(
                Map.entry("fullName","Full name as on official records, up to 150 characters."),
                Map.entry("email","Sign-in email, like name@example.com. Each staff member needs a different email, not already used in the school."),
                Map.entry("mobile","10 digits such as 9876543210, or with country code such as +919876543210."),
                Map.entry("role",String.join(", ",roles)+". Only one Principal per "+(college?"college":"school")+". You cannot give a role above your own."),
                Map.entry("subjects","Subjects they teach, separated by ; for example Mathematics;Physics. Each must be set up for the classes in this row. At most "+maxTeachers+" teachers per subject in a section."),
                Map.entry("classes",college
                        ? "Program/Semester/Section, separated by ; for example BSc Computer Science/Semester 1/A."
                        : "Class/Section, separated by ; for example Class 8/A;Class 9/B. A Class Teacher's section must not already have a class teacher."),
                Map.entry("department",college?"Department name, exactly as in Setup. Required for an HOD.":"Leave empty in a school."),
                Map.entry("joiningDate","Year-month-day, for example 2026-06-01. Not in the future."),
                Map.entry("employmentType","PERMANENT, CONTRACT, PART_TIME or VISITING."),
                Map.entry("qualification","Highest qualification, for example MSc Mathematics or BEd."),
                Map.entry("experienceYears","Years of experience, for example 5 or 5.5 (0 to 999.9)."),
                Map.entry("academicYear","Optional. The year the classes belong to, for example "+(sampleYear.isBlank()?"2026":sampleYear)+". Leave empty to use the current year."));
        List<XlsxSheets.Column> columns=new ArrayList<>();
        for(String h:HEADERS) columns.add(new XlsxSheets.Column(h,REQUIRED_HEADERS.contains(h)&&!OPTIONAL_CORE.contains(h),notes.getOrDefault(h,""),
                "role".equals(h)?roles:"employmentType".equals(h)?EMPLOYMENT_TYPES:List.of()));
        for(var entry:StaffImportDetails.COLUMNS) columns.add(new XlsxSheets.Column(entry.getKey(),false,entry.getValue(),
                switch(entry.getKey()){case "gender"->StaffImportDetails.GENDERS;case "bloodGroup"->StaffImportDetails.BLOOD_GROUPS;
                    case "maritalStatus"->StaffImportDetails.MARITAL;case "staffCategory"->StaffImportDetails.CATEGORIES;default->List.of();}));
        return List.copyOf(columns);
    }

    /**
     * The staff template as an Excel file: the 12 original columns (required ones in orange) followed by every optional
     * personal detail column, with dropdowns for role, job type, gender, blood group and marital status.
     */
    public byte[] templateXlsx(RbacPrincipal actor, UUID institutionId) {
        ImportTemplateResponse base=template(actor,institutionId);
        boolean college=base.filename().contains("college");
        List<String> sample=new ArrayList<>(base.sampleRows().get(0));
        sample.addAll(List.of("1988-04-21","Female","O+","Ravi Rao","Married","Indian","asha.personal@example.com",
                "9876500000","12, MG Road","Near City Park","Bengaluru","Karnataka","560001","IN","1234",
                "Ravi Rao","Spouse","9876511111","",""));
        return XlsxSheets.template("Staff",columns(college,base.sampleRows().get(0).get(11)),List.of(sample));
    }

    /** An uploaded .xlsx (or .csv) file: turned into rows and checked exactly like a CSV. */
    @Transactional
    public ImportJobResponse checkFile(RbacPrincipal actor, UUID institutionId, byte[] bytes) {
        if(bytes==null||bytes.length==0) throw new BusinessRuleViolationException("EMPTY_IMPORT_FILE",
                "Choose a staff file before checking it. If you need a template, download it first.");
        String csv=XlsxSheets.looksLikeXlsx(bytes)?XlsxSheets.toCsv(XlsxSheets.read(bytes)):new String(bytes,StandardCharsets.UTF_8);
        return check(actor,institutionId,csv);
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
        for(String required:REQUIRED_HEADERS) if(!MAY_BE_ABSENT.contains(required)&&!header.containsKey(key(required)))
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
        Instant at=DbClock.now(jdbc);
        ImportJob job=ImportJob.builder().id(new ImportJobId(tenantId,jobId)).institutionId(institutionId)
                .importKind("STAFF").uploadedBy(actor.userAccountId()).sourceFileId(fileId).status("VALIDATING")
                .totalRows((int)parsed.subList(1,parsed.size()).stream().filter(r->!r.stream().allMatch(String::isBlank)).count()).validRows(0).errorRows(0).createdAt(at)
                .createdBy(actor.userAccountId()).updatedAt(at).updatedBy(actor.userAccountId()).rowVersion(1).build();
        jobs.save(job);
        Set<String> seen=new HashSet<>();int valid=0,invalid=0;
        StaffCsvRowValidator.FileState fileState=new StaffCsvRowValidator.FileState(seen,actor.userAccountId());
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
            StaffCsvRowValidator.Result result=validator.validate(row,tenantId,institutionId,fileState.row(i+1),college);
            List<StaffCsvRowValidator.Issue> issues=new ArrayList<>(result.issues());
            issues.addAll(StaffImportDetails.read(name->get(cells,header,name)).validate());
            if(issues.isEmpty()) valid++;
            else { invalid++; errors.save(rowError(actor,jobId,i+1,issues,raw.fullName())); }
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
        StaffCsvRowValidator.FileState startState=new StaffCsvRowValidator.FileState(seenEmails,actor.userAccountId());
        int lateValidationErrors=0;
        for(int i=1;i<parsed.size();i++) if(!bad.contains(i+1)&&!parsed.get(i).stream().allMatch(String::isBlank)) {
            StaffBulkImportRowService.Row raw=row(parsed.get(i),header);
            StaffCsvRowValidator.Result checked=validator.validate(
                    new StaffCsvRowValidator.Row(raw.fullName(),raw.email(),raw.mobile(),get(parsed.get(i),header,"role"),
                            raw.subjects(),raw.classes(),raw.department(),get(parsed.get(i),header,"joiningdate"),
                            raw.employmentType(),raw.qualification(),raw.experienceYears(),get(parsed.get(i),header,"academicyear")),
                    actor.tenantId(),job.getInstitutionId(),startState.row(i+1),college);
            List<String> cellsNow=parsed.get(i);
            StaffImportDetails details=StaffImportDetails.read(name->get(cellsNow,header,name));
            List<StaffCsvRowValidator.Issue> lateIssues=new ArrayList<>(checked.issues());
            lateIssues.addAll(details.validate());
            if(!lateIssues.isEmpty()) {
                lateValidationErrors++;
                errors.save(rowError(actor,jobId,i+1,lateIssues,raw.fullName()));
                continue;
            }
            rows.add(new StaffBulkImportExecutor.NumberedRow(i+1,new StaffBulkImportRowService.Row(
                    raw.fullName(),raw.email(),raw.mobile(),checked.roleCode(),raw.subjects(),raw.classes(),
                    raw.department(),raw.joiningDate(),raw.employmentType(),raw.qualification(),raw.experienceYears(),
                    get(parsed.get(i),header,"academicyear"),details)));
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

    /**
     * One record per row: app.import_row_error is unique on (tenant, job, row), so several problems in a row are joined
     * into one plain message ("gender: ...; mobile: ...") instead of one insert each, which failed the whole check.
     */
    static ImportRowError rowError(RbacPrincipal actor,UUID jobId,int rowNumber,List<StaffCsvRowValidator.Issue> issues) {
        return rowError(actor,jobId,rowNumber,issues,null);
    }
    static ImportRowError rowError(RbacPrincipal actor,UUID jobId,int rowNumber,List<StaffCsvRowValidator.Issue> issues,String fullName) {
        String fields=String.join(", ",issues.stream().map(StaffCsvRowValidator.Issue::field).distinct().toList());
        String message=issues.size()==1?issues.get(0).message()
                :"This row has "+issues.size()+" problems:\n"+String.join("\n",issues.stream().map(x->x.field()+": "+x.message()).distinct().toList());
        // Every problem is kept in full in rowData; error_message (500 characters) holds a summary.
        List<ImportRowError.Problem> problems=issues.stream().map(x->new ImportRowError.Problem(x.field(),x.message())).toList();
        return ImportRowError.builder().id(new ImportRowErrorId(actor.tenantId(),UUID.randomUUID())).importJobId(jobId)
                .rowNumber(rowNumber).fieldName(clip(fields,100))
                .errorCode(issues.size()==1?issues.get(0).code():"MULTIPLE_PROBLEMS")
                .errorMessage(clip(message,ImportRowError.MAX_MESSAGE))
                .rowData(ImportRowError.withProblems(ImportRowError.nameData(fullName),problems))
                .createdAt(Instant.now()).createdBy(actor.userAccountId()).updatedAt(Instant.now())
                .updatedBy(actor.userAccountId()).build();
    }
    private static String clip(String value,int max){return value.length()<=max?value:value.substring(0,max-1)+"…";}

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
