package com.serp.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.serp.domain.inventory.Product;
import com.serp.domain.inventory.ProductKitComponent;
import com.serp.domain.inventory.StockLot;
import com.serp.domain.inventory.Warehouse;
import com.serp.domain.inventory.WarehouseType;
import com.serp.domain.order.SalesOrder;
import com.serp.domain.order.SalesOrderItem;
import com.serp.domain.sales.Customer;
import com.serp.domain.vansales.Vehicle;
import com.serp.repository.CustomerRepository;
import com.serp.repository.ProductKitComponentRepository;
import com.serp.repository.ProductRepository;
import com.serp.repository.StockLotRepository;
import com.serp.repository.VehicleRepository;
import com.serp.repository.WarehouseRepository;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. PROGRESS madde 191 - canlı bulgu (bug-hunting fork'u, 21. tur, iki ayrı bulgu):
 * (1) `SalesOrderService`/`OrderFulfillmentService`'in TÜM SALES yönlü rezervasyon çağrı
 * noktaları kit kalemini kit'in KENDİ (her zaman 0 olması gereken) stok alanına rezerve
 * ediyordu - bileşenler hiç rezerve edilmiyordu (aşırı satış riski, iki sipariş aynı bileşeni
 * çakışmadan tekrar rezerve edebiliyordu). (2) `VehicleReconciliationService` lot/seri takipli
 * üründe `stock_lots`'a hiç dokunmuyordu.
 */
@SpringBootTest
@Transactional
class Madde191KitReservationAndVehicleLotTest {

    private static final Long COMPANY = 1L;

    @Autowired SalesOrderService salesOrderService;
    @Autowired VehicleReconciliationService vehicleReconciliationService;
    @Autowired ProductRepository productRepository;
    @Autowired ProductKitComponentRepository productKitComponentRepository;
    @Autowired WarehouseRepository warehouseRepository;
    @Autowired CustomerRepository customerRepository;
    @Autowired VehicleRepository vehicleRepository;
    @Autowired StockLotRepository stockLotRepository;
    @Autowired EntityManager entityManager;

    private long seq = System.nanoTime() % 100000;

    /** bkz. SalesOrderServiceIntegrationTest'teki AYNI desen - StockReservationService'in
     * qty_reserved güncellemeleri native UPDATE ile yapılır (eşzamanlılık için), bu yüzden
     * persistence context'teki mevcut Product örneği bayatlar - tekrar okumadan önce flush+clear
     * gerekir. */
    private void boundary() {
        entityManager.flush();
        entityManager.clear();
    }

    @Test
    void approvingKitOrder_reservesComponent_notKitItself_andCancelReleasesIt() {
        Product component = persistProduct("NONE", false);
        component.setCurrentStock(new BigDecimal("10"));
        productRepository.save(component);
        Product kit = persistProduct("NONE", true);
        linkComponent(kit, component, new BigDecimal("2"));
        Warehouse w = persistWarehouse();
        Customer c = persistCustomer();

        SalesOrder order = new SalesOrder();
        order.setCustomerId(c.getId());
        order.setWarehouseId(w.getId());
        order.setOrderDate(LocalDate.now());
        SalesOrderItem item = new SalesOrderItem();
        item.setProductId(kit.getId());
        item.setQuantity(new BigDecimal("3"));
        item.setUnitPrice(new BigDecimal("500"));
        item.setVatRate(new BigDecimal("20"));
        item.setOrder(order);
        order.getItems().add(item);

        SalesOrder created = salesOrderService.create(COMPANY, 1L, order);
        salesOrderService.submitForApproval(COMPANY, created.getId());
        salesOrderService.approve(COMPANY, created.getId());
        boundary();

        // BUG fixed: kit'in KENDİ rezervasyonu 0 kalmalı, bileşen 3x2=6 rezerve edilmeli.
        assertThat(productRepository.findById(kit.getId()).orElseThrow().getQtyReserved())
                .isEqualByComparingTo("0");
        assertThat(productRepository.findById(component.getId()).orElseThrow().getQtyReserved())
                .isEqualByComparingTo("6");

        salesOrderService.cancel(COMPANY, created.getId());
        boundary();

        assertThat(productRepository.findById(component.getId()).orElseThrow().getQtyReserved())
                .isEqualByComparingTo("0");
    }

    @Test
    void vehicleReconciliation_shortage_lotTrackedProduct_updatesStockLotsViaFefo() {
        Product p = persistProduct("LOT", false);
        Warehouse w = persistWarehouse();
        Vehicle vehicle = persistVehicle(w.getId());

        StockLot lot = new StockLot();
        lot.setCompanyId(COMPANY);
        lot.setProductId(p.getId());
        lot.setWarehouseId(w.getId());
        lot.setLotNo("M191-LOT1");
        lot.setQtyOnHand(new BigDecimal("20"));
        lot.setStatus("ACTIVE");
        stockLotRepository.save(lot);
        p.setCurrentStock(new BigDecimal("20"));
        productRepository.save(p);

        // yuklenen 20, satilan 5 + iade 10 = 15 hesaba gecen -> 5 eksik (discrepancy > 0)
        vehicleReconciliationService.reconcile(COMPANY, vehicle.getId(), p.getId(), LocalDate.now(),
                new BigDecimal("20"), new BigDecimal("5"), new BigDecimal("10"), 1L);

        // BUG fixed: stock_lots FEFO ile düşülmeli, yalnızca current_stock değil.
        assertThat(productRepository.findById(p.getId()).orElseThrow().getCurrentStock())
                .isEqualByComparingTo("15");
        assertThat(stockLotRepository.findByCompanyIdAndProductIdOrderByExpiryDateAscIdAsc(COMPANY, p.getId())
                .get(0).getQtyOnHand()).isEqualByComparingTo("15");
    }

    @Test
    void vehicleReconciliation_surplus_lotTrackedProduct_isRejectedNotSilentlyCorrupted() {
        Product p = persistProduct("LOT", false);
        Warehouse w = persistWarehouse();
        Vehicle vehicle = persistVehicle(w.getId());
        p.setCurrentStock(new BigDecimal("10"));
        productRepository.save(p);

        // yuklenen 10, satilan 5 + iade 10 = 15 hesaba gecen -> -5 (discrepancy < 0, "fazla" bulundu)
        assertThatThrownBy(() -> vehicleReconciliationService.reconcile(COMPANY, vehicle.getId(), p.getId(),
                LocalDate.now(), new BigDecimal("10"), new BigDecimal("5"), new BigDecimal("10"), 1L))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("otomatik parti/seri atanamaz");

        // BUG fixed: hayalet bir stock_lots satırı oluşmamalı, current_stock hiç değişmemeli.
        assertThat(productRepository.findById(p.getId()).orElseThrow().getCurrentStock())
                .isEqualByComparingTo("10");
    }

    private void linkComponent(Product kit, Product component, BigDecimal qty) {
        ProductKitComponent comp = new ProductKitComponent();
        comp.setCompanyId(COMPANY);
        comp.setKitProductId(kit.getId());
        comp.setComponentProductId(component.getId());
        comp.setQuantity(qty);
        productKitComponentRepository.save(comp);
    }

    private Product persistProduct(String trackingType, boolean isKit) {
        Product product = new Product();
        product.setCompanyId(COMPANY);
        product.setStockCode("M191-" + (seq++));
        product.setProductName(isKit ? "M191 Kit Urun" : "M191 Test Urun");
        product.setUnit("ADET");
        product.setCurrentStock(BigDecimal.ZERO);
        product.setQtyReserved(BigDecimal.ZERO);
        product.setTrackingType(trackingType);
        product.setIsKit(isKit);
        return productRepository.save(product);
    }

    private Warehouse persistWarehouse() {
        Warehouse warehouse = new Warehouse();
        warehouse.setCompanyId(COMPANY);
        warehouse.setWarehouseName("M191 Depo " + (seq++));
        warehouse.setWarehouseType(WarehouseType.FIXED);
        return warehouseRepository.save(warehouse);
    }

    private Customer persistCustomer() {
        Customer customer = new Customer();
        customer.setCompanyId(COMPANY);
        customer.setCustomerCode("M191-CUS-" + (seq++));
        customer.setCompanyName("Test Musteri M191");
        customer.setBalance(BigDecimal.ZERO);
        return customerRepository.save(customer);
    }

    private Vehicle persistVehicle(Long warehouseId) {
        Vehicle vehicle = new Vehicle();
        vehicle.setCompanyId(COMPANY);
        vehicle.setPlateNumber("M191-" + (seq++));
        vehicle.setWarehouseId(warehouseId);
        return vehicleRepository.save(vehicle);
    }
}
