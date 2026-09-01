package com.serp.web;

import com.serp.domain.order.OfferStatus;
import com.serp.security.CurrentUser;
import com.serp.service.PurchaseOfferService;
import com.serp.service.PurchaseOfferToOrderService;
import com.serp.web.dto.OfferDto;
import com.serp.web.dto.OrderDto;
import com.serp.web.mapper.OfferOrderMapper;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

/** bkz. PROGRESS madde 116 bölüm 20/26 - Satın Alma Teklifi REST API (`/api/purchases/offers`). */
@RestController
@RequestMapping("/api/purchases/offers")
public class PurchaseOfferController {

    private final PurchaseOfferService offerService;
    private final PurchaseOfferToOrderService offerToOrderService;
    private final OfferOrderMapper mapper;

    public PurchaseOfferController(
            PurchaseOfferService offerService,
            PurchaseOfferToOrderService offerToOrderService,
            OfferOrderMapper mapper) {
        this.offerService = offerService;
        this.offerToOrderService = offerToOrderService;
        this.mapper = mapper;
    }

    @GetMapping
    @Transactional
    public List<OfferDto> list() {
        Long companyId = CurrentUser.get().companyId();
        offerService.markExpiredOffers(companyId);
        return offerService.list(companyId).stream().map(mapper::toDto).toList();
    }

    @GetMapping("/{id}")
    @Transactional(readOnly = true)
    public OfferDto get(@PathVariable Long id) {
        return mapper.toDto(offerService.get(CurrentUser.get().companyId(), id));
    }

    @PostMapping
    @Transactional
    public ResponseEntity<OfferDto> create(@RequestBody OfferDto req) {
        var u = CurrentUser.get();
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(mapper.toDto(offerService.create(u.companyId(), u.userId(), mapper.toPurchaseOffer(req))));
    }

    @PutMapping("/{id}")
    @Transactional
    public OfferDto update(@PathVariable Long id, @RequestBody OfferDto req) {
        return mapper.toDto(offerService.update(CurrentUser.get().companyId(), id, mapper.toPurchaseOffer(req)));
    }

    @PostMapping("/{id}/send")
    @Transactional
    public OfferDto send(@PathVariable Long id) {
        return mapper.toDto(offerService.transition(CurrentUser.get().companyId(), id, OfferStatus.SENT));
    }

    @PostMapping("/{id}/accept")
    @Transactional
    public OfferDto accept(@PathVariable Long id) {
        return mapper.toDto(offerService.transition(CurrentUser.get().companyId(), id, OfferStatus.ACCEPTED));
    }

    @PostMapping("/{id}/reject")
    @Transactional
    public OfferDto reject(@PathVariable Long id) {
        return mapper.toDto(offerService.transition(CurrentUser.get().companyId(), id, OfferStatus.REJECTED));
    }

    @PostMapping("/{id}/cancel")
    @Transactional
    public OfferDto cancel(@PathVariable Long id) {
        return mapper.toDto(offerService.transition(CurrentUser.get().companyId(), id, OfferStatus.CANCELLED));
    }

    @PostMapping("/{id}/convert-to-order")
    @Transactional
    public ResponseEntity<OrderDto> convertToOrder(@PathVariable Long id, @RequestBody(required = false) Map<String, Object> body) {
        var u = CurrentUser.get();
        Long warehouseId = body != null && body.get("warehouseId") != null
                ? Long.valueOf(body.get("warehouseId").toString())
                : null;
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(mapper.toDto(offerToOrderService.convert(u.companyId(), u.userId(), id, warehouseId)));
    }

    @DeleteMapping("/{id}")
    @Transactional
    public ResponseEntity<Void> delete(@PathVariable Long id) {
        offerService.softDelete(CurrentUser.get().companyId(), id);
        return ResponseEntity.noContent().build();
    }
}
