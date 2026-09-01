package com.serp.repository;

import com.serp.domain.order.SalesOfferOrder;
import com.serp.domain.order.SalesOfferOrderId;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SalesOfferOrderRepository extends JpaRepository<SalesOfferOrder, SalesOfferOrderId> {

    List<SalesOfferOrder> findByIdOfferId(Long offerId);

    List<SalesOfferOrder> findByIdOrderId(Long orderId);
}
