package com.serp.service.wms;

import static org.assertj.core.api.Assertions.assertThat;

import com.serp.domain.common.Direction;
import com.serp.domain.common.PartyType;
import com.serp.domain.deliverynote.DeliveryNote;
import com.serp.domain.deliverynote.DeliveryNoteItem;
import com.serp.domain.inventory.Product;
import com.serp.domain.inventory.Warehouse;
import com.serp.domain.inventory.WarehouseType;
import com.serp.domain.purchase.Supplier;
import com.serp.domain.sales.Customer;
import com.serp.domain.wms.WmsInboundHeader;
import com.serp.domain.wms.WmsOutboundHeader;
import com.serp.domain.wms.WmsTriggerType;
import com.serp.repository.CustomerRepository;
import com.serp.repository.DeliveryNoteRepository;
import com.serp.repository.ProductRepository;
import com.serp.repository.SupplierRepository;
import com.serp.repository.WarehouseRepository;
import com.serp.repository.WmsInboundHeaderRepository;
import com.serp.repository.WmsOutboundHeaderRepository;
import com.serp.service.DeliveryNoteService;
import com.serp.service.DocumentChainService;
import com.serp.web.dto.DocumentChainDto;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. PROGRESS madde 141 FAZ 4 - İrsaliye oluşunca (staging açık depoda) otomatik TASLAK WMS
 * fişi doğması + "Bağlı Belgeler" zincirinin WMS_INBOUND/WMS_OUTBOUND'u da kapsaması.
 * **Regresyon:** staging KAPALI bir depoda hiçbir WMS fişi doğmamalı (mevcut İrsaliye akışı bu
 * event'in yayınından tamamen bağımsız kalmalı) - bkz. {@code otherRegressionTests} paketindeki
 * mevcut {@code DocumentChainService} testleri de bu commit ile hâlâ yeşil olmalıdır.
 */
@SpringBootTest
@Transactional
class Madde141WmsChainAndTriggerTest {

    private static final Long COMPANY = 1L;

    @Autowired DeliveryNoteService deliveryNoteService;
    @Autowired DeliveryNoteRepository deliveryNoteRepository;
    @Autowired WarehouseRepository warehouseRepository;
    @Autowired ProductRepository productRepository;
    @Autowired CustomerRepository customerRepository;
    @Autowired SupplierRepository supplierRepository;
    @Autowired WmsInboundHeaderRepository wmsInboundHeaderRepository;
    @Autowired WmsOutboundHeaderRepository wmsOutboundHeaderRepository;
    @Autowired DocumentChainService documentChainService;

    private long seq = System.nanoTime() % 100000;

    private Warehouse warehouse(boolean inboundStaging, boolean outboundStaging) {
        Warehouse w = new Warehouse();
        w.setCompanyId(COMPANY);
        w.setWarehouseName("M141Trig Depo " + (seq++));
        w.setWarehouseType(WarehouseType.FIXED);
        w.setHasInboundStaging(inboundStaging);
        w.setInboundTriggerType(WmsTriggerType.FIRST_DOCUMENT);
        w.setHasOutboundStaging(outboundStaging);
        w.setOutboundTriggerType(WmsTriggerType.FIRST_DOCUMENT);
        return warehouseRepository.save(w);
    }

    private Product product() {
        Product p = new Product();
        p.setCompanyId(COMPANY);
        p.setStockCode("M141T-" + (seq++));
        p.setProductName("M141 Tetik Ürünü");
        p.setUnit("ADET");
        p.setCurrentStock(new BigDecimal("100"));
        return productRepository.save(p);
    }

    private Customer customer() {
        Customer c = new Customer();
        c.setCompanyId(COMPANY);
        c.setCustomerCode("M141T-" + (seq++));
        c.setCompanyName("M141 Test Müşteri");
        return customerRepository.save(c);
    }

    private Supplier supplier() {
        Supplier s = new Supplier();
        s.setCompanyId(COMPANY);
        s.setSupplierCode("M141T-" + (seq++));
        s.setCompanyName("M141 Test Tedarikçi");
        return supplierRepository.save(s);
    }

    private DeliveryNote deliveryNote(Direction dir, PartyType partyType, Long partyId, Long warehouseId, Long productId) {
        DeliveryNote dn = new DeliveryNote();
        dn.setCompanyId(COMPANY);
        dn.setDirection(dir);
        dn.setDeliveryNoteNumber("M141TRIG-" + (seq++));
        dn.setPartyType(partyType);
        dn.setPartyId(partyId);
        dn.setWarehouseId(warehouseId);
        dn.setDeliveryDate(LocalDate.now());
        DeliveryNoteItem item = new DeliveryNoteItem();
        item.setProductId(productId);
        item.setQuantity(new BigDecimal("5"));
        item.setUnitPrice(new BigDecimal("10"));
        item.setDeliveryNote(dn);
        dn.getItems().add(item);
        return deliveryNoteService.create(dn);
    }

    @Test
    void purchaseDeliveryNote_inboundStagingEnabled_autoCreatesDraftInbound_andChainLinksBoth() {
        Warehouse w = warehouse(true, false);
        Product p = product();
        Supplier s = supplier();
        DeliveryNote dn = deliveryNote(Direction.PURCHASE, PartyType.SUPPLIER, s.getId(), w.getId(), p.getId());

        List<WmsInboundHeader> created = wmsInboundHeaderRepository.findByCompanyIdOrderByIdDesc(COMPANY);
        WmsInboundHeader auto = created.stream().filter(h -> h.getNotes() != null && h.getNotes().contains(dn.getDeliveryNoteNumber()))
                .findFirst().orElseThrow(() -> new AssertionError("Otomatik Mal Kabul fişi oluşmadı"));
        assertThat(auto.getStatus().name()).isEqualTo("PENDING");
        assertThat(auto.getWarehouseId()).isEqualTo(w.getId());

        DocumentChainDto chainFromInbound = documentChainService.chain(COMPANY, DocumentChainService.WMS_INBOUND, auto.getId());
        assertThat(chainFromInbound.getNodes()).anyMatch(n -> n.getType().equals(DocumentChainService.DELIVERY_NOTE) && n.getId().equals(dn.getId()));

        DocumentChainDto chainFromDn = documentChainService.chain(COMPANY, DocumentChainService.DELIVERY_NOTE, dn.getId());
        assertThat(chainFromDn.getNodes()).anyMatch(n -> n.getType().equals(DocumentChainService.WMS_INBOUND) && n.getId().equals(auto.getId()));
    }

    @Test
    void salesDeliveryNote_outboundStagingEnabled_autoCreatesDraftOutbound() {
        Warehouse w = warehouse(false, true);
        Product p = product();
        Customer c = customer();
        DeliveryNote dn = deliveryNote(Direction.SALES, PartyType.CUSTOMER, c.getId(), w.getId(), p.getId());

        List<WmsOutboundHeader> created = wmsOutboundHeaderRepository.findByCompanyIdOrderByIdDesc(COMPANY);
        WmsOutboundHeader auto = created.stream().filter(h -> h.getNotes() != null && h.getNotes().contains(dn.getDeliveryNoteNumber()))
                .findFirst().orElseThrow(() -> new AssertionError("Otomatik Sevkiyat fişi oluşmadı"));
        assertThat(auto.getStatus().name()).isEqualTo("PENDING");
        assertThat(auto.getWarehouseId()).isEqualTo(w.getId());
    }

    @Test
    void deliveryNote_noStagingWarehouse_doesNotCreateAnyWmsDraft_regressionSafe() {
        Warehouse w = warehouse(false, false);
        Product p = product();
        Customer c = customer();
        long inboundBefore = wmsInboundHeaderRepository.count();
        long outboundBefore = wmsOutboundHeaderRepository.count();

        DeliveryNote dn = deliveryNote(Direction.SALES, PartyType.CUSTOMER, c.getId(), w.getId(), p.getId());

        assertThat(dn.getId()).isNotNull();
        assertThat(wmsInboundHeaderRepository.count()).isEqualTo(inboundBefore);
        assertThat(wmsOutboundHeaderRepository.count()).isEqualTo(outboundBefore);
    }
}
