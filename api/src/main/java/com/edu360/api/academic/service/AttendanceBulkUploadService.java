package com.edu360.api.academic.service;

import com.edu360.api.approval.ApprovalOutcomeHandler;
import com.edu360.api.approval.ApprovalRequest;
import com.edu360.api.approval.ApprovalRequestId;
import com.edu360.api.approval.ApprovalRequestRepository;
import com.edu360.api.approval.ApprovalStep;
import com.edu360.api.approval.ApprovalStepId;
import com.edu360.api.approval.ApprovalStepRepository;
import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.exception.BusinessRuleViolationException;
import com.edu360.api.exception.ResourceNotFoundException;
import com.edu360.api.files.FileObject;
import com.edu360.api.files.FileObjectId;
import com.edu360.api.files.FileObjectRepository;
import com.edu360.api.files.LocalFileStorage;
import com.edu360.api.imports.ImportJob;
import com.edu360.api.imports.ImportJobId;
import com.edu360.api.imports.ImportJobRepository;
import com.edu360.api.imports.ImportRowError;
import com.edu360.api.imports.ImportRowErrorId;
import com.edu360.api.imports.ImportRowErrorRepository;
import com.edu360.api.rbac.PermissionEvaluatorService;
import com.edu360.api.rbac.RbacPrincipal;
import com.edu360.api.rbac.RbacScope;
import com.edu360.api.rbac.RbacTarget;
import com.edu360.api.tenant.TenantContext;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Attendance adapter over the shared ImportJob/ImportRowError framework. */
@Service
public class AttendanceBulkUploadService implements ApprovalOutcomeHandler {
    private static final List<String> HEADERS = List.of("class", "section", "date", "student_admission_number", "status");
    private final JdbcTemplate jdbc;
    private final PermissionEvaluatorService permissions;
    private final ImportJobRepository jobs;
    private final ImportRowErrorRepository errors;
    private final FileObjectRepository files;
    private final LocalFileStorage storage;
    private final com.edu360.api.files.FileScanner scanner;
    private AttendanceMessagePort messagePort=AttendanceMessagePort.NO_OP;
    @Autowired(required=false) public void setMessagePort(AttendanceMessagePort port){this.messagePort=port==null?AttendanceMessagePort.NO_OP:port;}
    private com.edu360.api.approval.StandaloneSchoolApprovals standaloneApprovals;

    private com.edu360.api.approval.StandaloneCollegeApprovals collegeApprovals;

    /** Standalone-college approval ladder (decision TPA-16). Optional so existing callers and tests are unchanged. */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setStandaloneCollegeApprovals(com.edu360.api.approval.StandaloneCollegeApprovals approvals) {
        this.collegeApprovals = approvals;
    }

    /** Standalone school ladder, else standalone college ladder, else null (the existing path for every other tenant). */
    private java.util.List<String> ladderStepRoles(UUID tenantId, UUID institutionId,
            com.edu360.api.approval.StandaloneSchoolApprovalChain.Kind kind, String requesterRole) {
        java.util.List<String> roles = standaloneApprovals == null ? null
                : standaloneApprovals.stepRoles(tenantId, institutionId, kind, requesterRole);
        if (roles == null && collegeApprovals != null) {
            roles = collegeApprovals.stepRoles(tenantId, institutionId, kind, requesterRole);
        }
        return roles;
    }

    private void insertLadderSteps(UUID tenantId, UUID approvalRequestId, java.util.List<String> roles, UUID actor,
            java.time.OffsetDateTime now) {
        if (standaloneApprovals != null) {
            standaloneApprovals.insertSteps(tenantId, approvalRequestId, roles, actor, now);
        } else {
            collegeApprovals.insertSteps(tenantId, approvalRequestId, roles, actor, now);
        }
    }
    /** Standalone-school approval chain (decision TPA-16). Optional so existing construction is unchanged. */
    @Autowired(required=false) public void setStandaloneSchoolApprovals(com.edu360.api.approval.StandaloneSchoolApprovals a){this.standaloneApprovals=a;}
    private final ApprovalRequestRepository approvalRequests;
    private final ApprovalStepRepository approvalSteps;

    public AttendanceBulkUploadService(JdbcTemplate jdbc, PermissionEvaluatorService permissions,
            ImportJobRepository jobs, ImportRowErrorRepository errors, FileObjectRepository files,
            LocalFileStorage storage, com.edu360.api.files.FileScanner scanner,
            ApprovalRequestRepository approvalRequests, ApprovalStepRepository approvalSteps) {
        this.jdbc=jdbc; this.permissions=permissions; this.jobs=jobs; this.errors=errors; this.files=files;
        this.storage=storage; this.scanner=scanner; this.approvalRequests=approvalRequests; this.approvalSteps=approvalSteps;
    }

    public Map<String,Object> template(UUID tenantId, TenantPrincipal actor, UUID institutionId) {
        authorize(tenantId, actor, institutionId, "ATTENDANCE_BULK_UPLOAD");
        String type=jdbc.queryForObject("SELECT institution_type FROM app.institution WHERE tenant_id=? AND institution_id=?",String.class,tenantId,institutionId);
        String first="SCHOOL".equalsIgnoreCase(type)?"Class 8":"B.Sc. Physics";
        String second="SCHOOL".equalsIgnoreCase(type)?"A":"Semester 1";
        String csv=String.join(",",HEADERS)+"\n"+first+","+second+",2026-11-30,ADM-0001,PRESENT\n";
        return Map.of("filename","attendance_upload_template.csv","headers",HEADERS,"sampleRows",List.of(List.of(first,second,"2026-11-30","ADM-0001","PRESENT")),"csv",csv);
    }

    @Transactional
    public Map<String,Object> validate(UUID tenantId, TenantPrincipal actor, UUID institutionId, String csvContent) {
        authorize(tenantId, actor, institutionId, "ATTENDANCE_BULK_UPLOAD");
        String activeRole=TenantContext.currentActiveRoleCode();
        if(activeRole==null||activeRole.isBlank()) throw new BusinessRuleViolationException("ACTIVE_ROLE_REQUIRED","Select your active role before uploading attendance.");
        boolean adminUpload=Set.of("COLLEGE_ADMIN","SCHOOL_ADMIN").contains(activeRole);
        if(csvContent==null||csvContent.isBlank()) throw new BusinessRuleViolationException("ATTENDANCE_CSV_REQUIRED","Choose an attendance CSV file before checking it.");
        List<List<String>> parsed=parse(csvContent);
        if(parsed.size()<2) throw new BusinessRuleViolationException("ATTENDANCE_CSV_EMPTY","The file must include the template header and at least one student row.");
        Map<String,Integer> header=index(parsed.get(0));
        for(String name:HEADERS) if(!header.containsKey(name)) throw new BusinessRuleViolationException("ATTENDANCE_HEADER_MISSING","The file is missing the '"+name+"' column. Download the current attendance template and try again.");
        UUID jobId=UUID.randomUUID(), fileId=UUID.randomUUID(), uploadId=UUID.randomUUID();
        byte[] bytes=csvContent.getBytes(StandardCharsets.UTF_8);
        if(bytes.length>10_485_760) throw new BusinessRuleViolationException("ATTENDANCE_CSV_TOO_LARGE","The attendance CSV must be no larger than 10 MiB.");
        try {
            String decoded=StandardCharsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(bytes)).toString();
            if(decoded.indexOf(0)>=0 || decoded.stripLeading().startsWith("<")) throw new IllegalArgumentException("CSV content is not plain text.");
        } catch(java.nio.charset.CharacterCodingException ex) {
            throw new BusinessRuleViolationException("ATTENDANCE_CSV_ENCODING_INVALID","Save the attendance file as UTF-8 CSV and upload it again.");
        } catch(IllegalArgumentException ex) {
            throw new BusinessRuleViolationException("ATTENDANCE_CSV_CONTENT_INVALID","Upload a plain CSV file, not a web page or binary document.");
        }
        String contentType="text/csv";
        com.edu360.api.files.FileScanner.ScanResult scan=scanner.scan(bytes);
        if(scan==com.edu360.api.files.FileScanner.ScanResult.PENDING) throw new BusinessRuleViolationException("FILE_SCAN_PENDING",
                "Files are waiting for the virus check. The attendance import has not started. Wait for the check and try again; contact your institution Admin if the message continues.");
        if(scan==com.edu360.api.files.FileScanner.ScanResult.INFECTED) throw new BusinessRuleViolationException("FILE_INFECTED",
                "The attendance file was blocked because the virus check found a threat. Do not upload it again; contact your institution Admin.");
        String sha=sha256(bytes), key=storage.store(tenantId,fileId,new ByteArrayInputStream(bytes));
        files.save(FileObject.builder().id(new FileObjectId(tenantId,fileId)).institutionId(institutionId)
                .purpose("ATTENDANCE_UPLOAD").storageKey(key).originalFilename("attendance_upload.csv")
                .contentType(contentType).sizeBytes((long)bytes.length).sha256(sha).scanStatus(scan.name()).status("ACTIVE")
                .uploadedBy(actor.userAccountId()).createdBy(actor.userAccountId()).updatedBy(actor.userAccountId()).build());
        int total=(int)parsed.subList(1,parsed.size()).stream().filter(row->!blank(row)).count();
        if(total==0) throw new BusinessRuleViolationException("ATTENDANCE_CSV_EMPTY","The file does not contain any student rows.");
        Instant at=com.edu360.api.imports.DbClock.now(jdbc);
        ImportJob job=ImportJob.builder().id(new ImportJobId(tenantId,jobId)).institutionId(institutionId)
                .importKind("ATTENDANCE").uploadedBy(actor.userAccountId()).sourceFileId(fileId).status("VALIDATED")
                .totalRows(total).validRows(0).errorRows(0).createdAt(at).createdBy(actor.userAccountId())
                .updatedAt(at).updatedBy(actor.userAccountId()).rowVersion(1).build();
        jobs.save(job);
        String uploaderKind=adminUpload?"ADMIN":"ASSIGNED_TEACHER";
        Set<String> seen=new HashSet<>(); int valid=0, invalid=0;
        for(int i=1;i<parsed.size();i++) {
            List<String> cells=parsed.get(i); if(blank(cells)) continue;
            List<String> issues=new ArrayList<>();
            String className=get(cells,header,"class"), sectionName=get(cells,header,"section");
            String admission=get(cells,header,"student_admission_number");
            String status=get(cells,header,"status");
            LocalDate date=parseDate(get(cells,header,"date"));
            if(className==null||className.isBlank()) issues.add("Class or Program is required.");
            if(sectionName==null||sectionName.isBlank()) issues.add("Section or Semester is required.");
            if(date==null) issues.add("Date must use YYYY-MM-DD.");
            if(admission==null||admission.isBlank()) issues.add("Student admission number is required.");
            if(status==null||!List.of("PRESENT","ABSENT","ON_APPROVED_LEAVE","NOT_HELD").contains(status.toUpperCase(java.util.Locale.ROOT))) issues.add("Status must be PRESENT, ABSENT, ON_APPROVED_LEAVE or NOT_HELD.");
            String unique=(String.valueOf(className).trim()+"|"+String.valueOf(sectionName).trim()+"|"+date+"|"+String.valueOf(admission).trim()).toLowerCase(java.util.Locale.ROOT);
            if(!seen.add(unique)) issues.add("This student appears more than once for the same class, section and date.");
            Row row=null;
            if(issues.isEmpty()) {
                row=resolveRow(tenantId,institutionId,className.trim(),sectionName.trim(),date,admission.trim(),status.toUpperCase(java.util.Locale.ROOT));
                if(row==null) issues.add("No unique open register matched this student, class or program, section or semester and date. If several college periods match, use the period attendance register.");
                else if(!adminUpload && !actor.userAccountId().equals(row.markerUserId())) issues.add("You can upload attendance only for classes or periods assigned to you.");
                else if("NOT_HELD".equals(row.heldStatus()) && !"NOT_HELD".equals(row.status())) issues.add("The register is marked not held; use NOT_HELD status.");
                else if("HELD".equals(row.heldStatus()) && "NOT_HELD".equals(row.status())) issues.add("The register is held; NOT_HELD is not a valid entry.");
            }
            if(issues.isEmpty()) { valid++; }
            else {
                invalid++;
                // One record per row (unique per tenant, job, row): several problems are joined into one message.
                String joined=String.join("; ",issues);
                errors.save(ImportRowError.builder().id(new ImportRowErrorId(tenantId,UUID.randomUUID()))
                        .importJobId(jobId).rowNumber(i+1).fieldName("row").errorCode("ATTENDANCE_ROW_INVALID")
                        .errorMessage(joined.length()>500?joined.substring(0,499)+"…":joined).rowData("{}").createdAt(Instant.now()).createdBy(actor.userAccountId())
                         .updatedAt(Instant.now()).updatedBy(actor.userAccountId()).rowVersion(1).build());
            }
        }
        job.setStatus("VALIDATED"); job.setValidRows(valid); job.setErrorRows(invalid); jobs.save(job);
        UUID approvalId=null;
        if(adminUpload && invalid==0) {
            approvalId=UUID.randomUUID();
            String role= "SCHOOL".equalsIgnoreCase(jdbc.queryForObject("SELECT institution_type FROM app.institution WHERE tenant_id=? AND institution_id=?",String.class,tenantId,institutionId))
                    ? "Principal" : "Principal";
            Instant now=Instant.now();
            approvalRequests.saveAndFlush(ApprovalRequest.builder().id(new ApprovalRequestId(tenantId,approvalId)).institutionId(institutionId)
                    .processCode("ATTENDANCE_BULK_UPLOAD_ADMIN").subjectType("ATTENDANCE_BULK_UPLOAD").subjectId(uploadId)
                    .requestedByUserId(actor.userAccountId()).requesterActiveRole(activeRole).status("PENDING")
                    .currentStepNo((short)1).createdAt(now).createdBy(actor.userAccountId()).updatedAt(now)
                    .updatedBy(actor.userAccountId()).rowVersion(1).build());
            java.util.List<String> standaloneRoles=ladderStepRoles(tenantId,institutionId,
                            com.edu360.api.approval.StandaloneSchoolApprovalChain.Kind.RECORDS,activeRole);
            if(standaloneRoles!=null) {
                insertLadderSteps(tenantId,approvalId,standaloneRoles,actor.userAccountId(),
                        java.time.OffsetDateTime.ofInstant(now,java.time.ZoneOffset.UTC));
            } else {
            approvalSteps.save(ApprovalStep.builder().id(new ApprovalStepId(tenantId,UUID.randomUUID()))
                    .approvalRequestId(approvalId).stepNo((short)1).approverRoleCode(role).decision("PENDING")
                    .createdAt(now).createdBy(actor.userAccountId()).updatedAt(now).updatedBy(actor.userAccountId()).rowVersion(1).build());
            }
        }
        jdbc.update("""
                INSERT INTO app.attendance_bulk_upload
                (tenant_id,attendance_bulk_upload_id,institution_id,import_job_id,uploader_kind,status,approval_request_id,row_count,error_count,created_by,updated_by)
                VALUES (?,?,?,?,?,?,?,?,?,?,?)
                """,tenantId,uploadId,institutionId,jobId,uploaderKind,invalid>0?"FAILED":(adminUpload?"PENDING_APPROVAL":"STAGED"),
                approvalId,total,invalid,actor.userAccountId(),actor.userAccountId());
        Map<String,Object> result=jdbc.queryForMap("SELECT attendance_bulk_upload_id,status,row_count,error_count,approval_request_id FROM app.attendance_bulk_upload WHERE tenant_id=? AND attendance_bulk_upload_id=?",tenantId,uploadId);
        result.put("rowErrors",errors.findByIdTenantIdAndImportJobIdOrderByRowNumberAsc(tenantId,jobId).stream().map(e->Map.of("row",e.getRowNumber(),"field",e.getFieldName(),"message",e.getErrorMessage())).toList());
        return result;
    }

    @Transactional
    public Map<String,Object> apply(UUID tenantId, TenantPrincipal actor, UUID uploadId) {
        Map<String,Object> upload=upload(tenantId,uploadId);
        authorize(tenantId,actor,(UUID)upload.get("institution_id"),"ATTENDANCE_BULK_UPLOAD");
        if(!"ASSIGNED_TEACHER".equals(upload.get("uploader_kind")) || !"STAGED".equals(upload.get("status"))) {
            throw new BusinessRuleViolationException("ATTENDANCE_UPLOAD_APPROVAL_REQUIRED","This upload must be approved in the shared approval inbox before it can be applied.");
        }
        applyRows(tenantId,uploadId,actor.userAccountId());
        return upload(tenantId,uploadId);
    }

    @Override public boolean supports(ApprovalRequest request) {
        return request!=null && "ATTENDANCE_BULK_UPLOAD".equalsIgnoreCase(request.getSubjectType());
    }

    @Override @Transactional public void apply(UUID tenantId, ApprovalRequest request, boolean approved, UUID actorUserId) {
        if(!supports(request)) return;
        if(!approved) {
            jdbc.update("UPDATE app.attendance_bulk_upload SET status='REJECTED',updated_by=? WHERE tenant_id=? AND attendance_bulk_upload_id=? AND status='PENDING_APPROVAL'",actorUserId,tenantId,request.getSubjectId());
            return;
        }
        applyRows(tenantId,request.getSubjectId(),actorUserId);
    }

    private void applyRows(UUID tenantId,UUID uploadId,UUID actor) {
        Map<String,Object> upload=upload(tenantId,uploadId);
        if(!List.of("STAGED","APPROVED","PENDING_APPROVAL").contains(String.valueOf(upload.get("status"))))
            throw new BusinessRuleViolationException("ATTENDANCE_UPLOAD_NOT_READY","This upload is not ready to apply.");
        UUID jobId=(UUID)upload.get("import_job_id");
        ImportJob job=jobs.findByIdTenantIdAndIdImportJobId(tenantId,jobId).orElseThrow(()->new ResourceNotFoundException("Attendance import job not found."));
        if(!"VALIDATED".equals(job.getStatus())) throw new BusinessRuleViolationException("ATTENDANCE_UPLOAD_NOT_VALIDATED","Validate the complete attendance file again before applying it.");
        job.setStatus("IMPORTING"); job.setImportMode("CLEAN_ONLY"); job.setStartedAt(Instant.now());
        job.setUpdatedAt(Instant.now()); job.setUpdatedBy(actor); jobs.save(job);
        if(job.getErrorRows()!=null && job.getErrorRows()>0) throw new BusinessRuleViolationException("ATTENDANCE_UPLOAD_HAS_ERRORS","This file contains row errors. Correct them and upload a clean file before approval or application.");
        FileObject file=files.findById(new FileObjectId(tenantId,job.getSourceFileId())).orElseThrow(()->new ResourceNotFoundException("Attendance CSV source file is unavailable."));
        if(!"CLEAN".equals(file.getScanStatus())) throw new BusinessRuleViolationException("ATTENDANCE_CSV_SCAN_PENDING","The attendance file has not passed security scanning. Contact your institution administrator.");
        byte[] sourceBytes=storage.read(file.getStorageKey());
        if(!java.util.Objects.equals(file.getSha256(),sha256(sourceBytes)))
            throw new BusinessRuleViolationException("ATTENDANCE_UPLOAD_FILE_CHANGED","The stored attendance file no longer matches the validated upload. Upload a fresh copy.");
        List<List<String>> parsed=parse(new String(sourceBytes,StandardCharsets.UTF_8));
        if(parsed.isEmpty()) throw new BusinessRuleViolationException("ATTENDANCE_UPLOAD_FILE_EMPTY","The validated attendance file is empty. Upload a fresh copy.");
        Map<String,Integer> header=index(parsed.get(0));
        int nonBlankRows=(int)parsed.subList(1,parsed.size()).stream().filter(row->!blank(row)).count();
        if(!header.keySet().containsAll(HEADERS)||nonBlankRows!=(job.getTotalRows()==null?0:job.getTotalRows()))
            throw new BusinessRuleViolationException("ATTENDANCE_UPLOAD_FILE_CHANGED","The stored attendance file no longer matches the validated upload. Upload a fresh copy.");
        int applied=0;
        Map<UUID,List<UUID>> notifications=new HashMap<>();
        for(int i=1;i<parsed.size();i++) {
            List<String> cells=parsed.get(i); if(blank(cells)) continue;
            LocalDate date=parseDate(get(cells,header,"date"));
            String rawStatus=get(cells,header,"status");
            if(date==null||rawStatus==null) throw new BusinessRuleViolationException("ATTENDANCE_UPLOAD_FILE_CHANGED","A validated attendance row is now incomplete. Upload a fresh copy.");
            String status=rawStatus.toUpperCase(java.util.Locale.ROOT);
            Row row=resolveRow(tenantId,(UUID)upload.get("institution_id"),get(cells,header,"class"),get(cells,header,"section"),date,get(cells,header,"student_admission_number"),status);
            if(row==null) throw new BusinessRuleViolationException("ATTENDANCE_UPLOAD_STALE","A previously validated row no longer matches an open attendance register. Validate a fresh file.");
            if("ASSIGNED_TEACHER".equals(upload.get("uploader_kind"))&&!actor.equals(row.markerUserId())) throw new BusinessRuleViolationException("ATTENDANCE_UPLOAD_SCOPE_CHANGED","You can apply only attendance sessions assigned to you.");
            if(("NOT_HELD".equals(row.heldStatus())&&!"NOT_HELD".equals(status))||("HELD".equals(row.heldStatus())&&"NOT_HELD".equals(status)))
                throw new BusinessRuleViolationException("ATTENDANCE_UPLOAD_STALE","The register's held status changed after validation. Validate a fresh file.");
            jdbc.update("""
                    INSERT INTO app.attendance_entry
                    (tenant_id,attendance_entry_id,institution_id,attendance_session_id,enrollment_id,academic_year,status,recorded_via,recorded_by_user_id,created_by,updated_by)
                    VALUES (?,?,?,?,?,?,?,'BULK_UPLOAD',?,?,?)
                    ON CONFLICT (tenant_id,institution_id,attendance_session_id,enrollment_id,academic_year)
                    DO UPDATE SET status=EXCLUDED.status,recorded_via=EXCLUDED.recorded_via,leave_request_id=EXCLUDED.leave_request_id,status_before_leave_adjustment=EXCLUDED.status_before_leave_adjustment,recorded_by_user_id=EXCLUDED.recorded_by_user_id,updated_by=EXCLUDED.updated_by
                    """,tenantId,UUID.randomUUID(),upload.get("institution_id"),row.sessionId(),row.enrollmentId(),row.academicYear(),row.status(),actor,actor,actor);
            notifications.computeIfAbsent(row.sessionId(),ignored->new ArrayList<>()).add(row.enrollmentId());
            applied++;
        }
        notifications.forEach((sessionId,enrollmentIds)->messagePort.attendanceRecorded(tenantId,(UUID)upload.get("institution_id"),sessionId,List.copyOf(enrollmentIds)));
        jdbc.update("UPDATE app.attendance_bulk_upload SET status='APPLIED',applied_at=now(),updated_by=? WHERE tenant_id=? AND attendance_bulk_upload_id=?",actor,tenantId,uploadId);
        job.setStatus("COMPLETED"); job.setFinishedAt(Instant.now()); job.setUpdatedAt(Instant.now()); job.setUpdatedBy(actor); jobs.save(job);
    }

    private Map<String,Object> upload(UUID tenantId,UUID uploadId) {
        try{return jdbc.queryForMap("SELECT * FROM app.attendance_bulk_upload WHERE tenant_id=? AND attendance_bulk_upload_id=?",tenantId,uploadId);}
        catch(org.springframework.dao.EmptyResultDataAccessException ex){throw new ResourceNotFoundException("Attendance upload not found.");}
    }

    private Row resolveRow(UUID tenant,UUID institution,String className,String sectionName,LocalDate date,String admission,String status) {
        List<Map<String,Object>> rows=jdbc.queryForList("""
                SELECT s.attendance_session_id,s.academic_year,s.held_status,s.marked_by_user_id,e.enrollment_id
                  FROM app.attendance_session s
                  JOIN app.student_enrollment e ON e.tenant_id=s.tenant_id AND e.institution_id=s.institution_id
                   AND e.outcome='IN_PROGRESS' AND e.ended_on IS NULL
                  JOIN app.student_profile p ON p.tenant_id=e.tenant_id AND p.institution_id=e.institution_id
                   AND p.student_profile_id=e.student_profile_id AND p.admission_id=?
                  JOIN app.section sec ON sec.tenant_id=e.tenant_id AND sec.institution_id=e.institution_id AND sec.section_id=e.section_id
                  LEFT JOIN app.subject_group_member gm ON gm.tenant_id=s.tenant_id AND gm.institution_id=s.institution_id
                   AND gm.subject_group_id=s.subject_group_id AND gm.enrollment_id=e.enrollment_id
                  LEFT JOIN app.school_class sc ON sc.tenant_id=sec.tenant_id AND sc.institution_id=sec.institution_id AND sc.class_id=sec.class_id
                  LEFT JOIN app.semester sem ON sem.tenant_id=sec.tenant_id AND sem.institution_id=sec.institution_id AND sem.semester_id=sec.semester_id
                  LEFT JOIN app.program_year py ON py.tenant_id=sem.tenant_id AND py.institution_id=sem.institution_id AND py.program_year_id=sem.program_year_id
                  LEFT JOIN app.program pr ON pr.tenant_id=py.tenant_id AND pr.institution_id=py.institution_id AND pr.program_id=py.program_id
                 WHERE s.tenant_id=? AND s.institution_id=? AND s.attendance_date=? AND s.submitted_at IS NULL
                   AND (s.section_id=sec.section_id OR gm.enrollment_id IS NOT NULL)
                   AND (lower(sc.class_name)=lower(?) OR lower(pr.program_name)=lower(?))
                   AND (lower(sec.section_name)=lower(?) OR lower(sem.label)=lower(?))
                """,admission,tenant,institution,date,className,className,sectionName,sectionName);
        if(rows.size()!=1) return null;
        Map<String,Object> row=rows.get(0);
        return new Row((UUID)row.get("attendance_session_id"),(UUID)row.get("enrollment_id"),
                ((Number)row.get("academic_year")).shortValue(),String.valueOf(row.get("held_status")),
                (UUID)row.get("marked_by_user_id"),status);
    }

    private void authorize(UUID tenant,TenantPrincipal actor,UUID institution,String action) {
        if(actor==null||!tenant.equals(actor.tenantId())) throw new com.edu360.api.exception.UnauthorizedException("Sign in to the correct institution before using attendance uploads.");
        permissions.authorize(new RbacPrincipal(tenant,actor.userAccountId()),action,RbacScope.institution(institution),RbacTarget.NONE);
    }
    private record Row(UUID sessionId,UUID enrollmentId,short academicYear,String heldStatus,UUID markerUserId,String status) {}
    private static boolean blank(List<String> row){return row.stream().allMatch(String::isBlank);}
    private static LocalDate parseDate(String value){try{return value==null?null:LocalDate.parse(value.trim());}catch(Exception ex){return null;}}
    private static String get(List<String> row,Map<String,Integer> header,String key){Integer i=header.get(key);return i==null||i>=row.size()?null:row.get(i).trim();}
    private static Map<String,Integer> index(List<String> cells){Map<String,Integer> map=new HashMap<>();for(int i=0;i<cells.size();i++){String name=cells.get(i).replace(String.valueOf((char)0xFEFF),"").trim().toLowerCase(java.util.Locale.ROOT);if(map.putIfAbsent(name,i)!=null)throw new BusinessRuleViolationException("ATTENDANCE_HEADER_DUPLICATE","The CSV contains a duplicate column name. Download the current template and try again.");}return map;}
    private static String sha256(byte[] bytes){try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));}catch(Exception ex){throw new IllegalStateException("SHA-256 is unavailable.",ex);}}
    private static List<List<String>> parse(String csv){
        List<List<String>> rows=new ArrayList<>();List<String> row=new ArrayList<>();StringBuilder cell=new StringBuilder();boolean quoted=false;
        for(int i=0;i<csv.length();i++){char ch=csv.charAt(i);
            if(ch=='"'&&quoted&&i+1<csv.length()&&csv.charAt(i+1)=='"'){cell.append('"');i++;}
            else if(ch=='"')quoted=!quoted;
            else if(ch==','&&!quoted){row.add(cell.toString().trim());cell.setLength(0);}
            else if((ch=='\n'||ch=='\r')&&!quoted){if(ch=='\r'&&i+1<csv.length()&&csv.charAt(i+1)=='\n')i++;row.add(cell.toString().trim());rows.add(row);row=new ArrayList<>();cell.setLength(0);}
            else cell.append(ch);
        }
        if(quoted) throw new BusinessRuleViolationException("ATTENDANCE_CSV_QUOTES_INVALID","A quoted CSV value is not closed. Correct the file and upload it again.");
        if(cell.length()>0||!row.isEmpty()){row.add(cell.toString().trim());rows.add(row);}return rows;
    }
}
