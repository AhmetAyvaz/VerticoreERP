package com.serp.service;

import com.serp.domain.accounting.PostingEventType;
import com.serp.domain.inventory.Product;
import com.serp.domain.inventory.ProductBarcode;
import com.serp.domain.inventory.StockCounting;
import com.serp.domain.inventory.StockCountingItem;
import com.serp.domain.inventory.StockCountingSnapshot;
import com.serp.domain.inventory.StockCountingStatus;
import com.serp.domain.inventory.StockMovementType;
import com.serp.engine.PostingContext;
import com.serp.repository.ProductBarcodeRepository;
import com.serp.repository.ProductRepository;
import com.serp.repository.StockCountingItemRepository;
import com.serp.repository.StockCountingRepository;
import com.serp.repository.StockCountingSnapshotRepository;
import com.serp.repository.StockMovementRepository;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. "ÇOKLU PERSONEL DESTEKLİ STOK SAYIM MODÜLÜ" master prompt - madde 87'nin tek-kullanıcılı,
 * id'siz sayım mimarisini Çoklu Personel (Multi-User), Kör/Açık Sayım Modu Seçimi ve Duraklatma/
 * Devam Etme ile genişletir. Sayım fişleri artık BAĞIMSIZ, id'li kayıtlardır (bkz.
 * StockCounting.java sınıf yorumu) - "aktif tek DRAFT" varsayımı TAMAMEN kaldırıldı.
 */
@Service
public class StockCountingService {

    private static final Pattern MULTIPLIER_PATTERN = Pattern.compile("^(\\d+)[xX*](.+)$");

    private final StockCountingRepository stockCountingRepository;
    private final StockCountingItemRepository stockCountingItemRepository;
    private final StockCountingSnapshotRepository stockCountingSnapshotRepository;
    private final ProductRepository productRepository;
    private final ProductBarcodeRepository productBarcodeRepository;
    private final StockMovementRepository stockMovementRepository;
    private final StockMovementService stockMovementService;
    private final DocumentSequenceService documentSequenceService;
    private final DocumentNumberingService documentNumberingService;
    private final JournalPostingService journalPostingService;

    public StockCountingService(
            StockCountingRepository stockCountingRepository,
            StockCountingItemRepository stockCountingItemRepository,
            StockCountingSnapshotRepository stockCountingSnapshotRepository,
            ProductRepository productRepository,
            ProductBarcodeRepository productBarcodeRepository,
            StockMovementRepository stockMovementRepository,
            StockMovementService stockMovementService,
            DocumentSequenceService documentSequenceService,
            DocumentNumberingService documentNumberingService,
            JournalPostingService journalPostingService) {
        this.stockCountingRepository = stockCountingRepository;
        this.stockCountingItemRepository = stockCountingItemRepository;
        this.stockCountingSnapshotRepository = stockCountingSnapshotRepository;
        this.productRepository = productRepository;
        this.productBarcodeRepository = productBarcodeRepository;
        this.stockMovementRepository = stockMovementRepository;
        this.stockMovementService = stockMovementService;
        this.documentSequenceService = documentSequenceService;
        this.documentNumberingService = documentNumberingService;
        this.journalPostingService = journalPostingService;
    }

    public List<StockCounting> list(Long companyId) {
        return stockCountingRepository.findByCompanyIdOrderByIdDesc(companyId);
    }

    /** bkz. GÖREV bölüm 1 "Yeni Sayım Başlat Modalı" - Depo/Ana Sorumlu/Açıklama/Sayım Modu
     * (is_blind_counting) burada set edilir; SAYIMDA statüsüyle başlar. */
    @Transactional
    public StockCounting create(
            Long companyId, Long userId, Long warehouseId, String responsibleName, String description, boolean isBlindCounting) {
        StockCounting counting = new StockCounting();
        counting.setCompanyId(companyId);
        counting.setCountingNumber(nextCountingNumber(companyId));
        counting.setWarehouseId(warehouseId);
        counting.setResponsibleName(responsibleName);
        counting.setDescription(description);
        counting.setIsBlindCounting(isBlindCounting);
        counting.setCreatedBy(userId);
        counting.setCreatedAt(LocalDateTime.now());
        return stockCountingRepository.save(counting);
    }

    public StockCounting getById(Long companyId, Long id) {
        StockCounting counting = stockCountingRepository.findById(id).orElseThrow(() -> new IllegalArgumentException("Sayim bulunamadi: id=" + id));
        if (!companyId.equals(counting.getCompanyId())) {
            throw new IllegalArgumentException("Sayim bulunamadi: id=" + id);
        }
        return counting;
    }

    /** bkz. GÖREV bölüm 2 "Eşzamanlı Sayım & Konsolidasyon" - ürün başına, TÜM katılımcıların
     * TOPLAMI (sıfıra düşen ürünler - tamamen "silinmiş" sayılır - listede GÖRÜNMEZ). */
    public Map<Long, BigDecimal> consolidatedQuantities(Long stockCountingId) {
        Map<Long, BigDecimal> result = new LinkedHashMap<>();
        for (Object[] row : stockCountingItemRepository.consolidatedByProduct(stockCountingId)) {
            BigDecimal sum = (BigDecimal) row[1];
            if (sum.signum() != 0) {
                result.put((Long) row[0], sum);
            }
        }
        return result;
    }

    public List<Long> participantUserIds(Long stockCountingId) {
        return stockCountingItemRepository.distinctUserIds(stockCountingId);
    }

    /** bkz. GÖREV bölüm "Son Okutulan Ürün" - konsolide satırda gösterilecek, o ürün için EN
     * SON okutulan (herhangi bir katılımcı tarafından) barkod - "Son Okutulan Ürün" paneli
     * frontend'de bunu barkod eşleşmesiyle bulur. */
    public Map<Long, String> mostRecentBarcodeByProduct(Long stockCountingId) {
        Map<Long, String> result = new LinkedHashMap<>();
        for (StockCountingItem item : stockCountingItemRepository.findByStockCountingIdOrderByScannedAtDesc(stockCountingId)) {
            if (item.getBarcode() != null) {
                result.putIfAbsent(item.getProductId(), item.getBarcode());
            }
        }
        return result;
    }

    /** bkz. GÖREV bölüm 3 "Personel Detayı" - ürün+kullanıcı kırılımı (sıfıra düşen satırlar
     * yine GÖRÜNMEZ - bkz. sınıf yorumu consolidatedQuantities). */
    public List<Object[]> participantBreakdownRaw(Long stockCountingId) {
        return stockCountingItemRepository.consolidatedByProductAndUser(stockCountingId).stream()
                .filter(row -> ((BigDecimal) row[2]).signum() != 0)
                .toList();
    }

    /** bkz. StockCounting.java sınıf yorumu "Dinamik Stok Görünürlüğü". Dondurulmuş bir
     * snapshot varsa (COMPLETED/APPROVED sonrası) HER ZAMAN o kullanılır (sayım modundan
     * BAĞIMSIZ - GÖREV'in "Sayım modu ne olursa olsun... karşılaştırılır" kuralı); yoksa VE
     * Açık Sayım ise CANLI depo bakiyesi referans olarak döner; Kör Sayım'da (snapshot yokken)
     * boş harita döner (hiçbir ürün için sistem stoğu YOK - bkz. StockCountingController
     * `toLineDto`). */
    public Map<Long, BigDecimal> resolveSystemQuantities(StockCounting counting) {
        List<StockCountingSnapshot> snapshots = stockCountingSnapshotRepository.findByStockCountingId(counting.getId());
        if (!snapshots.isEmpty()) {
            Map<Long, BigDecimal> result = new LinkedHashMap<>();
            for (StockCountingSnapshot s : snapshots) {
                result.put(s.getProductId(), s.getSystemQuantity());
            }
            return result;
        }
        if (Boolean.FALSE.equals(counting.getIsBlindCounting())) {
            Map<Long, BigDecimal> live = new LinkedHashMap<>();
            for (Object[] row : stockMovementRepository.sumBalanceByWarehouse(counting.getCompanyId(), counting.getWarehouseId())) {
                live.put((Long) row[0], (BigDecimal) row[1]);
            }
            return live;
        }
        return Map.of();
    }

    /** bkz. GÖREV "Hızlı Çarpan Parselleme" - `^(\d+)[xX*](.+)$` ile taranır; eşleşmezse tüm
     * metin barkod, miktar 1 kabul edilir. bkz. "Tanımsız Barkod Yönetimi" - sistemde karşılığı
     * olmayan barkod için {@link BusinessRuleViolationException} (409) fırlatılır. bkz. GÖREV
     * bölüm 2 "Multi-User Guard" - HER çağrı KENDİ append-only satırını ekler (bkz.
     * StockCountingItem.java sınıf yorumu) - iki cihaz AYNI ürünü AYNI anda okutursa hiçbir
     * artış KAYBOLMAZ. */
    @Transactional
    public StockCountingItem scan(Long companyId, Long stockCountingId, Long userId, String rawInput) {
        StockCounting counting = getById(companyId, stockCountingId);
        requireInProgress(counting);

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

        return appendItem(companyId, stockCountingId, userId, productBarcode.getProductId(), barcode, quantity);
    }

    /** bkz. GÖREV bölüm 2 "AKSİYON" sütunu [-1]/[+1] - okutma DIŞINDA elle miktar ayarlaması,
     * yine append-only (bkz. sınıf yorumu). */
    @Transactional
    public StockCountingItem adjust(Long companyId, Long stockCountingId, Long userId, Long productId, BigDecimal delta) {
        StockCounting counting = getById(companyId, stockCountingId);
        requireInProgress(counting);
        return appendItem(companyId, stockCountingId, userId, productId, null, delta);
    }

    /** bkz. GÖREV "🗑️ Sil" - o ürünün KONSOLİDE (tüm katılımcılar dahil) toplamını sıfırlayan
     * telafi edici (compensating) BİR satır eklenir - geçmiş satırlar SİLİNMEZ/GÜNCELLENMEZ
     * (denetim izi korunur), yalnızca net toplam sıfıra iner ve ürün konsolide listeden
     * kaybolur (bkz. consolidatedQuantities'in sıfır-toplam filtresi). */
    @Transactional
    public void removeProduct(Long companyId, Long stockCountingId, Long userId, Long productId) {
        StockCounting counting = getById(companyId, stockCountingId);
        requireInProgress(counting);
        BigDecimal currentTotal = stockCountingItemRepository.sumForProduct(stockCountingId, productId);
        if (currentTotal.signum() == 0) {
            return;
        }
        appendItem(companyId, stockCountingId, userId, productId, null, currentTotal.negate());
    }

    private StockCountingItem appendItem(Long companyId, Long stockCountingId, Long userId, Long productId, String barcode, BigDecimal quantity) {
        StockCountingItem item = new StockCountingItem();
        item.setCompanyId(companyId);
        item.setStockCountingId(stockCountingId);
        item.setProductId(productId);
        item.setUserId(userId);
        item.setBarcode(barcode);
        item.setQuantity(quantity);
        item.setScannedAt(LocalDateTime.now());
        return stockCountingItemRepository.save(item);
    }

    /** bkz. GÖREV bölüm 2 "[⏸️ Sayımı Duraklat]". */
    @Transactional
    public StockCounting pause(Long companyId, Long id) {
        StockCounting counting = getById(companyId, id);
        requireInProgress(counting);
        counting.setStatus(StockCountingStatus.DURDURULDU);
        return stockCountingRepository.save(counting);
    }

    /** bkz. GÖREV bölüm 1 "[▶️ Sayıma Devam Et]". */
    @Transactional
    public StockCounting resume(Long companyId, Long id) {
        StockCounting counting = getById(companyId, id);
        if (counting.getStatus() != StockCountingStatus.DURDURULDU) {
            throw new BusinessRuleViolationException("Sadece Durduruldu durumundaki bir sayima devam edilebilir: id=" + id);
        }
        counting.setStatus(StockCountingStatus.SAYIMDA);
        return stockCountingRepository.save(counting);
    }

    /** bkz. GÖREV bölüm 2 "[⚡ Sayımı Tamamla]" - "Snapshot ve Dondurma Mimarisi": SAYIMDA ->
     * ONAY_BEKLIYOR, o ana kadar konsolide edilmiş HER ürün için depo-bazlı GERÇEK bakiye (bkz.
     * StockMovementRepository#sumBalanceByWarehouse) BİR KEZ dondurulup {@code
     * stock_counting_snapshots}e yazılır - sayım modundan (Kör/Açık) BAĞIMSIZ, HER ZAMAN
     * yapılır (Açık Sayım'da o ana kadar CANLI gösterilen referans değer burada KİLİTLENİR). */
    @Transactional
    public StockCounting complete(Long companyId, Long id) {
        StockCounting counting = getById(companyId, id);
        requireInProgress(counting);
        Map<Long, BigDecimal> consolidated = consolidatedQuantities(id);
        if (consolidated.isEmpty()) {
            throw new BusinessRuleViolationException("Sayimda hic urun yok - once en az bir urun okutun");
        }

        Map<Long, BigDecimal> balanceByProduct = new HashMap<>();
        for (Object[] row : stockMovementRepository.sumBalanceByWarehouse(companyId, counting.getWarehouseId())) {
            balanceByProduct.put((Long) row[0], (BigDecimal) row[1]);
        }

        for (Long productId : consolidated.keySet()) {
            StockCountingSnapshot snapshot = new StockCountingSnapshot();
            snapshot.setCompanyId(companyId);
            snapshot.setStockCountingId(id);
            snapshot.setProductId(productId);
            snapshot.setSystemQuantity(balanceByProduct.getOrDefault(productId, BigDecimal.ZERO));
            snapshot.setFrozenAt(LocalDateTime.now());
            stockCountingSnapshotRepository.save(snapshot);
        }

        counting.setStatus(StockCountingStatus.ONAY_BEKLIYOR);
        counting.setCompletedAt(LocalDateTime.now());
        return stockCountingRepository.save(counting);
    }

    /** bkz. GÖREV bölüm 3 "[⚡ ONAYLA VE GÜNCELLE]" - "Otomatik Düzeltme Motoru": Fark =
     * Sayılan - Sistem (dondurulmuş snapshot). Fark&lt;0 -&gt; jenerik {@link
     * StockMovementService#recordOut} ("Sayım Fire/Eksiği Fişi"), Fark&gt;0 -&gt; {@link
     * StockMovementService#recordIn} ("Sayım Fazlası Fişi"), Fark==0 -&gt; hiçbir işlem YOK.
     * Her iki yön de {@link StockMovementType#SAYIM} (bkz. madde 87'deki AYNI gerekçe - yön
     * quantity_in/quantity_out ayrımıyla ifade edilir, ayrı COUNT_DEFICIT/COUNT_EXCESS türleri
     * İCAT EDİLMEDİ) kullanır. */
    @Transactional
    public StockCounting approve(Long companyId, Long id) {
        StockCounting counting = getById(companyId, id);
        if (counting.getStatus() != StockCountingStatus.ONAY_BEKLIYOR) {
            throw new BusinessRuleViolationException("Sadece Onay Bekliyor durumundaki bir sayim onaylanabilir: id=" + id);
        }

        Map<Long, BigDecimal> consolidated = consolidatedQuantities(id);
        // bkz. AUDIT_REPORT.md bulgu 1.5 - "Stok Sayım Fark Fişleri Hiçbir Yevmiye Kaydı
        // Üretmiyor": stok hareketi (aşağıda) yanında artık fark tutarı (diff × unitCost) da
        // biriktirilip onay sonunda TEK bir Yevmiye Fişi'ne (153/679/689) postalanır.
        BigDecimal totalSurplusValue = BigDecimal.ZERO;
        BigDecimal totalDeficitValue = BigDecimal.ZERO;
        for (StockCountingSnapshot snapshot : stockCountingSnapshotRepository.findByStockCountingId(id)) {
            BigDecimal countedQty = consolidated.getOrDefault(snapshot.getProductId(), BigDecimal.ZERO);
            BigDecimal diff = countedQty.subtract(snapshot.getSystemQuantity());
            if (diff.signum() == 0) {
                continue;
            }
            Product product = productRepository.findById(snapshot.getProductId()).orElse(null);
            BigDecimal unitCost = product == null ? null : product.getPurchasePrice();
            BigDecimal diffValue = diff.abs().multiply(unitCost == null ? BigDecimal.ZERO : unitCost);
            if (diff.signum() < 0) {
                stockMovementService.recordOut(
                        companyId, snapshot.getProductId(), counting.getWarehouseId(), StockMovementType.SAYIM, counting.getId(), diff.abs(), unitCost);
                totalDeficitValue = totalDeficitValue.add(diffValue);
            } else {
                stockMovementService.recordIn(
                        companyId, snapshot.getProductId(), counting.getWarehouseId(), StockMovementType.SAYIM, counting.getId(), diff, unitCost);
                totalSurplusValue = totalSurplusValue.add(diffValue);
            }
        }

        if (totalSurplusValue.signum() > 0 || totalDeficitValue.signum() > 0) {
            PostingContext context = PostingContext.builder()
                    .companyId(companyId)
                    .eventType(PostingEventType.STOCK_COUNT_ADJUSTED)
                    .sourceDocumentId(counting.getId())
                    // bkz. V60 migration yorumu - netTotal=sayım FAZLASI değeri (679'a),
                    // vatTotal=sayım EKSİĞİ değeri (689'dan) - PayrollService#postToFinance ile
                    // AYNI, genel PostingContext alanlarının bilinçli yeniden kullanım deseni.
                    .netTotal(totalSurplusValue)
                    .vatTotal(totalDeficitValue)
                    .entryDate(LocalDateTime.now().toLocalDate())
                    .description("Stok Sayım Fark Fişi (" + counting.getCountingNumber() + ")")
                    .build();
            journalPostingService.post(context);
        }

        counting.setStatus(StockCountingStatus.TAMAMLANDI);
        counting.setApprovedAt(LocalDateTime.now());
        return stockCountingRepository.save(counting);
    }

    @Transactional
    public StockCounting cancel(Long companyId, Long id) {
        StockCounting counting = getById(companyId, id);
        if (counting.getStatus() == StockCountingStatus.TAMAMLANDI) {
            throw new BusinessRuleViolationException("Tamamlanmis bir sayim iptal edilemez: id=" + id);
        }
        counting.setStatus(StockCountingStatus.CANCELLED);
        return stockCountingRepository.save(counting);
    }

    private void requireInProgress(StockCounting counting) {
        if (counting.getStatus() != StockCountingStatus.SAYIMDA) {
            throw new BusinessRuleViolationException("Bu islem yalnizca Sayimda durumundaki bir sayimda yapilabilir: id=" + counting.getId());
        }
    }

    /** bkz. GÖREV örneği "SYM-2026-001" - madde 87'deki AYNI atomik `document_sequences`
     * deseni (bkz. DocumentSequenceService). */
    private String nextCountingNumber(Long companyId) {
        long sequence = documentSequenceService.next(companyId, "STOCK_COUNTING");
        return documentNumberingService.generate(companyId, "STOCK_COUNTING_NUMBERING_FORMAT", "SYM", sequence);
    }
}
