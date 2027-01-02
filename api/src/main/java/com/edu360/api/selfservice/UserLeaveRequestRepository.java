package com.edu360.api.selfservice;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface UserLeaveRequestRepository extends JpaRepository<UserLeaveRequest, UserLeaveRequestId> {
    /** Staff leave only: a staff member who is also a parent must not see their child's student leave in "My leave". */
    List<UserLeaveRequest> findByIdTenantIdAndRequestedByUserIdAndForStaffProfileIdIsNotNullOrderByCreatedAtDesc(UUID tenantId, UUID requestedByUserId);
}
