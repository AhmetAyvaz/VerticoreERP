package com.serp.web;

import com.serp.domain.inventory.Product;
import com.serp.domain.inventory.StockTransfer;
import com.serp.domain.inventory.Warehouse;
import com.serp.repository.ProductRepository;
import com.serp.repository.StockMovementRepository;
import com.serp.repository.StockTransferRepository;
import com.serp.repository.WarehouseRepository;
import com.serp.security.CurrentUser;
import com.serp.service.StockTransferService;
import com.serp.web.dto.StockTransferDto;
import com.serp.web.dto.StockTransferItemDto;
import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.data.domain.Sort;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

/**
 * bkz. "DEPO TRANSFER FİŞİ MİMARİSİ VE STOK BUTONLARI UI STANDARTLAŞTIRMASI" master promptu.
 *
 * @deprecated bkz. PROGRESS madde 137 - depo transferi artık Merkezi Stok Fişleri Konsolunda
 *     (fiş türü TRANSFER, {@code /api/inventory/vouchers}). Bu uçlar geriye uyumluluk + test
 *     kararlılığı için korunur, yeni UI çağırmaz. {@code warehouse-balance} yardımcı ucu hâlâ
 *     kullanılabilir.
 */
@Deprecated
@RestController
@RequestMapping("/api/inventory/stock-transfers")
public class StockTransferController {

    private final StockTransferRepository stockTransferRepository;
    private final StockTransferService stockTransferService;
    private final WarehouseRepository warehouseRepository;
    private final ProductRepository productRepository;
    private final StockMovementRepository stockMovementRepository;

    public StockTransferController(
            StockTransferRepository stockTransferRepository,
            StockTransferService stockTransferService,
            WarehouseRepository warehouseRepository,
            ProductRepository productRepository,
            StockMovementRepository stockMovementRepository) {
        this.stockTransferRepository = stockTransferRepository;
        this.stockTransferService = stockTransferService;
        this.warehouseRepository = warehouseRepository;
        this.productRepository = productRepository;
        this.stockMovementRepository = stockMovementRepository;
    }

    @GetMapping
    @Transactional(readOnly = true)
    public List<StockTransferDto> list() {
        Long companyId = CurrentUser.get().companyId();
        return stockTransferRepository.findByCompanyIdAndIsDeletedFalseOrderByIdDesc(companyId).stream()
                .map(this::toDto)
                .toList();
    }

    @GetMapping("/{id}")
    @Transactional(readOnly = true)
    public ResponseEntity<StockTransferDto> get(@PathVariable Long id) {
        Long companyId = CurrentUser.get().companyId();
        return stockTransferRepository
                .findById(id)
                .filter(tg_ -> com.serp.security.TenantGuard.sameCompany(tg_.getCompanyId()))
                .filter(t -> companyId.equals(t.getCompanyId()))
                .map(t -> ResponseEntity.ok(toDto(t)))
                .orElse(ResponseEntity.notFound().build());
    }

    /** bkz. GÖREV bölüm 2.B "Mevcut Stok" rozeti - Çıkış Deposu + Ürün seçildiği an canlı okunur. */
    @GetMapping("/warehouse-balance")
    @Transactional(readOnly = true)
    public BigDecimal warehouseBalance(@RequestParam Long warehouseId, @RequestParam Long productId) {
        Long companyId = CurrentUser.get().companyId();
        BigDecimal balance = stockMovementRepository.sumBalanceByWarehouseAndProduct(companyId, warehouseId, productId);
        return balance == null ? BigDecimal.ZERO : balance;
    }

    @PostMapping
    @Transactional
    public StockTransferDto create(@RequestBody StockTransferDto request) {
        Long companyId = CurrentUser.get().companyId();
        Long userId = CurrentUser.get().userId();
        StockTransfer saved = stockTransferService.create(companyId, userId, request);
        return toDto(saved);
    }

    @PostMapping("/{id}/cancel")
    @Transactional
    public StockTransferDto cancel(@PathVariable Long id) {
        Long companyId = CurrentUser.get().companyId();
        StockTransfer cancelled = stockTransferService.cancel(companyId, id);
        return toDto(cancelled);
    }

    private StockTransferDto toDto(StockTransfer transfer) {
        StockTransferDto dto = new StockTransferDto();
        dto.setId(transfer.getId());
        dto.setTransferNumber(transfer.getTransferNumber());
        dto.setTransferDate(transfer.getTransferDate());
        dto.setSourceWarehouseId(transfer.getSourceWarehouseId());
        dto.setTargetWarehouseId(transfer.getTargetWarehouseId());
        dto.setNotes(transfer.getNotes());
        dto.setStatus(transfer.getStatus() == null ? null : transfer.getStatus().name());

        Map<Long, Warehouse> warehouseById = new HashMap<>();
        warehouseRepository.findById(transfer.getSourceWarehouseId()).ifPresent(w -> warehouseById.put(w.getId(), w));
        warehouseRepository.findById(transfer.getTargetWarehouseId()).ifPresent(w -> warehouseById.put(w.getId(), w));
        Warehouse source = warehouseById.get(transfer.getSourceWarehouseId());
        Warehouse target = warehouseById.get(transfer.getTargetWarehouseId());
        dto.setSourceWarehouseName(source == null ? null : source.getWarehouseName());
        dto.setTargetWarehouseName(target == null ? null : target.getWarehouseName());

        dto.setItems(transfer.getItems().stream().map(item -> {
            StockTransferItemDto itemDto = new StockTransferItemDto();
            itemDto.setId(item.getId());
            itemDto.setProductId(item.getProductId());
            itemDto.setQuantity(item.getQuantity());
            itemDto.setUnitCost(item.getUnitCost());
            itemDto.setLotNo(item.getLotNo());
            itemDto.setExpiryDate(item.getExpiryDate());
            productRepository.findById(item.getProductId()).ifPresent(p -> {
                itemDto.setStockCode(p.getStockCode());
                itemDto.setProductName(p.getProductName());
                itemDto.setUnit(p.getUnit());
            });
            return itemDto;
        }).toList());

        return dto;
    }
}
