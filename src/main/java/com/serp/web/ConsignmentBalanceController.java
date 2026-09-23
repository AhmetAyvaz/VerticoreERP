package com.serp.web;

import com.serp.domain.inventory.ConsignmentBalance;
import com.serp.domain.inventory.Product;
import com.serp.repository.ConsignmentBalanceRepository;
import com.serp.repository.CustomerRepository;
import com.serp.repository.ProductRepository;
import com.serp.repository.SupplierRepository;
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
    private final CustomerRepository customerRepository;
    private final SupplierRepository supplierRepository;

    public ConsignmentBalanceController(
            ConsignmentBalanceRepository repository,
            ProductRepository productRepository,
            CustomerRepository customerRepository,
            SupplierRepository supplierRepository) {
        this.repository = repository;
        this.productRepository = productRepository;
        this.customerRepository = customerRepository;
        this.supplierRepository = supplierRepository;
    }

    /** bkz. UI/UX yeniden tasarım paketi madde 1 - "Konsinye Stok Durumu" raporu: TÜM taraflardaki
     * (parti filtresi olmadan) açık konsinye bakiyelerini ürün × parti kırılımında listeler. */
    @GetMapping("/all")
    public List<ConsignmentStockRowDto> allOpenBalances() {
        Long companyId = CurrentUser.get().companyId();
        return repository.findByCompanyIdOrderByDirectionAscPartyIdAsc(companyId).stream()
                .filter(b -> b.getQtyOnHand() != null && b.getQtyOnHand().signum() > 0)
                .map(this::toRowDto)
                .toList();
    }

    private ConsignmentStockRowDto toRowDto(ConsignmentBalance b) {
        ConsignmentStockRowDto dto = new ConsignmentStockRowDto();
        dto.setProductId(b.getProductId());
        dto.setDirection(b.getDirection());
        dto.setPartyType(b.getPartyType());
        dto.setPartyId(b.getPartyId());
        dto.setQtyOnHand(b.getQtyOnHand());
        dto.setMemoValue(b.getMemoValue());
        Product p = productRepository.findById(b.getProductId()).orElse(null);
        if (p != null) {
            dto.setProductName(p.getProductName());
            dto.setStockCode(p.getStockCode());
            dto.setUnit(p.getUnit());
        }
        if ("CUSTOMER".equals(b.getPartyType())) {
            customerRepository.findById(b.getPartyId()).ifPresent(c -> dto.setPartyName(c.getCompanyName()));
        } else if ("SUPPLIER".equals(b.getPartyType())) {
            supplierRepository.findById(b.getPartyId()).ifPresent(s -> dto.setPartyName(s.getCompanyName()));
        }
        return dto;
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

    @Getter
    @Setter
    @NoArgsConstructor
    public static class ConsignmentStockRowDto {
        private Long productId;
        private String productName;
        private String stockCode;
        private String unit;
        /** OUT | IN */
        private String direction;
        /** CUSTOMER | SUPPLIER */
        private String partyType;
        private Long partyId;
        private String partyName;
        private BigDecimal qtyOnHand;
        /** test.md STK-05 - bakiyenin nazım hesaptaki (maliyet) değeri. */
        private BigDecimal memoValue;
    }
}
