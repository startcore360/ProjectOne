package com.edu360.api.student;

import com.edu360.api.audit.AuditEntry;
import com.edu360.api.audit.AuditEventType;
import com.edu360.api.audit.AuditLogService;
import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.approval.ApprovalRequest;
import com.edu360.api.approval.ApprovalRequestId;
import com.edu360.api.approval.ApprovalRequestRepository;
import com.edu360.api.approval.ApprovalStep;
import com.edu360.api.approval.ApprovalStepId;
import com.edu360.api.approval.ApprovalStepRepository;
import com.edu360.api.governance.service.NoDuesVerificationService;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.edu360.api.exception.BusinessRuleViolationException;
import com.edu360.api.exception.ResourceNotFoundException;
import com.edu360.api.rbac.PermissionEvaluatorService;
import com.edu360.api.rbac.RbacPrincipal;
import com.edu360.api.rbac.RbacScope;
import com.edu360.api.rbac.RbacTarget;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class StudentDirectoryService {
    private static final int PAGE_SIZE = 50;
    private final NamedParameterJdbcTemplate jdbc;
    private final PermissionEvaluatorService permissions;
    private final ObjectMapper objectMapper;
    private final NoDuesVerificationService noDues;
    private final ApprovalRequestRepository approvalRequests;
    private final ApprovalStepRepository approvalSteps;
    private final AuditLogService audit;

    public StudentDirectoryService(NamedParameterJdbcTemplate jdbc, PermissionEvaluatorService permissions,
            ObjectMapper objectMapper, NoDuesVerificationService noDues,
            ApprovalRequestRepository approvalRequests, ApprovalStepRepository approvalSteps,
            AuditLogService audit) {
        this.jdbc = jdbc; this.permissions = permissions; this.objectMapper = objectMapper;
        this.noDues = noDues; this.approvalRequests = approvalRequests; this.approvalSteps = approvalSteps;
        this.audit = audit;
    }

    private TeacherSectionAccess teacherAccess;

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
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setStandaloneSchoolApprovals(com.edu360.api.approval.StandaloneSchoolApprovals approvals) {
        this.standaloneApprovals = approvals;
    }

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setTeacherAccess(TeacherSectionAccess teacherAccess) { this.teacherAccess = teacherAccess; }

    private boolean teacherLimited() { return teacherAccess != null && teacherAccess.isRestricted(); }

    @Transactional(readOnly = true)
    public StudentDirectoryResponse list(UUID tenantId, TenantPrincipal actor, UUID institutionId,
            UUID departmentId, UUID programId, UUID batchId, UUID sectionId, String status, String q, String cursor) {
        if (institutionId == null) {
            // A person whose role belongs to one institution (for example the Principal) searching "all students"
            // means their own institution. Without this the check ran at tenant scope and was refused.
            var active = permissions.activeAssignment(new RbacPrincipal(tenantId, actor.userAccountId()));
            if (active.isPresent() && active.get().getScopeType() == com.edu360.api.rbac.ScopeType.INSTITUTION) {
                institutionId = active.get().getInstitutionId();
            }
        }
        authorize(tenantId, actor, "STUDENT_SEARCH", institutionId);
        Cursor after = decode(cursor);
        StringBuilder sql = new StringBuilder("""
            SELECT s.student_profile_id AS "studentProfileId", s.student_code AS "studentCode",
                   COALESCE(s.admission_id, s.student_code) AS "admissionId", s.full_name AS "fullName", s.preferred_name AS "preferredName",
                   s.status AS "status", s.institution_id AS "institutionId", s.department_id AS "departmentId",
                   s.program_id AS "programId", s.batch_id AS "batchId", e.section_id AS "sectionId",
                   e.roll_number AS "rollNumber", s.photo_file_id AS "photoFileId", s.updated_at AS "updatedAt",
                   -- BUG-04: sent with the row, so a role without the class list (Accountant) still sees the class.
                   CASE WHEN sc.class_id IS NOT NULL THEN CONCAT_WS(' - ', sc.class_name, sec.section_name)
                        ELSE NULLIF(CONCAT_WS(' · ', pr.program_name, sem.label, sec.section_name), '') END AS "classLabel"
              FROM app.student_profile s
              LEFT JOIN LATERAL (SELECT se.section_id, se.roll_number FROM app.student_enrollment se
                WHERE se.tenant_id=s.tenant_id AND se.student_profile_id=s.student_profile_id
                ORDER BY se.started_on DESC LIMIT 1) e ON true
              LEFT JOIN app.section sec ON sec.tenant_id=s.tenant_id AND sec.section_id=e.section_id
              LEFT JOIN app.school_class sc ON sc.tenant_id=sec.tenant_id AND sc.class_id=sec.class_id
              LEFT JOIN app.semester sem ON sem.tenant_id=sec.tenant_id AND sem.semester_id=sec.semester_id
              LEFT JOIN app.program_year py ON py.tenant_id=sem.tenant_id AND py.program_year_id=sem.program_year_id
              LEFT JOIN app.program pr ON pr.tenant_id=py.tenant_id AND pr.program_id=py.program_id
             WHERE s.tenant_id=:tenantId
            """);
        MapSqlParameterSource p = new MapSqlParameterSource("tenantId", tenantId);
        add(sql,p,"s.institution_id","institutionId",institutionId);
        add(sql,p,"s.department_id","departmentId",departmentId);
        add(sql,p,"s.program_id","programId",programId);
        add(sql,p,"s.batch_id","batchId",batchId);
        add(sql,p,"e.section_id","sectionId",sectionId);
        if (teacherLimited()) {
            // R-12: teachers list only the students of the sections and subject groups they teach.
            UUID none = new UUID(0L, 0L);
            java.util.List<UUID> secs = new java.util.ArrayList<>(teacherAccess.listableSections(tenantId, actor.userAccountId()));
            java.util.List<UUID> groups = new java.util.ArrayList<>(teacherAccess.teachingGroups(tenantId, actor.userAccountId()));
            if (secs.isEmpty()) secs.add(none);
            if (groups.isEmpty()) groups.add(none);
            sql.append(" AND (e.section_id IN (:teacherSections) OR EXISTS (SELECT 1 FROM app.subject_group_member tgm"
                    + " JOIN app.student_enrollment tge ON tge.tenant_id=tgm.tenant_id AND tge.enrollment_id=tgm.enrollment_id"
                    + " WHERE tgm.tenant_id=s.tenant_id AND tge.student_profile_id=s.student_profile_id"
                    + " AND tgm.subject_group_id IN (:teacherGroups)))");
            p.addValue("teacherSections", secs).addValue("teacherGroups", groups);
        }
        if (status != null && !status.isBlank()) { sql.append(" AND s.status=:status"); p.addValue("status", status.toUpperCase()); }
        if (q != null && !q.isBlank()) { sql.append(" AND (s.student_code ILIKE :q OR s.full_name ILIKE :q OR s.mobile ILIKE :q OR s.admission_id ILIKE :q)"); p.addValue("q", "%"+q.trim()+"%"); }
        if (after != null) {
            sql.append(" AND (s.student_code, s.student_profile_id) > (:afterCode, :afterId)");
            p.addValue("afterCode", after.code()).addValue("afterId", after.id());
        }
        sql.append(" ORDER BY s.student_code, s.student_profile_id LIMIT :limit");
        p.addValue("limit", PAGE_SIZE + 1);
        List<Map<String,Object>> rows = jdbc.queryForList(sql.toString(),p);
        boolean more = rows.size() > PAGE_SIZE;
        if (more) rows = rows.subList(0,PAGE_SIZE);
        String next = more && !rows.isEmpty() ? encode(String.valueOf(rows.get(rows.size()-1).get("studentCode")),
                (UUID) rows.get(rows.size()-1).get("studentProfileId")) : null;
        return new StudentDirectoryResponse(rows,next,more);
    }

    @Transactional(readOnly = true)
    public Map<String,Object> get(UUID tenantId, TenantPrincipal actor, UUID studentId) {
        Map<String,Object> row = jdbc.queryForMap("""
            SELECT s.student_profile_id, s.student_code, s.full_name, s.date_of_birth, s.admission_date,
                   COALESCE(s.admission_id, s.student_code) AS admission_id, s.gender, s.preferred_name, s.email, s.mobile,
                   s.address_line1, s.address_line2, s.city, s.state_region, s.postal_code, s.country_code,
                   s.status, s.status_reason, s.status_changed_at, s.institution_id, s.department_id,
                   s.program_id, s.batch_id, s.photo_file_id, s.updated_at, s.user_account_id
              FROM app.student_profile s WHERE s.tenant_id=:tenantId AND s.student_profile_id=:studentId
            """, Map.of("tenantId",tenantId,"studentId",studentId));
        authorize(tenantId,actor,"STUDENT_SEARCH",(UUID)row.get("institution_id"));
        if (teacherLimited()) {
            // R-12: a class teacher gets the full profile of own-section students; a subject teacher or
            // faculty member gets basic details of the students they teach; anyone else is refused.
            TeacherSectionAccess.Level level = teacherAccess.requireStudent(tenantId, actor.userAccountId(), studentId);
            if (level == TeacherSectionAccess.Level.BASIC) {
                Map<String,Object> basic = new java.util.LinkedHashMap<>();
                for (String key : java.util.List.of("student_profile_id","student_code","full_name","preferred_name",
                        "status","institution_id","department_id","program_id","batch_id","photo_file_id","updated_at")) {
                    basic.put(key, row.get(key));
                }
                return basic;
            }
        }
        return row;
    }

    @Transactional
    public Map<String,Object> update(UUID tenantId, TenantPrincipal actor, UUID studentId, StudentProfileUpdateRequest r) {
        Map<String,Object> current = get(tenantId,actor,studentId);
        authorize(tenantId,actor,"STUDENT_RECORD_EDIT",(UUID)current.get("institution_id"));
        if (r.status() != null) throw new BusinessRuleViolationException("STATUS_CHANGE_REQUIRED", "Use the dedicated student status-change action.");
        String status = (String)current.get("status");
        // "Male", "male" and "M" are all accepted; the database holds MALE / FEMALE / NON_BINARY / UNDISCLOSED.
        String gender = null;
        if (r.gender() != null && !r.gender().isBlank()) {
            gender = com.edu360.api.identity.PersonValues.gender(r.gender());
            if (gender == null) throw new BusinessRuleViolationException("INVALID_GENDER",
                "Gender '" + r.gender().trim() + "' is not one we can save. " + com.edu360.api.identity.PersonValues.GENDER_HELP, "gender");
        }
        MapSqlParameterSource p = new MapSqlParameterSource().addValue("tenantId",tenantId).addValue("studentId",studentId)
          .addValue("actor",actor.userAccountId()).addValue("fullName",r.fullName()).addValue("dateOfBirth",date(r.dateOfBirth()))
          .addValue("admissionDate",date(r.admissionDate())).addValue("admissionId",r.admissionId()).addValue("gender",gender)
          .addValue("preferredName",r.preferredName()).addValue("email",r.email()).addValue("mobile",r.mobile())
          .addValue("addressLine1",r.addressLine1()).addValue("addressLine2",r.addressLine2()).addValue("city",r.city())
          .addValue("stateRegion",r.stateRegion()).addValue("postalCode",r.postalCode()).addValue("countryCode",r.countryCode())
          .addValue("departmentId",uuid(r.departmentId())).addValue("programId",uuid(r.programId())).addValue("batchId",uuid(r.batchId()))
          .addValue("status",status).addValue("statusReason",r.statusReason());
        jdbc.update("""
          UPDATE app.student_profile SET
            full_name=COALESCE(:fullName,full_name), date_of_birth=COALESCE(:dateOfBirth,date_of_birth),
            admission_date=COALESCE(:admissionDate,admission_date), admission_id=COALESCE(:admissionId,admission_id),
            gender=COALESCE(:gender,gender), preferred_name=COALESCE(:preferredName,preferred_name),
            email=COALESCE(:email,email), mobile=COALESCE(:mobile,mobile),
            address_line1=COALESCE(:addressLine1,address_line1), address_line2=COALESCE(:addressLine2,address_line2),
            city=COALESCE(:city,city), state_region=COALESCE(:stateRegion,state_region),
            postal_code=COALESCE(:postalCode,postal_code), country_code=COALESCE(:countryCode,country_code),
            department_id=COALESCE(:departmentId,department_id), program_id=COALESCE(:programId,program_id),
            batch_id=COALESCE(:batchId,batch_id), status=:status,
            status_reason=CASE WHEN :status <> status THEN :statusReason ELSE COALESCE(:statusReason,status_reason) END,
            status_changed_at=CASE WHEN :status <> status THEN now() ELSE status_changed_at END,
            updated_by=:actor
          WHERE tenant_id=:tenantId AND student_profile_id=:studentId
          """,p);
        return get(tenantId,actor,studentId);
    }

    @Transactional
    public Map<String,Object> addNote(UUID tenantId,TenantPrincipal actor,UUID studentId,StudentNoteRequest r) {
        Map<String,Object> student=get(tenantId,actor,studentId);
        authorize(tenantId,actor,"NOTE_ADD",(UUID)student.get("institution_id"));
        String category=r.category().toUpperCase();
        if (!List.of("DISCIPLINE","HEALTH").contains(category))
            throw new BusinessRuleViolationException("INVALID_NOTE_CATEGORY","Unsupported note category.");
        if (r.correctsNoteId()!=null && !r.correctsNoteId().isBlank()) throw new BusinessRuleViolationException("NOTE_CORRECTION_ROUTE_REQUIRED","Use the append-only correction action to correct an existing note.");
        UUID noteId=UUID.randomUUID();
        jdbc.update("""
          INSERT INTO app.student_note(tenant_id,student_note_id,student_profile_id,institution_id,note_type,body,
            added_by_user_id,added_active_role,corrects_note_id,delete_after,created_by,updated_by)
          VALUES(:tenantId,:noteId,:studentId,:institutionId,:category,:body,:actor,:activeRole,:correctsNoteId,:deleteAfter,:actor,:actor)
          """,new MapSqlParameterSource().addValue("tenantId",tenantId).addValue("noteId",noteId).addValue("studentId",studentId)
            .addValue("institutionId",student.get("institution_id")).addValue("category",category).addValue("body",r.body())
            .addValue("actor",actor.userAccountId()).addValue("activeRole",activeRole(tenantId, actor.userAccountId()))
            .addValue("correctsNoteId",uuid(r.correctsNoteId())).addValue("deleteAfter",date(r.deleteAfter())));
        // Audit action codes must exist in ref.action_catalog (foreign key on app.audit_outbox).
        audit.record(new AuditEntry(AuditEventType.CREATE, "NOTE_ADD",
                "STUDENT_NOTE", noteId, (UUID) student.get("institution_id"), null,
                Map.of("noteType", category), 1, "H", "SUCCESS"));
        return jdbc.queryForMap("SELECT * FROM app.student_note WHERE tenant_id=:tenantId AND student_note_id=:noteId",
          Map.of("tenantId",tenantId,"noteId",noteId));
    }

    @Transactional
    public Map<String,Object> correctNote(UUID tenantId,TenantPrincipal actor,UUID studentId,UUID oldNoteId,StudentNoteRequest request) {
        Map<String,Object> old=jdbc.getJdbcTemplate().queryForMap("SELECT student_profile_id,institution_id,note_type,added_by_user_id FROM app.student_note WHERE tenant_id=? AND student_note_id=?",tenantId,oldNoteId);
        if(!studentId.equals(old.get("student_profile_id"))) throw new BusinessRuleViolationException("NOTE_STUDENT_MISMATCH","The selected note does not belong to this student.");
        if(!actor.userAccountId().equals(old.get("added_by_user_id"))) throw new com.edu360.api.exception.UnauthorizedException("Only the staff member who added the original note can correct it.");
        permissions.authorize(new RbacPrincipal(tenantId,actor.userAccountId()),"NOTE_CORRECT",RbacScope.institution((UUID)old.get("institution_id")),RbacTarget.NONE);
        String category=request.category().toUpperCase();
        if(!List.of("DISCIPLINE","HEALTH").contains(category)||!category.equals(old.get("note_type")))
            throw new BusinessRuleViolationException("NOTE_CORRECTION_CATEGORY_MISMATCH","A correction must keep the original note category.");
        UUID newNoteId=UUID.randomUUID();
        jdbc.update("""
                INSERT INTO app.student_note(tenant_id,student_note_id,student_profile_id,institution_id,note_type,body,
                    added_by_user_id,added_active_role,corrects_note_id,delete_after,created_by,updated_by)
                VALUES(:tenantId,:noteId,:studentId,:institutionId,:category,:body,:actor,:activeRole,:oldNoteId,:deleteAfter,:actor,:actor)
                """,new MapSqlParameterSource().addValue("tenantId",tenantId).addValue("noteId",newNoteId)
                .addValue("studentId",studentId).addValue("institutionId",old.get("institution_id"))
                .addValue("category",category).addValue("body",request.body()).addValue("actor",actor.userAccountId())
                .addValue("activeRole",activeRole(tenantId,actor.userAccountId())).addValue("oldNoteId",oldNoteId)
                .addValue("deleteAfter",date(request.deleteAfter())));
        audit.record(new AuditEntry(AuditEventType.EDIT, "NOTE_CORRECT",
                "STUDENT_NOTE", newNoteId, (UUID) old.get("institution_id"),
                Map.of("correctsNoteId", oldNoteId.toString()),
                Map.of("noteType", category), 1, "H", "SUCCESS"));
        return jdbc.getJdbcTemplate().queryForMap("SELECT student_note_id,student_profile_id,note_type,body,corrects_note_id,created_at FROM app.student_note WHERE tenant_id=? AND student_note_id=?",tenantId,newNoteId);
    }

    @Transactional
    public Map<String,Object> requestRecordCorrection(UUID tenantId,TenantPrincipal actor,UUID studentId,
            String field,String newValue,String details) {
        Map<String,Object> student=jdbc.getJdbcTemplate().queryForMap("SELECT institution_id,student_profile_id FROM app.student_profile WHERE tenant_id=? AND student_profile_id=?",tenantId,studentId);
        UUID institutionId=(UUID)student.get("institution_id");
        String role=activeRole(tenantId,actor.userAccountId());
        String requesterKind="STUDENT_COLLEGE".equals(role)?"STUDENT_SELF":"PARENT_SCHOOL".equals(role)?"SCHOOL_PARENT":null;
        if(requesterKind==null) throw new com.edu360.api.exception.UnauthorizedException("Only a college student or the linked school parent can request a record correction.");
        permissions.authorize(new RbacPrincipal(tenantId,actor.userAccountId()),"CERTIFICATE_REQUEST",RbacScope.institution(institutionId),RbacTarget.of(studentId));
        if(field==null||!List.of("full_name","admission_id","date_of_birth","admission_date","gender","preferred_name","email","mobile","address_line1","address_line2","city","state_region","postal_code","country_code").contains(field))
            throw new BusinessRuleViolationException("RECORD_CORRECTION_FIELD_INVALID","Choose a supported student record field.");
        if(newValue==null||newValue.isBlank()||newValue.length()>500) throw new BusinessRuleViolationException("RECORD_CORRECTION_VALUE_REQUIRED","Enter a valid new value of up to 500 characters.");
        if(details==null||details.isBlank()||details.length()>2000) throw new BusinessRuleViolationException("RECORD_CORRECTION_DETAILS_REQUIRED","Explain why the student record needs correction.");
        NoDuesVerificationService.ClearanceResult clearance=noDues.verifyClearance(studentId);
        String noDuesResult=clearance.clear()?"CLEAR":"DUES_PENDING";
        String payload;
        try { payload=objectMapper.writeValueAsString(Map.of("field",field,"newValue",newValue.trim())); }
        catch(Exception ex) { throw new IllegalStateException("The record correction request could not be prepared.",ex); }
        UUID requestId=UUID.randomUUID(),approvalId=UUID.randomUUID();
        Instant now=Instant.now();
        approvalRequests.saveAndFlush(ApprovalRequest.builder().id(new ApprovalRequestId(tenantId,approvalId)).institutionId(institutionId)
                .processCode("CERTIFICATE_REQUEST").subjectType("CERTIFICATE_REQUEST").subjectId(requestId)
                .requestedByUserId(actor.userAccountId()).requesterActiveRole(role).status("PENDING").currentStepNo((short)1)
                .createdAt(now).createdBy(actor.userAccountId()).updatedAt(now).updatedBy(actor.userAccountId()).rowVersion(1).build());
        java.util.List<String> standaloneRoles=ladderStepRoles(tenantId,institutionId,
                        com.edu360.api.approval.StandaloneSchoolApprovalChain.Kind.RECORDS,role);
        if(standaloneRoles!=null) {
            insertLadderSteps(tenantId,approvalId,standaloneRoles,actor.userAccountId(),
                    java.time.OffsetDateTime.ofInstant(now,java.time.ZoneOffset.UTC));
        } else {
        String principalRole=com.edu360.api.approval.ApprovalRouting.principalRole(jdbc.getJdbcTemplate().queryForObject(
                "SELECT institution_type FROM app.institution WHERE tenant_id=? AND institution_id=?",String.class,tenantId,institutionId));
        approvalSteps.save(ApprovalStep.builder().id(new ApprovalStepId(tenantId,UUID.randomUUID()))
                .approvalRequestId(approvalId).stepNo((short)1).approverRoleCode(principalRole).decision("PENDING")
                .createdAt(now).createdBy(actor.userAccountId()).updatedAt(now).updatedBy(actor.userAccountId()).rowVersion(1).build());
        }
        jdbc.getJdbcTemplate().update("""
                INSERT INTO app.certificate_request(tenant_id,certificate_request_id,student_profile_id,institution_id,
                    requested_by_user_id,requester_kind,request_type,details,correction_payload,no_dues_result,
                    approval_request_id,status,created_by,updated_by)
                VALUES(?,?,?,?,?,?,'RECORD_CORRECTION',?,?::jsonb,?,?,'REQUESTED',?,?)
                """,tenantId,requestId,studentId,institutionId,actor.userAccountId(),requesterKind,details.trim(),payload,
                noDuesResult,approvalId,actor.userAccountId(),actor.userAccountId());
        return jdbc.getJdbcTemplate().queryForMap("SELECT certificate_request_id,request_type,status,details,created_at FROM app.certificate_request WHERE tenant_id=? AND certificate_request_id=?",tenantId,requestId);
    }

    @Transactional(readOnly = true)
    public List<Map<String,Object>> approvedRecordCorrections(UUID tenantId,TenantPrincipal actor,UUID institutionId) {
        authorize(tenantId,actor,"RECORD_CORRECTION_APPLY",institutionId);
        return jdbc.getJdbcTemplate().queryForList("""
                SELECT cr.certificate_request_id,cr.details,cr.correction_payload,cr.created_at,
                       p.full_name,p.admission_id,p.student_code
                  FROM app.certificate_request cr JOIN app.student_profile p
                    ON p.tenant_id=cr.tenant_id AND p.student_profile_id=cr.student_profile_id
                 WHERE cr.tenant_id=? AND cr.institution_id=? AND cr.request_type='RECORD_CORRECTION'
                   AND cr.status='APPROVED'
                 ORDER BY cr.created_at
                """,tenantId,institutionId);
    }

    @Transactional
    public Map<String,Object> applyRecordCorrection(UUID tenantId,TenantPrincipal actor,UUID requestId) {
        Map<String,Object> request;
        try { request=jdbc.getJdbcTemplate().queryForMap("SELECT student_profile_id,institution_id,request_type,status,correction_payload,no_dues_result,no_dues_override_by FROM app.certificate_request WHERE tenant_id=? AND certificate_request_id=?",tenantId,requestId); }
        catch(org.springframework.dao.EmptyResultDataAccessException ex){throw new BusinessRuleViolationException("RECORD_CORRECTION_NOT_FOUND","The approved record correction request was not found.");}
        UUID institutionId=(UUID)request.get("institution_id");
        authorize(tenantId,actor,"RECORD_CORRECTION_APPLY",institutionId);
        if(!"RECORD_CORRECTION".equals(request.get("request_type"))||!"APPROVED".equals(request.get("status")))
            throw new BusinessRuleViolationException("RECORD_CORRECTION_NOT_APPROVED","Only an approved record correction can be applied. Check the Principal's approval decision.");
        if(!"CLEAR".equals(request.get("no_dues_result"))&&request.get("no_dues_override_by")==null)
            throw new BusinessRuleViolationException("NO_DUES_PENDING","The record correction cannot be applied until outstanding dues are cleared or the Principal records the no-dues override.");
        try {
            com.fasterxml.jackson.databind.JsonNode payload=objectMapper.readTree(String.valueOf(request.get("correction_payload")));
            String field=payload.path("field").asText();
            String value=payload.path("newValue").asText();
            String column=switch(field) {
                case "full_name","admission_id","date_of_birth","admission_date","gender","preferred_name","email","mobile",
                     "address_line1","address_line2","city","state_region","postal_code","country_code" -> field;
                default -> throw new BusinessRuleViolationException("RECORD_CORRECTION_FIELD_INVALID","The requested field is not in the approved correction allow-list.");
            };
            if(value==null||value.isBlank()) throw new BusinessRuleViolationException("RECORD_CORRECTION_VALUE_REQUIRED","The approved correction has no new value.");
            Object typed=("date_of_birth".equals(column)||"admission_date".equals(column))?LocalDate.parse(value):value;
            int updated=jdbc.getJdbcTemplate().update("UPDATE app.student_profile SET "+column+"=?,updated_by=? WHERE tenant_id=? AND student_profile_id=?",
                    typed,actor.userAccountId(),tenantId,request.get("student_profile_id"));
            if(updated!=1) throw new BusinessRuleViolationException("RECORD_CORRECTION_STALE","The student record could not be updated. Refresh the request and contact the records office.");
        } catch(java.time.format.DateTimeParseException ex) {
            throw new BusinessRuleViolationException("RECORD_CORRECTION_DATE_INVALID","Enter the approved date in YYYY-MM-DD format.");
        } catch(com.fasterxml.jackson.core.JsonProcessingException ex) {
            throw new BusinessRuleViolationException("RECORD_CORRECTION_PAYLOAD_INVALID","The approved correction details could not be read. Contact the student records office.");
        }
        int applied=jdbc.getJdbcTemplate().update("UPDATE app.certificate_request SET status='APPLIED',applied_by_user_id=?,applied_at=now(),updated_by=? WHERE tenant_id=? AND certificate_request_id=? AND status='APPROVED'",
                actor.userAccountId(),actor.userAccountId(),tenantId,requestId);
        if(applied!=1) throw new BusinessRuleViolationException("RECORD_CORRECTION_STALE","This record correction was already applied or its approval status changed. Refresh the queue.");
        return jdbc.getJdbcTemplate().queryForMap("SELECT certificate_request_id,status,applied_at FROM app.certificate_request WHERE tenant_id=? AND certificate_request_id=?",tenantId,requestId);
    }

    // Not readOnly: viewing sensitive notes writes a required SENSITIVE_VIEW audit row.
    @Transactional
    public List<Map<String,Object>> notes(UUID tenantId,TenantPrincipal actor,UUID studentId) {
        Map<String,Object> student;
        try { student=jdbc.getJdbcTemplate().queryForMap("SELECT institution_id FROM app.student_profile WHERE tenant_id=? AND student_profile_id=?",tenantId,studentId); }
        catch(org.springframework.dao.EmptyResultDataAccessException ex) { throw new ResourceNotFoundException("Student record not found."); }
        RbacScope scope = scope((UUID) student.get("institution_id"));
        RbacPrincipal principal=new RbacPrincipal(tenantId,actor.userAccountId());
        if (teacherLimited()) teacherAccess.requireStudent(tenantId, actor.userAccountId(), studentId);
        boolean discipline = permissions.can(principal,"NOTE_VIEW_DISCIPLINE",scope,RbacTarget.NONE).allowed();
        boolean health = permissions.can(principal,"NOTE_VIEW_HEALTH",scope,RbacTarget.NONE).allowed();
        boolean correction = permissions.can(principal,"NOTE_CORRECT",scope,RbacTarget.NONE).allowed();
        if (!discipline && !health && !correction) throw new com.edu360.api.exception.UnauthorizedException("Student note view permission required.");
        List<Map<String,Object>> all = jdbc.queryForList("SELECT * FROM app.student_note WHERE tenant_id=:tenantId AND student_profile_id=:studentId ORDER BY created_at DESC, student_note_id DESC",
          Map.of("tenantId",tenantId,"studentId",studentId));
        List<Map<String,Object>> visible = all.stream().filter(n -> {
          String t=String.valueOf(n.get("note_type"));
          boolean sensitive=List.of("HEALTH","MEDICAL","COUNSELING").contains(t);
          boolean ownCorrection=correction && actor.userAccountId().equals(n.get("added_by_user_id"));
          return sensitive ? health || ownCorrection : discipline || ownCorrection;
        }).toList();
        String viewAction = discipline ? "NOTE_VIEW_DISCIPLINE" : health ? "NOTE_VIEW_HEALTH" : "NOTE_CORRECT";
        audit.record(new AuditEntry(AuditEventType.SENSITIVE_VIEW, viewAction,
                "STUDENT_NOTE", studentId, (UUID) student.get("institution_id"), null,
                Map.of("recordCount", visible.size()), visible.size(), "H", "SUCCESS"));
        return visible;
    }

    // Not readOnly: viewing legal holds writes a required SENSITIVE_VIEW audit row.
    @Transactional
    public List<Map<String,Object>> legalHolds(UUID tenantId,TenantPrincipal actor,UUID studentId) {
        Map<String,Object> student=get(tenantId,actor,studentId);
        List<Map<String,Object>> holds = jdbc.queryForList("""
          SELECT legal_hold_id AS "legalHoldId",reason,placed_at AS "placedAt",released_at AS "releasedAt",
                 (released_at IS NULL) AS active FROM app.legal_hold
           WHERE tenant_id=:tenantId AND subject_kind='STUDENT' AND subject_id=:studentId
           ORDER BY placed_at DESC
          """,Map.of("tenantId",tenantId,"studentId",studentId));
        // STUDENT_SEARCH is the action that allowed this view; entity type says it was the legal holds.
        audit.record(new AuditEntry(AuditEventType.SENSITIVE_VIEW, "STUDENT_SEARCH",
                "STUDENT_LEGAL_HOLD", studentId, (UUID) student.get("institution_id"), null,
                Map.of("recordCount", holds.size()), holds.size(), "H", "SUCCESS"));
        return holds;
    }

    private void authorize(UUID tenantId,TenantPrincipal actor,String action,UUID institutionId) {
        permissions.authorize(new RbacPrincipal(tenantId,actor.userAccountId()),action,scope(institutionId),RbacTarget.NONE);
    }
    private static RbacScope scope(UUID institutionId) {
        return institutionId == null ? RbacScope.tenant() : RbacScope.institution(institutionId);
    }
    private String activeRole(UUID tenantId, UUID userId) {
        List<Map<String, Object>> assignments = jdbc.queryForList("""
            SELECT ura.user_role_assignment_id AS assignment_id, rd.role_code
              FROM app.user_role_assignment ura
              JOIN app.role_definition rd
                ON rd.tenant_id=ura.tenant_id AND rd.role_definition_id=ura.role_definition_id
             WHERE ura.tenant_id=:tenantId AND ura.user_account_id=:userId
               AND ura.status='ACTIVE' AND ura.effective_from<=now()
               AND (ura.effective_to IS NULL OR ura.effective_to>now()) AND rd.status='ACTIVE'
             ORDER BY ura.user_role_assignment_id
            """, Map.of("tenantId", tenantId, "userId", userId));
        if (assignments.isEmpty()) {
            throw new BusinessRuleViolationException("ACTIVE_ROLE_REQUIRED", "An active role is required before adding a student note.");
        }
        UUID selected = jdbc.query("""
            SELECT user_role_assignment_id FROM app.user_active_role
             WHERE tenant_id=:tenantId AND user_account_id=:userId
            """, Map.of("tenantId", tenantId, "userId", userId), rs -> rs.next() ? rs.getObject(1, UUID.class) : null);
        if (selected != null) {
            return assignments.stream()
                .filter(a -> selected.equals(a.get("assignment_id")))
                .map(a -> String.valueOf(a.get("role_code")))
                .findFirst()
                .orElseThrow(() -> new BusinessRuleViolationException("ACTIVE_ROLE_REQUIRED", "The selected active role is no longer valid."));
        }
        if (assignments.size() == 1) return String.valueOf(assignments.get(0).get("role_code"));
        throw new BusinessRuleViolationException("ACTIVE_ROLE_REQUIRED", "Select one active role before adding a student note.");
    }
    private static void add(StringBuilder s,MapSqlParameterSource p,String column,String name,UUID value){if(value!=null){s.append(" AND ").append(column).append("=:").append(name);p.addValue(name,value);}}
    private static LocalDate date(String v){return v==null||v.isBlank()?null:LocalDate.parse(v);}
    private static UUID uuid(String v){return v==null||v.isBlank()?null:UUID.fromString(v);}
    private static String encode(String code,UUID id){return Base64.getUrlEncoder().withoutPadding().encodeToString((code+"|"+id).getBytes(StandardCharsets.UTF_8));}
    private static Cursor decode(String token){if(token==null||token.isBlank())return null;try{String[] p=new String(Base64.getUrlDecoder().decode(token),StandardCharsets.UTF_8).split("\\|",2);return new Cursor(p[0],UUID.fromString(p[1]));}catch(Exception e){throw new BusinessRuleViolationException("INVALID_CURSOR","The directory cursor is invalid.");}}
    private record Cursor(String code,UUID id){}
}