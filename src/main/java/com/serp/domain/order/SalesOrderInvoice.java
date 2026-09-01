package com.serp.domain.order;

import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** bkz. PROGRESS madde 116 bölüm 13/22 - Satış Siparişi ↔ (doğrudan) Fatura bağlantısı. */
@Entity
@Table(name = "sales_order_invoices")
@Getter
@Setter
@NoArgsConstructor
public class SalesOrderInvoice {

    @EmbeddedId
    private SalesOrderInvoiceId id;

    public SalesOrderInvoice(Long orderId, Long invoiceId) {
        this.id = new SalesOrderInvoiceId(orderId, invoiceId);
    }
}
