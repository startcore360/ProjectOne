package com.edu360.api.academic.service;

import com.edu360.api.attendance.SubstitutePlanningAttendanceReadPort;
import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.institution.dto.AcademicSessionResponse;
import com.edu360.api.exception.BusinessRuleViolationException;
import com.edu360.api.exception.ResourceNotFoundException;
import com.edu360.api.exception.UnauthorizedException;
import com.edu360.api.rbac.PermissionEvaluatorService;
import com.edu360.api.rbac.RbacPrincipal;
import com.edu360.api.rbac.RbacScope;
import com.edu360.api.rbac.RbacTarget;
import com.edu360.api.rbac.UserRoleAssignment;
import com.edu360.api.selfservice.StaffLeaveReadPort;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.sql.Array;
import java.sql.Date;
import java.time.Duration;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class TimetableGenerationService {
    public record RequirementInput(UUID institutionId, UUID academicSessionId, UUID subjectAllocationId,
            int periodsPerWeek, Integer maxPerDay, boolean needsDoublePeriod,
            String preferredPartOfDay, String requiredRoomKind) {}
    public record UnavailablePeriod(int dayOfWeek, int periodNo) {}
    public record AvailabilityInput(UUID institutionId, UUID academicSessionId, UUID staffProfileId,
            List<Integer> workingDays, List<UnavailablePeriod> unavailableSlots,
            int maxPeriodsPerDay, int maxPeriodsPerWeek) {}
    public record PinInput(UUID institutionId, UUID academicSessionId, UUID sectionId, UUID subjectGroupId,
            UUID subjectAllocationId, UUID roomId, int dayOfWeek, int periodNo, String label) {}
    public record GenerateInput(UUID institutionId, UUID academicSessionId, LocalDate validFrom,
            LocalDate validTo, long seed, String scopeType, UUID scopeId) {}

    private record AllocationData(UUID allocationId, UUID sectionId, UUID subjectGroupId,
            UUID staffProfileId, UUID staffUserId, String teacherName, UUID subjectId,
            String subjectName, UUID classId, UUID semesterId, UUID departmentId) {}
    private record PeriodData(Set<Integer> workingDays, List<TimetableConstraintSolver.Cell> cells) {}
    private record AvailabilityData(Set<Integer> workingDays, Set<String> unavailable,
            int maxPerDay, int maxPerWeek) {}
    private record Scope(String type, UUID sectionId, UUID teacherId) {}

    private final JdbcTemplate jdbc;
    private final PermissionEvaluatorService permissions;
    private final StaffLeaveReadPort leaveReadPort;
    private final SubstitutePlanningAttendanceReadPort attendanceReadPort;
    private final ObjectMapper mapper;
    private final TimetableConstraintSolver solver = new TimetableConstraintSolver();
    private final TimetableFeasibilityService feasibility = new TimetableFeasibilityService();

    public TimetableGenerationService(JdbcTemplate jdbc, PermissionEvaluatorService permissions,
            StaffLeaveReadPort leaveReadPort, SubstitutePlanningAttendanceReadPort attendanceReadPort,
            ObjectMapper mapper) {
        this.jdbc = jdbc;
        this.permissions = permissions;
        this.leaveReadPort = leaveReadPort;
        this.attendanceReadPort = attendanceReadPort;
        this.mapper = mapper;
    }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> requirements(UUID tenantId, TenantPrincipal actor,
            UUID institutionId, UUID academicSessionId) {
        UUID department = activeDepartment(tenantId, actor);
        authorize(tenantId, actor, institutionId, "TIMETABLE_BUILD", department);
        List<Map<String, Object>> rows = jdbc.queryForList("""
            SELECT r.requirement_id,r.subject_allocation_id,r.periods_per_week,r.max_per_day,
                   r.needs_double_period,r.preferred_part_of_day,r.required_room_kind,
                   sub.subject_name,sp.full_name AS teacher_name,sec.section_name,sg.group_name
              FROM app.subject_weekly_requirement r
              JOIN app.subject_allocation sa ON sa.tenant_id=r.tenant_id AND sa.institution_id=r.institution_id
               AND sa.subject_allocation_id=r.subject_allocation_id
              JOIN app.course_offering co ON co.tenant_id=sa.tenant_id AND co.institution_id=sa.institution_id
               AND co.course_offering_id=sa.course_offering_id
              JOIN app.subject sub ON sub.tenant_id=co.tenant_id AND sub.subject_id=co.subject_id
              JOIN app.staff_assignment st ON st.tenant_id=sa.tenant_id AND st.staff_assignment_id=sa.staff_assignment_id
              JOIN app.staff_profile sp ON sp.tenant_id=st.tenant_id AND sp.staff_profile_id=st.staff_profile_id
              LEFT JOIN app.section sec ON sec.tenant_id=sa.tenant_id AND sec.institution_id=sa.institution_id AND sec.section_id=sa.section_id
              LEFT JOIN app.subject_group sg ON sg.tenant_id=sa.tenant_id AND sg.institution_id=sa.institution_id AND sg.subject_group_id=sa.subject_group_id
             WHERE r.tenant_id=? AND r.institution_id=? AND r.academic_session_id=?
               AND sa.status='ACTIVE' AND st.status='ACTIVE' AND sp.employment_status='ACTIVE'
             ORDER BY sub.subject_name,COALESCE(sec.section_name,sg.group_name)
            """, tenantId, institutionId, academicSessionId);
        return department == null ? rows : rows.stream().filter(row ->
                department.equals(allocationDepartment(tenantId, institutionId,
                        (UUID) row.get("subject_allocation_id"), academicSessionId))).toList();
    }

    @Transactional
    public Map<String, Object> saveRequirement(UUID tenantId, TenantPrincipal actor, RequirementInput input) {
        // 0 = this teacher keeps the subject but gets no timetable periods (146): the subject's other teacher(s) teach it.
        if (input.periodsPerWeek() < 0 || input.periodsPerWeek() > 40
                || (input.maxPerDay() != null && (input.maxPerDay() < 1 || input.maxPerDay() > 20))) {
            throw rule("TIMETABLE_REQUIREMENT_INVALID", "Enter a weekly requirement between 0 and 40 periods and a valid daily maximum.");
        }
        String part = input.preferredPartOfDay() == null ? "ANY" : input.preferredPartOfDay().trim().toUpperCase();
        String roomKind = input.requiredRoomKind() == null || input.requiredRoomKind().isBlank()
                ? null : input.requiredRoomKind().trim().toUpperCase();
        if (!Set.of("ANY", "MORNING", "AFTERNOON").contains(part)
                || (roomKind != null && !Set.of("CLASSROOM", "LAB", "GROUND", "HALL", "OTHER").contains(roomKind))) {
            throw rule("TIMETABLE_REQUIREMENT_INVALID", "Choose a valid preferred part of day and room type.");
        }
        UUID departmentId = allocationDepartment(tenantId, input.institutionId(), input.subjectAllocationId(), input.academicSessionId());
        authorize(tenantId, actor, input.institutionId(), "TIMETABLE_BUILD", departmentId);
        int changed = jdbc.update("""
            INSERT INTO app.subject_weekly_requirement
             (tenant_id,requirement_id,institution_id,academic_session_id,subject_allocation_id,
              periods_per_week,max_per_day,needs_double_period,preferred_part_of_day,required_room_kind,created_by,updated_by)
            SELECT ?,?,?,?,?,?,?,?,?,?,?,?
             WHERE EXISTS(SELECT 1 FROM app.subject_allocation sa
               JOIN app.course_offering co ON co.tenant_id=sa.tenant_id AND co.institution_id=sa.institution_id
                AND co.course_offering_id=sa.course_offering_id
               JOIN app.staff_assignment st ON st.tenant_id=sa.tenant_id AND st.staff_assignment_id=sa.staff_assignment_id
               JOIN app.staff_profile sp ON sp.tenant_id=st.tenant_id AND sp.staff_profile_id=st.staff_profile_id
               JOIN app.academic_session ac ON ac.tenant_id=co.tenant_id AND ac.academic_session_id=co.academic_session_id
               WHERE sa.tenant_id=? AND sa.institution_id=? AND sa.subject_allocation_id=?
                AND sa.status='ACTIVE' AND st.status='ACTIVE' AND sp.employment_status='ACTIVE'
                AND co.academic_session_id=? AND st.effective_from<=ac.end_date
                AND (st.effective_to IS NULL OR st.effective_to>=ac.start_date))
            ON CONFLICT(tenant_id,institution_id,subject_allocation_id) DO UPDATE SET
             academic_session_id=EXCLUDED.academic_session_id,periods_per_week=EXCLUDED.periods_per_week,
             max_per_day=EXCLUDED.max_per_day,needs_double_period=EXCLUDED.needs_double_period,
             preferred_part_of_day=EXCLUDED.preferred_part_of_day,required_room_kind=EXCLUDED.required_room_kind,
             updated_by=EXCLUDED.updated_by,updated_at=now()
            """, tenantId, UUID.randomUUID(), input.institutionId(), input.academicSessionId(),
                input.subjectAllocationId(), input.periodsPerWeek(), input.maxPerDay(), input.needsDoublePeriod(),
                part, roomKind, actor.userAccountId(), actor.userAccountId(), tenantId, input.institutionId(),
                input.subjectAllocationId(), input.academicSessionId());
        if (changed == 0) throw new ResourceNotFoundException("The active subject and teacher allocation was not found for this academic session. Refresh allocations and try again.");
        return jdbc.queryForMap("""
            SELECT requirement_id,subject_allocation_id,periods_per_week,max_per_day,needs_double_period,
                   preferred_part_of_day,required_room_kind
              FROM app.subject_weekly_requirement
             WHERE tenant_id=? AND institution_id=? AND subject_allocation_id=?
            """, tenantId, input.institutionId(), input.subjectAllocationId());
    }

    /** One teacher's weekly periods in the bulk save ("Weekly periods" grid). */
    public record BulkRequirementItem(UUID subjectAllocationId, int periodsPerWeek, Integer maxPerDay,
            boolean needsDoublePeriod, String preferredPartOfDay, String requiredRoomKind) {}

    /** Most teacher rows one bulk save may carry. */
    public static final int MAX_BULK_REQUIREMENTS = 2000;

    /**
     * WHAT: every active subject + teacher allocation of the year, with its class, section and any saved weekly periods.
     * HOW: one row per allocation (a subject with 3 teachers in a section gives 3 rows); the screen groups them into a
     * grid of sections × subjects. Rows with no requirement have null periods.
     * WHY: the old form listed every allocation in one dropdown, which is unusable for a whole school.
     */
    @Transactional(readOnly = true)
    public List<Map<String, Object>> requirementGrid(UUID tenantId, TenantPrincipal actor,
            UUID institutionId, UUID academicSessionId) {
        UUID department = activeDepartment(tenantId, actor);
        authorize(tenantId, actor, institutionId, "TIMETABLE_BUILD", department);
        Map<String, Object> session = jdbc.queryForMap("""
            SELECT start_date,end_date,session_label FROM app.academic_session
             WHERE tenant_id=? AND academic_session_id=? AND (institution_id IS NULL OR institution_id=?)
            """, tenantId, academicSessionId, institutionId);
        LocalDate sessionStart = LocalDate.parse(session.get("start_date").toString());
        LocalDate sessionEnd = LocalDate.parse(session.get("end_date").toString());
        List<Map<String, Object>> rows = jdbc.queryForList("""
            SELECT sa.subject_allocation_id,sa.section_id,sa.subject_group_id,co.semester_id,
                   sc.class_id,sc.class_name,sc.display_order AS class_order,
                   COALESCE(sec.section_name,sg.group_name,'Teaching group') AS section_name,
                   sub.subject_id,sub.subject_name,sp.full_name AS teacher_name,
                   r.periods_per_week,r.max_per_day,COALESCE(r.needs_double_period,false) AS needs_double_period,
                   COALESCE(r.preferred_part_of_day,'ANY') AS preferred_part_of_day,r.required_room_kind
              FROM app.subject_allocation sa
              JOIN app.course_offering co ON co.tenant_id=sa.tenant_id AND co.institution_id=sa.institution_id
               AND co.course_offering_id=sa.course_offering_id
              JOIN app.subject sub ON sub.tenant_id=co.tenant_id AND sub.institution_id=co.institution_id
               AND sub.subject_id=co.subject_id
              JOIN app.staff_assignment st ON st.tenant_id=sa.tenant_id AND st.staff_assignment_id=sa.staff_assignment_id
              JOIN app.staff_profile sp ON sp.tenant_id=st.tenant_id AND sp.staff_profile_id=st.staff_profile_id
              LEFT JOIN app.section sec ON sec.tenant_id=sa.tenant_id AND sec.institution_id=sa.institution_id AND sec.section_id=sa.section_id
              LEFT JOIN app.school_class sc ON sc.tenant_id=sec.tenant_id AND sc.class_id=sec.class_id
              LEFT JOIN app.subject_group sg ON sg.tenant_id=sa.tenant_id AND sg.institution_id=sa.institution_id AND sg.subject_group_id=sa.subject_group_id
              LEFT JOIN app.semester sem ON sem.tenant_id=co.tenant_id AND sem.institution_id=co.institution_id AND sem.semester_id=co.semester_id
              LEFT JOIN app.program_year py ON py.tenant_id=sem.tenant_id AND py.institution_id=sem.institution_id AND py.program_year_id=sem.program_year_id
              LEFT JOIN app.program pr ON pr.tenant_id=py.tenant_id AND pr.institution_id=py.institution_id AND pr.program_id=py.program_id
              LEFT JOIN app.subject_weekly_requirement r ON r.tenant_id=sa.tenant_id AND r.institution_id=sa.institution_id
               AND r.subject_allocation_id=sa.subject_allocation_id AND r.academic_session_id=co.academic_session_id
             WHERE sa.tenant_id=? AND sa.institution_id=? AND co.academic_session_id=?
               AND sa.status='ACTIVE' AND st.status='ACTIVE' AND sp.employment_status='ACTIVE'
               AND sub.status='ACTIVE' AND st.effective_from<=? AND (st.effective_to IS NULL OR st.effective_to>=?)
               AND (sec.section_id IS NULL OR sec.status='ACTIVE')
               AND (sg.subject_group_id IS NULL OR sg.status='ACTIVE')
               AND (?::uuid IS NULL OR pr.department_id=?)
             ORDER BY sc.display_order NULLS LAST,sc.class_name,section_name,sub.subject_name,sp.full_name,sa.subject_allocation_id
            """, tenantId, institutionId, academicSessionId, sessionEnd, sessionStart, department, department);
        // periods_in_week: the teaching periods a section has in a week, counted exactly as the generator counts them
        // (its bell schedule's working days × teaching periods, half days cut short). The grid shows "Z left" from it.
        // Null when the class has no bell schedule yet. One lookup per class (or semester), not per row.
        Map<String, Integer> capacity = new HashMap<>();
        for (Map<String, Object> row : rows) {
            UUID classId = (UUID) row.get("class_id");
            UUID semesterId = (UUID) row.get("semester_id");
            String key = classId != null ? "c" + classId : semesterId != null ? "s" + semesterId : null;
            Integer periods = null;
            if (key != null) {
                int n = capacity.computeIfAbsent(key, ignored -> periodData(tenantId, institutionId, academicSessionId,
                        new AllocationData(null, null, null, null, null, null, null, null, classId, semesterId, null))
                        .cells().size());
                periods = n == 0 ? null : n;
            }
            row.put("periods_in_week", periods);
        }
        return rows;
    }

    /**
     * WHAT: save the weekly periods of many teachers at once ("Save all" on the grid).
     * HOW: each row goes through saveRequirement (same checks and permission), all in one transaction: one bad row
     * saves nothing. 0 periods leaves that teacher out of the timetable (146).
     * WHY: one call per teacher was slow and could stop half way.
     */
    @Transactional
    public List<Map<String, Object>> saveRequirements(UUID tenantId, TenantPrincipal actor, UUID institutionId,
            UUID academicSessionId, List<BulkRequirementItem> items) {
        if (items == null || items.isEmpty()) throw rule("TIMETABLE_REQUIREMENT_INVALID", "There are no weekly periods to save.");
        if (items.size() > MAX_BULK_REQUIREMENTS)
            throw rule("TIMETABLE_REQUIREMENT_INVALID", "Save at most " + MAX_BULK_REQUIREMENTS + " teacher rows at a time.");
        Set<UUID> seen = new HashSet<>();
        for (BulkRequirementItem item : items) {
            if (item == null || item.subjectAllocationId() == null || !seen.add(item.subjectAllocationId()))
                throw rule("TIMETABLE_REQUIREMENT_INVALID", "Each teacher may appear only once in the weekly periods being saved.");
        }
        List<Map<String, Object>> saved = new ArrayList<>();
        for (BulkRequirementItem item : items) {
            saved.add(saveRequirement(tenantId, actor, new RequirementInput(institutionId, academicSessionId,
                    item.subjectAllocationId(), item.periodsPerWeek(), item.maxPerDay(), item.needsDoublePeriod(),
                    item.preferredPartOfDay(), item.requiredRoomKind())));
        }
        return saved;
    }

    @Transactional(readOnly = true)
    public List<AcademicSessionResponse> sessionsForTimetable(UUID tenantId, TenantPrincipal actor,
            UUID institutionId) {
        UUID department = activeDepartment(tenantId, actor);
        authorize(tenantId, actor, institutionId, "TIMETABLE_BUILD", department);
        return jdbc.query("""
            SELECT academic_session_id,tenant_id,institution_id,session_label,start_date,end_date,
                   academic_year,status,row_version,is_current
              FROM app.academic_session
             WHERE tenant_id=? AND (institution_id=? OR institution_id IS NULL)
             ORDER BY academic_year DESC,start_date DESC
            """, (rs, n) -> new AcademicSessionResponse(
                rs.getObject("academic_session_id", UUID.class),
                rs.getObject("tenant_id", UUID.class),
                rs.getObject("institution_id", UUID.class),
                rs.getString("session_label"),
                rs.getDate("start_date").toLocalDate(),
                rs.getDate("end_date").toLocalDate(),
                rs.getInt("academic_year"),
                rs.getString("status"),
                rs.getInt("row_version"),
                rs.getBoolean("is_current")),
            tenantId, institutionId);
    }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> activeAllocationsForGeneration(UUID tenantId, TenantPrincipal actor,
            UUID institutionId, UUID academicSessionId) {
        UUID department = activeDepartment(tenantId, actor);
        authorize(tenantId, actor, institutionId, "TIMETABLE_BUILD", department);
        Map<String, Object> session = jdbc.queryForMap("""
            SELECT start_date,end_date FROM app.academic_session
             WHERE tenant_id=? AND academic_session_id=? AND (institution_id IS NULL OR institution_id=?)
            """, tenantId, academicSessionId, institutionId);
        LocalDate sessionStart = LocalDate.parse(session.get("start_date").toString());
        LocalDate sessionEnd = LocalDate.parse(session.get("end_date").toString());
        List<Map<String, Object>> rows = jdbc.queryForList("""
            SELECT sa.subject_allocation_id,sa.section_id,sa.subject_group_id,sub.subject_name,
                   sec.section_name,sg.group_name,COALESCE(sec.section_name,sg.group_name,'Teaching group') AS target_name,
                   sp.full_name AS teacher_name,st.designation
              FROM app.subject_allocation sa
              JOIN app.course_offering co ON co.tenant_id=sa.tenant_id AND co.institution_id=sa.institution_id
               AND co.course_offering_id=sa.course_offering_id
              JOIN app.subject sub ON sub.tenant_id=co.tenant_id AND sub.institution_id=co.institution_id
               AND sub.subject_id=co.subject_id
              JOIN app.staff_assignment st ON st.tenant_id=sa.tenant_id AND st.staff_assignment_id=sa.staff_assignment_id
              JOIN app.staff_profile sp ON sp.tenant_id=st.tenant_id AND sp.staff_profile_id=st.staff_profile_id
              LEFT JOIN app.section sec ON sec.tenant_id=sa.tenant_id AND sec.institution_id=sa.institution_id AND sec.section_id=sa.section_id
              LEFT JOIN app.subject_group sg ON sg.tenant_id=sa.tenant_id AND sg.institution_id=sa.institution_id AND sg.subject_group_id=sa.subject_group_id
              LEFT JOIN app.semester sem ON sem.tenant_id=co.tenant_id AND sem.institution_id=co.institution_id AND sem.semester_id=co.semester_id
              LEFT JOIN app.program_year py ON py.tenant_id=sem.tenant_id AND py.institution_id=sem.institution_id AND py.program_year_id=sem.program_year_id
              LEFT JOIN app.program pr ON pr.tenant_id=py.tenant_id AND pr.institution_id=py.institution_id AND pr.program_id=py.program_id
             WHERE sa.tenant_id=? AND sa.institution_id=? AND co.academic_session_id=?
               AND sa.status='ACTIVE' AND st.status='ACTIVE' AND sp.employment_status='ACTIVE'
               AND sub.status='ACTIVE' AND st.effective_from<=? AND (st.effective_to IS NULL OR st.effective_to>=?)
               AND (sec.section_id IS NULL OR sec.status='ACTIVE')
               AND (sg.subject_group_id IS NULL OR sg.status='ACTIVE')
               AND (?::uuid IS NULL OR pr.department_id=?)
             ORDER BY sub.subject_name,target_name,sp.full_name,sa.subject_allocation_id
            """, tenantId, institutionId, academicSessionId, sessionEnd, sessionStart, department, department);
        List<Map<String, Object>> result = new ArrayList<>();
        for (Map<String, Object> row : rows) {
            Map<String, Object> item = new LinkedHashMap<>();
            UUID allocationId = (UUID) row.get("subject_allocation_id");
            UUID sectionId = (UUID) row.get("section_id");
            UUID groupId = (UUID) row.get("subject_group_id");
            item.put("subjectAllocationId", allocationId);
            item.put("sectionId", sectionId);
            item.put("subjectGroupId", groupId);
            item.put("sectionName", row.get("section_name"));
            item.put("groupName", row.get("group_name"));
            item.put("status", "ACTIVE");
            item.put("label", row.get("subject_name") + " · " + row.get("target_name") + " · " + row.get("teacher_name"));
            result.add(item);
        }
        return result;
    }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> teacherAvailability(UUID tenantId, TenantPrincipal actor,
            UUID institutionId, UUID academicSessionId) {
        UUID department = activeDepartment(tenantId, actor);
        authorize(tenantId, actor, institutionId, "TIMETABLE_BUILD", department);
        List<Map<String, Object>> rows = jdbc.query("""
            SELECT a.teacher_availability_id,a.staff_profile_id,sp.full_name,a.working_days,
                   a.unavailable_slots::text AS unavailable_slots,a.max_periods_per_day,a.max_periods_per_week
              FROM app.teacher_availability a
              JOIN app.staff_profile sp ON sp.tenant_id=a.tenant_id AND sp.staff_profile_id=a.staff_profile_id
             WHERE a.tenant_id=? AND a.institution_id=? AND a.academic_session_id=?
             ORDER BY sp.full_name
            """, (rs, n) -> {
                Map<String, Object> row = new LinkedHashMap<>();
                row.put("teacher_availability_id", rs.getObject("teacher_availability_id", UUID.class));
                row.put("staff_profile_id", rs.getObject("staff_profile_id", UUID.class));
                row.put("full_name", rs.getString("full_name"));
                row.put("working_days", readSmallIntSet(rs.getArray("working_days")).stream().sorted().toList());
                try {
                    row.put("unavailable_slots", mapper.readValue(rs.getString("unavailable_slots"),
                            new TypeReference<List<UnavailablePeriod>>() {}));
                } catch (Exception ex) {
                    throw new IllegalStateException("Saved teacher availability could not be read.", ex);
                }
                row.put("max_periods_per_day", rs.getInt("max_periods_per_day"));
                row.put("max_periods_per_week", rs.getInt("max_periods_per_week"));
                return row;
            }, tenantId, institutionId, academicSessionId);
        return department == null ? rows : rows.stream().filter(row ->
                department.equals(teacherDepartment(tenantId, institutionId, (UUID) row.get("staff_profile_id")))).toList();
    }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> teachers(UUID tenantId, TenantPrincipal actor,
            UUID institutionId, UUID academicSessionId) {
        UUID department = activeDepartment(tenantId, actor);
        authorize(tenantId, actor, institutionId, "TIMETABLE_BUILD", department);
        List<Map<String, Object>> rows = jdbc.queryForList("""
            SELECT staff_profile_id,full_name,staff_assignment_id,designation,department_id FROM (
             SELECT DISTINCT ON (sp.staff_profile_id) sp.staff_profile_id,sp.full_name,st.staff_assignment_id,st.designation,st.department_id
              FROM app.subject_allocation sa
              JOIN app.course_offering co ON co.tenant_id=sa.tenant_id AND co.institution_id=sa.institution_id
               AND co.course_offering_id=sa.course_offering_id
              JOIN app.staff_assignment st ON st.tenant_id=sa.tenant_id AND st.staff_assignment_id=sa.staff_assignment_id
              JOIN app.staff_profile sp ON sp.tenant_id=st.tenant_id AND sp.staff_profile_id=st.staff_profile_id
               JOIN app.academic_session ac ON ac.tenant_id=co.tenant_id AND ac.academic_session_id=co.academic_session_id
              LEFT JOIN app.semester sem ON sem.tenant_id=co.tenant_id AND sem.institution_id=co.institution_id AND sem.semester_id=co.semester_id
              LEFT JOIN app.program_year py ON py.tenant_id=sem.tenant_id AND py.institution_id=sem.institution_id AND py.program_year_id=sem.program_year_id
              LEFT JOIN app.program pr ON pr.tenant_id=py.tenant_id AND pr.institution_id=py.institution_id AND pr.program_id=py.program_id
             WHERE sa.tenant_id=? AND sa.institution_id=? AND co.academic_session_id=?
               AND sa.status='ACTIVE' AND st.status='ACTIVE' AND sp.employment_status='ACTIVE'
               AND st.effective_from<=ac.end_date AND (st.effective_to IS NULL OR st.effective_to>=ac.start_date)
                AND (?::uuid IS NULL OR pr.department_id=?)
             ORDER BY sp.staff_profile_id,st.effective_from DESC,st.staff_assignment_id
            ) assigned_teachers ORDER BY full_name
            """, tenantId, institutionId, academicSessionId, department, department);
        return rows;
    }

    /**
     * Every teacher of this session with their availability worked out for them: the institution's weekly-off
     * days, approved leave in the next 60 days, and the periods they already teach each day. Anything an admin
     * saved by hand (working days, blocked periods, limits) wins and is marked as saved. Nothing is written.
     */
    @Transactional(readOnly = true)
    public List<Map<String, Object>> teacherAvailabilityOverview(UUID tenantId, TenantPrincipal actor,
            UUID institutionId, UUID academicSessionId) {
        List<Map<String, Object>> teacherRows = teachers(tenantId, actor, institutionId, academicSessionId);
        Map<UUID, Map<String, Object>> saved = new HashMap<>();
        for (Map<String, Object> row : teacherAvailability(tenantId, actor, institutionId, academicSessionId)) {
            saved.put((UUID) row.get("staff_profile_id"), row);
        }
        Set<Integer> offDays = new java.util.TreeSet<>();
        jdbc.query("""
            SELECT DISTINCT day_of_week FROM app.weekly_off_rule
             WHERE day_type='OFF' AND tenant_id=? AND institution_id=? AND occurrence='ALL'
               AND effective_from<=current_date AND (effective_to IS NULL OR effective_to>=current_date)
            """, rs -> { offDays.add(rs.getInt(1)); }, tenantId, institutionId);
        Map<UUID, List<Map<String, Object>>> leave = new HashMap<>();
        jdbc.query("""
            SELECT for_staff_profile_id,start_date,end_date FROM app.leave_request
             WHERE tenant_id=? AND institution_id=? AND status='APPROVED' AND for_staff_profile_id IS NOT NULL
               AND end_date>=current_date AND start_date<=current_date+60
             ORDER BY start_date
            """, rs -> {
                Map<String, Object> range = new LinkedHashMap<>();
                range.put("from", rs.getDate("start_date").toLocalDate().toString());
                range.put("to", rs.getDate("end_date").toLocalDate().toString());
                leave.computeIfAbsent(rs.getObject("for_staff_profile_id", UUID.class), k -> new ArrayList<>()).add(range);
            }, tenantId, institutionId);
        Map<UUID, Map<Integer, Integer>> load = new HashMap<>();
        jdbc.query("""
            SELECT st.staff_profile_id,ts.day_of_week,count(*) AS periods
              FROM app.timetable_slot ts
              JOIN app.subject_allocation sa ON sa.tenant_id=ts.tenant_id AND sa.subject_allocation_id=ts.subject_allocation_id
              JOIN app.staff_assignment st ON st.tenant_id=sa.tenant_id AND st.staff_assignment_id=sa.staff_assignment_id
             WHERE ts.tenant_id=? AND ts.institution_id=? AND ts.academic_session_id=? AND ts.status='PUBLISHED'
             GROUP BY st.staff_profile_id,ts.day_of_week
            """, rs -> {
                load.computeIfAbsent(rs.getObject("staff_profile_id", UUID.class), k -> new HashMap<>())
                    .put(rs.getInt("day_of_week"), rs.getInt("periods"));
            }, tenantId, institutionId, academicSessionId);
        List<Integer> automaticDays = defaultWorkingDays(offDays);
        List<Map<String, Object>> result = new ArrayList<>();
        for (Map<String, Object> teacher : teacherRows) {
            UUID id = (UUID) teacher.get("staff_profile_id");
            Map<String, Object> mine = saved.get(id);
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("staff_profile_id", id);
            item.put("full_name", teacher.get("full_name"));
            item.put("designation", teacher.get("designation"));
            item.put("source", mine == null ? "AUTOMATIC" : "SAVED");
            item.put("working_days", mine == null ? automaticDays : mine.get("working_days"));
            item.put("unavailable_slots", mine == null ? List.of() : mine.get("unavailable_slots"));
            item.put("max_periods_per_day", mine == null ? 6 : mine.get("max_periods_per_day"));
            item.put("max_periods_per_week", mine == null ? 30 : mine.get("max_periods_per_week"));
            item.put("leave", leave.getOrDefault(id, List.of()));
            Map<String, Integer> periods = new LinkedHashMap<>();
            load.getOrDefault(id, Map.of()).forEach((day, count) -> periods.put(String.valueOf(day), count));
            item.put("periods_by_day", periods);
            result.add(item);
        }
        return result;
    }

    /** Days a teacher can work when nothing was saved: every day except the institution's weekly-off days (Monday to Friday if none are set). */
    static List<Integer> defaultWorkingDays(Set<Integer> weeklyOffDays) {
        if (weeklyOffDays == null || weeklyOffDays.isEmpty()) return List.of(1, 2, 3, 4, 5);
        List<Integer> days = new ArrayList<>();
        for (int day = 1; day <= 7; day++) if (!weeklyOffDays.contains(day)) days.add(day);
        return days;
    }

    @Transactional
    public Map<String, Object> saveTeacherAvailability(UUID tenantId, TenantPrincipal actor, AvailabilityInput input) {
        if (input.workingDays() == null || input.workingDays().isEmpty()
                || input.workingDays().stream().anyMatch(day -> day == null || day < 1 || day > 7)
                || input.workingDays().stream().distinct().count() != input.workingDays().size()
                || input.maxPeriodsPerDay() < 1 || input.maxPeriodsPerDay() > 20
                || input.maxPeriodsPerWeek() < 1 || input.maxPeriodsPerWeek() > 140) {
            throw rule("TEACHER_AVAILABILITY_INVALID", "Choose working days and valid daily and weekly teaching limits.");
        }
        List<UnavailablePeriod> unavailable = input.unavailableSlots() == null ? List.of() : input.unavailableSlots();
        if (unavailable.stream().anyMatch(p -> p.dayOfWeek() < 1 || p.dayOfWeek() > 7 || p.periodNo() < 1 || p.periodNo() > 20)) {
            throw rule("TEACHER_AVAILABILITY_INVALID", "Unavailable periods must use a valid day and period.");
        }
        UUID departmentId = teacherDepartment(tenantId, input.institutionId(), input.staffProfileId());
        authorize(tenantId, actor, input.institutionId(), "TIMETABLE_BUILD", departmentId);
        String json;
        try { json = mapper.writeValueAsString(unavailable); }
        catch (Exception ex) { throw new IllegalStateException("Teacher availability could not be saved.", ex); }
        int changed = jdbc.update("""
            INSERT INTO app.teacher_availability
             (tenant_id,teacher_availability_id,institution_id,academic_session_id,staff_profile_id,
              working_days,unavailable_slots,max_periods_per_day,max_periods_per_week,created_by,updated_by)
            SELECT ?,?,?,?,?,?::smallint[],?::jsonb,?,?,?,?
             WHERE EXISTS(SELECT 1 FROM app.staff_assignment st JOIN app.staff_profile sp
               ON sp.tenant_id=st.tenant_id AND sp.staff_profile_id=st.staff_profile_id
               JOIN app.academic_session ac ON ac.tenant_id=st.tenant_id AND ac.academic_session_id=?
               WHERE st.tenant_id=? AND (st.institution_id IS NULL OR st.institution_id=?) AND st.staff_profile_id=?
                AND st.status='ACTIVE' AND sp.employment_status='ACTIVE'
                AND st.effective_from<=ac.end_date AND (st.effective_to IS NULL OR st.effective_to>=ac.start_date))
            ON CONFLICT(tenant_id,institution_id,academic_session_id,staff_profile_id) DO UPDATE SET
             working_days=EXCLUDED.working_days,unavailable_slots=EXCLUDED.unavailable_slots,
             max_periods_per_day=EXCLUDED.max_periods_per_day,max_periods_per_week=EXCLUDED.max_periods_per_week,
             updated_by=EXCLUDED.updated_by,updated_at=now()
            """, tenantId, UUID.randomUUID(), input.institutionId(), input.academicSessionId(),
                input.staffProfileId(), smallintArray(input.workingDays()), json,
                input.maxPeriodsPerDay(), input.maxPeriodsPerWeek(), actor.userAccountId(), actor.userAccountId(),
                input.academicSessionId(), tenantId, input.institutionId(), input.staffProfileId());
        if (changed == 0) throw new ResourceNotFoundException("The selected teacher does not have an active assignment in this institution. Choose an assigned teacher and try again.");
        return Map.of("saved", true);
    }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> pins(UUID tenantId, TenantPrincipal actor, UUID institutionId, UUID academicSessionId) {
        UUID department = activeDepartment(tenantId, actor);
        authorize(tenantId, actor, institutionId, "TIMETABLE_BUILD", department);
        List<Map<String, Object>> rows = jdbc.queryForList("""
            SELECT p.timetable_pin_id,p.section_id,p.subject_group_id,p.subject_allocation_id,p.room_id,
                   p.day_of_week,p.period_no,p.pin_label,p.status,
                   COALESCE(sec.section_name,sg.group_name) AS target_name
              FROM app.timetable_pin p
              LEFT JOIN app.section sec ON sec.tenant_id=p.tenant_id AND sec.institution_id=p.institution_id AND sec.section_id=p.section_id
              LEFT JOIN app.subject_group sg ON sg.tenant_id=p.tenant_id AND sg.institution_id=p.institution_id AND sg.subject_group_id=p.subject_group_id
             WHERE p.tenant_id=? AND p.institution_id=? AND p.academic_session_id=? AND p.status='ACTIVE'
             ORDER BY p.day_of_week,p.period_no,p.pin_label
            """, tenantId, institutionId, academicSessionId);
        return department == null ? rows : rows.stream().filter(row -> {
            UUID allocation = (UUID) row.get("subject_allocation_id");
            UUID section = (UUID) row.get("section_id");
            UUID group = (UUID) row.get("subject_group_id");
            UUID targetDepartment = section != null ? sectionDepartment(tenantId, institutionId, section)
                    : group != null ? groupDepartment(tenantId, institutionId, group)
                    : allocation == null ? null : allocationDepartment(tenantId, institutionId, allocation, academicSessionId);
            return department.equals(targetDepartment);
        }).toList();
    }

    @Transactional
    public Map<String, Object> createPin(UUID tenantId, TenantPrincipal actor, PinInput input) {
        if ((input.sectionId() == null) == (input.subjectGroupId() == null)
                || input.dayOfWeek() < 1 || input.dayOfWeek() > 7
                || input.periodNo() < 1 || input.periodNo() > 20
                || input.label() == null || input.label().isBlank() || input.label().length() > 100) {
            throw rule("TIMETABLE_PIN_INVALID", "Choose one class or elective group, a valid day and period, and a short label.");
        }
        UUID departmentId = input.subjectAllocationId() != null
                ? allocationDepartment(tenantId, input.institutionId(), input.subjectAllocationId(), input.academicSessionId())
                : input.sectionId() != null ? sectionDepartment(tenantId, input.institutionId(), input.sectionId())
                : groupDepartment(tenantId, input.institutionId(), input.subjectGroupId());
        authorize(tenantId, actor, input.institutionId(), "TIMETABLE_BUILD", departmentId);
        ensureActiveRoom(tenantId, input.institutionId(), input.roomId());
        UUID id = UUID.randomUUID();
        jdbc.update("""
            INSERT INTO app.timetable_pin
             (tenant_id,timetable_pin_id,institution_id,academic_session_id,section_id,subject_group_id,
              subject_allocation_id,room_id,day_of_week,period_no,pin_label,created_by,updated_by)
            VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?)
            """, tenantId, id, input.institutionId(), input.academicSessionId(), input.sectionId(),
                input.subjectGroupId(), input.subjectAllocationId(), input.roomId(), input.dayOfWeek(),
                input.periodNo(), input.label().trim(), actor.userAccountId(), actor.userAccountId());
        return jdbc.queryForMap("SELECT timetable_pin_id,section_id,subject_group_id,day_of_week,period_no,pin_label FROM app.timetable_pin WHERE tenant_id=? AND timetable_pin_id=?",
                tenantId, id);
    }

    @Transactional
    public void deactivatePin(UUID tenantId, TenantPrincipal actor, UUID institutionId, UUID pinId) {
        Map<String, Object> pin;
        try {
            pin = jdbc.queryForMap("""
                SELECT section_id,subject_group_id,subject_allocation_id,academic_session_id
                  FROM app.timetable_pin WHERE tenant_id=? AND institution_id=? AND timetable_pin_id=?
                """, tenantId, institutionId, pinId);
        } catch (org.springframework.dao.EmptyResultDataAccessException ex) {
            throw new ResourceNotFoundException("The fixed period was not found. Refresh the timetable setup and contact your institution Admin if it remains unavailable.");
        }
        UUID allocation = (UUID) pin.get("subject_allocation_id");
        UUID section = (UUID) pin.get("section_id");
        UUID session = (UUID) pin.get("academic_session_id");
        UUID group = (UUID) pin.get("subject_group_id");
        UUID department = section != null ? sectionDepartment(tenantId, institutionId, section)
                : group != null ? groupDepartment(tenantId, institutionId, group)
                : allocation == null ? null : allocationDepartment(tenantId, institutionId, allocation, session);
        authorize(tenantId, actor, institutionId, "TIMETABLE_BUILD", department);
        if (jdbc.update("""
            UPDATE app.timetable_pin SET status='INACTIVE',updated_by=?
             WHERE tenant_id=? AND institution_id=? AND timetable_pin_id=? AND status='ACTIVE'
            """, actor.userAccountId(), tenantId, institutionId, pinId) != 1) {
            throw new ResourceNotFoundException("The fixed period was not found or is already inactive. Refresh the timetable setup and contact your institution Admin if it remains unavailable.");
        }
    }

    @Transactional
    public Map<String, Object> generate(UUID tenantId, TenantPrincipal actor, GenerateInput input) {
        validateWindow(input.validFrom(), input.validTo());
        String scopeType = input.scopeType() == null ? "ALL" : input.scopeType().trim().toUpperCase();
        if (!Set.of("ALL", "SECTION", "TEACHER").contains(scopeType)
                || ("ALL".equals(scopeType) && input.scopeId() != null)
                || (!"ALL".equals(scopeType) && input.scopeId() == null)) {
            throw rule("TIMETABLE_GENERATION_SCOPE_INVALID", "Choose the whole timetable, one class/section, or one teacher for regeneration.");
        }
        UUID requestedSection = "SECTION".equals(scopeType) ? input.scopeId() : null;
        UUID requestedTeacher = "TEACHER".equals(scopeType) ? input.scopeId() : null;
        UserRoleAssignment active = permissions.activeAssignment(new RbacPrincipal(tenantId, actor.userAccountId()))
                .orElseThrow(() -> new UnauthorizedException("An active role is required for timetable generation."));
        UUID departmentFilter = "DEPARTMENT".equals(active.getScopeType().name()) ? active.getDepartmentId() : null;
        if (departmentFilter != null && "ALL".equals(scopeType)) scopeType = "DEPARTMENT";
        authorize(tenantId, actor, input.institutionId(), "TIMETABLE_BUILD", departmentFilter);
        LocalDate sessionEnd = validateSessionWindow(tenantId, input.institutionId(),
                input.academicSessionId(), input.validFrom(), input.validTo());
        LocalDate effectiveThrough = input.validTo() == null ? sessionEnd : input.validTo();

        List<AllocationData> allocations = activeAllocations(tenantId, input.institutionId(),
                input.academicSessionId(), requestedSection, requestedTeacher, departmentFilter,
                input.validFrom(), effectiveThrough);
        if (allocations.isEmpty()) {
            throw rule("TIMETABLE_NO_ACTIVE_ALLOCATIONS", "No active teacher and subject allocations were found for this academic session. Assign teachers to subjects first, then generate the timetable.");
        }
        Map<UUID, Map<String, Object>> requirementRows = requirementRows(tenantId, input.institutionId(), input.academicSessionId());
        Map<UUID, List<TimetableConstraintSolver.Cell>> cellsByAllocation = new HashMap<>();
        Map<UUID, Set<Integer>> teacherWorkingDays = new HashMap<>();
        List<TimetableConstraintSolver.Demand> demands = new ArrayList<>();
        List<Map<String, Object>> configurationIssues = new ArrayList<>();
        Map<UUID, String> teacherNames = new HashMap<>();
        Map<UUID, String> labels = new HashMap<>();

        for (AllocationData allocation : allocations) {
            teacherNames.put(allocation.staffProfileId(), allocation.teacherName());
            PeriodData periodData = periodData(tenantId, input.institutionId(), input.academicSessionId(), allocation);
            if (periodData.cells().isEmpty()) {
                configurationIssues.add(message("No bell schedule is configured for " + allocation.subjectName()
                        + " in " + targetLabel(tenantId, allocation) + ". Add a period structure before generating."));
                continue;
            }
            cellsByAllocation.put(allocation.allocationId(), periodData.cells());
            teacherWorkingDays.computeIfAbsent(allocation.staffProfileId(), ignored -> new HashSet<>())
                    .addAll(periodData.workingDays());
            Map<String, Object> requirement = requirementRows.get(allocation.allocationId());
            if (requirement == null) {
                String target = labels.computeIfAbsent(allocation.sectionId() != null ? allocation.sectionId()
                        : allocation.subjectGroupId(), ignored -> targetLabel(tenantId, allocation));
                Map<String, Object> issue = message("Set how many periods a week " + allocation.subjectName()
                        + " gets in " + target + " before making the timetable.");
                // Structured copy so the screen can group these ("Computer: 4 classes") instead of repeating them.
                issue.put("kind", "MISSING_WEEKLY_PERIODS");
                issue.put("subjectName", allocation.subjectName());
                issue.put("targetName", target);
                configurationIssues.add(issue);
                continue;
            }
            // 0 periods: the teacher was left out of the timetable for this subject (146). Nothing to place.
            if (((Number) requirement.get("periods_per_week")).intValue() == 0) continue;
            demands.add(new TimetableConstraintSolver.Demand(allocation.allocationId(), allocation.sectionId(),
                    allocation.subjectGroupId(), allocation.staffProfileId(), allocation.subjectName(),
                    ((Number) requirement.get("periods_per_week")).intValue(),
                    requirement.get("max_per_day") == null ? null : ((Number) requirement.get("max_per_day")).intValue(),
                    Boolean.TRUE.equals(requirement.get("needs_double_period")),
                    String.valueOf(requirement.get("preferred_part_of_day")),
                    requirement.get("required_room_kind") == null ? null : String.valueOf(requirement.get("required_room_kind"))));
        }

        List<Map<String, Object>> warnings = setupChecks(tenantId, allocations, demands, cellsByAllocation,
                teacherNames, labels, configurationIssues);
        Map<UUID, TimetableConstraintSolver.TeacherLimit> limits = teacherLimits(tenantId, input.institutionId(),
                input.academicSessionId(), input.validFrom(), effectiveThrough, teacherWorkingDays);
        List<TimetableConstraintSolver.Room> rooms = jdbc.query("""
            SELECT room_id,kind FROM app.room WHERE tenant_id=? AND institution_id=? AND status='ACTIVE'
               AND name IS NOT NULL AND kind IS NOT NULL ORDER BY room_id
            """, (rs, n) -> new TimetableConstraintSolver.Room(rs.getObject("room_id", UUID.class), rs.getString("kind")),
                tenantId, input.institutionId());
        List<TimetableConstraintSolver.Pin> pins = loadPinsForSolver(
                tenantId, input.institutionId(), input.academicSessionId(), demands);
        List<TimetableConstraintSolver.Existing> existing = existingSlots(tenantId, input.institutionId(),
                input.academicSessionId(), input.validFrom(), effectiveThrough,
                scopeType, requestedSection, requestedTeacher, departmentFilter);
        TimetableFeasibilityService.Report feasibilityReport = feasibility.analyze(demands, cellsByAllocation,
                limits, rooms, pins, existing, teacherNames);
        TimetableConstraintSolver.Result solved = solver.solve(demands, cellsByAllocation, limits,
                rooms, pins, existing, input.seed(), Duration.ofSeconds(20));

        Map<String, Object> report = new LinkedHashMap<>();
        report.put("feasibilityIssues", feasibilityReport.issues().stream().map(issue -> {
            Map<String, Object> row = message(issue.message());
            if (issue.teacherName() != null) {
                row.put("kind", "TEACHER_OVERLOADED");
                row.put("teacherName", issue.teacherName());
                row.put("assigned", issue.assigned());
                row.put("capacity", issue.capacity());
            }
            return row;
        }).toList());
        report.put("configurationIssues", configurationIssues);
        report.put("warnings", warnings);
        report.put("unplaced", solved.unplaced().stream().map(item -> {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("subjectName", item.subjectName());
            row.put("periodOrdinal", item.periodOrdinal());
            row.put("reason", item.reason());
            return row;
        }).toList());
        boolean feasibleDraft = feasibilityReport.feasible() && configurationIssues.isEmpty()
                && solved.unplaced().isEmpty();
        report.put("feasible", feasibleDraft);
        report.put("timedOut", solved.timedOut());
        report.put("exploredNodes", solved.exploredNodes());
        report.put("validFrom", input.validFrom().toString());
        report.put("validTo", effectiveThrough.toString());
        report.put("scopeType", scopeType);
        report.put("summary", feasibleDraft
                ? "The draft is complete. Review the timetable and confirm publication when ready."
                : "The draft needs attention. Review setup issues and every unplaced period before publishing.");
        String reportJson = writeJson(report);
        retirePreviousDrafts(tenantId, actor, input.institutionId(), input.academicSessionId(), scopeType,
                requestedSection, requestedTeacher, departmentFilter);
        String hash = inputsHash(input, effectiveThrough, scopeType, departmentFilter, demands,
                cellsByAllocation, limits, pins, existing, rooms);
        UUID runId = UUID.randomUUID();
        jdbc.update("""
            INSERT INTO app.timetable_generation_run
             (tenant_id,generation_run_id,institution_id,department_id,academic_session_id,valid_from,valid_to,
              scope_type,scope_section_id,scope_teacher_id,seed,inputs_hash,soft_score,status,
              placed_period_count,unplaced_period_count,report_json,completed_at,created_by,updated_by)
            VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,'DRAFT',?,?,?::jsonb,?,?,?)
            """, tenantId, runId, input.institutionId(), departmentFilter, input.academicSessionId(),
                input.validFrom(), effectiveThrough, scopeType, requestedSection, requestedTeacher,
                input.seed(), hash, solved.softScore(), solved.placements().size(), solved.unplaced().size(),
                reportJson, java.sql.Timestamp.from(java.time.Instant.now()), actor.userAccountId(), actor.userAccountId());
        for (TimetableConstraintSolver.Placement placement : solved.placements()) {
            jdbc.update("""
                INSERT INTO app.timetable_slot
                 (tenant_id,timetable_slot_id,institution_id,academic_session_id,section_id,subject_group_id,
                  subject_allocation_id,day_of_week,period_no,start_time,end_time,room_id,is_online,status,
                  valid_from,valid_to,generation_run_id,created_by,updated_by)
                VALUES (?,?,?,?,?,?,?,?,?,?::time,?::time,?,false,'DRAFT',?,?,?,?,?)
                """, tenantId, UUID.randomUUID(), input.institutionId(), input.academicSessionId(),
                    placement.sectionId(), placement.subjectGroupId(), placement.allocationId(),
                    placement.dayOfWeek(), placement.periodNo(), placement.startTime(), placement.endTime(),
                    placement.roomId(), input.validFrom(), effectiveThrough, runId,
                    actor.userAccountId(), actor.userAccountId());
        }
        return getRun(tenantId, actor, input.institutionId(), runId);
    }

    static final String EDIT_COPY = "EDIT_COPY";

    /** The open draft (made or edit copy) for this school year, so the result card survives a page reload. */
    @Transactional(readOnly = true)
    public Map<String, Object> currentDraft(UUID tenantId, TenantPrincipal actor, UUID institutionId, UUID sessionId) {
        authorize(tenantId, actor, institutionId, "TIMETABLE_BUILD", null);
        UUID runId = jdbc.query("""
            SELECT generation_run_id FROM app.timetable_generation_run
             WHERE tenant_id=? AND institution_id=? AND academic_session_id=? AND status='DRAFT'
             ORDER BY created_at DESC LIMIT 1
            """, rs -> rs.next() ? rs.getObject(1, UUID.class) : null, tenantId, institutionId, sessionId);
        return runId == null ? null : getRun(tenantId, actor, institutionId, runId);
    }

    /**
     * "Edit timetable" after publishing (decision 2026-12-08, D5 updateTimetableSlot PQ-31 "superseded, history kept"):
     * copies the published timetable into one editable draft. The published timetable stays live until the changes
     * are published from a chosen day. Only one edit copy exists at a time: asking again returns the same copy.
     */
    @Transactional
    public Map<String, Object> editCopy(UUID tenantId, TenantPrincipal actor, UUID institutionId, UUID sessionId) {
        UserRoleAssignment active = authorize(tenantId, actor, institutionId, "TIMETABLE_BUILD", null);
        if (active.getScopeType() == com.edu360.api.rbac.ScopeType.DEPARTMENT) {
            throw rule("TIMETABLE_EDIT_WHOLE_SCHOOL", "Changing the published timetable covers every class, so it is done by the school's timetable Admin.");
        }
        UUID existing = jdbc.query("""
            SELECT generation_run_id FROM app.timetable_generation_run
             WHERE tenant_id=? AND institution_id=? AND academic_session_id=? AND status='DRAFT'
               AND report_json->>'kind'=?
             ORDER BY created_at DESC LIMIT 1
            """, rs -> rs.next() ? rs.getObject(1, UUID.class) : null, tenantId, institutionId, sessionId, EDIT_COPY);
        if (existing != null) return getRun(tenantId, actor, institutionId, existing);
        Integer published = jdbc.queryForObject("""
            SELECT count(*) FROM app.timetable_slot
             WHERE tenant_id=? AND institution_id=? AND academic_session_id=? AND status='PUBLISHED'
            """, Integer.class, tenantId, institutionId, sessionId);
        if (published == null || published == 0) {
            throw rule("TIMETABLE_NOTHING_PUBLISHED", "There is no published timetable to change yet. Make the timetable and publish it first.");
        }
        Map<String, Object> session = jdbc.queryForMap("""
            SELECT session_label,start_date,end_date FROM app.academic_session
             WHERE tenant_id=? AND academic_session_id=? AND (institution_id IS NULL OR institution_id=?)
            """, tenantId, sessionId, institutionId);
        LocalDate start = ((java.sql.Date) session.get("start_date")).toLocalDate();
        LocalDate end = ((java.sql.Date) session.get("end_date")).toLocalDate();
        LocalDate tomorrow = LocalDate.now().plusDays(1);
        LocalDate from = tomorrow.isBefore(start) ? start : tomorrow;
        if (from.isAfter(end)) {
            throw rule("TIMETABLE_SESSION_OVER", "This school year has ended, so its timetable can no longer be changed.");
        }
        UUID runId = UUID.randomUUID();
        Map<String, Object> report = new LinkedHashMap<>();
        report.put("kind", EDIT_COPY);
        report.put("feasible", true);
        report.put("summary", "A copy of the published timetable. Change it, then publish the changes from a chosen day.");
        report.put("feasibilityIssues", List.of());
        report.put("configurationIssues", List.of());
        report.put("warnings", List.of());
        report.put("unplaced", List.of());
        String hash;
        try {
            hash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(("edit-copy|" + runId).getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        } catch (java.security.NoSuchAlgorithmException ex) {
            throw new IllegalStateException(ex);
        }
        jdbc.update("""
            INSERT INTO app.timetable_generation_run
             (tenant_id,generation_run_id,institution_id,department_id,academic_session_id,valid_from,valid_to,
              scope_type,scope_section_id,scope_teacher_id,seed,inputs_hash,soft_score,status,
              placed_period_count,unplaced_period_count,report_json,completed_at,created_by,updated_by)
            VALUES (?,?,?,NULL,?,?,?,'ALL',NULL,NULL,0,?,0,'DRAFT',?,0,?::jsonb,now(),?,?)
            """, tenantId, runId, institutionId, sessionId, from, end, hash, published, writeJson(report),
                actor.userAccountId(), actor.userAccountId());
        jdbc.update("""
            INSERT INTO app.timetable_slot
             (tenant_id,timetable_slot_id,institution_id,academic_session_id,section_id,subject_group_id,
              subject_allocation_id,day_of_week,period_no,start_time,end_time,room_label,is_online,status,
              supersedes_slot_id,valid_from,valid_to,teacher_id,room_id,generation_run_id,created_by,updated_by)
            SELECT tenant_id,gen_random_uuid(),institution_id,academic_session_id,section_id,subject_group_id,
                   subject_allocation_id,day_of_week,period_no,start_time,end_time,room_label,is_online,'DRAFT',
                   timetable_slot_id,?,?,teacher_id,room_id,?,?,?
              FROM app.timetable_slot
             WHERE tenant_id=? AND institution_id=? AND academic_session_id=? AND status='PUBLISHED'
               AND (valid_to IS NULL OR valid_to>=?)
            """, from, end, runId, actor.userAccountId(), actor.userAccountId(),
                tenantId, institutionId, sessionId, from);
        return getRun(tenantId, actor, institutionId, runId);
    }

    /**
     * Publishes an edit copy from a day: the old periods stay published up to the day before (history kept, attendance
     * already taken still matches), old periods that had not started yet are replaced, and the copy goes live.
     */
    private Map<String, Object> publishEditCopy(UUID tenantId, TenantPrincipal actor, UUID institutionId, UUID runId,
            UUID sessionId, String scopeType, UUID sectionId, UUID teacherId, UUID departmentId,
            LocalDate effectiveFrom, LocalDate through) {
        if (effectiveFrom.isBefore(LocalDate.now())) {
            throw rule("TIMETABLE_CHANGE_IN_PAST", "Changes can't start on a past day. Choose today or a later day.");
        }
        if (effectiveFrom.isAfter(through)) {
            throw rule("TIMETABLE_CHANGE_AFTER_YEAR", "Choose a start day inside the school year (on or before " + through + ").");
        }
        jdbc.update("UPDATE app.timetable_generation_run SET valid_from=?,updated_by=? WHERE tenant_id=? AND generation_run_id=?",
                effectiveFrom, actor.userAccountId(), tenantId, runId);
        jdbc.update("""
            UPDATE app.timetable_slot SET valid_from=?,updated_by=?
             WHERE tenant_id=? AND institution_id=? AND generation_run_id=? AND status='DRAFT'
            """, effectiveFrom, actor.userAccountId(), tenantId, institutionId, runId);
        // Old periods: those already running end the day before; those not started yet are replaced.
        jdbc.update("""
            UPDATE app.timetable_slot SET status='SUPERSEDED',updated_by=?
             WHERE tenant_id=? AND institution_id=? AND academic_session_id=? AND status='PUBLISHED' AND valid_from>=?
            """, actor.userAccountId(), tenantId, institutionId, sessionId, effectiveFrom);
        jdbc.update("""
            UPDATE app.timetable_slot SET valid_to=?,updated_by=?
             WHERE tenant_id=? AND institution_id=? AND academic_session_id=? AND status='PUBLISHED'
               AND valid_from<? AND (valid_to IS NULL OR valid_to>=?)
            """, effectiveFrom.minusDays(1), actor.userAccountId(), tenantId, institutionId, sessionId,
                effectiveFrom, effectiveFrom);
        validateDraftConflicts(tenantId, institutionId, runId, sessionId, scopeType,
                sectionId, teacherId, departmentId, effectiveFrom, through);
        try {
            jdbc.update("""
                UPDATE app.timetable_slot SET status='PUBLISHED',updated_by=?
                 WHERE tenant_id=? AND institution_id=? AND generation_run_id=? AND status='DRAFT'
                """, actor.userAccountId(), tenantId, institutionId, runId);
        } catch (DataIntegrityViolationException ex) {
            throw rule("TIMETABLE_PUBLISH_CONFLICT", "A changed period clashes with another published period. Nothing was changed. Fix the clash and try again.");
        }
        jdbc.update("""
            UPDATE app.timetable_generation_run SET status='PUBLISHED',updated_by=?,completed_at=now()
             WHERE tenant_id=? AND institution_id=? AND generation_run_id=? AND status='DRAFT'
            """, actor.userAccountId(), tenantId, institutionId, runId);
        return getRun(tenantId, actor, institutionId, runId);
    }

    /**
     * "Make it again" replaces the previous unpublished draft for the same scope, so only one draft exists and the
     * grid never shows two drafts on top of each other. A draft is never history, so its periods are retired
     * (SUPERSEDED) rather than kept live. Published timetables are not touched here.
     */
    void retirePreviousDrafts(UUID tenantId, TenantPrincipal actor, UUID institutionId, UUID sessionId,
            String scopeType, UUID sectionId, UUID teacherId, UUID departmentId) {
        String sameScope = """
             WHERE gr.tenant_id=? AND gr.institution_id=? AND gr.academic_session_id=? AND gr.status='DRAFT'
               AND gr.scope_type=? AND gr.scope_section_id IS NOT DISTINCT FROM ?
               AND gr.scope_teacher_id IS NOT DISTINCT FROM ? AND gr.department_id IS NOT DISTINCT FROM ?
            """;
        Object[] args = {tenantId, institutionId, sessionId, scopeType, sectionId, teacherId, departmentId};
        List<Object> slotArgs = new ArrayList<>();
        slotArgs.add(actor.userAccountId());
        slotArgs.addAll(List.of(tenantId, institutionId));
        slotArgs.addAll(java.util.Arrays.asList(args));
        jdbc.update("""
            UPDATE app.timetable_slot ts SET status='SUPERSEDED',updated_by=?
             WHERE ts.tenant_id=? AND ts.institution_id=? AND ts.status='DRAFT'
               AND ts.generation_run_id IN (SELECT gr.generation_run_id FROM app.timetable_generation_run gr
            """ + sameScope + ")", slotArgs.toArray());
        List<Object> runArgs = new ArrayList<>();
        runArgs.add(actor.userAccountId());
        runArgs.addAll(java.util.Arrays.asList(args));
        jdbc.update("UPDATE app.timetable_generation_run gr SET status='SUPERSEDED',updated_by=?,completed_at=now()"
                + sameScope, runArgs.toArray());
    }

    @Transactional(readOnly = true)
    public Map<String, Object> getRun(UUID tenantId, TenantPrincipal actor, UUID institutionId, UUID runId) {
        Map<String, Object> run;
        try {
            run = jdbc.queryForMap("""
                SELECT generation_run_id,institution_id,department_id,academic_session_id,valid_from,valid_to,
                       scope_type,scope_section_id,scope_teacher_id,seed,inputs_hash,soft_score,status,
                       placed_period_count,unplaced_period_count,report_json,created_at,completed_at
                  FROM app.timetable_generation_run
                 WHERE tenant_id=? AND institution_id=? AND generation_run_id=?
                """, tenantId, institutionId, runId);
        } catch (org.springframework.dao.EmptyResultDataAccessException ex) {
            throw new ResourceNotFoundException("The timetable draft was not found. Refresh the timetable page and try again; contact your institution Admin if it remains unavailable.");
        }
        UUID departmentId = (UUID) run.get("department_id");
        authorize(tenantId, actor, institutionId, "TIMETABLE_VIEW", departmentId);
        run.put("report_json", readJsonMap(run.get("report_json")));
        run.put("slots", jdbc.queryForList("""
            SELECT ts.timetable_slot_id,ts.section_id,ts.subject_group_id,ts.subject_allocation_id,ts.teacher_id,
                   ts.room_id,ts.day_of_week,ts.period_no,ts.start_time,ts.end_time,ts.status,
                   sub.subject_name,sp.full_name AS teacher_name,
                   COALESCE(sec.section_name,sg.group_name,'Teaching group') AS target_name,
                   COALESCE(rm.name,rm.room_number,'No room assigned') AS room_name
              FROM app.timetable_slot ts
              LEFT JOIN app.subject_allocation sa ON sa.tenant_id=ts.tenant_id AND sa.institution_id=ts.institution_id
               AND sa.subject_allocation_id=ts.subject_allocation_id
              LEFT JOIN app.course_offering co ON co.tenant_id=sa.tenant_id AND co.institution_id=sa.institution_id
               AND co.course_offering_id=sa.course_offering_id
              LEFT JOIN app.subject sub ON sub.tenant_id=co.tenant_id AND sub.subject_id=co.subject_id
              LEFT JOIN app.staff_assignment st ON st.tenant_id=sa.tenant_id AND st.staff_assignment_id=sa.staff_assignment_id
              LEFT JOIN app.staff_profile sp ON sp.tenant_id=st.tenant_id AND sp.staff_profile_id=st.staff_profile_id
              LEFT JOIN app.section sec ON sec.tenant_id=ts.tenant_id AND sec.institution_id=ts.institution_id AND sec.section_id=ts.section_id
              LEFT JOIN app.subject_group sg ON sg.tenant_id=ts.tenant_id AND sg.institution_id=ts.institution_id AND sg.subject_group_id=ts.subject_group_id
              LEFT JOIN app.room rm ON rm.tenant_id=ts.tenant_id AND rm.institution_id=ts.institution_id AND rm.room_id=ts.room_id
             WHERE ts.tenant_id=? AND ts.institution_id=? AND ts.generation_run_id=?
             ORDER BY ts.day_of_week,ts.period_no,ts.section_id,ts.subject_group_id
            """, tenantId, institutionId, runId));
        return run;
    }

    @Transactional
    public Map<String, Object> swapDraftSlots(UUID tenantId, TenantPrincipal actor, UUID institutionId,
            UUID runId, UUID firstSlotId, UUID secondSlotId) {
        if (firstSlotId == null || secondSlotId == null || firstSlotId.equals(secondSlotId)) {
            throw rule("TIMETABLE_SWAP_SELECTION_INVALID", "Choose two different draft periods to swap.");
        }
        Map<String, Object> run;
        try {
            run = jdbc.queryForMap("""
                SELECT * FROM app.timetable_generation_run
                 WHERE tenant_id=? AND institution_id=? AND generation_run_id=?
                 FOR UPDATE
                """, tenantId, institutionId, runId);
        } catch (org.springframework.dao.EmptyResultDataAccessException ex) {
            throw new ResourceNotFoundException("The timetable draft was not found. Refresh the page and try again; contact your institution Admin if it remains unavailable.");
        }
        UUID departmentId = (UUID) run.get("department_id");
        authorize(tenantId, actor, institutionId, "TIMETABLE_BUILD", departmentId);
        if (!"DRAFT".equals(run.get("status"))) {
            throw rule("TIMETABLE_SWAP_NOT_DRAFT", "Only periods in a saved draft can be swapped. Generate a new draft if you need to make another change.");
        }
        Map<String, Object> first = draftSlotForUpdate(tenantId, institutionId, runId, firstSlotId);
        Map<String, Object> second = draftSlotForUpdate(tenantId, institutionId, runId, secondSlotId);
        jdbc.update("""
            UPDATE app.timetable_slot
               SET day_of_week=?,period_no=?,start_time=?,end_time=?,updated_by=?
             WHERE tenant_id=? AND institution_id=? AND generation_run_id=? AND timetable_slot_id=? AND status='DRAFT'
            """, second.get("day_of_week"), second.get("period_no"), second.get("start_time"), second.get("end_time"),
                actor.userAccountId(), tenantId, institutionId, runId, firstSlotId);
        jdbc.update("""
            UPDATE app.timetable_slot
               SET day_of_week=?,period_no=?,start_time=?,end_time=?,updated_by=?
             WHERE tenant_id=? AND institution_id=? AND generation_run_id=? AND timetable_slot_id=? AND status='DRAFT'
            """, first.get("day_of_week"), first.get("period_no"), first.get("start_time"), first.get("end_time"),
                actor.userAccountId(), tenantId, institutionId, runId, secondSlotId);
        String scopeType = String.valueOf(run.get("scope_type"));
        UUID sectionId = (UUID) run.get("scope_section_id");
        UUID teacherId = (UUID) run.get("scope_teacher_id");
        LocalDate from = LocalDate.parse(run.get("valid_from").toString());
        LocalDate through = LocalDate.parse(run.get("valid_to").toString());
        try {
            validateDraftConflicts(tenantId, institutionId, runId,
                    (UUID) run.get("academic_session_id"), scopeType, sectionId, teacherId, departmentId, from, through);
        } catch (DataIntegrityViolationException ex) {
            throw rule("TIMETABLE_SWAP_CONFLICT", "Those periods cannot be swapped because they would overlap another teacher, class or room booking. Choose a different pair of periods.");
        }
        return getRun(tenantId, actor, institutionId, runId);
    }

    private Map<String, Object> draftSlotForUpdate(UUID tenantId, UUID institutionId, UUID runId, UUID slotId) {
        try {
            return jdbc.queryForMap("""
                SELECT timetable_slot_id,day_of_week,period_no,start_time,end_time
                  FROM app.timetable_slot
                 WHERE tenant_id=? AND institution_id=? AND generation_run_id=?
                   AND timetable_slot_id=? AND status='DRAFT'
                 FOR UPDATE
                """, tenantId, institutionId, runId, slotId);
        } catch (org.springframework.dao.EmptyResultDataAccessException ex) {
            throw new ResourceNotFoundException("One of the selected periods is no longer part of this draft. Refresh the review and choose two current draft periods.");
        }
    }

    @Transactional
    public Map<String, Object> publish(UUID tenantId, TenantPrincipal actor, UUID institutionId, UUID runId) {
        return publish(tenantId, actor, institutionId, runId, null);
    }

    /** effectiveFrom is used only for an edit copy: the day the changed timetable starts (today or later). */
    @Transactional
    public Map<String, Object> publish(UUID tenantId, TenantPrincipal actor, UUID institutionId, UUID runId,
            LocalDate effectiveFrom) {
        Map<String, Object> run;
        try {
            run = jdbc.queryForMap("""
                SELECT * FROM app.timetable_generation_run
                 WHERE tenant_id=? AND institution_id=? AND generation_run_id=?
                 FOR UPDATE
                """, tenantId, institutionId, runId);
        } catch (org.springframework.dao.EmptyResultDataAccessException ex) {
            throw new ResourceNotFoundException("The timetable draft was not found. Refresh the page and try again; contact your institution Admin if it remains unavailable.");
        }
        UUID sessionId = (UUID) run.get("academic_session_id");
        String scopeType = String.valueOf(run.get("scope_type"));
        UUID sectionId = (UUID) run.get("scope_section_id");
        UUID teacherId = (UUID) run.get("scope_teacher_id");
        UUID departmentId = (UUID) run.get("department_id");
        UserRoleAssignment publisher = authorize(tenantId, actor, institutionId, "TIMETABLE_BUILD", departmentId);
        requireAdminPublisher(tenantId, publisher);
        if (!"DRAFT".equals(run.get("status"))) {
            throw rule("TIMETABLE_RUN_NOT_DRAFT", "Only a saved timetable draft can be published. Choose the latest draft or create a new version.");
        }
        Map<String, Object> savedReport = readJsonMap(run.get("report_json"));
        if (!Boolean.TRUE.equals(savedReport.get("feasible"))) {
            throw rule("TIMETABLE_DRAFT_NOT_READY", "This draft still has setup issues or unplaced periods. Resolve every issue and generate a complete draft before publishing.");
        }
        int unplaced = ((Number) run.get("unplaced_period_count")).intValue();
        if (unplaced > 0) {
            throw rule("TIMETABLE_DRAFT_INCOMPLETE", "This draft still has " + unplaced
                    + " unplaced periods. Resolve each reason and generate a complete draft before publishing.");
        }
        Integer slots = jdbc.queryForObject("""
            SELECT count(*) FROM app.timetable_slot
             WHERE tenant_id=? AND institution_id=? AND generation_run_id=? AND status='DRAFT'
            """, Integer.class, tenantId, institutionId, runId);
        if (slots == null || slots == 0) {
            throw rule("TIMETABLE_DRAFT_EMPTY", "This draft has no periods to publish. Generate a timetable first.");
        }
        LocalDate from = LocalDate.parse(run.get("valid_from").toString());
        LocalDate through = LocalDate.parse(run.get("valid_to").toString());
        if (EDIT_COPY.equals(savedReport.get("kind"))) {
            return publishEditCopy(tenantId, actor, institutionId, runId, sessionId, scopeType, sectionId,
                    teacherId, departmentId, effectiveFrom == null ? from : effectiveFrom, through);
        }
        validateDraftConflicts(tenantId, institutionId, runId, sessionId, scopeType,
                sectionId, teacherId, departmentId, from, through);
        jdbc.update("""
            UPDATE app.timetable_slot n
               SET supersedes_slot_id=(
                SELECT old.timetable_slot_id FROM app.timetable_slot old
                 WHERE old.tenant_id=n.tenant_id AND old.institution_id=n.institution_id
                   AND old.academic_session_id=n.academic_session_id AND old.status='PUBLISHED'
                   AND old.subject_allocation_id=n.subject_allocation_id
                   AND old.section_id IS NOT DISTINCT FROM n.section_id
                   AND old.subject_group_id IS NOT DISTINCT FROM n.subject_group_id
                 ORDER BY abs(old.day_of_week-n.day_of_week),abs(old.period_no-n.period_no)
                 LIMIT 1)
             WHERE n.tenant_id=? AND n.institution_id=? AND n.generation_run_id=? AND n.status='DRAFT'
            """, tenantId, institutionId, runId);
        String replaceSql = replacementPredicate(scopeType, departmentId);
        jdbc.update("""
            UPDATE app.timetable_slot ts SET status='SUPERSEDED',updated_by=?
             WHERE ts.tenant_id=? AND ts.institution_id=? AND ts.academic_session_id=? AND ts.status='PUBLISHED'
            """ + replaceSql,
                replacementArgs(actor.userAccountId(), tenantId, institutionId, sessionId,
                        scopeType, sectionId, teacherId, departmentId));
        jdbc.update("""
            UPDATE app.timetable_generation_run gr
               SET status='SUPERSEDED',updated_by=?,completed_at=now()
             WHERE gr.tenant_id=? AND gr.institution_id=? AND gr.academic_session_id=?
               AND gr.status='PUBLISHED'
               AND NOT EXISTS (
                 SELECT 1 FROM app.timetable_slot remaining
                  WHERE remaining.tenant_id=gr.tenant_id AND remaining.institution_id=gr.institution_id
                    AND remaining.generation_run_id=gr.generation_run_id AND remaining.status='PUBLISHED'
               )
            """, actor.userAccountId(), tenantId, institutionId, sessionId);
        try {
            jdbc.update("""
                UPDATE app.timetable_slot SET status='PUBLISHED',updated_by=?
                 WHERE tenant_id=? AND institution_id=? AND generation_run_id=? AND status='DRAFT'
                """, actor.userAccountId(), tenantId, institutionId, runId);
        } catch (DataIntegrityViolationException ex) {
            throw rule("TIMETABLE_PUBLISH_CONFLICT", "The draft conflicts with another saved timetable period. The published timetable was not changed. Review the period and try again.");
        }
        jdbc.update("""
            UPDATE app.timetable_generation_run SET status='PUBLISHED',updated_by=?,completed_at=now()
             WHERE tenant_id=? AND institution_id=? AND generation_run_id=? AND status='DRAFT'
            """, actor.userAccountId(), tenantId, institutionId, runId);
        // A whole new timetable replaces what an open edit copy was based on, so that copy is retired too.
        jdbc.update("""
            UPDATE app.timetable_slot ts SET status='SUPERSEDED',updated_by=?
             WHERE ts.tenant_id=? AND ts.institution_id=? AND ts.status='DRAFT'
               AND ts.generation_run_id IN (SELECT gr.generation_run_id FROM app.timetable_generation_run gr
                WHERE gr.tenant_id=? AND gr.institution_id=? AND gr.academic_session_id=? AND gr.status='DRAFT'
                  AND gr.report_json->>'kind'=?)
            """, actor.userAccountId(), tenantId, institutionId, tenantId, institutionId, sessionId, EDIT_COPY);
        jdbc.update("""
            UPDATE app.timetable_generation_run SET status='SUPERSEDED',updated_by=?,completed_at=now()
             WHERE tenant_id=? AND institution_id=? AND academic_session_id=? AND status='DRAFT' AND report_json->>'kind'=?
            """, actor.userAccountId(), tenantId, institutionId, sessionId, EDIT_COPY);
        return getRun(tenantId, actor, institutionId, runId);
    }

    private void validateDemandCoverageAndLimits(UUID tenantId, UUID institutionId, UUID runId,
            UUID sessionId, String scopeType, UUID sectionId, UUID teacherId, UUID departmentId,
            LocalDate validFrom, LocalDate validThrough) {
        Integer staleAssignments = jdbc.queryForObject("""
            SELECT count(*) FROM app.timetable_slot ts
              JOIN app.subject_allocation sa ON sa.tenant_id=ts.tenant_id AND sa.institution_id=ts.institution_id
               AND sa.subject_allocation_id=ts.subject_allocation_id
              JOIN app.staff_assignment st ON st.tenant_id=sa.tenant_id AND st.staff_assignment_id=sa.staff_assignment_id
              JOIN app.staff_profile sp ON sp.tenant_id=st.tenant_id AND sp.staff_profile_id=st.staff_profile_id
             WHERE ts.tenant_id=? AND ts.institution_id=? AND ts.generation_run_id=?
               AND (sa.status<>'ACTIVE' OR st.status<>'ACTIVE' OR sp.employment_status<>'ACTIVE'
                    OR st.effective_from>? OR (st.effective_to IS NOT NULL AND st.effective_to<?)
                    OR ts.teacher_id IS DISTINCT FROM st.staff_profile_id)
            """, Integer.class, tenantId, institutionId, runId, validFrom, validThrough);
        if (staleAssignments != null && staleAssignments > 0) {
            throw rule("TIMETABLE_ALLOCATION_CHANGED", "A teacher or subject allocation is no longer active for the full timetable period. Review the allocation and generate a new draft.");
        }
        String scopeFilter = switch (scopeType) {
            case "SECTION" -> " AND sa.section_id=?";
            case "TEACHER" -> " AND st.staff_profile_id=?";
            default -> "";
        };
        String departmentFilter = departmentId == null ? "" : " AND pr.department_id=?";
        String missingSql = """
            SELECT count(*) FROM app.subject_allocation sa
              JOIN app.course_offering co ON co.tenant_id=sa.tenant_id AND co.institution_id=sa.institution_id
               AND co.course_offering_id=sa.course_offering_id
              JOIN app.staff_assignment st ON st.tenant_id=sa.tenant_id AND st.staff_assignment_id=sa.staff_assignment_id
              JOIN app.staff_profile sp ON sp.tenant_id=st.tenant_id AND sp.staff_profile_id=st.staff_profile_id
              LEFT JOIN app.semester sem ON sem.tenant_id=co.tenant_id AND sem.institution_id=co.institution_id AND sem.semester_id=co.semester_id
              LEFT JOIN app.program_year py ON py.tenant_id=sem.tenant_id AND py.institution_id=sem.institution_id AND py.program_year_id=sem.program_year_id
              LEFT JOIN app.program pr ON pr.tenant_id=py.tenant_id AND pr.institution_id=py.institution_id AND pr.program_id=py.program_id
              LEFT JOIN app.subject_weekly_requirement r ON r.tenant_id=sa.tenant_id AND r.institution_id=sa.institution_id
               AND r.academic_session_id=co.academic_session_id AND r.subject_allocation_id=sa.subject_allocation_id
             WHERE sa.tenant_id=? AND sa.institution_id=? AND co.academic_session_id=?
               AND st.effective_from<=? AND (st.effective_to IS NULL OR st.effective_to>=?)
                AND sp.employment_status='ACTIVE' AND r.requirement_id IS NULL
                AND sa.status='ACTIVE' AND st.status='ACTIVE'
            """ + scopeFilter + departmentFilter;
        List<Object> missingArgs = new ArrayList<>(List.of(tenantId, institutionId, sessionId, validFrom, validThrough));
        if ("SECTION".equals(scopeType)) missingArgs.add(sectionId);
        if ("TEACHER".equals(scopeType)) missingArgs.add(teacherId);
        if (departmentId != null) missingArgs.add(departmentId);
        Integer missingRequirements = jdbc.queryForObject(missingSql, Integer.class, missingArgs.toArray());
        if (missingRequirements != null && missingRequirements > 0) {
            throw rule("TIMETABLE_REQUIREMENT_MISSING", "An active teacher and subject allocation has no weekly period requirement. Save the missing requirement and generate a new draft.");
        }
        String sql = """
            SELECT count(*) FROM (
             SELECT r.subject_allocation_id,r.periods_per_week,count(ts.timetable_slot_id) AS placed
               FROM app.subject_weekly_requirement r
               JOIN app.subject_allocation sa ON sa.tenant_id=r.tenant_id AND sa.institution_id=r.institution_id
                AND sa.subject_allocation_id=r.subject_allocation_id
               JOIN app.course_offering co ON co.tenant_id=sa.tenant_id AND co.institution_id=sa.institution_id
                AND co.course_offering_id=sa.course_offering_id
               JOIN app.staff_assignment st ON st.tenant_id=sa.tenant_id AND st.staff_assignment_id=sa.staff_assignment_id
                JOIN app.staff_profile sp ON sp.tenant_id=st.tenant_id AND sp.staff_profile_id=st.staff_profile_id
               LEFT JOIN app.semester sem ON sem.tenant_id=co.tenant_id AND sem.institution_id=co.institution_id AND sem.semester_id=co.semester_id
               LEFT JOIN app.program_year py ON py.tenant_id=sem.tenant_id AND py.institution_id=sem.institution_id AND py.program_year_id=sem.program_year_id
               LEFT JOIN app.program pr ON pr.tenant_id=py.tenant_id AND pr.institution_id=py.institution_id AND pr.program_id=py.program_id
               LEFT JOIN app.timetable_slot ts ON ts.tenant_id=r.tenant_id AND ts.institution_id=r.institution_id
                AND ts.subject_allocation_id=r.subject_allocation_id AND ts.generation_run_id=?
              WHERE r.tenant_id=? AND r.institution_id=? AND r.academic_session_id=?
            AND sa.status='ACTIVE' AND st.status='ACTIVE' AND sp.employment_status='ACTIVE'
                 AND st.effective_from<=? AND (st.effective_to IS NULL OR st.effective_to>=?)
             """ + scopeFilter + departmentFilter + """
             GROUP BY r.subject_allocation_id,r.periods_per_week
             HAVING count(ts.timetable_slot_id)<>r.periods_per_week
            ) incomplete
            """;
        List<Object> coverageArgs = new ArrayList<>(List.of(runId, tenantId, institutionId, sessionId, validFrom, validThrough));
        if ("SECTION".equals(scopeType)) coverageArgs.add(sectionId);
        if ("TEACHER".equals(scopeType)) coverageArgs.add(teacherId);
        if (departmentId != null) coverageArgs.add(departmentId);
        Integer incomplete = jdbc.queryForObject(sql, Integer.class, coverageArgs.toArray());
        if (incomplete != null && incomplete > 0) {
            throw rule("TIMETABLE_REQUIREMENT_CHANGED", "The draft no longer meets every saved weekly subject requirement. Regenerate it using the current allocations and requirements.");
        }

        Integer overLoad = jdbc.queryForObject("""
            SELECT count(*) FROM (
             SELECT s.teacher_id,s.day_of_week,count(*) AS periods,COALESCE(MAX(a.max_periods_per_day),6) AS allowed
               FROM app.timetable_slot s
               LEFT JOIN app.teacher_availability a ON a.tenant_id=s.tenant_id AND a.institution_id=s.institution_id
                AND a.academic_session_id=s.academic_session_id AND a.staff_profile_id=s.teacher_id
              WHERE s.tenant_id=? AND s.institution_id=? AND s.generation_run_id=?
              GROUP BY s.teacher_id,s.day_of_week
             HAVING count(*)>COALESCE(MAX(a.max_periods_per_day),6)
             UNION ALL
             SELECT s.teacher_id,0,count(*) AS periods,COALESCE(MAX(a.max_periods_per_week),30) AS allowed
               FROM app.timetable_slot s
               LEFT JOIN app.teacher_availability a ON a.tenant_id=s.tenant_id AND a.institution_id=s.institution_id
                AND a.academic_session_id=s.academic_session_id AND a.staff_profile_id=s.teacher_id
              WHERE s.tenant_id=? AND s.institution_id=? AND s.generation_run_id=?
              GROUP BY s.teacher_id
             HAVING count(*)>COALESCE(MAX(a.max_periods_per_week),30)
            ) limits_exceeded
            """, Integer.class, tenantId, institutionId, runId, tenantId, institutionId, runId);
        if (overLoad != null && overLoad > 0) {
            throw rule("TIMETABLE_TEACHER_LOAD_CHANGED", "A teacher's daily or weekly teaching limit is exceeded. Update availability or regenerate the timetable.");
        }

        Integer overAllocation = jdbc.queryForObject("""
            SELECT count(*) FROM (
             SELECT ts.subject_allocation_id,ts.day_of_week,count(*) AS periods,MAX(r.max_per_day) AS allowed
               FROM app.timetable_slot ts
               JOIN app.subject_weekly_requirement r ON r.tenant_id=ts.tenant_id AND r.institution_id=ts.institution_id
                AND r.subject_allocation_id=ts.subject_allocation_id
              WHERE ts.tenant_id=? AND ts.institution_id=? AND ts.generation_run_id=?
              GROUP BY ts.subject_allocation_id,ts.day_of_week
             HAVING MAX(r.max_per_day) IS NOT NULL AND count(*)>MAX(r.max_per_day)
            ) daily_subject_limits
            """, Integer.class, tenantId, institutionId, runId);
        if (overAllocation != null && overAllocation > 0) {
            throw rule("TIMETABLE_SUBJECT_DAILY_LIMIT", "A subject has more periods on one day than its saved daily maximum. Adjust the requirement or regenerate.");
        }

        Integer wrongRoom = jdbc.queryForObject("""
            SELECT count(*) FROM app.timetable_slot ts
              JOIN app.subject_weekly_requirement r ON r.tenant_id=ts.tenant_id AND r.institution_id=ts.institution_id
               AND r.subject_allocation_id=ts.subject_allocation_id
              LEFT JOIN app.room rm ON rm.tenant_id=ts.tenant_id AND rm.institution_id=ts.institution_id AND rm.room_id=ts.room_id
             WHERE ts.tenant_id=? AND ts.institution_id=? AND ts.generation_run_id=?
               AND r.required_room_kind IS NOT NULL AND (rm.room_id IS NULL OR rm.kind IS DISTINCT FROM r.required_room_kind)
            """, Integer.class, tenantId, institutionId, runId);
        if (wrongRoom != null && wrongRoom > 0) {
            throw rule("TIMETABLE_ROOM_REQUIREMENT", "One or more draft lessons do not use the required room type. Assign a suitable room and try again.");
        }
        Integer inactiveRooms = jdbc.queryForObject("""
            SELECT count(*) FROM app.timetable_slot ts
              LEFT JOIN app.room rm ON rm.tenant_id=ts.tenant_id AND rm.institution_id=ts.institution_id
               AND rm.room_id=ts.room_id
             WHERE ts.tenant_id=? AND ts.institution_id=? AND ts.generation_run_id=?
               AND ts.room_id IS NOT NULL
               AND (rm.room_id IS NULL OR rm.status<>'ACTIVE' OR rm.name IS NULL OR rm.kind IS NULL)
            """, Integer.class, tenantId, institutionId, runId);
        if (inactiveRooms != null && inactiveRooms > 0) {
            throw rule("TIMETABLE_ROOM_CHANGED", "A room in this draft is no longer active or fully classified. Check the room under Rooms, then generate a new draft.");
        }
    }

    @Transactional
    public List<Map<String, Object>> substituteSuggestions(UUID tenantId, TenantPrincipal actor,
            UUID institutionId, UUID subjectAllocationId, LocalDate date, int periodNo) {
        UUID department = activeDepartment(tenantId, actor);
        authorize(tenantId, actor, institutionId, "TIMETABLE_BUILD", department);
        if (date == null || periodNo < 1 || periodNo > 20) {
            throw rule("TIMETABLE_SUBSTITUTE_PERIOD_INVALID", "Choose a valid date and period for substitute planning.");
        }
        Map<String, Object> target;
        try {
            target = jdbc.queryForMap("""
                SELECT sa.staff_assignment_id,st.staff_profile_id,co.subject_id,co.academic_session_id
                  FROM app.subject_allocation sa
                  JOIN app.course_offering co ON co.tenant_id=sa.tenant_id AND co.institution_id=sa.institution_id
                   AND co.course_offering_id=sa.course_offering_id
                  JOIN app.staff_assignment st ON st.tenant_id=sa.tenant_id AND st.staff_assignment_id=sa.staff_assignment_id
                  JOIN app.staff_profile sp ON sp.tenant_id=st.tenant_id AND sp.staff_profile_id=st.staff_profile_id
                 WHERE sa.tenant_id=? AND sa.institution_id=? AND sa.subject_allocation_id=?
                   AND sa.status='ACTIVE' AND st.status='ACTIVE' AND sp.employment_status='ACTIVE'
                   AND st.effective_from<=? AND (st.effective_to IS NULL OR st.effective_to>=?)
                """, tenantId, institutionId, subjectAllocationId, date, date);
        } catch (org.springframework.dao.EmptyResultDataAccessException ex) {
            throw new ResourceNotFoundException("The subject allocation is no longer active. Refresh the timetable and ask your institution Admin to review the current allocation.");
        }
        UUID sessionId = (UUID) target.get("academic_session_id");
        if (department != null && !department.equals(allocationDepartment(tenantId, institutionId, subjectAllocationId, sessionId))) {
            throw new ResourceNotFoundException("The subject allocation is not available in your department.");
        }
        UUID assignedTeacher = (UUID) target.get("staff_profile_id");
        Set<UUID> absentUsers = attendanceReadPort.staffAwayOn(tenantId, institutionId, date).stream()
                .map(com.edu360.api.attendance.SubstitutePlanningAttendanceReadPort.StaffAway::staffUserId)
                .filter(Objects::nonNull).collect(java.util.stream.Collectors.toSet());
        Set<UUID> onLeave = leaveReadPort.approvedLeavePeriods(tenantId, institutionId, date, date).stream()
                .map(StaffLeaveReadPort.ApprovedLeavePeriod::staffProfileId).collect(java.util.stream.Collectors.toSet());
        List<Map<String, Object>> candidates = jdbc.queryForList("""
            SELECT DISTINCT sp.staff_profile_id,sp.user_account_id,sp.full_name,st.designation,st.department_id,st.staff_assignment_id
              FROM app.subject_allocation sa
              JOIN app.course_offering co ON co.tenant_id=sa.tenant_id AND co.institution_id=sa.institution_id
               AND co.course_offering_id=sa.course_offering_id
              JOIN app.staff_assignment st ON st.tenant_id=sa.tenant_id AND st.staff_assignment_id=sa.staff_assignment_id
              JOIN app.staff_profile sp ON sp.tenant_id=st.tenant_id AND sp.staff_profile_id=st.staff_profile_id
              LEFT JOIN app.semester sem ON sem.tenant_id=co.tenant_id AND sem.institution_id=co.institution_id AND sem.semester_id=co.semester_id
              LEFT JOIN app.program_year py ON py.tenant_id=sem.tenant_id AND py.institution_id=sem.institution_id AND py.program_year_id=sem.program_year_id
              LEFT JOIN app.program pr ON pr.tenant_id=py.tenant_id AND pr.institution_id=py.institution_id AND pr.program_id=py.program_id
             WHERE sa.tenant_id=? AND sa.institution_id=? AND co.academic_session_id=?
               AND co.subject_id=(SELECT subject_id FROM app.subject_allocation target
                 JOIN app.course_offering offering ON offering.tenant_id=target.tenant_id
                  AND offering.institution_id=target.institution_id AND offering.course_offering_id=target.course_offering_id
                 WHERE target.tenant_id=? AND target.institution_id=? AND target.subject_allocation_id=?)
               AND sa.status='ACTIVE' AND st.status='ACTIVE' AND sp.employment_status='ACTIVE'
               AND st.effective_from<=? AND (st.effective_to IS NULL OR st.effective_to>=?)
               AND (?::uuid IS NULL OR pr.department_id=?)
             ORDER BY sp.full_name
            """, tenantId, institutionId, sessionId, tenantId, institutionId, subjectAllocationId,
                date, date, department, department);
        UUID suggestionBatchId = UUID.randomUUID();
        List<Map<String, Object>> suggestions = new ArrayList<>();
        Set<UUID> suggestedProfiles = new HashSet<>();
        for (Map<String, Object> candidate : candidates) {
            UUID profileId = (UUID) candidate.get("staff_profile_id");
            if (!suggestedProfiles.add(profileId)) continue;
            UUID userId = (UUID) candidate.get("user_account_id");
            if (profileId.equals(assignedTeacher) || onLeave.contains(profileId)
                    || (userId != null && absentUsers.contains(userId))
                    || !availableAsSubstitute(tenantId, institutionId, sessionId, profileId, date, periodNo)) continue;
            UUID suggestionId = UUID.randomUUID();
            jdbc.update("""
                INSERT INTO app.timetable_substitute_suggestion
                 (tenant_id,suggestion_id,suggestion_batch_id,institution_id,academic_session_id,
                  subject_allocation_id,absent_date,period_no,suggested_staff_profile_id,status,
                  created_by,updated_by)
                VALUES (?,?,?,?,?,?,?,?,?,'SUGGESTED',?,?)
                """, tenantId, suggestionId, suggestionBatchId, institutionId, sessionId,
                    subjectAllocationId, date, periodNo, profileId, actor.userAccountId(), actor.userAccountId());
            suggestions.add(Map.of("suggestionId", suggestionId, "suggestionBatchId", suggestionBatchId,
                    "staffProfileId", profileId, "staffAssignmentId", candidate.get("staff_assignment_id"), "fullName", candidate.get("full_name"),
                    "designation", candidate.get("designation"), "availability", "Available for this period"));
        }
        return suggestions;
    }

    private boolean availableAsSubstitute(UUID tenantId, UUID institutionId, UUID sessionId,
            UUID staffProfileId, LocalDate date, int periodNo) {
        int day = date.getDayOfWeek().getValue();
        int maxPerDay = 6;
        int maxPerWeek = 30;
        try {
            Map<String, Object> row = jdbc.queryForMap("""
                SELECT working_days,unavailable_slots::text AS unavailable_slots,
                       max_periods_per_day,max_periods_per_week
                  FROM app.teacher_availability
                 WHERE tenant_id=? AND institution_id=? AND academic_session_id=? AND staff_profile_id=?
                """, tenantId, institutionId, sessionId, staffProfileId);
            Set<Integer> workingDays = readSmallIntSet(row.get("working_days"));
            if (!workingDays.contains(day)) return false;
            List<UnavailablePeriod> unavailable = mapper.readValue(String.valueOf(row.get("unavailable_slots")),
                    new TypeReference<List<UnavailablePeriod>>() {});
            if (unavailable.stream().anyMatch(p -> p.dayOfWeek()==day && p.periodNo()==periodNo)) return false;
            maxPerDay = ((Number) row.get("max_periods_per_day")).intValue();
            maxPerWeek = ((Number) row.get("max_periods_per_week")).intValue();
        } catch (org.springframework.dao.EmptyResultDataAccessException ex) {
            if (day > 5) return false;
        } catch (Exception ex) {
            throw new IllegalStateException("Teacher availability could not be checked for substitute planning.", ex);
        }
        Integer daily = jdbc.queryForObject("""
            SELECT count(*) FROM app.timetable_slot
             WHERE tenant_id=? AND institution_id=? AND teacher_id=? AND day_of_week=?
               AND status IN ('DRAFT','PUBLISHED') AND valid_from<=?
               AND (valid_to IS NULL OR valid_to>=?)
            """, Integer.class, tenantId, institutionId, staffProfileId, day, date, date);
        Integer samePeriod = jdbc.queryForObject("""
            SELECT count(*) FROM app.timetable_slot
             WHERE tenant_id=? AND institution_id=? AND teacher_id=? AND day_of_week=? AND period_no=?
               AND status IN ('DRAFT','PUBLISHED') AND valid_from<=?
               AND (valid_to IS NULL OR valid_to>=?)
            """, Integer.class, tenantId, institutionId, staffProfileId, day, periodNo, date, date);
        Integer weekly = jdbc.queryForObject("""
            SELECT count(*) FROM app.timetable_slot
             WHERE tenant_id=? AND institution_id=? AND academic_session_id=? AND teacher_id=?
               AND status IN ('DRAFT','PUBLISHED') AND valid_from<=?
               AND (valid_to IS NULL OR valid_to>=?)
            """, Integer.class, tenantId, institutionId, sessionId, staffProfileId, date, date);
        return (samePeriod == null || samePeriod == 0)
                && (daily == null || daily < maxPerDay) && (weekly == null || weekly < maxPerWeek);
    }

    private void validateDraftConflicts(UUID tenantId, UUID institutionId, UUID runId, UUID sessionId,
            String scopeType, UUID sectionId, UUID teacherId, UUID departmentId, LocalDate from, LocalDate through) {
        Integer internal = jdbc.queryForObject("""
            SELECT count(*) FROM app.timetable_slot a
              JOIN app.timetable_slot b ON b.tenant_id=a.tenant_id AND b.institution_id=a.institution_id
               AND b.generation_run_id=a.generation_run_id AND b.timetable_slot_id>a.timetable_slot_id
               AND b.day_of_week=a.day_of_week
               AND tsrange(date '2000-01-03'+a.start_time,date '2000-01-03'+a.end_time,'[)')
                   && tsrange(date '2000-01-03'+b.start_time,date '2000-01-03'+b.end_time,'[)')
               AND (a.teacher_id=b.teacher_id OR (a.room_id IS NOT NULL AND a.room_id=b.room_id)
                 OR (a.section_id IS NOT NULL AND a.section_id=b.section_id)
                 OR (a.subject_group_id IS NOT NULL AND a.subject_group_id=b.subject_group_id))
             WHERE a.tenant_id=? AND a.institution_id=? AND a.generation_run_id=?
            """, Integer.class, tenantId, institutionId, runId);
        if (internal != null && internal > 0) throw rule("TIMETABLE_DRAFT_CONFLICT", "The draft contains overlapping teacher, room or class periods. Generate a new draft before publishing.");
        String replacement = replacementConflictPredicate(scopeType, departmentId);
        String clashSql = """
            SELECT count(*) FROM app.timetable_slot n JOIN app.timetable_slot o
              ON o.tenant_id=n.tenant_id AND o.institution_id=n.institution_id
             AND o.academic_session_id=n.academic_session_id AND o.day_of_week=n.day_of_week
             AND tsrange(date '2000-01-03'+o.start_time,date '2000-01-03'+o.end_time,'[)')
                 && tsrange(date '2000-01-03'+n.start_time,date '2000-01-03'+n.end_time,'[)')
             AND o.timetable_slot_id<>n.timetable_slot_id
             AND o.status IN ('DRAFT','PUBLISHED')
             AND (o.teacher_id=n.teacher_id OR (n.room_id IS NOT NULL AND o.room_id=n.room_id)
               OR (n.section_id IS NOT NULL AND o.section_id=n.section_id)
               OR (n.subject_group_id IS NOT NULL AND o.subject_group_id=n.subject_group_id))
             AND o.valid_from<=COALESCE(n.valid_to,n.valid_from)
             AND (o.valid_to IS NULL OR o.valid_to>=n.valid_from)
             WHERE n.tenant_id=? AND n.institution_id=? AND n.generation_run_id=?
               AND o.generation_run_id IS DISTINCT FROM n.generation_run_id
            """ + replacement;
        List<Object> args = new ArrayList<>(List.of(tenantId, institutionId, runId));
        if ("SECTION".equals(scopeType)) args.add(sectionId);
        if ("TEACHER".equals(scopeType)) args.add(teacherId);
        if (departmentId != null && !"ALL".equals(scopeType)) args.add(departmentId);
        Integer external = jdbc.queryForObject(clashSql, Integer.class, args.toArray());
        if (external != null && external > 0) throw rule("TIMETABLE_DRAFT_CONFLICT", "A teacher, room or class is already booked outside the selected regeneration scope. Keep the existing period or choose another slot.");
        Integer pinned = jdbc.queryForObject("""
            SELECT count(*) FROM app.timetable_slot ts JOIN app.timetable_pin p
              ON p.tenant_id=ts.tenant_id AND p.institution_id=ts.institution_id
             AND p.academic_session_id=ts.academic_session_id AND p.status='ACTIVE'
             AND p.day_of_week=ts.day_of_week AND p.period_no=ts.period_no
             AND p.subject_allocation_id IS DISTINCT FROM ts.subject_allocation_id
             AND ((p.section_id IS NOT DISTINCT FROM ts.section_id
                   AND p.subject_group_id IS NOT DISTINCT FROM ts.subject_group_id)
                  OR (p.room_id IS NOT NULL AND p.room_id=ts.room_id))
             WHERE ts.tenant_id=? AND ts.institution_id=? AND ts.generation_run_id=?
            """, Integer.class, tenantId, institutionId, runId);
        if (pinned != null && pinned > 0) throw rule("TIMETABLE_PIN_CONFLICT", "A generated period uses a class time reserved for a fixed event. Move the lesson or update the fixed period before publishing.");
        Integer missingPinnedLessons = jdbc.queryForObject("""
            SELECT count(*) FROM app.timetable_pin p
             WHERE p.tenant_id=? AND p.institution_id=? AND p.academic_session_id=?
               AND p.status='ACTIVE' AND p.subject_allocation_id IS NOT NULL
               AND EXISTS(SELECT 1 FROM app.timetable_slot in_scope
                 WHERE in_scope.tenant_id=p.tenant_id AND in_scope.institution_id=p.institution_id
                   AND in_scope.generation_run_id=? AND in_scope.subject_allocation_id=p.subject_allocation_id)
               AND NOT EXISTS(SELECT 1 FROM app.timetable_slot placed
                 WHERE placed.tenant_id=p.tenant_id AND placed.institution_id=p.institution_id
                   AND placed.generation_run_id=? AND placed.subject_allocation_id=p.subject_allocation_id
                   AND placed.day_of_week=p.day_of_week AND placed.period_no=p.period_no
                   AND (p.room_id IS NULL OR placed.room_id=p.room_id))
            """, Integer.class, tenantId, institutionId, sessionId, runId, runId);
        if (missingPinnedLessons != null && missingPinnedLessons > 0) {
            throw rule("TIMETABLE_PIN_NOT_HONOURED", "A fixed lesson was moved from its reserved period. Restore the pinned lesson or update the fixed period before publishing.");
        }
        validateDemandCoverageAndLimits(tenantId, institutionId, runId, sessionId,
                scopeType, sectionId, teacherId, departmentId, from, through);
        validateCurrentPeriodStructure(tenantId, institutionId, runId, sessionId,
                scopeType, sectionId, teacherId, departmentId, from, through);
        List<Map<String, Object>> runSlots = jdbc.queryForList("""
            SELECT teacher_id,day_of_week,period_no FROM app.timetable_slot
             WHERE tenant_id=? AND institution_id=? AND generation_run_id=?
            """, tenantId, institutionId, runId);
        Map<UUID, AvailabilityData> availability = loadAvailability(tenantId, institutionId, sessionId);
        for (Map<String, Object> slot : runSlots) {
            UUID teacher = (UUID) slot.get("teacher_id");
            int day = ((Number) slot.get("day_of_week")).intValue();
            int period = ((Number) slot.get("period_no")).intValue();
            AvailabilityData rule = availability.get(teacher);
            if (rule != null && (!rule.workingDays().contains(day) || rule.unavailable().contains(day + ":" + period))) {
                throw rule("TIMETABLE_AVAILABILITY_CHANGED", "A teacher is no longer available for one of the draft periods. Regenerate the timetable using the latest availability.");
            }
        }
    }

    private void validateCurrentPeriodStructure(UUID tenantId, UUID institutionId, UUID runId,
            UUID sessionId, String scopeType, UUID sectionId, UUID teacherId, UUID departmentId,
            LocalDate validFrom, LocalDate validThrough) {
        UUID sectionScope = "SECTION".equals(scopeType) ? sectionId : null;
        UUID teacherScope = "TEACHER".equals(scopeType) ? teacherId : null;
        List<AllocationData> allocations = activeAllocations(tenantId, institutionId, sessionId,
                sectionScope, teacherScope, departmentId, validFrom, validThrough);
        Map<UUID, Set<String>> validCells = new HashMap<>();
        Map<UUID, AllocationData> currentAllocations = new HashMap<>();
        for (AllocationData allocation : allocations) {
            currentAllocations.put(allocation.allocationId(), allocation);
            PeriodData data = periodData(tenantId, institutionId, sessionId, allocation);
            Set<String> keys = new HashSet<>();
            for (TimetableConstraintSolver.Cell cell : data.cells()) {
                keys.add(cell.dayOfWeek() + "|" + cell.periodNo() + "|" + cell.startTime() + "|" + cell.endTime());
            }
            validCells.put(allocation.allocationId(), keys);
        }
        List<Map<String, Object>> slots = jdbc.queryForList("""
            SELECT subject_allocation_id,section_id,subject_group_id,day_of_week,period_no,start_time,end_time
              FROM app.timetable_slot
             WHERE tenant_id=? AND institution_id=? AND generation_run_id=? AND status='DRAFT'
            """, tenantId, institutionId, runId);
        for (Map<String, Object> slot : slots) {
            UUID allocationId = (UUID) slot.get("subject_allocation_id");
            AllocationData allocation = currentAllocations.get(allocationId);
            String key = ((Number) slot.get("day_of_week")).intValue() + "|"
                    + ((Number) slot.get("period_no")).intValue() + "|"
                    + slot.get("start_time") + "|" + slot.get("end_time");
            if (allocation == null
                    || !Objects.equals(allocation.sectionId(), slot.get("section_id"))
                    || !Objects.equals(allocation.subjectGroupId(), slot.get("subject_group_id"))
                    || !validCells.getOrDefault(allocationId, Set.of()).contains(key)) {
                throw rule("TIMETABLE_PERIOD_STRUCTURE_CHANGED",
                        "The bell schedule changed after this draft was generated. Review the current period structure and generate a new draft.");
            }
        }
    }

    private List<AllocationData> activeAllocations(UUID tenantId, UUID institutionId, UUID sessionId,
            UUID sectionScope, UUID teacherScope, UUID departmentScope, LocalDate validFrom, LocalDate validThrough) {
        String departmentFilter = departmentScope == null ? "" : " AND pr.department_id=?";
        List<Object> args = new ArrayList<>(List.of(tenantId, institutionId, sessionId, validFrom, validThrough));
        if (sectionScope != null) args.add(sectionScope);
        if (teacherScope != null) args.add(teacherScope);
        if (departmentScope != null) args.add(departmentScope);
        String sectionFilter = sectionScope == null ? "" : " AND sa.section_id=?";
        String teacherFilter = teacherScope == null ? "" : " AND st.staff_profile_id=?";
        return jdbc.query("""
            SELECT sa.subject_allocation_id,sa.section_id,sa.subject_group_id,st.staff_profile_id,
                   sp.user_account_id,sp.full_name,co.subject_id,sub.subject_name,
                   COALESCE(sec.class_id,co.class_id) AS class_id,
                   COALESCE(sec.semester_id,co.semester_id) AS semester_id,pr.department_id
              FROM app.subject_allocation sa
              JOIN app.course_offering co ON co.tenant_id=sa.tenant_id AND co.institution_id=sa.institution_id
               AND co.course_offering_id=sa.course_offering_id
              JOIN app.subject sub ON sub.tenant_id=co.tenant_id AND sub.subject_id=co.subject_id
              JOIN app.staff_assignment st ON st.tenant_id=sa.tenant_id AND st.staff_assignment_id=sa.staff_assignment_id
              JOIN app.staff_profile sp ON sp.tenant_id=st.tenant_id AND sp.staff_profile_id=st.staff_profile_id
              LEFT JOIN app.section sec ON sec.tenant_id=sa.tenant_id AND sec.institution_id=sa.institution_id AND sec.section_id=sa.section_id
              LEFT JOIN app.semester sem ON sem.tenant_id=co.tenant_id AND sem.institution_id=co.institution_id
               AND sem.semester_id=COALESCE(sec.semester_id,co.semester_id)
              LEFT JOIN app.program_year py ON py.tenant_id=sem.tenant_id AND py.institution_id=sem.institution_id
               AND py.program_year_id=sem.program_year_id
              LEFT JOIN app.program pr ON pr.tenant_id=py.tenant_id AND pr.institution_id=py.institution_id AND pr.program_id=py.program_id
             WHERE sa.tenant_id=? AND sa.institution_id=? AND co.academic_session_id=?
               AND st.effective_from<=? AND (st.effective_to IS NULL OR st.effective_to>=?)
               AND sa.status='ACTIVE' AND st.status='ACTIVE' AND sp.employment_status='ACTIVE'
            """ + sectionFilter + teacherFilter + departmentFilter + " ORDER BY sub.subject_name,sa.subject_allocation_id",
            (rs, n) -> new AllocationData(rs.getObject("subject_allocation_id", UUID.class),
                    rs.getObject("section_id", UUID.class), rs.getObject("subject_group_id", UUID.class),
                    rs.getObject("staff_profile_id", UUID.class), rs.getObject("user_account_id", UUID.class),
                    rs.getString("full_name"), rs.getObject("subject_id", UUID.class), rs.getString("subject_name"),
                    rs.getObject("class_id", UUID.class), rs.getObject("semester_id", UUID.class),
                    rs.getObject("department_id", UUID.class)), args.toArray());
    }

    private Map<UUID, Map<String, Object>> requirementRows(UUID tenantId, UUID institutionId, UUID sessionId) {
        Map<UUID, Map<String, Object>> result = new HashMap<>();
        jdbc.queryForList("""
            SELECT subject_allocation_id,periods_per_week,max_per_day,needs_double_period,
                   preferred_part_of_day,required_room_kind
              FROM app.subject_weekly_requirement
             WHERE tenant_id=? AND institution_id=? AND academic_session_id=?
            """, tenantId, institutionId, sessionId).forEach(row ->
                result.put((UUID) row.get("subject_allocation_id"), row));
        return result;
    }

    private PeriodData periodData(UUID tenantId, UUID institutionId, UUID sessionId, AllocationData allocation) {
        Map<String, Object> structure = null;
        if (allocation.classId() != null) {
            List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT ps.period_structure_id,ps.working_days
                  FROM app.period_structure ps
                  JOIN app.class_group_member gm ON gm.tenant_id=ps.tenant_id AND gm.institution_id=ps.institution_id
                   AND gm.academic_session_id=ps.academic_session_id AND gm.class_group_id=ps.class_group_id
                 WHERE ps.tenant_id=? AND ps.institution_id=? AND ps.academic_session_id=?
                   AND gm.class_id=? AND ps.institution_type='SCHOOL'
                 ORDER BY ps.structure_name LIMIT 1
                """, tenantId, institutionId, sessionId, allocation.classId());
            if (!rows.isEmpty()) structure = rows.get(0);
        } else if (allocation.semesterId() != null) {
            List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT ps.period_structure_id,ps.working_days
                  FROM app.period_structure ps
                  JOIN app.semester sem ON sem.tenant_id=ps.tenant_id AND sem.institution_id=ps.institution_id
                   AND sem.semester_id=?
                  JOIN app.program_year py ON py.tenant_id=sem.tenant_id AND py.institution_id=sem.institution_id
                   AND py.program_year_id=sem.program_year_id
                 WHERE ps.tenant_id=? AND ps.institution_id=? AND ps.academic_session_id=?
                   AND ps.institution_type='COLLEGE' AND ps.program_id=py.program_id
                   AND (ps.program_year_id IS NULL OR ps.program_year_id=py.program_year_id)
                   AND (ps.semester_id IS NULL OR ps.semester_id=sem.semester_id)
                 ORDER BY (ps.semester_id IS NOT NULL) DESC,(ps.program_year_id IS NOT NULL) DESC
                 LIMIT 1
                """, allocation.semesterId(), tenantId, institutionId, sessionId);
            if (!rows.isEmpty()) structure = rows.get(0);
        }
        if (structure == null) return new PeriodData(Set.of(), List.of());
        UUID structureId = (UUID) structure.get("period_structure_id");
        Set<Integer> days = readSmallIntSet(structure.get("working_days"));
        List<Map<String, Object>> periods = jdbc.queryForList("""
            SELECT period_no,start_time,end_time FROM app.period_slot
             WHERE tenant_id=? AND institution_id=? AND period_structure_id=? AND is_break=false
             ORDER BY slot_order
            """, tenantId, institutionId, structureId);
        List<TimetableConstraintSolver.Cell> cells = new ArrayList<>();
        for (Integer day : days) for (Map<String, Object> period : periods) {
            cells.add(new TimetableConstraintSolver.Cell(day, ((Number) period.get("period_no")).intValue(),
                    period.get("start_time").toString(), period.get("end_time").toString()));
        }
        // A half day (for example Saturday) holds only its first N periods: drop the later cells for that weekday.
        Map<Integer, Integer> halfDays = new HashMap<>();
        jdbc.query("""
            SELECT day_of_week, min(half_day_periods) FROM app.weekly_off_rule
             WHERE tenant_id=? AND institution_id=? AND day_type='HALF_DAY' AND occurrence='ALL'
               AND half_day_periods IS NOT NULL
               AND effective_from<=current_date AND (effective_to IS NULL OR effective_to>=current_date)
             GROUP BY day_of_week
            """, rs -> { halfDays.put(rs.getInt(1), rs.getInt(2)); }, tenantId, institutionId);
        if (!halfDays.isEmpty()) {
            cells.removeIf(cell -> halfDays.containsKey(cell.dayOfWeek()) && cell.periodNo() > halfDays.get(cell.dayOfWeek()));
        }
        return new PeriodData(Set.copyOf(days), List.copyOf(cells));
    }

    private Map<UUID, TimetableConstraintSolver.TeacherLimit> teacherLimits(UUID tenantId, UUID institutionId,
            UUID sessionId, LocalDate from, LocalDate through, Map<UUID, Set<Integer>> defaultDays) {
        Map<UUID, AvailabilityData> stored = loadAvailability(tenantId, institutionId, sessionId);
        Map<UUID, TimetableConstraintSolver.TeacherLimit> result = new HashMap<>();
        Set<UUID> teachers = new HashSet<>(defaultDays.keySet());
        teachers.addAll(stored.keySet());
        for (UUID teacher : teachers) {
            AvailabilityData row = stored.get(teacher);
            Set<Integer> days = row == null ? defaultDays.getOrDefault(teacher, Set.of(1, 2, 3, 4, 5)) : row.workingDays();
            Set<String> unavailable = new HashSet<>(row == null ? Set.of() : row.unavailable());
            result.put(teacher, new TimetableConstraintSolver.TeacherLimit(days, unavailable,
                    row == null ? 6 : row.maxPerDay(), row == null ? 30 : row.maxPerWeek()));
        }
        return result;
    }

    private Map<UUID, AvailabilityData> loadAvailability(UUID tenantId, UUID institutionId, UUID sessionId) {
        Map<UUID, AvailabilityData> result = new HashMap<>();
        jdbc.query("""
            SELECT staff_profile_id,working_days,unavailable_slots::text AS unavailable_slots,
                   max_periods_per_day,max_periods_per_week
              FROM app.teacher_availability
             WHERE tenant_id=? AND institution_id=? AND academic_session_id=?
            """, rs -> {
                UUID teacher = rs.getObject("staff_profile_id", UUID.class);
                try {
                    List<UnavailablePeriod> unavailable = mapper.readValue(rs.getString("unavailable_slots"),
                            new TypeReference<List<UnavailablePeriod>>() {});
                    Set<String> pairs = new HashSet<>();
                    for (UnavailablePeriod pair : unavailable) pairs.add(pair.dayOfWeek() + ":" + pair.periodNo());
                    result.put(teacher, new AvailabilityData(readSmallIntSet(rs.getArray("working_days")),
                            Set.copyOf(pairs), rs.getInt("max_periods_per_day"), rs.getInt("max_periods_per_week")));
                } catch (Exception ex) {
                    throw new IllegalStateException("Saved teacher availability could not be read.", ex);
                }
            }, tenantId, institutionId, sessionId);
        return result;
    }

    private List<TimetableConstraintSolver.Pin> loadPinsForSolver(UUID tenantId, UUID institutionId,
            UUID sessionId, List<TimetableConstraintSolver.Demand> demands) {
        Set<UUID> inScope = demands.stream().map(TimetableConstraintSolver.Demand::allocationId).collect(java.util.stream.Collectors.toSet());
        return jdbc.query("""
            SELECT subject_allocation_id,section_id,subject_group_id,room_id,day_of_week,period_no,pin_label
              FROM app.timetable_pin WHERE tenant_id=? AND institution_id=? AND academic_session_id=? AND status='ACTIVE'
            """, (rs, n) -> {
                UUID allocation = rs.getObject("subject_allocation_id", UUID.class);
                if (allocation != null && !inScope.contains(allocation)) allocation = null;
                return new TimetableConstraintSolver.Pin(allocation, rs.getObject("section_id", UUID.class),
                        rs.getObject("subject_group_id", UUID.class), rs.getObject("room_id", UUID.class),
                        rs.getInt("day_of_week"), rs.getInt("period_no"), rs.getString("pin_label"));
            }, tenantId, institutionId, sessionId);
    }

    private List<TimetableConstraintSolver.Existing> existingSlots(UUID tenantId, UUID institutionId,
            UUID sessionId, LocalDate from, LocalDate through, String scopeType, UUID sectionScope,
            UUID teacherScope, UUID departmentScope) {
        List<Map<String, Object>> rows = jdbc.queryForList("""
            SELECT ts.section_id,ts.subject_group_id,ts.teacher_id,ts.room_id,ts.day_of_week,ts.period_no,
                   ts.start_time,ts.end_time,ts.status,ts.generation_run_id,pr.department_id
              FROM app.timetable_slot ts
              LEFT JOIN app.subject_allocation sa ON sa.tenant_id=ts.tenant_id AND sa.institution_id=ts.institution_id
               AND sa.subject_allocation_id=ts.subject_allocation_id
              LEFT JOIN app.course_offering co ON co.tenant_id=sa.tenant_id AND co.institution_id=sa.institution_id
               AND co.course_offering_id=sa.course_offering_id
              LEFT JOIN app.semester sem ON sem.tenant_id=co.tenant_id AND sem.institution_id=co.institution_id AND sem.semester_id=co.semester_id
              LEFT JOIN app.program_year py ON py.tenant_id=sem.tenant_id AND py.institution_id=sem.institution_id AND py.program_year_id=sem.program_year_id
              LEFT JOIN app.program pr ON pr.tenant_id=py.tenant_id AND pr.institution_id=py.institution_id AND pr.program_id=py.program_id
             WHERE ts.tenant_id=? AND ts.institution_id=? AND ts.academic_session_id=?
               AND ts.status IN ('DRAFT','PUBLISHED') AND ts.valid_from<=?
               AND (ts.valid_to IS NULL OR ts.valid_to>=?)
            """, tenantId, institutionId, sessionId, through == null ? from : through, from);
        List<TimetableConstraintSolver.Existing> result = new ArrayList<>();
        for (Map<String, Object> row : rows) {
            String status = String.valueOf(row.get("status"));
            UUID section = (UUID) row.get("section_id");
            UUID teacher = (UUID) row.get("teacher_id");
            UUID slotDepartment = (UUID) row.get("department_id");
            boolean sameDepartment = departmentScope == null || departmentScope.equals(slotDepartment);
            boolean replaceableStatus = "PUBLISHED".equals(status)
                    || ("DRAFT".equals(status) && row.get("generation_run_id") != null);
            boolean replacing = replaceableStatus && (
                    ("ALL".equals(scopeType) && departmentScope == null)
                    || ("DEPARTMENT".equals(scopeType) && sameDepartment)
                    || ("SECTION".equals(scopeType) && sameDepartment && sectionScope != null && sectionScope.equals(section))
                    || ("TEACHER".equals(scopeType) && sameDepartment && teacherScope != null && teacherScope.equals(teacher)));
            if (replacing) continue;
            result.add(new TimetableConstraintSolver.Existing(section, (UUID) row.get("subject_group_id"),
                    teacher, (UUID) row.get("room_id"), ((Number) row.get("day_of_week")).intValue(),
                    ((Number) row.get("period_no")).intValue(), row.get("start_time").toString(),
                    row.get("end_time").toString()));
        }
        return result;
    }

    private String inputsHash(GenerateInput input, LocalDate effectiveThrough, String effectiveScopeType, UUID departmentScope,
            List<TimetableConstraintSolver.Demand> demands,
            Map<UUID, List<TimetableConstraintSolver.Cell>> cells,
            Map<UUID, TimetableConstraintSolver.TeacherLimit> limits,
            List<TimetableConstraintSolver.Pin> pins, List<TimetableConstraintSolver.Existing> existing,
            List<TimetableConstraintSolver.Room> rooms) {
        StringBuilder canonical = new StringBuilder().append(input.institutionId()).append('|')
                .append(input.academicSessionId()).append('|').append(input.validFrom()).append('|')
                .append(effectiveThrough).append('|').append(input.seed()).append('|')
                .append(effectiveScopeType).append('|').append(input.scopeId()).append('|').append(departmentScope);
        demands.stream().sorted(Comparator.comparing(d -> d.allocationId().toString()))
                .forEach(d -> canonical.append('|').append(d));
        cells.entrySet().stream().sorted(Map.Entry.comparingByKey())
                .forEach(e -> e.getValue().stream().sorted(Comparator.comparingInt(TimetableConstraintSolver.Cell::dayOfWeek)
                        .thenComparingInt(TimetableConstraintSolver.Cell::periodNo)
                        .thenComparing(TimetableConstraintSolver.Cell::startTime)
                        .thenComparing(TimetableConstraintSolver.Cell::endTime)).forEach(c -> canonical.append('|').append(e.getKey()).append(':').append(c)));
        limits.entrySet().stream().sorted(Map.Entry.comparingByKey()).forEach(e -> {
            canonical.append('|').append(e.getKey()).append(':')
                    .append(e.getValue().workingDays().stream().sorted().toList()).append(':')
                    .append(e.getValue().unavailableSlots().stream().sorted().toList()).append(':')
                    .append(e.getValue().maxPeriodsPerDay()).append(':').append(e.getValue().maxPeriodsPerWeek());
        });
        pins.stream().sorted(Comparator.comparing((TimetableConstraintSolver.Pin p) -> String.valueOf(p.allocationId()))
                .thenComparingInt(TimetableConstraintSolver.Pin::dayOfWeek)
                .thenComparingInt(TimetableConstraintSolver.Pin::periodNo)
                .thenComparing(p -> String.valueOf(p.roomId()))
                .thenComparing(p -> String.valueOf(p.sectionId()))
                .thenComparing(p -> String.valueOf(p.subjectGroupId()))).forEach(p -> canonical.append('|').append(p));
        existing.stream().sorted(Comparator.comparingInt(TimetableConstraintSolver.Existing::dayOfWeek)
                .thenComparingInt(TimetableConstraintSolver.Existing::periodNo)
                .thenComparing(s -> String.valueOf(s.teacherId()))
                .thenComparing(s -> String.valueOf(s.roomId()))
                .thenComparing(s -> String.valueOf(s.sectionId()))
                .thenComparing(s -> String.valueOf(s.subjectGroupId()))
                .thenComparing(TimetableConstraintSolver.Existing::startTime)
                .thenComparing(TimetableConstraintSolver.Existing::endTime)).forEach(s -> canonical.append('|').append(s));
        rooms.stream().sorted(Comparator.comparing(r -> r.roomId().toString()))
                .forEach(room -> canonical.append('|').append(room));
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(canonical.toString().getBytes(StandardCharsets.UTF_8)));
        } catch (Exception ex) {
            throw new IllegalStateException("The timetable input fingerprint could not be created.", ex);
        }
    }

    private UUID allocationDepartment(UUID tenantId, UUID institutionId, UUID allocationId, UUID sessionId) {
        List<UUID> values = jdbc.query("""
            SELECT pr.department_id FROM app.subject_allocation sa
              JOIN app.course_offering co ON co.tenant_id=sa.tenant_id AND co.institution_id=sa.institution_id
               AND co.course_offering_id=sa.course_offering_id
              LEFT JOIN app.semester sem ON sem.tenant_id=co.tenant_id AND sem.institution_id=co.institution_id
               AND sem.semester_id=co.semester_id
              LEFT JOIN app.program_year py ON py.tenant_id=sem.tenant_id AND py.institution_id=sem.institution_id
               AND py.program_year_id=sem.program_year_id
              LEFT JOIN app.program pr ON pr.tenant_id=py.tenant_id AND pr.institution_id=py.institution_id AND pr.program_id=py.program_id
             WHERE sa.tenant_id=? AND sa.institution_id=? AND sa.subject_allocation_id=?
               AND sa.status='ACTIVE' AND (?::uuid IS NULL OR co.academic_session_id=?)
            """, (rs, n) -> rs.getObject(1, UUID.class), tenantId, institutionId, allocationId, sessionId, sessionId);
        if (values.isEmpty()) throw new ResourceNotFoundException("The active subject allocation was not found. Refresh allocations and ask your institution Admin to review the current allocation.");
        return values.get(0);
    }

    private UUID groupDepartment(UUID tenantId, UUID institutionId, UUID groupId) {
        if (groupId == null) return null;
        return jdbc.query("""
            SELECT pr.department_id FROM app.subject_group sg
              JOIN app.course_offering co ON co.tenant_id=sg.tenant_id AND co.institution_id=sg.institution_id
               AND co.course_offering_id=sg.course_offering_id
              LEFT JOIN app.semester sem ON sem.tenant_id=co.tenant_id AND sem.institution_id=co.institution_id AND sem.semester_id=co.semester_id
              LEFT JOIN app.program_year py ON py.tenant_id=sem.tenant_id AND py.institution_id=sem.institution_id AND py.program_year_id=sem.program_year_id
              LEFT JOIN app.program pr ON pr.tenant_id=py.tenant_id AND pr.institution_id=py.institution_id AND pr.program_id=py.program_id
             WHERE sg.tenant_id=? AND sg.institution_id=? AND sg.subject_group_id=?
            """, rs -> rs.next() ? rs.getObject(1, UUID.class) : null, tenantId, institutionId, groupId);
    }

    private UUID sectionDepartment(UUID tenantId, UUID institutionId, UUID sectionId) {
        return jdbc.query("""
            SELECT pr.department_id FROM app.section sec
              LEFT JOIN app.semester sem ON sem.tenant_id=sec.tenant_id AND sem.institution_id=sec.institution_id AND sem.semester_id=sec.semester_id
              LEFT JOIN app.program_year py ON py.tenant_id=sem.tenant_id AND py.institution_id=sem.institution_id AND py.program_year_id=sem.program_year_id
              LEFT JOIN app.program pr ON pr.tenant_id=py.tenant_id AND pr.institution_id=py.institution_id AND pr.program_id=py.program_id
             WHERE sec.tenant_id=? AND sec.institution_id=? AND sec.section_id=?
            """, rs -> rs.next() ? rs.getObject(1, UUID.class) : null, tenantId, institutionId, sectionId);
    }

    private UUID teacherDepartment(UUID tenantId, UUID institutionId, UUID staffProfileId) {
        return jdbc.query("""
            SELECT department_id FROM app.staff_assignment
             WHERE tenant_id=? AND institution_id=? AND staff_profile_id=? AND status='ACTIVE'
             ORDER BY effective_from DESC LIMIT 1
            """, rs -> rs.next() ? rs.getObject(1, UUID.class) : null, tenantId, institutionId, staffProfileId);
    }

    private UUID departmentForRun(UUID tenantId, UUID institutionId, UUID runId) {
        return jdbc.query("""
            SELECT pr.department_id FROM app.timetable_slot ts
              JOIN app.subject_allocation sa ON sa.tenant_id=ts.tenant_id AND sa.institution_id=ts.institution_id
               AND sa.subject_allocation_id=ts.subject_allocation_id
              JOIN app.course_offering co ON co.tenant_id=sa.tenant_id AND co.institution_id=sa.institution_id
               AND co.course_offering_id=sa.course_offering_id
              LEFT JOIN app.semester sem ON sem.tenant_id=co.tenant_id AND sem.institution_id=co.institution_id AND sem.semester_id=co.semester_id
              LEFT JOIN app.program_year py ON py.tenant_id=sem.tenant_id AND py.institution_id=sem.institution_id AND py.program_year_id=sem.program_year_id
              LEFT JOIN app.program pr ON pr.tenant_id=py.tenant_id AND pr.institution_id=py.institution_id AND pr.program_id=py.program_id
             WHERE ts.tenant_id=? AND ts.institution_id=? AND ts.generation_run_id=? LIMIT 1
            """, rs -> rs.next() ? rs.getObject(1, UUID.class) : null, tenantId, institutionId, runId);
    }

    private UserRoleAssignment authorize(UUID tenantId, TenantPrincipal actor, UUID institutionId, String action, UUID departmentId) {
        RbacPrincipal principal = new RbacPrincipal(tenantId, actor.userAccountId());
        UserRoleAssignment active = permissions.activeAssignment(principal)
                .orElseThrow(() -> new UnauthorizedException("An active role is required for timetable setup. Contact your institution Admin if your access needs review."));
        RbacScope scope = switch (active.getScopeType()) {
            case TENANT -> RbacScope.tenant();
            case INSTITUTION -> RbacScope.institution(institutionId);
            case DEPARTMENT -> {
                UUID targetDepartment = departmentId;
                if (targetDepartment == null || !targetDepartment.equals(active.getDepartmentId())) {
                    throw new UnauthorizedException("This timetable operation is outside your assigned department. Contact your institution Admin if your department assignment should be updated.");
                }
                yield RbacScope.department(institutionId, targetDepartment);
            }
        };
        permissions.authorize(principal, action, scope, RbacTarget.NONE);
        return active;
    }

    private LocalDate validateSessionWindow(UUID tenantId, UUID institutionId, UUID sessionId, LocalDate from, LocalDate through) {
        Map<String, Object> session = jdbc.queryForMap("""
            SELECT start_date,end_date FROM app.academic_session
             WHERE tenant_id=? AND academic_session_id=? AND (institution_id IS NULL OR institution_id=?)
            """, tenantId, sessionId, institutionId);
        LocalDate start = ((Date) session.get("start_date")).toLocalDate();
        LocalDate end = ((Date) session.get("end_date")).toLocalDate();
        if (from.isBefore(start) || from.isAfter(end) || (through != null && (through.isBefore(from) || through.isAfter(end)))) {
            java.time.format.DateTimeFormatter dmy = java.time.format.DateTimeFormatter.ofPattern("dd-MM-yyyy");
            throw rule("TIMETABLE_VALIDITY_OUTSIDE_SESSION", "The timetable dates must be inside the school year "
                    + session.get("session_label") + ", which runs from " + start.format(dmy) + " to " + end.format(dmy)
                    + ". Change the start date (or the end date under More options) and try again.");
        }
        return end;
    }

    private void validateWindow(LocalDate from, LocalDate through) {
        if (from == null || (through != null && through.isBefore(from))
                || (through != null && through.isAfter(from.plusYears(2)))) {
            throw rule("TIMETABLE_VALIDITY_INVALID", "Choose a valid timetable start and end date within a two-year period.");
        }
    }

    private String replacementPredicate(String scopeType, UUID departmentId) {
        String target = switch (scopeType) {
            case "SECTION" -> " AND ts.section_id=?";
            case "TEACHER" -> " AND ts.teacher_id=?";
            default -> "";
        };
        if (departmentId == null) return target;
        return target + " AND EXISTS(SELECT 1 FROM app.subject_allocation sa"
                + " JOIN app.course_offering co ON co.tenant_id=sa.tenant_id AND co.institution_id=sa.institution_id AND co.course_offering_id=sa.course_offering_id"
                + " LEFT JOIN app.semester sem ON sem.tenant_id=co.tenant_id AND sem.institution_id=co.institution_id AND sem.semester_id=co.semester_id"
                + " LEFT JOIN app.program_year py ON py.tenant_id=sem.tenant_id AND py.institution_id=sem.institution_id AND py.program_year_id=sem.program_year_id"
                + " LEFT JOIN app.program pr ON pr.tenant_id=py.tenant_id AND pr.institution_id=py.institution_id AND pr.program_id=py.program_id"
                + " WHERE sa.tenant_id=ts.tenant_id AND sa.institution_id=ts.institution_id"
                + " AND sa.subject_allocation_id=ts.subject_allocation_id AND pr.department_id=?)";
    }

    private String replacementConflictPredicate(String scopeType, UUID departmentId) {
        String target = switch (scopeType) {
            case "SECTION" -> " AND o.section_id=?";
            case "TEACHER" -> " AND o.teacher_id=?";
            case "DEPARTMENT" -> "";
            default -> "";
        };
        String replaceable = "(o.status='PUBLISHED' OR (o.status='DRAFT' AND o.generation_run_id IS NOT NULL))";
        if (departmentId == null) {
            return switch (scopeType) {
                case "ALL" -> " AND NOT " + replaceable;
                case "SECTION" -> " AND NOT (" + replaceable + " AND o.section_id=?)";
                case "TEACHER" -> " AND NOT (" + replaceable + " AND o.teacher_id=?)";
                default -> " AND NOT " + replaceable;
            };
        }
        return " AND NOT (" + replaceable + target
                + " AND EXISTS(SELECT 1 FROM app.subject_allocation sa"
                + " JOIN app.course_offering co ON co.tenant_id=sa.tenant_id AND co.institution_id=sa.institution_id AND co.course_offering_id=sa.course_offering_id"
                + " LEFT JOIN app.semester sem ON sem.tenant_id=co.tenant_id AND sem.institution_id=co.institution_id AND sem.semester_id=co.semester_id"
                + " LEFT JOIN app.program_year py ON py.tenant_id=sem.tenant_id AND py.institution_id=sem.institution_id AND py.program_year_id=sem.program_year_id"
                + " LEFT JOIN app.program pr ON pr.tenant_id=py.tenant_id AND pr.institution_id=py.institution_id AND pr.program_id=py.program_id"
                + " WHERE sa.tenant_id=o.tenant_id AND sa.institution_id=o.institution_id"
                + " AND sa.subject_allocation_id=o.subject_allocation_id AND pr.department_id=?))";
    }

    private void requireAdminPublisher(UUID tenantId, UserRoleAssignment assignment) {
        String roleCode = jdbc.queryForObject("""
            SELECT role_code FROM app.role_definition
             WHERE tenant_id=? AND role_definition_id=? AND status='ACTIVE'
            """, String.class, tenantId, assignment.getRoleDefinitionId());
        if (roleCode == null || !Set.of("SCHOOL_ADMIN", "COLLEGE_ADMIN", "UNIVERSITY_ADMIN")
                .contains(roleCode.toUpperCase(java.util.Locale.ROOT))) {
            throw new UnauthorizedException("Only an institution Admin can confirm publication of an automatic timetable draft. Ask your institution Admin to review and confirm the draft.");
        }
    }

    private UUID activeDepartment(UUID tenantId, TenantPrincipal actor) {
        UserRoleAssignment active = permissions.activeAssignment(new RbacPrincipal(tenantId, actor.userAccountId()))
                .orElseThrow(() -> new UnauthorizedException("An active role is required for timetable access. Contact your institution Admin if your access needs review."));
        return "DEPARTMENT".equals(active.getScopeType().name()) ? active.getDepartmentId() : null;
    }

    private Map<String, Object> readJsonMap(Object value) {
        try {
            String json = value == null ? "{}" : value.toString();
            return mapper.readValue(json, new TypeReference<Map<String, Object>>() {});
        } catch (Exception ex) {
            throw new IllegalStateException("The saved timetable report could not be read.", ex);
        }
    }

    private Object[] replacementArgs(Object actor, UUID tenantId, UUID institutionId, UUID sessionId,
            String scopeType, UUID sectionId, UUID teacherId, UUID departmentId) {
        List<Object> args = new ArrayList<>();
        if (actor != null) args.add(actor);
        args.add(tenantId); args.add(institutionId); args.add(sessionId);
        if ("SECTION".equals(scopeType)) args.add(sectionId);
        if ("TEACHER".equals(scopeType)) args.add(teacherId);
        if (departmentId != null) args.add(departmentId);
        return args.toArray();
    }

    private Map<String, Object> message(String value) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("message", value);
        return row;
    }

    /**
     * Checks a school can see before the timetable is made (real school data showed both):
     * - a class/section that needs more periods than its week has can never fit: a blocking issue;
     * - one subject in one class given to several teachers (for example Maths by three teachers, 5 periods each):
     *   a warning only, because team teaching is real (decision 2026-12-08), but it is the usual cause of overload.
     */
    List<Map<String, Object>> setupChecks(UUID tenantId, List<AllocationData> allocations,
            List<TimetableConstraintSolver.Demand> demands,
            Map<UUID, List<TimetableConstraintSolver.Cell>> cellsByAllocation, Map<UUID, String> teacherNames,
            Map<UUID, String> labels, List<Map<String, Object>> configurationIssues) {
        Map<UUID, AllocationData> byId = new HashMap<>();
        for (AllocationData allocation : allocations) byId.put(allocation.allocationId(), allocation);
        Map<UUID, Integer> needed = new LinkedHashMap<>();
        Map<UUID, Set<String>> week = new HashMap<>();
        Map<String, List<TimetableConstraintSolver.Demand>> sameSubject = new LinkedHashMap<>();
        for (TimetableConstraintSolver.Demand demand : demands) {
            UUID target = demand.sectionId() != null ? demand.sectionId() : demand.subjectGroupId();
            if (target == null) continue;
            needed.merge(target, demand.periodsPerWeek(), Integer::sum);
            Set<String> cells = week.computeIfAbsent(target, ignored -> new HashSet<>());
            for (TimetableConstraintSolver.Cell cell : cellsByAllocation.getOrDefault(demand.allocationId(), List.of())) {
                cells.add(cell.dayOfWeek() + "|" + cell.periodNo());
            }
            sameSubject.computeIfAbsent(target + "|" + demand.subjectName(), ignored -> new ArrayList<>()).add(demand);
        }
        for (Map.Entry<UUID, Integer> entry : needed.entrySet()) {
            int available = week.getOrDefault(entry.getKey(), Set.of()).size();
            if (available > 0 && entry.getValue() > available) {
                String name = labelFor(tenantId, entry.getKey(), byId, demands, labels);
                Map<String, Object> issue = message(name + " needs " + entry.getValue() + " periods a week but its week has only "
                        + available + ". Lower some subjects' periods a week by " + (entry.getValue() - available) + ".");
                issue.put("kind", "SECTION_OVER_CAPACITY");
                issue.put("targetName", name);
                issue.put("needed", entry.getValue());
                issue.put("available", available);
                configurationIssues.add(issue);
            }
        }
        List<Map<String, Object>> warnings = new ArrayList<>();
        for (List<TimetableConstraintSolver.Demand> group : sameSubject.values()) {
            if (group.size() < 2) continue;
            TimetableConstraintSolver.Demand first = group.get(0);
            UUID target = first.sectionId() != null ? first.sectionId() : first.subjectGroupId();
            String name = labelFor(tenantId, target, byId, demands, labels);
            List<String> teachers = group.stream().map(d -> teacherNames.getOrDefault(d.teacherId(), "a teacher"))
                    .distinct().toList();
            int periods = group.stream().mapToInt(TimetableConstraintSolver.Demand::periodsPerWeek).sum();
            Map<String, Object> warning = message(name + " " + first.subjectName() + " is given to " + group.size()
                    + " teachers (" + String.join(", ", teachers) + "), " + periods + " periods a week in total."
                    + " If only one teacher should teach it, remove the others in Subjects and teachers.");
            warning.put("kind", "SAME_SUBJECT_SEVERAL_TEACHERS");
            warning.put("targetName", name);
            warning.put("subjectName", first.subjectName());
            warning.put("teachers", teachers);
            warning.put("periods", periods);
            warnings.add(warning);
        }
        return warnings;
    }

    private String labelFor(UUID tenantId, UUID target, Map<UUID, AllocationData> byId,
            List<TimetableConstraintSolver.Demand> demands, Map<UUID, String> labels) {
        return labels.computeIfAbsent(target, ignored -> demands.stream()
                .filter(d -> target.equals(d.sectionId()) || target.equals(d.subjectGroupId()))
                .map(d -> byId.get(d.allocationId())).filter(java.util.Objects::nonNull).findFirst()
                .map(allocation -> targetLabel(tenantId, allocation)).orElse("A class"));
    }

    /** Readable class or group name ("Class 8 A", "Science elective") for a setup warning. */
    private String targetLabel(UUID tenantId, AllocationData allocation) {
        try {
            String name = allocation.sectionId() != null
                    ? jdbc.queryForObject("""
                        SELECT trim(COALESCE(sc.class_name,'') || ' ' || COALESCE(sec.section_name,''))
                          FROM app.section sec
                          LEFT JOIN app.school_class sc ON sc.tenant_id=sec.tenant_id AND sc.class_id=sec.class_id
                         WHERE sec.tenant_id=? AND sec.section_id=?
                        """, String.class, tenantId, allocation.sectionId())
                    : jdbc.queryForObject("""
                        SELECT group_name FROM app.subject_group WHERE tenant_id=? AND subject_group_id=?
                        """, String.class, tenantId, allocation.subjectGroupId());
            if (name != null && !name.isBlank()) return name;
        } catch (RuntimeException ignored) {
            // Fall back to the generic words below; a missing name must not stop the timetable.
        }
        return allocation.sectionId() != null ? "a class" : "an elective group";
    }

    private Set<Integer> readSmallIntSet(Object value) {
        Set<Integer> result = new HashSet<>();
        try {
            Object array = value instanceof Array sqlArray ? sqlArray.getArray() : value;
            if (array instanceof Object[] values) {
                for (Object item : values) if (item instanceof Number number) result.add(number.intValue());
            } else if (array instanceof short[] values) {
                for (short item : values) result.add((int) item);
            } else if (array instanceof int[] values) {
                for (int item : values) result.add(item);
            }
        } catch (Exception ex) {
            throw new IllegalStateException("The bell schedule working days could not be read.", ex);
        }
        return Set.copyOf(result);
    }

    private String smallintArray(List<Integer> days) {
        return days.stream().distinct().sorted().map(String::valueOf).collect(java.util.stream.Collectors.joining(",", "{", "}"));
    }

    private String writeJson(Object value) {
        try { return mapper.writeValueAsString(value); }
        catch (Exception ex) { throw new IllegalStateException("The timetable report could not be saved.", ex); }
    }

    /** A pinned lesson may only use an active room of the same institution (same rule as manual slots). */
    private void ensureActiveRoom(UUID tenantId, UUID institutionId, UUID roomId) {
        if (roomId == null) return;
        Integer count = jdbc.queryForObject(
            "SELECT count(*) FROM app.room WHERE tenant_id=? AND institution_id=? AND room_id=? AND status='ACTIVE'",
            Integer.class, tenantId, institutionId, roomId);
        if (count == null || count != 1) {
            throw rule("ROOM_NOT_ACTIVE",
                "The selected room is inactive or belongs to another institution. Choose an active room in this institution.");
        }
    }

    private BusinessRuleViolationException rule(String code, String message) {
        String detail = message == null ? "The timetable action could not be completed." : message;
        if (!detail.toLowerCase(java.util.Locale.ROOT).contains("contact")) {
            detail += " If you cannot resolve this, contact your institution Admin.";
        }
        return new BusinessRuleViolationException(code, detail);
    }
}
