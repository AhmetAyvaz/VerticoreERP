package com.serp.domain.order;

import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** bkz. PROGRESS madde 116 bölüm 22 - Satış Siparişi ↔ İrsaliye bağlantısı. */
@Entity
@Table(name = "sales_order_delivery_notes")
@Getter
@Setter
@NoArgsConstructor
public class SalesOrderDeliveryNote {

    @EmbeddedId
    private SalesOrderDeliveryNoteId id;

    public SalesOrderDeliveryNote(Long orderId, Long deliveryNoteId) {
        this.id = new SalesOrderDeliveryNoteId(orderId, deliveryNoteId);
    }
}
