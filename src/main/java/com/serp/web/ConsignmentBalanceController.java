package com.serp.web;

import com.serp.domain.inventory.ConsignmentBalance;
import com.serp.domain.inventory.Product;
import com.serp.repository.ConsignmentBalanceRepository;
import com.serp.repository.ProductRepository;
import com.serp.security.CurrentUser;
import java.math.BigDecimal;
import java.util.List;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * bkz. PROGRESS madde 173 - "Konsinye Sat" akışı: bir müşteride bekleyen (daha önce {@code
 * StockVoucherService} CONSIGNMENT/OUT ile fiilen sevk edilmiş, henüz faturalanmamış) konsinye
 * kalemlerini listeler. {@code ConsignmentController} (madde 137'den beri @Deprecated - eski
 * manuel /receive /consume uçları) ile karıştırılmamalı; bu, o eskinin yerini alan YENİ akışın
 * salt-okunur, faturalama-öncesi seçim ekranı için veri kaynağıdır.
 */
@RestController
@RequestMapping("/api/inventory/consignment-balances")
public class ConsignmentBalanceController {

    private final ConsignmentBalanceRepository repository;
    private final ProductRepository productRepository;

    public ConsignmentBalanceController(ConsignmentBalanceRepository repository, ProductRepository productRepository) {
        this.repository = repository;
        this.productRepository = productRepository;
    }

    /** Bir tarafta (varsayılan CUSTOMER/OUT) bekleyen, faturalanmamış konsinye bakiyeleri. */
    @GetMapping
    public List<ConsignmentBalanceDto> openBalances(
            @RequestParam Long partyId,
            @RequestParam(defaultValue = "CUSTOMER") String partyType,
            @RequestParam(defaultValue = "OUT") String direction) {
        Long companyId = CurrentUser.get().companyId();
        return repository.findByCompanyIdAndDirectionAndPartyTypeAndPartyId(companyId, direction, partyType, partyId).stream()
                .filter(b -> b.getQtyOnHand() != null && b.getQtyOnHand().signum() > 0)
                .map(this::toDto)
                .toList();
    }

    private ConsignmentBalanceDto toDto(ConsignmentBalance b) {
        ConsignmentBalanceDto dto = new ConsignmentBalanceDto();
        dto.setProductId(b.getProductId());
        dto.setQtyOnHand(b.getQtyOnHand());
        Product p = productRepository.findById(b.getProductId()).orElse(null);
        if (p != null) {
            dto.setProductName(p.getProductName());
            dto.setStockCode(p.getStockCode());
            dto.setUnit(p.getUnit());
            dto.setSalesPrice(p.getSalesPrice());
            dto.setSalesVatRate(p.getSalesVatRate());
            // bkz. PROGRESS madde 194 - "Konsinye Al" (PURCHASE/IN yön) ekranı bu alanları
            // kullanır - salesPrice/salesVatRate ile AYNI, yalnızca yön farklı.
            dto.setPurchasePrice(p.getPurchasePrice());
            dto.setPurchaseVatRate(p.getPurchaseVatRate());
        }
        return dto;
    }

    @Getter
    @Setter
    @NoArgsConstructor
    public static class ConsignmentBalanceDto {
        private Long productId;
        private String productName;
        private String stockCode;
        private String unit;
        private BigDecimal qtyOnHand;
        private BigDecimal salesPrice;
        private BigDecimal salesVatRate;
        private BigDecimal purchasePrice;
        private BigDecimal purchaseVatRate;
    }
}
