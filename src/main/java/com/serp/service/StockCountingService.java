package com.serp.service;

import com.serp.domain.inventory.Product;
import com.serp.domain.inventory.ProductBarcode;
import com.serp.domain.inventory.StockCounting;
import com.serp.domain.inventory.StockCountingLine;
import com.serp.domain.inventory.StockCountingStatus;
import com.serp.domain.inventory.StockMovementType;
import com.serp.repository.ProductBarcodeRepository;
import com.serp.repository.ProductRepository;
import com.serp.repository.StockCountingLineRepository;
import com.serp.repository.StockCountingRepository;
import com.serp.repository.StockMovementRepository;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. "BARKODLU STOK SAYIM VE FARK ONAY EKRANLARI" master prompt - iş mantığının tamamı
 * (Sayfa 1 tarama/satır yönetimi + Sayfa 2 dondurma/onay) burada toplanır.
 *
 * <p>"Aktif Sayım" kavramı - GÖREV'in rotaları (`/stock/counting/scanner`, `/stock/counting/
 * diff-analysis`) BİLİNÇLİ olarak id İÇERMEZ; bu yüzden şirket başına EN FAZLA BİR DRAFT kaydı
 * olabileceği kabul edilir ({@link #getOrCreateActiveDraft} bunu zorlar - zaten bir DRAFT
 * varsa AYNEN döner, yeni bir tane YARATMAZ) ve "onay bekleyen" kavramı en son COMPLETED
 * kayıttır ({@link #getPendingApproval}).
 */
@Service
public class StockCountingService {

    private static final Pattern MULTIPLIER_PATTERN = Pattern.compile("^(\\d+)[xX*](.+)$");

    private final StockCountingRepository stockCountingRepository;
    private final StockCountingLineRepository stockCountingLineRepository;
    private final ProductRepository productRepository;
    private final ProductBarcodeRepository productBarcodeRepository;
    private final StockMovementRepository stockMovementRepository;
    private final StockMovementService stockMovementService;
    private final DocumentSequenceService documentSequenceService;
    private final DocumentNumberingService documentNumberingService;

    public StockCountingService(
            StockCountingRepository stockCountingRepository,
            StockCountingLineRepository stockCountingLineRepository,
            ProductRepository productRepository,
            ProductBarcodeRepository productBarcodeRepository,
            StockMovementRepository stockMovementRepository,
            StockMovementService stockMovementService,
            DocumentSequenceService documentSequenceService,
            DocumentNumberingService documentNumberingService) {
        this.stockCountingRepository = stockCountingRepository;
        this.stockCountingLineRepository = stockCountingLineRepository;
        this.productRepository = productRepository;
        this.productBarcodeRepository = productBarcodeRepository;
        this.stockMovementRepository = stockMovementRepository;
        this.stockMovementService = stockMovementService;
        this.documentSequenceService = documentSequenceService;
        this.documentNumberingService = documentNumberingService;
    }

    /** bkz. sınıf yorumu - Sayfa 1 açıldığında çağrılır; varsa mevcut DRAFT'ı döner, yoksa
     * verilen depo için YENİ bir DRAFT oluşturur. */
    @Transactional
    public StockCounting getOrCreateActiveDraft(Long companyId, Long userId, Long warehouseId, String responsibleName) {
        return stockCountingRepository
                .findFirstByCompanyIdAndStatusOrderByIdDesc(companyId, StockCountingStatus.DRAFT)
                .orElseGet(() -> {
                    StockCounting counting = new StockCounting();
                    counting.setCompanyId(companyId);
                    counting.setCountingNumber(nextCountingNumber(companyId));
                    counting.setWarehouseId(warehouseId);
                    counting.setResponsibleName(responsibleName);
                    counting.setCreatedBy(userId);
                    counting.setCreatedAt(LocalDateTime.now());
                    return stockCountingRepository.save(counting);
                });
    }

    /** bkz. sınıf yorumu - Sayfa 2 açıldığında çağrılır; onay bekleyen (en son COMPLETED) sayımı
     * döner - yoksa {@code null}. */
    public StockCounting getPendingApproval(Long companyId) {
        return stockCountingRepository
                .findFirstByCompanyIdAndStatusOrderByIdDesc(companyId, StockCountingStatus.COMPLETED)
                .orElse(null);
    }

    public StockCounting getById(Long companyId, Long id) {
        StockCounting counting = stockCountingRepository.findById(id).orElseThrow(() -> new IllegalArgumentException("Sayim bulunamadi: id=" + id));
        if (!companyId.equals(counting.getCompanyId())) {
            throw new IllegalArgumentException("Sayim bulunamadi: id=" + id);
        }
        return counting;
    }

    public List<StockCountingLine> lines(Long stockCountingId) {
        return stockCountingLineRepository.findByStockCountingIdOrderByUpdatedAtDesc(stockCountingId);
    }

    /** bkz. GÖREV bölüm "Depo" - kullanıcı Sayfa 1'de depoyu değiştirirse (henüz hiç satır
     * girilmemiş, taze bir DRAFT için) aktif sayımın deposu güncellenir. */
    @Transactional
    public StockCounting updateWarehouseAndResponsible(Long companyId, Long id, Long warehouseId, String responsibleName) {
        StockCounting counting = getById(companyId, id);
        requireDraft(counting);
        counting.setWarehouseId(warehouseId);
        counting.setResponsibleName(responsibleName);
        return stockCountingRepository.save(counting);
    }

    /** bkz. GÖREV "Hızlı Çarpan Parselleme" - `^(\d+)[xX*](.+)$` ile taranır (bkz.
     * MULTIPLIER_PATTERN); eşleşmezse tüm metin barkod, miktar 1 kabul edilir. bkz. "Tanımsız
     * Barkod Yönetimi" - sistemde karşılığı olmayan barkod için {@link
     * BusinessRuleViolationException} (409) fırlatılır, frontend bunu kırmızı toast + hata
     * sesiyle gösterir. */
    @Transactional
    public StockCountingLine scan(Long companyId, Long stockCountingId, String rawInput) {
        StockCounting counting = getById(companyId, stockCountingId);
        requireDraft(counting);

        String barcode = rawInput.trim();
        BigDecimal quantity = BigDecimal.ONE;
        Matcher matcher = MULTIPLIER_PATTERN.matcher(barcode);
        if (matcher.matches()) {
            quantity = new BigDecimal(matcher.group(1));
            barcode = matcher.group(2).trim();
        }
        if (barcode.isBlank()) {
            throw new BusinessRuleViolationException("Gecersiz barkod formati");
        }

        String resolvedBarcode = barcode;
        ProductBarcode productBarcode = productBarcodeRepository
                .findFirstByCompanyIdAndBarcodeAndIsDeletedFalse(companyId, barcode)
                .orElseThrow(() -> new BusinessRuleViolationException("Tanimsiz barkod: " + resolvedBarcode));

        StockCountingLine line = stockCountingLineRepository
                .findByStockCountingIdAndProductId(stockCountingId, productBarcode.getProductId())
                .orElseGet(() -> {
                    StockCountingLine l = new StockCountingLine();
                    l.setCompanyId(companyId);
                    l.setStockCountingId(stockCountingId);
                    l.setProductId(productBarcode.getProductId());
                    l.setCountedQuantity(BigDecimal.ZERO);
                    l.setCreatedAt(LocalDateTime.now());
                    return l;
                });
        line.setBarcode(barcode);
        line.setCountedQuantity(line.getCountedQuantity().add(quantity));
        line.setUpdatedAt(LocalDateTime.now());
        return stockCountingLineRepository.save(line);
    }

    /** bkz. GÖREV "AKSİYON" sütunu [-1]/[+1]/miktar girişi. */
    @Transactional
    public StockCountingLine setLineQuantity(Long companyId, Long stockCountingId, Long lineId, BigDecimal quantity) {
        StockCounting counting = getById(companyId, stockCountingId);
        requireDraft(counting);
        StockCountingLine line = stockCountingLineRepository.findById(lineId).orElseThrow(() -> new IllegalArgumentException("Satir bulunamadi: id=" + lineId));
        if (!stockCountingId.equals(line.getStockCountingId())) {
            throw new IllegalArgumentException("Satir bulunamadi: id=" + lineId);
        }
        line.setCountedQuantity(quantity.signum() < 0 ? BigDecimal.ZERO : quantity);
        line.setUpdatedAt(LocalDateTime.now());
        return stockCountingLineRepository.save(line);
    }

    @Transactional
    public void deleteLine(Long companyId, Long stockCountingId, Long lineId) {
        StockCounting counting = getById(companyId, stockCountingId);
        requireDraft(counting);
        StockCountingLine line = stockCountingLineRepository.findById(lineId).orElseThrow(() -> new IllegalArgumentException("Satir bulunamadi: id=" + lineId));
        if (!stockCountingId.equals(line.getStockCountingId())) {
            throw new IllegalArgumentException("Satir bulunamadi: id=" + lineId);
        }
        stockCountingLineRepository.delete(line);
    }

    /** bkz. GÖREV "[⚡ Sayımı Tamamla]" - "Snapshot ve Dondurma Mimarisi": DRAFT -&gt;
     * COMPLETED, her satırın {@link StockCountingLine#getSystemQuantity()}si o ANKİ, depo bazlı
     * gerçek bakiyeyle (bkz. StockMovementRepository#sumBalanceByWarehouse) doldurulup
     * KİLİTLENİR. */
    @Transactional
    public StockCounting complete(Long companyId, Long id) {
        StockCounting counting = getById(companyId, id);
        requireDraft(counting);
        List<StockCountingLine> lines = lines(id);
        if (lines.isEmpty()) {
            throw new BusinessRuleViolationException("Sayimda hic satir yok - once en az bir urun okutun");
        }

        Map<Long, BigDecimal> balanceByProduct = new HashMap<>();
        for (Object[] row : stockMovementRepository.sumBalanceByWarehouse(companyId, counting.getWarehouseId())) {
            balanceByProduct.put((Long) row[0], (BigDecimal) row[1]);
        }

        for (StockCountingLine line : lines) {
            line.setSystemQuantity(balanceByProduct.getOrDefault(line.getProductId(), BigDecimal.ZERO));
            line.setUpdatedAt(LocalDateTime.now());
            stockCountingLineRepository.save(line);
        }

        counting.setStatus(StockCountingStatus.COMPLETED);
        counting.setCompletedAt(LocalDateTime.now());
        return stockCountingRepository.save(counting);
    }

    /** bkz. GÖREV "[⚡ ONAYLA VE GÜNCELLE]" - "Otomatik Düzeltme Motoru": Fark = Sayılan -
     * Sistem. Fark&lt;0 -&gt; jenerik {@link StockMovementService#recordOut} ("Sayım Fire/
     * Eksiği Fişi"), Fark&gt;0 -&gt; {@link StockMovementService#recordIn} ("Sayım Fazlası
     * Fişi"), Fark==0 -&gt; hiçbir işlem YOK. Her iki yön de {@link StockMovementType#SAYIM}
     * (mevcut, önceden hiç kullanılmayan enum değeri - bu görev için AYRI COUNT_DEFICIT/
     * COUNT_EXCESS türleri İCAT EDİLMEDİ, yön zaten quantity_in/quantity_out ayrımıyla nettir,
     * FATURA_GIRIS/FATURA_CIKIS gibi diğer TÜM çift-yönlü hareketlerle AYNI konvansiyon)
     * kullanır, `sourceDocumentId` = sayımın kendi id'si (denetim izi). */
    @Transactional
    public StockCounting approve(Long companyId, Long id, Long approvedByUserId) {
        StockCounting counting = getById(companyId, id);
        if (counting.getStatus() != StockCountingStatus.COMPLETED) {
            throw new BusinessRuleViolationException("Sadece Tamamlandi durumundaki bir sayim onaylanabilir: id=" + id);
        }

        for (StockCountingLine line : lines(id)) {
            BigDecimal systemQty = line.getSystemQuantity() == null ? BigDecimal.ZERO : line.getSystemQuantity();
            BigDecimal diff = line.getCountedQuantity().subtract(systemQty);
            if (diff.signum() == 0) {
                continue;
            }
            Product product = productRepository.findById(line.getProductId()).orElse(null);
            BigDecimal unitCost = product == null ? null : product.getPurchasePrice();
            if (diff.signum() < 0) {
                stockMovementService.recordOut(
                        companyId, line.getProductId(), counting.getWarehouseId(), StockMovementType.SAYIM, counting.getId(), diff.abs(), unitCost);
            } else {
                stockMovementService.recordIn(
                        companyId, line.getProductId(), counting.getWarehouseId(), StockMovementType.SAYIM, counting.getId(), diff, unitCost);
            }
        }

        counting.setStatus(StockCountingStatus.APPROVED);
        counting.setApprovedAt(LocalDateTime.now());
        return stockCountingRepository.save(counting);
    }

    @Transactional
    public StockCounting cancel(Long companyId, Long id) {
        StockCounting counting = getById(companyId, id);
        if (counting.getStatus() == StockCountingStatus.APPROVED) {
            throw new BusinessRuleViolationException("Onaylanmis bir sayim iptal edilemez: id=" + id);
        }
        counting.setStatus(StockCountingStatus.CANCELLED);
        return stockCountingRepository.save(counting);
    }

    private void requireDraft(StockCounting counting) {
        if (counting.getStatus() != StockCountingStatus.DRAFT) {
            throw new BusinessRuleViolationException("Bu islem yalnizca Taslak durumundaki bir sayimda yapilabilir: id=" + counting.getId());
        }
    }

    /** bkz. GÖREV örneği "SYM-2026-001" - `FiscalYearClosingService`/`PayrollService`nin
     * Yevmiye Fişi/`EmployeeService`nin Sicil No numaralandırmasında kullandığı AYNI atomik
     * `document_sequences` deseni (bkz. DocumentSequenceService). */
    private String nextCountingNumber(Long companyId) {
        long sequence = documentSequenceService.next(companyId, "STOCK_COUNTING");
        return documentNumberingService.generate(companyId, "STOCK_COUNTING_NUMBERING_FORMAT", "SYM", sequence);
    }
}
