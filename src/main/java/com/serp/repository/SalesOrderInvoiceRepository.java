package com.serp.repository;

import com.serp.domain.order.SalesOrderInvoice;
import com.serp.domain.order.SalesOrderInvoiceId;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SalesOrderInvoiceRepository extends JpaRepository<SalesOrderInvoice, SalesOrderInvoiceId> {

    List<SalesOrderInvoice> findByIdOrderId(Long orderId);

    List<SalesOrderInvoice> findByIdInvoiceId(Long invoiceId);
}
