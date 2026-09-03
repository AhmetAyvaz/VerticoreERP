package com.serp.repository;

import com.serp.domain.sales.PosReceiptPayment;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PosReceiptPaymentRepository extends JpaRepository<PosReceiptPayment, Long> {
    List<PosReceiptPayment> findByReceiptIdOrderBySortOrderAsc(Long receiptId);
}
