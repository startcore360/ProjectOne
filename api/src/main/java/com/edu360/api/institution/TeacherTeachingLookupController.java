package com.edu360.api.institution;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.exception.ResourceNotFoundException;
import com.edu360.api.exception.UnauthorizedException;
import com.edu360.api.institution.dto.CourseOfferingResponse;
import com.edu360.api.institution.dto.SchoolClassResponse;
import com.edu360.api.institution.dto.SectionResponse;
import com.edu360.api.institution.dto.SubjectResponse;
import com.edu360.api.rbac.PermissionEvaluatorService;
import com.edu360.api.rbac.RbacPrincipal;
import com.edu360.api.rbac.RbacTarget;
import com.edu360.api.student.TeacherSectionAccess;

/**
 * WHAT: read-only lists of the sections, classes, subjects and subject offerings a TEACHER teaches or is class teacher of.
 * WHY (QA-055/058/060): the normal list endpoints need STRUCTURE_MANAGE, an admin action, so a teacher got 403 and the
 * Attendance, Assignments and Timetable pages showed empty pickers. The screens fall back to this endpoint on 403.
 * HOW: reuses TeacherSectionAccess (the same "own classes" rule used for student reads). Only teacher roles may call it;
 * everyone else keeps using the normal lists. Nothing is written.
 */
@RestController
@RequestMapping({
        "/v1/tenants/{tenantId}/institutions/{institutionId}",
        "/api/tenants/{tenantId}/institutions/{institutionId}"
})
public class TeacherTeachingLookupController {
    private final TeacherSectionAccess access;
    private final JdbcTemplate jdbc;
    private final SectionRepository sectionRepository;
    private final SchoolClassRepository classRepository;
    private final SubjectRepository subjectRepository;
    private final CourseOfferingRepository offeringRepository;
    private final PermissionEvaluatorService permissions;
    private com.edu360.api.academic.service.SubstituteCovers covers;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setCovers(com.edu360.api.academic.service.SubstituteCovers covers) { this.covers = covers; }

    public TeacherTeachingLookupController(TeacherSectionAccess access, JdbcTemplate jdbc,
            SectionRepository sectionRepository, SchoolClassRepository classRepository,
            SubjectRepository subjectRepository, CourseOfferingRepository offeringRepository,
            PermissionEvaluatorService permissions) {
        this.permissions = permissions;
        this.access = access;
        this.jdbc = jdbc;
        this.sectionRepository = sectionRepository;
        this.classRepository = classRepository;
        this.subjectRepository = subjectRepository;
        this.offeringRepository = offeringRepository;
    }

    public record TeachingLookup(List<SectionResponse> sections, List<SchoolClassResponse> classes,
            List<SubjectResponse> subjects, List<CourseOfferingResponse> courseOfferings) {}

    @GetMapping("/my-teaching")
    public TeachingLookup mine(@PathVariable UUID tenantId, @PathVariable UUID institutionId, Authentication auth) {
        if (auth == null || !(auth.getPrincipal() instanceof TenantPrincipal p)) throw new UnauthorizedException("Tenant authentication is required.");
        if (!tenantId.equals(p.tenantId())) throw new ResourceNotFoundException("Institution not found.");
        if (!access.isRestricted()) throw new UnauthorizedException("This list is for teachers. Use the academic structure screens instead.");

        UUID user = p.userAccountId();
        Set<UUID> sectionIds = new HashSet<>(access.listableSections(tenantId, user));
        // A substitute also needs the class in the attendance picker (UD-55); the attendance service checks the dates.
        if (covers != null) sectionIds.addAll(covers.recentSections(tenantId, user));
        List<Section> sections = sectionRepository.findByTenantIdAndInstitutionId(tenantId, institutionId).stream()
                .filter(s -> sectionIds.contains(s.getSectionId())).toList();

        Set<UUID> offeringIds = new HashSet<>(jdbc.query("""
                SELECT DISTINCT al.course_offering_id FROM app.subject_allocation al
                  JOIN app.staff_assignment sa ON sa.tenant_id=al.tenant_id AND sa.staff_assignment_id=al.staff_assignment_id
                  JOIN app.staff_profile sp ON sp.tenant_id=sa.tenant_id AND sp.staff_profile_id=sa.staff_profile_id
                 WHERE al.tenant_id=? AND al.institution_id=? AND sp.user_account_id=? AND al.status='ACTIVE' AND sa.status='ACTIVE'
                """, (rs, n) -> rs.getObject(1, UUID.class), tenantId, institutionId, user));
        List<CourseOffering> offerings = offeringRepository.findByTenantIdAndInstitutionId(tenantId, institutionId).stream()
                .filter(o -> offeringIds.contains(o.getCourseOfferingId())).toList();

        Set<UUID> subjectIds = new HashSet<>();
        Set<UUID> classIds = new HashSet<>();
        offerings.forEach(o -> { subjectIds.add(o.getSubjectId()); if (o.getClassId() != null) classIds.add(o.getClassId()); });
        sections.forEach(s -> { if (s.getClassId() != null) classIds.add(s.getClassId()); });

        return new TeachingLookup(
                sections.stream().map(s -> new SectionResponse(s.getSectionId(), s.getInstitutionId(), s.getAcademicSessionId(),
                        s.getSemesterId(), s.getClassId(), s.getSectionName(), s.getStatus(), s.getCapacity(),
                        s.getClassTeacherUserId(), s.getRowVersion() == null ? 1 : s.getRowVersion())).toList(),
                classRepository.findByTenantIdAndInstitutionIdOrderByDisplayOrderAsc(tenantId, institutionId).stream()
                        .filter(c -> classIds.contains(c.getClassId()))
                        .map(c -> new SchoolClassResponse(c.getClassId(), c.getInstitutionId(), c.getClassName(), c.getDisplayOrder(),
                                c.isStudentLoginEnabled(), c.getStatus(), c.getRowVersion() == null ? 1 : c.getRowVersion())).toList(),
                subjectRepository.findByTenantIdAndInstitutionId(tenantId, institutionId).stream()
                        .filter(s -> subjectIds.contains(s.getSubjectId()))
                        .map(s -> new SubjectResponse(s.getSubjectId(), s.getInstitutionId(), s.getSubjectCode(), s.getSubjectName(),
                                s.getCredits(), s.isElective(), s.getCategory(), s.getStatus(),
                                s.getRowVersion() == null ? 1 : s.getRowVersion())).toList(),
                offerings.stream().map(o -> new CourseOfferingResponse(o.getCourseOfferingId(), o.getInstitutionId(), o.getSubjectId(),
                        o.getAcademicSessionId(), o.getSemesterId(), o.getClassId(), o.getRowVersion() == null ? 1 : o.getRowVersion())).toList());
    }

    /**
     * Names only (sections, classes, subjects, offerings) so the Timetable can label every period it shows.
     * Anyone who may see the timetable (TIMETABLE_VIEW) may read these names; no staff, student or finance data.
     * (QA-055: the timetable shows other teachers' periods too, so own-classes-only names left "Subject"/"Class".)
     */
    @GetMapping("/timetable-labels")
    public TeachingLookup timetableLabels(@PathVariable UUID tenantId, @PathVariable UUID institutionId, Authentication auth) {
        if (auth == null || !(auth.getPrincipal() instanceof TenantPrincipal p)) throw new UnauthorizedException("Tenant authentication is required.");
        if (!tenantId.equals(p.tenantId())) throw new ResourceNotFoundException("Institution not found.");
        RbacPrincipal rbac = new RbacPrincipal(tenantId, p.userAccountId());
        permissions.authorize(rbac, "TIMETABLE_VIEW", permissions.targetScope(rbac, institutionId, null), RbacTarget.NONE);
        return new TeachingLookup(
                sectionRepository.findByTenantIdAndInstitutionId(tenantId, institutionId).stream()
                        .map(s -> new SectionResponse(s.getSectionId(), s.getInstitutionId(), s.getAcademicSessionId(),
                                s.getSemesterId(), s.getClassId(), s.getSectionName(), s.getStatus(), s.getCapacity(),
                                s.getClassTeacherUserId(), s.getRowVersion() == null ? 1 : s.getRowVersion())).toList(),
                classRepository.findByTenantIdAndInstitutionIdOrderByDisplayOrderAsc(tenantId, institutionId).stream()
                        .map(c -> new SchoolClassResponse(c.getClassId(), c.getInstitutionId(), c.getClassName(), c.getDisplayOrder(),
                                c.isStudentLoginEnabled(), c.getStatus(), c.getRowVersion() == null ? 1 : c.getRowVersion())).toList(),
                subjectRepository.findByTenantIdAndInstitutionId(tenantId, institutionId).stream()
                        .map(s -> new SubjectResponse(s.getSubjectId(), s.getInstitutionId(), s.getSubjectCode(), s.getSubjectName(),
                                s.getCredits(), s.isElective(), s.getCategory(), s.getStatus(),
                                s.getRowVersion() == null ? 1 : s.getRowVersion())).toList(),
                offeringRepository.findByTenantIdAndInstitutionId(tenantId, institutionId).stream()
                        .map(o -> new CourseOfferingResponse(o.getCourseOfferingId(), o.getInstitutionId(), o.getSubjectId(),
                                o.getAcademicSessionId(), o.getSemesterId(), o.getClassId(), o.getRowVersion() == null ? 1 : o.getRowVersion())).toList());
    }
}
