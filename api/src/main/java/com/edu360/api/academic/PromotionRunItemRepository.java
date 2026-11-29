package com.edu360.api.academic;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface PromotionRunItemRepository extends JpaRepository<PromotionRunItem, PromotionRunItemId> {
    List<PromotionRunItem> findByIdTenantIdAndPromotionRunIdOrderByCreatedAt(UUID tenantId, UUID promotionRunId);
    Optional<PromotionRunItem> findByIdTenantIdAndPromotionRunIdAndIdPromotionRunItemId(
            UUID tenantId, UUID promotionRunId, UUID promotionRunItemId);
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select item from PromotionRunItem item where item.id.tenantId=:tenantId and item.promotionRunId=:runId and item.id.promotionRunItemId=:itemId")
    Optional<PromotionRunItem> findForUpdate(@Param("tenantId") UUID tenantId,@Param("runId") UUID runId,@Param("itemId") UUID itemId);
    boolean existsByIdTenantIdAndPromotionRunId(UUID tenantId, UUID promotionRunId);
    long deleteByIdTenantIdAndPromotionRunId(UUID tenantId, UUID promotionRunId);
}
