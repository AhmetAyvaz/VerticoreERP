package com.serp.service;

import com.serp.domain.common.Direction;
import com.serp.domain.common.PartyType;
import com.serp.domain.deliverynote.DeliveryNote;
import com.serp.domain.deliverynote.DeliveryNoteItem;
import com.serp.domain.order.SalesOrder;
import com.serp.domain.order.SalesOrderItem;
import com.serp.domain.order.SalesOrderStatus;
import com.serp.domain.order.SalesOrderDeliveryNote;
import com.serp.domain.parameter.NumeratorObjectType;
import com.serp.repository.SalesOrderDeliveryNoteRepository;
import com.serp.web.dto.OrderConversionRequest;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. PROGRESS madde 116 bölüm 10/21 - Onaylı Satış Siparişi → İrsaliye TASLAĞI.
 * Stok hareketi BURADA YAPILMAZ; yalnızca ilgili İrsaliye ONAYLANDIĞINDA (mevcut {@link
 * DeliveryNoteService#approve} + {@link OrderFulfillmentService}) {@code current_stock} düşer,
 * {@code qty_reserved} çözülür ve {@code dispatched_quantity} artar.
 *
 * <p>Sipariş miktarından fazla sevkiyat yapılamaz: her kalem için
 * {@code delivery_quantity <= quantity - dispatched_quantity}.
 */
@Service
public class SalesOrderToDeliveryNoteService {

    private static final String SCREEN_KEY = "sales.delivery_notes.form";

    private final SalesOrderService salesOrderService;
    private final DeliveryNoteService deliveryNoteService;
    private final DocumentNumberGenerator documentNumberGenerator;
    private final SalesOrderDeliveryNoteRepository orderDeliveryNoteRepository;
    private final FieldDefinitionValidationService fieldDefinitionValidationService;
    private final ExchangeRateService exchangeRateService;

    public SalesOrderToDeliveryNoteService(
            SalesOrderService salesOrderService,
            DeliveryNoteService deliveryNoteService,
            DocumentNumberGenerator documentNumberGenerator,
            SalesOrderDeliveryNoteRepository orderDeliveryNoteRepository,
            FieldDefinitionValidationService fieldDefinitionValidationService,
            ExchangeRateService exchangeRateService) {
        this.salesOrderService = salesOrderService;
        this.deliveryNoteService = deliveryNoteService;
        this.documentNumberGenerator = documentNumberGenerator;
        this.orderDeliveryNoteRepository = orderDeliveryNoteRepository;
        this.fieldDefinitionValidationService = fieldDefinitionValidationService;
        this.exchangeRateService = exchangeRateService;
    }

    /** bkz. PROGRESS madde 204 - canlı bulgu: madde 203'ün satın alma tarafında kapattığı AYNI
     * bug sınıfının satış tarafındaki muadili - {@code oi.getUnitPrice()} siparişin KENDİ para
     * biriminde tutulur ({@link SalesOrder#getCurrency()}) ama {@code DeliveryNoteItem}'ın hiç
     * currency alanı yok; bu irsaliyeden doğacak Satış Faturası HER ZAMAN TRY kabul edilir
     * ({@code DeliveryNoteToInvoiceService} invoice.currency'yi hiç set etmez, entity varsayılanı
     * "TRY" - {@code SalesOrderToInvoiceService}'in DOĞRUDAN yolu ise `invoice.setCurrency(...)`
     * çağırır, yalnızca bu İrsaliye-aracılı yol eksikti). Dönüşüm KAYNAKTA (SO→İrsaliye dönüşüm
     * anında, sevkiyat TARİHİ baz alınarak) uygulanır - {@code DeliveryNoteItem}'ın taşıyabileceği
     * TEK sayı olduğundan hem stok/COGS hem sonraki (her zaman TRY) faturaya aynı anda akar. */
    private BigDecimal lineUnitCostInTry(SalesOrder order, SalesOrderItem item, LocalDate rateDate) {
        BigDecimal unitPrice = item.getUnitPrice() == null ? BigDecimal.ZERO : item.getUnitPrice();
        String currency = order.getCurrency();
        if (currency == null || "TRY".equalsIgnoreCase(currency)) {
            return unitPrice;
        }
        BigDecimal rate = exchangeRateService.sellingRateInTry(order.getCompanyId(), currency, rateDate);
        return unitPrice.multiply(rate).setScale(4, java.math.RoundingMode.HALF_UP);
    }

    /** bkz. canlı bulgu (kullanıcı) - "Dönüştür" (bu sınıf) ile "Belge Çağır" (DeliveryNoteController
     * #create) artık AYNI tek doğrulama kaynağını (field_definitions) kullanır; eskiden bu sınıf
     * hiç çağırmadığından şirket ayarında zorunlu kılınan Araç Plakası/Taşıyıcı VKN/Fiili Sevk
     * Tarihi sessizce boş geçiliyordu. */
    private void validateFields(Long companyId, DeliveryNote dn) {
        fieldDefinitionValidationService.validateCreate(companyId, SCREEN_KEY, Map.of(
                "party_id", dn.getPartyId() == null ? "" : dn.getPartyId(),
                "warehouse_id", dn.getWarehouseId() == null ? "" : dn.getWarehouseId(),
                "delivery_date", dn.getDeliveryDate() == null ? "" : dn.getDeliveryDate(),
                "actual_ship_date", dn.getActualShipDate() == null ? "" : dn.getActualShipDate(),
                "vehicle_plate", dn.getVehiclePlate() == null ? "" : dn.getVehiclePlate(),
                "carrier_tax_number", dn.getCarrierTaxNumber() == null ? "" : dn.getCarrierTaxNumber()));
    }

    @Transactional
    public DeliveryNote convert(Long companyId, Long userId, Long orderId, OrderConversionRequest request) {
        SalesOrder order = salesOrderService.get(companyId, orderId);
        if (order.getStatus() != SalesOrderStatus.APPROVED
                && order.getStatus() != SalesOrderStatus.PARTIALLY_FULFILLED) {
            throw new BusinessRuleViolationException(
                    "Yalnızca ONAYLI (veya kısmen sevk edilmiş) sipariş İrsaliyeye dönüştürülebilir (mevcut: "
                            + order.getStatus() + ").");
        }

        Map<Long, BigDecimal> requested = requestedQuantities(request);

        DeliveryNote dn = new DeliveryNote();
        dn.setCompanyId(companyId);
        dn.setDirection(Direction.SALES);
        dn.setPartyType(PartyType.CUSTOMER);
        dn.setPartyId(order.getCustomerId());
        dn.setWarehouseId(order.getWarehouseId());
        dn.setDeliveryDate(request != null && request.getDocumentDate() != null
                ? request.getDocumentDate()
                : LocalDate.now());
        dn.setCreatedBy(userId);
        dn.setDeliveryNoteNumber(documentNumberGenerator.generate(
                companyId, NumeratorObjectType.SALES_DELIVERY_NOTE, null, "IRS", "SALES_DELIVERY_NOTE"));
        // bkz. test.md WARNING-9 - şirket ayarı e-İrsaliye alanlarını (plaka/taşıyıcı VKN/fiili
        // sevk) zorunlu kılıyorsa dönüşüm isteğiyle taşınır; aksi halde onayda 400. DN formundan
        // sonradan da düzenlenebilir.
        if (request != null) {
            if (blank(request.getVehiclePlate()) != null) {
                dn.setVehiclePlate(request.getVehiclePlate().trim());
            }
            if (blank(request.getCarrierTaxNumber()) != null) {
                dn.setCarrierTaxNumber(request.getCarrierTaxNumber().trim());
            }
            if (blank(request.getCarrierTitle()) != null) {
                dn.setCarrierTitle(request.getCarrierTitle().trim());
            }
            if (blank(request.getDriverName()) != null) {
                dn.setDriverName(request.getDriverName().trim());
            }
            if (request.getActualShipDate() != null) {
                dn.setActualShipDate(request.getActualShipDate());
            }
        }

        boolean anyLine = false;
        for (SalesOrderItem oi : order.getItems()) {
            BigDecimal remaining = oi.getRemainingDeliveryQuantity();
            if (remaining.signum() <= 0) {
                continue;
            }
            BigDecimal qty = requested.isEmpty() ? remaining : requested.getOrDefault(oi.getId(), BigDecimal.ZERO);
            if (qty.signum() <= 0) {
                continue;
            }
            if (qty.compareTo(remaining) > 0) {
                throw new BusinessRuleViolationException(
                        "Sevk miktarı kalan sipariş miktarını aşamaz. Kalan: " + strip(remaining)
                                + ", Talep: " + strip(qty) + " (kalem #" + oi.getId() + ").");
            }
            DeliveryNoteItem line = new DeliveryNoteItem();
            line.setProductId(oi.getProductId());
            line.setQuantity(qty);
            line.setUnitPrice(lineUnitCostInTry(order, oi, dn.getDeliveryDate()));
            line.setUnitMultiplier(BigDecimal.ONE);
            line.setSourceOrderItemId(oi.getId());
            copyIntegrity(oi, line);
            line.setDeliveryNote(dn);
            dn.getItems().add(line);
            anyLine = true;
        }
        if (!anyLine) {
            throw new BusinessRuleViolationException("Sevk edilecek kalan kalem yok (sipariş tamamen sevk edilmiş).");
        }
        validateFields(companyId, dn);

        DeliveryNote saved = deliveryNoteService.create(dn);
        orderDeliveryNoteRepository.save(new SalesOrderDeliveryNote(order.getId(), saved.getId()));
        return saved;
    }

    /**
     * bkz. PROGRESS madde 123 bölüm 1 - Sipariş Listesi "Toplu İşlemler > Tek İrsaliyede Birleştir".
     * Aynı cari + aynı depoya ait birden çok ONAYLI siparişin sevk edilmemiş kalan kalemlerini TEK
     * bir İrsaliye TASLAĞInda toplar; her sipariş için {@link SalesOrderDeliveryNote} join satırı
     * kurulur. Stok/rezervasyon yalnızca İrsaliye ONAYLANDIĞINDA işler ({@link #convert} ile aynı).
     */
    @Transactional
    public DeliveryNote convertMany(Long companyId, Long userId, java.util.List<Long> orderIds, LocalDate deliveryDate) {
        return convertMany(companyId, userId, orderIds, deliveryDate, java.util.Map.of());
    }

    /**
     * bkz. PROGRESS madde 155 FAZ 3 ("Belge Çağır") - çoklu sipariş + kalem-bazlı miktarla tek
     * irsaliyede birleştirme. {@code lineQuantities} (sipariş kalemi id → sevk miktarı) boşsa her
     * kalemin TÜM kalan sevk miktarı; doluysa yalnızca haritadaki kalemler (kalanı AŞAMAZ).
     */
    @Transactional
    public DeliveryNote convertMany(Long companyId, Long userId, java.util.List<Long> orderIds, LocalDate deliveryDate,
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
                        "Yalnızca ONAYLI (veya kısmen sevk edilmiş) siparişler irsaliyede birleştirilebilir ("
                                + o.getOrderNumber() + ": " + o.getStatus() + ").");
            }
        }
        if (orders.stream().map(SalesOrder::getCustomerId).distinct().count() > 1) {
            throw new BusinessRuleViolationException(
                    "Farklı carilere ait siparişler tek bir irsaliye veya faturada birleştirilemez!");
        }
        if (orders.stream().map(SalesOrder::getWarehouseId).distinct().count() > 1) {
            throw new BusinessRuleViolationException(
                    "Farklı depolara ait siparişler tek bir irsaliyede birleştirilemez!");
        }

        SalesOrder first = orders.get(0);
        DeliveryNote dn = new DeliveryNote();
        dn.setCompanyId(companyId);
        dn.setDirection(Direction.SALES);
        dn.setPartyType(PartyType.CUSTOMER);
        dn.setPartyId(first.getCustomerId());
        dn.setWarehouseId(first.getWarehouseId());
        dn.setDeliveryDate(deliveryDate != null ? deliveryDate : LocalDate.now());
        dn.setCreatedBy(userId);
        dn.setDeliveryNoteNumber(documentNumberGenerator.generate(
                companyId, NumeratorObjectType.SALES_DELIVERY_NOTE, null, "IRS", "SALES_DELIVERY_NOTE"));

        boolean anyLine = false;
        for (SalesOrder order : orders) {
            for (SalesOrderItem oi : order.getItems()) {
                BigDecimal remaining = oi.getRemainingDeliveryQuantity();
                if (remaining.signum() <= 0) {
                    continue;
                }
                BigDecimal qty = lineQty.isEmpty() ? remaining : lineQty.getOrDefault(oi.getId(), BigDecimal.ZERO);
                if (qty.signum() <= 0) {
                    continue;
                }
                if (qty.compareTo(remaining) > 0) {
                    throw new BusinessRuleViolationException(
                            "Sevk miktarı kalan sipariş miktarını aşamaz (kalem #" + oi.getId() + ").");
                }
                DeliveryNoteItem line = new DeliveryNoteItem();
                line.setProductId(oi.getProductId());
                line.setQuantity(qty);
                line.setUnitPrice(lineUnitCostInTry(order, oi, dn.getDeliveryDate()));
                line.setUnitMultiplier(BigDecimal.ONE);
                line.setSourceOrderItemId(oi.getId());
                copyIntegrity(oi, line);
                line.setDeliveryNote(dn);
                dn.getItems().add(line);
                anyLine = true;
            }
        }
        if (!anyLine) {
            throw new BusinessRuleViolationException("Sevk edilecek kalan kalem yok (siparişler tamamen sevk edilmiş).");
        }
        validateFields(companyId, dn);

        DeliveryNote saved = deliveryNoteService.create(dn);
        for (SalesOrder order : orders) {
            orderDeliveryNoteRepository.save(new SalesOrderDeliveryNote(order.getId(), saved.getId()));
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

    /** bkz. PROGRESS madde 155 FAZ 4 (DATA INTEGRITY) - sipariş→irsaliye dönüşümünde iskonto
     * (1/2/3) / KDV / lot / seri / SKT / satır notu / fiyat kaynağı BİREBİR taşınır. İrsaliye
     * UI'da tutar gizli olsa da veri korunur → İrsaliye→Fatura zincirinde kayıp YOK. */
    static void copyIntegrity(com.serp.domain.order.SalesOrderItem src,
            com.serp.domain.deliverynote.DeliveryNoteItem dst) {
        dst.setDiscount1(src.getDiscountRate());
        dst.setDiscount2(src.getDiscount2());
        dst.setDiscount3(src.getDiscount3());
        dst.setVatRate(src.getVatRate());
        dst.setPriceSource(src.getPriceSource());
        dst.setLotNo(src.getLotNo());
        dst.setSerialNo(src.getSerialNo());
        dst.setExpiryDate(src.getExpiryDate());
        dst.setNotes(src.getLineNote());
    }

    private static BigDecimal nz(BigDecimal v) {
        return v == null ? BigDecimal.ZERO : v;
    }

    private static String blank(String s) {
        return s == null || s.isBlank() ? null : s;
    }

    private static String strip(BigDecimal v) {
        return nz(v).stripTrailingZeros().toPlainString();
    }
}
