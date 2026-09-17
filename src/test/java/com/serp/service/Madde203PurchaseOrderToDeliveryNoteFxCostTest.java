package com.serp.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.serp.domain.deliverynote.DeliveryNote;
import com.serp.domain.inventory.Product;
import com.serp.domain.inventory.Warehouse;
import com.serp.domain.inventory.WarehouseType;
import com.serp.domain.order.PurchaseOrder;
import com.serp.domain.order.PurchaseOrderItem;
import com.serp.domain.order.PurchaseOrderStatus;
import com.serp.domain.purchase.Supplier;
import com.serp.repository.ProductRepository;
import com.serp.repository.PurchaseOrderRepository;
import com.serp.repository.SupplierRepository;
import com.serp.repository.WarehouseRepository;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. PROGRESS madde 203 - canlı bulgu (bug-hunting fork'u, 32. tur): yabancı para birimli bir
 * Satın Alma Siparişi (Mal Kabul) İrsaliyeye dönüştürüldüğünde, {@code
 * PurchaseOrderToDeliveryNoteService} kalemin {@code unitPrice}'ını (siparişin KENDİ para
 * biriminde) TRY'ye ÇEVİRMEDEN doğrudan kopyalıyordu - {@code DeliveryNoteItem}'ın hiç currency
 * alanı olmadığından bu ham değer hem stok maliyetine ({@code DeliveryNoteService#applyStock})
 * hem de irsaliyeden doğacak faturaya (HER ZAMAN TRY kabul edilir) TRY sanılarak akıyordu -
 * {@code product.movingAvgCost} kalıcı olarak döviz tutarı kadar (TRY karşılığı yerine) küçük
 * bir değere sabitleniyordu. Bu, madde 171'in ZATEN kapattığı ("doğrudan fatura" yolu) bug
 * sınıfının, standart PO→İrsaliye→Fatura akışındaki (irsaliyeden gelen) muadili.
 */
@SpringBootTest
@Transactional
class Madde203PurchaseOrderToDeliveryNoteFxCostTest {

    private static final Long COMPANY = 1L;

    @Autowired PurchaseOrderToDeliveryNoteService purchaseOrderToDeliveryNoteService;
    @Autowired DeliveryNoteService deliveryNoteService;
    @Autowired PurchaseOrderRepository purchaseOrderRepository;
    @Autowired SupplierRepository supplierRepository;
    @Autowired ProductRepository productRepository;
    @Autowired WarehouseRepository warehouseRepository;
    @Autowired ExchangeRateService exchangeRateService;

    private long seq = System.nanoTime() % 100000;

    @Test
    void usdPurchaseOrder_convertToDeliveryNoteAndApprove_convertsLineCostToTry() {
        Supplier supplier = persistSupplier();
        Product product = persistProduct();
        Warehouse warehouse = persistWarehouse();

        LocalDate today = LocalDate.now();
        BigDecimal rate = exchangeRateService.sellingRateInTry(COMPANY, "USD", today);

        PurchaseOrder order = new PurchaseOrder();
        order.setCompanyId(COMPANY);
        order.setSupplierId(supplier.getId());
        order.setWarehouseId(warehouse.getId());
        order.setOrderDate(today);
        order.setCreatedAt(LocalDateTime.now());
        order.setUpdatedAt(LocalDateTime.now());
        order.setStatus(PurchaseOrderStatus.APPROVED);
        order.setOrderNumber("M203-PO-" + (seq++));
        order.setCurrency("USD");
        PurchaseOrderItem item = new PurchaseOrderItem();
        item.setProductId(product.getId());
        item.setQuantity(new BigDecimal("10"));
        item.setUnitPrice(new BigDecimal("10.00")); // $10/adet
        item.setVatRate(new BigDecimal("20"));
        item.setOrder(order);
        order.getItems().add(item);
        PurchaseOrder savedOrder = purchaseOrderRepository.save(order);

        com.serp.web.dto.OrderConversionRequest request = new com.serp.web.dto.OrderConversionRequest();
        request.setActualShipDate(today.atStartOfDay());
        request.setVehiclePlate("34 ABC 34");
        request.setCarrierTaxNumber("1111111111");
        DeliveryNote dn = purchaseOrderToDeliveryNoteService.convert(COMPANY, 1L, savedOrder.getId(), request);

        // BUG fixed: eskiden burada ham 10.00 (USD tutarı) kopyalanırdı.
        BigDecimal expectedTryUnitCost = new BigDecimal("10.00").multiply(rate).setScale(4, RoundingMode.HALF_UP);
        assertThat(dn.getItems().get(0).getUnitPrice()).isEqualByComparingTo(expectedTryUnitCost);

        deliveryNoteService.submitForApproval(dn.getId());
        deliveryNoteService.approve(dn.getId());

        Product updated = productRepository.findById(product.getId()).orElseThrow();
        // BUG fixed: eskiden movingAvgCost=10.0 (ham USD) kalırdı - artık TRY karşılığı.
        assertThat(updated.getMovingAvgCost()).isEqualByComparingTo(expectedTryUnitCost);
        assertThat(updated.getCurrentStock()).isEqualByComparingTo("10");
    }

    private Supplier persistSupplier() {
        Supplier s = new Supplier();
        s.setCompanyId(COMPANY);
        s.setSupplierCode("M203-SUP-" + (seq++));
        s.setCompanyName("M203 FX Test Tedarikci");
        return supplierRepository.save(s);
    }

    private Product persistProduct() {
        Product p = new Product();
        p.setCompanyId(COMPANY);
        p.setStockCode("M203-" + (seq++));
        p.setProductName("M203 FX Test Urun");
        p.setUnit("ADET");
        p.setCurrentStock(BigDecimal.ZERO);
        return productRepository.save(p);
    }

    private Warehouse persistWarehouse() {
        Warehouse w = new Warehouse();
        w.setCompanyId(COMPANY);
        w.setWarehouseName("M203 Depo " + (seq++));
        w.setWarehouseType(WarehouseType.FIXED);
        return warehouseRepository.save(w);
    }
}
