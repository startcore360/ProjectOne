package com.edu360.api.institution;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface CourseOfferingRepository extends JpaRepository<CourseOffering, UUID> {

    Optional<CourseOffering> findByTenantIdAndCourseOfferingId(UUID tenantId, UUID courseOfferingId);

    List<CourseOffering> findByTenantIdAndInstitutionId(UUID tenantId, UUID institutionId);

    List<CourseOffering> findByTenantIdAndInstitutionIdAndAcademicSessionId(UUID tenantId, UUID institutionId, UUID academicSessionId);

    boolean existsByTenantIdAndSubjectIdAndAcademicSessionIdAndSemesterId(UUID tenantId, UUID subjectId, UUID academicSessionId, UUID semesterId);

    boolean existsByTenantIdAndSubjectIdAndAcademicSessionIdAndClassId(UUID tenantId, UUID subjectId, UUID academicSessionId, UUID classId);

    /** Deletes only if the version still matches; returns 0 when someone changed it first. */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = "DELETE FROM app.course_offering WHERE tenant_id = :tenantId AND institution_id = :institutionId"
            + " AND course_offering_id = :id AND row_version = :version", nativeQuery = true)
    int deleteVersioned(@Param("tenantId") UUID tenantId, @Param("institutionId") UUID institutionId,
                        @Param("id") UUID id, @Param("version") int version);
}
