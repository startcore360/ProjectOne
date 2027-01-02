package com.edu360.api.selfservice;

import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;

import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.rbac.PermissionEvaluatorService;
import com.edu360.api.rbac.RbacPrincipal;
import com.edu360.api.rbac.RbacScope;
import com.edu360.api.rbac.RbacTarget;
import com.edu360.api.rbac.ScopeType;
import com.edu360.api.rbac.UserRoleAssignment;
import com.edu360.api.selfservice.OwnerSummaryService.MetricResult;
import com.edu360.api.tenant.TenantContext;

/**
 * WHAT: the work figures of each role's dashboard (accounts, HR, library, exams, transport, audit, HOD, ...).
 * {@link OwnerSummaryService} merges them into the dashboard summary and the single-metric endpoint.
 *
 * HOW: every key is one {@link Figure}: who may see it, and the query. The query runs only when the permission check
 * passes, and one failing query turns only its own key(s) into ERROR. The permission check, the institution filter and
 * the error handling are the ones in OwnerSummaryService.
 *
 * WHY some tables carry an extra restriction: staff_document, user_account and accreditation_evidence_map have
 * tenant-only row security, so an institution role is limited here in the SQL. data_request has no institution at
 * all, so only a tenant-wide role gets that figure.
 *
 * WHY a key can be missing: studentsAtRisk and myRoutes are left out while the data behind them does not exist (no
 * risk level computed, no driver account linked to any route), and grievancesOpen while the database hides every case
 * from the caller. "0" would tell the user something nobody has checked.
 * departmentMarksToApprove is not offered: no marks approval step for a HOD is ever created today.
 */
@Service
public class RoleMetricsService {
    private static final Logger log = LoggerFactory.getLogger(RoleMetricsService.class);

    /** Every action checked below; used to read the caller's grants in one query. */
    static final Set<String> ACTIONS = Set.of("LEDGER_VIEW", "PAYROLL_GENERATE", "PAYROLL_VERIFY", "PAYROLL_TOTALS_VIEW",
            "STAFF_LEAVE_VERIFY_HR", "STAFF_DOCUMENT_VERIFY", "BOOK_ISSUE_RETURN", "FINE_COLLECT", "EXAM_VIEW",
            "HALL_TICKET_GENERATE", "ADMISSION_FORM_CREATE", "APPLICATION_VERIFY", "CERTIFICATE_PREPARE", "ID_CARD_ISSUE",
            "TRANSPORT_MANAGE", "DRIVER_ROUTE_VIEW", "USER_VIEW", "AUDIT_FINDING_RECORD", "GOVERNANCE_ITEM_APPROVE",
            "COMPLIANCE_REPORT_MANAGE", "ACCREDITATION_EVIDENCE_MAP", "DATA_REQUEST_HANDLE", "GRIEVANCE_CASE_VIEW",
            "RISK_LIST_VIEW", "SUBJECT_ALLOCATE", "ATTENDANCE_VIEW");

    /** Same roles as student.TeacherSectionAccess: "Own scope (teachers: own classes)". */
    private static final Set<String> TEACHER_ROLES = Set.of(
            "CLASS_TEACHER", "SUBJECT_TEACHER", "PROFESSOR", "ASSOCIATE_PROFESSOR", "ASSISTANT_PROFESSOR");

    private final NamedParameterJdbcTemplate jdbc;
    private final PermissionEvaluatorService permissions;

    public RoleMetricsService(NamedParameterJdbcTemplate jdbc, PermissionEvaluatorService permissions) {
        this.jdbc = jdbc;
        this.permissions = permissions;
    }

    private record Figure(BooleanSupplier permitted, Supplier<Object> query) {}

    /** Returned by a query when there is no honest answer yet; the key is then left out. */
    private static final Object NOT_AVAILABLE = new Object();

    /** All role figures. {@code institutionId} is the single institution of the dashboard, or null. */
    Map<String, MetricResult> compute(UUID tenantId, TenantPrincipal caller, UUID institutionId) {
        Map<String, MetricResult> results = new LinkedHashMap<>();
        new Request(tenantId, caller, institutionId, true).figures().forEach((key, figure) -> {
            MetricResult result = read(key, figure);
            if (result.value() != NOT_AVAILABLE) results.put(key, result);
        });
        return results;
    }

    /** One figure, or null when the key is not a role figure. */
    MetricResult computeMetric(UUID tenantId, TenantPrincipal caller, UUID institutionId, String key) {
        Figure figure = new Request(tenantId, caller, institutionId, false).figures().get(key);
        if (figure == null) return null;
        MetricResult result = read(key, figure);
        return result.value() == NOT_AVAILABLE ? MetricResult.error() : result;
    }

    private static MetricResult read(String key, Figure figure) {
        return figure.permitted().getAsBoolean() ? OwnerSummaryService.metric(key, figure.query()) : MetricResult.denied();
    }

    /** The state of one dashboard request: permission answers and shared rows are read at most once. */
    private final class Request {
        private final TenantPrincipal caller;
        private final RbacPrincipal actor;
        private final UUID institutionId;
        private final MapSqlParameterSource p;
        private final Map<String, Boolean> allowed = new HashMap<>();
        private final Supplier<Set<String>> grants;
        private final Supplier<RbacScope> department = once(this::readDepartment);

        Request(UUID tenantId, TenantPrincipal caller, UUID institutionId, boolean preloadGrants) {
            this.caller = caller;
            this.actor = new RbacPrincipal(tenantId, caller.userAccountId());
            this.institutionId = institutionId;
            this.p = new MapSqlParameterSource("tenantId", tenantId).addValue("userId", caller.userAccountId());
            if (institutionId != null) p.addValue("institutionId", institutionId);
            this.grants = once(() -> preloadGrants ? readGrants() : null);
        }

        Map<String, Figure> figures() {
            Map<String, Figure> f = new LinkedHashMap<>();
            f.put("feesCollectedToday", figure(this::feesCollectedToday, "LEDGER_VIEW"));
            f.put("paymentsPending", figure(this::paymentsPending, "LEDGER_VIEW"));
            f.put("payrollStatus", figure(this::payrollStatus, "PAYROLL_GENERATE", "PAYROLL_VERIFY", "PAYROLL_TOTALS_VIEW"));
            f.put("leaveToVerify", figure(this::leaveToVerify, "STAFF_LEAVE_VERIFY_HR"));
            f.put("staffDocumentsToVerify", figure(this::staffDocumentsToVerify, "STAFF_DOCUMENT_VERIFY"));

            Supplier<Map<String, Object>> books = once(this::books);
            f.put("booksOverdue", figure(() -> number(books.get(), "overdue"), "BOOK_ISSUE_RETURN"));
            f.put("booksIssuedToday", figure(() -> number(books.get(), "issued_today"), "BOOK_ISSUE_RETURN"));
            f.put("bookReservations", figure(() -> count("SELECT count(*) FROM app.library_reservation WHERE tenant_id=:tenantId AND status='WAITING'"
                    + institution("institution_id")), "BOOK_ISSUE_RETURN"));
            f.put("libraryFinesDue", figure(this::libraryFinesDue, "FINE_COLLECT"));

            f.put("upcomingExams", figure(this::upcomingExams, "EXAM_VIEW"));
            f.put("hallTicketsIssued", figure(this::hallTicketsIssued, "HALL_TICKET_GENERATE"));
            // Open the same way the application form is: status OPEN and today inside the published dates.
            f.put("openAdmissionCycles", figure(() -> count("""
                    SELECT count(*) FROM app.admission_cycle WHERE tenant_id=:tenantId AND status='OPEN'
                       AND (start_date IS NULL OR start_date<=CURRENT_DATE) AND (end_date IS NULL OR end_date>=CURRENT_DATE)
                    """ + institution("institution_id")), "ADMISSION_FORM_CREATE", "APPLICATION_VERIFY"));
            f.put("certificateRequestsOpen", figure(() -> count("SELECT count(*) FROM app.certificate_request WHERE tenant_id=:tenantId AND status IN ('REQUESTED','NO_DUES_PENDING','APPROVED')"
                    + institution("institution_id")), "CERTIFICATE_PREPARE"));
            f.put("studentsWithoutIdCard", figure(this::studentsWithoutIdCard, "ID_CARD_ISSUE"));

            Supplier<Map<String, Object>> transport = once(this::transport);
            f.put("transportRoutes", figure(() -> number(transport.get(), "routes"), "TRANSPORT_MANAGE"));
            f.put("transportSeats", figure(() -> Map.of("allocated", number(transport.get(), "allocated"),
                    "capacity", number(transport.get(), "capacity")), "TRANSPORT_MANAGE"));
            f.put("myRoutes", figure(this::myRoutes, "DRIVER_ROUTE_VIEW"));

            Supplier<Map<String, Object>> users = once(this::users);
            f.put("usersActive", figure(() -> number(users.get(), "active"), "USER_VIEW"));
            f.put("usersPendingActivation", figure(() -> number(users.get(), "pending"), "USER_VIEW"));
            f.put("usersDeactivated", figure(() -> number(users.get(), "deactivated"), "USER_VIEW"));

            f.put("auditFindingsOpen", figure(() -> count("SELECT count(*) FROM app.audit_finding WHERE tenant_id=:tenantId AND status IN ('OPEN','ASSIGNED')"
                    + callerInstitutions("institution_id")), "AUDIT_FINDING_RECORD"));
            f.put("governanceItemsPending", figure(this::governanceItemsPending, "GOVERNANCE_ITEM_APPROVE"));
            f.put("complianceReportsOpen", figure(() -> count("SELECT count(*) FROM app.compliance_report WHERE tenant_id=:tenantId AND status IN ('DRAFT','PENDING_APPROVAL')"
                    + callerInstitutions("institution_id")), "COMPLIANCE_REPORT_MANAGE"));
            // The map has no institution of its own; its accreditation document has.
            f.put("evidenceMapped", figure(() -> count("""
                    SELECT count(*) FROM app.accreditation_evidence_map m
                      JOIN app.accreditation_document d ON d.tenant_id=m.tenant_id AND d.accreditation_document_id=m.accreditation_document_id
                     WHERE m.tenant_id=:tenantId""" + callerInstitutions("d.institution_id")), "ACCREDITATION_EVIDENCE_MAP"));
            f.put("dataRequestsOpen", new Figure(() -> tenantWide() && may("DATA_REQUEST_HANDLE"),
                    () -> count("SELECT count(*) FROM app.data_request WHERE tenant_id=:tenantId AND status IN ('RECEIVED','IDENTITY_VERIFIED','IN_PROGRESS')")));
            f.put("grievancesOpen", figure(this::grievancesOpen, "GRIEVANCE_CASE_VIEW"));
            f.put("studentsAtRisk", figure(this::studentsAtRisk, "RISK_LIST_VIEW"));

            f.put("departmentFaculty", departmentFigure(this::departmentFaculty, "SUBJECT_ALLOCATE"));
            f.put("departmentSubjects", departmentFigure(this::departmentSubjects, "SUBJECT_ALLOCATE"));
            f.put("departmentAttendanceToday", departmentFigure(this::departmentAttendanceToday, "ATTENDANCE_VIEW"));
            return f;
        }

        // ---- permission and scope -------------------------------------------------------------------------------

        private Figure figure(Supplier<Object> query, String... anyOf) {
            return new Figure(() -> {
                for (String action : anyOf) if (may(action)) return true;
                return false;
            }, query);
        }

        private Figure departmentFigure(Supplier<Object> query, String action) {
            return new Figure(() -> mayInDepartment(action), query);
        }

        private boolean may(String action) {
            return allowed.computeIfAbsent(action, a -> mayHold(a)
                    && OwnerSummaryService.allowed(permissions, actor, a, institutionId));
        }

        /** Exact DEPARTMENT scope of the caller's active role; any other role is refused. */
        private boolean mayInDepartment(String action) {
            if (TenantContext.currentActiveScopeType() != ScopeType.DEPARTMENT || !mayHold(action)) return false;
            try {
                RbacScope scope = department.get();
                if (scope == null) return false;
                permissions.authorize(actor, action, scope, RbacTarget.NONE);
                p.addValue("departmentId", scope.departmentId()).addValue("departmentInstitutionId", scope.institutionId());
                return true;
            } catch (RuntimeException ex) {
                return false;
            }
        }

        private RbacScope readDepartment() {
            UserRoleAssignment active = permissions.activeAssignment(actor).orElse(null);
            if (active == null || active.getScopeType() != ScopeType.DEPARTMENT) return null;
            return PermissionEvaluatorService.scopeOf(active);
        }

        /**
         * Quick refusal for the many figures that are not this role's work: an action that the active role was never
         * granted is denied without a full permission check. It never grants anything; the full check still follows.
         */
        private boolean mayHold(String action) {
            Set<String> held = grants.get();
            return held == null || held.contains(action) || PermissionEvaluatorService.TOP_POST_GAINED_ACTIONS.contains(action);
        }

        /** Null (no quick refusal) when the active assignment is unknown or the grants could not be read. */
        private Set<String> readGrants() {
            UUID assignmentId = TenantContext.currentActiveAssignmentId();
            if (assignmentId == null) return null;
            try {
                return new HashSet<>(jdbc.queryForList("""
                        SELECT ra.action_code FROM app.user_role_assignment ura
                          JOIN app.role_action ra ON ra.tenant_id=ura.tenant_id AND ra.role_definition_id=ura.role_definition_id
                         WHERE ura.tenant_id=:tenantId AND ura.user_role_assignment_id=:assignmentId
                           AND ura.user_account_id=:userId AND ra.action_code IN (:actions)
                        """, new MapSqlParameterSource(p.getValues()).addValue("assignmentId", assignmentId)
                                .addValue("actions", ACTIONS), String.class));
            } catch (RuntimeException ex) {
                log.warn("Dashboard role grants could not be read: {}", ex.getMessage());
                return null;
            }
        }

        private boolean tenantWide() { return "ALL".equals(TenantContext.currentInstitutionScope()); }

        /** The dashboard's institution filter, for rows that always belong to an institution. */
        private String institution(String column) {
            return OwnerSummaryService.institutionFilter(column, institutionId, p);
        }

        /** For rows that may belong to no institution (university level): a tenant-wide caller sees those too. */
        private String callerInstitutions(String column) { return tenantWide() ? "" : institution(column); }

        // ---- queries --------------------------------------------------------------------------------------------

        /** Same day boundary (India) and same amount (allocated to fees) as app.v_fee_collection_detail. */
        private Object feesCollectedToday() {
            return money("""
                    SELECT COALESCE(SUM(allocated_amount),0) AS amount, count(*) AS items
                      FROM app.payment
                     WHERE tenant_id=:tenantId AND status='PAID'
                       AND paid_at >= date_trunc('day', now() AT TIME ZONE 'Asia/Kolkata') AT TIME ZONE 'Asia/Kolkata'
                       AND paid_at < (date_trunc('day', now() AT TIME ZONE 'Asia/Kolkata') + interval '1 day') AT TIME ZONE 'Asia/Kolkata'
                    """ + institution("institution_id"));
        }

        private Object paymentsPending() {
            return money("""
                    SELECT COALESCE(SUM(quoted_amount),0) AS amount, count(*) AS items
                      FROM app.payment
                     WHERE tenant_id=:tenantId AND status IN ('STARTED','PENDING')
                       AND (expires_at IS NULL OR expires_at>now())
                    """ + institution("institution_id"));
        }

        private Object payrollStatus() {
            List<Map<String, Object>> rows = jdbc.queryForList("""
                    SELECT to_char(payroll_month,'YYYY-MM') AS month, status
                      FROM app.payroll_run WHERE tenant_id=:tenantId""" + institution("institution_id")
                    + " ORDER BY payroll_month DESC, created_at DESC LIMIT 1", p);
            Map<String, Object> value = new LinkedHashMap<>();
            value.put("month", rows.isEmpty() ? null : rows.get(0).get("month"));
            value.put("status", rows.isEmpty() ? null : rows.get(0).get("status"));
            return value;
        }

        /** The HR steps are the ones ApprovalInboxService maps to STAFF_LEAVE_VERIFY_HR. */
        private Object leaveToVerify() {
            return count("""
                    SELECT count(*) FROM app.leave_request lr
                      JOIN app.approval_request ar ON ar.tenant_id=lr.tenant_id AND ar.approval_request_id=lr.approval_request_id
                      JOIN app.approval_step st ON st.tenant_id=ar.tenant_id AND st.approval_request_id=ar.approval_request_id
                       AND st.step_no=ar.current_step_no
                     WHERE lr.tenant_id=:tenantId AND lr.for_staff_profile_id IS NOT NULL AND lr.status='PENDING'
                       AND ar.status='PENDING' AND st.decision='PENDING'
                       AND st.approver_role_code IN ('HR_MANAGER','UNIVERSITY_HR_MANAGER')
                    """ + callerInstitutions("lr.institution_id"));
        }

        private Object staffDocumentsToVerify() {
            return count("""
                    SELECT count(*) FROM app.staff_document sd
                     WHERE sd.tenant_id=:tenantId AND sd.verification_status='UPLOADED'
                       AND EXISTS (SELECT 1 FROM app.staff_assignment sa
                                    WHERE sa.tenant_id=sd.tenant_id AND sa.staff_profile_id=sd.staff_profile_id
                                      AND sa.status='ACTIVE'""" + callerInstitutions("sa.institution_id") + ")");
        }

        private Map<String, Object> books() {
            return jdbc.queryForMap("""
                    SELECT count(*) FILTER (WHERE returned_at IS NULL AND due_date<CURRENT_DATE) AS overdue,
                           count(*) FILTER (WHERE issued_at>=CURRENT_DATE) AS issued_today
                      FROM app.book_circulation
                     WHERE tenant_id=:tenantId AND (returned_at IS NULL OR issued_at>=CURRENT_DATE)
                    """ + institution("institution_id"), p);
        }

        private Object libraryFinesDue() {
            return money("""
                    SELECT COALESCE(SUM(amount-amount_paid-waived_amount),0) AS amount, count(*) AS items
                      FROM app.library_fine
                     WHERE tenant_id=:tenantId AND status='OUTSTANDING' AND amount-amount_paid-waived_amount>0
                    """ + institution("institution_id"));
        }

        /** Counts exams (not papers) that still have a paper from today on. Approved timetables only, as in the portal. */
        private Object upcomingExams() {
            Map<String, Object> row = jdbc.queryForMap("""
                    WITH papers AS (
                      SELECT ec.exam_cycle_id AS exam_key, ec.cycle_name AS exam_name, es.exam_date
                        FROM app.exam_cycle ec
                        JOIN app.exam_schedule es ON es.tenant_id=ec.tenant_id AND es.exam_cycle_id=ec.exam_cycle_id
                       WHERE ec.tenant_id=:tenantId AND ec.status IN ('SCHEDULED','IN_PROGRESS') AND es.exam_date>=CURRENT_DATE
                    """ + institution("ec.institution_id") + """

                      UNION ALL
                      SELECT x.exam_id, x.exam_name, it.exam_date
                        FROM app.exam x
                        JOIN app.exam_schedule_item it ON it.tenant_id=x.tenant_id AND it.exam_id=x.exam_id
                       WHERE x.tenant_id=:tenantId AND x.status='SCHEDULED' AND it.exam_date>=CURRENT_DATE
                    """ + institution("x.institution_id") + """
                    )
                    SELECT count(DISTINCT exam_key) AS items,
                           (array_agg(exam_name ORDER BY exam_date, exam_name))[1] AS next_name,
                           to_char(min(exam_date),'YYYY-MM-DD') AS next_date
                      FROM papers
                    """, p);
            Map<String, Object> value = new LinkedHashMap<>();
            value.put("count", number(row, "items"));
            value.put("nextName", row.get("next_name"));
            value.put("nextDate", row.get("next_date"));
            return value;
        }

        /** Issued means eligible; a withheld ticket has a row but was not issued. */
        private Object hallTicketsIssued() {
            return count("""
                    SELECT count(*) FROM app.hall_ticket h
                      JOIN app.exam_cycle ec ON ec.tenant_id=h.tenant_id AND ec.exam_cycle_id=h.exam_cycle_id
                     WHERE h.tenant_id=:tenantId AND h.is_eligible
                       AND ec.status NOT IN ('COMPLETED','CANCELLED') AND ec.end_date>=CURRENT_DATE
                    """ + institution("ec.institution_id"));
        }

        private Object studentsWithoutIdCard() {
            return count("""
                    SELECT count(*) FROM app.student_profile s
                     WHERE s.tenant_id=:tenantId AND s.status='ACTIVE'
                       AND NOT EXISTS (SELECT 1 FROM app.id_card_issuance c
                                        WHERE c.tenant_id=s.tenant_id AND c.institution_id=s.institution_id
                                          AND c.student_profile_id=s.student_profile_id AND c.status='ACTIVE')
                    """ + institution("s.institution_id"));
        }

        private Map<String, Object> transport() {
            return jdbc.queryForMap("""
                    SELECT count(*) AS routes, COALESCE(SUM(allocated_seats),0) AS allocated,
                           COALESCE(SUM(total_capacity),0) AS capacity
                      FROM app.transport_route WHERE tenant_id=:tenantId AND active
                    """ + institution("institution_id"), p);
        }

        private Object myRoutes() {
            Map<String, Object> row = jdbc.queryForMap("""
                    SELECT count(*) FILTER (WHERE COALESCE(r.driver_user_id,v.driver_user_id)=:userId) AS mine,
                           count(COALESCE(r.driver_user_id,v.driver_user_id)) AS linked
                      FROM app.transport_route r
                      LEFT JOIN app.vehicle v ON v.tenant_id=r.tenant_id AND v.id=r.vehicle_id
                     WHERE r.tenant_id=:tenantId AND r.active
                    """ + institution("r.institution_id"), p);
            return number(row, "linked") == 0 ? NOT_AVAILABLE : number(row, "mine");
        }

        /**
         * The reserved SYSTEM account is never counted. An institution role counts people with a role in its own
         * institutions; deactivating an account ends its roles, so for those the ended role still says where they were.
         */
        private Map<String, Object> users() {
            String own = tenantWide() ? "" : """
                     AND EXISTS (SELECT 1 FROM app.user_role_assignment ura
                                  WHERE ura.tenant_id=ua.tenant_id AND ura.user_account_id=ua.user_account_id
                                    AND (ura.status='ACTIVE' OR ua.status='DEACTIVATED')"""
                    + institution("ura.institution_id") + ")";
            return jdbc.queryForMap("""
                    SELECT count(*) FILTER (WHERE ua.status='ACTIVE') AS active,
                           count(*) FILTER (WHERE ua.status='PENDING_ACTIVATION') AS pending,
                           count(*) FILTER (WHERE ua.status='DEACTIVATED') AS deactivated
                      FROM app.user_account ua WHERE ua.tenant_id=:tenantId AND ua.user_type<>'SYSTEM'
                    """ + own, p);
        }

        /** Items other people raised; the Quality and Legal officers see their own area only (D3). */
        private Object governanceItemsPending() {
            String role = TenantContext.currentActiveRoleCode();
            String area = "QUALITY_ASSURANCE_OFFICER".equals(role) ? " AND area='QUALITY'"
                    : "LEGAL_OFFICER".equals(role) ? " AND area='LEGAL'" : "";
            return count("SELECT count(*) FROM app.governance_item WHERE tenant_id=:tenantId AND status='PENDING' AND submitted_by<>:userId"
                    + area + callerInstitutions("institution_id"));
        }

        /**
         * Row security (app.fn_complaint_guard) hides cases about the caller. It also hides every case from a caller
         * with no saved active-role row, or with a role at the wrong level; "0 open" would then be false, so the
         * figure is left out.
         */
        private Object grievancesOpen() {
            Map<String, Object> row = jdbc.queryForMap("""
                    SELECT (SELECT count(*) FROM app.institution i
                             WHERE i.tenant_id=:tenantId AND app.fn_complaint_guard(i.tenant_id,NULL::uuid,i.institution_id)
                    """ + institution("i.institution_id") + """
                    ) AS readable,
                           (SELECT count(*) FROM app.grievance_case g
                             WHERE g.tenant_id=:tenantId AND g.status NOT IN ('RESOLVED','DISMISSED')
                    """ + institution("g.institution_id") + ") AS items", p);
            return number(row, "readable") == 0 ? NOT_AVAILABLE : number(row, "items");
        }

        /** Current enrolments only. A teacher counts students of the sections and groups they teach. */
        private Object studentsAtRisk() {
            Map<String, Object> row = jdbc.queryForMap("""
                    SELECT count(*) AS assessed,
                           count(*) FILTER (WHERE rf.attendance_level IN ('WARNING','CRITICAL')) AS attendance,
                           count(*) FILTER (WHERE rf.academic_risk) AS academic
                      FROM app.risk_flag rf
                      JOIN app.student_enrollment e ON e.tenant_id=rf.tenant_id AND e.enrollment_id=rf.enrollment_id
                     WHERE rf.tenant_id=:tenantId AND e.outcome='IN_PROGRESS' AND e.ended_on IS NULL
                    """ + institution("rf.institution_id")
                    + (TEACHER_ROLES.contains(String.valueOf(TenantContext.currentActiveRoleCode())) ? OWN_CLASSES : ""), p);
            if (number(row, "assessed") == 0) return NOT_AVAILABLE;
            return Map.of("attendance", number(row, "attendance"), "academic", number(row, "academic"));
        }

        /** The people the HOD can give subjects to (same teaching roles as the teacher lookup), this department only. */
        private Object departmentFaculty() {
            return count("""
                    SELECT count(DISTINCT sp.staff_profile_id)
                      FROM app.staff_profile sp
                      JOIN app.staff_assignment sa ON sa.tenant_id=sp.tenant_id AND sa.staff_profile_id=sp.staff_profile_id
                     WHERE sp.tenant_id=:tenantId AND sp.employment_status='ACTIVE' AND sa.status='ACTIVE'
                       AND sa.institution_id=:departmentInstitutionId AND sa.department_id=:departmentId
                       AND sa.effective_from<=CURRENT_DATE AND (sa.effective_to IS NULL OR sa.effective_to>=CURRENT_DATE)
                       AND EXISTS (SELECT 1 FROM app.user_role_assignment ura
                             JOIN app.role_definition rd ON rd.tenant_id=ura.tenant_id AND rd.role_definition_id=ura.role_definition_id
                            WHERE ura.tenant_id=sp.tenant_id AND ura.user_account_id=sp.user_account_id AND ura.status='ACTIVE'
                              AND ura.institution_id=sa.institution_id
                              AND (ura.department_id IS NULL OR ura.department_id=sa.department_id)
                              AND rd.role_code IN ('HEAD_OF_DEPARTMENT','PROFESSOR','ASSOCIATE_PROFESSOR','ASSISTANT_PROFESSOR',
                                  'LAB_ASSISTANT','RESEARCH_ASSISTANT','CLASS_TEACHER','SUBJECT_TEACHER'))
                    """);
        }

        /** Offering to department: semester, program year, program (see institution.OfferingDepartmentResolver). */
        private Object departmentSubjects() {
            return count("""
                    SELECT count(DISTINCT s.subject_id)
                      FROM app.program pr
                      JOIN app.program_year py ON py.tenant_id=pr.tenant_id AND py.program_id=pr.program_id
                      JOIN app.semester sm ON sm.tenant_id=py.tenant_id AND sm.program_year_id=py.program_year_id
                      JOIN app.course_offering co ON co.tenant_id=sm.tenant_id AND co.semester_id=sm.semester_id
                      JOIN app.subject s ON s.tenant_id=co.tenant_id AND s.subject_id=co.subject_id AND s.status='ACTIVE'
                     WHERE pr.tenant_id=:tenantId AND pr.institution_id=:departmentInstitutionId AND pr.department_id=:departmentId
                    """);
        }

        /** Counted like studentAttendanceToday. The department comes from the section's or the group's semester. */
        private Object departmentAttendanceToday() {
            Map<String, Object> row = jdbc.queryForMap("""
                    SELECT count(*) FILTER (WHERE e.status='PRESENT') AS present,
                           count(*) FILTER (WHERE e.status='ABSENT') AS absent,
                           count(*) FILTER (WHERE e.status='ON_APPROVED_LEAVE') AS on_leave,
                           count(*) AS marked
                      FROM app.attendance_session s
                      JOIN app.attendance_entry e ON e.tenant_id=s.tenant_id AND e.institution_id=s.institution_id
                       AND e.attendance_session_id=s.attendance_session_id AND e.academic_year=s.academic_year
                      LEFT JOIN app.section sec ON sec.tenant_id=s.tenant_id AND sec.section_id=s.section_id
                      LEFT JOIN app.subject_group g ON g.tenant_id=s.tenant_id AND g.subject_group_id=s.subject_group_id
                      LEFT JOIN app.course_offering co ON co.tenant_id=g.tenant_id AND co.course_offering_id=g.course_offering_id
                      JOIN app.semester sm ON sm.tenant_id=s.tenant_id AND sm.semester_id=COALESCE(sec.semester_id,co.semester_id)
                      JOIN app.program_year py ON py.tenant_id=sm.tenant_id AND py.program_year_id=sm.program_year_id
                      JOIN app.program pr ON pr.tenant_id=py.tenant_id AND pr.program_id=py.program_id
                     WHERE s.tenant_id=:tenantId AND s.institution_id=:departmentInstitutionId
                       AND s.attendance_date=CURRENT_DATE AND s.held_status='HELD' AND pr.department_id=:departmentId
                    """, p);
            return Map.of("present", number(row, "present"), "absent", number(row, "absent"),
                    "onLeave", number(row, "on_leave"), "marked", number(row, "marked"));
        }

        private Long count(String sql) {
            Long n = jdbc.queryForObject(sql, p, Long.class);
            return n == null ? 0L : n;
        }

        private Object money(String sql) {
            Map<String, Object> row = jdbc.queryForMap(sql, p);
            return Map.of("amount", row.get("amount"), "count", number(row, "items"));
        }
    }

    private static final String OWN_CLASSES = """
             AND (EXISTS (SELECT 1 FROM app.section sec
                           WHERE sec.tenant_id=e.tenant_id AND sec.section_id=e.section_id AND sec.class_teacher_user_id=:userId)
               OR EXISTS (SELECT 1 FROM app.class_teacher_assignment cta
                            JOIN app.staff_assignment sa ON sa.tenant_id=cta.tenant_id AND sa.staff_assignment_id=cta.staff_assignment_id
                            JOIN app.staff_profile sp ON sp.tenant_id=sa.tenant_id AND sp.staff_profile_id=sa.staff_profile_id
                           WHERE cta.tenant_id=e.tenant_id AND cta.section_id=e.section_id AND sp.user_account_id=:userId
                             AND sa.status='ACTIVE' AND cta.effective_from<=CURRENT_DATE
                             AND (cta.effective_to IS NULL OR cta.effective_to>=CURRENT_DATE))
               OR EXISTS (SELECT 1 FROM app.subject_allocation al
                            JOIN app.staff_assignment sa ON sa.tenant_id=al.tenant_id AND sa.staff_assignment_id=al.staff_assignment_id
                            JOIN app.staff_profile sp ON sp.tenant_id=sa.tenant_id AND sp.staff_profile_id=sa.staff_profile_id
                           WHERE al.tenant_id=e.tenant_id AND al.status='ACTIVE' AND sa.status='ACTIVE' AND sp.user_account_id=:userId
                             AND (al.section_id=e.section_id OR EXISTS (SELECT 1 FROM app.subject_group_member gm
                                   WHERE gm.tenant_id=al.tenant_id AND gm.subject_group_id=al.subject_group_id
                                     AND gm.enrollment_id=e.enrollment_id))))
            """;

    private static long number(Map<String, Object> row, String column) { return ((Number) row.get(column)).longValue(); }

    /** Runs the read at most once per request; a failure is remembered too, so it is not retried for the next key. */
    private static <T> Supplier<T> once(Supplier<T> read) {
        return new Supplier<>() {
            private boolean done;
            private T value;
            private RuntimeException failure;

            @Override
            public T get() {
                if (!done) {
                    done = true;
                    try { value = read.get(); } catch (RuntimeException ex) { failure = ex; }
                }
                if (failure != null) throw failure;
                return value;
            }
        };
    }
}
