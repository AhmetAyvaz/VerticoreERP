package com.serp.web;

import com.serp.domain.inventory.Product;
import com.serp.domain.inventory.StockMovement;
import com.serp.domain.inventory.StockMovementType;
import com.serp.repository.ProductRepository;
import com.serp.repository.StockMovementRepository;
import com.serp.security.CurrentUser;
import com.serp.service.BusinessRuleViolationException;
import com.serp.service.StockMovementService;
import com.serp.web.dto.StockMovementDto;
import com.serp.web.dto.StockOpeningLineDto;
import com.serp.web.dto.StockOpeningRequestDto;
import java.util.ArrayList;
import java.util.List;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** bkz. serp-spec.md SS3.4 (Stok Hareketleri) ve GÖREV bölüm 3.B.1 (Stok Açılış Fişi). */
@RestController
@RequestMapping("/api/inventory/stock-movements")
public class StockMovementController {

    private final StockMovementRepository stockMovementRepository;
    private final ProductRepository productRepository;
    private final StockMovementService stockMovementService;

    public StockMovementController(
            StockMovementRepository stockMovementRepository,
            ProductRepository productRepository,
            StockMovementService stockMovementService) {
        this.stockMovementRepository = stockMovementRepository;
        this.productRepository = productRepository;
        this.stockMovementService = stockMovementService;
    }

    @GetMapping
    public List<StockMovementDto> list() {
        Long companyId = CurrentUser.get().companyId();
        return stockMovementRepository.findByCompanyIdOrderByMovementDateDesc(companyId).stream()
                .map(this::toDto)
                .toList();
    }

    /** bkz. GÖREV bölüm 3.B.1 - stok miktarı karttan elle değiştirilemez; ilk stok girişi bu uc
     * noktayla (coklu kalemli, tek seferlik) yapılır. Hizmet turu urunler stok tutmadigindan
     * (bkz. bölüm 3.A "Stok sekmesi bypass") bu tur kalemler reddedilir. */
    @PostMapping("/opening")
    @Transactional
    public List<StockMovementDto> createOpening(@RequestBody StockOpeningRequestDto request) {
        Long companyId = CurrentUser.get().companyId();
        List<StockMovement> created = new ArrayList<>();
        for (StockOpeningLineDto line : request.getLines()) {
            Product product = productRepository
                    .findById(line.getProductId())
                    .orElseThrow(() -> new IllegalArgumentException("Urun bulunamadi: id=" + line.getProductId()));
            if ("HIZMET".equals(product.getProductType())) {
                throw new BusinessRuleViolationException(
                        product.getProductName() + " bir Hizmet urunudur, stok acilis fisine dahil edilemez.");
            }
            if (line.getWarehouseId() == null) {
                throw new BusinessRuleViolationException(product.getProductName() + " icin depo secilmelidir.");
            }
            if (line.getQuantity() == null || line.getQuantity().signum() <= 0) {
                throw new BusinessRuleViolationException(product.getProductName() + " icin miktar sifirdan buyuk olmalidir.");
            }
            created.add(stockMovementService.recordIn(
                    companyId,
                    line.getProductId(),
                    line.getWarehouseId(),
                    StockMovementType.ACILIS,
                    null,
                    line.getQuantity(),
                    line.getUnitCost()));
        }
        return created.stream().map(this::toDto).toList();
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
