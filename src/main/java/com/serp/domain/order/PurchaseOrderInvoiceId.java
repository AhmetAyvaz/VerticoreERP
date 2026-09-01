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
public class PurchaseOrderInvoiceId implements Serializable {

    private Long orderId;
    private Long purchaseInvoiceId;

    public PurchaseOrderInvoiceId(Long orderId, Long purchaseInvoiceId) {
        this.orderId = orderId;
        this.purchaseInvoiceId = purchaseInvoiceId;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof PurchaseOrderInvoiceId that)) return false;
        return Objects.equals(orderId, that.orderId) && Objects.equals(purchaseInvoiceId, that.purchaseInvoiceId);
    }

    @Override
    public int hashCode() {
        return Objects.hash(orderId, purchaseInvoiceId);
    }
}
