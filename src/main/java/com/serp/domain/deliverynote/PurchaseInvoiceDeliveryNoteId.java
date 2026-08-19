package com.serp.domain.deliverynote;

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
public class PurchaseInvoiceDeliveryNoteId implements Serializable {

    private Long purchaseInvoiceId;
    private Long deliveryNoteId;

    public PurchaseInvoiceDeliveryNoteId(Long purchaseInvoiceId, Long deliveryNoteId) {
        this.purchaseInvoiceId = purchaseInvoiceId;
        this.deliveryNoteId = deliveryNoteId;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof PurchaseInvoiceDeliveryNoteId that)) return false;
        return Objects.equals(purchaseInvoiceId, that.purchaseInvoiceId)
                && Objects.equals(deliveryNoteId, that.deliveryNoteId);
    }

    @Override
    public int hashCode() {
        return Objects.hash(purchaseInvoiceId, deliveryNoteId);
    }
}
