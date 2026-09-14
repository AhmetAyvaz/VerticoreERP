package com.serp.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.serp.domain.inventory.Product;
import com.serp.domain.inventory.Warehouse;
import com.serp.domain.inventory.WarehouseType;
import com.serp.domain.order.SalesOrder;
import com.serp.domain.order.SalesOrderItem;
import com.serp.domain.sales.Customer;
import com.serp.repository.CustomerRepository;
import com.serp.repository.ProductRepository;
import com.serp.repository.WarehouseRepository;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. PROGRESS madde 195 - canlı bulgu (bug-hunting fork'u, 24. tur): {@link ShortCloseService}
 * "fiziksel stok etkisi yoktur" diyordu ama bu YANLIŞTI - onaylı bir siparişin kalemi henüz sevk
 * edilmemiş miktar kadar {@code qty_reserved}'ı bloke eder; kısa-kapama bu rezervasyonu HİÇ
 * serbest bırakmıyordu (kalıcı "hayalet rezervasyon" - sipariş "TAMAMLANDI" görünürken stok
 * sonsuza kadar bloke kalıyordu).
 */
@SpringBootTest
@Transactional
class Madde195ShortCloseReservationTest {

    private static final Long COMPANY = 1L;

    @Autowired SalesOrderService salesOrderService;
    @Autowired ShortCloseService shortCloseService;
    @Autowired ProductRepository productRepository;
    @Autowired WarehouseRepository warehouseRepository;
    @Autowired CustomerRepository customerRepository;
    @Autowired EntityManager entityManager;

    private long seq = System.nanoTime() % 100000;

    /** bkz. Madde191KitReservationAndVehicleLotTest'teki AYNI desen - StockReservationService'in
     * qty_reserved güncellemeleri native UPDATE ile yapılır (eşzamanlılık için), bu yüzden
     * persistence context'teki mevcut Product örneği bayatlar - tekrar okumadan önce flush+clear
     * gerekir. */
    private void boundary() {
        entityManager.flush();
        entityManager.clear();
    }

    @Test
    void shortClosingLine_withNoDispatch_releasesTheFullReservation() {
        Product product = persistProduct();
        Warehouse w = persistWarehouse();
        Customer c = persistCustomer();

        SalesOrder created = approvedOrder(product, w, c, new BigDecimal("10"));
        boundary();
        assertThat(productRepository.findById(product.getId()).orElseThrow().getQtyReserved())
                .isEqualByComparingTo("10");
        Long lineId = created.getItems().get(0).getId();

        shortCloseService.shortCloseOrderLine(COMPANY, created.getId(), lineId, true);
        boundary();

        // BUG fixed: eskiden 10'da kalıcı kalırdı (hiç serbest bırakılmazdı).
        assertThat(productRepository.findById(product.getId()).orElseThrow().getQtyReserved())
                .isEqualByComparingTo("0");
    }

    @Test
    void reopeningShortClosedLine_reReservesTheSameQuantity() {
        Product product = persistProduct();
        Warehouse w = persistWarehouse();
        Customer c = persistCustomer();

        SalesOrder created = approvedOrder(product, w, c, new BigDecimal("7"));
        boundary();
        Long lineId = created.getItems().get(0).getId();

        shortCloseService.shortCloseOrderLine(COMPANY, created.getId(), lineId, true);
        boundary();
        assertThat(productRepository.findById(product.getId()).orElseThrow().getQtyReserved())
                .isEqualByComparingTo("0");

        shortCloseService.shortCloseOrderLine(COMPANY, created.getId(), lineId, false);
        boundary();

        assertThat(productRepository.findById(product.getId()).orElseThrow().getQtyReserved())
                .isEqualByComparingTo("7");
    }

    @Test
    void cancellingOrderWithShortClosedLine_doesNotDoubleReleaseAnotherOrdersReservation() {
        Product product = persistProduct();
        Warehouse w = persistWarehouse();
        Customer c = persistCustomer();

        SalesOrder order1 = approvedOrder(product, w, c, new BigDecimal("5"));
        SalesOrder order2 = approvedOrder(product, w, c, new BigDecimal("4"));
        boundary();
        // İki sipariş AYNI ürünü rezerve etti: toplam 5 + 4 = 9.
        assertThat(productRepository.findById(product.getId()).orElseThrow().getQtyReserved())
                .isEqualByComparingTo("9");

        Long line1Id = order1.getItems().get(0).getId();
        shortCloseService.shortCloseOrderLine(COMPANY, order1.getId(), line1Id, true);
        boundary();
        // order1'in 5 birimi serbest bırakıldı, order2'nin 4'ü DOKUNULMADAN kalmalı.
        assertThat(productRepository.findById(product.getId()).orElseThrow().getQtyReserved())
                .isEqualByComparingTo("4");

        salesOrderService.cancel(COMPANY, order1.getId());
        boundary();

        // BUG fixed (double-release guard): order1 zaten kısa-kapatılmıştı, cancel() TEKRAR
        // release etmemeli - order2'nin GEÇERLİ 4 birimlik rezervasyonu bozulmamalı.
        assertThat(productRepository.findById(product.getId()).orElseThrow().getQtyReserved())
                .isEqualByComparingTo("4");
    }

    private SalesOrder approvedOrder(Product product, Warehouse w, Customer c, BigDecimal qty) {
        SalesOrder order = new SalesOrder();
        order.setCustomerId(c.getId());
        order.setWarehouseId(w.getId());
        order.setOrderDate(LocalDate.now());
        SalesOrderItem item = new SalesOrderItem();
        item.setProductId(product.getId());
        item.setQuantity(qty);
        item.setUnitPrice(new BigDecimal("100"));
        item.setVatRate(new BigDecimal("20"));
        item.setOrder(order);
        order.getItems().add(item);

        SalesOrder created = salesOrderService.create(COMPANY, 1L, order);
        salesOrderService.submitForApproval(COMPANY, created.getId());
        return salesOrderService.approve(COMPANY, created.getId());
    }

    private Product persistProduct() {
        Product product = new Product();
        product.setCompanyId(COMPANY);
        product.setStockCode("M195-" + (seq++));
        product.setProductName("M195 Test Urun");
        product.setUnit("ADET");
        product.setCurrentStock(new BigDecimal("100"));
        product.setQtyReserved(BigDecimal.ZERO);
        return productRepository.save(product);
    }

    private Warehouse persistWarehouse() {
        Warehouse warehouse = new Warehouse();
        warehouse.setCompanyId(COMPANY);
        warehouse.setWarehouseName("M195 Depo " + (seq++));
        warehouse.setWarehouseType(WarehouseType.FIXED);
        return warehouseRepository.save(warehouse);
    }

    private Customer persistCustomer() {
        Customer customer = new Customer();
        customer.setCompanyId(COMPANY);
        customer.setCustomerCode("M195-CUS-" + (seq++));
        customer.setCompanyName("M195 Test Musteri");
        customer.setBalance(BigDecimal.ZERO);
        return customerRepository.save(customer);
    }
}
