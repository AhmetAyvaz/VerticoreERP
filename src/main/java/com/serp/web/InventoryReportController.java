package com.serp.web;

import com.serp.domain.inventory.StockMovement;
import com.serp.repository.ProductRepository;
import com.serp.repository.StockMovementRepository;
import com.serp.security.CurrentUser;
import com.serp.web.dto.report.DeadStockRowDto;
import com.serp.web.dto.report.InventoryValuationRowDto;
import com.serp.web.dto.report.StockTurnoverRowDto;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * bkz. serp-spec.md SS3.5 (Stok Raporlari: Envanter Degeri, Stok Devir Hizi,
 * Olu Stok - Kritik Stok Raporu placeholder oldugundan burada yok).
 *
 * Basitlestirme notu: Stok Devir Hizi burada "toplam cikis miktari / guncel
 * stok" ile yaklasik hesaplanir; FIFO/agirlikli ortalama maliyet bazli tam
 * COGS hesaplamasi Faz 1 kapsami disidir.
 */
@RestController
@RequestMapping("/api/inventory/reports")
public class InventoryReportController {

    private final ProductRepository productRepository;
    private final StockMovementRepository stockMovementRepository;

    public InventoryReportController(ProductRepository productRepository, StockMovementRepository stockMovementRepository) {
        this.productRepository = productRepository;
        this.stockMovementRepository = stockMovementRepository;
    }

    @GetMapping("/valuation")
    public List<InventoryValuationRowDto> valuation() {
        Long companyId = CurrentUser.get().companyId();
        return productRepository.findAll().stream()
                .filter(p -> companyId.equals(p.getCompanyId()) && !Boolean.TRUE.equals(p.getIsDeleted()))
                .map(p -> new InventoryValuationRowDto(
                        p.getId(), p.getProductName(), p.getCurrentStock(), p.getPurchasePrice(), p.getCurrentStock().multiply(p.getPurchasePrice())))
                .sorted(Comparator.comparing(InventoryValuationRowDto::getTotalValue).reversed())
                .toList();
    }

    @GetMapping("/turnover")
    public List<StockTurnoverRowDto> turnover() {
        Long companyId = CurrentUser.get().companyId();
        Map<Long, BigDecimal> totalOutByProduct = stockMovementRepository.findByCompanyIdOrderByMovementDateDesc(companyId).stream()
                .collect(Collectors.groupingBy(
                        StockMovement::getProductId,
                        Collectors.reducing(BigDecimal.ZERO, StockMovement::getQuantityOut, BigDecimal::add)));
        return productRepository.findAll().stream()
                .filter(p -> companyId.equals(p.getCompanyId()) && !Boolean.TRUE.equals(p.getIsDeleted()))
                .map(p -> {
                    BigDecimal totalOut = totalOutByProduct.getOrDefault(p.getId(), BigDecimal.ZERO);
                    BigDecimal ratio = p.getCurrentStock().signum() == 0
                            ? BigDecimal.ZERO
                            : totalOut.divide(p.getCurrentStock(), 2, RoundingMode.HALF_UP);
                    return new StockTurnoverRowDto(p.getId(), p.getProductName(), totalOut, p.getCurrentStock(), ratio);
                })
                .sorted(Comparator.comparing(StockTurnoverRowDto::getTurnoverRatio).reversed())
                .toList();
    }

    @GetMapping("/dead-stock")
    public List<DeadStockRowDto> deadStock(@RequestParam(defaultValue = "90") int days) {
        Long companyId = CurrentUser.get().companyId();
        LocalDateTime cutoff = LocalDateTime.now().minusDays(days);
        List<StockMovement> movements = stockMovementRepository.findByCompanyIdOrderByMovementDateDesc(companyId);
        Map<Long, LocalDateTime> lastOutByProduct = movements.stream()
                .filter(m -> m.getQuantityOut() != null && m.getQuantityOut().signum() > 0)
                .collect(Collectors.groupingBy(
                        StockMovement::getProductId,
                        Collectors.reducing(null, StockMovement::getMovementDate, (a, b) -> a == null || (b != null && b.isAfter(a)) ? b : a)));

        return productRepository.findAll().stream()
                .filter(p -> companyId.equals(p.getCompanyId())
                        && !Boolean.TRUE.equals(p.getIsDeleted())
                        && p.getCurrentStock().signum() > 0)
                .filter(p -> {
                    LocalDateTime lastOut = lastOutByProduct.get(p.getId());
                    return lastOut == null || lastOut.isBefore(cutoff);
                })
                .map(p -> new DeadStockRowDto(p.getId(), p.getProductName(), p.getCurrentStock(), lastOutByProduct.get(p.getId())))
                .toList();
    }
}
