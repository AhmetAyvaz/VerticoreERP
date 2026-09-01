package com.serp.repository;

import com.serp.domain.order.PurchaseOrderInvoice;
import com.serp.domain.order.PurchaseOrderInvoiceId;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PurchaseOrderInvoiceRepository
        extends JpaRepository<PurchaseOrderInvoice, PurchaseOrderInvoiceId> {

    List<PurchaseOrderInvoice> findByIdOrderId(Long orderId);

    List<PurchaseOrderInvoice> findByIdPurchaseInvoiceId(Long purchaseInvoiceId);
}
