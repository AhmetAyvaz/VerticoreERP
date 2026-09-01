package com.serp.domain.order;

import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** bkz. PROGRESS madde 116 bölüm 13/22 - Satın Alma Siparişi ↔ (doğrudan) Fatura bağlantısı. */
@Entity
@Table(name = "purchase_order_invoices")
@Getter
@Setter
@NoArgsConstructor
public class PurchaseOrderInvoice {

    @EmbeddedId
    private PurchaseOrderInvoiceId id;

    public PurchaseOrderInvoice(Long orderId, Long purchaseInvoiceId) {
        this.id = new PurchaseOrderInvoiceId(orderId, purchaseInvoiceId);
    }
}
