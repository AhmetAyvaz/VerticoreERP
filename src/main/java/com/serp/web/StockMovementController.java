package com.serp.web;

import com.serp.domain.inventory.StockMovement;
import com.serp.repository.StockMovementRepository;
import com.serp.security.CurrentUser;
import com.serp.web.dto.StockMovementDto;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** bkz. serp-spec.md SS3.4 (Stok Hareketleri). */
@RestController
@RequestMapping("/api/inventory/stock-movements")
public class StockMovementController {

    private final StockMovementRepository stockMovementRepository;

    public StockMovementController(StockMovementRepository stockMovementRepository) {
        this.stockMovementRepository = stockMovementRepository;
    }

    @GetMapping
    public List<StockMovementDto> list() {
        Long companyId = CurrentUser.get().companyId();
        return stockMovementRepository.findByCompanyIdOrderByMovementDateDesc(companyId).stream()
                .map(this::toDto)
                .toList();
    }

    private StockMovementDto toDto(StockMovement movement) {
        StockMovementDto dto = new StockMovementDto();
        dto.setId(movement.getId());
        dto.setProductId(movement.getProductId());
        dto.setWarehouseId(movement.getWarehouseId());
        dto.setMovementType(movement.getMovementType() == null ? null : movement.getMovementType().name());
        dto.setSourceDocumentId(movement.getSourceDocumentId());
        dto.setQuantityIn(movement.getQuantityIn());
        dto.setQuantityOut(movement.getQuantityOut());
        dto.setUnitCost(movement.getUnitCost());
        dto.setMovementDate(movement.getMovementDate());
        return dto;
    }
}
