package com.edu360.api.identity;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.edu360.api.rbac.AssignmentStatus;
import com.edu360.api.rbac.UserRoleAssignment;

public interface UserAccountRepository extends JpaRepository<UserAccount, UserAccountId> {

    List<UserAccount> findByIdTenantId(UUID tenantId);

    /** Tenant user-management list: every account except the given type. Called with
     *  UserType.SYSTEM so the reserved per-tenant job actor (TenantSystemActorProvisioner) is never
     *  shown to tenant admins. */
    List<UserAccount> findByIdTenantIdAndUserTypeNot(UUID tenantId, UserType userType);

    @Query("""
        SELECT u FROM UserAccount u
        WHERE u.id.tenantId = :tenantId
          AND u.userType <> com.edu360.api.identity.UserType.SYSTEM
          AND EXISTS (
              SELECT 1 FROM UserRoleAssignment ura
              WHERE ura.id.tenantId = :tenantId
                AND ura.userAccountId = u.id.userAccountId
                AND ura.institutionId = :institutionId
                AND ura.status = :status
          )
    """)
    List<UserAccount> findByTenantIdAndInstitutionIdAndAssignmentStatus(
            @Param("tenantId") UUID tenantId,
            @Param("institutionId") UUID institutionId,
            @Param("status") AssignmentStatus status
    );

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("UPDATE UserAccount u SET u.status = :newStatus WHERE u.id.tenantId = :tenantId AND u.id.userAccountId = :userAccountId AND u.status = :expectedStatus")
    int updateStatusIfMatches(
            @Param("tenantId") UUID tenantId,
            @Param("userAccountId") UUID userAccountId,
            @Param("newStatus") UserAccountStatus newStatus,
            @Param("expectedStatus") UserAccountStatus expectedStatus
    );

    /** Used by DevRoleAssignmentSeeder (config/) to find a real account to seed a dev role
     *  assignment for - deliberately requires an explicit status rather than "any account",
     *  since DEACTIVATED/PENDING_ACTIVATION accounts should never be handed a usable role. */
    List<UserAccount> findByIdTenantIdAndStatus(UUID tenantId, UserAccountStatus status);

    boolean existsByIdTenantIdAndEmail(UUID tenantId, String email);

    boolean existsByIdTenantIdAndMobile(UUID tenantId, String mobile);

    Optional<UserAccount> findByIdTenantIdAndMobileAndUserType(UUID tenantId, String mobile, UserType userType);

    /** User-limit count (E1-S5 / WF-14): accounts not in the given status and not of the given
     *  type. Called with DEACTIVATED and SYSTEM, so the reserved job actor never uses a seat. */
    long countByIdTenantIdAndStatusNotAndUserTypeNot(UUID tenantId, UserAccountStatus status, UserType userType);
}
