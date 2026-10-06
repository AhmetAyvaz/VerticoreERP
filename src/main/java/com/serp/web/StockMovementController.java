package com.serp.web;

import com.serp.domain.common.PartyType;
import com.serp.domain.deliverynote.DeliveryNote;
import com.serp.domain.inventory.Product;
import com.serp.domain.inventory.StockCounting;
import com.serp.domain.inventory.StockMovement;
import com.serp.domain.inventory.StockMovementType;
import com.serp.domain.inventory.Warehouse;
import com.serp.domain.purchase.PurchaseInvoice;
import com.serp.domain.purchase.Supplier;
import com.serp.domain.returns.CreditNote;
import com.serp.domain.sales.Customer;
import com.serp.domain.sales.Invoice;
import com.serp.domain.sales.PosReceipt;
import com.serp.repository.CreditNoteRepository;
import com.serp.repository.CustomerRepository;
import com.serp.repository.DeliveryNoteRepository;
import com.serp.repository.InvoiceRepository;
import com.serp.repository.PosReceiptRepository;
import com.serp.repository.ProductRepository;
import com.serp.repository.PurchaseInvoiceRepository;
import com.serp.repository.StockCountingRepository;
import com.serp.repository.StockMovementRepository;
import com.serp.repository.SupplierRepository;
import com.serp.repository.WarehouseRepository;
import com.serp.security.CurrentUser;
import com.serp.service.BusinessRuleViolationException;
import com.serp.service.StockMovementService;
import com.serp.web.dto.StockMovementDto;
import com.serp.web.dto.StockOpeningLineDto;
import com.serp.web.dto.StockOpeningRequestDto;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** bkz. serp-spec.md SS3.4 (Stok Hareketleri) ve GÖREV bölüm 3.B.1 (Stok Açılış Fişi). */
@RestController
@RequestMapping("/api/inventory/stock-movements")
public class StockMovementController {

    @org.springframework.beans.factory.annotation.Autowired
    private org.springframework.jdbc.core.JdbcTemplate jdbc;

    private final StockMovementRepository stockMovementRepository;
    private final ProductRepository productRepository;
    private final StockMovementService stockMovementService;
    private final WarehouseRepository warehouseRepository;
    private final InvoiceRepository invoiceRepository;
    private final PurchaseInvoiceRepository purchaseInvoiceRepository;
    private final DeliveryNoteRepository deliveryNoteRepository;
    private final CreditNoteRepository creditNoteRepository;
    private final StockCountingRepository stockCountingRepository;
    private final CustomerRepository customerRepository;
    private final SupplierRepository supplierRepository;
    private final PosReceiptRepository posReceiptRepository;
    private final com.serp.repository.WarehouseStockRepository warehouseStockRepository;
    private final com.serp.repository.ProductTypeRepository productTypeRepository;

    public StockMovementController(
            StockMovementRepository stockMovementRepository,
            ProductRepository productRepository,
            StockMovementService stockMovementService,
            WarehouseRepository warehouseRepository,
            InvoiceRepository invoiceRepository,
            PurchaseInvoiceRepository purchaseInvoiceRepository,
            DeliveryNoteRepository deliveryNoteRepository,
            CreditNoteRepository creditNoteRepository,
            StockCountingRepository stockCountingRepository,
            CustomerRepository customerRepository,
            SupplierRepository supplierRepository,
            PosReceiptRepository posReceiptRepository,
            com.serp.repository.WarehouseStockRepository warehouseStockRepository,
            com.serp.repository.ProductTypeRepository productTypeRepository) {
        this.productTypeRepository = productTypeRepository;
        this.warehouseStockRepository = warehouseStockRepository;
        this.posReceiptRepository = posReceiptRepository;
        this.stockMovementRepository = stockMovementRepository;
        this.productRepository = productRepository;
        this.stockMovementService = stockMovementService;
        this.warehouseRepository = warehouseRepository;
        this.invoiceRepository = invoiceRepository;
        this.purchaseInvoiceRepository = purchaseInvoiceRepository;
        this.deliveryNoteRepository = deliveryNoteRepository;
        this.creditNoteRepository = creditNoteRepository;
        this.stockCountingRepository = stockCountingRepository;
        this.customerRepository = customerRepository;
        this.supplierRepository = supplierRepository;
    }

    /**
     * bkz. PROGRESS Faz T / T10 - hareketin satış kanalı: POS hareketleri POS; irsaliye çıkışı kaynak siparişin kanalı (sipariş satırı → irsaliye satırı); satış faturası çıkışı sipariş
     * numarası üzerinden siparişin kanalı. Bağlanamayanlar boş kalır (ERP elle/diğer).
     */
    private Map<Long, String> channelByMovementId(Long companyId) {
        Map<Long, String> out = new java.util.HashMap<>();
        jdbc.query("SELECT m.id, CASE WHEN m.movement_type LIKE 'POS%' THEN 'POS' ELSE COALESCE("
                + "(SELECT o.source_channel FROM delivery_note_items dni JOIN sales_order_items soi ON soi.id = dni.source_order_item_id JOIN sales_orders o ON o.id = soi.order_id "
                + " WHERE m.movement_type LIKE 'IRSALIYE%' AND dni.delivery_note_id = m.source_document_id LIMIT 1), "
                + "(SELECT o.source_channel FROM invoices i JOIN sales_orders o ON o.company_id = i.company_id AND o.order_number = i.order_number "
                + " WHERE m.movement_type = 'FATURA_CIKIS' AND i.id = m.source_document_id LIMIT 1)) END AS channel "
                + "FROM stock_movements m WHERE m.company_id = ? AND (m.movement_type LIKE 'POS%' OR m.movement_type LIKE 'IRSALIYE%' OR m.movement_type = 'FATURA_CIKIS')",
                rs -> { if (rs.getString(2) != null) { out.put(rs.getLong(1), rs.getString(2)); } }, companyId);
        return out;
    }

    @GetMapping
    public List<StockMovementDto> list() {
        Long companyId = CurrentUser.get().companyId();
        List<StockMovement> all = stockMovementRepository.findByCompanyIdOrderByMovementDateDesc(companyId);
        Map<Long, BigDecimal> runningBalances = runningBalancesByMovementId(all);
        Map<Long, String> channels = channelByMovementId(companyId);
        return all.stream().map(m -> {
            StockMovementDto dto = toDto(m, runningBalances.get(m.getId()));
            dto.setSourceChannel(channels.get(m.getId()));
            return dto;
        }).toList();
    }

    /**
     * bkz. PROGRESS madde 139 - eski "Stok Hareket Logu" (`/inventory/reports/audit-trail`,
     * artık silindi) ekranındaki "Bakiye" kolonu Stok Hareketleri'ne taşındı. Ürün bazında
     * kronolojik (tarih, id) sırada biriken (giriş - çıkış) bakiye hesaplanır
     * ({@link com.serp.service.InventoryAnalyticsService#auditTrail} ile AYNI algoritma).
     */
    private Map<Long, BigDecimal> runningBalancesByMovementId(List<StockMovement> all) {
        Map<Long, BigDecimal> result = new HashMap<>();
        Map<Long, List<StockMovement>> byProduct = all.stream()
                .filter(m -> m.getProductId() != null)
                .collect(Collectors.groupingBy(StockMovement::getProductId));
        for (List<StockMovement> sameProduct : byProduct.values()) {
            List<StockMovement> sorted = sameProduct.stream()
                    .sorted(Comparator.comparing(StockMovement::getMovementDate, Comparator.nullsFirst(Comparator.naturalOrder()))
                            .thenComparing(StockMovement::getId))
                    .toList();
            BigDecimal balance = BigDecimal.ZERO;
            for (StockMovement m : sorted) {
                balance = balance.add(nz(m.getQuantityIn())).subtract(nz(m.getQuantityOut()));
                result.put(m.getId(), balance);
            }
        }
        return result;
    }

    private static BigDecimal nz(BigDecimal v) {
        return v == null ? BigDecimal.ZERO : v;
    }

    /**
     * bkz. PROGRESS madde 131 (test.md GAP-07 / LOGIC-19) - DEPO-BAZLI stok bakiyeleri.
     * {@code productId} verilirse o ürünün depo kırılımı, verilmezse tüm satırlar.
     */
    @GetMapping("/warehouse-balances")
    public List<java.util.Map<String, Object>> warehouseBalances(
            @RequestParam(required = false) Long productId) {
        Long companyId = CurrentUser.get().companyId();
        // bkz. test.md REG-10 - şirket-kapsamlı repo sorgusu (findAll().filter YERİNE).
        List<com.serp.domain.inventory.WarehouseStock> rows = productId != null
                ? warehouseStockRepository.findByCompanyIdAndProductId(companyId, productId)
                : warehouseStockRepository.findByCompanyId(companyId);
        java.util.Map<Long, String> whNames = new java.util.HashMap<>();
        java.util.Map<Long, String> prNames = new java.util.HashMap<>();
        return rows.stream().map(w -> {
            java.util.Map<String, Object> m = new java.util.LinkedHashMap<>();
            m.put("productId", w.getProductId());
            m.put("productName", prNames.computeIfAbsent(w.getProductId(),
                    id -> productRepository.findById(id).map(com.serp.domain.inventory.Product::getProductName).orElse(null)));
            m.put("warehouseId", w.getWarehouseId());
            m.put("warehouseName", whNames.computeIfAbsent(w.getWarehouseId(),
                    id -> warehouseRepository.findById(id).map(com.serp.domain.inventory.Warehouse::getWarehouseName).orElse(null)));
            m.put("quantity", w.getQuantity());
            m.put("qtyReserved", w.getQtyReserved());
            m.put("availableQuantity", w.getQuantity().subtract(w.getQtyReserved()));
            return m;
        }).toList();
    }

    /** bkz. GÖREV bölüm 3.B.1 - stok miktarı karttan elle değiştirilemez; ilk stok girişi bu uc
     * noktayla (coklu kalemli, tek seferlik) yapılır. Hizmet turu urunler stok tutmadigindan
     * (bkz. bölüm 3.A "Stok sekmesi bypass") bu tur kalemler reddedilir. */
    @PostMapping("/opening")
    @Transactional
    public List<StockMovementDto> createOpening(@RequestBody StockOpeningRequestDto request) {
        Long companyId = CurrentUser.get().companyId();
        List<StockMovement> created = new ArrayList<>();
        for (StockOpeningLineDto line : request.getLines()) {
            Product product = productRepository
                    .findById(line.getProductId())
                    .orElseThrow(() -> new IllegalArgumentException("Ürün bulunamadı: id=" + line.getProductId()));
            if (product.getProductType() != null
                    && productTypeRepository.existsByCompanyIdAndCodeIgnoreCaseAndIsServiceTrueAndIsDeletedFalse(
                            companyId, product.getProductType())) {
                throw new BusinessRuleViolationException(
                        product.getProductName() + " bir Hizmet ürünüdür, stok acilis fisine dahil edilemez.");
            }
            if (line.getWarehouseId() == null) {
                throw new BusinessRuleViolationException(product.getProductName() + " için depo seçilmelidir.");
            }
            if (line.getQuantity() == null || line.getQuantity().signum() <= 0) {
                throw new BusinessRuleViolationException(product.getProductName() + " için miktar sifirdan buyuk olmalıdır.");
            }
            created.add(stockMovementService.recordIn(
                    companyId,
                    line.getProductId(),
                    line.getWarehouseId(),
                    StockMovementType.ACILIS,
                    null,
                    line.getQuantity(),
                    line.getUnitCost()));
        }
        return created.stream().map(m -> toDto(m, null)).toList();
    }

    private StockMovementDto toDto(StockMovement movement, BigDecimal runningBalance) {
        StockMovementDto dto = new StockMovementDto();
        dto.setId(movement.getId());
        dto.setProductId(movement.getProductId());
        dto.setWarehouseId(movement.getWarehouseId());
        dto.setMovementType(movement.getMovementType() == null ? null : movement.getMovementType().name());
        dto.setSourceDocumentId(movement.getSourceDocumentId());
        dto.setQuantityIn(movement.getQuantityIn());
        dto.setQuantityOut(movement.getQuantityOut());
        dto.setUnitCost(movement.getUnitCost());
        dto.setMovementDate(movement.getMovementDate());
        dto.setRunningBalance(runningBalance);

        Product product = movement.getProductId() == null ? null : productRepository.findById(movement.getProductId()).orElse(null);
        if (product != null) {
            dto.setProductStockCode(product.getStockCode());
            dto.setProductName(product.getProductName());
            dto.setUnit(product.getUnit());
        }
        Warehouse warehouse = movement.getWarehouseId() == null ? null : warehouseRepository.findById(movement.getWarehouseId()).orElse(null);
        if (warehouse != null) {
            dto.setWarehouseName(warehouse.getWarehouseName());
        }
        resolveRelatedDocument(dto, movement);
        return dto;
    }

    /** bkz. "KONSOLİDE HAREKET MODÜLLERİ REFACTORING" master prompt bölüm 2.C - "İlgili Belge No"
     * / "Kaynak-Hedef Depo-Cari" kolonları. `StockMovementType` ailesine göre `sourceDocumentId`
     * hangi tabloya işaret ettiğini belirler (bkz. StockMovement*Service sınıflarının kendi
     * `recordIn`/`recordOut` çağrıları - PROGRESS.md madde 89'da tek tek belgelendi). FATURA_IPTAL
     * hem Satış hem Satın Alma faturasından tetiklenebildiğinden (aynı enum değeri, PROGRESS.md
     * madde 87'nin "yeni enum icat etme" kararıyla TUTARLI) iki tablo da sırayla denenir - kesin
     * ayrım GEREKMEZ, id çakışması pratikte ihmal edilebilir (salt görüntüleme alanı, iş kuralı
     * DEĞİL). ACILIS/MANUEL/TRANSFER/ARAC_* için çözümleme yapılmaz (bkz. PROGRESS.md madde 89 -
     * bu türlerin sourceDocumentId'si ya null ya da numaralı bir evrak tablosuna işaret etmiyor). */
    private void resolveRelatedDocument(StockMovementDto dto, StockMovement movement) {
        StockMovementType type = movement.getMovementType();
        Long sourceId = movement.getSourceDocumentId();
        if (type == null || sourceId == null) return;
        switch (type) {
            case FATURA_GIRIS -> {
                PurchaseInvoice pi = purchaseInvoiceRepository.findById(sourceId).orElse(null);
                if (pi != null) {
                    dto.setRelatedDocumentNumber(pi.getInvoiceNumber());
                    dto.setPartyName(supplierName(pi.getSupplierId()));
                }
            }
            case FATURA_CIKIS -> {
                Invoice inv = invoiceRepository.findById(sourceId).orElse(null);
                if (inv != null) {
                    dto.setRelatedDocumentNumber(inv.getInvoiceNumber());
                    dto.setPartyName(customerName(inv.getCustomerId()));
                }
            }
            case FATURA_IPTAL -> {
                Invoice inv = invoiceRepository.findById(sourceId).orElse(null);
                if (inv != null) {
                    dto.setRelatedDocumentNumber(inv.getInvoiceNumber());
                    dto.setPartyName(customerName(inv.getCustomerId()));
                    return;
                }
                PurchaseInvoice pi = purchaseInvoiceRepository.findById(sourceId).orElse(null);
                if (pi != null) {
                    dto.setRelatedDocumentNumber(pi.getInvoiceNumber());
                    dto.setPartyName(supplierName(pi.getSupplierId()));
                }
            }
            case IRSALIYE_GIRIS, IRSALIYE_CIKIS, IRSALIYE_IPTAL, IRSALIYE_RED_KARANTINA, KISMI_KABUL_KARANTINA -> {
                DeliveryNote dn = deliveryNoteRepository.findById(sourceId).orElse(null);
                if (dn != null) {
                    dto.setRelatedDocumentNumber(dn.getDeliveryNoteNumber());
                    dto.setPartyName(partyName(dn.getPartyType(), dn.getPartyId()));
                }
            }
            case IADE_GIRIS, IADE_CIKIS -> {
                CreditNote cn = creditNoteRepository.findById(sourceId).orElse(null);
                if (cn != null) {
                    dto.setRelatedDocumentNumber(cn.getCreditNoteNumber());
                    dto.setPartyName(partyName(cn.getPartyType(), cn.getPartyId()));
                }
            }
            case SAYIM -> {
                StockCounting counting = stockCountingRepository.findById(sourceId).orElse(null);
                if (counting != null) {
                    dto.setRelatedDocumentNumber(counting.getCountingNumber());
                }
            }
            case POS_CIKIS, POS_IPTAL -> {
                // bkz. "POS TERMİNALİ, SICAK SATIŞ FİŞLERİ VE GÜN SONU (Z-RAPORU) MİMARİSİ"
                // master prompt.
                PosReceipt receipt = posReceiptRepository.findById(sourceId).orElse(null);
                if (receipt != null) {
                    dto.setRelatedDocumentNumber(receipt.getReceiptNumber());
                    dto.setPartyName(customerName(receipt.getCustomerId()));
                }
            }
            default -> {
                // ACILIS/MANUEL/TRANSFER/ARAC_* - bkz. yukaridaki sinif yorumu, kasitli olarak
                // cozumlenmez.
            }
        }
    }

    private String customerName(Long customerId) {
        if (customerId == null) return null;
        return customerRepository.findById(customerId).map(Customer::getCompanyName).orElse(null);
    }

    private String supplierName(Long supplierId) {
        if (supplierId == null) return null;
        return supplierRepository.findById(supplierId).map(Supplier::getCompanyName).orElse(null);
    }

    private String partyName(PartyType partyType, Long partyId) {
        if (partyId == null) return null;
        if (partyType == PartyType.SUPPLIER) return supplierName(partyId);
        return customerName(partyId);
    }
}
