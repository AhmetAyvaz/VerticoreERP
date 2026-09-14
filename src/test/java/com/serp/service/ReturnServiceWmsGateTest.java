package com.serp.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.serp.domain.common.Direction;
import com.serp.domain.common.PartyType;
import com.serp.domain.inventory.Product;
import com.serp.domain.inventory.Warehouse;
import com.serp.domain.inventory.WarehouseType;
import com.serp.domain.returns.CreditNote;
import com.serp.domain.returns.CreditNoteItem;
import com.serp.domain.sales.Customer;
import com.serp.repository.CreditNoteRepository;
import com.serp.repository.CustomerRepository;
import com.serp.repository.ProductRepository;
import com.serp.repository.WarehouseRepository;
import com.serp.repository.WmsDocumentRelationRepository;
import com.serp.service.wms.WmsInboundService;
import java.math.BigDecimal;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. PROGRESS madde 178 - canlı bulgu (bug-hunting fork'u): {@link ReturnService}, madde
 * 163'teki WMS Mal Kabul/Sevkiyat staging gate'inden TAMAMEN habersizdi - Mal Kabul zemini açık
 * bir depoda bir Satış İadesi onaylandığında stoğu KENDİSİ doğrudan uyguluyordu, hiçbir WMS
 * taslağı doğurmadan (oturumun en ilk bugının, madde 163'ün, birebir aynısı - dördüncü bir belge
 * türünde).
 */
@SpringBootTest
@Transactional
class ReturnServiceWmsGateTest {

    private static final Long COMPANY = 1L;

    @Autowired ReturnService returnService;
    @Autowired ProductRepository productRepository;
    @Autowired WarehouseRepository warehouseRepository;
    @Autowired CustomerRepository customerRepository;
    @Autowired CreditNoteRepository creditNoteRepository;
    @Autowired WmsDocumentRelationRepository documentRelationRepository;
    @Autowired WmsInboundService wmsInboundService;

    private long seq = System.nanoTime() % 100000;

    @Test
    void salesReturn_onInboundStagingWarehouse_deferStockToWmsKabul() {
        Product p = persistProduct();
        Warehouse w = persistWarehouse(true, false);
        Customer c = persistCustomer();

        CreditNote cn = new CreditNote();
        cn.setCompanyId(COMPANY);
        cn.setDirection(Direction.SALES);
        cn.setCreditNoteNumber("M178-IADE-" + (seq++));
        cn.setPartyType(PartyType.CUSTOMER);
        cn.setPartyId(c.getId());
        cn.setWarehouseId(w.getId());
        cn.setCreditNoteDate(LocalDate.now());
        BigDecimal qty = new BigDecimal("6");
        BigDecimal price = new BigDecimal("50");
        BigDecimal net = qty.multiply(price);
        cn.setNetTotal(net);
        cn.setVatTotal(net.multiply(new BigDecimal("0.20")));
        cn.setGrandTotal(net.multiply(new BigDecimal("1.20")));
        CreditNoteItem item = new CreditNoteItem();
        item.setProductId(p.getId());
        item.setQuantity(qty);
        item.setUnitPrice(price);
        item.setVatRate(new BigDecimal("20"));
        item.setLineTotal(net.multiply(new BigDecimal("1.20")));
        item.setCreditNote(cn);
        cn.getItems().add(item);
        CreditNote saved = creditNoteRepository.save(cn);

        returnService.approve(saved.getId(), 1L);

        // BUG fixed: onay stoğu KENDİSİ artırmamalı (Mal Kabul'e ertelenmiş).
        assertThat(productRepository.findById(p.getId()).orElseThrow().getCurrentStock())
                .isEqualByComparingTo(BigDecimal.ZERO);

        var relations = documentRelationRepository.findByRelatedDocumentTypeAndRelatedDocumentId("CREDIT_NOTE", saved.getId());
        assertThat(relations).hasSize(1);
        var draftHeader = wmsInboundService.get(COMPANY, relations.get(0).getInboundId());
        assertThat(draftHeader.getStatus().name()).isEqualTo("PENDING");
        assertThat(draftHeader.getItems()).hasSize(1);
        assertThat(draftHeader.getItems().get(0).getExpectedQty()).isEqualByComparingTo("6");

        wmsInboundService.setAcceptedQuantity(COMPANY, draftHeader.getId(), draftHeader.getItems().get(0).getId(), qty);
        wmsInboundService.complete(COMPANY, draftHeader.getId());

        assertThat(productRepository.findById(p.getId()).orElseThrow().getCurrentStock())
                .isEqualByComparingTo("6");
    }

    @Test
    void salesReturn_onNormalWarehouse_stillAppliesStockDirectlyAndSyncsLocation() {
        Product p = persistProduct();
        Warehouse w = persistWarehouse(false, false);
        w.setIsLocationRequired(true);
        warehouseRepository.save(w);
        Customer c = persistCustomer();

        CreditNote cn = new CreditNote();
        cn.setCompanyId(COMPANY);
        cn.setDirection(Direction.SALES);
        cn.setCreditNoteNumber("M178-IADE-" + (seq++));
        cn.setPartyType(PartyType.CUSTOMER);
        cn.setPartyId(c.getId());
        cn.setWarehouseId(w.getId());
        cn.setCreditNoteDate(LocalDate.now());
        BigDecimal qty = new BigDecimal("4");
        BigDecimal price = new BigDecimal("50");
        BigDecimal net = qty.multiply(price);
        cn.setNetTotal(net);
        cn.setVatTotal(net.multiply(new BigDecimal("0.20")));
        cn.setGrandTotal(net.multiply(new BigDecimal("1.20")));
        CreditNoteItem item = new CreditNoteItem();
        item.setProductId(p.getId());
        item.setQuantity(qty);
        item.setUnitPrice(price);
        item.setVatRate(new BigDecimal("20"));
        item.setLineTotal(net.multiply(new BigDecimal("1.20")));
        item.setCreditNote(cn);
        cn.getItems().add(item);
        CreditNote saved = creditNoteRepository.save(cn);

        returnService.approve(saved.getId(), 1L);

        assertThat(productRepository.findById(p.getId()).orElseThrow().getCurrentStock())
                .isEqualByComparingTo("4");
        assertThat(documentRelationRepository.findByRelatedDocumentTypeAndRelatedDocumentId("CREDIT_NOTE", saved.getId()))
                .isEmpty();
    }

    private Product persistProduct() {
        Product product = new Product();
        product.setCompanyId(COMPANY);
        product.setStockCode("M178-" + (seq++));
        product.setProductName("Test Urun M178");
        product.setUnit("ADET");
        product.setCurrentStock(BigDecimal.ZERO);
        return productRepository.save(product);
    }

    private Customer persistCustomer() {
        Customer customer = new Customer();
        customer.setCompanyId(COMPANY);
        customer.setCustomerCode("M178-CUS-" + (seq++));
        customer.setCompanyName("Test Musteri M178");
        return customerRepository.save(customer);
    }

    private Warehouse persistWarehouse(boolean hasInboundStaging, boolean hasOutboundStaging) {
        Warehouse warehouse = new Warehouse();
        warehouse.setCompanyId(COMPANY);
        warehouse.setWarehouseName("M178 Depo " + (seq++));
        warehouse.setWarehouseType(WarehouseType.FIXED);
        warehouse.setHasInboundStaging(hasInboundStaging);
        warehouse.setHasOutboundStaging(hasOutboundStaging);
        return warehouseRepository.save(warehouse);
    }
}
