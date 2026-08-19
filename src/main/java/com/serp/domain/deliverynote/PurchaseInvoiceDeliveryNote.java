package com.serp.domain.deliverynote;

import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "purchase_invoice_delivery_notes")
@Getter
@Setter
@NoArgsConstructor
public class PurchaseInvoiceDeliveryNote {

    @EmbeddedId
    private PurchaseInvoiceDeliveryNoteId id;

    public PurchaseInvoiceDeliveryNote(Long purchaseInvoiceId, Long deliveryNoteId) {
        this.id = new PurchaseInvoiceDeliveryNoteId(purchaseInvoiceId, deliveryNoteId);
    }
}
