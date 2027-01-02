package com.edu360.api.academic;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface SubjectAllocationRepository extends JpaRepository<SubjectAllocation, SubjectAllocationId> {
    List<SubjectAllocation> findByIdTenantId(UUID tenantId);
    List<SubjectAllocation> findByIdTenantIdAndInstitutionId(UUID tenantId, UUID institutionId);
    Optional<SubjectAllocation> findByIdTenantIdAndIdSubjectAllocationId(UUID tenantId, UUID allocationId);
    /** Active teachers of one subject in one section (the max-3 rule). */
    long countByIdTenantIdAndCourseOfferingIdAndSectionIdAndStatus(UUID tenantId, UUID courseOfferingId, UUID sectionId, String status);
    /** Is this teacher already active on this subject in this section? */
    long countByIdTenantIdAndCourseOfferingIdAndSectionIdAndStaffAssignmentIdAndStatus(
            UUID tenantId, UUID courseOfferingId, UUID sectionId, UUID staffAssignmentId, String status);
}
