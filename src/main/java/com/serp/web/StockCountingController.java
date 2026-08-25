package com.serp.web;

import com.serp.domain.inventory.Product;
import com.serp.domain.inventory.StockCounting;
import com.serp.domain.inventory.StockCountingLine;
import com.serp.domain.inventory.Warehouse;
import com.serp.repository.ProductRepository;
import com.serp.repository.WarehouseRepository;
import com.serp.security.CurrentUser;
import com.serp.service.BusinessRuleViolationException;
import com.serp.service.StockCountingService;
import com.serp.web.dto.StockCountingDto;
import com.serp.web.dto.StockCountingLineDto;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/** bkz. "BARKODLU STOK SAYIM VE FARK ONAY EKRANLARI" master prompt. */
@RestController
@RequestMapping("/api/inventory/counting")
public class StockCountingController {

    private final StockCountingService stockCountingService;
    private final ProductRepository productRepository;
    private final WarehouseRepository warehouseRepository;

    public StockCountingController(
            StockCountingService stockCountingService, ProductRepository productRepository, WarehouseRepository warehouseRepository) {
        this.stockCountingService = stockCountingService;
        this.productRepository = productRepository;
        this.warehouseRepository = warehouseRepository;
    }

    /** bkz. Sayfa 1 (Scanner) açılışı - şirketin aktif DRAFT sayımını döner, yoksa YENİ bir
     * tane açar (bkz. sınıf yorumu StockCountingService). "Kör Sayım İzolasyonu" - bu yanıtta
     * `systemQuantity` HİÇ set edilmez. */
    @PostMapping("/active-draft")
    public StockCountingDto activeDraft(@RequestBody Map<String, Object> body) {
        Long companyId = CurrentUser.get().companyId();
        Long userId = CurrentUser.get().userId();
        Long warehouseId = body.get("warehouseId") == null ? null : Long.valueOf(String.valueOf(body.get("warehouseId")));
        String responsibleName = (String) body.get("responsibleName");
        if (warehouseId == null) {
            warehouseId = warehouseRepository.findByCompanyIdAndIsDefaultTrueAndIsDeletedFalse(companyId).stream()
                    .findFirst()
                    .map(Warehouse::getId)
                    .orElse(null);
        }
        if (warehouseId == null) {
            throw new BusinessRuleViolationException("Once bir depo seciniz");
        }
        StockCounting counting = stockCountingService.getOrCreateActiveDraft(companyId, userId, warehouseId, responsibleName);
        return toDto(counting, false);
    }

    @PutMapping("/{id}/warehouse")
    public StockCountingDto updateWarehouse(@PathVariable Long id, @RequestBody Map<String, Object> body) {
        Long companyId = CurrentUser.get().companyId();
        Long warehouseId = Long.valueOf(String.valueOf(body.get("warehouseId")));
        String responsibleName = (String) body.get("responsibleName");
        StockCounting counting = stockCountingService.updateWarehouseAndResponsible(companyId, id, warehouseId, responsibleName);
        return toDto(counting, false);
    }

    /** bkz. Sayfa 2 (diff-analysis) açılışı - onay bekleyen (en son COMPLETED) sayımı döner.
     * Spring'in `@RestController` metodundan {@code null} dönmesi belirsiz bir boş gövdeyle
     * sonuçlanır (istemci tarafında gerçek bir JSON `null`e GÜVENİLEMEZ) - bu yüzden yokluk
     * durumu HTTP 404 (`ResponseEntity.notFound()`) ile AÇIKÇA ifade edilir, frontend bunu
     * yakalayıp "onay bekleyen sayım yok" boş durumunu gösterir. */
    @GetMapping("/pending-approval")
    public ResponseEntity<StockCountingDto> pendingApproval() {
        Long companyId = CurrentUser.get().companyId();
        StockCounting counting = stockCountingService.getPendingApproval(companyId);
        if (counting == null) {
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.ok(toDto(counting, true));
    }

    @GetMapping("/{id}")
    public StockCountingDto getById(@PathVariable Long id) {
        Long companyId = CurrentUser.get().companyId();
        StockCounting counting = stockCountingService.getById(companyId, id);
        // bkz. "Kör Sayım İzolasyonu" - yalnızca COMPLETED/APPROVED (dondurulmuş) sayımlarda
        // sistem stoğu döner; DRAFT'ta bu uca dahi HİÇ verilmez.
        boolean includeSystemQuantity = counting.getStatus() != com.serp.domain.inventory.StockCountingStatus.DRAFT;
        return toDto(counting, includeSystemQuantity);
    }

    @PostMapping("/{id}/scan")
    public StockCountingDto scan(@PathVariable Long id, @RequestBody Map<String, String> body) {
        Long companyId = CurrentUser.get().companyId();
        String barcode = body.get("barcode");
        if (barcode == null || barcode.isBlank()) {
            throw new BusinessRuleViolationException("Barkod bos olamaz");
        }
        stockCountingService.scan(companyId, id, barcode);
        return toDto(stockCountingService.getById(companyId, id), false);
    }

    @PutMapping("/{id}/lines/{lineId}")
    public StockCountingDto setLineQuantity(@PathVariable Long id, @PathVariable Long lineId, @RequestBody Map<String, Object> body) {
        Long companyId = CurrentUser.get().companyId();
        BigDecimal quantity = new BigDecimal(String.valueOf(body.get("quantity")));
        stockCountingService.setLineQuantity(companyId, id, lineId, quantity);
        return toDto(stockCountingService.getById(companyId, id), false);
    }

    @DeleteMapping("/{id}/lines/{lineId}")
    public StockCountingDto deleteLine(@PathVariable Long id, @PathVariable Long lineId) {
        Long companyId = CurrentUser.get().companyId();
        stockCountingService.deleteLine(companyId, id, lineId);
        return toDto(stockCountingService.getById(companyId, id), false);
    }

    @PostMapping("/{id}/complete")
    public StockCountingDto complete(@PathVariable Long id) {
        Long companyId = CurrentUser.get().companyId();
        StockCounting counting = stockCountingService.complete(companyId, id);
        return toDto(counting, true);
    }

    @PostMapping("/{id}/approve")
    public StockCountingDto approve(@PathVariable Long id) {
        Long companyId = CurrentUser.get().companyId();
        Long userId = CurrentUser.get().userId();
        StockCounting counting = stockCountingService.approve(companyId, id, userId);
        return toDto(counting, true);
    }

    @PostMapping("/{id}/cancel")
    public StockCountingDto cancel(@PathVariable Long id) {
        Long companyId = CurrentUser.get().companyId();
        StockCounting counting = stockCountingService.cancel(companyId, id);
        return toDto(counting, true);
    }

    private StockCountingDto toDto(StockCounting counting, boolean includeSystemQuantity) {
        StockCountingDto dto = new StockCountingDto();
        dto.setId(counting.getId());
        dto.setCountingNumber(counting.getCountingNumber());
        dto.setWarehouseId(counting.getWarehouseId());
        dto.setWarehouseName(warehouseRepository.findById(counting.getWarehouseId()).map(Warehouse::getWarehouseName).orElse(null));
        dto.setResponsibleName(counting.getResponsibleName());
        dto.setStatus(counting.getStatus().name());
        dto.setCreatedAt(counting.getCreatedAt());
        dto.setCompletedAt(counting.getCompletedAt());
        dto.setApprovedAt(counting.getApprovedAt());

        List<StockCountingLine> lines = stockCountingService.lines(counting.getId());
        List<StockCountingLineDto> lineDtos = lines.stream().map(l -> toLineDto(l, includeSystemQuantity)).toList();
        dto.setLines(lineDtos);
        return dto;
    }

    private StockCountingLineDto toLineDto(StockCountingLine line, boolean includeSystemQuantity) {
        StockCountingLineDto dto = new StockCountingLineDto();
        dto.setId(line.getId());
        dto.setProductId(line.getProductId());
        dto.setBarcode(line.getBarcode());
        dto.setCountedQuantity(line.getCountedQuantity());
        Product product = productRepository.findById(line.getProductId()).orElse(null);
        if (product != null) {
            dto.setStockCode(product.getStockCode());
            dto.setProductName(product.getProductName());
            dto.setUnit(product.getUnit());
            dto.setUnitCost(product.getPurchasePrice());
        }
        // bkz. sınıf yorumu (madde 87) - "Kör Sayım İzolasyonu": bu bayrak false iken
        // systemQuantity DTO'ya HİÇ yazılmaz (null kalır, response'ta hiç anlamlı veri yoktur).
        if (includeSystemQuantity) {
            dto.setSystemQuantity(line.getSystemQuantity());
        }
        return dto;
    }
}
