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
 * bkz. PROGRESS madde 170 - canlı bulgu (bug-hunting fork'u, madde 168'in doğrulaması sırasında):
 * {@link WmsAutoDraftListener}, İrsaliye kaynaklı Mal Kabul taslağının {@code expectedQty}'sini
 * kalemin GİRİLEN birimdeki ham {@code quantity}'siyle dolduruyordu - İkincil Birim (madde 46)
 * çarpanını hiç uygulamıyordu. Doğrudan Fatura kaynaklı taslaklar ({@code PurchaseInvoiceService}/
 * {@code SalesInvoiceService}) zaten {@code baseUnitQuantity()} kullanıyordu; yalnızca bu İrsaliye
 * yolu atlanmıştı.
 */
@SpringBootTest
@Transactional
class WmsAutoDraftUnitMultiplierTest {

    private static final Long COMPANY = 1L;

    @Autowired WmsAutoDraftListener listener;
    @Autowired ProductRepository productRepository;
    @Autowired WarehouseRepository warehouseRepository;
    @Autowired DeliveryNoteRepository deliveryNoteRepository;
    @Autowired WmsInboundHeaderRepository inboundHeaderRepository;

    private long seq = System.nanoTime() % 100000;

    @Test
    void deliveryNoteWithSecondaryUnitMultiplier_wmsDraftUsesBaseUnitQuantity() {
        Product p = new Product();
        p.setCompanyId(COMPANY);
        p.setStockCode("UNITMULT-" + (seq++));
        p.setProductName("Unit Multiplier Test Urun");
        p.setUnit("ADET");
        p.setCurrentStock(BigDecimal.ZERO);
        p = productRepository.save(p);

        Warehouse w = new Warehouse();
        w.setCompanyId(COMPANY);
        w.setWarehouseName("UnitMult Depo " + (seq++));
        w.setWarehouseType(WarehouseType.FIXED);
        w.setHasInboundStaging(true);
        w.setInboundTriggerType(WmsTriggerType.FIRST_DOCUMENT);
        w = warehouseRepository.save(w);

        DeliveryNote dn = new DeliveryNote();
        dn.setCompanyId(COMPANY);
        dn.setDirection(Direction.PURCHASE);
        dn.setDeliveryNoteNumber("UNITMULT-IRS-" + (seq++));
        dn.setPartyType(PartyType.SUPPLIER);
        dn.setPartyId(1L);
        dn.setWarehouseId(w.getId());
        dn.setDeliveryDate(LocalDate.now());
        dn.setCreatedBy(1L);
        DeliveryNoteItem it = new DeliveryNoteItem();
        it.setProductId(p.getId());
        // 3 KOLİ, her koli 12 ADET - gerçek stok etkisi 36 ADET olmalı.
        it.setQuantity(new BigDecimal("3.000"));
        it.setUnitMultiplier(new BigDecimal("12"));
        it.setDeliveryNote(dn);
        dn.getItems().add(it);
        dn = deliveryNoteRepository.save(dn);

        DomainEvent event = DomainEvent.of(DomainEventType.DELIVERY_NOTE_CREATED, COMPANY,
                Map.of("deliveryNoteId", dn.getId()));
        Long wid = w.getId();
        listener.publish(event);

        var draft = inboundHeaderRepository.findByCompanyIdOrderByIdDesc(COMPANY).stream()
                .filter(h -> wid.equals(h.getWarehouseId()))
                .findFirst().orElseThrow();

        // BUG fixed: eskiden burada 3.000 (girilen birim, YANLIŞ) olurdu.
        assertThat(draft.getItems().get(0).getExpectedQty()).isEqualByComparingTo("36");
    }
}
