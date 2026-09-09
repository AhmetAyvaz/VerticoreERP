package com.serp.web;

import com.serp.security.CurrentUser;
import com.serp.service.ShortCloseService;
import com.serp.web.dto.DeliveryNoteDto;
import com.serp.web.dto.OfferDto;
import com.serp.web.dto.OrderDto;
import com.serp.web.mapper.DeliveryNoteMapper;
import com.serp.web.mapper.OfferOrderMapper;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * bkz. PROGRESS madde 155 (VERTICORE Satış/Sevkiyat/Faturalandırma Mimarisi) FAZ 1 —
 * KURAL 3: Parçalı Kapama / Kısa Kapama (Short-Close) REST uçları. Belge/kalem "artık
 * beklenmiyor" işaretlenir; fiziksel stok / cari bakiye / muhasebe ETKİSİ YOKTUR, geri alınabilir.
 */
@RestController
@RequestMapping("/api/sales/short-close")
public class ShortCloseController {

    private final ShortCloseService service;
    private final OfferOrderMapper offerOrderMapper;
    private final DeliveryNoteMapper deliveryNoteMapper;

    public ShortCloseController(ShortCloseService service, OfferOrderMapper offerOrderMapper,
            DeliveryNoteMapper deliveryNoteMapper) {
        this.service = service;
        this.offerOrderMapper = offerOrderMapper;
        this.deliveryNoteMapper = deliveryNoteMapper;
    }

    @PostMapping("/orders/{id}")
    @Transactional
    public OrderDto order(@PathVariable Long id) {
        return offerOrderMapper.toDto(service.shortCloseOrder(CurrentUser.get().companyId(), id));
    }

    @PostMapping("/orders/{id}/lines/{lineId}")
    @Transactional
    public OrderDto orderLine(@PathVariable Long id, @PathVariable Long lineId,
            @RequestParam(defaultValue = "true") boolean close) {
        return offerOrderMapper.toDto(service.shortCloseOrderLine(CurrentUser.get().companyId(), id, lineId, close));
    }

    @PostMapping("/offers/{id}/lines/{lineId}")
    @Transactional
    public OfferDto offerLine(@PathVariable Long id, @PathVariable Long lineId,
            @RequestParam(defaultValue = "true") boolean close) {
        return offerOrderMapper.toDto(service.shortCloseOfferLine(CurrentUser.get().companyId(), id, lineId, close));
    }

    @PostMapping("/delivery-notes/{id}/lines/{lineId}")
    @Transactional
    public DeliveryNoteDto deliveryNoteLine(@PathVariable Long id, @PathVariable Long lineId,
            @RequestParam(defaultValue = "true") boolean close) {
        return deliveryNoteMapper.toDto(
                service.shortCloseDeliveryNoteLine(CurrentUser.get().companyId(), id, lineId, close));
    }
}
