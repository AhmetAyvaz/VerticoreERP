package com.serp.repository;

import com.serp.domain.order.PurchaseOfferOrder;
import com.serp.domain.order.PurchaseOfferOrderId;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PurchaseOfferOrderRepository
        extends JpaRepository<PurchaseOfferOrder, PurchaseOfferOrderId> {

    List<PurchaseOfferOrder> findByIdOfferId(Long offerId);

    List<PurchaseOfferOrder> findByIdOrderId(Long orderId);
}
