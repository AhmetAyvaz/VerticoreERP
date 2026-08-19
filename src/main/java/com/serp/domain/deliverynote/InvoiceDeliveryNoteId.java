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
public class InvoiceDeliveryNoteId implements Serializable {

    private Long invoiceId;
    private Long deliveryNoteId;

    public InvoiceDeliveryNoteId(Long invoiceId, Long deliveryNoteId) {
        this.invoiceId = invoiceId;
        this.deliveryNoteId = deliveryNoteId;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof InvoiceDeliveryNoteId that)) return false;
        return Objects.equals(invoiceId, that.invoiceId) && Objects.equals(deliveryNoteId, that.deliveryNoteId);
    }

    @Override
    public int hashCode() {
        return Objects.hash(invoiceId, deliveryNoteId);
    }
}
