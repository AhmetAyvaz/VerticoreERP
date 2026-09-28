package com.serp.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.serp.domain.deliverynote.DeliveryNote;
import com.serp.domain.order.SalesOrder;
import com.serp.domain.order.SalesOrderItem;
import com.serp.domain.sales.Customer;
import com.serp.domain.sales.Invoice;
import com.serp.domain.inventory.Product;
import com.serp.domain.inventory.Warehouse;
import com.serp.domain.inventory.WarehouseType;
import com.serp.repository.CustomerRepository;
import com.serp.repository.ProductRepository;
import com.serp.repository.WarehouseRepository;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. PROGRESS madde 204 - canlı bulgu (bug-hunting fork'u, 33. tur): madde 203'ün satın alma
 * tarafında kapattığı bug sınıfının satış tarafındaki muadili - yabancı para birimli bir Satış
 * Siparişi İrsaliyeye dönüştürüldüğünde kalemin birim fiyatı TRY'ye ÇEVRİLMEDEN kopyalanıyordu.
 * {@code DeliveryNoteItem}'ın hiç currency alanı olmadığından bu ham değer, irsaliyeden doğacak
 * Satış Faturasına (HER ZAMAN TRY kabul edilir - {@code DeliveryNoteToInvoiceService} invoice
 * currency'sini hiç set etmez) TRY sanılarak akıyordu - fatura tutarı döviz kadar (TRY karşılığı
 * yerine) küçük bir değere sabitleniyordu.
 */
@SpringBootTest
@Transactional
class Madde204SalesOrderToDeliveryNoteFxCostTest {

    private static final Long COMPANY = 1L;

    @Autowired SalesOrderService salesOrderService;
    @Autowired SalesOrderToDeliveryNoteService salesOrderToDeliveryNoteService;
    @Autowired DeliveryNoteService deliveryNoteService;
    @Autowired DeliveryNoteToInvoiceService deliveryNoteToInvoiceService;
    @Autowired ProductRepository productRepository;
    @Autowired WarehouseRepository warehouseRepository;
    @Autowired CustomerRepository customerRepository;
    @Autowired ExchangeRateService exchangeRateService;

    private long seq = System.nanoTime() % 100000;

    @Test
    void usdSalesOrder_convertToDeliveryNoteAndInvoice_convertsLineCostToTry() {
        Product product = persistProduct();
        Warehouse warehouse = persistWarehouse();
        Customer customer = persistCustomer();

        LocalDate today = LocalDate.now();
        BigDecimal rate = exchangeRateService.buyingRateInTry(COMPANY, "USD", today);

        SalesOrder order = new SalesOrder();
        order.setCustomerId(customer.getId());
        order.setWarehouseId(warehouse.getId());
        order.setOrderDate(today);
        order.setCurrency("USD");
        SalesOrderItem item = new SalesOrderItem();
        item.setProductId(product.getId());
        item.setQuantity(new BigDecimal("5"));
        item.setUnitPrice(new BigDecimal("100.00")); // $100/adet
        item.setVatRate(new BigDecimal("20"));
        item.setOrder(order);
        order.getItems().add(item);

        SalesOrder created = salesOrderService.create(COMPANY, 1L, order);
        salesOrderService.submitForApproval(COMPANY, created.getId());
        salesOrderService.approve(COMPANY, created.getId());

        com.serp.web.dto.OrderConversionRequest request = new com.serp.web.dto.OrderConversionRequest();
        request.setActualShipDate(today.atStartOfDay());
        request.setVehiclePlate("34 XYZ 34");
        request.setCarrierTaxNumber("2222222222");
        DeliveryNote dn = salesOrderToDeliveryNoteService.convert(COMPANY, 1L, created.getId(), request);

        BigDecimal expectedTryUnitCost = new BigDecimal("100.00").multiply(rate).setScale(4, RoundingMode.HALF_UP);
        // BUG fixed: eskiden burada ham 100.00 (USD tutarı) kopyalanırdı.
        assertThat(dn.getItems().get(0).getUnitPrice()).isEqualByComparingTo(expectedTryUnitCost);

        deliveryNoteService.submitForApproval(dn.getId());
        deliveryNoteService.approve(dn.getId());

        Invoice invoice = deliveryNoteToInvoiceService.convertToSalesInvoice(List.of(dn.getId()), today);

        // BUG fixed: eskiden fatura "TRY" etiketliyken ham USD tutarını taşırdı (120 yerine
        // ~5834,62 TRY grandTotal olmalı - 5 adet * $100 * KDV %20, TRY karşılığıyla).
        BigDecimal expectedNet = expectedTryUnitCost.multiply(new BigDecimal("5")).setScale(2, RoundingMode.HALF_UP);
        assertThat(invoice.getCurrency()).isEqualTo("TRY");
        assertThat(invoice.getNetTotal()).isEqualByComparingTo(expectedNet);
    }

    private Product persistProduct() {
        Product p = new Product();
        p.setSalesVatRate(new java.math.BigDecimal("20"));
        p.setPurchaseVatRate(new java.math.BigDecimal("20"));
        p.setCompanyId(COMPANY);
        p.setStockCode("M204-" + (seq++));
        p.setProductName("M204 FX Test Ürün");
        p.setUnit("ADET");
        p.setCurrentStock(new BigDecimal("50"));
        return productRepository.save(p);
    }

    private Warehouse persistWarehouse() {
        Warehouse w = new Warehouse();
        w.setCompanyId(COMPANY);
        w.setWarehouseName("M204 Depo " + (seq++));
        w.setWarehouseType(WarehouseType.FIXED);
        return warehouseRepository.save(w);
    }

    private Customer persistCustomer() {
        Customer c = new Customer();
        c.setCompanyId(COMPANY);
        c.setCustomerCode("M204-CUS-" + (seq++));
        c.setCompanyName("M204 FX Test Müşteri");
        c.setBalance(BigDecimal.ZERO);
        return customerRepository.save(c);
    }
}
