package com.serp.repository;

import com.serp.domain.wms.WmsOutboundItem;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface WmsOutboundItemRepository extends JpaRepository<WmsOutboundItem, Long> {

    List<WmsOutboundItem> findByHeaderId(Long headerId);
}
