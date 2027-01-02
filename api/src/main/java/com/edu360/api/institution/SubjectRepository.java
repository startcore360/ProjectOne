package com.edu360.api.institution;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface SubjectRepository extends JpaRepository<Subject, UUID> {

    Optional<Subject> findByTenantIdAndSubjectId(UUID tenantId, UUID subjectId);

    List<Subject> findByTenantIdAndInstitutionId(UUID tenantId, UUID institutionId);

    boolean existsByTenantIdAndInstitutionIdAndSubjectCode(UUID tenantId, UUID institutionId, String subjectCode);

    /** Same subject name, ignoring case, among subjects that are still in use (QA-027). */
    boolean existsByTenantIdAndInstitutionIdAndSubjectNameIgnoreCaseAndStatus(UUID tenantId, UUID institutionId, String subjectName, String status);

    /** Edit: the code is taken by ANOTHER subject (ux_subject_1 covers archived subjects too). */
    boolean existsByTenantIdAndInstitutionIdAndSubjectCodeAndSubjectIdNot(UUID tenantId, UUID institutionId, String subjectCode, UUID subjectId);

    /** Edit / restore: another ACTIVE subject already has this name, ignoring case (QA-027). */
    boolean existsByTenantIdAndInstitutionIdAndSubjectNameIgnoreCaseAndStatusAndSubjectIdNot(
            UUID tenantId, UUID institutionId, String subjectName, String status, UUID subjectId);

    /** Version-checked edit; app.fn_touch bumps row_version. Returns 0 when someone changed it first. */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = """
            UPDATE app.subject
               SET subject_code=:code, subject_name=:name, credits=:credits, category=:category,
                   is_elective=:elective, updated_by=:updatedBy
             WHERE tenant_id=:tenantId AND institution_id=:institutionId AND subject_id=:subjectId
               AND row_version=:expectedVersion
            """, nativeQuery = true)
    int updateProfile(@Param("tenantId") UUID tenantId, @Param("institutionId") UUID institutionId,
            @Param("subjectId") UUID subjectId, @Param("expectedVersion") int expectedVersion,
            @Param("code") String code, @Param("name") String name, @Param("credits") BigDecimal credits,
            @Param("category") String category, @Param("elective") boolean elective, @Param("updatedBy") UUID updatedBy);

    /** Version-checked status change (ACTIVE / ARCHIVED). Archive, never hard delete (D4 §11.4). */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = """
            UPDATE app.subject SET status=:status, updated_by=:updatedBy
             WHERE tenant_id=:tenantId AND institution_id=:institutionId AND subject_id=:subjectId
               AND row_version=:expectedVersion
            """, nativeQuery = true)
    int updateStatus(@Param("tenantId") UUID tenantId, @Param("institutionId") UUID institutionId,
            @Param("subjectId") UUID subjectId, @Param("expectedVersion") int expectedVersion,
            @Param("status") String status, @Param("updatedBy") UUID updatedBy);

    /**
     * Classes (or, for colleges, semesters) that still teach this subject in a current or ACTIVE academic session,
     * via app.course_offering, the rows "Teach a subject in a class" creates. Timetable, exams and teacher allocations
     * all hang off those offerings, so an empty list means nothing in the running year uses the subject.
     */
    @Query(value = """
            SELECT DISTINCT COALESCE(sc.class_name, sem.label, 'a class') AS taught_in
              FROM app.course_offering co
              JOIN app.academic_session s ON s.tenant_id=co.tenant_id AND s.academic_session_id=co.academic_session_id
              LEFT JOIN app.school_class sc ON sc.tenant_id=co.tenant_id AND sc.class_id=co.class_id
              LEFT JOIN app.semester sem ON sem.tenant_id=co.tenant_id AND sem.semester_id=co.semester_id
             WHERE co.tenant_id=:tenantId AND co.institution_id=:institutionId AND co.subject_id=:subjectId
               AND (s.is_current OR s.status='ACTIVE')
             ORDER BY 1
            """, nativeQuery = true)
    List<String> findActiveSessionUsage(@Param("tenantId") UUID tenantId, @Param("institutionId") UUID institutionId,
            @Param("subjectId") UUID subjectId);
}
