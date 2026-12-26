package com.edu360.api.notifications;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.edu360.api.approval.ApprovalNotifier;
import com.edu360.api.platformops.TenantSystemActorProvisioner;
import com.edu360.api.rbac.ScopeType;
import com.edu360.api.selfservice.InAppNotifier;
import com.edu360.api.tenant.Tenant;
import com.edu360.api.tenant.TenantContext;
import com.edu360.api.tenant.TenantRepository;
import com.edu360.api.tenant.StandaloneSchoolPolicy;
import com.edu360.api.tenant.TenantState;

/**
 * WHAT: the one place that turns "something happened" into in-app notifications (and, through the live socket,
 * desktop alerts) for every tenant type: approvals waiting and decided, notices, results, fees due and overdue,
 * payments, grievances, new accounts and new admission applications.
 *
 * HOW: once a minute, for each active tenant, it looks for events from the last few days and calls
 * {@link InAppNotifier}. Every notification carries a dedupe key, so running again never sends twice. Each group is
 * run on its own, so a failure in one group never stops the others.
 *
 * WHY a sweep and not a call in every service: there are many places that create these records (and more will be
 * added). A single reader of the database cannot be forgotten by a new screen, and it never blocks or rolls back the
 * real action. The cost is a delay of up to one minute, which matches the one-minute rule in the product spec.
 *
 * PRIVACY: grievance, salary and similar items carry no private details, only "open the screen to read it".
 */
@Component
public class EventNotificationJob {
    private static final Logger log = LoggerFactory.getLogger(EventNotificationJob.class);
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("d MMM yyyy");
    private static final int MAX_RECIPIENTS = 2000;
    /** Group notice kinds and the column that holds the group id once a student's section is joined up the tree. */
    static final java.util.Map<String, String> GROUP_COLUMN = java.util.Map.of(
            "CLASS", "sec.class_id",
            "SECTION", "sec.section_id",
            "SEMESTER", "sem.semester_id",
            "PROGRAM", "pr.program_id",
            "DEPARTMENT", "pr.department_id");

    private final TenantRepository tenants;
    private final TenantSystemActorProvisioner systemActors;
    private final JdbcTemplate jdbc;
    private final InAppNotifier notifier;
    private final ApprovalNotifier approvalNotifier;
    private final StandaloneSchoolPolicy standaloneSchool;

    @Autowired
    public EventNotificationJob(TenantRepository tenants, TenantSystemActorProvisioner systemActors,
            @Qualifier("jdbcTemplate") JdbcTemplate jdbc, InAppNotifier notifier, ApprovalNotifier approvalNotifier,
            StandaloneSchoolPolicy standaloneSchool) {
        this.tenants = tenants;
        this.systemActors = systemActors;
        this.jdbc = jdbc;
        this.notifier = notifier;
        this.approvalNotifier = approvalNotifier;
        this.standaloneSchool = standaloneSchool;
    }

    @Scheduled(fixedDelayString = "${app.notifications.sweep.fixed-delay-ms:60000}",
            initialDelayString = "${app.notifications.sweep.initial-delay-ms:45000}")
    public void poll() {
        for (Tenant tenant : tenants.findAllByOrderByTenantNameAsc()) {
            if (tenant.getState() != TenantState.ACTIVE && tenant.getState() != TenantState.TRIAL) continue;
            try {
                TenantContext.set(tenant.getTenantId(), tenant.getIsolationMode(), tenant.getDbConnectionRef(),
                        "ALL", Set.of(), "SYSTEM", ScopeType.TENANT);
                UUID actor = systemActors.ensureActive(tenant.getTenantId());
                sweep(tenant.getTenantId(), actor);
            } catch (RuntimeException ex) {
                log.warn("event=notification_sweep status=failed tenant={}", tenant.getTenantId(), ex);
            } finally {
                TenantContext.clear();
            }
        }
    }

    /** Runs every group for one tenant; the caller has already set the tenant context. */
    int sweep(UUID t, UUID actor) {
        int sent = 0;
        sent += guarded("approvals", () -> approvals(t));
        guarded("approvals-closed", () -> closeDecidedApprovals(t, actor));
        sent += guarded("homework", () -> homework(t, actor));
        sent += guarded("notices", () -> notices(t, actor));
        sent += guarded("results", () -> results(t, actor));
        sent += guarded("fees", () -> fees(t, actor));
        sent += guarded("payments", () -> payments(t, actor));
        sent += guarded("grievances", () -> grievances(t, actor));
        sent += guarded("accounts", () -> accounts(t, actor));
        sent += guarded("admissions", () -> admissions(t, actor));
        return sent;
    }

    private int guarded(String group, Supplier<Integer> step) {
        try {
            Integer n = step.get();
            return n == null ? 0 : n;
        } catch (RuntimeException ex) {
            log.warn("event=notification_sweep group={} status=failed", group, ex);
            return 0;
        }
    }

    // ---- approvals: every creator, every tenant type ------------------------------------------------------

    private int approvals(UUID t) {
        int n = 0;
        // Waiting: tell the holders of the current step's role (or the named user).
        for (var r : jdbc.queryForList("""
                SELECT r.approval_request_id, r.institution_id, r.process_code, r.requested_by_user_id,
                       s.step_no, s.approver_role_code, s.approver_user_id
                  FROM app.approval_request r
                  JOIN app.approval_step s ON s.tenant_id=r.tenant_id AND s.approval_request_id=r.approval_request_id
                   AND s.step_no=r.current_step_no
                 WHERE r.tenant_id=? AND r.status='PENDING' AND s.decision='PENDING'
                   AND r.created_at > now() - interval '14 days'
                 ORDER BY r.created_at LIMIT 500
                """, t)) {
            UUID requestId = (UUID) r.get("approval_request_id");
            UUID institution = (UUID) r.get("institution_id");
            String process = (String) r.get("process_code");
            UUID requester = (UUID) r.get("requested_by_user_id");
            int step = ((Number) r.get("step_no")).intValue();
            UUID named = (UUID) r.get("approver_user_id");
            if (named != null) {
                if (!named.equals(requester)) {
                    notifier.notify(t, named, institution, "APPROVAL_WAITING",
                            "Waiting for your approval: " + ApprovalNotifier.label(process),
                            "A " + ApprovalNotifier.label(process) + " needs your decision. Open Approvals to review it.",
                            "APPROVAL_REQUEST", requestId, requester, "NORMAL",
                            "approval-waiting-" + requestId + "-" + step + "-" + named);
                    n++;
                }
            } else {
                approvalNotifier.notifyApprovers(t, institution, (String) r.get("approver_role_code"), requestId,
                        process, step, requester);
            }
        }
        // Decided: tell the person who asked.
        for (var r : jdbc.queryForList("""
                SELECT r.approval_request_id, r.institution_id, r.process_code, r.requested_by_user_id, r.status,
                       r.updated_by,
                       (SELECT s.remark FROM app.approval_step s
                         WHERE s.tenant_id=r.tenant_id AND s.approval_request_id=r.approval_request_id
                           AND s.decision='REJECTED' ORDER BY s.step_no LIMIT 1) AS remark
                  FROM app.approval_request r
                 WHERE r.tenant_id=? AND r.status IN ('APPROVED','REJECTED')
                   AND r.final_decided_at > now() - interval '3 days'
                 ORDER BY r.final_decided_at LIMIT 500
                """, t)) {
            approvalNotifier.notifyRequester(t, (UUID) r.get("institution_id"), (UUID) r.get("approval_request_id"),
                    (String) r.get("process_code"), (UUID) r.get("requested_by_user_id"), (UUID) r.get("updated_by"),
                    "APPROVED".equals(r.get("status")), (String) r.get("remark"));
            n++;
        }
        return n;
    }

    /** CT-19: a "waiting for you" alert is closed and reworded once the request is decided or has moved to the next step. */
    private int closeDecidedApprovals(UUID t, UUID actor) {
        return jdbc.update("""
                UPDATE app.notification n
                   SET read_at=COALESCE(n.read_at, now()), updated_by=?,
                       title=left('No longer waiting: ' || regexp_replace(n.title, '^[^:]*: ', ''), 200),
                       body='This request has been decided or has moved to the next person. You do not need to do anything.'
                  FROM app.approval_request r
                 WHERE n.tenant_id=? AND n.trigger_code='APPROVAL_WAITING' AND n.entity_type='APPROVAL_REQUEST'
                   AND n.title NOT LIKE 'No longer waiting: %'
                   AND r.tenant_id=n.tenant_id AND r.approval_request_id=n.entity_id
                   AND (r.status<>'PENDING' OR (n.dedupe_key LIKE 'approval-waiting-%' AND n.dedupe_key
                        NOT LIKE 'approval-waiting-' || r.approval_request_id || '-' || r.current_step_no || '-%'))
                """, actor, t);
    }

    // ---- homework ------------------------------------------------------------------------------------------

    /** TPA-29: parents are told about new homework of their child's section. Status changes are the only updates to a row. */
    private int homework(UUID t, UUID actor) {
        int n = 0;
        for (var r : jdbc.queryForList("""
                SELECT a.assignment_id, a.institution_id, a.section_id, a.title, sub.subject_name,
                       (a.due_at AT TIME ZONE tl.time_zone)::date AS due_on
                  FROM app.assignment a
                  JOIN app.tenant_local tl ON tl.tenant_id=a.tenant_id
                  LEFT JOIN app.course_offering co ON co.tenant_id=a.tenant_id AND co.course_offering_id=a.course_offering_id
                  LEFT JOIN app.subject sub ON sub.tenant_id=co.tenant_id AND sub.subject_id=co.subject_id
                 WHERE a.tenant_id=? AND a.status='PUBLISHED' AND a.updated_at > now() - interval '3 days' AND a.due_at > now()
                 ORDER BY a.updated_at LIMIT 200
                """, t)) {
            UUID id = (UUID) r.get("assignment_id");
            UUID inst = (UUID) r.get("institution_id");
            String subject = r.get("subject_name") == null ? "" : r.get("subject_name") + ": ";
            String due = ((java.sql.Date) r.get("due_on")).toLocalDate().format(DAY);
            for (var parent : childrenByGuardian(t, inst, (UUID) r.get("section_id")).entrySet()) {
                String title = "New homework: " + subject + r.get("title");
                notifier.notify(t, parent.getKey(), inst, "HOMEWORK_PUBLISHED",
                        title.length() > 200 ? title.substring(0, 200) : title,
                        "For " + parent.getValue() + ". Due on " + due + ". Open Homework to see it.",
                        "ASSIGNMENT", id, actor, "NORMAL", "homework-" + id + "-" + parent.getKey());
                n++;
            }
        }
        return n;
    }

    // ---- notices -------------------------------------------------------------------------------------------

    private int notices(UUID t, UUID actor) {
        int n = 0;
        for (var r : jdbc.queryForList("""
                SELECT id, institution_id, title, is_urgent, audience_kind, audience_id, created_by
                  FROM app.notice_bulletin
                 WHERE tenant_id=? AND status='PUBLISHED' AND published_at > now() - interval '3 days'
                   AND (expires_at IS NULL OR expires_at > now())
                 ORDER BY published_at LIMIT 200
                """, t)) {
            UUID id = (UUID) r.get("id");
            UUID inst = (UUID) r.get("institution_id");
            UUID author = (UUID) r.get("created_by");
            List<String> roles = jdbc.queryForList("""
                    SELECT role_code FROM app.notice_target
                     WHERE tenant_id=? AND notice_id=? AND target_kind='ROLE' AND role_code IS NOT NULL
                    """, String.class, t, id);
            Set<UUID> to = new LinkedHashSet<>();
            String kind = (String) r.get("audience_kind");
            UUID audienceId = (UUID) r.get("audience_id");
            if (!roles.isEmpty()) {
                to.addAll(roleHolders(t, inst, roles));
            } else if ("STAFF".equals(kind)) {
                to.addAll(staffUsers(t, inst));
            } else if ("PARENTS".equals(kind)) {
                to.addAll(guardiansOfInstitution(t, inst));
            } else if ("SECTION".equals(kind) && audienceId != null) {
                to.addAll(studentsAndGuardiansOfSection(t, audienceId));
            } else if (kind != null && GROUP_COLUMN.containsKey(kind)) {
                // FN-48: a class, programme, semester or department notice goes only to that group, never to the
                // whole institution. A group notice without a group id goes to no one (fail closed).
                if (audienceId != null) {
                    to.addAll(studentsAndGuardiansOfGroup(t, inst, kind, audienceId));
                    if ("DEPARTMENT".equals(kind)) to.addAll(staffOfDepartment(t, inst, audienceId));
                } else {
                    log.warn("event=notice_notify status=skipped reason=missing_audience_id notice={} kind={}", id, kind);
                }
            } else if ("INSTITUTION".equals(kind)) {
                to.addAll(staffUsers(t, inst));
                to.addAll(roleHolders(t, inst, null));
                to.addAll(guardiansOfInstitution(t, inst));
                to.addAll(studentsOfInstitution(t, inst));
            } else {
                // An audience this job does not know: tell no one rather than everyone.
                log.warn("event=notice_notify status=skipped reason=unknown_audience notice={} kind={}", id, kind);
            }
            to.remove(author);
            to.remove(null); // a student without a sign-in account has no one to notify
            String title = (String) r.get("title");
            boolean urgent = Boolean.TRUE.equals(r.get("is_urgent"));
            for (UUID user : cap(to)) {
                notifier.notify(t, user, inst, "NOTICE_PUBLISHED", title,
                        "A new notice has been published. Open this alert to read it.", "NOTICE_BULLETIN", id,
                        actor, urgent ? "EMERGENCY" : "NORMAL", "notice-" + id + "-" + user);
                n++;
            }
        }
        return n;
    }

    // ---- results -------------------------------------------------------------------------------------------

    private int results(UUID t, UUID actor) {
        int n = 0;
        for (var r : jdbc.queryForList("""
                SELECT rp.result_publication_id, rp.institution_id, rp.section_id,
                       COALESCE(e.exam_name, ec.cycle_name) AS exam_name
                  FROM app.result_publication rp
                  LEFT JOIN app.exam e ON e.tenant_id=rp.tenant_id AND e.exam_id=rp.exam_id
                  LEFT JOIN app.exam_cycle ec ON ec.tenant_id=rp.tenant_id AND ec.exam_cycle_id=rp.exam_cycle_id
                 WHERE rp.tenant_id=? AND rp.status='PUBLISHED' AND rp.published_at > now() - interval '3 days'
                 ORDER BY rp.published_at LIMIT 100
                """, t)) {
            UUID id = (UUID) r.get("result_publication_id");
            UUID inst = (UUID) r.get("institution_id");
            UUID section = (UUID) r.get("section_id");
            String exam = r.get("exam_name") == null ? "your exam" : (String) r.get("exam_name");
            Map<UUID, String> children = childrenByGuardian(t, inst, section);
            Set<UUID> to = new LinkedHashSet<>(section != null
                    ? studentsAndGuardiansOfSection(t, section)
                    : concat(studentsOfInstitution(t, inst), guardiansOfInstitution(t, inst)));
            for (UUID user : cap(to)) {
                notifier.notify(t, user, inst, "RESULT_PUBLISHED", "Results published: " + exam,
                        children.containsKey(user) ? "Results are ready for " + children.get(user) + ". Open Results to see them."
                                : "Your results are ready. Open Results to see them.", "RESULT_PUBLICATION", id,
                        actor, "NORMAL", "result-" + id + "-" + user);
                n++;
            }
        }
        return n;
    }

    /** EX-22: each guardian's own children in the published class (or institution), for the message text. */
    private Map<UUID, String> childrenByGuardian(UUID t, UUID institution, UUID section) {
        Map<UUID, String> names = new java.util.HashMap<>();
        for (var r : jdbc.queryForList("""
                SELECT gp.user_account_id, string_agg(DISTINCT sp.full_name, ' and ') AS children
                  FROM app.student_enrollment e
                  JOIN app.student_profile sp ON sp.tenant_id=e.tenant_id AND sp.student_profile_id=e.student_profile_id
                  JOIN app.student_guardian_link l ON l.tenant_id=e.tenant_id AND l.student_profile_id=e.student_profile_id
                   AND l.status='ACTIVE'
                  JOIN app.guardian_profile gp ON gp.tenant_id=l.tenant_id AND gp.guardian_profile_id=l.guardian_profile_id
                 WHERE e.tenant_id=? AND e.institution_id=? AND e.outcome='IN_PROGRESS' AND gp.user_account_id IS NOT NULL
                   AND (?::uuid IS NULL OR e.section_id=?::uuid)
                 GROUP BY gp.user_account_id
                """, t, institution, section, section)) {
            names.put((UUID) r.get("user_account_id"), (String) r.get("children"));
        }
        return names;
    }

    // ---- fees and payments ---------------------------------------------------------------------------------

    private int fees(UUID t, UUID actor) {
        int n = 0;
        for (boolean overdue : new boolean[] {false, true}) {
            String window = overdue
                    ? "si.due_date < current_date AND si.due_date >= current_date - 30"
                    : "si.due_date BETWEEN current_date AND current_date + 3";
            for (var r : jdbc.queryForList("""
                    SELECT si.student_installment_id, si.institution_id, si.due_date, si.billed_amount,
                           a.student_profile_id
                      FROM app.student_installment si
                      JOIN app.student_fee_account a ON a.tenant_id=si.tenant_id
                       AND a.student_fee_account_id=si.student_fee_account_id
                     WHERE si.tenant_id=? AND si.status='UNPAID' AND
                    """ + window + " ORDER BY si.due_date LIMIT 500", t)) {
                UUID id = (UUID) r.get("student_installment_id");
                UUID inst = (UUID) r.get("institution_id");
                String due = ((java.sql.Date) r.get("due_date")).toLocalDate().format(DAY);
                String amount = r.get("billed_amount").toString();
                for (UUID user : studentAndGuardians(t, (UUID) r.get("student_profile_id"))) {
                    notifier.notify(t, user, inst, overdue ? "FEE_OVERDUE" : "FEE_DUE",
                            overdue ? "Fee overdue since " + due : "Fee due on " + due,
                            "An instalment of " + amount + " " + (overdue ? "was due on " : "is due on ") + due
                                    + ". Open Fees to pay it.",
                            "STUDENT_INSTALLMENT", id, actor, "NORMAL",
                            (overdue ? "fee-overdue-" : "fee-due-") + id + "-" + user);
                    n++;
                }
            }
        }
        return n;
    }

    private int payments(UUID t, UUID actor) {
        int n = 0;
        for (var r : jdbc.queryForList("""
                SELECT p.payment_id, p.institution_id, p.amount, p.paid_by_user_id, a.student_profile_id
                  FROM app.payment p
                  JOIN app.student_fee_account a ON a.tenant_id=p.tenant_id
                   AND a.student_fee_account_id=p.student_fee_account_id
                 WHERE p.tenant_id=? AND p.status='PAID' AND p.paid_at > now() - interval '3 days'
                 ORDER BY p.paid_at LIMIT 500
                """, t)) {
            UUID id = (UUID) r.get("payment_id");
            UUID inst = (UUID) r.get("institution_id");
            Set<UUID> to = new LinkedHashSet<>(studentAndGuardians(t, (UUID) r.get("student_profile_id")));
            if (r.get("paid_by_user_id") != null) to.add((UUID) r.get("paid_by_user_id"));
            to.addAll(roleHolders(t, inst, List.of("SCHOOL_ACCOUNTANT")));
            for (UUID user : to) {
                notifier.notify(t, user, inst, "PAYMENT_RECEIVED", "Payment received",
                        "A payment of " + r.get("amount") + " was received. Open Fees to see the receipt.",
                        "PAYMENT", id, actor, "NORMAL", "payment-" + id + "-" + user);
                n++;
            }
        }
        return n;
    }

    // ---- grievances (no details, ever) ---------------------------------------------------------------------

    private int grievances(UUID t, UUID actor) {
        int n = 0;
        for (var r : jdbc.queryForList("""
                SELECT grievance_case_id, institution_id, case_number, accused_user_id, complainant_user_id,
                       escalated_at
                  FROM app.grievance_case
                 WHERE tenant_id=? AND status NOT IN ('RESOLVED','DISMISSED')
                   AND submitted_at > now() - interval '3 days'
                 ORDER BY submitted_at LIMIT 200
                """, t)) {
            UUID id = (UUID) r.get("grievance_case_id");
            UUID inst = (UUID) r.get("institution_id");
            List<String> handlers = new ArrayList<>(
                    List.of("SCHOOL_PRINCIPAL", "PRINCIPAL_COLLEGE", "INTERNAL_COMPLAINTS_COMMITTEE"));
            // TPA-17: in a standalone school Management and the Governing Body Approver are the fallback handlers.
            if (standaloneSchool != null && standaloneSchool.isStandaloneSchool(t)) {
                handlers.addAll(List.of("MANAGEMENT", "GOVERNING_BODY_APPROVER"));
            }
            Set<UUID> to = new LinkedHashSet<>(roleHolders(t, inst, handlers));
            to.remove(r.get("accused_user_id"));
            to.remove(r.get("complainant_user_id"));
            for (UUID user : to) {
                notifier.notify(t, user, inst, "GRIEVANCE_RECEIVED", "New grievance received",
                        "Case " + r.get("case_number") + " was submitted. Open Grievances to review it.",
                        "GRIEVANCE_CASE", id, actor, "SECURITY", "grievance-" + id + "-" + user);
                n++;
            }
            if (r.get("escalated_at") != null) {
                for (UUID user : to) {
                    notifier.notify(t, user, inst, "GRIEVANCE_ESCALATED", "A grievance was escalated",
                            "Case " + r.get("case_number") + " passed its response time. Open Grievances now.",
                            "GRIEVANCE_CASE", id, actor, "SECURITY", "grievance-esc-" + id + "-" + user);
                    n++;
                }
            }
        }
        return n;
    }

    // ---- new accounts and admissions ------------------------------------------------------------------------

    private int accounts(UUID t, UUID actor) {
        int n = 0;
        for (var r : jdbc.queryForList("""
                SELECT user_account_id, display_name FROM app.user_account
                 WHERE tenant_id=? AND status='ACTIVE' AND user_type <> 'SYSTEM'
                   AND created_at > now() - interval '2 days'
                 ORDER BY created_at LIMIT 200
                """, t)) {
            UUID user = (UUID) r.get("user_account_id");
            notifier.notify(t, user, null, "ACCOUNT_CREATED", "Welcome, your account is ready",
                    "Your account has been set up. Open your profile to check your details.", "USER_ACCOUNT", user,
                    actor, "NORMAL", "account-" + user);
            n++;
        }
        return n;
    }

    private int admissions(UUID t, UUID actor) {
        int n = 0;
        for (var r : jdbc.queryForList("""
                SELECT id, institution_id, application_number FROM app.admission_application
                 WHERE tenant_id=? AND submitted_at > now() - interval '3 days'
                 ORDER BY submitted_at LIMIT 200
                """, t)) {
            UUID id = (UUID) r.get("id");
            UUID inst = (UUID) r.get("institution_id");
            for (UUID user : roleHolders(t, inst, List.of("SCHOOL_ADMIN", "SCHOOL_PRINCIPAL", "PRINCIPAL_COLLEGE"))) {
                notifier.notify(t, user, inst, "ADMISSION_RECEIVED", "New admission application",
                        "Application " + r.get("application_number") + " was received. Open Admissions to review it.",
                        "ADMISSION_APPLICATION", id, actor, "NORMAL", "admission-" + id + "-" + user);
                n++;
            }
        }
        return n;
    }

    // ---- who gets it ---------------------------------------------------------------------------------------

    /** Active holders of the given roles (any role when {@code roles} is null) at the institution or tenant-wide. */
    List<UUID> roleHolders(UUID t, UUID institution, List<String> roles) {
        String filter = roles == null || roles.isEmpty() ? ""
                : " AND rd.role_code IN (" + String.join(",", roles.stream().map(x -> "?").toList()) + ")";
        List<Object> args = new ArrayList<>();
        args.add(t);
        if (roles != null) args.addAll(roles);
        args.add(institution);
        args.add(institution);
        return jdbc.query("""
                SELECT DISTINCT ura.user_account_id
                  FROM app.user_role_assignment ura
                  JOIN app.role_definition rd ON rd.tenant_id=ura.tenant_id AND rd.role_definition_id=ura.role_definition_id
                  JOIN app.user_account ua ON ua.tenant_id=ura.tenant_id AND ua.user_account_id=ura.user_account_id
                 WHERE ura.tenant_id=? AND ura.status='ACTIVE' AND rd.status='ACTIVE' AND ua.status='ACTIVE'
                   AND (ura.effective_from IS NULL OR ura.effective_from<=now())
                   AND (ura.effective_to IS NULL OR ura.effective_to>now())
                """ + filter + """
                   AND (ura.scope_type='TENANT' OR ?::uuid IS NULL OR ura.institution_id=?::uuid)
                """, (rs, i) -> rs.getObject(1, UUID.class), args.toArray());
    }

    List<UUID> staffUsers(UUID t, UUID institution) {
        return jdbc.query("""
                SELECT DISTINCT sp.user_account_id FROM app.staff_profile sp
                  JOIN app.staff_assignment sa ON sa.tenant_id=sp.tenant_id AND sa.staff_profile_id=sp.staff_profile_id
                 WHERE sp.tenant_id=? AND sa.institution_id=? AND sa.status='ACTIVE' AND sp.user_account_id IS NOT NULL
                """, (rs, i) -> rs.getObject(1, UUID.class), t, institution);
    }

    List<UUID> studentsOfInstitution(UUID t, UUID institution) {
        return jdbc.query("""
                SELECT DISTINCT user_account_id FROM app.student_profile
                 WHERE tenant_id=? AND institution_id=? AND status='ACTIVE' AND user_account_id IS NOT NULL
                """, (rs, i) -> rs.getObject(1, UUID.class), t, institution);
    }

    List<UUID> guardiansOfInstitution(UUID t, UUID institution) {
        return jdbc.query("""
                SELECT DISTINCT gp.user_account_id
                  FROM app.student_guardian_link l
                  JOIN app.guardian_profile gp ON gp.tenant_id=l.tenant_id AND gp.guardian_profile_id=l.guardian_profile_id
                  JOIN app.student_profile sp ON sp.tenant_id=l.tenant_id AND sp.student_profile_id=l.student_profile_id
                 WHERE l.tenant_id=? AND sp.institution_id=? AND l.status='ACTIVE' AND sp.status='ACTIVE'
                """, (rs, i) -> rs.getObject(1, UUID.class), t, institution);
    }

    List<UUID> studentsAndGuardiansOfSection(UUID t, UUID section) {
        Set<UUID> out = new LinkedHashSet<>();
        out.addAll(jdbc.query("""
                SELECT DISTINCT sp.user_account_id FROM app.student_enrollment e
                  JOIN app.student_profile sp ON sp.tenant_id=e.tenant_id AND sp.student_profile_id=e.student_profile_id
                 WHERE e.tenant_id=? AND e.section_id=? AND e.outcome='IN_PROGRESS' AND sp.user_account_id IS NOT NULL
                """, (rs, i) -> rs.getObject(1, UUID.class), t, section));
        out.addAll(jdbc.query("""
                SELECT DISTINCT gp.user_account_id FROM app.student_enrollment e
                  JOIN app.student_guardian_link l ON l.tenant_id=e.tenant_id AND l.student_profile_id=e.student_profile_id
                   AND l.status='ACTIVE'
                  JOIN app.guardian_profile gp ON gp.tenant_id=l.tenant_id AND gp.guardian_profile_id=l.guardian_profile_id
                 WHERE e.tenant_id=? AND e.section_id=? AND e.outcome='IN_PROGRESS'
                """, (rs, i) -> rs.getObject(1, UUID.class), t, section));
        return new ArrayList<>(out);
    }

    /**
     * Students with an IN_PROGRESS enrolment in the given class / section / semester / programme / department of this
     * institution, plus their ACTIVE-linked parents. Same group match as the notice board's audience rule
     * ({@code NoticeAudienceFilter}). The column comes from a fixed map, never from user input.
     */
    List<UUID> studentsAndGuardiansOfGroup(UUID t, UUID institution, String kind, UUID audienceId) {
        String column = kind == null ? null : GROUP_COLUMN.get(kind);
        if (column == null || audienceId == null) return List.of();
        String groupJoins = """
                  JOIN app.section sec ON sec.tenant_id=se.tenant_id AND sec.institution_id=se.institution_id
                   AND sec.section_id=se.section_id
                  LEFT JOIN app.semester sem ON sem.tenant_id=sec.tenant_id AND sem.institution_id=sec.institution_id
                   AND sem.semester_id=sec.semester_id
                  LEFT JOIN app.program_year py ON py.tenant_id=sem.tenant_id AND py.institution_id=sem.institution_id
                   AND py.program_year_id=sem.program_year_id
                  LEFT JOIN app.program pr ON pr.tenant_id=py.tenant_id AND pr.institution_id=py.institution_id
                   AND pr.program_id=py.program_id
                """;
        String groupWhere = " WHERE se.tenant_id=? AND se.institution_id=? AND se.outcome='IN_PROGRESS' AND "
                + column + "=?\n";
        Set<UUID> out = new LinkedHashSet<>();
        out.addAll(jdbc.query("""
                SELECT DISTINCT sp.user_account_id FROM app.student_enrollment se
                  JOIN app.student_profile sp ON sp.tenant_id=se.tenant_id AND sp.student_profile_id=se.student_profile_id
                   AND sp.institution_id=se.institution_id
                """ + groupJoins + groupWhere + "   AND sp.user_account_id IS NOT NULL",
                (rs, i) -> rs.getObject(1, UUID.class), t, institution, audienceId));
        out.addAll(jdbc.query("""
                SELECT DISTINCT gp.user_account_id FROM app.student_enrollment se
                  JOIN app.student_profile sp ON sp.tenant_id=se.tenant_id AND sp.student_profile_id=se.student_profile_id
                   AND sp.institution_id=se.institution_id
                  JOIN app.student_guardian_link l ON l.tenant_id=se.tenant_id AND l.student_profile_id=se.student_profile_id
                   AND l.status='ACTIVE'
                  JOIN app.guardian_profile gp ON gp.tenant_id=l.tenant_id AND gp.guardian_profile_id=l.guardian_profile_id
                """ + groupJoins + groupWhere + "   AND gp.user_account_id IS NOT NULL",
                (rs, i) -> rs.getObject(1, UUID.class), t, institution, audienceId));
        return new ArrayList<>(out);
    }

    /** Staff with an ACTIVE assignment in the given department of this institution. */
    List<UUID> staffOfDepartment(UUID t, UUID institution, UUID department) {
        return jdbc.query("""
                SELECT DISTINCT st.user_account_id FROM app.staff_profile st
                  JOIN app.staff_assignment sa ON sa.tenant_id=st.tenant_id AND sa.staff_profile_id=st.staff_profile_id
                 WHERE st.tenant_id=? AND sa.institution_id=? AND sa.status='ACTIVE' AND sa.department_id=?
                   AND st.user_account_id IS NOT NULL
                """, (rs, i) -> rs.getObject(1, UUID.class), t, institution, department);
    }

    List<UUID> studentAndGuardians(UUID t, UUID studentProfile) {
        Set<UUID> out = new LinkedHashSet<>();
        out.addAll(jdbc.query("""
                SELECT user_account_id FROM app.student_profile
                 WHERE tenant_id=? AND student_profile_id=? AND user_account_id IS NOT NULL
                """, (rs, i) -> rs.getObject(1, UUID.class), t, studentProfile));
        out.addAll(jdbc.query("""
                SELECT gp.user_account_id FROM app.student_guardian_link l
                  JOIN app.guardian_profile gp ON gp.tenant_id=l.tenant_id AND gp.guardian_profile_id=l.guardian_profile_id
                 WHERE l.tenant_id=? AND l.student_profile_id=? AND l.status='ACTIVE'
                """, (rs, i) -> rs.getObject(1, UUID.class), t, studentProfile));
        return new ArrayList<>(out);
    }

    private static List<UUID> concat(List<UUID> a, List<UUID> b) {
        List<UUID> out = new ArrayList<>(a);
        out.addAll(b);
        return out;
    }

    private static List<UUID> cap(Set<UUID> users) {
        List<UUID> list = new ArrayList<>(users);
        return list.size() > MAX_RECIPIENTS ? list.subList(0, MAX_RECIPIENTS) : list;
    }
}
