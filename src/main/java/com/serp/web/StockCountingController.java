package com.serp.web;

import com.serp.domain.inventory.Product;
import com.serp.domain.inventory.StockCounting;
import com.serp.domain.inventory.Warehouse;
import com.serp.domain.user.User;
import com.serp.repository.ProductRepository;
import com.serp.repository.UserRepository;
import com.serp.repository.WarehouseRepository;
import com.serp.security.CurrentUser;
import com.serp.service.BusinessRuleViolationException;
import com.serp.service.StockCountingService;
import com.serp.web.dto.StockCountingDto;
import com.serp.web.dto.StockCountingLineDto;
import com.serp.web.dto.StockCountingParticipantItemDto;
import com.serp.web.dto.StockCountingSummaryDto;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import org.springframework.web.bind.annotation.*;

/** bkz. "ÇOKLU PERSONEL DESTEKLİ STOK SAYIM MODÜLÜ" master prompt. */
@RestController
@RequestMapping("/api/inventory/counting")
public class StockCountingController {

    private final StockCountingService stockCountingService;
    private final ProductRepository productRepository;
    private final WarehouseRepository warehouseRepository;
    private final UserRepository userRepository;

    public StockCountingController(
            StockCountingService stockCountingService,
            ProductRepository productRepository,
            WarehouseRepository warehouseRepository,
            UserRepository userRepository) {
        this.stockCountingService = stockCountingService;
        this.productRepository = productRepository;
        this.warehouseRepository = warehouseRepository;
        this.userRepository = userRepository;
    }

    /** bkz. GÖREV bölüm 1 (Sayfa 1 - Stok Sayım Fişleri Listesi). */
    @GetMapping
    public List<StockCountingSummaryDto> list() {
        Long companyId = CurrentUser.get().companyId();
        return stockCountingService.list(companyId).stream().map(this::toSummaryDto).toList();
    }

    /** bkz. GÖREV bölüm 1 "Yeni Sayım Başlat Modalı". */
    @PostMapping
    public StockCountingDto create(@RequestBody Map<String, Object> body) {
        Long companyId = CurrentUser.get().companyId();
        Long userId = CurrentUser.get().userId();
        Long warehouseId = body.get("warehouseId") == null ? null : Long.valueOf(String.valueOf(body.get("warehouseId")));
        if (warehouseId == null) {
            throw new BusinessRuleViolationException("Depo seciniz");
        }
        String responsibleName = (String) body.get("responsibleName");
        String description = (String) body.get("description");
        boolean isBlindCounting = body.get("isBlindCounting") == null || Boolean.parseBoolean(String.valueOf(body.get("isBlindCounting")));
        StockCounting counting = stockCountingService.create(companyId, userId, warehouseId, responsibleName, description, isBlindCounting);
        return toDto(counting);
    }

    @GetMapping("/{id}")
    public StockCountingDto getById(@PathVariable Long id) {
        Long companyId = CurrentUser.get().companyId();
        return toDto(stockCountingService.getById(companyId, id));
    }

    @PostMapping("/{id}/scan")
    public StockCountingDto scan(@PathVariable Long id, @RequestBody Map<String, String> body) {
        Long companyId = CurrentUser.get().companyId();
        Long userId = CurrentUser.get().userId();
        String barcode = body.get("barcode");
        if (barcode == null || barcode.isBlank()) {
            throw new BusinessRuleViolationException("Barkod bos olamaz");
        }
        stockCountingService.scan(companyId, id, userId, barcode);
        return toDto(stockCountingService.getById(companyId, id));
    }

    @PostMapping("/{id}/adjust")
    public StockCountingDto adjust(@PathVariable Long id, @RequestBody Map<String, Object> body) {
        Long companyId = CurrentUser.get().companyId();
        Long userId = CurrentUser.get().userId();
        Long productId = Long.valueOf(String.valueOf(body.get("productId")));
        BigDecimal delta = new BigDecimal(String.valueOf(body.get("delta")));
        stockCountingService.adjust(companyId, id, userId, productId, delta);
        return toDto(stockCountingService.getById(companyId, id));
    }

    @PostMapping("/{id}/remove-product")
    public StockCountingDto removeProduct(@PathVariable Long id, @RequestBody Map<String, Object> body) {
        Long companyId = CurrentUser.get().companyId();
        Long userId = CurrentUser.get().userId();
        Long productId = Long.valueOf(String.valueOf(body.get("productId")));
        stockCountingService.removeProduct(companyId, id, userId, productId);
        return toDto(stockCountingService.getById(companyId, id));
    }

    @PostMapping("/{id}/pause")
    public StockCountingDto pause(@PathVariable Long id) {
        Long companyId = CurrentUser.get().companyId();
        return toDto(stockCountingService.pause(companyId, id));
    }

    @PostMapping("/{id}/resume")
    public StockCountingDto resume(@PathVariable Long id) {
        Long companyId = CurrentUser.get().companyId();
        return toDto(stockCountingService.resume(companyId, id));
    }

    @PostMapping("/{id}/complete")
    public StockCountingDto complete(@PathVariable Long id) {
        Long companyId = CurrentUser.get().companyId();
        return toDto(stockCountingService.complete(companyId, id));
    }

    /** bkz. PROGRESS madde 137 - "Sayımı Bitir / Analiz Et": farkları TASLAK stok fişine dönüştürür. */
    @PostMapping("/{id}/approve")
    public StockCountingDto approve(@PathVariable Long id) {
        Long companyId = CurrentUser.get().companyId();
        return toDto(stockCountingService.approve(companyId, id, CurrentUser.get().userId()));
    }

    @PostMapping("/{id}/cancel")
    public StockCountingDto cancel(@PathVariable Long id) {
        Long companyId = CurrentUser.get().companyId();
        return toDto(stockCountingService.cancel(companyId, id));
    }

    private StockCountingSummaryDto toSummaryDto(StockCounting counting) {
        StockCountingSummaryDto dto = new StockCountingSummaryDto();
        dto.setId(counting.getId());
        dto.setCountingNumber(counting.getCountingNumber());
        dto.setWarehouseName(warehouseRepository.findById(counting.getWarehouseId()).map(Warehouse::getWarehouseName).orElse(null));
        dto.setIsBlindCounting(counting.getIsBlindCounting());
        dto.setCreatedAt(counting.getCreatedAt());
        dto.setStatus(counting.getStatus().name());
        dto.setParticipantNames(participantNames(counting.getCompanyId(), counting.getId()));
        BigDecimal total = stockCountingService.consolidatedQuantities(counting.getId()).values().stream().reduce(BigDecimal.ZERO, BigDecimal::add);
        dto.setTotalQuantity(total);
        return dto;
    }

    private StockCountingDto toDto(StockCounting counting) {
        StockCountingDto dto = new StockCountingDto();
        dto.setId(counting.getId());
        dto.setCountingNumber(counting.getCountingNumber());
        dto.setWarehouseId(counting.getWarehouseId());
        dto.setWarehouseName(warehouseRepository.findById(counting.getWarehouseId()).map(Warehouse::getWarehouseName).orElse(null));
        dto.setResponsibleName(counting.getResponsibleName());
        dto.setDescription(counting.getDescription());
        dto.setIsBlindCounting(counting.getIsBlindCounting());
        dto.setStatus(counting.getStatus().name());
        dto.setCreatedAt(counting.getCreatedAt());
        dto.setCompletedAt(counting.getCompletedAt());
        dto.setApprovedAt(counting.getApprovedAt());
        dto.setParticipantNames(participantNames(counting.getCompanyId(), counting.getId()));

        Map<Long, BigDecimal> consolidated = stockCountingService.consolidatedQuantities(counting.getId());
        Map<Long, BigDecimal> systemQuantities = stockCountingService.resolveSystemQuantities(counting);
        Map<Long, String> recentBarcodes = stockCountingService.mostRecentBarcodeByProduct(counting.getId());
        List<StockCountingLineDto> lineDtos = consolidated.entrySet().stream()
                .map(e -> toLineDto(e.getKey(), e.getValue(), systemQuantities.get(e.getKey()), recentBarcodes.get(e.getKey())))
                .toList();
        dto.setLines(lineDtos);
        dto.setTotalQuantity(consolidated.values().stream().reduce(BigDecimal.ZERO, BigDecimal::add));

        // bkz. GÖREV bölüm 3 "Personel Detayı" - salt bilgi amaçlı, her yanıtta doldurulur
        // (scanner ekranı bu alanı basitçe göz ardı eder).
        Map<Long, String> userNames = userRepository.findByCompanyId(counting.getCompanyId()).stream()
                .collect(java.util.stream.Collectors.toMap(User::getId, u -> u.getFullName() != null ? u.getFullName() : u.getUsername()));
        List<StockCountingParticipantItemDto> breakdown = stockCountingService.participantBreakdownRaw(counting.getId()).stream()
                .map(row -> toParticipantItemDto((Long) row[0], (Long) row[1], (BigDecimal) row[2], userNames))
                .toList();
        dto.setParticipantBreakdown(breakdown);
        return dto;
    }

    private List<String> participantNames(Long companyId, Long stockCountingId) {
        Map<Long, String> userNames = userRepository.findByCompanyId(companyId).stream()
                .collect(java.util.stream.Collectors.toMap(User::getId, u -> u.getFullName() != null ? u.getFullName() : u.getUsername(), (a, b) -> a));
        return stockCountingService.participantUserIds(stockCountingId).stream().map(id -> userNames.getOrDefault(id, "#" + id)).toList();
    }

    private StockCountingLineDto toLineDto(Long productId, BigDecimal countedQuantity, BigDecimal systemQuantity, String barcode) {
        StockCountingLineDto dto = new StockCountingLineDto();
        dto.setProductId(productId);
        dto.setCountedQuantity(countedQuantity);
        dto.setSystemQuantity(systemQuantity);
        dto.setBarcode(barcode);
        Product product = productRepository.findById(productId).orElse(null);
        if (product != null) {
            dto.setStockCode(product.getStockCode());
            dto.setProductName(product.getProductName());
            dto.setUnit(product.getUnit());
            dto.setUnitCost(product.getPurchasePrice());
        }
        return dto;
    }

    private StockCountingParticipantItemDto toParticipantItemDto(Long productId, Long userId, BigDecimal quantity, Map<Long, String> userNames) {
        StockCountingParticipantItemDto dto = new StockCountingParticipantItemDto();
        dto.setProductId(productId);
        dto.setUserId(userId);
        dto.setUserName(userNames.getOrDefault(userId, "#" + userId));
        dto.setQuantity(quantity);
        Product product = productRepository.findById(productId).orElse(null);
        if (product != null) {
            dto.setStockCode(product.getStockCode());
            dto.setProductName(product.getProductName());
            dto.setUnit(product.getUnit());
        }
        return dto;
    }
}
