package com.serp.service;

import com.serp.domain.inventory.Product;
import com.serp.domain.inventory.StockMovement;
import com.serp.domain.inventory.StockMovementType;
import com.serp.repository.ProductRepository;
import com.serp.repository.StockMovementRepository;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** stock_movements kaydi olusturan ve products.current_stock'u guncelleyen ortak servis. */
@Service
public class StockMovementService {

    private final StockMovementRepository stockMovementRepository;
    private final ProductRepository productRepository;

    public StockMovementService(StockMovementRepository stockMovementRepository, ProductRepository productRepository) {
        this.stockMovementRepository = stockMovementRepository;
        this.productRepository = productRepository;
    }

    @Transactional
    public StockMovement recordIn(
            Long companyId,
            Long productId,
            Long warehouseId,
            StockMovementType movementType,
            Long sourceDocumentId,
            BigDecimal quantity,
            BigDecimal unitCost) {
        adjustProductStock(productId, quantity);
        return save(companyId, productId, warehouseId, movementType, sourceDocumentId, quantity, BigDecimal.ZERO, unitCost);
    }

    @Transactional
    public StockMovement recordOut(
            Long companyId,
            Long productId,
            Long warehouseId,
            StockMovementType movementType,
            Long sourceDocumentId,
            BigDecimal quantity,
            BigDecimal unitCost) {
        adjustProductStock(productId, quantity.negate());
        return save(companyId, productId, warehouseId, movementType, sourceDocumentId, BigDecimal.ZERO, quantity, unitCost);
    }

    private void adjustProductStock(Long productId, BigDecimal delta) {
        Product product = productRepository.findById(productId).orElseThrow(
                () -> new IllegalStateException("Urun bulunamadi: id=" + productId));
        product.setCurrentStock(product.getCurrentStock().add(delta));
        productRepository.save(product);
    }

    private StockMovement save(
            Long companyId,
            Long productId,
            Long warehouseId,
            StockMovementType movementType,
            Long sourceDocumentId,
            BigDecimal quantityIn,
            BigDecimal quantityOut,
            BigDecimal unitCost) {
        StockMovement movement = new StockMovement();
        movement.setCompanyId(companyId);
        movement.setProductId(productId);
        movement.setWarehouseId(warehouseId);
        movement.setMovementType(movementType);
        movement.setSourceDocumentId(sourceDocumentId);
        movement.setQuantityIn(quantityIn);
        movement.setQuantityOut(quantityOut);
        movement.setUnitCost(unitCost);
        movement.setMovementDate(LocalDateTime.now());
        return stockMovementRepository.save(movement);
    }
}
