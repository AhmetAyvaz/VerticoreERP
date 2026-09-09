package com.serp.service;

import com.serp.domain.order.OfferStatus;
import com.serp.domain.order.SalesOffer;
import com.serp.domain.order.SalesOfferItem;
import com.serp.domain.order.SalesOfferOrder;
import com.serp.domain.order.SalesOrder;
import com.serp.domain.order.SalesOrderItem;
import com.serp.repository.SalesOfferOrderRepository;
import com.serp.repository.SalesOfferRepository;
import com.serp.repository.SalesOrderRepository;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. PROGRESS madde 155 FAZ 9 — "Belge Çağır" istemci-taraflı içe aktarma sonrası Teklif ↔ Sipariş
 * bağının GECİKMELİ senkronizasyonu.
 *
 * <p>Eski akış: modalda teklif seçilir seçilmez backend taslak sipariş oluşturup teklifi
 * {@link OfferStatus#CONVERTED_TO_ORDER} yapıyordu. Yeni akış: modal yalnızca kalem verisini
 * forma taşır; teklif stat/adet takibi SİPARİŞ KAYDEDİLDİĞİNDE ({@link #sync}) işlenir, sipariş
 * İPTAL/silinince ({@link #revertAll}) geri alınır (teklif {@code ACCEPTED}'a döner — geçerlilik
 * tarihi geçmişse {@code EXPIRED}).
 */
@Service
public class OfferOrderLinkService {

    private final SalesOfferRepository offerRepository;
    private final SalesOfferOrderRepository offerOrderRepository;
    private final SalesOrderRepository orderRepository;
    private final SystemParameterService systemParameterService;

    public OfferOrderLinkService(
            SalesOfferRepository offerRepository,
            SalesOfferOrderRepository offerOrderRepository,
            SalesOrderRepository orderRepository,
            SystemParameterService systemParameterService) {
        this.offerRepository = offerRepository;
        this.offerOrderRepository = offerOrderRepository;
        this.orderRepository = orderRepository;
        this.systemParameterService = systemParameterService;
    }

    /**
     * Sipariş KAYDEDİLDİKTEN sonra çağrılır. Sipariş kalemlerindeki {@code sourceOfferItemId}'lerden
     * kaynak teklifleri çözer; yeni bağlananları {@code CONVERTED_TO_ORDER}'a çeker + join satırı
     * kurar, artık referans verilmeyen (kullanıcının forma'dan sildiği) eski bağlıları geri döndürür.
     * Her teklif kaleminin {@code orderedQuantity}'si, o teklife bağlı TÜM siparişlerdeki toplam
     * satır miktarına eşitlenir.
     */
    @Transactional
    public void sync(SalesOrder order) {
        List<Long> srcItemIds = order.getItems().stream()
                .map(SalesOrderItem::getSourceOfferItemId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        Set<Long> nowOfferIds = srcItemIds.isEmpty()
                ? Set.of()
                : new HashSet<>(offerRepository.findOfferIdsByItemIds(srcItemIds));

        List<SalesOfferOrder> existingJoins = offerOrderRepository.findByIdOrderId(order.getId());
        Set<Long> wasOfferIds = new HashSet<>();
        for (SalesOfferOrder j : existingJoins) {
            wasOfferIds.add(j.getId().getOfferId());
        }

        // 1) Yeni bağlanan teklifler → join satırı kur (stat aşağıda, tüketime göre)
        for (Long offerId : nowOfferIds) {
            if (!wasOfferIds.contains(offerId)) {
                SalesOffer offer = offerRepository.findById(offerId).orElse(null);
                if (offer == null || (offer.getStatus() != OfferStatus.ACCEPTED
                        && offer.getStatus() != OfferStatus.CONVERTED_TO_ORDER)) {
                    continue;
                }
                assertExpiryPolicy(order.getCompanyId(), offer);
                offerOrderRepository.save(new SalesOfferOrder(offerId, order.getId()));
            }
            // orderedQuantity = teklife bağlı TÜM siparişlerdeki toplam; sonra tüketime göre stat.
            settleOfferStatus(offerId);
        }

        // 2) Formdan kaldırılan (artık referans verilmeyen) eski bağlı teklifler → geri al
        for (SalesOfferOrder j : existingJoins) {
            Long offerId = j.getId().getOfferId();
            if (!nowOfferIds.contains(offerId)) {
                offerOrderRepository.delete(j);
                revertOffer(offerId);
            }
        }

        order.setSourceOfferId(nowOfferIds.isEmpty() ? null : nowOfferIds.iterator().next());
    }

    /** Sipariş İPTAL / silme: bu siparişe bağlı TÜM teklifleri geri döndürür. */
    @Transactional
    public void revertAll(SalesOrder order) {
        List<SalesOfferOrder> joins = offerOrderRepository.findByIdOrderId(order.getId());
        for (SalesOfferOrder j : joins) {
            offerOrderRepository.delete(j);
            revertOffer(j.getId().getOfferId());
        }
        order.setSourceOfferId(null);
    }

    // ─────────────────────────────────────────────────────────────────────────

    private void revertOffer(Long offerId) {
        // Join zaten silinmiş olmalı; orderedQuantity + stat kalan bağlara göre yeniden hesaplanır.
        settleOfferStatus(offerId);
    }

    /**
     * Teklif kalemlerinin {@code orderedQuantity}'sini teklife bağlı TÜM siparişlerin toplam satır
     * miktarına eşitler ve stat'ı belirler: hiç sipariş yoksa/kısmi ise {@code ACCEPTED}
     * (geçerlilik geçmişse {@code EXPIRED}); tüm kalemler tamamen sipariş edilmişse
     * {@code CONVERTED_TO_ORDER}. Kullanıcının elle koyduğu REJECTED/CANCELLED'a dokunmaz.
     */
    private void settleOfferStatus(Long offerId) {
        SalesOffer offer = offerRepository.findById(offerId).orElse(null);
        if (offer == null) {
            return;
        }
        List<Long> orderIds = offerOrderRepository.findByIdOfferId(offerId).stream()
                .map(j -> j.getId().getOrderId())
                .toList();
        List<SalesOrderItem> allLines = new ArrayList<>();
        Long lastOrderId = null;
        for (Long oid : orderIds) {
            var o = orderRepository.findById(oid).filter(x -> !Boolean.TRUE.equals(x.getIsDeleted())).orElse(null);
            if (o == null) {
                continue;
            }
            allLines.addAll(o.getItems());
            lastOrderId = oid;
        }
        for (SalesOfferItem oi : offer.getItems()) {
            BigDecimal sum = allLines.stream()
                    .filter(li -> oi.getId().equals(li.getSourceOfferItemId()))
                    .map(li -> li.getQuantity() == null ? BigDecimal.ZERO : li.getQuantity())
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
            oi.setOrderedQuantity(sum);
        }

        if (offer.getStatus() == OfferStatus.REJECTED || offer.getStatus() == OfferStatus.CANCELLED) {
            offerRepository.save(offer);
            return;
        }
        boolean anyOrdered = offer.getItems().stream()
                .anyMatch(oi -> nz(oi.getOrderedQuantity()).signum() > 0);
        boolean fullyConsumed = anyOrdered && offer.getItems().stream()
                .allMatch(oi -> oi.getRemainingOrderQuantity().signum() == 0);
        boolean expired = offer.getValidUntilDate() != null
                && offer.getValidUntilDate().isBefore(LocalDate.now());
        if (fullyConsumed) {
            offer.setStatus(OfferStatus.CONVERTED_TO_ORDER);
            offer.setConvertedOrderId(lastOrderId);
        } else {
            offer.setStatus(expired ? OfferStatus.EXPIRED : OfferStatus.ACCEPTED);
            offer.setConvertedOrderId(null);
        }
        offer.setUpdatedAt(LocalDateTime.now());
        offerRepository.save(offer);
    }

    private static BigDecimal nz(BigDecimal v) {
        return v == null ? BigDecimal.ZERO : v;
    }

    private void assertExpiryPolicy(Long companyId, SalesOffer offer) {
        if (offer.getValidUntilDate() == null || !offer.getValidUntilDate().isBefore(LocalDate.now())) {
            return;
        }
        String policy = systemParameterService.getString(
                companyId, "SALES_OFFER_EXPIRED_CONVERT_POLICY", "BLOCK");
        if ("BLOCK".equalsIgnoreCase(policy)) {
            throw new BusinessRuleViolationException(
                    "Teklifin geçerlilik tarihi geçmiş (" + offer.getValidUntilDate()
                            + "); siparişe dönüştürülemez. Teklifi revize edin veya geçerlilik tarihini güncelleyin.");
        }
    }
}
