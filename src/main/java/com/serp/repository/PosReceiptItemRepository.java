package com.serp.repository;

import com.serp.domain.sales.PosReceiptItem;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PosReceiptItemRepository extends JpaRepository<PosReceiptItem, Long> {

    List<PosReceiptItem> findByReceiptId(Long receiptId);

    List<PosReceiptItem> findByReceiptIdIn(List<Long> receiptIds);
}
