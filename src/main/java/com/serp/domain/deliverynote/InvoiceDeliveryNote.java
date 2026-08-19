package com.serp.domain.deliverynote;

import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "invoice_delivery_notes")
@Getter
@Setter
@NoArgsConstructor
public class InvoiceDeliveryNote {

    @EmbeddedId
    private InvoiceDeliveryNoteId id;

    public InvoiceDeliveryNote(Long invoiceId, Long deliveryNoteId) {
        this.id = new InvoiceDeliveryNoteId(invoiceId, deliveryNoteId);
    }
}
