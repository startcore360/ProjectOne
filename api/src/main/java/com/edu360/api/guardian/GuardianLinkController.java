package com.edu360.api.guardian;

import java.util.List;
import java.util.UUID;
import java.util.Map;
import com.edu360.api.identity.StudentProfile;
import com.edu360.api.identity.StudentProfileRepository;
import com.edu360.api.identity.UserType;
import com.edu360.api.rbac.PermissionEvaluatorService;
import com.edu360.api.rbac.RbacPrincipal;
import com.edu360.api.rbac.RbacScope;
import com.edu360.api.rbac.RbacTarget;
import org.springframework.jdbc.core.JdbcTemplate;


import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.exception.UnauthorizedException;
import com.edu360.api.guardian.dto.GuardianChangeDecisionRequest;
import com.edu360.api.guardian.dto.GuardianChangeRequestDto;
import com.edu360.api.guardian.dto.GuardianLinkResponse;
import com.edu360.api.guardian.dto.GuardianChildResponse;
import com.edu360.api.guardian.dto.LinkGuardianRequest;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Autowired;

@RestController
@Tag(name = "Guardian Links", description = "Endpoints for student guardian linkages and change approval [GUARDIAN_LINK, GUARDIAN_CHANGE_REQUEST, GUARDIAN_CHANGE_APPROVE]")
public class GuardianLinkController {

    private final GuardianLinkService guardianLinkService;
    private final JdbcTemplate jdbc;
    private final PermissionEvaluatorService permissions;
    private final StudentProfileRepository students;

    @Autowired
    public GuardianLinkController(GuardianLinkService guardianLinkService, JdbcTemplate jdbc,
            PermissionEvaluatorService permissions, StudentProfileRepository students) {
        this.guardianLinkService = guardianLinkService;
        this.jdbc = jdbc;
        this.permissions = permissions;
        this.students = students;
    }

    /** Compatibility constructor for guardian-link unit tests. */
    public GuardianLinkController(GuardianLinkService guardianLinkService) {
        this(guardianLinkService, null, null, null);
    }

    @GetMapping({
            "/v1/tenants/{tenantId}/guardian/children",
            "/api/tenants/{tenantId}/guardian/children"
    })
    @Operation(summary = "List this guardian account's ACTIVE linked children")
    public ResponseEntity<List<GuardianChildResponse>> listActiveChildren(
            @PathVariable UUID tenantId, Authentication authentication) {
        TenantPrincipal principal = extractPrincipal(authentication, tenantId);
        return ResponseEntity.ok(guardianLinkService.listActiveChildren(tenantId, principal));
    }

    @GetMapping({
            "/v1/tenants/{tenantId}/students/{studentId}/guardian-links",
            "/api/tenants/{tenantId}/students/{studentId}/guardian-links"
    })
    @Operation(summary = "List guardian links for a student")
    public ResponseEntity<List<GuardianLinkResponse>> listGuardianLinks(
            @PathVariable UUID tenantId,
            @PathVariable UUID studentId,
            Authentication authentication
    ) {
        TenantPrincipal principal = extractPrincipal(authentication, tenantId);
        List<GuardianLinkResponse> responses = guardianLinkService.listGuardianLinks(tenantId, studentId, principal);
        return ResponseEntity.ok(responses);
    }

    @PostMapping({
            "/v1/tenants/{tenantId}/students/{studentId}/guardian-links",
            "/api/tenants/{tenantId}/students/{studentId}/guardian-links"
    })
    @Operation(summary = "Link a guardian to a student [GUARDIAN_LINK / Action #10]")
    public ResponseEntity<GuardianLinkResponse> linkGuardian(
            @PathVariable UUID tenantId,
            @PathVariable UUID studentId,
            @Valid @RequestBody LinkGuardianRequest request,
            Authentication authentication
    ) {
        TenantPrincipal principal = extractPrincipal(authentication, tenantId);
        GuardianLinkResponse response = guardianLinkService.linkGuardian(
                tenantId, studentId, principal, request);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @PostMapping({
            "/v1/tenants/{tenantId}/guardian-links/{id}/change-requests",
            "/api/tenants/{tenantId}/guardian-links/{id}/change-requests"
    })
    @Operation(summary = "Request guardian change or block [GUARDIAN_CHANGE_REQUEST / Action #11]")
    public ResponseEntity<GuardianLinkResponse> requestChange(
            @PathVariable UUID tenantId,
            @PathVariable UUID id,
            @Valid @RequestBody GuardianChangeRequestDto request,
            Authentication authentication
    ) {
        TenantPrincipal principal = extractPrincipal(authentication, tenantId);
        GuardianLinkResponse response = guardianLinkService.requestChange(
                tenantId, id, principal, request);
        return ResponseEntity.ok(response);
    }

    @PostMapping({
            "/v1/tenants/{tenantId}/guardian-links/{id}/change-approvals",
            "/api/tenants/{tenantId}/guardian-links/{id}/change-approvals"
    })
    @Operation(summary = "Approve or reject guardian change [GUARDIAN_CHANGE_APPROVE / Action #12]")
    public ResponseEntity<GuardianLinkResponse> decideChange(
            @PathVariable UUID tenantId,
            @PathVariable UUID id,
            @Valid @RequestBody GuardianChangeDecisionRequest request,
            Authentication authentication
    ) {
        TenantPrincipal principal = extractPrincipal(authentication, tenantId);
        GuardianLinkResponse response = guardianLinkService.decideChange(
                tenantId, id, principal, request);
        return ResponseEntity.ok(response);
    }


    // C17 student-owned reads. Identity and enrollment are always resolved from TenantPrincipal.
    @GetMapping("/api/tenants/{tenantId}/portal/student/{feed}")
    public ResponseEntity<List<Map<String,Object>>> studentFeed(@PathVariable UUID tenantId,
            @PathVariable String feed, Authentication authentication) {
        TenantPrincipal actor = extractPrincipal(authentication, tenantId);
        if (actor.userType() != UserType.STUDENT) throw new UnauthorizedException("A student account is required.");
        StudentProfile student = students.findByTenantIdAndUserAccountId(tenantId, actor.userAccountId())
                .filter(p -> "ACTIVE".equals(p.getStatus()))
                .orElseThrow(() -> new com.edu360.api.exception.ResourceNotFoundException("Your active student profile was not found."));
        Map<String,Object> enrollment;
        try {
            enrollment = jdbc.queryForMap("""
                SELECT e.enrollment_id,e.section_id,e.institution_id,sec.class_id,ins.institution_type,
                       sc.student_login_enabled
                  FROM app.student_enrollment e
                  JOIN app.section sec ON sec.tenant_id=e.tenant_id AND sec.section_id=e.section_id
                  JOIN app.institution ins ON ins.tenant_id=e.tenant_id AND ins.institution_id=e.institution_id
                  LEFT JOIN app.school_class sc ON sc.tenant_id=sec.tenant_id AND sc.class_id=sec.class_id
                 WHERE e.tenant_id=? AND e.student_profile_id=? AND e.outcome='IN_PROGRESS'
                   AND e.ended_on IS NULL AND sec.status='ACTIVE'
                 ORDER BY e.started_on DESC LIMIT 1
                """, tenantId, student.getStudentProfileId());
        } catch (org.springframework.dao.EmptyResultDataAccessException ex) {
            throw new com.edu360.api.exception.ResourceNotFoundException("Your current active enrollment was not found.");
        }
        if ("SCHOOL".equals(enrollment.get("institution_type")) && !Boolean.TRUE.equals(enrollment.get("student_login_enabled"))) {
            throw new UnauthorizedException("Student portal access is turned off for this Class. Contact your School Admin.");
        }
        UUID institutionId=(UUID)enrollment.get("institution_id"), sectionId=(UUID)enrollment.get("section_id");
        UUID enrollmentId=(UUID)enrollment.get("enrollment_id");
        String action=switch(feed) {
            case "timetable" -> "TIMETABLE_VIEW";
            case "homework" -> "ASSIGNMENT_VIEW_OWN";
            case "attendance" -> "ATTENDANCE_VIEW_OWN";
            case "results" -> "RESULT_VIEW_OWN";
            case "fees" -> "FEE_VIEW_OWN";
            default -> throw new com.edu360.api.exception.ResourceNotFoundException("Student portal feed not found.");
        };
        if ("fees".equals(feed) && !"COLLEGE".equals(enrollment.get("institution_type"))) {
            throw new UnauthorizedException("Student fee access is not available for school students.");
        }
        authorizePortal(tenantId, actor, action, institutionId);
        return ResponseEntity.ok(switch(feed) {
            case "timetable" -> jdbc.queryForList("""
                SELECT ts.timetable_slot_id AS slot_key,ts.period_no,ts.start_time,ts.end_time,
                       su.subject_name,sec.section_name,ts.room_label
                  FROM app.timetable_slot ts
                  JOIN app.subject_allocation sa ON sa.tenant_id=ts.tenant_id AND sa.subject_allocation_id=ts.subject_allocation_id
                  JOIN app.course_offering co ON co.tenant_id=sa.tenant_id AND co.course_offering_id=sa.course_offering_id
                  JOIN app.subject su ON su.tenant_id=co.tenant_id AND su.subject_id=co.subject_id
                  JOIN app.section sec ON sec.tenant_id=ts.tenant_id AND sec.section_id=?
                 WHERE ts.tenant_id=? AND ts.institution_id=? AND ts.status='PUBLISHED'
                   AND ts.valid_from<=current_date AND (ts.valid_to IS NULL OR ts.valid_to>=current_date)
                   AND ts.day_of_week=extract(isodow from current_date)
                   AND (ts.section_id=? OR (ts.subject_group_id IS NOT NULL AND EXISTS (
                     SELECT 1 FROM app.subject_group_member m WHERE m.tenant_id=ts.tenant_id
                       AND m.subject_group_id=ts.subject_group_id AND m.enrollment_id=?)))
                 ORDER BY ts.period_no
                """,sectionId,tenantId,institutionId,sectionId,enrollmentId);
            case "homework" -> jdbc.queryForList("""
                SELECT a.assignment_id AS item_key,a.title,a.assignment_kind,a.due_at,su.subject_name
                  FROM app.assignment a
                  JOIN app.course_offering co ON co.tenant_id=a.tenant_id AND co.course_offering_id=a.course_offering_id
                  JOIN app.subject su ON su.tenant_id=co.tenant_id AND su.subject_id=co.subject_id
                 WHERE a.tenant_id=? AND a.institution_id=? AND a.status='PUBLISHED' AND a.assignment_kind='HOMEWORK' AND a.due_at::date=current_date
                   AND (a.section_id=? OR (a.subject_group_id IS NOT NULL AND EXISTS (
                     SELECT 1 FROM app.subject_group_member m WHERE m.tenant_id=a.tenant_id
                       AND m.subject_group_id=a.subject_group_id AND m.enrollment_id=?)))
                   AND NOT EXISTS (SELECT 1 FROM app.assignment_submission x WHERE x.tenant_id=a.tenant_id
                     AND x.assignment_id=a.assignment_id AND x.enrollment_id=?)
                 ORDER BY a.due_at
                """,tenantId,institutionId,sectionId,enrollmentId,enrollmentId);
            case "attendance" -> jdbc.queryForList("""
                SELECT 'Attendance summary' AS title,
                       count(*) FILTER(WHERE status IN ('PRESENT','ABSENT','ON_APPROVED_LEAVE')) AS held_sessions,
                       count(*) FILTER(WHERE status='PRESENT') AS present_sessions,
                       count(*) FILTER(WHERE status='ABSENT') AS absent_sessions,
                       (SELECT rf.attendance_percent FROM app.risk_flag rf
                         WHERE rf.tenant_id=? AND rf.institution_id=? AND rf.enrollment_id=?
                         ORDER BY rf.computed_at DESC LIMIT 1) AS attendance_percentage
                  FROM app.attendance_entry WHERE tenant_id=? AND institution_id=? AND enrollment_id=?
                    AND status<>'NOT_HELD'
                HAVING count(*) FILTER(WHERE status IN ('PRESENT','ABSENT','ON_APPROVED_LEAVE'))>0
                """,tenantId,institutionId,enrollmentId,tenantId,institutionId,enrollmentId);
            case "results" -> jdbc.queryForList("""
                SELECT ex.exam_name,r.total_marks,r.max_total_marks,r.percentage,r.overall_outcome,
                       r.semester_gpa,r.cgpa,rp.published_at
                  FROM app.result r
                  JOIN app.exam ex ON ex.tenant_id=r.tenant_id AND ex.exam_id=r.exam_id
                  JOIN app.result_publication rp ON rp.tenant_id=r.tenant_id AND rp.exam_id=r.exam_id
                   AND rp.institution_id=r.institution_id
                  JOIN app.student_enrollment e ON e.tenant_id=r.tenant_id AND e.enrollment_id=r.enrollment_id
                 WHERE r.tenant_id=? AND r.institution_id=? AND e.student_profile_id=?
                   AND (rp.section_id IS NULL OR rp.section_id=e.section_id)
                   AND r.status='PUBLISHED' AND rp.status='PUBLISHED'
                 ORDER BY rp.published_at DESC
                """,tenantId,institutionId,student.getStudentProfileId());
            case "fees" -> jdbc.queryForList("""
                SELECT i.student_installment_id AS item_key,i.installment_no,i.due_date,i.billed_amount,i.status,v.net_due
                  FROM app.student_fee_account fa
                  JOIN app.fee_assignment f ON f.tenant_id=fa.tenant_id AND f.student_fee_account_id=fa.student_fee_account_id
                  JOIN app.student_installment i ON i.tenant_id=f.tenant_id AND i.fee_assignment_id=f.fee_assignment_id
                  LEFT JOIN app.v_installment_net_due v ON v.tenant_id=i.tenant_id AND v.student_installment_id=i.student_installment_id
                 WHERE fa.tenant_id=? AND fa.student_profile_id=? AND fa.status='ACTIVE'
                   AND i.institution_id=? AND i.status='UNPAID' AND i.due_date<=current_date ORDER BY i.due_date
                """,tenantId,student.getStudentProfileId(),institutionId);
            default -> List.of();
        });
    }

    // C17 guardian reads always re-check the current ACTIVE link before authorization or SQL.
    @GetMapping("/api/tenants/{tenantId}/portal/guardian/children/{studentId}/{feed}")
    public ResponseEntity<List<Map<String,Object>>> guardianFeed(@PathVariable UUID tenantId,
            @PathVariable UUID studentId, @PathVariable String feed, Authentication authentication) {
        TenantPrincipal actor=extractPrincipal(authentication,tenantId);
        StudentProfile child=guardianLinkService.requireActiveGuardianChild(tenantId,actor,studentId);
        String action=switch(feed) {
            case "attendance" -> "ATTENDANCE_VIEW_OWN";
            case "results" -> "RESULT_VIEW_OWN";
            case "fees","receipts" -> "FEE_VIEW_OWN";
            default -> throw new com.edu360.api.exception.ResourceNotFoundException("Guardian portal feed not found.");
        };
        if ("fees".equals(feed) || "receipts".equals(feed)) {
            Boolean primary=jdbc.queryForObject("""
                SELECT EXISTS(SELECT 1 FROM app.student_guardian_link l
                  JOIN app.guardian_profile g ON g.tenant_id=l.tenant_id AND g.guardian_profile_id=l.guardian_profile_id
                 WHERE l.tenant_id=? AND l.student_profile_id=? AND l.status='ACTIVE'
                   AND l.is_primary=true AND g.user_account_id=?)
                """,Boolean.class,tenantId,studentId,actor.userAccountId());
            if (!Boolean.TRUE.equals(primary)) throw new UnauthorizedException("Only the primary linked guardian may view this child's fee details.");
        }
        authorizePortal(tenantId,actor,action,child.getInstitutionId());
        if ("attendance".equals(feed) || "results".equals(feed)) {
            // Resolve the child's own current enrollment; never accept an enrollment ID from the browser.
            Map<String,Object> e=jdbc.queryForMap("""
                SELECT enrollment_id,section_id FROM app.student_enrollment
                 WHERE tenant_id=? AND student_profile_id=? AND institution_id=?
                   AND outcome='IN_PROGRESS' AND ended_on IS NULL ORDER BY started_on DESC LIMIT 1
                """,tenantId,studentId,child.getInstitutionId());
            if ("attendance".equals(feed)) return ResponseEntity.ok(jdbc.queryForList("""
                SELECT 'Attendance summary' AS title,
                       count(*) FILTER(WHERE status IN ('PRESENT','ABSENT','ON_APPROVED_LEAVE')) AS held_sessions,
                       count(*) FILTER(WHERE status='PRESENT') AS present_sessions,
                       count(*) FILTER(WHERE status='ABSENT') AS absent_sessions,
                       (SELECT rf.attendance_percent FROM app.risk_flag rf
                         WHERE rf.tenant_id=? AND rf.institution_id=? AND rf.enrollment_id=?
                         ORDER BY rf.computed_at DESC LIMIT 1) AS attendance_percentage
                  FROM app.attendance_entry WHERE tenant_id=? AND institution_id=? AND enrollment_id=?
                HAVING count(*) FILTER(WHERE status IN ('PRESENT','ABSENT','ON_APPROVED_LEAVE'))>0
                """,tenantId,child.getInstitutionId(),e.get("enrollment_id"),tenantId,child.getInstitutionId(),e.get("enrollment_id")));
            return ResponseEntity.ok(jdbc.queryForList("""
                SELECT ex.exam_name,r.total_marks,r.max_total_marks,r.percentage,r.overall_outcome,
                       r.semester_gpa,r.cgpa,rp.published_at
                  FROM app.result r JOIN app.exam ex ON ex.tenant_id=r.tenant_id AND ex.exam_id=r.exam_id
                  JOIN app.result_publication rp ON rp.tenant_id=r.tenant_id AND rp.exam_id=r.exam_id
                   AND rp.institution_id=r.institution_id
                  JOIN app.student_enrollment e ON e.tenant_id=r.tenant_id AND e.enrollment_id=r.enrollment_id
                 WHERE r.tenant_id=? AND r.institution_id=? AND e.student_profile_id=?
                   AND (rp.section_id IS NULL OR rp.section_id=e.section_id)
                   AND r.status='PUBLISHED' AND rp.status='PUBLISHED' ORDER BY rp.published_at DESC
                """,tenantId,child.getInstitutionId(),studentId));
        }
        if ("fees".equals(feed)) return ResponseEntity.ok(jdbc.queryForList("""
            SELECT i.student_installment_id AS item_key,i.installment_no,i.due_date,i.billed_amount,i.status,v.net_due
              FROM app.student_fee_account fa JOIN app.fee_assignment f ON f.tenant_id=fa.tenant_id
               AND f.student_fee_account_id=fa.student_fee_account_id
              JOIN app.student_installment i ON i.tenant_id=f.tenant_id AND i.fee_assignment_id=f.fee_assignment_id
              LEFT JOIN app.v_installment_net_due v ON v.tenant_id=i.tenant_id AND v.student_installment_id=i.student_installment_id
             WHERE fa.tenant_id=? AND fa.student_profile_id=? AND fa.status='ACTIVE'
               AND i.institution_id=? AND i.status='UNPAID' ORDER BY i.due_date
            """,tenantId,studentId,child.getInstitutionId()));
        return ResponseEntity.ok(jdbc.queryForList("""
            SELECT r.receipt_id AS item_key,r.receipt_label,r.amount,r.status,p.payment_id AS payment_key,r.issued_at
              FROM app.student_fee_account fa JOIN app.payment p ON p.tenant_id=fa.tenant_id
               AND p.student_fee_account_id=fa.student_fee_account_id
              JOIN app.receipt r ON r.tenant_id=p.tenant_id AND r.payment_id=p.payment_id
             WHERE fa.tenant_id=? AND fa.student_profile_id=? AND fa.status='ACTIVE'
               AND p.institution_id=? AND p.status='PAID' AND r.status='ISSUED' ORDER BY r.issued_at DESC
            """,tenantId,studentId,child.getInstitutionId()));
    }

    private void authorizePortal(UUID tenantId,TenantPrincipal actor,String action,UUID institutionId) {
        RbacPrincipal rbac = new RbacPrincipal(tenantId,actor.userAccountId());
        if (PermissionEvaluatorService.PERSONAL_ACTIONS.contains(action)) {
            RbacScope ownScope = permissions.ownScope(rbac);
            if (ownScope.institutionId() != null && !ownScope.institutionId().equals(institutionId)) {
                throw new UnauthorizedException("This personal record belongs to another institution. Switch to the linked institution role or contact your institution Admin.");
            }
            permissions.authorize(rbac,action,ownScope,RbacTarget.NONE);
            return;
        }
        permissions.authorize(rbac,action,RbacScope.institution(institutionId),RbacTarget.NONE);
    }


    // Teacher identity is resolved from staff_profile.user_account_id; no teacherId query parameter exists.
    @GetMapping("/api/tenants/{tenantId}/portal/teacher/{feed}")
    public ResponseEntity<List<Map<String,Object>>> teacherFeed(@PathVariable UUID tenantId,
            @PathVariable String feed, Authentication authentication) {
        TenantPrincipal actor=extractPrincipal(authentication,tenantId);
        if (actor.userType()!=UserType.STAFF) throw new UnauthorizedException("A staff account is required.");
        List<UUID> institutions=jdbc.queryForList("""
            SELECT DISTINCT sa.institution_id FROM app.staff_profile sp
              JOIN app.staff_assignment sa ON sa.tenant_id=sp.tenant_id AND sa.staff_profile_id=sp.staff_profile_id
             WHERE sp.tenant_id=? AND sp.user_account_id=? AND sp.employment_status='ACTIVE'
               AND sa.status='ACTIVE' AND sa.institution_id IS NOT NULL
               AND sa.effective_from<=current_date AND (sa.effective_to IS NULL OR sa.effective_to>=current_date)
            """,UUID.class,tenantId,actor.userAccountId());
        if(institutions.isEmpty()) throw new com.edu360.api.exception.ResourceNotFoundException("No active teaching institution was found for your staff account.");
        String action=switch(feed) {
            case "timetable" -> "TIMETABLE_VIEW";
            case "attendance-to-mark" -> "ATTENDANCE_MARK";
            case "homework-to-check" -> "ASSIGNMENT_EVALUATE";
            case "marks-due" -> "MARKS_ENTER";
            default -> throw new com.edu360.api.exception.ResourceNotFoundException("Teacher portal feed not found.");
        };
        for(UUID institution:institutions) authorizePortal(tenantId,actor,action,institution);
        UUID[] scope=institutions.toArray(UUID[]::new);
        if ("timetable".equals(feed)) return ResponseEntity.ok(jdbc.queryForList("""
            SELECT ts.timetable_slot_id AS slot_key,ts.period_no,ts.start_time,ts.end_time,
                   coalesce(sec.section_name,sg.group_name) AS section_name,coalesce(sc.class_name,pr.program_name) AS class_or_program,
                   su.subject_name,CASE WHEN suba.substitute_assignment_id IS NULL THEN false ELSE true END AS substituted_today
              FROM app.timetable_slot ts
              JOIN app.subject_allocation sa ON sa.tenant_id=ts.tenant_id AND sa.subject_allocation_id=ts.subject_allocation_id AND sa.status='ACTIVE'
              JOIN app.staff_assignment orig ON orig.tenant_id=sa.tenant_id AND orig.staff_assignment_id=sa.staff_assignment_id
               AND orig.status='ACTIVE' AND orig.effective_from<=current_date AND (orig.effective_to IS NULL OR orig.effective_to>=current_date)
              JOIN app.staff_profile osp ON osp.tenant_id=orig.tenant_id AND osp.staff_profile_id=orig.staff_profile_id
              LEFT JOIN app.substitute_assignment suba ON suba.tenant_id=sa.tenant_id
                AND suba.subject_allocation_id=sa.subject_allocation_id AND current_date BETWEEN suba.start_date AND suba.end_date
              LEFT JOIN app.staff_assignment subas ON subas.tenant_id=suba.tenant_id AND subas.staff_assignment_id=suba.substitute_staff_assignment_id AND subas.status='ACTIVE'
               AND subas.effective_from<=current_date AND (subas.effective_to IS NULL OR subas.effective_to>=current_date)
              LEFT JOIN app.staff_profile ssp ON ssp.tenant_id=subas.tenant_id AND ssp.staff_profile_id=subas.staff_profile_id
              LEFT JOIN app.section sec ON sec.tenant_id=ts.tenant_id AND sec.section_id=ts.section_id
              LEFT JOIN app.subject_group sg ON sg.tenant_id=ts.tenant_id AND sg.subject_group_id=ts.subject_group_id
              LEFT JOIN app.school_class sc ON sc.tenant_id=sec.tenant_id AND sc.class_id=sec.class_id
              LEFT JOIN app.semester sem ON sem.tenant_id=sec.tenant_id AND sem.semester_id=sec.semester_id
              LEFT JOIN app.program_year py ON py.tenant_id=sem.tenant_id AND py.program_year_id=sem.program_year_id
              LEFT JOIN app.program pr ON pr.tenant_id=py.tenant_id AND pr.program_id=py.program_id
              JOIN app.course_offering co ON co.tenant_id=sa.tenant_id AND co.course_offering_id=sa.course_offering_id
              JOIN app.subject su ON su.tenant_id=co.tenant_id AND su.subject_id=co.subject_id
             WHERE ts.tenant_id=? AND ts.institution_id=ANY(?) AND ts.status='PUBLISHED'
               AND ts.valid_from<=current_date AND (ts.valid_to IS NULL OR ts.valid_to>=current_date)
               AND ts.day_of_week=extract(isodow from current_date)
               AND coalesce(ssp.user_account_id,osp.user_account_id)=?
             ORDER BY ts.period_no
            """,tenantId,scope,actor.userAccountId()));
        if ("attendance-to-mark".equals(feed)) return ResponseEntity.ok(jdbc.queryForList("""
            SELECT ts.timetable_slot_id AS slot_key,ts.period_no,ts.start_time,ts.end_time,coalesce(sec.section_name,sg.group_name) AS section_name,
                   coalesce(sc.class_name,pr.program_name) AS class_or_program,su.subject_name,
                   CASE WHEN suba.substitute_assignment_id IS NULL THEN false ELSE true END AS substituted_today
              FROM app.timetable_slot ts
              JOIN app.subject_allocation sa ON sa.tenant_id=ts.tenant_id AND sa.subject_allocation_id=ts.subject_allocation_id AND sa.status='ACTIVE'
              JOIN app.staff_assignment orig ON orig.tenant_id=sa.tenant_id AND orig.staff_assignment_id=sa.staff_assignment_id AND orig.status='ACTIVE'
               AND orig.effective_from<=current_date AND (orig.effective_to IS NULL OR orig.effective_to>=current_date)
              JOIN app.staff_profile osp ON osp.tenant_id=orig.tenant_id AND osp.staff_profile_id=orig.staff_profile_id
              LEFT JOIN app.substitute_assignment suba ON suba.tenant_id=sa.tenant_id
                AND suba.subject_allocation_id=sa.subject_allocation_id AND current_date BETWEEN suba.start_date AND suba.end_date
              LEFT JOIN app.staff_assignment subas ON subas.tenant_id=suba.tenant_id AND subas.staff_assignment_id=suba.substitute_staff_assignment_id AND subas.status='ACTIVE'
               AND subas.effective_from<=current_date AND (subas.effective_to IS NULL OR subas.effective_to>=current_date)
              LEFT JOIN app.staff_profile ssp ON ssp.tenant_id=subas.tenant_id AND ssp.staff_profile_id=subas.staff_profile_id
              LEFT JOIN app.section sec ON sec.tenant_id=ts.tenant_id AND sec.section_id=ts.section_id
              LEFT JOIN app.subject_group sg ON sg.tenant_id=ts.tenant_id AND sg.subject_group_id=ts.subject_group_id
              LEFT JOIN app.school_class sc ON sc.tenant_id=sec.tenant_id AND sc.class_id=sec.class_id
              LEFT JOIN app.semester sem ON sem.tenant_id=sec.tenant_id AND sem.semester_id=sec.semester_id
              LEFT JOIN app.program_year py ON py.tenant_id=sem.tenant_id AND py.program_year_id=sem.program_year_id
              LEFT JOIN app.program pr ON pr.tenant_id=py.tenant_id AND pr.program_id=py.program_id
              JOIN app.course_offering co ON co.tenant_id=sa.tenant_id AND co.course_offering_id=sa.course_offering_id
              JOIN app.subject su ON su.tenant_id=co.tenant_id AND su.subject_id=co.subject_id
             WHERE ts.tenant_id=? AND ts.institution_id=ANY(?) AND ts.status='PUBLISHED'
               AND ts.valid_from<=current_date AND (ts.valid_to IS NULL OR ts.valid_to>=current_date)
               AND ts.day_of_week=extract(isodow from current_date)
               AND coalesce(ssp.user_account_id,osp.user_account_id)=?
               AND NOT EXISTS (SELECT 1 FROM app.attendance_session ats WHERE ats.tenant_id=ts.tenant_id
                 AND ats.timetable_slot_id=ts.timetable_slot_id AND ats.attendance_date=current_date)
             UNION ALL
            SELECT NULL::uuid AS slot_key,0 AS period_no,NULL::time AS start_time,NULL::time AS end_time,
                   sec.section_name,sc.class_name AS class_or_program,v.label AS subject_name,false AS substituted_today
              FROM app.class_teacher_assignment cta
              JOIN app.staff_assignment st ON st.tenant_id=cta.tenant_id AND st.staff_assignment_id=cta.staff_assignment_id
               AND st.status='ACTIVE' AND st.effective_from<=current_date AND (st.effective_to IS NULL OR st.effective_to>=current_date)
              JOIN app.staff_profile sp ON sp.tenant_id=st.tenant_id AND sp.staff_profile_id=st.staff_profile_id
              JOIN app.section sec ON sec.tenant_id=cta.tenant_id AND sec.section_id=cta.section_id
              JOIN app.school_class sc ON sc.tenant_id=sec.tenant_id AND sc.class_id=sec.class_id
              CROSS JOIN (VALUES ('SCHOOL_FIRST_HALF','First half'),('SCHOOL_SECOND_HALF','Second half')) v(kind,label)
             WHERE cta.tenant_id=? AND cta.institution_id=ANY(?) AND sp.user_account_id=?
               AND cta.effective_from<=current_date AND (cta.effective_to IS NULL OR cta.effective_to>=current_date)
               AND st.status='ACTIVE' AND st.effective_from<=current_date AND (st.effective_to IS NULL OR st.effective_to>=current_date)
               AND NOT EXISTS (SELECT 1 FROM app.attendance_session x WHERE x.tenant_id=cta.tenant_id
                 AND x.section_id=cta.section_id AND x.attendance_date=current_date AND x.session_kind=v.kind)
             ORDER BY period_no
            """,tenantId,scope,actor.userAccountId(),tenantId,scope,actor.userAccountId()));
        if ("homework-to-check".equals(feed)) return ResponseEntity.ok(jdbc.queryForList("""
            SELECT a.assignment_id AS assignment_key,a.title,a.due_at,sec.section_name,
                   count(aps.submission_id) AS submissions_to_check
              FROM app.assignment a
              JOIN app.subject_allocation sa ON sa.tenant_id=a.tenant_id AND sa.course_offering_id=a.course_offering_id AND sa.status='ACTIVE'
               AND ((a.section_id IS NOT NULL AND sa.section_id=a.section_id)
                 OR (a.subject_group_id IS NOT NULL AND sa.subject_group_id=a.subject_group_id))
              JOIN app.staff_assignment st ON st.tenant_id=sa.tenant_id AND st.staff_assignment_id=sa.staff_assignment_id AND st.status='ACTIVE'
               AND st.effective_from<=current_date AND (st.effective_to IS NULL OR st.effective_to>=current_date)
              JOIN app.staff_profile sp ON sp.tenant_id=st.tenant_id AND sp.staff_profile_id=st.staff_profile_id
              LEFT JOIN app.assignment_submission aps ON aps.tenant_id=a.tenant_id AND aps.assignment_id=a.assignment_id
                AND aps.status='SUBMITTED'
              LEFT JOIN app.section sec ON sec.tenant_id=a.tenant_id AND sec.section_id=a.section_id
             WHERE a.tenant_id=? AND a.institution_id=ANY(?) AND sp.user_account_id=?
               AND a.status='PUBLISHED' AND a.assignment_kind='HOMEWORK'
             GROUP BY a.assignment_id,a.title,a.due_at,sec.section_name
            HAVING count(aps.submission_id)>0 ORDER BY a.due_at
            """,tenantId,scope,actor.userAccountId()));
        return ResponseEntity.ok(jdbc.queryForList("""
            SELECT ms.marks_submission_id AS submission_key,ex.exam_name,sec.section_name,ms.status,ms.created_at
              FROM app.marks_submission ms
              JOIN app.subject_allocation sa ON sa.tenant_id=ms.tenant_id AND sa.course_offering_id=ms.course_offering_id AND sa.status='ACTIVE'
               AND ((ms.section_id IS NOT NULL AND sa.section_id=ms.section_id)
                 OR (ms.subject_group_id IS NOT NULL AND sa.subject_group_id=ms.subject_group_id))
              JOIN app.staff_assignment st ON st.tenant_id=sa.tenant_id AND st.staff_assignment_id=sa.staff_assignment_id
               AND st.status='ACTIVE' AND st.effective_from<=current_date AND (st.effective_to IS NULL OR st.effective_to>=current_date)
              JOIN app.staff_profile sp ON sp.tenant_id=st.tenant_id AND sp.staff_profile_id=st.staff_profile_id
              JOIN app.exam ex ON ex.tenant_id=ms.tenant_id AND ex.exam_id=ms.exam_id
              LEFT JOIN app.section sec ON sec.tenant_id=ms.tenant_id AND sec.section_id=ms.section_id
             WHERE ms.tenant_id=? AND ms.institution_id=ANY(?) AND sp.user_account_id=?
               AND ms.status IN ('DRAFT','REJECTED') ORDER BY ms.created_at
            """,tenantId,scope,actor.userAccountId()));
    }

    private TenantPrincipal extractPrincipal(Authentication authentication, UUID pathTenantId) {
        if (authentication == null || !(authentication.getPrincipal() instanceof TenantPrincipal principal)) {
            throw new UnauthorizedException("Authenticated tenant principal required.");
        }
        if (!principal.tenantId().equals(pathTenantId)) {
            throw new UnauthorizedException("Tenant mismatch between path and authentication.");
        }
        return principal;
    }
}
