package com.serp.repository;

import com.serp.domain.common.DocumentStatus;
import com.serp.domain.sales.Invoice;
import com.serp.domain.sales.PaymentType;
import java.time.LocalDate;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface InvoiceRepository extends JpaRepository<Invoice, Long> {

    List<Invoice> findByCustomerIdAndStatusAndPaymentTypeAndDueDateBefore(
            Long customerId, DocumentStatus status, PaymentType paymentType, LocalDate date);

    boolean existsByCustomerId(Long customerId);
}
