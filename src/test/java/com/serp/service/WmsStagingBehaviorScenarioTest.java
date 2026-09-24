package com.serp.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.lenient;

import com.serp.domain.common.PartyType;
import com.serp.domain.deliverynote.DeliveryNote;
import com.serp.domain.deliverynote.DeliveryNoteItem;
import com.serp.domain.common.Direction;
import com.serp.domain.common.DocumentSource;
import com.serp.domain.inventory.Product;
import com.serp.domain.inventory.StockMovementType;
import com.serp.domain.inventory.Warehouse;
import com.serp.domain.inventory.WarehouseLocation;
import com.serp.domain.inventory.WarehouseType;
import com.serp.domain.sales.Customer;
import com.serp.domain.purchase.Supplier;
import com.serp.domain.wms.WmsInboundHeader;
import com.serp.domain.wms.WmsInboundStatus;
import com.serp.domain.wms.WmsOutboundHeader;
import com.serp.domain.wms.WmsOutboundStatus;
import com.serp.domain.wms.WmsTriggerType;
import com.serp.events.DomainEvent;
import com.serp.events.DomainEventType;
import com.serp.repository.CustomerRepository;
import com.serp.repository.ProductRepository;
import com.serp.repository.SupplierRepository;
import com.serp.repository.WarehouseRepository;
import com.serp.repository.WarehouseStockRepository;
import com.serp.service.einvoice.EInvoiceIntegratorClient;
import com.serp.web.dto.WarehouseDto;
import com.serp.service.wms.WmsAutoDraftListener;
import com.serp.service.wms.WmsInboundService;
import com.serp.service.wms.WmsOutboundService;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.transaction.annotation.Transactional;

/**
 * Depo "Operasyon Kuralları" (Lokasyon Takibi / Girişte Mal Kabul Zemini / Çıkışta Sevkiyat Zemini +
 * Tetikleme Türü) bayraklarının İRSALİYE akışında GERÇEKTE nasıl davrandığını senaryo senaryo
 * belgeleyen davranış testi. Her senaryo kendi deposunu ve ürününü kurar; transaction sonunda geri alınır.
 *
 * <p>NOT: {@code DELIVERY_NOTE_CREATED} olayı normalde commit'ten SONRA dağıtılır (bu testte commit yok),
 * bu yüzden "irsaliye kesildi" anı {@link #irsaliyeKesildi} ile olayı doğrudan {@link WmsAutoDraftListener}'a
 * vererek simüle edilir - üretimdeki sıra birebir aynıdır.
 */
@SpringBootTest
@Transactional
class WmsStagingBehaviorScenarioTest {

    private static final Long COMPANY = 1L;

    @Autowired DeliveryNoteService deliveryNoteService;
    @Autowired WmsAutoDraftListener wmsAutoDraftListener;
    @Autowired WmsOutboundService wmsOutboundService;
    @Autowired WmsInboundService wmsInboundService;
    @Autowired StockMovementService stockMovementService;
    @Autowired WarehouseLocationService warehouseLocationService;
    @Autowired WarehouseService warehouseService;
    @Autowired WarehouseRepository warehouseRepository;
    @Autowired WarehouseStockRepository warehouseStockRepository;
    @Autowired ProductRepository productRepository;
    @Autowired CustomerRepository customerRepository;
    @Autowired SupplierRepository supplierRepository;
    @Autowired EntityManager entityManager;

    @MockBean EInvoiceIntegratorClient eInvoiceIntegratorClient;

    private long seq = System.nanoTime() % 100000;

    // ------------------------------------------------------------------ SENARYOLAR

    @Test
    void hicbirBayrakYok_cikisIrsaliyesiStoguHemenDuser_listeyeGelmez() {
        Warehouse w = warehouse(false, false, WmsTriggerType.FIRST_DOCUMENT, false, WmsTriggerType.FIRST_DOCUMENT);
        Product p = productWithStock(w, "100");

        DeliveryNote dn = irsaliyeKesildi(Direction.SALES, w, p, "10");
        onayla(dn);

        assertThat(depoStok(p, w)).isEqualByComparingTo("90");
        assertThat(cikisListesindeMi(dn)).isFalse();
    }

    @Test
    void sadeceSevkiyatZemini_INVOICE_cikisOnceSevkiyatListesineDuser_sevkedilinceStokDuser() {
        Warehouse w = warehouse(false, false, WmsTriggerType.FIRST_DOCUMENT, true, WmsTriggerType.FIRST_DOCUMENT);
        Product p = productWithStock(w, "100");

        DeliveryNote dn = irsaliyeKesildi(Direction.SALES, w, p, "10");
        // Sevkiyat listesine PENDING taslak düştü.
        WmsOutboundHeader draft = cikisTaslagi(dn);
        assertThat(draft).isNotNull();
        assertThat(draft.getStatus()).isEqualTo(WmsOutboundStatus.PENDING);

        onayla(dn);
        // İrsaliye ONAYLANDI ama stok HÂLÂ düşmedi.
        assertThat(depoStok(p, w)).isEqualByComparingTo("100");

        wmsOutboundService.dispatch(COMPANY, draft.getId(), null, "34TEST34");
        boundary();
        // Depo görevlisi sevk edince düştü.
        assertThat(depoStok(p, w)).isEqualByComparingTo("90");
        assertThat(wmsOutboundService.get(COMPANY, draft.getId()).getStatus()).isEqualTo(WmsOutboundStatus.DISPATCHED);
    }

    /**
     * DÜZELTİLEN HATA: "Tetikleme Türü = Sipariş Onaylandığında (ORDER)" seçeneği ekranda vardı ama hiç
     * uygulanmıyordu - seçilince Sevkiyat Zemini işaretli olsa bile taslak doğmuyor, irsaliye onayı stoğu
     * HEMEN düşürüyordu. Seçenek kaldırıldı; ORDER gönderen eski istemci INVOICE'a çevrilir ve zemin
     * gerçekten devreye girer.
     */
    @Test
    void sevkiyatZemini_eskiIstemciORDERgonderirse_INVOICEyeCevrilir_zeminCalisir() {
        WarehouseDto req = new WarehouseDto();
        req.setWarehouseName("WMS Senaryo ORDER " + (seq++));
        req.setWarehouseType("FIXED");
        req.setHasOutboundStaging(true);
        req.setOutboundTriggerType("ORDER");
        Warehouse w = warehouseService.create(COMPANY, req);
        assertThat(w.getOutboundTriggerType()).isEqualTo(WmsTriggerType.FIRST_DOCUMENT);
        Product p = productWithStock(w, "100");

        DeliveryNote dn = irsaliyeKesildi(Direction.SALES, w, p, "10");
        assertThat(cikisTaslagi(dn)).isNotNull();

        onayla(dn);
        assertThat(depoStok(p, w)).isEqualByComparingTo("100"); // sevkiyat onayını bekliyor
    }

    @Test
    void sadeceMalKabulZemini_INVOICE_girisOnceMalKabulListesineDuser_onaylaninca_stokArtar() {
        Warehouse w = warehouse(false, true, WmsTriggerType.FIRST_DOCUMENT, false, WmsTriggerType.FIRST_DOCUMENT);
        Product p = productWithStock(w, "100");

        DeliveryNote dn = irsaliyeKesildi(Direction.PURCHASE, w, p, "25");
        WmsInboundHeader draft = girisTaslagi(dn);
        assertThat(draft).isNotNull();
        assertThat(draft.getStatus()).isEqualTo(WmsInboundStatus.PENDING);

        onayla(dn);
        assertThat(depoStok(p, w)).isEqualByComparingTo("100"); // giriş irsaliyesi onayı stoğu ARTIRMAZ

        Long itemId = draft.getItems().get(0).getId();
        wmsInboundService.setAcceptedQuantity(COMPANY, draft.getId(), itemId, new BigDecimal("25"));
        wmsInboundService.complete(COMPANY, draft.getId());
        boundary();
        assertThat(depoStok(p, w)).isEqualByComparingTo("125"); // mal kabul tamamlanınca arttı
    }

    @Test
    void sadeceMalKabulZemini_cikisIrsaliyesi_etkilenmez_stokHemenDuser_sevkiyatListesineGelmez() {
        Warehouse w = warehouse(false, true, WmsTriggerType.FIRST_DOCUMENT, false, WmsTriggerType.FIRST_DOCUMENT);
        Product p = productWithStock(w, "100");

        DeliveryNote dn = irsaliyeKesildi(Direction.SALES, w, p, "10");
        onayla(dn);

        assertThat(cikisListesindeMi(dn)).isFalse();
        assertThat(depoStok(p, w)).isEqualByComparingTo("90");
    }

    @Test
    void sadeceSevkiyatZemini_girisIrsaliyesi_etkilenmez_stokHemenArtar_malKabulListesineGelmez() {
        Warehouse w = warehouse(false, false, WmsTriggerType.FIRST_DOCUMENT, true, WmsTriggerType.FIRST_DOCUMENT);
        Product p = productWithStock(w, "100");

        DeliveryNote dn = irsaliyeKesildi(Direction.PURCHASE, w, p, "25");
        onayla(dn);

        assertThat(girisTaslagi(dn)).isNull();
        assertThat(depoStok(p, w)).isEqualByComparingTo("125");
    }

    @Test
    void ikisiBirden_girisVeCikisIkisiDeZemindenGecer() {
        Warehouse w = warehouse(false, true, WmsTriggerType.FIRST_DOCUMENT, true, WmsTriggerType.FIRST_DOCUMENT);
        Product p = productWithStock(w, "100");

        DeliveryNote giris = irsaliyeKesildi(Direction.PURCHASE, w, p, "5");
        DeliveryNote cikis = irsaliyeKesildi(Direction.SALES, w, p, "8");
        onayla(giris);
        onayla(cikis);

        assertThat(girisTaslagi(giris)).isNotNull();
        assertThat(cikisTaslagi(cikis)).isNotNull();
        assertThat(depoStok(p, w)).isEqualByComparingTo("100"); // ikisi de bekliyor
    }

    @Test
    void sadeceLokasyonTakibi_stokAkisiniDegistirmez_amaLokasyonEklemeyiAcar() {
        Warehouse kapali = warehouse(false, false, WmsTriggerType.FIRST_DOCUMENT, false, WmsTriggerType.FIRST_DOCUMENT);
        assertThatThrownBy(() -> warehouseLocationService.save(COMPANY, lokasyon(kapali)))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("Lokasyon Takibi");

        Warehouse acik = warehouse(true, false, WmsTriggerType.FIRST_DOCUMENT, false, WmsTriggerType.FIRST_DOCUMENT);
        assertThat(warehouseLocationService.save(COMPANY, lokasyon(acik)).getId()).isNotNull();

        // Lokasyon takibi TEK başına zemin/staging açmaz: çıkış irsaliyesi stoğu hemen düşürür.
        Product p = productWithStock(acik, "100");
        // Lokasyon takipli depoda stok bir lokasyonda da bulunmalıdır (aksi halde çıkış "Lokasyon stoğu negatife düşemez" der).
        warehouseLocationService.adjustBalanceIfLocationRequired(COMPANY, acik.getId(), p.getId(), new BigDecimal("100"));
        DeliveryNote dn = irsaliyeKesildi(Direction.SALES, acik, p, "10");
        onayla(dn);
        assertThat(cikisListesindeMi(dn)).isFalse();
        assertThat(depoStok(p, acik)).isEqualByComparingTo("90");
    }

    // ------------------------------------------------------------------ YARDIMCILAR

    private void boundary() {
        entityManager.flush();
        entityManager.clear();
    }

    /** İrsaliye oluşturur ve (üretimdeki gibi commit sonrası dağıtılan) DELIVERY_NOTE_CREATED olayını verir. */
    private DeliveryNote irsaliyeKesildi(Direction direction, Warehouse w, Product p, String qty) {
        lenient().when(eInvoiceIntegratorClient.send(anyLong(), any(), any(), any()))
                .thenReturn(new EInvoiceIntegratorClient.IntegratorSendResult(true, 200, "<ok/>", null));
        DeliveryNote dn = new DeliveryNote();
        dn.setCompanyId(COMPANY);
        dn.setDirection(direction);
        dn.setDeliveryNoteNumber("WMS-SCN-" + (seq++));
        dn.setWarehouseId(w.getId());
        dn.setDeliveryDate(LocalDate.now());
        dn.setSource(DocumentSource.STANDARD);
        if (direction == Direction.SALES) {
            dn.setPartyType(PartyType.CUSTOMER);
            dn.setPartyId(customer().getId());
            dn.setVehiclePlate("34TEST34");
            dn.setCarrierTaxNumber("11111111111");
            dn.setActualShipDate(java.time.LocalDateTime.now());
        } else {
            dn.setPartyType(PartyType.SUPPLIER);
            dn.setPartyId(supplier().getId());
        }
        DeliveryNoteItem item = new DeliveryNoteItem();
        item.setProductId(p.getId());
        item.setQuantity(new BigDecimal(qty));
        item.setUnitPrice(new BigDecimal("40.00"));
        item.setDeliveryNote(dn);
        dn.getItems().add(item);

        DeliveryNote saved = deliveryNoteService.create(dn);
        boundary();
        wmsAutoDraftListener.publish(DomainEvent.of(
                DomainEventType.DELIVERY_NOTE_CREATED, COMPANY, Map.of("deliveryNoteId", saved.getId())));
        boundary();
        return saved;
    }

    private void onayla(DeliveryNote dn) {
        deliveryNoteService.submitForApproval(dn.getId());
        deliveryNoteService.approve(dn.getId());
        boundary();
    }

    private WmsOutboundHeader cikisTaslagi(DeliveryNote dn) {
        return wmsOutboundService.list(COMPANY).stream()
                .filter(h -> wmsOutboundService.relations(h.getId()).stream()
                        .anyMatch(r -> dn.getId().equals(r.getRelatedDocumentId())
                                && DocumentChainService.DELIVERY_NOTE.equals(r.getRelatedDocumentType())))
                .findFirst().orElse(null);
    }

    private WmsInboundHeader girisTaslagi(DeliveryNote dn) {
        return wmsInboundService.list(COMPANY).stream()
                .filter(h -> wmsInboundService.relations(h.getId()).stream()
                        .anyMatch(r -> dn.getId().equals(r.getRelatedDocumentId())
                                && DocumentChainService.DELIVERY_NOTE.equals(r.getRelatedDocumentType())))
                .findFirst().map(h -> wmsInboundService.get(COMPANY, h.getId())).orElse(null);
    }

    private boolean cikisListesindeMi(DeliveryNote dn) {
        return cikisTaslagi(dn) != null;
    }

    private BigDecimal depoStok(Product p, Warehouse w) {
        boundary();
        return warehouseStockRepository.findByCompanyIdAndProductIdAndWarehouseId(COMPANY, p.getId(), w.getId())
                .map(s -> s.getQuantity()).orElse(BigDecimal.ZERO);
    }

    private Warehouse warehouse(boolean locationRequired, boolean inboundStaging, WmsTriggerType inboundTrigger,
            boolean outboundStaging, WmsTriggerType outboundTrigger) {
        Warehouse w = new Warehouse();
        w.setCompanyId(COMPANY);
        w.setWarehouseName("WMS Senaryo Depo " + (seq++));
        w.setWarehouseType(WarehouseType.FIXED);
        w.setIsDefault(false);
        w.setIsActive(true);
        w.setIsLocationRequired(locationRequired);
        w.setHasInboundStaging(inboundStaging);
        w.setInboundTriggerType(inboundTrigger);
        w.setHasOutboundStaging(outboundStaging);
        w.setOutboundTriggerType(outboundTrigger);
        return warehouseRepository.saveAndFlush(w);
    }

    private WarehouseLocation lokasyon(Warehouse w) {
        WarehouseLocation l = new WarehouseLocation();
        l.setCompanyId(COMPANY);
        l.setWarehouseId(w.getId());
        l.setCode("R-" + (seq++));
        l.setLocationType("BIN");
        return l;
    }

    private Product productWithStock(Warehouse w, String qty) {
        Product p = new Product();
        p.setCompanyId(COMPANY);
        p.setStockCode("WMS-SCN-" + (seq++));
        p.setProductName("WMS Senaryo Urun");
        p.setUnit("ADET");
        p.setSalesPrice(new BigDecimal("50"));
        p.setPurchasePrice(new BigDecimal("30"));
        p.setSalesVatRate(new BigDecimal("20"));
        p.setCurrentStock(BigDecimal.ZERO);
        p.setQtyReserved(BigDecimal.ZERO);
        p.setQtyOnWay(BigDecimal.ZERO);
        p = productRepository.saveAndFlush(p);
        stockMovementService.recordIn(COMPANY, p.getId(), w.getId(), StockMovementType.ACILIS, null,
                new BigDecimal(qty), new BigDecimal("30"));
        boundary();
        return p;
    }

    private Customer customer() {
        Customer c = new Customer();
        c.setCompanyId(COMPANY);
        c.setCustomerCode("WMS-SCN-CUS-" + (seq++));
        c.setCompanyName("WMS Senaryo Musteri");
        c.setBalance(BigDecimal.ZERO);
        return customerRepository.saveAndFlush(c);
    }

    private Supplier supplier() {
        Supplier s = new Supplier();
        s.setCompanyId(COMPANY);
        s.setSupplierCode("WMS-SCN-SUP-" + (seq++));
        s.setCompanyName("WMS Senaryo Tedarikci");
        return supplierRepository.saveAndFlush(s);
    }
}
