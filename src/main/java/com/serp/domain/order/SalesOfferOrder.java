package com.serp.domain.order;

import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** bkz. PROGRESS madde 116 bölüm 22 - Teklif ↔ Sipariş bağlantısı (mevcut
 * {@code invoice_delivery_notes} deseni: bileşik PK, denormalizasyon yok). */
@Entity
@Table(name = "sales_offer_orders")
@Getter
@Setter
@NoArgsConstructor
public class SalesOfferOrder {

    @EmbeddedId
    private SalesOfferOrderId id;

    public SalesOfferOrder(Long offerId, Long orderId) {
        this.id = new SalesOfferOrderId(offerId, orderId);
    }
}
