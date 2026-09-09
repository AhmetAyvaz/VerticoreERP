package com.serp.service;

import com.serp.domain.order.OfferStatus;
import com.serp.domain.order.SalesOffer;
import com.serp.domain.order.SalesOfferItem;
import com.serp.domain.order.SalesOfferOrder;
import com.serp.domain.order.SalesOrder;
import com.serp.domain.order.SalesOrderItem;
import com.serp.repository.SalesOfferOrderRepository;
import com.serp.repository.SalesOfferRepository;
import com.serp.repository.WarehouseRepository;
import java.time.LocalDate;
import java.time.LocalDateTime;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. PROGRESS madde 116 bölüm 4/21 - Satış Teklifi → Satış Siparişi dönüşümü.
 * Kullanıcı aksiyonuyla tetiklenir (otomatik DEĞİL). Teklif ACCEPTED olmalı ve daha önce
 * dönüştürülmemiş olmalı ({@code convertedOrderId == null}). Başarılı dönüşüm sonrası teklif
 * {@link OfferStatus#CONVERTED_TO_ORDER}'a geçer.
 */
@Service
public class SalesOfferToOrderService {

    private final SalesOfferRepository offerRepository;
    private final SalesOfferOrderRepository offerOrderRepository;
    private final SalesOrderService salesOrderService;
    private final WarehouseRepository warehouseRepository;
    private final SystemParameterService systemParameterService;

    public SalesOfferToOrderService(
            SalesOfferRepository offerRepository,
            SalesOfferOrderRepository offerOrderRepository,
            SalesOrderService salesOrderService,
            WarehouseRepository warehouseRepository,
            SystemParameterService systemParameterService) {
        this.offerRepository = offerRepository;
        this.offerOrderRepository = offerOrderRepository;
        this.salesOrderService = salesOrderService;
        this.warehouseRepository = warehouseRepository;
        this.systemParameterService = systemParameterService;
    }

    @Transactional
    public SalesOrder convert(Long companyId, Long userId, Long offerId, Long warehouseId) {
        SalesOffer offer = offerRepository
                .findByIdAndCompanyIdAndIsDeletedFalse(offerId, companyId)
                .orElseThrow(() -> new BusinessRuleViolationException("Satış teklifi bulunamadı: " + offerId));
        if (offer.getStatus() != OfferStatus.ACCEPTED) {
            throw new BusinessRuleViolationException(
                    "Yalnızca KABUL EDİLMİŞ teklif siparişe dönüştürülebilir (mevcut: " + offer.getStatus() + ").");
        }
        if (offer.getConvertedOrderId() != null || !offerOrderRepository.findByIdOfferId(offerId).isEmpty()) {
            throw new BusinessRuleViolationException("Bu teklif zaten bir siparişe dönüştürülmüş.");
        }
        // bkz. PROGRESS madde 131 (test.md GAP-17) - geçerlilik tarihi geçmiş teklifin
        // siparişe dönüşümü SALES_OFFER_EXPIRED_CONVERT_POLICY parametresine bağlıdır
        // (BLOCK varsayılan / ALLOW / WARN_AND_ALLOW).
        if (offer.getValidUntilDate() != null && offer.getValidUntilDate().isBefore(LocalDate.now())) {
            String policy = systemParameterService.getString(
                    companyId, "SALES_OFFER_EXPIRED_CONVERT_POLICY", "BLOCK");
            if ("BLOCK".equalsIgnoreCase(policy)) {
                throw new BusinessRuleViolationException(
                        "Teklifin geçerlilik tarihi geçmiş (" + offer.getValidUntilDate()
                                + "); siparişe dönüştürülemez. Teklifi revize edin veya geçerlilik tarihini güncelleyin.");
            }
        }

        SalesOrder order = new SalesOrder();
        order.setCustomerId(offer.getCustomerId());
        order.setWarehouseId(resolveWarehouse(companyId, warehouseId));
        order.setOrderDate(LocalDate.now());
        order.setCurrency(offer.getCurrency());
        order.setPaymentType(offer.getPaymentType());
        order.setSalesRepresentativeId(offer.getSalesRepresentativeId());
        order.setSourceOfferId(offer.getId());
        order.setNotes(offer.getNotes());
        for (SalesOfferItem oi : offer.getItems()) {
            SalesOrderItem line = new SalesOrderItem();
            line.setProductId(oi.getProductId());
            line.setQuantity(oi.getQuantity());
            line.setUnit(oi.getUnit());
            line.setUnitPrice(oi.getUnitPrice());
            line.setVatRate(oi.getVatRate());
            line.setDiscountRate(oi.getDiscountRate());
            line.setDiscount2(oi.getDiscount2());
            line.setDiscountAmount(oi.getDiscountAmount());
            line.setSourceOfferItemId(oi.getId());
            copyIntegrity(oi, line);
            line.setOrder(order);
            order.getItems().add(line);
            // bkz. PROGRESS madde 155 FAZ 1 - teklif kalemi tam siparişe dönüştürüldü.
            oi.setOrderedQuantity(oi.getQuantity());
        }

        SalesOrder saved = salesOrderService.create(companyId, userId, order);

        offer.setConvertedOrderId(saved.getId());
        offer.setStatus(OfferStatus.CONVERTED_TO_ORDER);
        offer.setUpdatedAt(LocalDateTime.now());
        offerRepository.save(offer);
        offerOrderRepository.save(new SalesOfferOrder(offer.getId(), saved.getId()));
        return saved;
    }

    /** bkz. PROGRESS madde 123 bölüm 2 - Satış Teklif Listesi "Toplu İşlemler > Tek Siparişte
     * Birleştir". Aynı müşteriye ait, KABUL EDİLMİŞ ve daha önce dönüştürülmemiş birden çok teklifin
     * kalemlerini TEK bir Satış Siparişi TASLAĞInda toplar; her teklif için {@link SalesOfferOrder}
     * join satırı kurulur ve teklif CONVERTED_TO_ORDER'a çekilir. */
    @Transactional
    public SalesOrder convertMany(Long companyId, Long userId, java.util.List<Long> offerIds, Long warehouseId) {
        if (offerIds == null || offerIds.isEmpty()) {
            throw new BusinessRuleViolationException("Birleştirilecek en az bir teklif seçiniz.");
        }
        java.util.List<SalesOffer> offers = offerIds.stream().distinct()
                .map(oid -> offerRepository.findByIdAndCompanyIdAndIsDeletedFalse(oid, companyId)
                        .orElseThrow(() -> new BusinessRuleViolationException("Satış teklifi bulunamadı: " + oid)))
                .toList();
        for (SalesOffer offer : offers) {
            if (offer.getStatus() != OfferStatus.ACCEPTED) {
                throw new BusinessRuleViolationException(
                        "Yalnızca KABUL EDİLMİŞ teklifler siparişte birleştirilebilir (" + offer.getOfferNumber()
                                + ": " + offer.getStatus() + ").");
            }
            if (offer.getConvertedOrderId() != null || !offerOrderRepository.findByIdOfferId(offer.getId()).isEmpty()) {
                throw new BusinessRuleViolationException(
                        "Teklif zaten bir siparişe dönüştürülmüş: " + offer.getOfferNumber());
            }
        }
        if (offers.stream().map(SalesOffer::getCustomerId).distinct().count() > 1) {
            throw new BusinessRuleViolationException("Farklı carilere ait teklifler tek bir siparişte toplanamaz!");
        }

        SalesOffer first = offers.get(0);
        SalesOrder order = new SalesOrder();
        order.setCustomerId(first.getCustomerId());
        order.setWarehouseId(resolveWarehouse(companyId, warehouseId));
        order.setOrderDate(LocalDate.now());
        order.setCurrency(first.getCurrency());
        order.setPaymentType(first.getPaymentType());
        order.setSalesRepresentativeId(first.getSalesRepresentativeId());
        order.setNotes(offers.stream().map(SalesOffer::getOfferNumber)
                .filter(java.util.Objects::nonNull).collect(java.util.stream.Collectors.joining(", ")));
        for (SalesOffer offer : offers) {
            for (SalesOfferItem oi : offer.getItems()) {
                SalesOrderItem line = new SalesOrderItem();
                line.setProductId(oi.getProductId());
                line.setQuantity(oi.getQuantity());
                line.setUnit(oi.getUnit());
                line.setUnitPrice(oi.getUnitPrice());
                line.setVatRate(oi.getVatRate());
                line.setDiscountRate(oi.getDiscountRate());
                line.setDiscount2(oi.getDiscount2());
                line.setDiscountAmount(oi.getDiscountAmount());
                line.setSourceOfferItemId(oi.getId());
                copyIntegrity(oi, line);
            copyIntegrity(oi, line);
                line.setOrder(order);
                order.getItems().add(line);
                oi.setOrderedQuantity(oi.getQuantity()); // madde 155 FAZ 1
            }
        }

        SalesOrder saved = salesOrderService.create(companyId, userId, order);
        for (SalesOffer offer : offers) {
            offer.setConvertedOrderId(saved.getId());
            offer.setStatus(OfferStatus.CONVERTED_TO_ORDER);
            offer.setUpdatedAt(LocalDateTime.now());
            offerRepository.save(offer);
            offerOrderRepository.save(new SalesOfferOrder(offer.getId(), saved.getId()));
        }
        return saved;
    }

    /**
     * bkz. PROGRESS madde 155 FAZ 3 ("Belge Çağır") - bir veya birden çok kabul edilmiş teklifin
     * SEÇİLİ kalemlerini SEÇİLİ miktarlarla TEK bir sipariş taslağında birleştirir. Teklif kalemi
     * {@code ordered_quantity}'si artırılır; teklif TAMAMEN dönüştüyse CONVERTED_TO_ORDER olur.
     *
     * @param selections (offerItemId → aktarılacak miktar); miktar kalanı aşamaz
     */
    @Transactional
    public SalesOrder convertLines(Long companyId, Long userId,
            java.util.Map<Long, java.math.BigDecimal> selections, Long warehouseId) {
        if (selections == null || selections.isEmpty()) {
            throw new BusinessRuleViolationException("Aktarılacak en az bir teklif kalemi seçiniz.");
        }
        // Seçilen kalemlerin ait olduğu teklifleri topla
        java.util.LinkedHashMap<Long, SalesOffer> offers = new java.util.LinkedHashMap<>();
        java.util.Map<Long, SalesOfferItem> itemsById = new java.util.HashMap<>();
        for (SalesOffer o : offerRepository.findByCompanyIdAndIsDeletedFalseOrderByIdDesc(companyId)) {
            for (SalesOfferItem it : o.getItems()) {
                if (selections.containsKey(it.getId())) {
                    offers.put(o.getId(), o);
                    itemsById.put(it.getId(), it);
                }
            }
        }
        if (itemsById.size() != selections.size()) {
            throw new BusinessRuleViolationException("Bazı teklif kalemleri bulunamadı.");
        }
        for (SalesOffer o : offers.values()) {
            if (o.getStatus() != OfferStatus.ACCEPTED) {
                throw new BusinessRuleViolationException(
                        "Yalnızca KABUL EDİLMİŞ teklif siparişe dönüştürülebilir (" + o.getOfferNumber()
                                + ": " + o.getStatus() + ").");
            }
        }
        if (offers.values().stream().map(SalesOffer::getCustomerId).distinct().count() > 1) {
            throw new BusinessRuleViolationException("Farklı carilere ait teklifler tek siparişte birleştirilemez!");
        }
        if (offers.values().stream().map(o -> o.getCurrency() == null ? "TRY" : o.getCurrency())
                .distinct().count() > 1) {
            throw new BusinessRuleViolationException("Farklı para birimli teklifler tek siparişte birleştirilemez!");
        }

        SalesOffer first = offers.values().iterator().next();
        SalesOrder order = new SalesOrder();
        order.setCustomerId(first.getCustomerId());
        order.setWarehouseId(resolveWarehouse(companyId, warehouseId));
        order.setOrderDate(LocalDate.now());
        order.setCurrency(first.getCurrency());
        order.setPaymentType(first.getPaymentType());
        order.setSalesRepresentativeId(first.getSalesRepresentativeId());
        order.setSourceOfferId(first.getId());
        order.setNotes(offers.values().stream().map(SalesOffer::getOfferNumber)
                .filter(java.util.Objects::nonNull).collect(java.util.stream.Collectors.joining(", ")));

        selections.forEach((itemId, qty) -> {
            SalesOfferItem oi = itemsById.get(itemId);
            java.math.BigDecimal remaining = oi.getRemainingOrderQuantity();
            if (qty == null || qty.signum() <= 0) {
                return;
            }
            if (qty.compareTo(remaining) > 0) {
                throw new BusinessRuleViolationException(
                        "Sipariş miktarı kalan teklif miktarını aşamaz (kalem #" + itemId + ").");
            }
            SalesOrderItem line = new SalesOrderItem();
            line.setProductId(oi.getProductId());
            line.setQuantity(qty);
            line.setUnit(oi.getUnit());
            line.setUnitPrice(oi.getUnitPrice());
            line.setVatRate(oi.getVatRate());
            line.setDiscountRate(oi.getDiscountRate());
            line.setDiscount2(oi.getDiscount2());
            line.setDiscountAmount(oi.getDiscountAmount());
            line.setSourceOfferItemId(oi.getId());
            copyIntegrity(oi, line);
            line.setOrder(order);
            order.getItems().add(line);
            oi.setOrderedQuantity(nz(oi.getOrderedQuantity()).add(qty));
        });
        if (order.getItems().isEmpty()) {
            throw new BusinessRuleViolationException("Aktarılacak geçerli kalem yok.");
        }

        SalesOrder saved = salesOrderService.create(companyId, userId, order);
        for (SalesOffer o : offers.values()) {
            offerOrderRepository.save(new SalesOfferOrder(o.getId(), saved.getId()));
            boolean fullyConsumed = o.getItems().stream().allMatch(
                    it -> it.getRemainingOrderQuantity().signum() == 0);
            if (fullyConsumed) {
                o.setConvertedOrderId(saved.getId());
                o.setStatus(OfferStatus.CONVERTED_TO_ORDER);
            }
            o.setUpdatedAt(LocalDateTime.now());
            offerRepository.save(o);
        }
        return saved;
    }

    private static java.math.BigDecimal nz(java.math.BigDecimal v) {
        return v == null ? java.math.BigDecimal.ZERO : v;
    }

    /** bkz. PROGRESS madde 155 FAZ 4 (DATA INTEGRITY) - teklif→sipariş dönüşümünde iskonto3 /
     * lot / seri / SKT / satır notu / fiyat kaynağı BİREBİR taşınır (veri kaybı YOK). */
    static void copyIntegrity(SalesOfferItem src, SalesOrderItem dst) {
        dst.setDiscount3(src.getDiscount3());
        dst.setLotNo(src.getLotNo());
        dst.setSerialNo(src.getSerialNo());
        dst.setExpiryDate(src.getExpiryDate());
        dst.setLineNote(src.getLineNote());
        dst.setPriceSource(src.getPriceSource());
    }

    private Long resolveWarehouse(Long companyId, Long requested) {
        if (requested != null) {
            return requested;
        }
        // bkz. PROGRESS madde 131 (test.md BUG-09) - fallback depo AKTİF olmalı (pasif depo
        // seçilirse salesOrderService.create → "Pasif depoya" 409 ile teklif dönüşümü kırılırdı).
        return warehouseRepository.findByCompanyIdAndIsDeletedFalse(companyId).stream()
                .filter(w -> Boolean.TRUE.equals(w.getIsActive()))
                .min(java.util.Comparator
                        .comparing((com.serp.domain.inventory.Warehouse w) -> !Boolean.TRUE.equals(w.getIsDefault()))
                        .thenComparing(com.serp.domain.inventory.Warehouse::getId))
                .map(com.serp.domain.inventory.Warehouse::getId)
                .orElseThrow(() -> new BusinessRuleViolationException(
                        "Dönüşüm için aktif bir depo bulunamadı. Lütfen depo seçin veya bir depoyu aktifleştirin."));
    }
}
