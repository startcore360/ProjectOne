package com.edu360.api.academic;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import java.io.Serializable;
import java.util.Objects;
import java.util.UUID;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Embeddable
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class PromotionRunItemId implements Serializable {
    @Column(name = "tenant_id", nullable = false)
    private UUID tenantId;
    @Column(name = "promotion_run_item_id", nullable = false)
    private UUID promotionRunItemId;

    @Override public boolean equals(Object value) {
        if (this == value) return true;
        if (!(value instanceof PromotionRunItemId that)) return false;
        return Objects.equals(tenantId, that.tenantId)
                && Objects.equals(promotionRunItemId, that.promotionRunItemId);
    }
    @Override public int hashCode() { return Objects.hash(tenantId, promotionRunItemId); }
}
