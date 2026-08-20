package com.serp.repository;

import com.serp.domain.purchase.PurchaseInvoice;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PurchaseInvoiceRepository extends JpaRepository<PurchaseInvoice, Long> {

    boolean existsBySupplierId(Long supplierId);
}
