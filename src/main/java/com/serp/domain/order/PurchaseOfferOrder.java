package com.serp.domain.order;

import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** bkz. PROGRESS madde 116 bölüm 22 - Satın Alma Teklifi ↔ Sipariş bağlantısı. */
@Entity
@Table(name = "purchase_offer_orders")
@Getter
@Setter
@NoArgsConstructor
public class PurchaseOfferOrder {

    @EmbeddedId
    private PurchaseOfferOrderId id;

    public PurchaseOfferOrder(Long offerId, Long orderId) {
        this.id = new PurchaseOfferOrderId(offerId, orderId);
    }
}
