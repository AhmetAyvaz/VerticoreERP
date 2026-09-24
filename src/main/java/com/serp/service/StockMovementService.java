package com.serp.service;

import com.serp.domain.inventory.Product;
import com.serp.domain.inventory.StockMovement;
import com.serp.domain.inventory.StockMovementType;
import com.serp.domain.inventory.Warehouse;
import com.serp.domain.inventory.WarehouseType;
import com.serp.events.DomainEvent;
import com.serp.events.DomainEventDispatcher;
import com.serp.events.DomainEventType;
import com.serp.repository.ProductRepository;
import com.serp.repository.ProductTypeRepository;
import com.serp.repository.StockMovementRepository;
import com.serp.repository.WarehouseRepository;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** stock_movements kaydi olusturan ve products.current_stock'u guncelleyen ortak servis. */
@Service
public class StockMovementService {

    private final StockMovementRepository stockMovementRepository;
    private final ProductRepository productRepository;
    private final ProductTypeRepository productTypeRepository;
    private final WarehouseRepository warehouseRepository;
    private final SystemParameterService systemParameterService;
    private final ParameterResolver parameterResolver;
    private final DomainEventDispatcher domainEventDispatcher;
    private final WarnAndAllowChannelService warnAndAllowChannelService;
    private final com.serp.repository.WarehouseStockRepository warehouseStockRepository;
    private final StockCostService stockCostService;

    public StockMovementService(
            StockMovementRepository stockMovementRepository,
            ProductRepository productRepository,
            ProductTypeRepository productTypeRepository,
            WarehouseRepository warehouseRepository,
            SystemParameterService systemParameterService,
            ParameterResolver parameterResolver,
            DomainEventDispatcher domainEventDispatcher,
            WarnAndAllowChannelService warnAndAllowChannelService,
            com.serp.repository.WarehouseStockRepository warehouseStockRepository,
            StockCostService stockCostService) {
        this.parameterResolver = parameterResolver;
        this.stockCostService = stockCostService;
        this.warehouseStockRepository = warehouseStockRepository;
        this.stockMovementRepository = stockMovementRepository;
        this.productRepository = productRepository;
        this.productTypeRepository = productTypeRepository;
        this.warehouseRepository = warehouseRepository;
        this.systemParameterService = systemParameterService;
        this.domainEventDispatcher = domainEventDispatcher;
        this.warnAndAllowChannelService = warnAndAllowChannelService;
    }

    /** bkz. PROGRESS madde 125 bölüm 1 - "Hizmet" tipli ürünler (product_types.is_service) hiçbir
     * koşulda stok hareketi üretmez: {@code current_stock} değişmez, {@code stock_movements}
     * kaydı atlanır. {@link #recordIn}/{@link #recordOut} servis ürünü için {@code null} döner
     * (çağıranların hiçbiri dönüş değerini kullanmıyor - grep ile doğrulandı). */
    public boolean isServiceProduct(Long companyId, Long productId) {
        if (productId == null) {
            return false;
        }
        return productRepository
                .findById(productId)
                .map(Product::getProductType)
                .filter(code -> code != null && !code.isBlank())
                .flatMap(code -> productTypeRepository.findByCompanyIdAndCodeIgnoreCaseAndIsDeletedFalse(companyId, code))
                .map(pt -> Boolean.TRUE.equals(pt.getIsService()))
                .orElse(false);
    }

    @Transactional
    public StockMovement recordIn(
            Long companyId,
            Long productId,
            Long warehouseId,
            StockMovementType movementType,
            Long sourceDocumentId,
            BigDecimal quantity,
            BigDecimal unitCost) {
        if (isServiceProduct(companyId, productId)) {
            return null;
        }
        // bkz. PROGRESS madde 133 FAZ B ([TC-MIZAN-009]) - maliyet motoru: giriş öncesi miktar
        // hareketli ortalama hesabına lazım. stock_movements immutable olduğundan
        // running_avg_cost TEK insert'te yazılır (maliyet önce hesaplanır).
        BigDecimal qtyBefore = productRepository.findById(productId).map(Product::getCurrentStock).orElse(BigDecimal.ZERO);
        adjustProductStock(companyId, productId, warehouseId, quantity);
        BigDecimal avg = stockCostService.recordInbound(companyId, productId, warehouseId, null, quantity, unitCost, qtyBefore);
        return save(companyId, productId, warehouseId, movementType, sourceDocumentId, quantity, BigDecimal.ZERO, unitCost, avg);
    }

    @Transactional
    public StockMovement recordOut(
            Long companyId,
            Long productId,
            Long warehouseId,
            StockMovementType movementType,
            Long sourceDocumentId,
            BigDecimal quantity,
            BigDecimal unitCost) {
        if (isServiceProduct(companyId, productId)) {
            return null;
        }
        adjustProductStock(companyId, productId, warehouseId, quantity.negate());
        // bkz. PROGRESS madde 133 FAZ B ([TC-MIZAN-009]) - çıkış maliyeti INV_VALUATION_METHOD'a
        // göre motordan gelir (FIFO katman tüketir); çağıranın verdiği unitCost (son alış /
        // satır snapshot) yalnızca fallback.
        BigDecimal engineCost = stockCostService.consumeOutbound(companyId, productId, warehouseId, quantity);
        BigDecimal effectiveCost = (engineCost != null && engineCost.signum() > 0) ? engineCost : fallbackCost(productId, unitCost);
        return save(companyId, productId, warehouseId, movementType, sourceDocumentId, BigDecimal.ZERO, quantity, effectiveCost, effectiveCost);
    }

    /** Maliyet motoru değer vermezse: ürün kartındaki ortalama maliyet, yoksa alış fiyatı; ancak hiçbiri yoksa çağıranın verdiği tutar
     * (çağıranlar çoğunlukla SATIŞ fiyatı geçtiğinden kâr sıfır görünmesin diye son çare olarak kullanılır). */
    private BigDecimal fallbackCost(Long productId, BigDecimal callerValue) {
        return productRepository.findById(productId)
                .map(p -> p.getMovingAvgCost() != null && p.getMovingAvgCost().signum() > 0 ? p.getMovingAvgCost()
                        : p.getPurchasePrice() != null && p.getPurchasePrice().signum() > 0 ? p.getPurchasePrice() : callerValue)
                .orElse(callerValue);
    }

    /** test.md STK-08 - mülkiyeti bizde OLMAYAN mal (tedarikçinin konsinye emanet malı) girişi: miktar (ürün + depo)
     * {@link #recordIn} gibi artar ama maliyet motoru ({@link StockCostService#recordInbound}) ÇAĞRILMAZ - hareketli
     * ortalama, son maliyet ve FIFO katmanları değişmez. Maliyete giriş mülkiyet devrinde (Konsinye Al faturası). */
    @Transactional
    public StockMovement recordInCostNeutral(Long companyId, Long productId, Long warehouseId,
            StockMovementType movementType, Long sourceDocumentId, BigDecimal quantity, BigDecimal unitCost) {
        if (isServiceProduct(companyId, productId)) {
            return null;
        }
        adjustProductStock(companyId, productId, warehouseId, quantity);
        BigDecimal avg = productRepository.findById(productId).map(Product::getMovingAvgCost).orElse(null);
        return save(companyId, productId, warehouseId, movementType, sourceDocumentId, quantity, BigDecimal.ZERO, unitCost, avg);
    }

    /** {@link #recordInCostNeutral} simetriği (emanet girişin iptali): miktar düşer, FIFO katmanı tüketilmez. */
    @Transactional
    public StockMovement recordOutCostNeutral(Long companyId, Long productId, Long warehouseId,
            StockMovementType movementType, Long sourceDocumentId, BigDecimal quantity, BigDecimal unitCost) {
        if (isServiceProduct(companyId, productId)) {
            return null;
        }
        adjustProductStock(companyId, productId, warehouseId, quantity.negate());
        BigDecimal avg = productRepository.findById(productId).map(Product::getMovingAvgCost).orElse(null);
        return save(companyId, productId, warehouseId, movementType, sourceDocumentId, BigDecimal.ZERO, quantity, unitCost, avg);
    }

    /** bkz. "SERP Fatura, e-İrsaliye, Stok, Finans, Yevmiye Fişi ve Bilanço Modülleri..." master
     * prompt bölüm 12 - Reddedilen/Kısmi Kabul'de eksik çıkan e-İrsaliye miktarlarını
     * SATILABİLİR {@code currentStock}a DEĞİL {@code product.quarantineStock}a ekler; ayrı bir
     * stok hareketi (SATILABİLİR stok etkilenmez) olarak kaydedilir - {@link #recordIn}/
     * {@link #recordOut}dan BİLİNÇLİ olarak AYRIDIR (o ikisi yalnızca currentStock'u yönetir). */
    @Transactional
    public StockMovement recordToQuarantine(
            Long companyId, Long productId, Long warehouseId, StockMovementType movementType, Long sourceDocumentId, BigDecimal quantity, BigDecimal unitCost) {
        // bkz. PROGRESS madde 131 (test.md BUG-11) - hizmet ürünü karantinaya girmez;
        // ürün satırı PESSIMISTIC WRITE kilidiyle okunur (adjustProductStock ile simetrik,
        // eşzamanlı karantina yazımlarında kayıp güncelleme yok).
        if (isServiceProduct(companyId, productId)) {
            return null;
        }
        Product product = productRepository.findByIdForUpdate(productId)
                .orElseThrow(() -> new IllegalStateException("Ürün bulunamadı: id=" + productId));
        product.setQuarantineStock((product.getQuarantineStock() == null ? BigDecimal.ZERO : product.getQuarantineStock()).add(quantity));
        productRepository.save(product);
        return save(companyId, productId, warehouseId, movementType, sourceDocumentId, quantity, BigDecimal.ZERO, unitCost);
    }

    /** INV_ALLOW_NEGATIVE_STOCK: ALLOW, WARN_AND_ALLOW, BLOCK (bkz. serp-spec.md SS3.6). bkz.
     * GÖREV bölüm 4.3 - sistem genelinde eksi stoğa izin verilse dahi Hurda/Zayi (SCRAP) veya
     * Transit/Sevk (TRANSIT) depodan eksiye düşerek çıkış KESİNLİKLE engellenir (parametreden
     * bağımsız, depo tipine özel kesin bir kural).
     *
     * <p>bkz. "ESKİ STOK RAPORLARI EKRANININ TEMİZLENMESİ..." master prompt bölüm 2, kural 3
     * (Eşzamanlılık) - ürün satırı {@link ProductRepository#findByIdForUpdate} ile Pessimistic
     * Write kilidiyle okunur (aynı transaction içindeki başka bir eşzamanlı stok
     * güncellemesinin bu satırı okumasını, bu transaction COMMIT/ROLLBACK olana kadar
     * ENGELLER - klasik "oku-değiştir-yaz" race condition'ını kapatır). Kural 4 (Eksi Stok
     * Engelleme) burada BLOCK politikasında zaten mevcut olan engellemeyi {@link
     * InsufficientStockException}la (daha spesifik tip, aynı HTTP 409 Conflict eşlemesi) fırlatır - bkz.
     * {@link InsufficientStockException} javadoc'undaki "Bilinçli kapsam notu" (mevcut
     * ALLOW/WARN_AND_ALLOW politikaları KOŞULSUZ değiştirilmedi). */
    private void adjustProductStock(Long companyId, Long productId, Long warehouseId, BigDecimal delta) {
        Product product = productRepository.findByIdForUpdate(productId).orElseThrow(
                () -> new IllegalStateException("Ürün bulunamadı: id=" + productId));
        if (companyId != null && product.getCompanyId() != null && !companyId.equals(product.getCompanyId())) {
            throw new IllegalStateException("Ürün bulunamadı: id=" + productId);
        }
        BigDecimal newStock = product.getCurrentStock().add(delta);

        // bkz. PROGRESS madde 207 - canlı bulgu: bu kontrol eskiden HER ZAMAN ürünün ŞİRKET
        // GENELİ toplam stoğuna (product.currentStock) bakıyordu. Bir ürün birden fazla depoda
        // bulunduğunda, TEK bir depodan (warehouseId) o depoda mevcut olandan FAZLA çekilse bile
        // şirket geneli toplam hâlâ pozitifse BLOCK politikası hiç tetiklenmiyordu - o depo
        // warehouse_stock.quantity'de SESSİZCE eksiye düşüyordu (canlı kanıt: 2 depoda 10'ar adet
        // olan bir ürün, BLOCK politikasında TEK bir depodan 15 adet satışla APPROVED oldu, o depo
        // -5'e düştü). Bu satır aynı transaction'da yukarıdaki {@code findByIdForUpdate} pessimistic
        // lock'u ürün id'sine göre TÜM eşzamanlı çağrıları serileştirdiğinden (warehouse_stock'a
        // TEK yazan {@link #applyQuantityDelta} çağrısı da bu kilit ALINDIKTAN SONRA, aynı
        // metotta yapılır) race-condition'sız okunabilir. warehouse_stock satırı bu ürün+depo için
        // hiç oluşmamışsa (yalnızca ürünün {@code currentStock} alanını doğrudan yazan eski/test
        // kurguları gibi) geriye dönük UYUMLULUK için eski (global) davranışa düşülür.
        BigDecimal existingWarehouseQty = warehouseId == null ? null
                : warehouseStockRepository.findCurrentQuantity(companyId, productId, warehouseId).orElse(null);
        boolean warehouseTracked = existingWarehouseQty != null;
        BigDecimal checkStock = warehouseTracked ? existingWarehouseQty.add(delta) : newStock;

        if (delta.signum() < 0 && checkStock.signum() < 0) {
            if (isTransitOrScrap(warehouseId)) {
                throw new InsufficientStockException(
                        "Transit/Sevk veya Hurda/Zayi deposundan eksi stoğa düşerek çıkış yapılamaz: ürün id="
                                + productId + ", mevcut=" + (warehouseTracked ? existingWarehouseQty : product.getCurrentStock())
                                + ", talep edilen dusum=" + delta.abs());
            }
            // bkz. PROGRESS madde 135 ([TC-DEPO-004]) + test.md FP-01 - depo-bazlı ezme tek kod yolu:
            // ParameterResolver WAREHOUSE-scope parameter_value > şirket parametresi > katalog varsayılanı.
            // Eski warehouses.allow_negative_stock kolonu V141 ile parameter_value'ya kopyalandı ve
            // V144 ile düşürüldü - artık ikinci kaynak yok.
            java.time.LocalDate today = java.time.LocalDate.now();
            String policy = parameterResolver.resolveString(companyId, "INV_ALLOW_NEGATIVE_STOCK",
                    warehouseId != null
                            ? com.serp.domain.parameter.ScopeContext.warehouse(warehouseId)
                            : com.serp.domain.parameter.ScopeContext.company(),
                    today, "ALLOW");
            if ("BLOCK".equals(policy)) {
                throw new InsufficientStockException(
                        "Stok yetersiz, işlem engellendi: ürün id=" + productId
                                + ", mevcut=" + (warehouseTracked ? existingWarehouseQty : product.getCurrentStock())
                                + (warehouseTracked ? " (depo id=" + warehouseId + ")" : "")
                                + ", talep edilen dusum=" + delta.abs());
            }
            if ("WARN_AND_ALLOW".equals(policy)) {
                // bkz. PROGRESS madde 131 (test.md GAP-06) - eksiye düşülüyor ama iz bırakılıyor.
                warnAndAllowChannelService.warn(companyId, "NEGATIVE_STOCK_WARN",
                        "Stok eksiye düştü: ürün id=" + productId
                                + (warehouseTracked ? " (depo id=" + warehouseId + ")" : "")
                                + ", eski=" + (warehouseTracked ? existingWarehouseQty : product.getCurrentStock())
                                + ", yeni=" + checkStock, "Product", productId, null);
            }
        }
        product.setCurrentStock(newStock);
        productRepository.save(product);

        // bkz. PROGRESS madde 131 (test.md GAP-07 / LOGIC-19) - genel toplamla BİRLİKTE depo
        // kırılımı da güncellenir (depo bilinmiyorsa yalnız genel toplam - eski davranış).
        if (warehouseId != null) {
            warehouseStockRepository.applyQuantityDelta(companyId, productId, warehouseId, delta);
        }

        // STOK_LOW: sadece dusus sonrasi kritik seviyeye inildiginde/altina dusuldugunde tetiklenir (bkz. SS12).
        if (delta.signum() < 0
                && product.getCriticalStockLevel() != null
                && product.getCriticalStockLevel().signum() > 0
                && newStock.compareTo(product.getCriticalStockLevel()) <= 0) {
            domainEventDispatcher.publish(DomainEvent.of(
                    DomainEventType.STOCK_LOW,
                    companyId,
                    Map.of(
                            "productId", productId,
                            "stockCode", product.getStockCode(),
                            "currentStock", newStock,
                            "criticalStockLevel", product.getCriticalStockLevel())));
        }
    }

    private boolean isTransitOrScrap(Long warehouseId) {
        if (warehouseId == null) {
            return false;
        }
        return warehouseRepository
                .findById(warehouseId)
                .map(Warehouse::getWarehouseType)
                .map(type -> type == WarehouseType.TRANSIT || type == WarehouseType.SCRAP)
                .orElse(false);
    }

    private StockMovement save(
            Long companyId,
            Long productId,
            Long warehouseId,
            StockMovementType movementType,
            Long sourceDocumentId,
            BigDecimal quantityIn,
            BigDecimal quantityOut,
            BigDecimal unitCost) {
        return save(companyId, productId, warehouseId, movementType, sourceDocumentId, quantityIn, quantityOut, unitCost, null);
    }

    /** bkz. PROGRESS madde 133 FAZ B - {@code stock_movements} immutable (V46 trigger); tüm
     * alanlar TEK insert'te yazılır. */
    private StockMovement save(
            Long companyId,
            Long productId,
            Long warehouseId,
            StockMovementType movementType,
            Long sourceDocumentId,
            BigDecimal quantityIn,
            BigDecimal quantityOut,
            BigDecimal unitCost,
            BigDecimal runningAvgCost) {
        StockMovement movement = new StockMovement();
        movement.setCompanyId(companyId);
        movement.setProductId(productId);
        movement.setWarehouseId(warehouseId);
        movement.setMovementType(movementType);
        movement.setSourceDocumentId(sourceDocumentId);
        movement.setQuantityIn(quantityIn);
        movement.setQuantityOut(quantityOut);
        movement.setUnitCost(unitCost);
        movement.setRunningAvgCost(runningAvgCost);
        movement.setMovementDate(LocalDateTime.now());
        return stockMovementRepository.save(movement);
    }
}
