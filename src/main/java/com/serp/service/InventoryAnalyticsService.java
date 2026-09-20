package com.serp.service;

import com.serp.domain.inventory.Product;
import com.serp.domain.inventory.StockMovement;
import com.serp.domain.inventory.Warehouse;
import com.serp.domain.purchase.PurchaseInvoice;
import com.serp.domain.purchase.PurchaseInvoiceItem;
import com.serp.domain.sales.Invoice;
import com.serp.domain.sales.InvoiceItem;
import com.serp.repository.InvoiceDeliveryNoteRepository;
import com.serp.repository.InvoiceRepository;
import com.serp.repository.ProductRepository;
import com.serp.repository.PurchaseInvoiceDeliveryNoteRepository;
import com.serp.repository.PurchaseInvoiceRepository;
import com.serp.repository.StockMovementRepository;
import com.serp.repository.WarehouseRepository;
import com.serp.web.dto.report.CurrentStockStatusRowDto;
import com.serp.web.dto.report.ReorderAlertRowDto;
import com.serp.web.dto.report.StockMovementLogRowDto;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;

/**
 * bkz. "ESKİ STOK RAPORLARI EKRANININ TEMİZLENMESİ VE 3 ADET YENİ GELİŞMİŞ STOK ANALİZ &
 * RAPORLAMA MODÜLÜNÜN EKLEMESİ" master prompt - eski {@code InventoryReportController}
 * (Envanter Değeri/Stok Devir Hızı/Ölü Stok) TAMAMEN kaldırıldı, yerine bu 3 rapor geldi.
 *
 * <p><b>{@code qty_reserved}/{@code qty_on_way} - "kendi tasarımımla tamamla" kapsam kararı:</b>
 * GÖREV'in veri modeli {@code products} tablosunda STORED, trigger ile güncellenen
 * {@code qty_reserved}/{@code qty_on_way} kolonları öngörüyordu (bir Sipariş Onaylandı/
 * Sevk Edildi/İptal Edildi tetikleyici modeli). Bu ERP'de AYRI bir Sipariş (Order) modülü hiç
 * YOK - akış doğrudan Fatura/İrsaliye üzerinden yürüyor (bkz. PROGRESS.md, tüm önceki maddeler).
 * Var olan, çok daha invaziv bir alternatif (Sales/PurchaseInvoiceService'in ONAYLANMIŞ,
 * doğrulanmış approve()/confirmEfatura() akışlarına yeni bir "rezervasyon" ara-durumu
 * eklemek) GEREKSİZ YERE YÜKSEK RİSKLİ olacağından BİLİNÇLİ olarak yapılmadı. Bunun yerine bu
 * iki miktar, salt-okunur SORGU ANINDA, bu ERP'nin GERÇEK ve zaten var olan durum makinesinden
 * (DocumentStatus/EfaturaStatus - ikisinin de kendi javadoc'u "ne zaman stok etkisi olur"u
 * ZATEN belgeliyor) hesaplanır - bkz. {@link InvoiceRepository#findOpenDraftsForReservationReport}
 * ve {@link PurchaseInvoiceRepository#findOpenForOnTheWayReport} javadoc'ları. Hiçbir mevcut
 * servise/entity'ye YENİ bir alan/migration EKLENMEDİ - {@code min_limit} zaten var olan
 * {@code Product.criticalStockLevel}, {@code cost_avg} zaten var olan {@code Product.
 * purchasePrice} (PROGRESS.md madde 76'da ZATEN "bu ERP'deki en yakın gerçek karşılığı" olarak
 * belgelenmiş kararla TUTARLI) kullanır.
 */
@Service
public class InventoryAnalyticsService {

    private final ProductRepository productRepository;
    private final WarehouseRepository warehouseRepository;
    private final StockMovementRepository stockMovementRepository;
    private final InvoiceRepository invoiceRepository;
    private final InvoiceDeliveryNoteRepository invoiceDeliveryNoteRepository;
    private final PurchaseInvoiceRepository purchaseInvoiceRepository;
    private final PurchaseInvoiceDeliveryNoteRepository purchaseInvoiceDeliveryNoteRepository;
    private final com.serp.repository.ProductTypeRepository productTypeRepository;
    private final SystemParameterService systemParameterService;

    public InventoryAnalyticsService(
            ProductRepository productRepository,
            WarehouseRepository warehouseRepository,
            StockMovementRepository stockMovementRepository,
            InvoiceRepository invoiceRepository,
            InvoiceDeliveryNoteRepository invoiceDeliveryNoteRepository,
            PurchaseInvoiceRepository purchaseInvoiceRepository,
            PurchaseInvoiceDeliveryNoteRepository purchaseInvoiceDeliveryNoteRepository,
            com.serp.repository.ProductTypeRepository productTypeRepository,
            SystemParameterService systemParameterService) {
        this.systemParameterService = systemParameterService;
        this.productRepository = productRepository;
        this.warehouseRepository = warehouseRepository;
        this.stockMovementRepository = stockMovementRepository;
        this.invoiceRepository = invoiceRepository;
        this.invoiceDeliveryNoteRepository = invoiceDeliveryNoteRepository;
        this.purchaseInvoiceRepository = purchaseInvoiceRepository;
        this.purchaseInvoiceDeliveryNoteRepository = purchaseInvoiceDeliveryNoteRepository;
        this.productTypeRepository = productTypeRepository;
    }

    /** bkz. PROGRESS madde 125 bölüm 1 - şirketin "Hizmet" (is_service) tip kodları; kritik stok
     * alarmı bu tipteki ürünleri HİÇ değerlendirmez. */
    private java.util.Set<String> serviceTypeCodes(Long companyId) {
        return productTypeRepository.findByCompanyIdAndIsServiceTrueAndIsDeletedFalse(companyId).stream()
                .map(pt -> pt.getCode() == null ? "" : pt.getCode().toUpperCase())
                .collect(Collectors.toSet());
    }

    /** Ekran 1 - Anlık Stok Durumu (bkz. GÖREV bölüm 3). */
    public List<CurrentStockStatusRowDto> currentStockStatus(Long companyId) {
        Map<Long, BigDecimal> reservedByProduct = reservedQuantitiesByProduct(companyId);
        Map<Long, String> warehouseNames = warehouseNamesById(companyId);

        return activeProducts(companyId).stream()
                .map(p -> {
                    BigDecimal qtyPhysical = nz(p.getCurrentStock());
                    BigDecimal qtyReserved = reservedByProduct.getOrDefault(p.getId(), BigDecimal.ZERO);
                    BigDecimal qtyAvailable = qtyPhysical.subtract(qtyReserved);
                    BigDecimal costAvg = nz(p.getPurchasePrice());
                    return new CurrentStockStatusRowDto(
                            p.getId(),
                            p.getStockCode(),
                            p.getProductName(),
                            p.getUnit(),
                            p.getCategoryId(),
                            p.getDefaultWarehouseId(),
                            warehouseNames.getOrDefault(p.getDefaultWarehouseId(), "-"),
                            qtyPhysical,
                            qtyReserved,
                            qtyAvailable,
                            costAvg,
                            qtyAvailable.multiply(costAvg));
                })
                .sorted(Comparator.comparing(CurrentStockStatusRowDto::getProductName, Comparator.nullsLast(String::compareTo)))
                .toList();
    }

    /** Ekran 2 - Kritik Stok Alarmı (bkz. GÖREV bölüm 4). SQL WHERE'in Java karşılığı:
     * {@code qty_available <= min_limit AND min_limit > 0}. */
    public List<ReorderAlertRowDto> reorderAlerts(Long companyId) {
        // bkz. PROGRESS madde 135 BÖLÜM E ([TC-UI-050]) - INV_CRITICAL_STOCK_ALERT_ENABLED
        // artık koda bağlı: kapalıysa kritik stok alarmı üretilmez.
        if (!systemParameterService.getBoolean(companyId, "INV_CRITICAL_STOCK_ALERT_ENABLED", true)) {
            return List.of();
        }
        Map<Long, BigDecimal> reservedByProduct = reservedQuantitiesByProduct(companyId);
        Map<Long, BigDecimal> onWayByProduct = onWayQuantitiesByProduct(companyId);
        Map<Long, String> warehouseNames = warehouseNamesById(companyId);
        java.util.Set<String> serviceCodes = serviceTypeCodes(companyId);

        return activeProducts(companyId).stream()
                // bkz. PROGRESS madde 125 bölüm 1 - Hizmet tipli ürünler kritik stok alarmına düşmez.
                .filter(p -> p.getProductType() == null || !serviceCodes.contains(p.getProductType().toUpperCase()))
                .filter(p -> p.getCriticalStockLevel() != null && p.getCriticalStockLevel().signum() > 0)
                .map(p -> {
                    BigDecimal qtyPhysical = nz(p.getCurrentStock());
                    BigDecimal qtyReserved = reservedByProduct.getOrDefault(p.getId(), BigDecimal.ZERO);
                    BigDecimal qtyAvailable = qtyPhysical.subtract(qtyReserved);
                    BigDecimal minLimit = p.getCriticalStockLevel();
                    BigDecimal qtyOnWay = onWayByProduct.getOrDefault(p.getId(), BigDecimal.ZERO);
                    // bkz. PROGRESS madde 135 ([TC-DEPO-013]) - önerilen sipariş: hedef stok (maxStockLevel
                    // ya da 2×kritik) − kullanılabilir − yolda; MOQ'ye yukarı yuvarlanır.
                    BigDecimal target = p.getMaxStockLevel() != null && p.getMaxStockLevel().signum() > 0
                            ? p.getMaxStockLevel() : minLimit.multiply(java.math.BigDecimal.valueOf(2));
                    BigDecimal suggested = target.subtract(qtyAvailable).subtract(qtyOnWay);
                    if (suggested.signum() < 0) {
                        suggested = java.math.BigDecimal.ZERO;
                    }
                    BigDecimal moq = p.getMinOrderQty();
                    if (moq != null && moq.signum() > 0 && suggested.signum() > 0 && suggested.compareTo(moq) < 0) {
                        suggested = moq;
                    }
                    ReorderAlertRowDto row = new ReorderAlertRowDto(
                            p.getId(),
                            p.getStockCode(),
                            p.getProductName(),
                            p.getUnit(),
                            p.getDefaultWarehouseId(),
                            warehouseNames.getOrDefault(p.getDefaultWarehouseId(), "-"),
                            qtyPhysical,
                            qtyReserved,
                            qtyAvailable,
                            minLimit,
                            qtyOnWay,
                            minLimit.subtract(qtyAvailable),
                            suggested,
                            p.getLeadTimeDays(),
                            p.getPreferredSupplierId());
                    return row;
                })
                .filter(row -> row.getQtyAvailable().compareTo(row.getMinLimit()) <= 0)
                .sorted(Comparator.comparing(ReorderAlertRowDto::getShortageQty).reversed())
                .toList();
    }

    /** Ekran 3 - Stok Hareket Logu (bkz. GÖREV bölüm 1 - bu görev kapsamında tasarlanan,
     * denetim izi/audit trail ekranı). {@code dateFrom}/{@code dateTo} sunucu tarafında
     * filtrelenir (isteğe bağlı - null ise tüm geçmiş döner, mevcut "Stok Hareketleri"
     * ekranındaki davranışla AYNI). Ürün/depo/hareket tipi filtreleri sonuç kümesi üzerinde
     * frontend DataTable kolon filtreleriyle uygulanır (InventoryTransactionsPage.tsx'teki
     * KURULU desenle AYNI - bkz. PROGRESS.md). Kronolojik (ASC) sırada, ÜRÜN BAZINDA biriken
     * {@code runningBalance} hesaplanır, ardından görüntüleme için tekrar en-yeni-önce (DESC)
     * sıraya çevrilir. */
    public List<StockMovementLogRowDto> auditTrail(Long companyId, LocalDateTime dateFrom, LocalDateTime dateTo) {
        Map<Long, String> productNames = new HashMap<>();
        Map<Long, String> productCodes = new HashMap<>();
        activeAndInactiveProducts(companyId).forEach(p -> {
            productNames.put(p.getId(), p.getProductName());
            productCodes.put(p.getId(), p.getStockCode());
        });
        Map<Long, String> warehouseNames = warehouseNamesById(companyId);

        List<StockMovement> all = stockMovementRepository.findByCompanyIdOrderByMovementDateDesc(companyId).stream()
                .filter(m -> dateFrom == null || (m.getMovementDate() != null && !m.getMovementDate().isBefore(dateFrom)))
                .filter(m -> dateTo == null || (m.getMovementDate() != null && !m.getMovementDate().isAfter(dateTo)))
                .toList();

        // Kronolojik (ASC, id ikincil anahtar - ayni anda birden fazla hareket icin kararli
        // sira) grupla, urun bazinda kosan bakiyeyi hesapla.
        Map<Long, List<StockMovement>> byProduct = all.stream().collect(Collectors.groupingBy(StockMovement::getProductId));

        Map<Long, BigDecimal> running = new HashMap<>();
        Map<Long, StockMovementLogRowDto> rowById = new HashMap<>();
        for (Map.Entry<Long, List<StockMovement>> entry : byProduct.entrySet()) {
            List<StockMovement> sorted = entry.getValue().stream()
                    .sorted(Comparator.comparing(StockMovement::getMovementDate, Comparator.nullsFirst(Comparator.naturalOrder()))
                            .thenComparing(StockMovement::getId))
                    .toList();
            BigDecimal balance = BigDecimal.ZERO;
            for (StockMovement m : sorted) {
                balance = balance.add(nz(m.getQuantityIn())).subtract(nz(m.getQuantityOut()));
                rowById.put(m.getId(), new StockMovementLogRowDto(
                        m.getId(),
                        m.getProductId(),
                        productCodes.getOrDefault(m.getProductId(), "-"),
                        productNames.getOrDefault(m.getProductId(), "#" + m.getProductId()),
                        m.getWarehouseId(),
                        warehouseNames.getOrDefault(m.getWarehouseId(), "-"),
                        m.getMovementType() == null ? null : m.getMovementType().name(),
                        m.getSourceDocumentId(),
                        m.getQuantityIn(),
                        m.getQuantityOut(),
                        m.getUnitCost(),
                        m.getMovementDate(),
                        balance));
            }
        }

        // Goruntuleme sirasi: en yeni hareket en ustte (mevcut findByCompanyIdOrderByMovementDateDesc
        // ile AYNI kullanici beklentisi).
        return all.stream().map(m -> rowById.get(m.getId())).toList();
    }

    private List<Product> activeProducts(Long companyId) {
        java.util.Set<String> serviceCodes = serviceTypeCodes(companyId);
        return productRepository.findByCompanyIdAndIsDeletedFalse(companyId).stream()
                .filter(p -> Boolean.TRUE.equals(p.getIsActive())
                        && (p.getProductType() == null || !serviceCodes.contains(p.getProductType().toUpperCase())))
                .toList();
    }

    private List<Product> activeAndInactiveProducts(Long companyId) {
        return productRepository.findByCompanyIdAndIsDeletedFalse(companyId);
    }

    private Map<Long, String> warehouseNamesById(Long companyId) {
        return warehouseRepository.findByCompanyIdAndIsDeletedFalse(companyId).stream()
                .collect(Collectors.toMap(Warehouse::getId, Warehouse::getWarehouseName, (a, b) -> a));
    }

    /** bkz. sınıf yorumu ve {@link InvoiceRepository#findOpenDraftsForReservationReport}. */
    private Map<Long, BigDecimal> reservedQuantitiesByProduct(Long companyId) {
        Map<Long, BigDecimal> result = new HashMap<>();
        for (Invoice invoice : invoiceRepository.findOpenDraftsForReservationReport(companyId)) {
            // Irsaliyeden gelen faturalarda stok zaten Irsaliye asamasinda dusurulmustur -
            // bu satirlar "henuz depodan cikmadi" anlaminda REZERVE sayilmaz (bkz. SalesInvoiceService
            // "fromDeliveryNote" kontrolüyle AYNI ilke).
            if (!invoiceDeliveryNoteRepository.findByIdInvoiceId(invoice.getId()).isEmpty()) {
                continue;
            }
            for (InvoiceItem item : invoice.getItems()) {
                if (item.getProductId() == null) {
                    continue;
                }
                result.merge(item.getProductId(), baseUnitQuantity(item.getQuantity(), item.getUnitMultiplier()), BigDecimal::add);
            }
        }
        return result;
    }

    /** bkz. sınıf yorumu ve {@link PurchaseInvoiceRepository#findOpenForOnTheWayReport}. */
    private Map<Long, BigDecimal> onWayQuantitiesByProduct(Long companyId) {
        Map<Long, BigDecimal> result = new HashMap<>();
        for (PurchaseInvoice invoice : purchaseInvoiceRepository.findOpenForOnTheWayReport(companyId)) {
            if (!purchaseInvoiceDeliveryNoteRepository.findByIdPurchaseInvoiceId(invoice.getId()).isEmpty()) {
                continue;
            }
            for (PurchaseInvoiceItem item : invoice.getItems()) {
                if (item.getProductId() == null) {
                    continue;
                }
                result.merge(item.getProductId(), baseUnitQuantity(item.getQuantity(), item.getUnitMultiplier()), BigDecimal::add);
            }
        }
        return result;
    }

    private static BigDecimal baseUnitQuantity(BigDecimal quantity, BigDecimal unitMultiplier) {
        BigDecimal q = nz(quantity);
        BigDecimal multiplier = unitMultiplier == null ? BigDecimal.ONE : unitMultiplier;
        return q.multiply(multiplier);
    }

    private static BigDecimal nz(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }
}
