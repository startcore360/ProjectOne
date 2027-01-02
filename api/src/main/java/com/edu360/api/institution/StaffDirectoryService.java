package com.edu360.api.institution;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.edu360.api.audit.AuditEntry;
import com.edu360.api.audit.AuditEventType;
import com.edu360.api.audit.AuditLogService;
import com.edu360.api.exception.BusinessRuleViolationException;
import com.edu360.api.exception.DuplicateResourceException;
import com.edu360.api.exception.ResourceNotFoundException;

import com.edu360.api.rbac.PermissionEvaluatorService;
import com.edu360.api.rbac.RbacPrincipal;
import com.edu360.api.rbac.RbacScope;
import com.edu360.api.rbac.RbacTarget;
import com.edu360.api.rbac.ScopeType;

@Service
public class StaffDirectoryService {
    private static final Set<String> EMPLOYMENT_STATUSES = Set.of("ACTIVE", "INACTIVE", "LEFT");
    private static final Set<String> STAFF_CATEGORIES = Set.of("TEACHING", "NON_TEACHING", "CONTRACT");
    private static final Set<String> SERVICE_EVENT_TYPES = Set.of(
            "JOINED", "DESIGNATION_CHANGE", "TRANSFER", "CONFIRMATION",
            "LEAVE_OF_ABSENCE", "LEFT", "OTHER");

    private final StaffProfileRepository staffProfiles;
    private final StaffAssignmentRepository assignments;
    private final StaffServiceRecordRepository serviceRecords;
    private final StaffDocumentRepository documents;
    private final InstitutionRepository institutions;
    private final DepartmentRepository departments;
    private final InstitutionIdFormatService idFormats;
    private final PermissionEvaluatorService permissions;
    private final AuditLogService audit;
    private final JdbcTemplate jdbc;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.edu360.api.platformops.TenantQuotaService tenantQuotaService;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private StaffLoginAccessService loginAccess;

    @PersistenceContext
    private EntityManager entityManager;

    public StaffDirectoryService(StaffProfileRepository staffProfiles,
            StaffAssignmentRepository assignments, StaffServiceRecordRepository serviceRecords,
            StaffDocumentRepository documents, InstitutionRepository institutions,
            DepartmentRepository departments, InstitutionIdFormatService idFormats,
            PermissionEvaluatorService permissions, AuditLogService audit, JdbcTemplate jdbc) {
        this.staffProfiles = staffProfiles;
        this.assignments = assignments;
        this.serviceRecords = serviceRecords;
        this.documents = documents;
        this.institutions = institutions;
        this.departments = departments;
        this.idFormats = idFormats;
        this.permissions = permissions;
        this.audit = audit;
        this.jdbc = jdbc;
    }

    /** DOC-6: the active role names of everyone on the list, read in one query. */
    private Map<UUID, List<String>> roleNames(UUID tenantId, List<StaffProfile> profiles) {
        List<Object> args = new java.util.ArrayList<>();
        args.add(tenantId);
        profiles.stream().map(StaffProfile::getUserAccountId).filter(Objects::nonNull).distinct().forEach(args::add);
        Map<UUID, List<String>> names = new java.util.HashMap<>();
        if (args.size() == 1) return names;
        String marks = String.join(",", java.util.Collections.nCopies(args.size() - 1, "?"));
        for (Map<String, Object> row : jdbc.queryForList("""
                SELECT DISTINCT ura.user_account_id, rd.role_name
                  FROM app.user_role_assignment ura
                  JOIN app.role_definition rd ON rd.tenant_id=ura.tenant_id AND rd.role_definition_id=ura.role_definition_id
                 WHERE ura.tenant_id=? AND ura.status='ACTIVE' AND (ura.effective_to IS NULL OR ura.effective_to > now())
                   AND ura.user_account_id IN (""" + marks + ") ORDER BY rd.role_name", args.toArray())) {
            names.computeIfAbsent((UUID) row.get("user_account_id"), key -> new java.util.ArrayList<>())
                    .add((String) row.get("role_name"));
        }
        return names;
    }

    // read-write on purpose: sensitive views write an audit row in this transaction (JdbcTenantAuditStore)
    @Transactional
    public StaffListResponse list(RbacPrincipal actor, String query, int limit) {
        validateLimit(limit);
        var active = permissions.activeAssignment(actor)
                .orElseThrow(() -> new com.edu360.api.exception.UnauthorizedException("An active staff role is required."));
        UUID institutionId = active.getScopeType() == ScopeType.TENANT ? null : active.getInstitutionId();
        UUID departmentId = active.getScopeType() == ScopeType.DEPARTMENT ? active.getDepartmentId() : null;
        RbacScope scope = activeScope(active.getScopeType(), institutionId, departmentId);
        permissions.authorize(actor, "STAFF_RECORD_VIEW", scope, RbacTarget.NONE);
        List<StaffProfile> profiles = staffProfiles.searchTenantStaff(actor.tenantId(),
                institutionId, departmentId, normalizeQuery(query), limit);
        boolean includeSensitive = permissions.can(actor, "STAFF_RECORD_MANAGE", scope, RbacTarget.NONE).allowed();
        if (includeSensitive && !profiles.isEmpty()) {
            List<AuditEntry> auditEntries = profiles.stream()
                    .map(profile -> toSensitiveViewEntry(profile, institutionId))
                    .toList();
            audit.recordAll(auditEntries);
        }
        Map<UUID, List<String>> roles = roleNames(actor.tenantId(), profiles);
        List<StaffProfileResponse> items = profiles.stream()
                .map(profile -> StaffProfileResponse.from(profile, includeSensitive)
                        .withRoleNames(roles.getOrDefault(profile.getUserAccountId(), List.of()))).toList();
        return new StaffListResponse(items, new StaffListResponse.PageInfo(limit, null, false, null));
    }

    @Transactional
    public StaffProfileResponse create(RbacPrincipal actor, StaffProfileRequest request) {
        return create(actor, request, null);
    }

    @Transactional
    public StaffProfileResponse create(RbacPrincipal actor, StaffProfileRequest request, UUID userAccountId) {
        return create(actor, request, userAccountId, false);
    }

    /** {@code existingStaff}: brought in by the import (the joining-date rule is the same for everyone now). */
    @Transactional
    public StaffProfileResponse create(RbacPrincipal actor, StaffProfileRequest request, UUID userAccountId, boolean existingStaff) {
        var active = permissions.activeAssignment(actor)
                .orElseThrow(() -> new com.edu360.api.exception.UnauthorizedException("An active staff role is required."));
        // A tenant-wide actor names the institution in the request (R-9); everyone else uses their own.
        UUID institutionId = active.getScopeType() == ScopeType.TENANT ? (request == null ? null : request.institutionId()) : active.getInstitutionId();
        RbacScope scope = activeScope(active.getScopeType(), institutionId,
                active.getScopeType() == ScopeType.DEPARTMENT ? active.getDepartmentId() : null);
        permissions.authorize(actor, "STAFF_RECORD_MANAGE", scope, RbacTarget.NONE);

        validateProfile(request.fullName(), request.personalEmail(), request.personalMobile(),
                request.nationalIdLast4(), request.employmentStatus(), request.joinedOn(), request.leftOn());
        validateJoiningDate(request.joinedOn());
        String employmentStatus = request.employmentStatus() == null ? "ACTIVE" : request.employmentStatus().trim().toUpperCase();
        if ("ACTIVE".equals(employmentStatus) && tenantQuotaService != null) {
            tenantQuotaService.checkStaffCapacity(actor.tenantId());
        }
        int joiningYear = request.joinedOn() == null ? LocalDate.now().getYear() : request.joinedOn().getYear();
        String staffCode = idFormats.resolveStaffCode(actor.tenantId(), institutionId,
                request.staffCode(), joiningYear);

        StaffProfile profile = new StaffProfile();
        UUID id = UUID.randomUUID();
        profile.setId(new StaffProfileId(actor.tenantId(), id));
        profile.setUserAccountId(userAccountId);
        profile.setStaffCode(staffCode);
        profile.setFullName(request.fullName().trim());
        profile.setDateOfBirth(request.dateOfBirth());
        profile.setPersonalEmail(trimToNull(request.personalEmail()));
        profile.setPersonalMobile(trimToNull(request.personalMobile()));
        profile.setNationalIdLast4(trimToNull(request.nationalIdLast4()));
        profile.setPhotoFileId(request.photoFileId());
        profile.setEmploymentStatus(employmentStatus);
        profile.setStaffCategory(normalizeStaffCategory(request.staffCategory()));
        profile.setJoinedOn(request.joinedOn());
        profile.setLeftOn(request.leftOn());
        applyEmployment(profile, request.employmentType(), request.qualification(), request.experienceYears());
        profile.setCreatedBy(actor.userAccountId());
        profile.setUpdatedBy(actor.userAccountId());
        StaffProfile saved = staffProfiles.saveAndFlush(profile);
        entityManager.refresh(saved);
        audit.record(new AuditEntry(AuditEventType.STAFF_PROFILE_CREATED, "STAFF_RECORD_MANAGE",
                "STAFF_PROFILE", id, institutionId, null, Map.of("employment_status", saved.getEmploymentStatus()),
                1, "P", "SUCCESS"));
        // QA-089: a person added to a school belongs to that school from the first day, so salary, leave and
        // timetable can find them. The role (what they may do) is still given separately.
        if (userAccountId != null && institutionId != null) {
            ensureStaffAssignment(actor.tenantId(), userAccountId, institutionId, null, actor.userAccountId(), "Staff",
                    request.joinedOn() == null || request.joinedOn().isAfter(LocalDate.now()) ? LocalDate.now() : request.joinedOn(), null);
        }
        return StaffProfileResponse.from(saved);
    }

    // read-write on purpose: sensitive views write an audit row in this transaction (JdbcTenantAuditStore)
    @Transactional
    public StaffProfileResponse get(RbacPrincipal actor, UUID staffProfileId) {
        StaffProfile profile = findScopedProfile(actor, staffProfileId, "STAFF_RECORD_VIEW");
        var active = permissions.activeAssignment(actor)
                .orElseThrow(() -> new com.edu360.api.exception.UnauthorizedException("An active staff role is required."));
        UUID institutionId = active.getScopeType() == ScopeType.TENANT ? null : active.getInstitutionId();
        RbacScope scope = activeScope(active.getScopeType(), institutionId,
                active.getScopeType() == ScopeType.DEPARTMENT ? active.getDepartmentId() : null);
        boolean includeSensitive = permissions.can(actor, "STAFF_RECORD_MANAGE", scope, RbacTarget.NONE).allowed();
        if (includeSensitive) recordSensitiveView(actor, profile, institutionId);
        return StaffProfileResponse.from(profile, includeSensitive);
    }

    @Transactional
    public StaffProfileResponse update(RbacPrincipal actor, UUID staffProfileId,
            String ifMatch, StaffProfileUpdateRequest request) {
        int expectedVersion = parseIfMatch(ifMatch);
        Integer current = jdbc.queryForObject("""
                SELECT row_version FROM app.staff_profile
                 WHERE tenant_id=? AND staff_profile_id=? FOR UPDATE
                """, Integer.class, actor.tenantId(), staffProfileId);
        if (current == null || current != expectedVersion) {
            throw new BusinessRuleViolationException("VERSION_CONFLICT", "The staff record has changed. Reload it and retry.");
        }
        StaffProfile profile = findScopedProfile(actor, staffProfileId, "STAFF_RECORD_MANAGE");
        String previousPersonalEmail = trimToNull(profile.getPersonalEmail());
        if (request.staffCode() != null && !request.staffCode().isBlank()
                && !request.staffCode().equalsIgnoreCase(profile.getStaffCode())) {
            if (staffProfiles.existsByIdTenantIdAndStaffCode(actor.tenantId(), request.staffCode().trim().toUpperCase())) {
                throw new DuplicateResourceException("Staff code is already used in this tenant.", "staffCode");
            }
            profile.setStaffCode(request.staffCode().trim().toUpperCase());
        }
        if (request.fullName() != null) profile.setFullName(request.fullName().trim());
        if (request.dateOfBirth() != null) profile.setDateOfBirth(request.dateOfBirth());
        if (request.personalEmail() != null) profile.setPersonalEmail(trimToNull(request.personalEmail()));
        if (request.personalMobile() != null) profile.setPersonalMobile(trimToNull(request.personalMobile()));
        if (request.nationalIdLast4() != null) profile.setNationalIdLast4(trimToNull(request.nationalIdLast4()));
        if (request.photoFileId() != null) profile.setPhotoFileId(request.photoFileId());
        if (request.staffCategory() != null) profile.setStaffCategory(normalizeStaffCategory(request.staffCategory()));
        if (request.employmentStatus() != null) {
            String nextStatus = request.employmentStatus().trim().toUpperCase();
            if (!"ACTIVE".equals(profile.getEmploymentStatus()) && "ACTIVE".equals(nextStatus)
                    && tenantQuotaService != null) {
                tenantQuotaService.checkStaffCapacity(actor.tenantId());
            }
            boolean statusChanged = !nextStatus.equals(profile.getEmploymentStatus());
            profile.setEmploymentStatus(nextStatus);
            if (statusChanged && loginAccess != null) {
                loginAccess.apply(actor.tenantId(), profile.getUserAccountId(), nextStatus);
            }
        }
        if (request.joinedOn() != null) {
            if (!request.joinedOn().equals(profile.getJoinedOn())) validateJoiningDate(request.joinedOn());
            profile.setJoinedOn(request.joinedOn());
        }
        if (request.leftOn() != null) profile.setLeftOn(request.leftOn());
        applyEmployment(profile, request.employmentType(), request.qualification(), request.experienceYears());
        validateProfile(profile.getFullName(), profile.getPersonalEmail(), profile.getPersonalMobile(),
                profile.getNationalIdLast4(), profile.getEmploymentStatus(), profile.getJoinedOn(), profile.getLeftOn());
        String oldPersonalEmail = previousPersonalEmail;
        String newPersonalEmail = trimToNull(request.personalEmail());
        // A request that does not mention the personal email (for example a status change) must leave it alone.
        if (request.personalEmail() != null && profile.getUserAccountId() != null
                && !java.util.Objects.equals(normalizeEmail(oldPersonalEmail), normalizeEmail(newPersonalEmail))) {
            jdbc.update("""
                    DELETE FROM app.user_login_alias
                     WHERE tenant_id=? AND user_account_id=? AND email=?
                    """, actor.tenantId(), profile.getUserAccountId(), normalizeEmail(oldPersonalEmail));
            if (newPersonalEmail != null) {
                jdbc.update("""
                        INSERT INTO app.user_login_alias
                            (tenant_id, user_login_alias_id, user_account_id, email, is_verified,
                             created_by, updated_by)
                        VALUES (?, ?, ?, ?, false, ?, ?)
                        """, actor.tenantId(), UUID.randomUUID(), profile.getUserAccountId(),
                        normalizeEmail(newPersonalEmail), actor.userAccountId(), actor.userAccountId());
            }
        }
        profile.setUpdatedBy(actor.userAccountId());
        StaffProfile saved = staffProfiles.saveAndFlush(profile);
        entityManager.refresh(saved);
        audit.record(new AuditEntry(AuditEventType.STAFF_PROFILE_UPDATED, "STAFF_RECORD_MANAGE",
                "STAFF_PROFILE", staffProfileId, null, null,
                Map.of("employment_status", saved.getEmploymentStatus()), 1, "P", "SUCCESS"));
        return StaffProfileResponse.from(saved);
    }

    /**
     * Idempotently creates the staff person record and institutional assignment for an account
     * that has just received an institution/department staff role.
     */
    @Transactional
    public void ensureStaffAssignment(UUID tenantId, UUID userAccountId, UUID institutionId,
            UUID departmentId, UUID actorId, String designation) {
        ensureStaffAssignment(tenantId, userAccountId, institutionId, departmentId, actorId,
                designation, LocalDate.now(), null);
    }

    @Transactional
    public void ensureStaffAssignment(UUID tenantId, UUID userAccountId, UUID institutionId,
            UUID departmentId, UUID actorId, String designation,
            LocalDate effectiveFrom, LocalDate effectiveTo) {
        if (tenantId == null || userAccountId == null || institutionId == null || actorId == null) {
            throw new IllegalArgumentException("Tenant, user, institution and actor are required for staff linkage.");
        }
        String displayName;
        try {
            displayName = jdbc.queryForObject("""
                    SELECT display_name FROM app.user_account
                     WHERE tenant_id = ? AND user_account_id = ? AND user_type = 'STAFF'
                    """, String.class, tenantId, userAccountId);
        } catch (org.springframework.dao.EmptyResultDataAccessException ex) {
            throw new ResourceNotFoundException("Staff user account not found in tenant.");
        }
        StaffProfile profile = staffProfiles.findByIdTenantIdAndUserAccountId(tenantId, userAccountId)
                .orElseGet(() -> {
                    int year = LocalDate.now().getYear();
                    StaffProfile created = new StaffProfile();
                    UUID profileId = UUID.randomUUID();
                    created.setId(new StaffProfileId(tenantId, profileId));
                    created.setUserAccountId(userAccountId);
                    created.setStaffCode(idFormats.resolveStaffCode(tenantId, institutionId, null, year));
                    created.setFullName(displayName);
                    created.setEmploymentStatus("ACTIVE");
                    created.setJoinedOn(LocalDate.now());
                    created.setCreatedBy(actorId);
                    created.setUpdatedBy(actorId);
                    StaffProfile persisted = staffProfiles.saveAndFlush(created);
                    entityManager.refresh(persisted);
                    audit.record(new AuditEntry(AuditEventType.STAFF_PROFILE_CREATED, "USER_CREATE",
                            "STAFF_PROFILE", profileId, institutionId, null,
                            Map.of("source", "automatic_role_linkage"), 1, "P", "SUCCESS"));
                    return persisted;
                });
        if (profile.getUserAccountId() == null) {
            profile.setUserAccountId(userAccountId);
            profile.setUpdatedBy(actorId);
            staffProfiles.saveAndFlush(profile);
        }
        Boolean assignmentExists = jdbc.queryForObject("""
                SELECT EXISTS (
                    SELECT 1 FROM app.staff_assignment
                     WHERE tenant_id = ? AND staff_profile_id = ?
                       AND institution_id = ? AND department_id IS NOT DISTINCT FROM ?
                       AND effective_from <= COALESCE(?, DATE '9999-12-31')
                       AND COALESCE(effective_to, DATE '9999-12-31') >= ?
                )
                """, Boolean.class, tenantId, profile.getStaffProfileId(), institutionId, departmentId,
                effectiveTo, effectiveFrom);
        if (!Boolean.TRUE.equals(assignmentExists)) {
            StaffAssignment assignment = new StaffAssignment();
            assignment.setStaffAssignmentId(UUID.randomUUID());
            assignment.setTenantId(tenantId);
            assignment.setStaffProfileId(profile.getStaffProfileId());
            assignment.setInstitutionId(institutionId);
            assignment.setDepartmentId(departmentId);
            assignment.setDesignation(designation == null || designation.isBlank() ? "Staff" : designation.trim());
            assignment.setEffectiveFrom(effectiveFrom);
            assignment.setEffectiveTo(effectiveTo);
            assignment.setStatus(effectiveTo != null && effectiveTo.isBefore(LocalDate.now()) ? "ENDED" : "ACTIVE");
            assignment.setCreatedBy(actorId);
            assignment.setUpdatedBy(actorId);
            StaffAssignment saved = assignments.saveAndFlush(assignment);
            entityManager.refresh(saved);
            audit.record(new AuditEntry(AuditEventType.STAFF_ASSIGNMENT_CREATED, "ROLE_ASSIGN",
                    "STAFF_ASSIGNMENT", saved.getStaffAssignmentId(), institutionId, null,
                    Map.of("source", "automatic_role_linkage", "staff_profile_id",
                            profile.getStaffProfileId().toString()), 1, "N", "SUCCESS"));
        }
    }

    @Transactional
    public TeacherLookupResponse teacherLookup(RbacPrincipal actor, UUID institutionId,
            UUID departmentId, String query, int limit) {
        return teacherLookup(actor, institutionId, departmentId, query, limit, "SUBJECT_ALLOCATE");
    }

    @Transactional
    public TeacherLookupResponse teacherLookup(RbacPrincipal actor, UUID institutionId,
            UUID departmentId, String query, int limit, String purpose) {
        validateLimit(limit);
        if (institutionId == null) {
            throw new BusinessRuleViolationException("VALIDATION_FAILED", "institutionId is required for teacher lookup.");
        }
        String action = purpose == null || purpose.isBlank() ? "SUBJECT_ALLOCATE" : purpose.trim().toUpperCase();
        // EXAMINER (QA-062): a teacher who enters marks picks the external examiner; the permission is MARKS_ENTER.
        boolean examinerPick = "EXAMINER".equals(action);
        if (examinerPick) action = "MARKS_ENTER";
        if (!java.util.Set.of("SUBJECT_ALLOCATE", "HOD_ASSIGN", "MENTOR_ASSIGN", "CLASS_TEACHER_ASSIGN", "MARKS_ENTER").contains(action)
                || (!examinerPick && "MARKS_ENTER".equals(action))) {
            throw new BusinessRuleViolationException("VALIDATION_FAILED", "Unsupported teacher lookup purpose.");
        }
        permissions.authorize(actor, action, teacherLookupScope(actor, action, institutionId, departmentId),
                RbacTarget.NONE);
        record TeacherRole(UUID userId, String designation, UUID departmentId) {}
        List<TeacherRole> existingTeacherRoles = jdbc.query("""
                SELECT ura.user_account_id, rd.role_name, ura.department_id
                  FROM app.user_role_assignment ura
                  JOIN app.role_definition rd
                    ON rd.tenant_id = ura.tenant_id
                   AND rd.role_definition_id = ura.role_definition_id
                  JOIN app.user_account ua
                    ON ua.tenant_id = ura.tenant_id
                   AND ua.user_account_id = ura.user_account_id
                 WHERE ura.tenant_id = ? AND ura.institution_id = ?
                   AND ura.scope_type IN ('INSTITUTION', 'DEPARTMENT')
                   AND ura.status = 'ACTIVE'
                   AND ura.effective_from <= CURRENT_TIMESTAMP
                   AND (ura.effective_to IS NULL OR ura.effective_to > CURRENT_TIMESTAMP)
                   AND ua.user_type = 'STAFF'
                   AND (ura.department_id IS NULL OR COALESCE(?, ura.department_id) = ura.department_id)
                   AND rd.role_code IN ('HEAD_OF_DEPARTMENT','PROFESSOR','ASSOCIATE_PROFESSOR','ASSISTANT_PROFESSOR',
                       'LAB_ASSISTANT','RESEARCH_ASSISTANT','CLASS_TEACHER','SUBJECT_TEACHER')
                """, (rs, rowNum) -> new TeacherRole(rs.getObject(1, UUID.class),
                        rs.getString(2), rs.getObject(3, UUID.class)),
                actor.tenantId(), institutionId, departmentId);
        for (TeacherRole teacher : existingTeacherRoles) {
            ensureStaffAssignment(actor.tenantId(), teacher.userId(), institutionId,
                    teacher.departmentId(), actor.userAccountId(), teacher.designation());
        }
        List<TeacherLookupItem> items = jdbc.query("""
                SELECT p.staff_profile_id, sa.staff_assignment_id, p.staff_code, p.full_name,
                       sa.designation, sa.department_id, d.department_name, p.user_account_id
                  FROM app.staff_profile p
                  JOIN app.staff_assignment sa
                    ON sa.tenant_id = p.tenant_id AND sa.staff_profile_id = p.staff_profile_id
                  LEFT JOIN app.department d
                    ON d.tenant_id = sa.tenant_id AND d.department_id = sa.department_id
                 WHERE p.tenant_id = ? AND sa.institution_id = ?
                   AND (sa.department_id IS NULL OR COALESCE(?, sa.department_id) = sa.department_id)
                   AND sa.status = 'ACTIVE'
                   AND sa.effective_from <= CURRENT_DATE
                   AND (sa.effective_to IS NULL OR sa.effective_to >= CURRENT_DATE)
                   AND (COALESCE(?, '') = '' OR p.full_name ILIKE '%' || ? || '%'
                        OR p.staff_code ILIKE '%' || ? || '%')
                   AND EXISTS (
                       SELECT 1
                         FROM app.user_role_assignment ura
                         JOIN app.role_definition rd
                           ON rd.tenant_id = ura.tenant_id
                          AND rd.role_definition_id = ura.role_definition_id
                        WHERE ura.tenant_id = p.tenant_id
                          AND ura.user_account_id = p.user_account_id
                          AND ura.status = 'ACTIVE'
                          AND ura.scope_type IN ('INSTITUTION', 'DEPARTMENT')
                          AND ura.institution_id = sa.institution_id
                          AND (ura.department_id IS NULL OR ura.department_id = sa.department_id)
                          AND rd.role_code IN ('HEAD_OF_DEPARTMENT','PROFESSOR','ASSOCIATE_PROFESSOR',
                              'ASSISTANT_PROFESSOR','LAB_ASSISTANT','RESEARCH_ASSISTANT',
                              'CLASS_TEACHER','SUBJECT_TEACHER'))
                 ORDER BY p.full_name, p.staff_profile_id
                 LIMIT ?
                """, (rs, rowNum) -> new TeacherLookupItem(
                        rs.getObject("staff_profile_id", UUID.class),
                        rs.getObject("staff_assignment_id", UUID.class),
                        rs.getString("staff_code"), rs.getString("full_name"),
                        rs.getString("designation"), rs.getObject("department_id", UUID.class),
                        rs.getString("department_name"), rs.getObject("user_account_id", UUID.class)),
                actor.tenantId(), institutionId, departmentId, query == null ? "" : normalizeQuery(query),
                normalizeQuery(query), normalizeQuery(query), limit);
        if (examinerPick) {
            // The external examiner must be someone other than the teacher entering the marks.
            items = items.stream().filter(i -> !actor.userAccountId().equals(i.userAccountId())).toList();
        }
        return new TeacherLookupResponse(items, new StaffListResponse.PageInfo(limit, null, false, null));
    }

    @Transactional(readOnly = true)
    public List<StaffAssignmentResponse> listAssignments(RbacPrincipal actor, UUID staffProfileId) {
        findScopedProfile(actor, staffProfileId, "STAFF_RECORD_VIEW");
        return assignments.findByTenantIdAndStaffProfileIdOrderByEffectiveFromDesc(
                actor.tenantId(), staffProfileId).stream()
                .map(StaffAssignmentResponse::from).toList();
    }

    /**
     * PDF-SA-1/2: the staff member's current roles (name + scope) and the subjects they teach, so the
     * staff profile can show the role under the name and the subjects handled. Read-only; gated on
     * STAFF_RECORD_VIEW through findScopedProfile, so a caller sees it only for a staff record their own
     * scope already lets them open. Subjects come from the staff member's ACTIVE subject allocations.
     */
    @Transactional
    public StaffProfileSummary profileSummary(RbacPrincipal actor, UUID staffProfileId) {
        StaffProfile profile = findScopedProfile(actor, staffProfileId, "STAFF_RECORD_VIEW");
        List<Map<String, Object>> roles = profile.getUserAccountId() == null ? List.of() : jdbc.queryForList("""
                SELECT rd.role_code AS code, rd.role_name AS name, ura.scope_type AS scope
                  FROM app.user_role_assignment ura
                  JOIN app.role_definition rd ON rd.tenant_id=ura.tenant_id AND rd.role_definition_id=ura.role_definition_id
                 WHERE ura.tenant_id=? AND ura.user_account_id=? AND ura.status='ACTIVE'
                       AND (ura.effective_to IS NULL OR ura.effective_to > now())
                 ORDER BY rd.role_name
                """, actor.tenantId(), profile.getUserAccountId());
        List<Map<String, Object>> subjects = jdbc.queryForList("""
                SELECT DISTINCT s.subject_name AS subject, c.class_name AS class
                  FROM app.subject_allocation al
                  JOIN app.staff_assignment sa ON sa.tenant_id=al.tenant_id AND sa.staff_assignment_id=al.staff_assignment_id
                       AND sa.status='ACTIVE'
                  JOIN app.course_offering co ON co.tenant_id=al.tenant_id AND co.course_offering_id=al.course_offering_id
                  JOIN app.subject s ON s.tenant_id=co.tenant_id AND s.subject_id=co.subject_id
                  LEFT JOIN app.school_class c ON c.tenant_id=co.tenant_id AND c.class_id=co.class_id
                 WHERE al.tenant_id=? AND sa.staff_profile_id=? AND al.status='ACTIVE'
                 ORDER BY s.subject_name, c.class_name
                """, actor.tenantId(), staffProfileId);
        return new StaffProfileSummary(roles, subjects);
    }

    public record StaffProfileSummary(List<Map<String, Object>> roles, List<Map<String, Object>> subjects) {}

    @Transactional
    public StaffAssignmentResponse addAssignment(RbacPrincipal actor, UUID staffProfileId,
            StaffAssignmentRequest request) {
        StaffProfile profile = staffProfiles.findByIdTenantIdAndIdStaffProfileId(actor.tenantId(), staffProfileId)
                .orElseThrow(() -> new ResourceNotFoundException("Staff record not found."));
        validateAssignmentScope(actor, request.institutionId(), request.departmentId());
        if (request.effectiveTo() != null && request.effectiveTo().isBefore(request.effectiveFrom())) {
            throw new BusinessRuleViolationException("VALIDATION_FAILED", "effectiveTo cannot precede effectiveFrom.");
        }
        Boolean overlapping = jdbc.queryForObject("""
                SELECT EXISTS (
                    SELECT 1
                      FROM app.staff_assignment
                     WHERE tenant_id = ?
                       AND staff_profile_id = ?
                       AND institution_id IS NOT DISTINCT FROM ?
                       AND department_id IS NOT DISTINCT FROM ?
                       AND lower(designation) = lower(?)
                       AND status = 'ACTIVE'
                       AND effective_from <= COALESCE(?, DATE '9999-12-31')
                       AND COALESCE(effective_to, DATE '9999-12-31') >= ?
                )
                """, Boolean.class, actor.tenantId(), staffProfileId, request.institutionId(),
                request.departmentId(), request.designation().trim(), request.effectiveTo(), request.effectiveFrom());
        if (Boolean.TRUE.equals(overlapping)) {
            // Same place and same designation on overlapping dates. A different designation is allowed (D4 ex_staff_assignment_overlap).
            throw new DuplicateResourceException(
                    "This person already holds the designation \"" + request.designation().trim()
                            + "\" here for these dates. Change the designation or the dates.", "designation");
        }
        StaffAssignment assignment = new StaffAssignment();
        assignment.setStaffAssignmentId(UUID.randomUUID());
        assignment.setTenantId(actor.tenantId());
        assignment.setStaffProfileId(staffProfileId);
        assignment.setInstitutionId(request.institutionId());
        assignment.setDepartmentId(request.departmentId());
        assignment.setDesignation(request.designation().trim());
        assignment.setEffectiveFrom(request.effectiveFrom());
        assignment.setEffectiveTo(request.effectiveTo());
        assignment.setStatus(request.effectiveTo() != null && request.effectiveTo().isBefore(LocalDate.now()) ? "ENDED" : "ACTIVE");
        assignment.setCreatedBy(actor.userAccountId());
        assignment.setUpdatedBy(actor.userAccountId());
        StaffAssignment saved = assignments.saveAndFlush(assignment);
        entityManager.refresh(saved);
        audit.record(new AuditEntry(AuditEventType.STAFF_ASSIGNMENT_CREATED, "STAFF_RECORD_MANAGE",
                "STAFF_ASSIGNMENT", saved.getStaffAssignmentId(), saved.getInstitutionId(), null,
                Map.of("staff_profile_id", staffProfileId.toString()), 1, "N", "SUCCESS"));
        return StaffAssignmentResponse.from(saved);
    }

    @Transactional
    public StaffAssignmentResponse endAssignment(RbacPrincipal actor, UUID staffProfileId,
            UUID assignmentId, String ifMatch, EndStaffAssignmentRequest request) {
        int expectedVersion = parseIfMatch(ifMatch);
        Integer current = jdbc.queryForObject("""
                SELECT row_version FROM app.staff_assignment
                 WHERE tenant_id=? AND staff_assignment_id=? AND staff_profile_id=? FOR UPDATE
                """, Integer.class, actor.tenantId(), assignmentId, staffProfileId);
        if (current == null || current != expectedVersion) {
            throw new BusinessRuleViolationException("VERSION_CONFLICT", "The assignment has changed. Reload it and retry.");
        }
        StaffAssignment assignment = assignments.findByTenantIdAndStaffAssignmentIdAndStaffProfileId(
                actor.tenantId(), assignmentId, staffProfileId)
                .orElseThrow(() -> new ResourceNotFoundException("Staff assignment not found."));
        authorizeScope(actor, assignment.getInstitutionId(), assignment.getDepartmentId(), "STAFF_RECORD_MANAGE");
        if (!"ACTIVE".equals(assignment.getStatus())) {
            throw new BusinessRuleViolationException("ASSIGNMENT_NOT_ACTIVE", "Only an active assignment can be ended.");
        }
        if (request.effectiveTo().isBefore(assignment.getEffectiveFrom())) {
            throw new BusinessRuleViolationException("VALIDATION_FAILED", "effectiveTo cannot precede effectiveFrom.");
        }
        List<String> conflicts = new java.util.ArrayList<>();
        conflicts.addAll(jdbc.query("""
                SELECT 'PUBLISHED_TIMETABLE_SLOT:' || ts.timetable_slot_id::text
                  FROM app.timetable_slot ts
                  JOIN app.subject_allocation sa
                    ON sa.tenant_id = ts.tenant_id
                   AND sa.subject_allocation_id = ts.subject_allocation_id
                 WHERE sa.tenant_id = ?
                   AND sa.staff_assignment_id = ?
                   AND sa.status = 'ACTIVE'
                   AND ts.status = 'PUBLISHED'
                   AND ts.valid_from <= ?
                   AND COALESCE(ts.valid_to, DATE '9999-12-31') >= ?
                """, (rs, rowNum) -> rs.getString(1),
                actor.tenantId(), assignmentId, request.effectiveTo(), request.effectiveTo()));
        conflicts.addAll(jdbc.query("""
                SELECT 'ACTIVE_SUBJECT_ALLOCATION:' || subject_allocation_id::text
                  FROM app.subject_allocation
                 WHERE tenant_id = ? AND staff_assignment_id = ? AND status = 'ACTIVE'
                """, (rs, rowNum) -> rs.getString(1), actor.tenantId(), assignmentId));
        conflicts.addAll(jdbc.query("""
                SELECT 'CURRENT_CLASS_TEACHER:' || class_teacher_assignment_id::text
                  FROM app.class_teacher_assignment
                 WHERE tenant_id = ? AND staff_assignment_id = ?
                   AND effective_from <= ?
                   AND (effective_to IS NULL OR effective_to >= ?)
                """, (rs, rowNum) -> rs.getString(1), actor.tenantId(), assignmentId, request.effectiveTo(), request.effectiveTo()));
        conflicts.addAll(jdbc.query("""
                SELECT 'CURRENT_MENTOR:' || mentor_assignment_id::text
                  FROM app.mentor_assignment
                 WHERE tenant_id = ? AND staff_assignment_id = ?
                   AND effective_from <= ?
                   AND (effective_to IS NULL OR effective_to >= ?)
                """, (rs, rowNum) -> rs.getString(1), actor.tenantId(), assignmentId, request.effectiveTo(), request.effectiveTo()));
        if (!conflicts.isEmpty()) {
            throw new BusinessRuleViolationException("STAFF_ASSIGNMENT_IN_USE",
                    "Assignment cannot be ended while dependent teaching allocations remain active. Reassign or end these records first: "
                            + String.join(", ", conflicts));
        }
        assignment.setEffectiveTo(request.effectiveTo());
        assignment.setStatus("ENDED");
        assignment.setUpdatedBy(actor.userAccountId());
        StaffAssignment saved = assignments.saveAndFlush(assignment);
        entityManager.refresh(saved);
        audit.record(new AuditEntry(AuditEventType.STAFF_ASSIGNMENT_ENDED, "STAFF_RECORD_MANAGE",
                "STAFF_ASSIGNMENT", assignmentId, assignment.getInstitutionId(),
                Map.of("status", "ACTIVE"), Map.of("status", "ENDED"), 1, "N", "SUCCESS"));
        return StaffAssignmentResponse.from(saved);
    }

    @Transactional
    public StaffServiceRecordResponse addServiceRecord(RbacPrincipal actor, UUID staffProfileId,
            StaffServiceRecordRequest request) {
        StaffProfile profile = findScopedProfile(actor, staffProfileId, "STAFF_RECORD_MANAGE");
        String eventType = request.eventType().trim().toUpperCase();
        if (!SERVICE_EVENT_TYPES.contains(eventType)) {
            throw new BusinessRuleViolationException("VALIDATION_FAILED", "eventType is not an approved SQL-defined service event.");
        }
        if (request.details().trim().isEmpty() || request.details().length() > 2000) {
            throw new BusinessRuleViolationException("VALIDATION_FAILED", "details must contain 1 to 2000 characters.");
        }
        if (request.staffAssignmentId() != null) {
            assignments.findByTenantIdAndStaffAssignmentIdAndStaffProfileId(
                    actor.tenantId(), request.staffAssignmentId(), staffProfileId)
                    .orElseThrow(() -> new ResourceNotFoundException("Staff assignment not found."));
        }
        if (request.documentFileId() != null
                && !documents.existsByIdTenantIdAndStaffProfileIdAndFileId(
                        actor.tenantId(), staffProfileId, request.documentFileId())) {
            throw new ResourceNotFoundException("Staff document not found.");
        }
        StaffServiceRecord record = new StaffServiceRecord();
        UUID id = UUID.randomUUID();
        record.setId(new StaffServiceRecordId(actor.tenantId(), id));
        record.setStaffProfileId(profile.getStaffProfileId());
        record.setEventType(eventType);
        record.setEffectiveOn(request.effectiveOn());
        record.setDetails(request.details().trim());
        record.setStaffAssignmentId(request.staffAssignmentId());
        record.setDocumentFileId(request.documentFileId());
        record.setCreatedBy(actor.userAccountId());
        record.setUpdatedBy(actor.userAccountId());
        StaffServiceRecord saved = serviceRecords.saveAndFlush(record);
        entityManager.refresh(saved);
        audit.record(new AuditEntry(AuditEventType.STAFF_SERVICE_RECORD_ADDED, "STAFF_RECORD_MANAGE",
                "STAFF_SERVICE_RECORD", id, null, null,
                Map.of("event_type", eventType), 1, "P", "SUCCESS"));
        return StaffServiceRecordResponse.from(saved);
    }

    @Transactional(readOnly = true)
    public List<StaffServiceRecordResponse> listServiceRecords(RbacPrincipal actor,
            UUID staffProfileId, int limit) {
        validateLimit(limit);
        findScopedProfile(actor, staffProfileId, "STAFF_RECORD_VIEW");
        return serviceRecords.findByIdTenantIdAndStaffProfileIdOrderByEffectiveOnDesc(
                        actor.tenantId(), staffProfileId).stream().limit(limit)
                .map(StaffServiceRecordResponse::from).toList();
    }

    private AuditEntry toSensitiveViewEntry(StaffProfile profile, UUID institutionId) {
        return new AuditEntry(AuditEventType.SENSITIVE_VIEW, "STAFF_RECORD_VIEW",
                "STAFF_PROFILE", profile.getStaffProfileId(), institutionId, null,
                Map.of("view", "sensitive_staff_fields"), 1, "P", "SUCCESS");
    }

    /** Personal details for the staff page. Needs STAFF_RECORD_MANAGE in the staff member's scope; audited as a sensitive view. */
    @Transactional
    public StaffPersonalDetails personalDetails(RbacPrincipal actor, UUID staffProfileId) {
        StaffProfile profile = findScopedProfile(actor, staffProfileId, "STAFF_RECORD_MANAGE");
        recordSensitiveView(actor, profile, null);
        return readPersonalDetails(actor.tenantId(), staffProfileId);
    }

    /**
     * Saves every personal detail at once (blank clears a field), guarded by If-Match. Same permission as reading.
     * Mobile numbers are stored with their country code; country code is stored in capitals.
     */
    @Transactional
    public StaffPersonalDetails updatePersonalDetails(RbacPrincipal actor, UUID staffProfileId, String ifMatch,
            StaffPersonalDetails request) {
        int expected = parseIfMatch(ifMatch);
        findScopedProfile(actor, staffProfileId, "STAFF_RECORD_MANAGE");
        if (request.emergencyContactMobile() != null && !request.emergencyContactMobile().isBlank()
                && (request.emergencyContactName() == null || request.emergencyContactName().isBlank()))
            throw new BusinessRuleViolationException("VALIDATION_FAILED", "Add the emergency contact's name next to their mobile.");
        if (request.dateOfBirth() != null && (request.dateOfBirth().isAfter(java.time.LocalDate.now().minusYears(16))
                || request.dateOfBirth().isBefore(java.time.LocalDate.now().minusYears(100))))
            throw new BusinessRuleViolationException("VALIDATION_FAILED", "Check the date of birth: staff must be between 16 and 100 years old.");
        int updated = jdbc.update("""
                UPDATE app.staff_profile SET
                  date_of_birth=?, gender=?, blood_group=?, father_or_spouse_name=?, marital_status=?, nationality=?,
                  personal_email=?, personal_mobile=?, address_line1=?, address_line2=?, city=?, state_region=?,
                  postal_code=?, country_code=?, national_id_last4=?, emergency_contact_name=?,
                  emergency_contact_relationship=?, emergency_contact_mobile=?, allergies=?, medical_note=?, updated_by=?
                WHERE tenant_id=? AND staff_profile_id=? AND row_version=?
                """,
                request.dateOfBirth(), trimToNull(request.gender()), trimToNull(request.bloodGroup()),
                trimToNull(request.fatherOrSpouseName()), trimToNull(request.maritalStatus()), trimToNull(request.nationality()),
                request.personalEmail() == null || request.personalEmail().isBlank() ? null : request.personalEmail().trim().toLowerCase(java.util.Locale.ROOT),
                trimToNull(request.personalMobile()), trimToNull(request.addressLine1()), trimToNull(request.addressLine2()),
                trimToNull(request.city()), trimToNull(request.stateRegion()), trimToNull(request.postalCode()),
                trimToNull(request.countryCode()), trimToNull(request.nationalIdLast4()),
                trimToNull(request.emergencyContactName()), trimToNull(request.emergencyContactRelationship()),
                trimToNull(request.emergencyContactMobile()), trimToNull(request.allergies()), trimToNull(request.medicalNote()),
                actor.userAccountId(), actor.tenantId(), staffProfileId, expected);
        if (updated != 1) throw new BusinessRuleViolationException("VERSION_CONFLICT", "The staff record has changed. Reload it and retry.");
        return readPersonalDetails(actor.tenantId(), staffProfileId);
    }

    private StaffPersonalDetails readPersonalDetails(UUID tenantId, UUID staffProfileId) {
        return jdbc.queryForObject("""
                SELECT date_of_birth, gender, blood_group, father_or_spouse_name, marital_status, nationality,
                       personal_email, personal_mobile, address_line1, address_line2, city, state_region, postal_code,
                       trim(country_code) AS country_code, trim(national_id_last4) AS national_id_last4,
                       emergency_contact_name, emergency_contact_relationship, emergency_contact_mobile, allergies,
                       medical_note, row_version
                  FROM app.staff_profile WHERE tenant_id=? AND staff_profile_id=?
                """, (rs, n) -> new StaffPersonalDetails(rs.getObject("date_of_birth", java.time.LocalDate.class),
                        rs.getString("gender"), rs.getString("blood_group"), rs.getString("father_or_spouse_name"),
                        rs.getString("marital_status"), rs.getString("nationality"), rs.getString("personal_email"),
                        rs.getString("personal_mobile"), rs.getString("address_line1"), rs.getString("address_line2"),
                        rs.getString("city"), rs.getString("state_region"), rs.getString("postal_code"),
                        rs.getString("country_code"), rs.getString("national_id_last4"),
                        rs.getString("emergency_contact_name"), rs.getString("emergency_contact_relationship"),
                        rs.getString("emergency_contact_mobile"), rs.getString("allergies"), rs.getString("medical_note"),
                        rs.getInt("row_version")),
                tenantId, staffProfileId);
    }

    private void recordSensitiveView(RbacPrincipal actor, StaffProfile profile, UUID institutionId) {
        audit.record(toSensitiveViewEntry(profile, institutionId));
    }

    private StaffProfile findScopedProfile(RbacPrincipal actor, UUID staffProfileId, String action) {
        StaffProfile profile = staffProfiles.findByIdTenantIdAndIdStaffProfileId(actor.tenantId(), staffProfileId)
                .orElseThrow(() -> new ResourceNotFoundException("Staff record not found."));
        List<StaffAssignment> rows = assignments.findByTenantIdAndStaffProfileIdOrderByEffectiveFromDesc(
                actor.tenantId(), staffProfileId);
        var active = permissions.activeAssignment(actor)
                .orElseThrow(() -> new com.edu360.api.exception.UnauthorizedException("An active staff role is required."));
        if (active.getScopeType() == ScopeType.TENANT) {
            permissions.authorize(actor, action, RbacScope.tenant(), RbacTarget.NONE);
            return profile;
        }
        for (StaffAssignment row : rows) {
            if (!"ACTIVE".equals(row.getStatus())) continue;
            if (active.getScopeType() == ScopeType.INSTITUTION
                    && !active.getInstitutionId().equals(row.getInstitutionId())) continue;
            if (active.getScopeType() == ScopeType.DEPARTMENT
                    && (!active.getInstitutionId().equals(row.getInstitutionId())
                    || !active.getDepartmentId().equals(row.getDepartmentId()))) continue;
            RbacScope scope = activeScope(active.getScopeType(), row.getInstitutionId(), row.getDepartmentId());
            permissions.authorize(actor, action, scope, RbacTarget.NONE);
            return profile;
        }
        throw new ResourceNotFoundException("Staff record not found in the active role scope.");
    }

    private void validateAssignmentScope(RbacPrincipal actor, UUID institutionId, UUID departmentId) {
        if (institutionId == null) {
            if (departmentId != null) throw new BusinessRuleViolationException("VALIDATION_FAILED", "departmentId requires institutionId.");
            permissions.authorize(actor, "STAFF_RECORD_MANAGE", RbacScope.tenant(), RbacTarget.NONE);
            return;
        }
        institutions.findByIdTenantIdAndIdInstitutionId(actor.tenantId(), institutionId)
                .orElseThrow(() -> new ResourceNotFoundException("Institution not found."));
        if (departmentId != null) {
            Department department = departments.findByTenantIdAndDepartmentId(actor.tenantId(), departmentId)
                    .orElseThrow(() -> new ResourceNotFoundException("Department not found."));
            if (!institutionId.equals(department.getInstitutionId()) || !"ACTIVE".equals(department.getStatus())) {
                throw new ResourceNotFoundException("Department not found in the requested institution.");
            }
            permissions.authorize(actor, "STAFF_RECORD_MANAGE",
                    RbacScope.department(institutionId, departmentId), RbacTarget.NONE);
        } else {
            permissions.authorize(actor, "STAFF_RECORD_MANAGE", RbacScope.institution(institutionId), RbacTarget.NONE);
        }
    }

    private void authorizeScope(RbacPrincipal actor, UUID institutionId, UUID departmentId, String action) {
        RbacScope scope = institutionId == null ? RbacScope.tenant()
                : departmentId == null ? RbacScope.institution(institutionId)
                : RbacScope.department(institutionId, departmentId);
        permissions.authorize(actor, action, scope, RbacTarget.NONE);
    }

    /**
     * Scope matching is exact, so an institution-wide holder (College Admin, Principal) must be checked at
     * institution scope and a department holder (HOD) at its department. Institution scope is tried first.
     */
    private RbacScope teacherLookupScope(RbacPrincipal actor, String action, UUID institutionId, UUID departmentId) {
        RbacScope institutionScope = RbacScope.institution(institutionId);
        if (departmentId == null || permissions.can(actor, action, institutionScope, RbacTarget.NONE).allowed()) {
            return institutionScope;
        }
        return RbacScope.department(institutionId, departmentId);
    }

    private static RbacScope activeScope(ScopeType type, UUID institutionId, UUID departmentId) {
        return switch (type) {
            case TENANT -> RbacScope.tenant();
            case INSTITUTION -> RbacScope.institution(institutionId);
            case DEPARTMENT -> RbacScope.department(institutionId, departmentId);
        };
    }

    private static final java.util.Set<String> EMPLOYMENT_TYPES = java.util.Set.of("PERMANENT", "CONTRACT", "PART_TIME", "VISITING");

    /** Sets employment type, qualification and experience. A value left out (null) is not changed; blank clears it. */
    private static void applyEmployment(StaffProfile profile, String employmentType, String qualification,
            java.math.BigDecimal experienceYears) {
        if (employmentType != null) {
            String type = employmentType.trim().toUpperCase();
            if (!type.isEmpty() && !EMPLOYMENT_TYPES.contains(type)) {
                throw new BusinessRuleViolationException("VALIDATION_FAILED",
                        "Choose Permanent, Contract, Part time or Visiting as the employment type.");
            }
            profile.setEmploymentType(type.isEmpty() ? null : type);
        }
        if (qualification != null) {
            String text = qualification.trim();
            if (text.length() > 200) {
                throw new BusinessRuleViolationException("VALIDATION_FAILED", "The qualification may be at most 200 characters.");
            }
            profile.setQualification(text.isEmpty() ? null : text);
        }
        if (experienceYears != null) {
            if (experienceYears.signum() < 0 || experienceYears.compareTo(java.math.BigDecimal.valueOf(60)) > 0) {
                throw new BusinessRuleViolationException("VALIDATION_FAILED", "Experience must be between 0 and 60 years.");
            }
            profile.setExperienceYears(experienceYears.setScale(1, java.math.RoundingMode.HALF_UP));
        }
    }

    private static String normalizeStaffCategory(String staffCategory) {
        String normalized = trimToNull(staffCategory);
        if (normalized == null) return null;
        normalized = normalized.toUpperCase();
        if (!STAFF_CATEGORIES.contains(normalized)) {
            throw new BusinessRuleViolationException("INVALID_STAFF_CATEGORY",
                    "Choose Teaching, Non-teaching or Contract as the staff category. Correct the value or contact your Admin.");
        }
        return normalized;
    }

    /**
     * The joining-date rule, in one place, for the Add staff form, the edit form and the import alike (QA S4a,
     * decided 2026-12-13): any date from 1 Jan 1950 up to today. The earlier "a new hire must join this year" rule had
     * no spec or decision behind it and made it impossible to record existing staff correctly. Never a future date.
     */
    public static void validateJoiningDate(LocalDate joinedOn) {
        if (joinedOn == null) return;
        if (joinedOn.isAfter(LocalDate.now()))
            throw new BusinessRuleViolationException("VALIDATION_FAILED", "The joining date cannot be in the future.", "joinedOn");
        if (joinedOn.getYear() < 1950)
            throw new BusinessRuleViolationException("VALIDATION_FAILED", "Check the joining date: it is before 1950.", "joinedOn");
    }

    private static void validateProfile(String fullName, String email, String mobile, String nationalIdLast4,
            String statusValue, LocalDate joinedOn, LocalDate leftOn) {
        if (fullName == null || fullName.isBlank() || fullName.trim().length() > 150) {
            throw new BusinessRuleViolationException("VALIDATION_FAILED", "Enter the full name, up to 150 characters.", "fullName");
        }
        if (email != null && !email.isBlank() && (email.length() < 3 || email.length() > 254 || !email.contains("@"))) {
            throw new BusinessRuleViolationException("VALIDATION_FAILED", "Enter a valid personal email address.", "personalEmail");
        }
        if (mobile != null && !mobile.isBlank() && !mobile.matches("^\\+[1-9][0-9]{7,14}$")) {
            throw new BusinessRuleViolationException("VALIDATION_FAILED", "Enter a valid mobile number with its country code.", "personalMobile");
        }
        if (nationalIdLast4 != null && !nationalIdLast4.isBlank() && !nationalIdLast4.matches("^[0-9A-Za-z]{4}$")) {
            throw new BusinessRuleViolationException("VALIDATION_FAILED", "Enter exactly four letters or digits.", "nationalIdLast4");
        }
        String status = statusValue == null ? "ACTIVE" : statusValue.trim().toUpperCase();
        if (!EMPLOYMENT_STATUSES.contains(status)) {
            throw new BusinessRuleViolationException("VALIDATION_FAILED", "Choose Active, Inactive or Left service.", "employmentStatus");
        }
        if ("LEFT".equals(status) && leftOn == null) {
            throw new BusinessRuleViolationException("VALIDATION_FAILED", "Enter the date the person left service.", "leftOn");
        }
        if (joinedOn != null && leftOn != null && leftOn.isBefore(joinedOn)) {
            throw new BusinessRuleViolationException("VALIDATION_FAILED", "The leaving date cannot be before the joining date.", "leftOn");
        }
    }

    private static int parseIfMatch(String ifMatch) {
        if (ifMatch == null || ifMatch.isBlank()) {
            throw new BusinessRuleViolationException("IF_MATCH_REQUIRED", "This record may have changed since you opened it. Reload the page and try the change again.");
        }
        String value = ifMatch.trim().replace("W/", "").replace("\"", "");
        try { return Integer.parseInt(value); }
        catch (NumberFormatException ex) {
            throw new BusinessRuleViolationException("VALIDATION_FAILED", "This record could not be saved because its version could not be read. Reload the page and try again.");
        }
    }

    private static String normalizeQuery(String query) {
        if (query == null || query.isBlank()) return null;
        String value = query.trim();
        if (value.length() > 100) throw new BusinessRuleViolationException("INVALID_QUERY", "Search query is too long.");
        return value;
    }

    private static String normalizeEmail(String value) {
        return value == null || value.isBlank() ? null : value.trim().toLowerCase();
    }

    private static String trimToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private static void validateLimit(int limit) {
        if (limit < 1 || limit > 200) {
            throw new BusinessRuleViolationException("VALIDATION_FAILED", "limit must be between 1 and 200.");
        }
    }
}
