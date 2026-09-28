package com.serp.service;

import com.serp.domain.order.PurchaseOrder;
import com.serp.domain.order.PurchaseOrderInvoice;
import com.serp.domain.order.PurchaseOrderItem;
import com.serp.domain.order.PurchaseOrderStatus;
import com.serp.domain.parameter.NumeratorObjectType;
import com.serp.domain.purchase.PurchaseInvoice;
import com.serp.domain.purchase.PurchaseInvoiceItem;
import com.serp.repository.PurchaseInvoiceRepository;
import com.serp.repository.PurchaseOrderInvoiceRepository;
import com.serp.service.PricingCalculator.LineTotals;
import com.serp.web.dto.OrderConversionRequest;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. PROGRESS madde 116 bölüm 13/21 - Onaylı Satın Alma Siparişi → Satın Alma Faturası
 * TASLAĞI (doğrudan). Stok BURADA hareket etmez - ilgili Fatura ONAYLANDIĞINDA (mevcut {@link
 * PurchaseInvoiceService#approve} irsaliyesiz {@code FATURA_GIRIS} + {@link
 * OrderFulfillmentService}) {@code current_stock} artar, {@code qty_on_way} azalır.
 */
@Service
public class PurchaseOrderToInvoiceService {

    private final PurchaseOrderService purchaseOrderService;
    private final PurchaseInvoiceRepository purchaseInvoiceRepository;
    private final PurchaseInvoiceService purchaseInvoiceService;
    private final DocumentNumberGenerator documentNumberGenerator;
    private final PurchaseOrderInvoiceRepository orderInvoiceRepository;
    private final FieldDefinitionValidationService fieldDefinitionValidationService;
    private final com.serp.repository.SupplierRepository supplierRepository;

    public PurchaseOrderToInvoiceService(
            PurchaseOrderService purchaseOrderService,
            PurchaseInvoiceRepository purchaseInvoiceRepository,
            PurchaseInvoiceService purchaseInvoiceService,
            DocumentNumberGenerator documentNumberGenerator,
            PurchaseOrderInvoiceRepository orderInvoiceRepository,
            FieldDefinitionValidationService fieldDefinitionValidationService,
            com.serp.repository.SupplierRepository supplierRepository) {
        this.supplierRepository = supplierRepository;
        this.purchaseOrderService = purchaseOrderService;
        this.purchaseInvoiceRepository = purchaseInvoiceRepository;
        this.purchaseInvoiceService = purchaseInvoiceService;
        this.documentNumberGenerator = documentNumberGenerator;
        this.orderInvoiceRepository = orderInvoiceRepository;
        this.fieldDefinitionValidationService = fieldDefinitionValidationService;
    }

    /** bkz. SalesOrderToInvoiceService#applyInvoiceDefaultsAndValidate ile AYNI (canlı bulgu) -
     * eskiden bu sınıf invoiceProfile/invoiceType'ı HİÇ doldurmuyordu (satış tarafının aksine
     * varsayılan bile yoktu) - "Dönüştür" ile oluşan taslak, zorunlu bu 2 alan NULL olarak
     * kalıyor, hata ancak GİB'e gönderilmeye çalışılınca (çok daha geç bir aşamada) ortaya çıkıyordu. */
    private void applyInvoiceDefaultsAndValidate(Long companyId, PurchaseInvoice invoice) {
        if (invoice.getInvoiceType() == null || invoice.getInvoiceType().isBlank()) {
            invoice.setInvoiceType("SATIS");
        }
        if (invoice.getInvoiceProfile() == null || invoice.getInvoiceProfile().isBlank()) {
            invoice.setInvoiceProfile(InvoiceProfiles.forParty(supplierRepository.findById(invoice.getSupplierId())
                    .map(com.serp.domain.purchase.Supplier::getIsEfaturaUser).orElse(false)));
        }
        fieldDefinitionValidationService.validateCreate(companyId, "purchases.invoices.form", Map.of(
                "supplier_id", invoice.getSupplierId() == null ? "" : invoice.getSupplierId(),
                "invoice_profile", invoice.getInvoiceProfile() == null ? "" : invoice.getInvoiceProfile(),
                "invoice_type", invoice.getInvoiceType() == null ? "" : invoice.getInvoiceType()));
    }

    @Transactional
    public PurchaseInvoice convert(Long companyId, Long userId, Long orderId, OrderConversionRequest request) {
        PurchaseOrder order = purchaseOrderService.get(companyId, orderId);
        if (order.getStatus() != PurchaseOrderStatus.APPROVED
                && order.getStatus() != PurchaseOrderStatus.PARTIALLY_RECEIVED) {
            throw new BusinessRuleViolationException(
                    "Yalnızca ONAYLI (veya kısmen alınmış) sipariş faturaya dönüştürülebilir (mevcut: "
                            + order.getStatus() + ").");
        }

        Map<Long, BigDecimal> requested = requestedQuantities(request);

        PurchaseInvoice invoice = new PurchaseInvoice();
        invoice.setCompanyId(companyId);
        invoice.setInvoiceNumber(documentNumberGenerator.generate(
                companyId, NumeratorObjectType.PURCHASE_INVOICE, null, "ALS", "PURCHASE_INVOICE"));
        invoice.setSupplierId(order.getSupplierId());
        invoice.setWarehouseId(order.getWarehouseId());
        invoice.setInvoiceDate(request != null && request.getDocumentDate() != null
                ? request.getDocumentDate()
                : LocalDate.now());
        invoice.setCurrency(order.getCurrency() == null ? "TRY" : order.getCurrency());
        invoice.setOrderNumber(order.getOrderNumber());
        invoice.setCreatedBy(userId);
        invoice.setCreatedAt(LocalDateTime.now());

        BigDecimal net = BigDecimal.ZERO;
        BigDecimal vat = BigDecimal.ZERO;
        boolean anyLine = false;
        for (PurchaseOrderItem oi : order.getItems()) {
            BigDecimal remaining = directInvoiceRemaining(oi);
            if (remaining.signum() <= 0) {
                continue;
            }
            BigDecimal qty = requested.isEmpty() ? remaining : requested.getOrDefault(oi.getId(), BigDecimal.ZERO);
            if (qty.signum() <= 0) {
                continue;
            }
            if (qty.compareTo(remaining) > 0) {
                throw new BusinessRuleViolationException(
                        "Fatura miktarı kalan sipariş miktarını aşamaz. Kalan: " + strip(remaining)
                                + ", Talep: " + strip(qty) + " (kalem #" + oi.getId() + ").");
            }
            // bkz. test.md ALS-01 (madde 242 FAZ 4) - eskiden yalnızca discountRate (1. kademe)
            // geçiliyordu, discount2/discount3/discountAmount SESSİZCE yok sayılıyordu; ayrıca
            // hesaba katılan iskonto oranları YENİ PurchaseInvoiceItem'a hiç YAZILMIYORDU - bu
            // fatura ilk oluştuğunda toplam doğru olsa bile, taslak formda açılıp tekrar
            // kaydedildiğinde (PUT, discount alanı olmayan eski DTO ile) iskonto sessizce kaybolurdu.
            LineTotals t = PricingCalculator.computeLine(
                    qty, oi.getUnitPrice(), oi.getDiscountRate(), oi.getDiscount2(), oi.getDiscount3(), null,
                    oi.getDiscountAmount(), oi.getVatRate(), BigDecimal.ONE);
            PurchaseInvoiceItem line = new PurchaseInvoiceItem();
            line.setProductId(oi.getProductId());
            line.setQuantity(qty);
            line.setUnitPrice(oi.getUnitPrice());
            line.setVatRate(oi.getVatRate());
            line.setDiscount1(oi.getDiscountRate());
            line.setDiscount2(oi.getDiscount2());
            line.setDiscount3(oi.getDiscount3());
            line.setDiscountAmount(oi.getDiscountAmount());
            line.setUnitMultiplier(BigDecimal.ONE);
            line.setLineTotal(t.grand());
            line.setSourceOrderItemId(oi.getId());
            line.setPurchaseInvoice(invoice);
            invoice.getItems().add(line);
            net = net.add(t.net());
            vat = vat.add(t.vat());
            anyLine = true;
        }
        if (!anyLine) {
            throw new BusinessRuleViolationException("Faturalanacak kalan kalem yok.");
        }
        invoice.setNetTotal(net);
        invoice.setVatTotal(vat);
        invoice.setGrandTotal(net.add(vat));

        purchaseInvoiceService.validateDuplicateDocumentNumber(companyId, invoice.getSupplierId(), invoice.getInvoiceNumber(), false);
        applyInvoiceDefaultsAndValidate(companyId, invoice);

        PurchaseInvoice saved = purchaseInvoiceRepository.save(invoice);
        orderInvoiceRepository.save(new PurchaseOrderInvoice(order.getId(), saved.getId()));
        return saved;
    }

    /** bkz. PROGRESS madde 123 bölüm 1 - Satın Alma Sipariş Listesi "Toplu İşlemler > Tek Faturada
     * Birleştir". Aynı tedarikçi + aynı depoya ait birden çok ONAYLI siparişin faturalanmamış kalan
     * kalemlerini TEK Satın Alma Faturası TASLAĞInda toplar; her sipariş için join satırı kurulur. */
    @Transactional
    public PurchaseInvoice convertMany(Long companyId, Long userId, java.util.List<Long> orderIds, LocalDate invoiceDate) {
        return convertMany(companyId, userId, orderIds, invoiceDate, Map.of());
    }

    /**
     * bkz. PROGRESS madde 161 FAZ 1 ("Belge Çağır" satın alma paritesi, irsaliyesiz doğrudan
     * fatura) — {@link SalesOrderToInvoiceService#convertMany(Long, Long, java.util.List, LocalDate, Map)}
     * ile simetrik: çoklu sipariş + kalem-bazlı miktarla tek faturada birleştirme.
     * {@code lineQuantities} (sipariş kalemi id → fatura miktarı) boşsa her kalemin TÜM kalan
     * (doğrudan faturalanabilir) miktarı; doluysa yalnızca haritadaki kalemler (kalanı AŞAMAZ).
     */
    @Transactional
    public PurchaseInvoice convertMany(Long companyId, Long userId, java.util.List<Long> orderIds, LocalDate invoiceDate,
            Map<Long, BigDecimal> lineQuantities) {
        if (orderIds == null || orderIds.isEmpty()) {
            throw new BusinessRuleViolationException("Birleştirilecek en az bir sipariş seçiniz.");
        }
        Map<Long, BigDecimal> lineQty = lineQuantities == null ? Map.of() : lineQuantities;
        java.util.List<PurchaseOrder> orders =
                orderIds.stream().distinct().map(oid -> purchaseOrderService.get(companyId, oid)).toList();
        for (PurchaseOrder o : orders) {
            if (o.getStatus() != PurchaseOrderStatus.APPROVED && o.getStatus() != PurchaseOrderStatus.PARTIALLY_RECEIVED) {
                throw new BusinessRuleViolationException(
                        "Yalnızca ONAYLI (veya kısmen alınmış) siparişler faturada birleştirilebilir ("
                                + o.getOrderNumber() + ": " + o.getStatus() + ").");
            }
        }
        if (orders.stream().map(PurchaseOrder::getSupplierId).distinct().count() > 1) {
            throw new BusinessRuleViolationException(
                    "Farklı carilere ait siparişler tek bir irsaliye veya faturada birleştirilemez!");
        }
        if (orders.stream().map(PurchaseOrder::getWarehouseId).distinct().count() > 1) {
            throw new BusinessRuleViolationException(
                    "Farklı depolara ait siparişler tek bir faturada birleştirilemez!");
        }
        // bkz. PROGRESS madde 206 - canlı bulgu (bug-hunting fork'u, 35. tur): madde 203/204/205'in
        // kapattığı bug sınıfının dördüncü örneği - satış tarafındaki AYNI gedik (bkz.
        // SalesOrderToInvoiceService#convertMany yorumu) burada da vardı.
        if (orders.stream().map(o -> o.getCurrency() == null ? "TRY" : o.getCurrency()).distinct().count() > 1) {
            throw new BusinessRuleViolationException(
                    "Farklı para birimindeki siparişler tek bir faturada birleştirilemez!");
        }

        PurchaseOrder first = orders.get(0);
        PurchaseInvoice invoice = new PurchaseInvoice();
        invoice.setCompanyId(companyId);
        invoice.setInvoiceNumber(documentNumberGenerator.generate(
                companyId, NumeratorObjectType.PURCHASE_INVOICE, null, "ALS", "PURCHASE_INVOICE"));
        invoice.setSupplierId(first.getSupplierId());
        invoice.setWarehouseId(first.getWarehouseId());
        invoice.setInvoiceDate(invoiceDate != null ? invoiceDate : LocalDate.now());
        invoice.setCurrency(first.getCurrency() == null ? "TRY" : first.getCurrency());
        invoice.setOrderNumber(orders.stream()
                .map(PurchaseOrder::getOrderNumber)
                .filter(java.util.Objects::nonNull)
                .collect(java.util.stream.Collectors.joining(", ")));
        invoice.setCreatedBy(userId);
        invoice.setCreatedAt(LocalDateTime.now());

        BigDecimal net = BigDecimal.ZERO;
        BigDecimal vat = BigDecimal.ZERO;
        boolean anyLine = false;
        for (PurchaseOrder order : orders) {
            for (PurchaseOrderItem oi : order.getItems()) {
                BigDecimal remaining = directInvoiceRemaining(oi);
                if (remaining.signum() <= 0) {
                    continue;
                }
                BigDecimal qty = lineQty.isEmpty() ? remaining : lineQty.getOrDefault(oi.getId(), BigDecimal.ZERO);
                if (qty.signum() <= 0) {
                    continue;
                }
                if (qty.compareTo(remaining) > 0) {
                    throw new BusinessRuleViolationException(
                            "Fatura miktarı kalan sipariş miktarını aşamaz (kalem #" + oi.getId() + ").");
                }
                // bkz. test.md ALS-01 (madde 242 FAZ 4) - #convert ile AYNI düzeltme.
                LineTotals t = PricingCalculator.computeLine(
                        qty, oi.getUnitPrice(), oi.getDiscountRate(), oi.getDiscount2(), oi.getDiscount3(), null,
                        oi.getDiscountAmount(), oi.getVatRate(), BigDecimal.ONE);
                PurchaseInvoiceItem line = new PurchaseInvoiceItem();
                line.setProductId(oi.getProductId());
                line.setQuantity(qty);
                line.setUnitPrice(oi.getUnitPrice());
                line.setVatRate(oi.getVatRate());
                line.setDiscount1(oi.getDiscountRate());
                line.setDiscount2(oi.getDiscount2());
                line.setDiscount3(oi.getDiscount3());
                line.setDiscountAmount(oi.getDiscountAmount());
                line.setUnitMultiplier(BigDecimal.ONE);
                line.setLineTotal(t.grand());
                line.setSourceOrderItemId(oi.getId());
                line.setPurchaseInvoice(invoice);
                invoice.getItems().add(line);
                net = net.add(t.net());
                vat = vat.add(t.vat());
                anyLine = true;
            }
        }
        if (!anyLine) {
            throw new BusinessRuleViolationException("Faturalanacak kalan kalem yok (siparişler tamamen faturalanmış).");
        }
        invoice.setNetTotal(net);
        invoice.setVatTotal(vat);
        invoice.setGrandTotal(net.add(vat));

        purchaseInvoiceService.validateDuplicateDocumentNumber(companyId, invoice.getSupplierId(), invoice.getInvoiceNumber(), false);
        applyInvoiceDefaultsAndValidate(companyId, invoice);

        PurchaseInvoice saved = purchaseInvoiceRepository.save(invoice);
        for (PurchaseOrder order : orders) {
            orderInvoiceRepository.save(new PurchaseOrderInvoice(order.getId(), saved.getId()));
        }
        return saved;
    }

    private static Map<Long, BigDecimal> requestedQuantities(OrderConversionRequest request) {
        Map<Long, BigDecimal> map = new HashMap<>();
        if (request != null && request.getLines() != null) {
            for (OrderConversionRequest.Line l : request.getLines()) {
                if (l.getOrderItemId() != null && l.getQuantity() != null) {
                    map.merge(l.getOrderItemId(), l.getQuantity(), BigDecimal::add);
                }
            }
        }
        return map;
    }

    private static BigDecimal nz(BigDecimal v) {
        return v == null ? BigDecimal.ZERO : v;
    }

    /** bkz. PROGRESS madde 129 BUG-3 - {@link SalesOrderToInvoiceService#directInvoiceRemaining}
     * ile aynı: doğrudan sipariş→fatura kalanı {@code quantity - max(received, invoiced)}.
     * bkz. madde 161 FAZ 1 - artık {@link PurchaseOrderItem#getRemainingInvoiceQuantity()}'e delege eder. */
    static BigDecimal directInvoiceRemaining(PurchaseOrderItem oi) {
        return oi.getRemainingInvoiceQuantity();
    }

    private static String strip(BigDecimal v) {
        return nz(v).stripTrailingZeros().toPlainString();
    }
}
