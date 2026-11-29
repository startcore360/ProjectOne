package com.edu360.api.imports;
import java.util.Optional;import java.util.UUID;import org.springframework.data.jpa.repository.JpaRepository;import org.springframework.data.jpa.repository.Modifying;import org.springframework.data.jpa.repository.Query;import org.springframework.data.repository.query.Param;import org.springframework.stereotype.Repository;
@Repository
public interface ImportSignInSheetRepository extends JpaRepository<ImportSignInSheet,ImportJobId> {
 Optional<ImportSignInSheet> findByIdTenantIdAndIdImportJobId(UUID tenantId,UUID importJobId);
 @Modifying(flushAutomatically=true,clearAutomatically=true)
 @Query(value="""
 UPDATE app.import_sign_in_sheet SET status='DOWNLOADED',downloaded_at=now(),updated_by=:requestingUserId
 WHERE tenant_id=:tenantId AND import_job_id=:importJobId AND requesting_user_id=:requestingUserId AND status='AVAILABLE' AND downloaded_at IS NULL AND expires_at>now()
 """,nativeQuery=true)
 int claimForDownload(@Param("tenantId") UUID tenantId,@Param("importJobId") UUID importJobId,@Param("requestingUserId") UUID requestingUserId);
 @Modifying(flushAutomatically=true,clearAutomatically=true)
 @Query(value="""
 UPDATE app.import_sign_in_sheet SET status='EXPIRED',updated_by=:requestingUserId
 WHERE tenant_id=:tenantId AND import_job_id=:importJobId AND requesting_user_id=:requestingUserId AND status='AVAILABLE' AND expires_at<=now()
 """,nativeQuery=true)
 int expireAvailable(@Param("tenantId") UUID tenantId,@Param("importJobId") UUID importJobId,@Param("requestingUserId") UUID requestingUserId);
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = """
            UPDATE app.import_sign_in_sheet
               SET status = 'EXPIRED', downloaded_at = NULL, updated_by = :requestingUserId
             WHERE tenant_id = :tenantId AND import_job_id = :importJobId
               AND requesting_user_id = :requestingUserId AND status = 'DOWNLOADED'
            """, nativeQuery = true)
    int expireAfterCacheMiss(@Param("tenantId") UUID tenantId,
            @Param("importJobId") UUID importJobId,
            @Param("requestingUserId") UUID requestingUserId);
}
