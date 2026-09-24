package com.serp.service;

import com.serp.domain.accounting.PostingEventType;
import com.serp.domain.inventory.Product;
import com.serp.domain.inventory.ProductBarcode;
import com.serp.domain.inventory.StockCounting;
import com.serp.domain.inventory.StockCountingItem;
import com.serp.domain.inventory.StockCountingOpeningBalance;
import com.serp.domain.inventory.StockCountingSnapshot;
import com.serp.domain.inventory.StockCountingStatus;
import com.serp.domain.inventory.StockMovementType;
import com.serp.engine.PostingContext;
import com.serp.repository.ProductBarcodeRepository;
import com.serp.repository.ProductRepository;
import com.serp.repository.StockCountingItemRepository;
import com.serp.repository.StockCountingOpeningBalanceRepository;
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
    private final StockCountingOpeningBalanceRepository stockCountingOpeningBalanceRepository;
    private final ProductRepository productRepository;
    private final ProductBarcodeRepository productBarcodeRepository;
    private final StockMovementRepository stockMovementRepository;
    private final StockMovementService stockMovementService;
    private final DocumentSequenceService documentSequenceService;
    private final DocumentNumberingService documentNumberingService;
    private final JournalPostingService journalPostingService;
    private final StockVoucherService stockVoucherService;

    public StockCountingService(
            StockCountingRepository stockCountingRepository,
            StockCountingItemRepository stockCountingItemRepository,
            StockCountingSnapshotRepository stockCountingSnapshotRepository,
            StockCountingOpeningBalanceRepository stockCountingOpeningBalanceRepository,
            ProductRepository productRepository,
            ProductBarcodeRepository productBarcodeRepository,
            StockMovementRepository stockMovementRepository,
            StockMovementService stockMovementService,
            DocumentSequenceService documentSequenceService,
            DocumentNumberingService documentNumberingService,
            JournalPostingService journalPostingService,
            StockVoucherService stockVoucherService) {
        this.stockVoucherService = stockVoucherService;
        this.stockCountingRepository = stockCountingRepository;
        this.stockCountingItemRepository = stockCountingItemRepository;
        this.stockCountingSnapshotRepository = stockCountingSnapshotRepository;
        this.stockCountingOpeningBalanceRepository = stockCountingOpeningBalanceRepository;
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
        StockCounting saved = stockCountingRepository.save(counting);
        // bkz. PROGRESS madde 179 - canlı bulgu: sayım OLUŞTURULDUĞU andaki depo bakiyesi (ürün
        // başına) burada, TEK SEFERDE dondurulur - approve()'daki fark hesaplaması bunu kullanır,
        // complete() TIKLANDIĞI andaki (aradaki gerçek hareketlerle "kirlenmiş") canlı bakiyeyi
        // DEĞİL. Hangi ürünlerin sayılacağı henüz bilinmediğinden, o depoda hareket geçmişi olan
        // TÜM ürünler için (StockMovementRepository#sumBalanceByWarehouse zaten bunları döner)
        // dondurulur - sayılmayanlar approve()'da hiç kullanılmaz, zararsız kalır.
        LocalDateTime capturedAt = LocalDateTime.now();
        for (Object[] row : stockMovementRepository.sumBalanceByWarehouse(companyId, warehouseId)) {
            StockCountingOpeningBalance opening = new StockCountingOpeningBalance();
            opening.setCompanyId(companyId);
            opening.setStockCountingId(saved.getId());
            opening.setProductId((Long) row[0]);
            opening.setSystemQuantity((BigDecimal) row[1]);
            opening.setCapturedAt(capturedAt);
            stockCountingOpeningBalanceRepository.save(opening);
        }
        return saved;
    }

    public StockCounting getById(Long companyId, Long id) {
        StockCounting counting = stockCountingRepository.findById(id).filter(tg_ -> com.serp.security.TenantGuard.sameCompany(tg_.getCompanyId())).orElseThrow(() -> new IllegalArgumentException("Sayim bulunamadı: id=" + id));
        if (!companyId.equals(counting.getCompanyId())) {
            throw new IllegalArgumentException("Sayim bulunamadı: id=" + id);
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
            throw new BusinessRuleViolationException("Geçersiz barkod formati");
        }

        String resolvedBarcode = barcode;
        ProductBarcode productBarcode = productBarcodeRepository
                .findFirstByCompanyIdAndBarcodeAndIsDeletedFalse(companyId, barcode)
                .orElseThrow(() -> new BusinessRuleViolationException("Tanimsiz barkod: " + resolvedBarcode));

        return appendItem(companyId, stockCountingId, counting.getWarehouseId(), userId, productBarcode.getProductId(), barcode, quantity);
    }

    /** bkz. GÖREV bölüm 2 "AKSİYON" sütunu [-1]/[+1] - okutma DIŞINDA elle miktar ayarlaması,
     * yine append-only (bkz. sınıf yorumu). */
    @Transactional
    public StockCountingItem adjust(Long companyId, Long stockCountingId, Long userId, Long productId, BigDecimal delta) {
        StockCounting counting = getById(companyId, stockCountingId);
        requireInProgress(counting);
        return appendItem(companyId, stockCountingId, counting.getWarehouseId(), userId, productId, null, delta);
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
        appendItem(companyId, stockCountingId, counting.getWarehouseId(), userId, productId, null, currentTotal.negate());
    }

    private StockCountingItem appendItem(
            Long companyId, Long stockCountingId, Long warehouseId, Long userId, Long productId, String barcode, BigDecimal quantity) {
        StockCountingItem item = new StockCountingItem();
        item.setCompanyId(companyId);
        item.setStockCountingId(stockCountingId);
        item.setProductId(productId);
        item.setUserId(userId);
        item.setBarcode(barcode);
        item.setQuantity(quantity);
        item.setScannedAt(LocalDateTime.now());
        // bkz. PROGRESS madde 200 (Bug 3) - bu ürünün BU ANDAKİ gerçek depo bakiyesi burada
        // yakalanır; approve() artık madde 179'un TEK global sayım-başlangıcı dondurması yerine
        // ürün başına BU (en son olayın taşıdığı) değeri referans alır - gerçek bir stok
        // hareketi fiziksel taramadan ÖNCE gerçekleşse BİLE bu satır o hareketten SONRAKİ doğru
        // bakiyeyi taşır (madde 179'un çözdüğü SONRA-hareket senaryosunu bozmadan).
        item.setSystemQuantityAtEvent(stockMovementRepository.sumBalanceByWarehouseAndProduct(companyId, warehouseId, productId));
        return stockCountingItemRepository.save(item);
    }

    /** bkz. PROGRESS madde 200 (Bug 3) - approve()'un ürün başına EN SON olayın yakaladığı
     * sistem bakiyesini bulması; {@code null} taşıyan (bu alan eklenmeden ÖNCE başlamış bir
     * sayımın eski satırı) olaylar atlanır - o üründe hiç yeni-stil olay yoksa harita boş
     * kalır ve çağıran, geriye dönük uyumluluk için opening balance'a düşer. */
    private Map<Long, BigDecimal> latestSystemQuantityByProduct(Long stockCountingId) {
        Map<Long, BigDecimal> result = new LinkedHashMap<>();
        for (StockCountingItem item : stockCountingItemRepository.findByStockCountingIdOrderByIdDesc(stockCountingId)) {
            if (item.getSystemQuantityAtEvent() != null) {
                result.putIfAbsent(item.getProductId(), item.getSystemQuantityAtEvent());
            }
        }
        return result;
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
            throw new BusinessRuleViolationException("Sayimda hic ürün yok - once en az bir ürün okutun");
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

    /** bkz. PROGRESS madde 137 bölüm 5 - "Sayımı Bitir / Analiz Et": sistem stoğu (dondurulmuş
     * snapshot) ile sayılanı kıyaslar; Fark&lt;0 → TASLAK "Fire/Zayi (Sayım Eksiği)" fişi,
     * Fark&gt;0 → TASLAK "Stok Giriş (Sayım Fazlası)" fişi oluşturur. Fişler DOĞRUDAN Merkezi
     * Stok Fişleri Konsoluna (/inventory/vouchers) TASLAK statüsünde düşer - stok/muhasebe
     * düzeltmesi orada `[Onayla]` ile kesinleşir. Sayımın kendisi bu adımda TAMAMLANDI olur. */
    @Transactional
    public StockCounting approve(Long companyId, Long id, Long userId) {
        StockCounting counting = getById(companyId, id);
        if (counting.getStatus() != StockCountingStatus.ONAY_BEKLIYOR) {
            throw new BusinessRuleViolationException("Sadece Onay Bekliyor durumundaki bir sayim analiz edilebilir: id=" + id);
        }

        Map<Long, BigDecimal> consolidated = consolidatedQuantities(id);
        // bkz. PROGRESS madde 179 - canlı bulgu: fark complete()-anındaki (aradaki gerçek
        // hareketlerle kirlenmiş) `stock_counting_snapshots` yerine dondurulmuş bir referansa
        // göre hesaplanır - matematiksel olarak, aradaki GERÇEK hareketler nihai düzeltme fişi
        // CARİ (o anki) stoğa göre relatif uygulandığından farka hiç girmemeli (devreye giren
        // hareket hem "gerçek fiziki durumu" hem "sistem durumunu" AYNI miktarda değiştirir -
        // ikisi arasındaki farkı etkilemez) - AMA bu yalnızca referans, o ürünün FİZİKSEL
        // taramasıyla AYNI ana ait olduğunda geçerlidir.
        // bkz. PROGRESS madde 200 (Bug 3) - madde 179'un TEK global "sayım oluşturuldu" anına
        // dondurduğu referans, gerçek hareket fiziksel taramadan ÖNCE olduğunda yanlış sonuç
        // veriyordu (round 28 canlı kanıtı). Artık ürün başına, o ürünün EN SON okutma/ayarlama
        // OLAYININ KENDİ anında yakaladığı bakiye (`StockCountingItem#systemQuantityAtEvent`)
        // referans alınır - hangi sırada olursa olsun (hareket→tarama VEYA tarama→hareket) doğru
        // sonucu verir, çünkü referans HER ZAMAN fiziksel taramayla TAM AYNI ana ait. Bu alanı
        // hiç doldurmamış (migration'dan ÖNCE başlamış) eski sayımlarda madde 179'un opening
        // balance'ına geriye dönük düşülür. Sayılmayan ürünler zaten hiç işlenmiyor.
        Map<Long, BigDecimal> openingByProduct = new HashMap<>();
        for (com.serp.domain.inventory.StockCountingOpeningBalance ob : stockCountingOpeningBalanceRepository.findByStockCountingId(id)) {
            openingByProduct.put(ob.getProductId(), ob.getSystemQuantity());
        }
        Map<Long, BigDecimal> latestScanReference = latestSystemQuantityByProduct(id);
        List<StockVoucherService.CountDiffLine> deficits = new java.util.ArrayList<>();
        List<StockVoucherService.CountDiffLine> surpluses = new java.util.ArrayList<>();
        for (Map.Entry<Long, BigDecimal> entry : consolidated.entrySet()) {
            Long productId = entry.getKey();
            BigDecimal countedQty = entry.getValue();
            BigDecimal systemQty = latestScanReference.getOrDefault(productId, openingByProduct.getOrDefault(productId, BigDecimal.ZERO));
            BigDecimal diff = countedQty.subtract(systemQty);
            if (diff.signum() == 0) {
                continue;
            }
            Product product = productRepository.findById(productId).orElse(null);
            BigDecimal unitCost = product == null ? BigDecimal.ZERO
                    : (product.getMovingAvgCost() != null && product.getMovingAvgCost().signum() > 0
                            ? product.getMovingAvgCost() : product.getPurchasePrice());
            if (diff.signum() < 0) {
                deficits.add(new StockVoucherService.CountDiffLine(productId, diff.abs(), unitCost));
            } else {
                surpluses.add(new StockVoucherService.CountDiffLine(productId, diff, unitCost));
            }
        }

        // bkz. madde 137 - stok/muhasebe DOĞRUDAN uygulanmaz; TASLAK fişler üretilir.
        // bkz. PROGRESS madde 179 - fişin tarihi sayım BAŞLANGICINI (createdAt) baz alır, onay
        // anını değil - farkın "hangi ana ait" olduğunu doğru yansıtır.
        stockVoucherService.createFromCountDiffs(companyId, userId,
                counting.getId(), counting.getWarehouseId(), counting.getCountingNumber(),
                counting.getCreatedAt().toLocalDate(), deficits, surpluses);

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
            throw new BusinessRuleViolationException("Bu işlem yalnızca Sayimda durumundaki bir sayimda yapilabilir: id=" + counting.getId());
        }
    }

    /** bkz. GÖREV örneği "SYM-2026-001" - madde 87'deki AYNI atomik `document_sequences`
     * deseni (bkz. DocumentSequenceService). */
    private String nextCountingNumber(Long companyId) {
        long sequence = documentSequenceService.next(companyId, "STOCK_COUNTING");
        return documentNumberingService.generate(companyId, "STOCK_COUNTING_NUMBERING_FORMAT", "SYM", sequence);
    }
}
