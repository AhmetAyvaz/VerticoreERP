package com.serp.service.wms;

import static org.assertj.core.api.Assertions.assertThat;

import com.serp.domain.common.Direction;
import com.serp.domain.common.PartyType;
import com.serp.domain.deliverynote.DeliveryNote;
import com.serp.domain.deliverynote.DeliveryNoteItem;
import com.serp.domain.inventory.Product;
import com.serp.domain.inventory.Warehouse;
import com.serp.domain.inventory.WarehouseType;
import com.serp.domain.wms.WmsTriggerType;
import com.serp.events.DomainEvent;
import com.serp.events.DomainEventType;
import com.serp.repository.DeliveryNoteRepository;
import com.serp.repository.ProductRepository;
import com.serp.repository.WarehouseRepository;
import com.serp.repository.WmsInboundHeaderRepository;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. test.md 2. tur Alan 5 (WMS) BUG-R2-008 - DELIVERY_NOTE_CREATED aynı irsaliye için birden
 * çok kez yayılırsa WmsAutoDraftListener İKİNCİ bir WMS taslağı doğuruyordu (çift stok riski).
 */
@SpringBootTest
@Transactional
class WmsAutoDraftIdempotencyR2Test {

    private static final Long COMPANY = 1L;

    @Autowired WmsAutoDraftListener listener;
    @Autowired ProductRepository productRepository;
    @Autowired WarehouseRepository warehouseRepository;
    @Autowired DeliveryNoteRepository deliveryNoteRepository;
    @Autowired WmsInboundHeaderRepository inboundHeaderRepository;

    private long seq = System.nanoTime() % 100000;

    @Test
    void duplicateDeliveryNoteCreatedEvent_producesOnlyOneWmsDraft() {
        Product p = new Product();
        p.setCompanyId(COMPANY);
        p.setStockCode("R2WMS-" + (seq++));
        p.setProductName("R2 WMS Ürün");
        p.setUnit("ADET");
        p.setCurrentStock(BigDecimal.ZERO);
        p = productRepository.save(p);

        Warehouse w = new Warehouse();
        w.setCompanyId(COMPANY);
        w.setWarehouseName("R2 WMS Depo " + (seq++));
        w.setWarehouseType(WarehouseType.FIXED);
        w.setAllowNegativeStock("ALLOW");
        w.setHasInboundStaging(true);
        w.setInboundTriggerType(WmsTriggerType.INVOICE);
        w = warehouseRepository.save(w);

        DeliveryNote dn = new DeliveryNote();
        dn.setCompanyId(COMPANY);
        dn.setDirection(Direction.PURCHASE);
        dn.setDeliveryNoteNumber("R2-IRS-" + (seq++));
        dn.setPartyType(PartyType.SUPPLIER);
        dn.setPartyId(1L);
        dn.setWarehouseId(w.getId());
        dn.setDeliveryDate(LocalDate.now());
        dn.setCreatedBy(1L);
        DeliveryNoteItem it = new DeliveryNoteItem();
        it.setProductId(p.getId());
        it.setQuantity(new BigDecimal("40.000"));
        it.setDeliveryNote(dn);
        dn.getItems().add(it);
        dn = deliveryNoteRepository.save(dn);

        DomainEvent event = DomainEvent.of(DomainEventType.DELIVERY_NOTE_CREATED, COMPANY,
                Map.of("deliveryNoteId", dn.getId()));

        Long wid = w.getId();
        listener.publish(event);
        listener.publish(event); // ikinci kez - idempotent olmalı

        long drafts = inboundHeaderRepository.findByCompanyIdOrderByIdDesc(COMPANY).stream()
                .filter(h -> wid.equals(h.getWarehouseId()))
                .count();
        assertThat(drafts).isEqualTo(1);
    }
}
