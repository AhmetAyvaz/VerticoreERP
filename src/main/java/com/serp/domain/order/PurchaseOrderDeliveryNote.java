package com.serp.domain.order;

import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** bkz. PROGRESS madde 116 bölüm 22 - Satın Alma Siparişi ↔ (mal kabul) İrsaliye bağlantısı. */
@Entity
@Table(name = "purchase_order_delivery_notes")
@Getter
@Setter
@NoArgsConstructor
public class PurchaseOrderDeliveryNote {

    @EmbeddedId
    private PurchaseOrderDeliveryNoteId id;

    public PurchaseOrderDeliveryNote(Long orderId, Long deliveryNoteId) {
        this.id = new PurchaseOrderDeliveryNoteId(orderId, deliveryNoteId);
    }
}
