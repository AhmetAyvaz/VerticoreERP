package com.serp.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.serp.domain.inventory.Product;
import com.serp.domain.inventory.StockVoucher;
import com.serp.domain.inventory.StockVoucherItem;
import com.serp.domain.inventory.StockVoucherStatus;
import com.serp.domain.inventory.StockVoucherType;
import com.serp.domain.inventory.Warehouse;
import com.serp.domain.inventory.WarehouseType;
import com.serp.repository.ProductRepository;
import com.serp.repository.WarehouseRepository;
import com.serp.repository.WmsDocumentRelationRepository;
import com.serp.service.wms.WmsInboundService;
import com.serp.service.wms.WmsOutboundService;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. sohbet geçmişi - kullanıcı Mal Kabul zorunlu bir depoda "Stok Giriş Fişi" (OPENING
 * yön=IN) ile ürün girişi yaptığında Mal Kabul listesine hiç düşmediğini, stoğun doğrudan
 * arttığını bildirdi - StockVoucherService, madde 163'te kurulan WmsStagingGateService'ten
 * tamamen habersizdi (4. bir giriş noktası).
 */
@SpringBootTest
@Transactional
class StockVoucherWmsGateTest {

    private static final Long COMPANY = 1L;

    @Autowired StockVoucherService stockVoucherService;
    @Autowired ProductRepository productRepository;
    @Autowired WarehouseRepository warehouseRepository;
    @Autowired WmsDocumentRelationRepository documentRelationRepository;
    @Autowired WmsInboundService wmsInboundService;
    @Autowired WmsOutboundService wmsOutboundService;

    private long seq = System.nanoTime() % 100000;

    @Test
    void openingVoucherIn_onInboundStagingWarehouse_deferStockToWmsKabul() {
        Product p = persistProduct(BigDecimal.ZERO);
        Warehouse w = persistWarehouse(true, false);

        StockVoucher draft = new StockVoucher();
        draft.setVoucherType(StockVoucherType.OPENING);
        draft.setDirection("IN");
        draft.setWarehouseId(w.getId());
        draft.setVoucherDate(LocalDate.now());
        StockVoucherItem item = new StockVoucherItem();
        item.setProductId(p.getId());
        item.setQuantity(new BigDecimal("12"));
        StockVoucher saved = stockVoucherService.create(COMPANY, 1L, draft, List.of(item));

        stockVoucherService.approve(COMPANY, saved.getId(), 1L);

        // BUG fixed: onay stoğu KENDİSİ artırmamalı (Mal Kabul'e ertelenmiş).
        assertThat(productRepository.findById(p.getId()).orElseThrow().getCurrentStock())
                .isEqualByComparingTo(BigDecimal.ZERO);

        var relations = documentRelationRepository.findByRelatedDocumentTypeAndRelatedDocumentId("STOCK_VOUCHER", saved.getId());
        assertThat(relations).hasSize(1);
        var draftHeader = wmsInboundService.get(COMPANY, relations.get(0).getInboundId());
        assertThat(draftHeader.getStatus().name()).isEqualTo("PENDING");
        assertThat(draftHeader.getItems()).hasSize(1);
        assertThat(draftHeader.getItems().get(0).getExpectedQty()).isEqualByComparingTo("12");

        wmsInboundService.setAcceptedQuantity(COMPANY, draftHeader.getId(), draftHeader.getItems().get(0).getId(), new BigDecimal("12"));
        wmsInboundService.complete(COMPANY, draftHeader.getId());

        assertThat(productRepository.findById(p.getId()).orElseThrow().getCurrentStock())
                .isEqualByComparingTo("12");
    }

    @Test
    void openingVoucherOut_onOutboundStagingWarehouse_deferStockToWmsSevkiyat() {
        Product p = persistProduct(new BigDecimal("30"));
        Warehouse w = persistWarehouse(false, true);

        StockVoucher draft = new StockVoucher();
        draft.setVoucherType(StockVoucherType.OPENING);
        draft.setDirection("OUT");
        draft.setWarehouseId(w.getId());
        draft.setVoucherDate(LocalDate.now());
        StockVoucherItem item = new StockVoucherItem();
        item.setProductId(p.getId());
        item.setQuantity(new BigDecimal("8"));
        StockVoucher saved = stockVoucherService.create(COMPANY, 1L, draft, List.of(item));

        stockVoucherService.approve(COMPANY, saved.getId(), 1L);

        assertThat(productRepository.findById(p.getId()).orElseThrow().getCurrentStock())
                .isEqualByComparingTo("30");

        var relations = documentRelationRepository.findByRelatedDocumentTypeAndRelatedDocumentId("STOCK_VOUCHER", saved.getId());
        assertThat(relations).hasSize(1);
        var draftHeader = wmsOutboundService.get(COMPANY, relations.get(0).getOutboundId());
        assertThat(draftHeader.getStatus().name()).isEqualTo("PENDING");

        wmsOutboundService.dispatch(COMPANY, draftHeader.getId(), null, "34TEST00");

        assertThat(productRepository.findById(p.getId()).orElseThrow().getCurrentStock())
                .isEqualByComparingTo("22");
    }

    /** bkz. sınıf yorumu - iptalde de simetrik: ertelenmiş bir OPENING fişi iptal edilince
     * hayalet ters kayıt üretilmemeli, bağlı WMS taslağı kendi reversal'ıyla iptal edilmeli. */
    @Test
    void openingVoucherIn_cancelledBeforeWmsCompletion_cancelsLinkedDraftWithoutPhantomReversal() {
        Product p = persistProduct(BigDecimal.ZERO);
        Warehouse w = persistWarehouse(true, false);

        StockVoucher draft = new StockVoucher();
        draft.setVoucherType(StockVoucherType.OPENING);
        draft.setDirection("IN");
        draft.setWarehouseId(w.getId());
        draft.setVoucherDate(LocalDate.now());
        StockVoucherItem item = new StockVoucherItem();
        item.setProductId(p.getId());
        item.setQuantity(new BigDecimal("5"));
        StockVoucher saved = stockVoucherService.create(COMPANY, 1L, draft, List.of(item));
        stockVoucherService.approve(COMPANY, saved.getId(), 1L);

        stockVoucherService.cancel(COMPANY, saved.getId(), 1L);

        assertThat(productRepository.findById(p.getId()).orElseThrow().getCurrentStock())
                .isEqualByComparingTo(BigDecimal.ZERO);
        var relations = documentRelationRepository.findByRelatedDocumentTypeAndRelatedDocumentId("STOCK_VOUCHER", saved.getId());
        var draftHeader = wmsInboundService.get(COMPANY, relations.get(0).getInboundId());
        assertThat(draftHeader.getStatus().name()).isEqualTo("CANCELLED");
    }

    /** bkz. sınıf yorumu - staging KAPALI bir depoda eski davranış (fiş onayı stoğu doğrudan
     * değiştirir) DEĞİŞMEMELİ. */
    @Test
    void openingVoucherIn_onNormalWarehouse_stillAppliesStockDirectly() {
        Product p = persistProduct(BigDecimal.ZERO);
        Warehouse w = persistWarehouse(false, false);

        StockVoucher draft = new StockVoucher();
        draft.setVoucherType(StockVoucherType.OPENING);
        draft.setDirection("IN");
        draft.setWarehouseId(w.getId());
        draft.setVoucherDate(LocalDate.now());
        StockVoucherItem item = new StockVoucherItem();
        item.setProductId(p.getId());
        item.setQuantity(new BigDecimal("7"));
        StockVoucher saved = stockVoucherService.create(COMPANY, 1L, draft, List.of(item));

        StockVoucher approved = stockVoucherService.approve(COMPANY, saved.getId(), 1L);
        assertThat(approved.getStatus()).isEqualTo(StockVoucherStatus.APPROVED);
        assertThat(productRepository.findById(p.getId()).orElseThrow().getCurrentStock())
                .isEqualByComparingTo("7");
        assertThat(documentRelationRepository.findByRelatedDocumentTypeAndRelatedDocumentId("STOCK_VOUCHER", saved.getId()))
                .isEmpty();
    }

    private Product persistProduct(BigDecimal initialStock) {
        Product product = new Product();
        product.setCompanyId(COMPANY);
        product.setStockCode("SVWMS-" + (seq++));
        product.setProductName("Test Ürün SVWMS");
        product.setUnit("ADET");
        product.setCurrentStock(initialStock);
        product.setPurchasePrice(BigDecimal.TEN);
        return productRepository.save(product);
    }

    private Warehouse persistWarehouse(boolean hasInboundStaging, boolean hasOutboundStaging) {
        Warehouse warehouse = new Warehouse();
        warehouse.setCompanyId(COMPANY);
        warehouse.setWarehouseName("SVWMS Depo " + (seq++));
        warehouse.setWarehouseType(WarehouseType.FIXED);
        warehouse.setHasInboundStaging(hasInboundStaging);
        warehouse.setHasOutboundStaging(hasOutboundStaging);
        return warehouseRepository.save(warehouse);
    }
}
