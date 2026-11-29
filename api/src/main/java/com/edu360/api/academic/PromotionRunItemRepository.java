package com.edu360.api.academic;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface PromotionRunItemRepository extends JpaRepository<PromotionRunItem, PromotionRunItemId> {
    List<PromotionRunItem> findByIdTenantIdAndPromotionRunIdOrderByCreatedAt(UUID tenantId, UUID promotionRunId);
    Optional<PromotionRunItem> findByIdTenantIdAndPromotionRunIdAndIdPromotionRunItemId(
            UUID tenantId, UUID promotionRunId, UUID promotionRunItemId);
    boolean existsByIdTenantIdAndPromotionRunId(UUID tenantId, UUID promotionRunId);
    long deleteByIdTenantIdAndPromotionRunId(UUID tenantId, UUID promotionRunId);
}
