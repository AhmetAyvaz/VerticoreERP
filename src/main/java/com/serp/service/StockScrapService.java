package com.serp.service;

import com.serp.domain.accounting.JournalEntry;
import com.serp.domain.accounting.PostingEventType;
import com.serp.domain.inventory.StockMovementType;
import com.serp.domain.inventory.StockScrapDocument;
import com.serp.domain.inventory.StockScrapItem;
import com.serp.repository.ProductRepository;
import com.serp.repository.StockScrapItemRepository;
import com.serp.repository.StockScrapRepository;
import com.serp.service.FinanceJournalPostingService.Line;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. PROGRESS madde 135 ([TC-DEPO-009]) - Fire / Zayi / İmha Fişi.
 * <ul>
 *   <li>Stok çıkışı ({@code stock_movements}) - her kalem için maliyetiyle.</li>
 *   <li>Yevmiye: 689.05 (fire/zayi gideri) BORÇ / 153.01 (Ticari Mallar) ALACAK.</li>
 *   <li>KDV Kanunu 30/c: {@code vatAdjustment=true} (belgeli zayi DEĞİL) → indirilen KDV düzeltilir:
 *       ek 689.05 BORÇ / 391.20 ALACAK (hesaplanan KDV artışı).</li>
 * </ul>
 */
@Service
public class StockScrapService {

    @org.springframework.beans.factory.annotation.Autowired
    private com.serp.service.AccountRoleService accountRoleService;

    // bkz. test.md HC-01 - hesap kodlari V137 ile system_parameters'a tasindi; asagidakiler
    // parametre yoksa kullanilan (onceki davranisla ayni) varsayilanlardir.

    private final StockScrapRepository repository;
    private final StockScrapItemRepository itemRepository;
    private final ProductRepository productRepository;
    private final StockMovementService stockMovementService;
    private final FinanceJournalPostingService financeJournalPostingService;
    private final DocumentNumberGenerator documentNumberGenerator;
    private final StockCostService stockCostService;
    private final SystemParameterService systemParameterService;
    private final WarehouseLocationService warehouseLocationService;

    public StockScrapService(StockScrapRepository repository, StockScrapItemRepository itemRepository,
            ProductRepository productRepository, StockMovementService stockMovementService,
            FinanceJournalPostingService financeJournalPostingService,
            DocumentNumberGenerator documentNumberGenerator, StockCostService stockCostService,
            SystemParameterService systemParameterService, WarehouseLocationService warehouseLocationService) {
        this.repository = repository;
        this.itemRepository = itemRepository;
        this.productRepository = productRepository;
        this.stockMovementService = stockMovementService;
        this.financeJournalPostingService = financeJournalPostingService;
        this.documentNumberGenerator = documentNumberGenerator;
        this.stockCostService = stockCostService;
        this.systemParameterService = systemParameterService;
        this.warehouseLocationService = warehouseLocationService;
    }

    public List<StockScrapDocument> list(Long companyId) {
        return repository.findByCompanyIdOrderByDocumentDateDescIdDesc(companyId);
    }

    public List<StockScrapItem> itemsOf(Long documentId) {
        return itemRepository.findByDocumentId(documentId);
    }

    @Transactional
    public StockScrapDocument create(Long companyId, StockScrapDocument doc, List<StockScrapItem> items, Long userId) {
        doc.setCompanyId(companyId);
        doc.setCreatedBy(userId);
        if (doc.getDocumentDate() == null) {
            doc.setDocumentDate(LocalDate.now());
        }
        if (doc.getDocumentNo() == null || doc.getDocumentNo().isBlank()) {
            doc.setDocumentNo(documentNumberGenerator.generate(companyId, com.serp.domain.parameter.NumeratorObjectType.STOCK_SCRAP, null, "FRE", "STOCK_SCRAP"));
        }
        if (repository.existsByCompanyIdAndDocumentNo(companyId, doc.getDocumentNo())) {
            throw new BusinessRuleViolationException("Bu fiş numarası zaten var: " + doc.getDocumentNo());
        }

        BigDecimal totalCost = BigDecimal.ZERO;
        BigDecimal totalVat = BigDecimal.ZERO;
        for (StockScrapItem it : items) {
            if (it.getVatRate() == null) {
                // KDV oranı yalnızca KDV düzeltmesi yapılıyorsa anlamlıdır: mal alınırken indirilen KDV (ürün kartı alış KDV'si)
                it.setVatRate(!Boolean.TRUE.equals(doc.getVatAdjustment()) ? BigDecimal.ZERO
                        : productRepository.findById(it.getProductId())
                                .map(com.serp.domain.inventory.Product::getPurchaseVatRate)
                                .orElseThrow(() -> new BusinessRuleViolationException("Fire kalemi için KDV oranı belirlenemedi (ürün kartında alış KDV'si yok).")));
            }
            BigDecimal unitCost = it.getUnitCost() != null && it.getUnitCost().signum() > 0
                    ? it.getUnitCost()
                    : stockCostService.consumeOutbound(companyId, it.getProductId(), doc.getWarehouseId(), it.getQuantity());
            it.setUnitCost(unitCost.setScale(2, RoundingMode.HALF_UP));
            BigDecimal lineCost = it.getQuantity().multiply(it.getUnitCost()).setScale(2, RoundingMode.HALF_UP);
            totalCost = totalCost.add(lineCost);
            if (Boolean.TRUE.equals(doc.getVatAdjustment())) {
                totalVat = totalVat.add(lineCost.multiply(nz(it.getVatRate())).divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP));
            }
        }
        doc.setTotalCost(totalCost);
        doc.setTotalVatAdjustment(totalVat);
        StockScrapDocument saved = repository.save(doc);
        for (StockScrapItem it : items) {
            it.setDocumentId(saved.getId());
            itemRepository.save(it);
            stockMovementService.recordOut(companyId, it.getProductId(), doc.getWarehouseId(),
                    StockMovementType.FIRE_ZAYI, saved.getId(), it.getQuantity(), it.getUnitCost());
            // bkz. PROGRESS madde 201 - canlı bulgu (bug-hunting fork'u, 29. tur): madde 171'in
            // kurduğu "her stok hareketinin yanında stock_by_location de güncellenir" deseni bu
            // serviste hiç uygulanmamıştı - lokasyon takipli bir depoda Fire/Zayi/İmha sonrası
            // GENEL lokasyon bakiyesi kalıcı, düzeltilemez şekilde fazla kalıyordu (bu serviste
            // hiç iptal/ters-kayıt metodu da yok).
            warehouseLocationService.adjustBalanceIfLocationRequired(
                    companyId, doc.getWarehouseId(), it.getProductId(), it.getQuantity().negate());
        }

        String expenseAccount = accountRoleService.require(companyId, com.serp.domain.accounting.AccountRole.STOCK_SCRAP_EXPENSE);
        String stockAccount = accountRoleService.require(companyId, com.serp.domain.accounting.AccountRole.STOCK_SCRAP_STOCK);
        String vatAccount = accountRoleService.require(companyId, com.serp.domain.accounting.AccountRole.STOCK_SCRAP_VAT_OFFSET);

        List<Line> lines = new ArrayList<>();
        lines.add(Line.debit(expenseAccount, totalCost));
        lines.add(Line.credit(stockAccount, totalCost));
        if (totalVat.signum() > 0) {
            lines.add(Line.debit(expenseAccount, totalVat));
            lines.add(Line.credit(vatAccount, totalVat));
        }
        JournalEntry entry = financeJournalPostingService.post(companyId, saved.getDocumentDate(),
                PostingEventType.STOCK_SCRAP_POSTED, saved.getId(),
                "Fire/Zayi/İmha - " + saved.getDocumentNo() + " (" + saved.getReasonCode() + ")", userId, lines);
        saved.setJournalEntryId(entry.getId());
        return repository.save(saved);
    }

    private static BigDecimal nz(BigDecimal v) {
        return v == null ? BigDecimal.ZERO : v;
    }
}
