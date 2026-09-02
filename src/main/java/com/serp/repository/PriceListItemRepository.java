package com.serp.repository;

import com.serp.domain.pricing.PriceListItem;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

/** bkz. PROGRESS madde 126 FAZ 1. */
public interface PriceListItemRepository extends JpaRepository<PriceListItem, Long> {

    List<PriceListItem> findByPriceListId(Long priceListId);

    List<PriceListItem> findByPriceListIdOrderByProductIdAscMinimumQuantityAsc(Long priceListId);

    List<PriceListItem> findByPriceListIdInAndProductId(List<Long> priceListIds, Long productId);

    void deleteByPriceListId(Long priceListId);

    long countByPriceListId(Long priceListId);
}
