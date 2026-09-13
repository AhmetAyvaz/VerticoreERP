package com.serp.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.when;

import com.serp.domain.deliverynote.DeliveryNote;
import com.serp.domain.inventory.Product;
import com.serp.domain.inventory.Warehouse;
import com.serp.domain.inventory.WarehouseType;
import com.serp.domain.order.OfferStatus;
import com.serp.domain.order.PurchaseOrder;
import com.serp.domain.order.PurchaseOrderItem;
import com.serp.domain.order.PurchaseOrderStatus;
import com.serp.domain.order.SalesOffer;
import com.serp.domain.order.SalesOfferItem;
import com.serp.domain.order.SalesOrder;
import com.serp.domain.order.SalesOrderItem;
import com.serp.domain.order.SalesOrderStatus;
import com.serp.domain.purchase.Supplier;
import com.serp.domain.sales.Customer;
import com.serp.repository.CustomerRepository;
import com.serp.repository.ProductRepository;
import com.serp.repository.PurchaseOrderRepository;
import com.serp.repository.SalesOfferRepository;
import com.serp.repository.SalesOrderRepository;
import com.serp.repository.SupplierRepository;
import com.serp.repository.SystemParameterRepository;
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
 * bkz. PROGRESS madde 116 bölüm 38 - Teklif/Sipariş/Stok Rezervasyonu uçtan uca doğrulama
 * (gerçek PostgreSQL, {@code @Transactional} ile rollback). Eşzamanlılık senaryoları için
 * bkz. {@link StockReservationConcurrencyTest} (commit gerektirdiğinden ayrı sınıf).
 */
@SpringBootTest
@Transactional
class OrderModuleIntegrationTest {

    private static final Long COMPANY = 1L;

    @Autowired SalesOfferService salesOfferService;
    @Autowired SalesOfferToOrderService salesOfferToOrderService;
    @Autowired SalesOrderService salesOrderService;
    @Autowired SalesOrderToDeliveryNoteService salesOrderToDeliveryNoteService;
    @Autowired PurchaseOrderService purchaseOrderService;
    @Autowired PurchaseOrderToDeliveryNoteService purchaseOrderToDeliveryNoteService;
    @Autowired DeliveryNoteService deliveryNoteService;
    @Autowired ProductRepository productRepository;
    @Autowired CustomerRepository customerRepository;
    @Autowired SupplierRepository supplierRepository;
    @Autowired WarehouseRepository warehouseRepository;
    @Autowired SalesOfferRepository salesOfferRepository;
    @Autowired SalesOrderRepository salesOrderRepository;
    @Autowired PurchaseOrderRepository purchaseOrderRepository;
    @Autowired SystemParameterRepository systemParameterRepository;

    @Autowired EntityManager entityManager;

    @MockBean EInvoiceIntegratorClient eInvoiceIntegratorClient;

    /**
     * bkz. StockReservationService - {@code qty_reserved}/{@code qty_on_way} ATOMİK native
     * UPDATE ile güncellenir; persistence context'teki Product örneği bayat kalır. Gerçek
     * API'de her istek AYRI tx/PC olduğundan sorun yoktur; bu tek-tx testlerde ise adım
     * sınırlarında ({@link #boundary}) PC temizlenerek istek sınırı taklit edilir.
     */
    private Product fresh(Long productId) {
        boundary();
        return productRepository.findById(productId).orElseThrow();
    }

    /** bkz. PROGRESS madde 165/166'nın canlı bulgusu (kullanıcı) - "Dönüştür" artık gerçek
     * İrsaliye formuyla AYNI field_definitions doğrulamasından geçiyor; COMPANY=1'de
     * actual_ship_date/vehicle_plate/carrier_tax_number zorunlu. */
    private OrderConversionRequest dnRequiredFields() {
        OrderConversionRequest req = new OrderConversionRequest();
        req.setVehiclePlate("34TEST34");
        req.setCarrierTaxNumber("11111111111");
        req.setActualShipDate(java.time.LocalDateTime.now());
        return req;
    }

    /** İki servis çağrısı arası "istek sınırı" - PC flush + clear. */
    private void boundary() {
        entityManager.flush();
        entityManager.clear();
    }

    // ---- Teklif ----

    @Test
    void offerLifecycleAndSingleConversion() {
        mockIntegrator();
        Customer c = customer("MUS-OFF-1");
        Product p = product("URN-OFF-1", "100");
        Warehouse w = warehouse();

        SalesOffer offer = salesOfferService.create(COMPANY, 1L, offer(c, p, "10", "50"));
        assertThat(offer.getStatus()).isEqualTo(OfferStatus.DRAFT);
        assertThat(offer.getGrandTotal()).isEqualByComparingTo("600.00"); // 500 + %20

        // teklif STOK REZERVE ETMEZ
        assertThat(fresh(p.getId()).getQtyReserved()).isEqualByComparingTo("0");

        salesOfferService.transition(COMPANY, offer.getId(), OfferStatus.SENT);
        salesOfferService.transition(COMPANY, offer.getId(), OfferStatus.ACCEPTED);
        SalesOrder order = salesOfferToOrderService.convert(COMPANY, 1L, offer.getId(), w.getId());

        assertThat(order.getStatus()).isEqualTo(SalesOrderStatus.DRAFT);
        assertThat(order.getItems()).hasSize(1);
        assertThat(salesOfferRepository.findById(offer.getId()).orElseThrow().getStatus())
                .isEqualTo(OfferStatus.CONVERTED_TO_ORDER);

        // ikinci kez dönüştürülemez
        assertThatThrownBy(() -> salesOfferToOrderService.convert(COMPANY, 1L, offer.getId(), w.getId()))
                .isInstanceOf(BusinessRuleViolationException.class);
    }

    // ---- Sipariş onayı + rezervasyon ----

    @Test
    void salesOrderApproveReservesAndIsIdempotent() {
        Customer c = customer("MUS-ORD-1");
        Product p = product("URN-ORD-1", "100"); // stock 100
        Warehouse w = warehouse();

        SalesOrder order = salesOrderService.create(COMPANY, 1L, salesOrder(c, w, p, "30", "50"));
        salesOrderService.submitForApproval(COMPANY, order.getId());
        salesOrderService.approve(COMPANY, order.getId());

        assertThat(fresh(p.getId()).getQtyReserved()).isEqualByComparingTo("30");

        // tekrar approve -> geçersiz durum geçişi (çift rezervasyon YAPILMAZ)
        assertThatThrownBy(() -> salesOrderService.approve(COMPANY, order.getId()))
                .hasMessageContaining("Geçersiz sipariş durum geçişi");
        assertThat(fresh(p.getId()).getQtyReserved()).isEqualByComparingTo("30");
    }

    @Test
    void salesOrderApproveRejectedWhenInsufficientAvailableStockUnderBlockPolicy() {
        setParam("INV_ALLOW_NEGATIVE_STOCK", "BLOCK");
        Customer c = customer("MUS-ORD-2");
        Product p = product("URN-ORD-2", "100"); // stock 10 (default in product())
        Warehouse w = warehouse();

        SalesOrder order = salesOrderService.create(COMPANY, 1L, salesOrder(c, w, p, "999", "50"));
        salesOrderService.submitForApproval(COMPANY, order.getId());

        assertThatThrownBy(() -> salesOrderService.approve(COMPANY, order.getId()))
                .isInstanceOf(InsufficientStockException.class)
                .hasMessageContaining("Yetersiz Kullanılabilir Stok");
        assertThat(fresh(p.getId()).getQtyReserved()).isEqualByComparingTo("0");
    }

    @Test
    void salesOrderCancelReleasesOnlyUndispatchedReservation() {
        mockIntegrator();
        Customer c = customer("MUS-ORD-3");
        Product p = product("URN-ORD-3", "100"); // stock 100
        Warehouse w = warehouse();

        SalesOrder order = salesOrderService.create(COMPANY, 1L, salesOrder(c, w, p, "100", "10"));
        entityManager.flush();
        salesOrderService.submitForApproval(COMPANY, order.getId());
        salesOrderService.approve(COMPANY, order.getId()); // reserved 100
        boundary();

        // 40 birim sevk et
        Long orderItemId = salesOrderService.get(COMPANY, order.getId()).getItems().get(0).getId();
        OrderConversionRequest req = dnRequiredFields();
        OrderConversionRequest.Line ln = new OrderConversionRequest.Line();
        ln.setOrderItemId(orderItemId);
        ln.setQuantity(new BigDecimal("40"));
        req.getLines().add(ln);
        DeliveryNote dn = salesOrderToDeliveryNoteService.convert(COMPANY, 1L, order.getId(), req);
        boundary();
        deliveryNoteService.submitForApproval(dn.getId());
        deliveryNoteService.approve(dn.getId());

        Product afterDispatch = fresh(p.getId());
        assertThat(afterDispatch.getCurrentStock()).isEqualByComparingTo("60"); // 100 - 40
        assertThat(afterDispatch.getQtyReserved()).isEqualByComparingTo("60"); // 100 - 40 (available unchanged)

        // iptal -> yalnızca kalan 60 rezervasyon çözülür (100 DEĞİL)
        salesOrderService.cancel(COMPANY, order.getId());
        assertThat(fresh(p.getId()).getQtyReserved()).isEqualByComparingTo("0");
    }

    // ---- Sipariş -> İrsaliye ----

    @Test
    void orderToDeliveryNoteApprovalConsumesReservationAndFulfills() {
        mockIntegrator();
        Customer c = customer("MUS-DN-1");
        Product p = product("URN-DN-1", "100"); // stock 100
        Warehouse w = warehouse();

        SalesOrder order = salesOrderService.create(COMPANY, 1L, salesOrder(c, w, p, "20", "10"));
        boundary();
        salesOrderService.submitForApproval(COMPANY, order.getId());
        salesOrderService.approve(COMPANY, order.getId());
        boundary();

        DeliveryNote dn = salesOrderToDeliveryNoteService.convert(COMPANY, 1L, order.getId(), dnRequiredFields());
        assertThat(dn.getItems().get(0).getSourceOrderItemId()).isNotNull();
        boundary();
        deliveryNoteService.submitForApproval(dn.getId());
        deliveryNoteService.approve(dn.getId());

        Product after = fresh(p.getId());
        assertThat(after.getCurrentStock()).isEqualByComparingTo("80"); // 100 - 20
        assertThat(after.getQtyReserved()).isEqualByComparingTo("0");   // 20 - 20
        assertThat(salesOrderRepository.findById(order.getId()).orElseThrow().getStatus())
                .isEqualTo(SalesOrderStatus.FULFILLED);
    }

    @Test
    void deliveryNoteCannotExceedRemainingOrderQuantity() {
        Customer c = customer("MUS-DN-2");
        Product p = product("URN-DN-2", "100");
        Warehouse w = warehouse();

        SalesOrder order = salesOrderService.create(COMPANY, 1L, salesOrder(c, w, p, "10", "10"));
        entityManager.flush();
        salesOrderService.submitForApproval(COMPANY, order.getId());
        salesOrderService.approve(COMPANY, order.getId());

        Long orderItemId = salesOrderService.get(COMPANY, order.getId()).getItems().get(0).getId();
        OrderConversionRequest req = new OrderConversionRequest();
        OrderConversionRequest.Line ln = new OrderConversionRequest.Line();
        ln.setOrderItemId(orderItemId);
        ln.setQuantity(new BigDecimal("15")); // > 10
        req.getLines().add(ln);

        assertThatThrownBy(() -> salesOrderToDeliveryNoteService.convert(COMPANY, 1L, order.getId(), req))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("kalan sipariş miktarını aşamaz");
    }

    // ---- Satın Alma Siparişi ----

    @Test
    void purchaseOrderApproveIncrementsOnWayAndGoodsReceiptSettles() {
        mockIntegrator();
        Supplier s = supplier("TED-PO-1");
        Product p = product("URN-PO-1", "40"); // currentStock 100 (product() varsayılanı)
        Warehouse w = warehouse();

        PurchaseOrder order = purchaseOrderService.create(COMPANY, 1L, purchaseOrder(s, w, p, "50", "40"));
        boundary();
        purchaseOrderService.submitForApproval(COMPANY, order.getId());
        purchaseOrderService.approve(COMPANY, order.getId());
        assertThat(fresh(p.getId()).getQtyOnWay()).isEqualByComparingTo("50");

        // tekrar approve -> çift artış YOK
        assertThatThrownBy(() -> purchaseOrderService.approve(COMPANY, order.getId()))
                .hasMessageContaining("Geçersiz");
        assertThat(fresh(p.getId()).getQtyOnWay()).isEqualByComparingTo("50");

        DeliveryNote dn = purchaseOrderToDeliveryNoteService.convert(COMPANY, 1L, order.getId(), dnRequiredFields());
        boundary();
        deliveryNoteService.submitForApproval(dn.getId());
        deliveryNoteService.approve(dn.getId());

        Product after = fresh(p.getId());
        assertThat(after.getCurrentStock()).isEqualByComparingTo("150"); // 100 + 50
        assertThat(after.getQtyOnWay()).isEqualByComparingTo("0");        // 50 - 50
        assertThat(purchaseOrderRepository.findById(order.getId()).orElseThrow().getStatus())
                .isEqualTo(PurchaseOrderStatus.FULFILLED);
    }

    // ------------------------------------------------------------------ helpers

    private void mockIntegrator() {
        lenient().when(eInvoiceIntegratorClient.send(anyLong(), any(), any(), any()))
                .thenReturn(new EInvoiceIntegratorClient.IntegratorSendResult(true, 200, "<ok/>", null));
    }

    private void setParam(String key, String value) {
        systemParameterRepository.findByCompanyIdAndParamKey(COMPANY, key).ifPresent(sp -> {
            sp.setParamValue(value);
            systemParameterRepository.save(sp);
        });
    }

    private SalesOffer offer(Customer c, Product p, String qty, String price) {
        SalesOffer o = new SalesOffer();
        o.setCustomerId(c.getId());
        o.setOfferDate(LocalDate.now());
        SalesOfferItem it = new SalesOfferItem();
        it.setProductId(p.getId());
        it.setQuantity(new BigDecimal(qty));
        it.setUnitPrice(new BigDecimal(price));
        it.setVatRate(new BigDecimal("20"));
        it.setOffer(o);
        o.getItems().add(it);
        return o;
    }

    private SalesOrder salesOrder(Customer c, Warehouse w, Product p, String qty, String price) {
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

    private PurchaseOrder purchaseOrder(Supplier s, Warehouse w, Product p, String qty, String price) {
        PurchaseOrder o = new PurchaseOrder();
        o.setSupplierId(s.getId());
        o.setWarehouseId(w.getId());
        o.setOrderDate(LocalDate.now());
        PurchaseOrderItem it = new PurchaseOrderItem();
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
        c.setCustomerCode(code);
        c.setCompanyName("Test " + code);
        return customerRepository.save(c);
    }

    private Supplier supplier(String code) {
        Supplier s = new Supplier();
        s.setCompanyId(COMPANY);
        s.setSupplierCode(code);
        s.setCompanyName("Test " + code);
        return supplierRepository.save(s);
    }

    private Product product(String code, String salesPrice) {
        Product p = new Product();
        p.setCompanyId(COMPANY);
        p.setStockCode(code);
        p.setProductName("Test " + code);
        p.setUnit("ADET");
        p.setSalesPrice(new BigDecimal(salesPrice));
        p.setPurchasePrice(new BigDecimal(salesPrice));
        p.setCurrentStock(new BigDecimal("100"));
        p.setQtyReserved(BigDecimal.ZERO);
        p.setQtyOnWay(BigDecimal.ZERO);
        return productRepository.save(p);
    }

    private Warehouse warehouse() {
        Warehouse w = new Warehouse();
        w.setCompanyId(COMPANY);
        w.setWarehouseName("Test Depo");
        w.setWarehouseType(WarehouseType.FIXED);
        w.setIsDefault(false); // ux_warehouses_company_single_default - company 1'de zaten var
        return warehouseRepository.save(w);
    }
}
