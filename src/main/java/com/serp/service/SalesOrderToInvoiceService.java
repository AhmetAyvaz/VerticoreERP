package com.serp.service;

import com.serp.domain.common.DocumentSource;
import com.serp.domain.inventory.Product;
import com.serp.domain.order.SalesOrder;
import com.serp.domain.order.SalesOrderInvoice;
import com.serp.domain.order.SalesOrderItem;
import com.serp.domain.order.SalesOrderStatus;
import com.serp.domain.parameter.NumeratorObjectType;
import com.serp.domain.sales.Invoice;
import com.serp.domain.sales.InvoiceItem;
import com.serp.domain.sales.PaymentType;
import com.serp.repository.InvoiceRepository;
import com.serp.repository.ProductRepository;
import com.serp.repository.SalesOrderInvoiceRepository;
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
 * bkz. PROGRESS madde 116 bölüm 13/15/21 - Onaylı Satış Siparişi → Fatura TASLAĞI (doğrudan,
 * irsaliyesiz). Stok hareketi BURADA YAPILMAZ - yalnızca ilgili Fatura ONAYLANDIĞINDA (mevcut
 * {@link SalesInvoiceService#approve} irsaliyesiz kalem stok düşümü + {@link
 * OrderFulfillmentService}) {@code current_stock} ve {@code qty_reserved} tüketilir.
 * {@code DeliveryNoteToInvoiceService} deseni izlenir (Invoice doğrudan inşa edilir).
 */
@Service
public class SalesOrderToInvoiceService {

    private final SalesOrderService salesOrderService;
    private final InvoiceRepository invoiceRepository;
    private final ProductRepository productRepository;
    private final DocumentNumberGenerator documentNumberGenerator;
    private final SalesOrderInvoiceRepository orderInvoiceRepository;
    private final SalesRuleValidationService salesRuleValidationService;
    private final OrderReferenceValidator orderReferenceValidator;
    /** bkz. test.md WARNING-2 - siparişten dönüşen faturaya SEPET (BASKET) kampanyasını uygula. */
    private final com.serp.service.pricing.CampaignEngine campaignEngine;
    private final FieldDefinitionValidationService fieldDefinitionValidationService;
    private final com.serp.repository.CustomerRepository customerRepository;

    public SalesOrderToInvoiceService(
            SalesOrderService salesOrderService,
            InvoiceRepository invoiceRepository,
            ProductRepository productRepository,
            DocumentNumberGenerator documentNumberGenerator,
            SalesOrderInvoiceRepository orderInvoiceRepository,
            SalesRuleValidationService salesRuleValidationService,
            OrderReferenceValidator orderReferenceValidator,
            com.serp.service.pricing.CampaignEngine campaignEngine,
            FieldDefinitionValidationService fieldDefinitionValidationService,
            com.serp.repository.CustomerRepository customerRepository) {
        this.customerRepository = customerRepository;
        this.salesOrderService = salesOrderService;
        this.invoiceRepository = invoiceRepository;
        this.productRepository = productRepository;
        this.documentNumberGenerator = documentNumberGenerator;
        this.orderInvoiceRepository = orderInvoiceRepository;
        this.salesRuleValidationService = salesRuleValidationService;
        this.orderReferenceValidator = orderReferenceValidator;
        this.campaignEngine = campaignEngine;
        this.fieldDefinitionValidationService = fieldDefinitionValidationService;
    }

    /** bkz. test.md WARNING-2 - siparişten/çoklu-siparişten dönüşen faturada, belge-geneli net
     * matrahı eşiği geçen aktif SEPET kampanyası KDV gruplarına orantılı uygulanır ve fatura
     * başlığına yazılır ("Sepet Kampanya İndirimi" satırı). Satır-bazlı (ürün/kategori) kampanyalar
     * bu dönüşüm yolunda BİLİNÇLİ olarak uygulanmaz - sipariş satır fiyatları pazarlıkla
     * dondurulmuştur; kullanıcı taslak faturada "Fiyatlandır"a basarak satır kampanyalarını da
     * çözebilir (madde 143 "önce Fatura" kapsam kararı). */
    private BigDecimal[] applyBasketCampaign(Long companyId, Invoice invoice,
            java.util.LinkedHashMap<BigDecimal, BigDecimal> netByVatRate,
            java.util.LinkedHashMap<BigDecimal, BigDecimal> vatByVatRate, BigDecimal net, BigDecimal vat) {
        invoice.setBasketCampaignId(null);
        invoice.setBasketCampaignDiscountAmount(BigDecimal.ZERO);
        var opt = campaignEngine.resolveBasketCampaign(companyId, invoice.getCustomerId(), netByVatRate);
        if (opt.isEmpty()) {
            return new BigDecimal[]{net, vat};
        }
        var basket = opt.get();
        BigDecimal totalDisc = BigDecimal.ZERO;
        for (var e : basket.discountByVatRate().entrySet()) {
            BigDecimal bNet = netByVatRate.getOrDefault(e.getKey(), BigDecimal.ZERO);
            BigDecimal bVat = vatByVatRate.getOrDefault(e.getKey(), BigDecimal.ZERO);
            BigDecimal share = e.getValue();
            if (share == null || share.signum() <= 0 || bNet.signum() <= 0) {
                continue;
            }
            BigDecimal vatShare = bVat.multiply(share).divide(bNet, 2, java.math.RoundingMode.HALF_UP);
            net = net.subtract(share);
            vat = vat.subtract(vatShare);
            totalDisc = totalDisc.add(share);
        }
        if (totalDisc.signum() > 0) {
            invoice.setBasketCampaignId(basket.campaignId());
            invoice.setBasketCampaignDiscountAmount(totalDisc);
        }
        return new BigDecimal[]{net, vat};
    }

    /**
     * bkz. PROGRESS madde 131 (test.md LOGIC-04 / LOGIC-09 / CODE-11) - dönüşümle üretilen fatura
     * da doğrudan fatura girişindeki (SalesInvoiceController) AYNI doğrulamalardan geçer:
     * Fatura Tipi SATIS, Senaryo carinin e-Fatura mükellefiyetinden ({@link InvoiceProfiles}) doldurulur - kullanıcı taslakta değiştirebilir; vade politikası
     * (SALES_INV_OVERDUE_POLICY) ve şirketin KDV Oranları tablosu uygulanır.
     */
    private void applyInvoiceDefaultsAndValidate(Long companyId, Invoice invoice) {
        if (invoice.getInvoiceType() == null || invoice.getInvoiceType().isBlank()) {
            invoice.setInvoiceType("SATIS");
        }
        if (invoice.getInvoiceProfile() == null || invoice.getInvoiceProfile().isBlank()) {
            invoice.setInvoiceProfile(InvoiceProfiles.forParty(customerRepository.findById(invoice.getCustomerId())
                    .map(com.serp.domain.sales.Customer::getIsEfaturaUser).orElse(false)));
        }
        orderReferenceValidator.requireExplicitAllowedVatRates(
                companyId, invoice.getItems().stream().map(com.serp.domain.sales.InvoiceItem::getVatRate).toList());
        salesRuleValidationService.validateOverduePolicy(companyId, invoice.getCustomerId());
        // bkz. canlı bulgu (kullanıcı) - SalesOrderToDeliveryNoteService#validateFields ile AYNI
        // gerekçe: "Dönüştür" ile "Belge Çağır" (SalesInvoiceController#create) TEK doğrulama
        // kaynağını (field_definitions) paylaşmalı.
        // bkz. test.md STK-01 - warehouse_id V210 ile zorunlu hale geldi; bu haritaya
        // eklenmezse anahtar hiç yokmuş gibi (boş) davranılıp invoice'ta GERÇEKTEN dolu olsa
        // bile reddedilirdi.
        fieldDefinitionValidationService.validateCreate(companyId, "sales.invoices.form", java.util.Map.of(
                "customer_id", invoice.getCustomerId() == null ? "" : invoice.getCustomerId(),
                "invoice_profile", invoice.getInvoiceProfile() == null ? "" : invoice.getInvoiceProfile(),
                "invoice_type", invoice.getInvoiceType() == null ? "" : invoice.getInvoiceType(),
                "warehouse_id", invoice.getWarehouseId() == null ? "" : invoice.getWarehouseId()));
    }

    @Transactional
    public Invoice convert(Long companyId, Long userId, Long orderId, OrderConversionRequest request) {
        SalesOrder order = salesOrderService.get(companyId, orderId);
        if (order.getStatus() != SalesOrderStatus.APPROVED
                && order.getStatus() != SalesOrderStatus.PARTIALLY_FULFILLED) {
            throw new BusinessRuleViolationException(
                    "Yalnızca ONAYLI (veya kısmen karşılanmış) sipariş faturaya dönüştürülebilir (mevcut: "
                            + order.getStatus() + ").");
        }

        Map<Long, BigDecimal> requested = requestedQuantities(request);

        Invoice invoice = new Invoice();
        invoice.setCompanyId(companyId);
        invoice.setInvoiceNumber(documentNumberGenerator.generate(
                companyId, NumeratorObjectType.SALES_INVOICE, "SALES_INV_NUMBERING_FORMAT", "FAT", "SALES_INVOICE"));
        invoice.setCustomerId(order.getCustomerId());
        invoice.setWarehouseId(order.getWarehouseId());
        invoice.setInvoiceDate(request != null && request.getDocumentDate() != null
                ? request.getDocumentDate()
                : LocalDate.now());
        invoice.setPaymentType(
                "CASH".equalsIgnoreCase(order.getPaymentType()) ? PaymentType.CASH : PaymentType.CREDIT);
        invoice.setSource(DocumentSource.STANDARD);
        invoice.setCurrency(order.getCurrency() == null ? "TRY" : order.getCurrency());
        invoice.setOrderNumber(order.getOrderNumber());
        invoice.setCreatedBy(userId);
        invoice.setCreatedAt(LocalDateTime.now());

        BigDecimal net = BigDecimal.ZERO;
        BigDecimal vat = BigDecimal.ZERO;
        java.util.LinkedHashMap<BigDecimal, BigDecimal> netByVatRate = new java.util.LinkedHashMap<>();
        java.util.LinkedHashMap<BigDecimal, BigDecimal> vatByVatRate = new java.util.LinkedHashMap<>();
        boolean anyLine = false;
        for (SalesOrderItem oi : order.getItems()) {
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
            LineTotals t = PricingCalculator.computeLine(
                    qty, oi.getUnitPrice(), oi.getDiscountRate(), oi.getDiscount2(), oi.getDiscount3(), null,
                    oi.getDiscountAmount(), oi.getVatRate(), BigDecimal.ONE);
            InvoiceItem line = new InvoiceItem();
            line.setProductId(oi.getProductId());
            line.setQuantity(qty);
            line.setUnitPrice(oi.getUnitPrice());
            line.setUnitCost(oi.getProductId() == null
                    ? null
                    : productRepository.findById(oi.getProductId()).map(Product::getPurchasePrice).orElse(null));
            line.setDiscount1(oi.getDiscountRate());
            line.setDiscount2(oi.getDiscount2());
            line.setDiscountAmount(oi.getDiscountAmount());
            line.setVatRate(oi.getVatRate());
            line.setUnitMultiplier(BigDecimal.ONE);
            line.setLineTotal(t.grand());
            line.setSourceOrderItemId(oi.getId());
            copyIntegrity(oi, line);
            line.setInvoice(invoice);
            invoice.getItems().add(line);
            net = net.add(t.net());
            vat = vat.add(t.vat());
            BigDecimal vr = oi.getVatRate() == null ? BigDecimal.ZERO : oi.getVatRate();
            netByVatRate.merge(vr, t.net(), BigDecimal::add);
            vatByVatRate.merge(vr, t.vat(), BigDecimal::add);
            anyLine = true;
        }
        if (!anyLine) {
            throw new BusinessRuleViolationException("Faturalanacak kalan kalem yok.");
        }
        BigDecimal[] adj = applyBasketCampaign(companyId, invoice, netByVatRate, vatByVatRate, net, vat);
        net = adj[0];
        vat = adj[1];
        invoice.setNetTotal(net);
        invoice.setVatTotal(vat);
        invoice.setGrandTotal(net.add(vat));

        salesRuleValidationService.validateRiskLimit(companyId, invoice.getCustomerId(), invoice.getGrandTotal());
        applyInvoiceDefaultsAndValidate(companyId, invoice);
        Invoice saved = invoiceRepository.save(invoice);
        orderInvoiceRepository.save(new SalesOrderInvoice(order.getId(), saved.getId()));
        return saved;
    }

    /**
     * bkz. PROGRESS madde 123 bölüm 1 - Sipariş Listesi "Toplu İşlemler > Tek Faturada Birleştir".
     * Aynı cari + aynı depoya ait, ONAYLI (veya kısmen karşılanmış) birden çok siparişin
     * faturalanmamış kalan kalemlerini TEK bir Fatura TASLAĞInda toplar; her sipariş için
     * {@link SalesOrderInvoice} join satırı kurulur (belge zinciri). {@link #convert} ile aynı
     * kural: stok/fulfillment yalnızca fatura ONAYLANDIĞINDA işler.
     */
    @Transactional
    public Invoice convertMany(Long companyId, Long userId, java.util.List<Long> orderIds, LocalDate invoiceDate) {
        return convertMany(companyId, userId, orderIds, invoiceDate, java.util.Map.of());
    }

    /**
     * bkz. PROGRESS madde 155 FAZ 3 ("Belge Çağır") - çoklu sipariş + kalem-bazlı miktarla tek
     * faturada birleştirme. {@code lineQuantities} (sipariş kalemi id → aktarılacak miktar) boşsa
     * her kalemin TÜM kalan miktarı faturalanır; doluysa yalnızca haritadaki kalemler ve miktarlar
     * (kalan miktarı AŞAMAZ).
     */
    @Transactional
    public Invoice convertMany(Long companyId, Long userId, java.util.List<Long> orderIds, LocalDate invoiceDate,
            java.util.Map<Long, BigDecimal> lineQuantities) {
        if (orderIds == null || orderIds.isEmpty()) {
            throw new BusinessRuleViolationException("Birleştirilecek en az bir sipariş seçiniz.");
        }
        java.util.Map<Long, BigDecimal> lineQty = lineQuantities == null ? java.util.Map.of() : lineQuantities;
        java.util.List<SalesOrder> orders =
                orderIds.stream().distinct().map(oid -> salesOrderService.get(companyId, oid)).toList();
        for (SalesOrder o : orders) {
            if (o.getStatus() != SalesOrderStatus.APPROVED && o.getStatus() != SalesOrderStatus.PARTIALLY_FULFILLED) {
                throw new BusinessRuleViolationException(
                        "Yalnızca ONAYLI (veya kısmen karşılanmış) siparişler faturada birleştirilebilir ("
                                + o.getOrderNumber() + ": " + o.getStatus() + ").");
            }
        }
        if (orders.stream().map(SalesOrder::getCustomerId).distinct().count() > 1) {
            throw new BusinessRuleViolationException(
                    "Farklı carilere ait siparişler tek bir irsaliye veya faturada birleştirilemez!");
        }
        if (orders.stream().map(SalesOrder::getWarehouseId).distinct().count() > 1) {
            throw new BusinessRuleViolationException(
                    "Farklı depolara ait siparişler tek bir faturada birleştirilemez!");
        }
        // bkz. PROGRESS madde 206 - canlı bulgu (bug-hunting fork'u, 35. tur): madde 203/204/205'in
        // kapattığı bug sınıfının dördüncü örneği - farklı para birimindeki siparişler TEK bir
        // faturada birleştirilebiliyordu; fatura yalnızca İLK siparişin currency'sini alır, ama
        // her siparişin KENDİ ham (dönüştürülmemiş) unitPrice'ı satıra kopyalanırdı - "USD" etiketli
        // bir faturada TRY tutarları (veya tam tersi) karışırdı. Cari/depo tutarlılık kontrolüyle
        // AYNI gerekçe/desen.
        if (orders.stream().map(o -> o.getCurrency() == null ? "TRY" : o.getCurrency()).distinct().count() > 1) {
            throw new BusinessRuleViolationException(
                    "Farklı para birimindeki siparişler tek bir faturada birleştirilemez!");
        }

        SalesOrder first = orders.get(0);
        Invoice invoice = new Invoice();
        invoice.setCompanyId(companyId);
        invoice.setInvoiceNumber(documentNumberGenerator.generate(
                companyId, NumeratorObjectType.SALES_INVOICE, "SALES_INV_NUMBERING_FORMAT", "FAT", "SALES_INVOICE"));
        invoice.setCustomerId(first.getCustomerId());
        invoice.setWarehouseId(first.getWarehouseId());
        invoice.setInvoiceDate(invoiceDate != null ? invoiceDate : LocalDate.now());
        invoice.setPaymentType(
                "CASH".equalsIgnoreCase(first.getPaymentType()) ? PaymentType.CASH : PaymentType.CREDIT);
        invoice.setSource(DocumentSource.STANDARD);
        invoice.setCurrency(first.getCurrency() == null ? "TRY" : first.getCurrency());
        invoice.setOrderNumber(orders.stream()
                .map(SalesOrder::getOrderNumber)
                .filter(java.util.Objects::nonNull)
                .collect(java.util.stream.Collectors.joining(", ")));
        invoice.setCreatedBy(userId);
        invoice.setCreatedAt(LocalDateTime.now());

        BigDecimal net = BigDecimal.ZERO;
        BigDecimal vat = BigDecimal.ZERO;
        java.util.LinkedHashMap<BigDecimal, BigDecimal> netByVatRate = new java.util.LinkedHashMap<>();
        java.util.LinkedHashMap<BigDecimal, BigDecimal> vatByVatRate = new java.util.LinkedHashMap<>();
        boolean anyLine = false;
        for (SalesOrder order : orders) {
            for (SalesOrderItem oi : order.getItems()) {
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
                LineTotals t = PricingCalculator.computeLine(
                        qty, oi.getUnitPrice(), oi.getDiscountRate(), oi.getDiscount2(), oi.getDiscount3(), null,
                        oi.getDiscountAmount(), oi.getVatRate(), BigDecimal.ONE);
                InvoiceItem line = new InvoiceItem();
                line.setProductId(oi.getProductId());
                line.setQuantity(qty);
                line.setUnitPrice(oi.getUnitPrice());
                line.setUnitCost(oi.getProductId() == null
                        ? null
                        : productRepository.findById(oi.getProductId()).map(Product::getPurchasePrice).orElse(null));
                line.setDiscount1(oi.getDiscountRate());
                line.setDiscount2(oi.getDiscount2());
                line.setDiscountAmount(oi.getDiscountAmount());
                line.setVatRate(oi.getVatRate());
                line.setUnitMultiplier(BigDecimal.ONE);
                line.setLineTotal(t.grand());
                line.setSourceOrderItemId(oi.getId());
                copyIntegrity(oi, line);
            copyIntegrity(oi, line);
                line.setInvoice(invoice);
                invoice.getItems().add(line);
                net = net.add(t.net());
                vat = vat.add(t.vat());
                BigDecimal vr = oi.getVatRate() == null ? BigDecimal.ZERO : oi.getVatRate();
                netByVatRate.merge(vr, t.net(), BigDecimal::add);
                vatByVatRate.merge(vr, t.vat(), BigDecimal::add);
                anyLine = true;
            }
        }
        if (!anyLine) {
            throw new BusinessRuleViolationException("Faturalanacak kalan kalem yok (siparişler tamamen faturalanmış).");
        }
        BigDecimal[] adj = applyBasketCampaign(companyId, invoice, netByVatRate, vatByVatRate, net, vat);
        net = adj[0];
        vat = adj[1];
        invoice.setNetTotal(net);
        invoice.setVatTotal(vat);
        invoice.setGrandTotal(net.add(vat));

        salesRuleValidationService.validateRiskLimit(companyId, invoice.getCustomerId(), invoice.getGrandTotal());
        applyInvoiceDefaultsAndValidate(companyId, invoice);
        Invoice saved = invoiceRepository.save(invoice);
        for (SalesOrder order : orders) {
            orderInvoiceRepository.save(new SalesOrderInvoice(order.getId(), saved.getId()));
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

    /**
     * bkz. PROGRESS madde 129 BUG-3 - DOĞRUDAN (irsaliyesiz) sipariş→fatura akışında bir kalemin
     * faturalanabilir kalanı {@code quantity - max(dispatched_quantity, invoiced_quantity)}'dir:
     * <ul>
     *   <li>{@code invoiced_quantity} → zaten faturalanmış kısım tekrar faturalanamaz;</li>
     *   <li>{@code dispatched_quantity} → İrsaliye ile sevk edilmiş ama henüz faturalanmamış kısım
     *       bu YOLDAN faturalanamaz (İrsaliye → Fatura akışıyla, {@link DeliveryNoteToInvoiceService},
     *       kesilmelidir) - aksi halde {@link SalesInvoiceService#approve} stoğu İKİNCİ KEZ düşürürdü.</li>
     * </ul>
     * Normal doğrudan akışta ikisi de 0 → kalan = {@code quantity} (eski davranışla aynı).
     */
    /** bkz. PROGRESS madde 155 FAZ 4 (DATA INTEGRITY) - sipariş→fatura dönüşümünde iskonto3 /
     * lot / seri / SKT / satır notu / fiyat kaynağı BİREBİR taşınır (disc1/2 zaten kopyalanıyordu). */
    static void copyIntegrity(SalesOrderItem src, com.serp.domain.sales.InvoiceItem dst) {
        dst.setDiscount3(src.getDiscount3());
        dst.setLotNo(src.getLotNo());
        dst.setSerialNo(src.getSerialNo());
        dst.setExpiryDate(src.getExpiryDate());
        dst.setLineNote(src.getLineNote());
        if (dst.getPriceSourceType() == null) {
            dst.setPriceSourceType(src.getPriceSource());
        }
    }

    static BigDecimal directInvoiceRemaining(SalesOrderItem oi) {
        // bkz. PROGRESS madde 155 FAZ 1 - kısa-kapatılan kalem doğrudan faturalanamaz.
        if (oi.isShortClosed()) {
            return BigDecimal.ZERO;
        }
        BigDecimal consumed = nz(oi.getDispatchedQuantity()).max(nz(oi.getInvoicedQuantity()));
        BigDecimal r = nz(oi.getQuantity()).subtract(consumed);
        return r.signum() < 0 ? BigDecimal.ZERO : r;
    }

    private static String strip(BigDecimal v) {
        return nz(v).stripTrailingZeros().toPlainString();
    }
}
