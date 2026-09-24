package com.serp.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.when;

import com.serp.domain.deliverynote.DeliveryNote;
import com.serp.domain.deliverynote.DeliveryNoteItem;
import com.serp.domain.deliverynote.DeliveryNoteState;
import com.serp.domain.inventory.Product;
import com.serp.domain.inventory.Warehouse;
import com.serp.domain.inventory.WarehouseType;
import com.serp.domain.order.SalesOrder;
import com.serp.domain.order.SalesOrderItem;
import com.serp.domain.order.SalesOrderStatus;
import com.serp.domain.sales.Customer;
import com.serp.domain.sales.Invoice;
import com.serp.repository.CustomerRepository;
import com.serp.repository.DeliveryNoteRepository;
import com.serp.repository.ProductRepository;
import com.serp.repository.SalesOrderRepository;
import com.serp.repository.WarehouseRepository;
import com.serp.service.einvoice.EInvoiceIntegratorClient;
import com.serp.web.dto.OrderConversionRequest;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. PROGRESS madde 129 - Sipariş → İrsaliye/Fatura karşılanma köprüsü düzeltmeleri.
 *
 * <p>KAPSAM: BUG-3 (doğrudan fatura kalan miktarı), BUG-4 (GİB tam/kısmi red → sipariş
 * geri-hesabı); KİLİT: İrsaliyeli faturada çift stok düşüm engeli (067).
 */
@SpringBootTest
@Transactional
class OrderFulfillmentFlowTest {

    private static final Long COMPANY = 1L;

    @Autowired SalesOrderService salesOrderService;
    @Autowired SalesOrderToDeliveryNoteService salesOrderToDeliveryNoteService;
    @Autowired SalesOrderToInvoiceService salesOrderToInvoiceService;
    @Autowired SalesInvoiceService salesInvoiceService;
    @Autowired DeliveryNoteService deliveryNoteService;
    @Autowired CustomerRepository customerRepository;
    @Autowired ProductRepository productRepository;
    @Autowired WarehouseRepository warehouseRepository;
    @Autowired SalesOrderRepository salesOrderRepository;
    @Autowired DeliveryNoteRepository deliveryNoteRepository;
    @Autowired EntityManager entityManager;

    @MockBean EInvoiceIntegratorClient eInvoiceIntegratorClient;

    private void boundary() {
        entityManager.flush();
        entityManager.clear();
    }

    private void mockIntegrator() {
        lenient().when(eInvoiceIntegratorClient.send(anyLong(), any(), any(), any()))
                .thenReturn(new EInvoiceIntegratorClient.IntegratorSendResult(true, 200, "<ok/>", null));
    }

    // ═══════════════════════════════ BUG-3 · doğrudan fatura kalan miktarı ═══════════════════

    @Test
    void bug3_directInvoiceRemaining_isQuantityMinusMaxOfDispatchedAndInvoiced() {
        SalesOrderItem it = new SalesOrderItem();
        it.setQuantity(new BigDecimal("100"));
        it.setDispatchedQuantity(new BigDecimal("30"));
        it.setInvoicedQuantity(new BigDecimal("0"));
        // İrsaliyeyle sevk edilmiş ama faturalanmamış 30 birim, doğrudan sipariş→faturaya DAHİL EDİLMEZ
        assertThat(SalesOrderToInvoiceService.directInvoiceRemaining(it)).isEqualByComparingTo("70");

        it.setInvoicedQuantity(new BigDecimal("50"));
        it.setDispatchedQuantity(new BigDecimal("30"));
        // invoiced (50) > dispatched (30) → kalan = 100 - 50 = 50 (eski 'quantity - dispatched' yanlış olurdu: 70)
        assertThat(SalesOrderToInvoiceService.directInvoiceRemaining(it)).isEqualByComparingTo("50");
    }

    @Test
    void bug3_orderWithOpenDeliveryNote_directInvoiceCoversOnlyUndispatchedRemainder() {
        mockIntegrator();
        Customer c = customer("MUS-B3");
        Product p = product("URN-B3"); // stock 100
        Warehouse w = warehouse();

        SalesOrder order = salesOrderService.create(COMPANY, 1L, order(c, w, p, "100", "10"));
        salesOrderService.submitForApproval(COMPANY, order.getId());
        salesOrderService.approve(COMPANY, order.getId());
        boundary();

        // 30 birimlik kısmi İrsaliye - onayla (sevk edilir)
        Long itemId = salesOrderService.get(COMPANY, order.getId()).getItems().get(0).getId();
        DeliveryNote dn = salesOrderToDeliveryNoteService.convert(COMPANY, 1L, order.getId(), reqLine(itemId, "30"));
        boundary();
        deliveryNoteService.submitForApproval(dn.getId());
        deliveryNoteService.approve(dn.getId());
        boundary();

        // şimdi doğrudan sipariş→fatura: yalnızca sevk EDİLMEMİŞ 70 faturalanmalı
        Invoice inv = salesOrderToInvoiceService.convert(COMPANY, 1L, order.getId(), null);
        assertThat(inv.getItems().get(0).getQuantity()).isEqualByComparingTo("70");
    }

    // ═══════════════════════════════ BUG-4 · GİB TAM RED ═══════════════════════════════════

    @Test
    void bug4_deliveryNoteGibRejected_reversesDispatchReReservesAndRecomputesOrder() {
        mockIntegrator();
        Customer c = customer("MUS-B4F");
        Product p = product("URN-B4F"); // stock 100
        Warehouse w = warehouse();

        SalesOrder order = salesOrderService.create(COMPANY, 1L, order(c, w, p, "40", "10"));
        salesOrderService.submitForApproval(COMPANY, order.getId());
        salesOrderService.approve(COMPANY, order.getId()); // reserved 40
        boundary();

        DeliveryNote dn = salesOrderToDeliveryNoteService.convert(COMPANY, 1L, order.getId(), dnRequiredFields());
        boundary();
        deliveryNoteService.submitForApproval(dn.getId());
        deliveryNoteService.approve(dn.getId()); // dispatched 40, current_stock 60, reserved 0
        boundary();
        assertThat(fresh(p.getId()).getQtyReserved()).isEqualByComparingTo("0");
        assertThat(salesOrderRepository.findById(order.getId()).orElseThrow().getStatus())
                .isEqualTo(SalesOrderStatus.FULFILLED);

        // GİB TAM RED webhook'u
        deliveryNoteService.receiveWebhookStatus(dn.getId(), "REJECTED");
        boundary();

        DeliveryNote rejected = deliveryNoteRepository.findById(dn.getId()).orElseThrow();
        assertThat(rejected.getState()).isEqualTo(DeliveryNoteState.GIB_REDDEDILDI);

        SalesOrder after = salesOrderRepository.findById(order.getId()).orElseThrow();
        assertThat(after.getItems().get(0).getDispatchedQuantity()).isEqualByComparingTo("0"); // geri düştü
        assertThat(after.getStatus()).isEqualTo(SalesOrderStatus.APPROVED);                    // askıda kalmadı
        assertThat(fresh(p.getId()).getQtyReserved()).isEqualByComparingTo("40");              // rezervasyon yeniden kuruldu
    }

    // ═══════════════════════════════ BUG-4 · GİB KISMİ RED ════════════════════════════════

    @Test
    void bug4_deliveryNoteGibPartiallyRejected_reversesOnlyRejectedPortion() {
        mockIntegrator();
        Customer c = customer("MUS-B4P");
        Product p = product("URN-B4P");
        Warehouse w = warehouse();

        SalesOrder order = salesOrderService.create(COMPANY, 1L, order(c, w, p, "50", "10"));
        salesOrderService.submitForApproval(COMPANY, order.getId());
        salesOrderService.approve(COMPANY, order.getId());
        boundary();

        DeliveryNote dn = salesOrderToDeliveryNoteService.convert(COMPANY, 1L, order.getId(), dnRequiredFields());
        boundary();
        deliveryNoteService.submitForApproval(dn.getId());
        deliveryNoteService.approve(dn.getId()); // dispatched 50
        boundary();

        deliveryNoteService.receiveWebhookStatus(dn.getId(), "PARTIAL");
        boundary();
        // entegratör miktar vermez; gerçek kabul miktarını alıcı yanıtından kullanıcı girer (uydurma yok)
        Long dnItemId = deliveryNoteRepository.findById(dn.getId()).orElseThrow().getItems().get(0).getId();
        assertThat(nz(deliveryNoteRepository.findById(dn.getId()).orElseThrow().getItems().get(0).getRejectedQuantity())).isEqualByComparingTo("0");
        deliveryNoteService.recordBuyerQuantities(dn.getId(), java.util.Map.of(dnItemId, new BigDecimal("35")), "Hasarlı");
        boundary();

        DeliveryNote partial = deliveryNoteRepository.findById(dn.getId()).orElseThrow();
        assertThat(partial.getState()).isEqualTo(DeliveryNoteState.KISMI_ONAYLANDI);
        BigDecimal rejected = nz(partial.getItems().get(0).getRejectedQuantity());
        BigDecimal accepted = nz(partial.getItems().get(0).getAcceptedQuantity());
        assertThat(rejected).isGreaterThan(BigDecimal.ZERO);           // en az bir birim reddedildi
        assertThat(rejected.add(accepted)).isEqualByComparingTo("50"); // toplam korunur

        SalesOrder after = salesOrderRepository.findById(order.getId()).orElseThrow();
        // sipariş sevk edilen miktarı = KABUL edilen miktar (reddedilen kısım geri alındı)
        assertThat(after.getItems().get(0).getDispatchedQuantity()).isEqualByComparingTo(accepted);
        assertThat(after.getStatus()).isEqualTo(SalesOrderStatus.PARTIALLY_FULFILLED);
        // reddedilen kısım kadar rezervasyon yeniden kuruldu
        assertThat(fresh(p.getId()).getQtyReserved()).isEqualByComparingTo(rejected);
    }

    // ═══════════════════════════ KİLİT · İrsaliyeli faturada çift stok düşüm YOK (067) ═══════

    @Autowired DeliveryNoteToInvoiceService deliveryNoteToInvoiceService;

    @Test
    void lock_invoiceFromDeliveryNote_doesNotDeductStockTwice() {
        mockIntegrator();
        Customer c = customer("MUS-067");
        Product p = product("URN-067"); // stock 100
        Warehouse w = warehouse();

        SalesOrder order = salesOrderService.create(COMPANY, 1L, order(c, w, p, "20", "10"));
        salesOrderService.submitForApproval(COMPANY, order.getId());
        salesOrderService.approve(COMPANY, order.getId());
        boundary();

        DeliveryNote dn = salesOrderToDeliveryNoteService.convert(COMPANY, 1L, order.getId(), dnRequiredFields());
        boundary();
        deliveryNoteService.submitForApproval(dn.getId());
        deliveryNoteService.approve(dn.getId());
        boundary();
        assertThat(fresh(p.getId()).getCurrentStock()).isEqualByComparingTo("80"); // 100 - 20 (İrsaliye onayı)

        // İrsaliyeden fatura oluştur (invoice_delivery_notes bağı kurulur) + onayla
        Invoice inv = deliveryNoteToInvoiceService.convertToSalesInvoice(java.util.List.of(dn.getId()), LocalDate.now());
        boundary();
        salesInvoiceService.approve(inv.getId(), 1L);
        boundary();

        assertThat(fresh(p.getId()).getCurrentStock()).isEqualByComparingTo("80"); // HÂLÂ 80 - stok ÇİFTLENMEDİ
    }

    // ═══════════════ canlı bulgu (kullanıcı) · Fatura GİB REDDİ bağlı Siparişi serbest BIRAKMIYORDU ═══════════════

    /** bkz. sohbet geçmişi - kullanıcı GİB REDDETTİ bir faturaya bağlı Siparişi yeni bir faturaya
     * bağlayamadığını bildirdi. Kök neden: {@code SalesInvoiceService#rejectEfatura}, {@link
     * #cancelApproved}/{@code #cancelBeforeGibSend}'in AKSİNE {@code orderFulfillmentService
     * .onSalesInvoiceReversed}'i HİÇ çağırmıyordu - #approve()'da zaten artırılmış invoiced/
     * dispatchedQuantity reddedilince geri alınmıyordu, sipariş FULFILLED'da sıkışıp kalıyordu. */
    @Test
    void directInvoiceRejectedByGib_releasesLinkedOrderForReuse() {
        mockIntegrator();
        Customer c = customer("MUS-B164");
        Product p = product("URN-B164");
        Warehouse w = warehouse();

        SalesOrder order = salesOrderService.create(COMPANY, 1L, order(c, w, p, "30", "10"));
        salesOrderService.submitForApproval(COMPANY, order.getId());
        salesOrderService.approve(COMPANY, order.getId());
        boundary();

        Invoice inv = salesOrderToInvoiceService.convert(COMPANY, 1L, order.getId(), null);
        boundary();
        salesInvoiceService.approve(inv.getId(), 1L);
        boundary();
        assertThat(salesOrderRepository.findById(order.getId()).orElseThrow().getStatus())
                .isEqualTo(SalesOrderStatus.FULFILLED);

        salesInvoiceService.sendToGib(inv.getId(), 1L);
        boundary();
        salesInvoiceService.rejectEfatura(inv.getId(), 1L);
        boundary();

        SalesOrder after = salesOrderRepository.findById(order.getId()).orElseThrow();
        assertThat(after.getItems().get(0).getInvoicedQuantity()).isEqualByComparingTo("0");
        assertThat(after.getItems().get(0).getDispatchedQuantity()).isEqualByComparingTo("0");
        // "Belge Çağır" eligibility SourceDocumentService#openOrders'da tam bu status'a bakar.
        assertThat(after.getStatus()).isEqualTo(SalesOrderStatus.APPROVED);
    }

    // ═══════════ canlı bulgu (kullanıcı, WMS regresyonu) · staging depoda İrsaliye iptali Siparişi serbest BIRAKMIYORDU ═══════════

    /** bkz. PROGRESS madde 163'teki WMS staging düzeltmesinin YAN ETKİSİ - `DeliveryNoteService
     * #cancel`'daki `stockWasApplied` bayrağına `!isStockDeferredToWms(...)` eklenince
     * `orderFulfillmentService.onDeliveryNoteReversed` de YANLIŞLIKLA aynı bayrağa bağlanmıştı;
     * staging açık depoda (stok WMS'e ertelendiği için) reversal HİÇ çalışmıyordu.
     *
     * <p>bkz. PROGRESS madde 196 - canlı bulgu (bug-hunting fork'u, 25. tur): bu testin KENDİSİ
     * madde 196'nın düzelttiği hatayı doğru varsayıyordu - "dispatchedQuantity #approve()'da
     * staging'den BAĞIMSIZ HER ZAMAN artırılmıştı" iddiası aslında KANITLANMIŞ bir aşırı satış
     * riskiydi (fiziksel sevkiyat WMS'te henüz PENDING'ken sipariş "TAMAMLANDI" sayılıyor, aynı
     * ürün başka bir siparişe yeniden rezerve edilebiliyordu). Artık dispatchedQuantity/rezervasyon
     * çözümü İrsaliye onayında DEĞİL, WMS'in GERÇEK fiziksel Sevkiyatında gerçekleşir - bu test
     * güncellendi, yeni tam senaryo (WMS dispatch + cancel) Madde196WmsOrderFulfillmentBridgeTest'te. */
    @Test
    void deliveryNoteApprovedThenCancelled_onOutboundStagingWarehouse_neverTouchesLinkedOrder() {
        Customer c = customer("MUS-B164W");
        Product p = product("URN-B164W");
        Warehouse w = warehouse();
        w.setHasOutboundStaging(true);
        w = warehouseRepository.saveAndFlush(w);

        SalesOrder order = salesOrderService.create(COMPANY, 1L, order(c, w, p, "25", "10"));
        salesOrderService.submitForApproval(COMPANY, order.getId());
        salesOrderService.approve(COMPANY, order.getId());
        boundary();

        DeliveryNote dn = salesOrderToDeliveryNoteService.convert(COMPANY, 1L, order.getId(), dnRequiredFields());
        boundary();
        deliveryNoteService.submitForApproval(dn.getId());
        deliveryNoteService.approve(dn.getId());
        boundary();
        // staging açık - stok DN onayında DEĞİL, WMS Sevkiyat tamamlanınca düşer (madde 163).
        assertThat(fresh(p.getId()).getCurrentStock()).isEqualByComparingTo("100");
        // BUG fixed (madde 196): sipariş artık DN onayında ERKEN "TAMAMLANDI" olmaz - fiziksel
        // sevkiyat WMS'te henüz gerçekleşmedi, rezervasyon HÂLÂ tutuluyor olmalı.
        assertThat(salesOrderRepository.findById(order.getId()).orElseThrow().getStatus())
                .isEqualTo(SalesOrderStatus.APPROVED);
        assertThat(fresh(p.getId()).getQtyReserved()).isEqualByComparingTo("25");

        deliveryNoteService.cancel(dn.getId());
        boundary();

        // DN onayında hiçbir şey uygulanmadığından iptalde de hiçbir şey DEĞİŞMEMELİ (çift
        // rezervasyon YOK) - rezervasyon hâlâ 25, sipariş hâlâ APPROVED.
        SalesOrder after = salesOrderRepository.findById(order.getId()).orElseThrow();
        assertThat(after.getItems().get(0).getDispatchedQuantity()).isEqualByComparingTo("0");
        assertThat(after.getStatus()).isEqualTo(SalesOrderStatus.APPROVED);
        assertThat(fresh(p.getId()).getQtyReserved()).isEqualByComparingTo("25");
    }

    // ─────────────────────────────────────────── helpers ───────────────────────────────────

    private OrderConversionRequest reqLine(Long orderItemId, String qty) {
        OrderConversionRequest req = dnRequiredFields();
        OrderConversionRequest.Line l = new OrderConversionRequest.Line();
        l.setOrderItemId(orderItemId);
        l.setQuantity(new BigDecimal(qty));
        req.getLines().add(l);
        return req;
    }

    /** bkz. PROGRESS madde 165/166'nın canlı bulgusu (kullanıcı) - "Dönüştür" artık gerçek İrsaliye
     * formuyla AYNI field_definitions doğrulamasından geçiyor; COMPANY=1'de actual_ship_date/
     * vehicle_plate/carrier_tax_number zorunlu olduğundan test sabitleri burada sağlanır (eskiden
     * bu doğrulama hiç yoktu, `null`/kalemsiz request ile de dönüşüm sessizce geçiyordu). */
    private OrderConversionRequest dnRequiredFields() {
        OrderConversionRequest req = new OrderConversionRequest();
        req.setVehiclePlate("34TEST34");
        req.setCarrierTaxNumber("11111111111");
        req.setActualShipDate(java.time.LocalDateTime.now());
        return req;
    }

    private SalesOrder order(Customer c, Warehouse w, Product p, String qty, String price) {
        SalesOrder o = new SalesOrder();
        o.setCustomerId(c.getId());
        o.setWarehouseId(w.getId());
        o.setOrderDate(LocalDate.now());
        SalesOrderItem it = new SalesOrderItem();
        it.setProductId(p.getId());
        it.setQuantity(new BigDecimal(qty));
        it.setUnitPrice(new BigDecimal(price));
        it.setVatRate(new BigDecimal("20"));
        it.setOrder(o);
        o.getItems().add(it);
        return o;
    }

    private Customer customer(String code) {
        Customer c = new Customer();
        c.setCompanyId(COMPANY);
        c.setCustomerCode(code + "-" + System.nanoTime());
        c.setCompanyName("Test " + code);
        c.setBalance(BigDecimal.ZERO);
        return customerRepository.saveAndFlush(c);
    }

    private Product product(String code) {
        Product p = new Product();
        p.setCompanyId(COMPANY);
        p.setStockCode(code + "-" + System.nanoTime());
        p.setProductName("Test " + code);
        p.setUnit("ADET");
        p.setSalesPrice(new BigDecimal("100"));
        p.setPurchasePrice(new BigDecimal("60"));
        p.setSalesVatRate(new BigDecimal("20"));
        p.setCurrentStock(new BigDecimal("100"));
        p.setQtyReserved(BigDecimal.ZERO);
        p.setQtyOnWay(BigDecimal.ZERO);
        return productRepository.saveAndFlush(p);
    }

    private Warehouse warehouse() {
        Warehouse w = new Warehouse();
        w.setCompanyId(COMPANY);
        w.setWarehouseName("Test Depo " + System.nanoTime());
        w.setWarehouseType(WarehouseType.FIXED);
        w.setIsDefault(false);
        w.setIsActive(true);
        return warehouseRepository.saveAndFlush(w);
    }

    private Product fresh(Long id) {
        boundary();
        return productRepository.findById(id).orElseThrow();
    }

    private static BigDecimal nz(BigDecimal v) {
        return v == null ? BigDecimal.ZERO : v;
    }
}
