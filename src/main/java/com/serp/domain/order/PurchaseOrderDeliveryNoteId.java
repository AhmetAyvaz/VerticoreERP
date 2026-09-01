package com.serp.domain.order;

import jakarta.persistence.Embeddable;
import java.io.Serializable;
import java.util.Objects;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Embeddable
@Getter
@Setter
@NoArgsConstructor
public class PurchaseOrderDeliveryNoteId implements Serializable {

    private Long orderId;
    private Long deliveryNoteId;

    public PurchaseOrderDeliveryNoteId(Long orderId, Long deliveryNoteId) {
        this.orderId = orderId;
        this.deliveryNoteId = deliveryNoteId;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof PurchaseOrderDeliveryNoteId that)) return false;
        return Objects.equals(orderId, that.orderId) && Objects.equals(deliveryNoteId, that.deliveryNoteId);
    }

    @Override
    public int hashCode() {
        return Objects.hash(orderId, deliveryNoteId);
    }
}
