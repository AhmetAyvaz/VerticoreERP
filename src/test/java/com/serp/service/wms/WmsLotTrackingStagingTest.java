package com.serp.service.wms;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.serp.domain.inventory.Product;
import com.serp.domain.inventory.StockLot;
import com.serp.domain.inventory.StockVoucher;
import com.serp.domain.inventory.StockVoucherItem;
import com.serp.domain.inventory.StockVoucherType;
import com.serp.domain.inventory.Warehouse;
import com.serp.domain.inventory.WarehouseType;
import com.serp.repository.ProductRepository;
import com.serp.repository.StockLotRepository;
import com.serp.repository.WarehouseRepository;
import com.serp.repository.WmsDocumentRelationRepository;
import com.serp.service.BusinessRuleViolationException;
import com.serp.service.StockVoucherService;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. PROGRESS madde 168 - canlı bulgu: {@link WmsStagingGateService} madde 163'te İrsaliye/Fatura/
 * Fiş'in KENDİ stok+lot hareketini stok gate'i açık depolarda tamamen erteliyor, ancak WMS Mal Kabul/
 * Sevkiyat fişleri (madde 141) lot/seri/SKT alanlarını HİÇ taşımıyordu - bu regresyonu doğrular ve
 * bu FAZ'ın düzeltmesini (lot alanları + StockLotService.receive/issue çağrıları) kanıtlar.
 */
@SpringBootTest
@Transactional
class WmsLotTrackingStagingTest {

    private static final Long COMPANY = 1L;

    @Autowired StockVoucherService stockVoucherService;
    @Autowired ProductRepository productRepository;
    @Autowired WarehouseRepository warehouseRepository;
    @Autowired WmsDocumentRelationRepository documentRelationRepository;
    @Autowired WmsInboundService wmsInboundService;
    @Autowired WmsOutboundService wmsOutboundService;
    @Autowired StockLotRepository stockLotRepository;

    private long seq = System.nanoTime() % 100000;

    @Test
    void lotTrackedProduct_openingVoucherIn_onStagingWarehouse_lotAppliedAtWmsComplete() {
        Product p = persistProduct("LOT");
        Warehouse w = persistWarehouse(true, false);

        StockVoucher draft = new StockVoucher();
        draft.setVoucherType(StockVoucherType.OPENING);
        draft.setDirection("IN");
        draft.setWarehouseId(w.getId());
        draft.setVoucherDate(LocalDate.now());
        StockVoucherItem item = new StockVoucherItem();
        item.setProductId(p.getId());
        item.setQuantity(new BigDecimal("10"));
        item.setLotNo("PARTI-001");
        StockVoucher saved = stockVoucherService.create(COMPANY, 1L, draft, List.of(item));
        stockVoucherService.approve(COMPANY, saved.getId(), 1L);

        // Onay anında henüz hiçbir lot kaydı oluşmamalı - Mal Kabul'e ertelendi.
        assertThat(stockLotRepository.findByCompanyIdAndProductIdOrderByExpiryDateAscIdAsc(COMPANY, p.getId())).isEmpty();

        var relations = documentRelationRepository.findByRelatedDocumentTypeAndRelatedDocumentId("STOCK_VOUCHER", saved.getId());
        var draftHeader = wmsInboundService.get(COMPANY, relations.get(0).getInboundId());
        var draftItem = draftHeader.getItems().get(0);
        assertThat(draftItem.getLotNo()).isEqualTo("PARTI-001");

        wmsInboundService.setAcceptedQuantity(COMPANY, draftHeader.getId(), draftItem.getId(), new BigDecimal("10"));
        wmsInboundService.complete(COMPANY, draftHeader.getId());

        List<StockLot> lots = stockLotRepository.findByCompanyIdAndProductIdOrderByExpiryDateAscIdAsc(COMPANY, p.getId());
        assertThat(lots).hasSize(1);
        assertThat(lots.get(0).getLotNo()).isEqualTo("PARTI-001");
        assertThat(lots.get(0).getQtyOnHand()).isEqualByComparingTo("10");
        assertThat(productRepository.findById(p.getId()).orElseThrow().getCurrentStock())
                .isEqualByComparingTo("10");
    }

    /** bkz. sınıf yorumu - kaynak belgede (Açılış Fişi kaleminde) lot bilgisi hiç girilmemişse, depo
     * görevlisi Mal Kabul ekranında kabul miktarıyla birlikte lot/SKT girebilmeli (yeni overload). */
    @Test
    void lotTrackedProduct_missingLotAtSource_canBeEnteredByWarehouseWorkerAtAcceptance() {
        Product p = persistProduct("LOT_EXPIRY");
        Warehouse w = persistWarehouse(true, false);

        StockVoucher draft = new StockVoucher();
        draft.setVoucherType(StockVoucherType.OPENING);
        draft.setDirection("IN");
        draft.setWarehouseId(w.getId());
        draft.setVoucherDate(LocalDate.now());
        StockVoucherItem item = new StockVoucherItem();
        item.setProductId(p.getId());
        item.setQuantity(new BigDecimal("6"));
        StockVoucher saved = stockVoucherService.create(COMPANY, 1L, draft, List.of(item));
        stockVoucherService.approve(COMPANY, saved.getId(), 1L);

        var relations = documentRelationRepository.findByRelatedDocumentTypeAndRelatedDocumentId("STOCK_VOUCHER", saved.getId());
        var draftHeader = wmsInboundService.get(COMPANY, relations.get(0).getInboundId());
        var draftItem = draftHeader.getItems().get(0);
        assertThat(draftItem.getLotNo()).isNull();

        // Depo görevlisi Mal Kabul ekranında lot + SKT girer.
        wmsInboundService.setAcceptedQuantity(COMPANY, draftHeader.getId(), draftItem.getId(), new BigDecimal("6"),
                "PARTI-WORKER-1", null, null, LocalDate.now().plusMonths(6), null);

        // Lot/SKT girilmeden complete() çağrılsaydı StockLotService zorunlu alan hatasıyla reddederdi -
        // burada zaten girildiği için sorunsuz tamamlanmalı.
        wmsInboundService.complete(COMPANY, draftHeader.getId());

        List<StockLot> lots = stockLotRepository.findByCompanyIdAndProductIdOrderByExpiryDateAscIdAsc(COMPANY, p.getId());
        assertThat(lots).hasSize(1);
        assertThat(lots.get(0).getLotNo()).isEqualTo("PARTI-WORKER-1");
        assertThat(lots.get(0).getExpiryDate()).isEqualTo(LocalDate.now().plusMonths(6));
    }

    /** bkz. sınıf yorumu - lot/SKT takipli üründe hiç lot girilmeden complete() çağrılırsa (ne
     * kaynak belgede ne de Mal Kabul ekranında) StockLotService kendi zorunlu-alan kontrolünü
     * uygulamalı - artık staging'de bu kontrol sessizce atlanmıyor. */
    @Test
    void lotTrackedProduct_noLotAnywhere_wmsCompleteRejectsWithBusinessRule() {
        Product p = persistProduct("LOT");
        Warehouse w = persistWarehouse(true, false);

        StockVoucher draft = new StockVoucher();
        draft.setVoucherType(StockVoucherType.OPENING);
        draft.setDirection("IN");
        draft.setWarehouseId(w.getId());
        draft.setVoucherDate(LocalDate.now());
        StockVoucherItem item = new StockVoucherItem();
        item.setProductId(p.getId());
        item.setQuantity(new BigDecimal("4"));
        StockVoucher saved = stockVoucherService.create(COMPANY, 1L, draft, List.of(item));
        stockVoucherService.approve(COMPANY, saved.getId(), 1L);

        var relations = documentRelationRepository.findByRelatedDocumentTypeAndRelatedDocumentId("STOCK_VOUCHER", saved.getId());
        var draftHeader = wmsInboundService.get(COMPANY, relations.get(0).getInboundId());
        var draftItem = draftHeader.getItems().get(0);

        wmsInboundService.setAcceptedQuantity(COMPANY, draftHeader.getId(), draftItem.getId(), new BigDecimal("4"));

        assertThatThrownBy(() -> wmsInboundService.complete(COMPANY, draftHeader.getId()))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("Lot/Parti No zorunlu");
    }

    @Test
    void lotTrackedProduct_openingVoucherOut_onStagingWarehouse_fefoConsumedAtWmsDispatch() {
        Product p = persistProduct("LOT");
        Warehouse w = persistWarehouse(false, true);

        // Depoda önceden bir lot oluştur (staging dışı - doğrudan repository ile).
        StockLot existing = new StockLot();
        existing.setCompanyId(COMPANY);
        existing.setProductId(p.getId());
        existing.setWarehouseId(w.getId());
        existing.setLotNo("ESKI-PARTI");
        existing.setQtyOnHand(new BigDecimal("15"));
        existing.setStatus("ACTIVE");
        stockLotRepository.save(existing);
        p.setCurrentStock(new BigDecimal("15"));
        productRepository.save(p);

        StockVoucher draft = new StockVoucher();
        draft.setVoucherType(StockVoucherType.OPENING);
        draft.setDirection("OUT");
        draft.setWarehouseId(w.getId());
        draft.setVoucherDate(LocalDate.now());
        StockVoucherItem item = new StockVoucherItem();
        item.setProductId(p.getId());
        item.setQuantity(new BigDecimal("5"));
        StockVoucher saved = stockVoucherService.create(COMPANY, 1L, draft, List.of(item));
        stockVoucherService.approve(COMPANY, saved.getId(), 1L);

        var relations = documentRelationRepository.findByRelatedDocumentTypeAndRelatedDocumentId("STOCK_VOUCHER", saved.getId());
        var draftHeader = wmsOutboundService.get(COMPANY, relations.get(0).getOutboundId());

        var dispatched = wmsOutboundService.dispatch(COMPANY, draftHeader.getId(), null, "34TEST01");

        assertThat(dispatched.getItems().get(0).getLotNo()).isEqualTo("ESKI-PARTI");
        StockLot afterDispatch = stockLotRepository.findByCompanyIdAndProductIdOrderByExpiryDateAscIdAsc(COMPANY, p.getId())
                .get(0);
        assertThat(afterDispatch.getQtyOnHand()).isEqualByComparingTo("10");
        assertThat(productRepository.findById(p.getId()).orElseThrow().getCurrentStock())
                .isEqualByComparingTo("10");
    }

    private Product persistProduct(String trackingType) {
        Product product = new Product();
        product.setCompanyId(COMPANY);
        product.setStockCode("LOTWMS-" + (seq++));
        product.setProductName("Test Ürün LOTWMS");
        product.setUnit("ADET");
        product.setCurrentStock(BigDecimal.ZERO);
        product.setTrackingType(trackingType);
        product.setPurchasePrice(BigDecimal.TEN);
        return productRepository.save(product);
    }

    private Warehouse persistWarehouse(boolean hasInboundStaging, boolean hasOutboundStaging) {
        Warehouse warehouse = new Warehouse();
        warehouse.setCompanyId(COMPANY);
        warehouse.setWarehouseName("LOTWMS Depo " + (seq++));
        warehouse.setWarehouseType(WarehouseType.FIXED);
        warehouse.setHasInboundStaging(hasInboundStaging);
        warehouse.setHasOutboundStaging(hasOutboundStaging);
        return warehouseRepository.save(warehouse);
    }
}
