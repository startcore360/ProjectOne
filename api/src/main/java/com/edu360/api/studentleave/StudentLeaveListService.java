package com.edu360.api.studentleave;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.exception.BusinessRuleViolationException;
import com.edu360.api.exception.UnauthorizedException;
import com.edu360.api.rbac.PermissionEvaluatorService;
import com.edu360.api.rbac.RbacPrincipal;
import com.edu360.api.rbac.RbacTarget;
import com.edu360.api.rbac.ScopeType;
import com.edu360.api.rbac.UserRoleAssignment;
import com.edu360.api.student.TeacherSectionAccess;

/**
 * WHAT: the student leave list for staff (STUDENT_LEAVE_VIEW, UD-54).
 *
 * HOW: the caller's active role sets how far they see: whole tenant, one institution or one department; a teacher
 * role sees only the classes and subject groups they teach. Everyone sees who, when and the status. The reason and
 * the medical paper are returned only when {@link StudentLeavePaperAccess} lets this person open the paper.
 */
@Service
public class StudentLeaveListService {
    static final int MAX_PAGE_SIZE = 100;
    private static final Set<String> STATUSES = Set.of("PENDING", "APPROVED", "REJECTED", "CANCELLED", "BLOCKED");

    /** detailsVisible = false: reason and paper are left out on purpose; "null" alone would look like "none given". */
    public record Row(UUID leaveRequestId, String studentName, String studentCode, String sectionLabel,
            String institutionName, LocalDate fromDate, LocalDate toDate, String unit, BigDecimal days, String status,
            boolean detailsVisible, String reason, UUID documentFileId) {}

    public record Page(List<Row> items, long totalCount, int page, int pageSize) {}

    public record Filter(UUID institutionId, String status, LocalDate from, LocalDate to, String search,
            Integer page, Integer pageSize) {}

    private record Found(Row row, StudentLeavePaperAccess.Paper paper, UUID fileId) {}

    private final JdbcTemplate jdbc;
    private final PermissionEvaluatorService permissions;
    private final TeacherSectionAccess teachers;
    private final StudentLeavePaperAccess papers;

    public StudentLeaveListService(JdbcTemplate jdbc, PermissionEvaluatorService permissions,
            TeacherSectionAccess teachers, StudentLeavePaperAccess papers) {
        this.jdbc = Objects.requireNonNull(jdbc);
        this.permissions = Objects.requireNonNull(permissions);
        this.teachers = Objects.requireNonNull(teachers);
        this.papers = Objects.requireNonNull(papers);
    }

    @Transactional(readOnly = true)
    public Page list(UUID tenantId, TenantPrincipal principal, Filter filter) {
        UUID userId = principal.userAccountId();
        RbacPrincipal caller = new RbacPrincipal(tenantId, userId);
        UserRoleAssignment active = permissions.activeAssignment(caller)
                .orElseThrow(() -> new UnauthorizedException("Choose your role before opening student leave."));
        UUID institutionId = filter.institutionId() != null ? filter.institutionId() : active.getInstitutionId();
        UUID departmentId = active.getScopeType() == ScopeType.DEPARTMENT ? active.getDepartmentId() : null;
        permissions.authorize(caller, StudentLeavePaperAccess.VIEW_ACTION,
                permissions.targetScope(caller, institutionId, departmentId), RbacTarget.NONE);

        int page = filter.page() == null ? 1 : filter.page();
        int size = filter.pageSize() == null ? 25 : filter.pageSize();
        if (page < 1 || page > 100_000 || size < 1 || size > MAX_PAGE_SIZE) {
            throw new BusinessRuleViolationException("INVALID_QUERY", "Choose a page from 1 and at most 100 rows per page.");
        }
        if (filter.from() != null && filter.to() != null && filter.to().isBefore(filter.from())) {
            throw new BusinessRuleViolationException("INVALID_LEAVE_DATES", "The \"to\" date cannot be before the \"from\" date.", "to");
        }
        String status = filter.status() == null || filter.status().isBlank() ? null
                : filter.status().trim().toUpperCase(Locale.ROOT);
        if (status != null && !STATUSES.contains(status)) {
            throw new BusinessRuleViolationException("INVALID_QUERY", "Choose a leave status from the list.", "status");
        }

        List<Object> args = new ArrayList<>();
        StringBuilder where = new StringBuilder(" WHERE lr.tenant_id=? AND lr.status<>'DRAFT'");
        args.add(tenantId);
        if (institutionId != null) {
            where.append(" AND lr.institution_id=?");
            args.add(institutionId);
        }
        if (active.getScopeType() == ScopeType.DEPARTMENT) {
            // A department role without a department sees nothing: "= NULL" never matches.
            where.append(" AND pr.department_id=?::uuid");
            args.add(departmentId);
        }
        if (teachers.isRestricted()) {
            where.append("""
                     AND (e.section_id = ANY (?::uuid[]) OR EXISTS (
                       SELECT 1 FROM app.subject_group_member gm WHERE gm.tenant_id=e.tenant_id
                          AND gm.enrollment_id=e.enrollment_id AND gm.subject_group_id = ANY (?::uuid[])))
                    """);
            args.add(arrayOf(teachers.listableSections(tenantId, userId)));
            args.add(arrayOf(teachers.teachingGroups(tenantId, userId)));
        }
        if (status != null) {
            where.append(" AND lr.status=?");
            args.add(status);
        }
        if (filter.from() != null) {
            where.append(" AND lr.end_date>=?");
            args.add(filter.from());
        }
        if (filter.to() != null) {
            where.append(" AND lr.start_date<=?");
            args.add(filter.to());
        }
        String search = filter.search() == null ? "" : filter.search().trim();
        if (search.length() > 100) search = search.substring(0, 100);
        if (!search.isEmpty()) {
            String like = "%" + search.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
            where.append(" AND (sp.full_name ILIKE ? OR sp.student_code ILIKE ? OR ")
                    .append(StudentLeaveService.SECTION_LABEL).append(" ILIKE ?)");
            args.add(like);
            args.add(like);
            args.add(like);
        }

        String from = """
                  FROM app.leave_request lr
                  JOIN app.student_enrollment e ON e.tenant_id=lr.tenant_id AND e.enrollment_id=lr.for_enrollment_id
                  JOIN app.student_profile sp ON sp.tenant_id=e.tenant_id AND sp.student_profile_id=e.student_profile_id
                  LEFT JOIN app.institution i ON i.tenant_id=lr.tenant_id AND i.institution_id=lr.institution_id
                """ + StudentLeaveService.SECTION_JOINS + where;
        Long total = jdbc.queryForObject("SELECT count(*) " + from, Long.class, args.toArray());
        args.add(size);
        args.add((long) (page - 1) * size);
        List<Found> found = jdbc.query("SELECT lr.leave_request_id,lr.institution_id,lr.requested_by_user_id,"
                + "lr.approval_request_id,lr.document_file_id,lr.reason,lr.start_date,lr.end_date,lr.unit,lr.days_counted,"
                + "lr.status,sp.full_name,sp.student_code,i.institution_name," + StudentLeaveService.SECTION_LABEL
                + " AS section_label " + from + " ORDER BY lr.start_date DESC,sp.full_name,lr.leave_request_id LIMIT ? OFFSET ?",
                (rs, n) -> new Found(new Row(rs.getObject("leave_request_id", UUID.class), rs.getString("full_name"),
                        rs.getString("student_code"), rs.getString("section_label"), rs.getString("institution_name"),
                        rs.getDate("start_date").toLocalDate(), rs.getDate("end_date").toLocalDate(), rs.getString("unit"),
                        rs.getBigDecimal("days_counted"), rs.getString("status"), false, rs.getString("reason"), null),
                        new StudentLeavePaperAccess.Paper(rs.getObject("leave_request_id", UUID.class),
                                rs.getObject("institution_id", UUID.class), rs.getObject("requested_by_user_id", UUID.class),
                                rs.getObject("approval_request_id", UUID.class)),
                        rs.getObject("document_file_id", UUID.class)),
                args.toArray());
        List<Row> rows = found.stream().map(f -> withDetails(f, papers.mayOpen(tenantId, userId, f.paper()))).toList();
        return new Page(rows, total == null ? 0 : total, page, size);
    }

    private static Row withDetails(Found f, boolean visible) {
        Row r = f.row();
        return new Row(r.leaveRequestId(), r.studentName(), r.studentCode(), r.sectionLabel(), r.institutionName(),
                r.fromDate(), r.toDate(), r.unit(), r.days(), r.status(), visible,
                visible ? r.reason() : null, visible ? f.fileId() : null);
    }

    /** A Postgres array literal; the ids are UUIDs, so nothing needs escaping. */
    private static String arrayOf(Set<UUID> ids) {
        return "{" + String.join(",", ids.stream().map(UUID::toString).toList()) + "}";
    }
}
