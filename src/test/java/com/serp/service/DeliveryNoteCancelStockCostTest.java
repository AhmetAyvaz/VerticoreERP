package com.serp.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.serp.domain.common.Direction;
import com.serp.domain.common.PartyType;
import com.serp.domain.deliverynote.DeliveryNote;
import com.serp.domain.deliverynote.DeliveryNoteItem;
import com.serp.domain.inventory.Product;
import com.serp.domain.inventory.StockMovementType;
import com.serp.domain.inventory.Warehouse;
import com.serp.domain.inventory.WarehouseType;
import com.serp.domain.sales.Customer;
import com.serp.repository.CustomerRepository;
import com.serp.repository.ProductRepository;
import com.serp.repository.WarehouseRepository;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

/** Satış irsaliyesi iptalinde stok, çıkışın maliyetiyle geri girer (birim fiyatıyla girerse hareketli ortalama şişer). */
@SpringBootTest
@Transactional
class DeliveryNoteCancelStockCostTest {

    private static final Long COMPANY = 1L;

    @Autowired DeliveryNoteService deliveryNoteService;
    @Autowired StockMovementService stockMovementService;
    @Autowired ProductRepository productRepository;
    @Autowired WarehouseRepository warehouseRepository;
    @Autowired CustomerRepository customerRepository;

    @Test
    void cancelRestoresStockAtCostNotUnitPrice() {
        long seq = System.nanoTime() % 100000;
        Product product = new Product();
        product.setCompanyId(COMPANY);
        product.setStockCode("DCS-" + seq);
        product.setProductName("Toz Şeker 5 kg");
        product.setUnit("ADET");
        product.setCurrentStock(BigDecimal.ZERO);
        product.setTrackingType("NONE");
        product.setPurchasePrice(new BigDecimal("100"));
        product = productRepository.save(product);
        Warehouse warehouse = new Warehouse();
        warehouse.setCompanyId(COMPANY);
        warehouse.setWarehouseName("İrsaliye Test Depo " + seq);
        warehouse.setWarehouseType(WarehouseType.FIXED);
        warehouse = warehouseRepository.save(warehouse);
        Customer customer = new Customer();
        customer.setCompanyId(COMPANY);
        customer.setCustomerCode("DCS-" + seq);
        customer.setCompanyName("Bereket Market Gıda San. ve Tic. A.Ş.");
        customer.setBalance(BigDecimal.ZERO);
        customer = customerRepository.save(customer);
        stockMovementService.recordIn(COMPANY, product.getId(), warehouse.getId(), StockMovementType.ACILIS, null,
                new BigDecimal("10"), new BigDecimal("100"));

        DeliveryNote dn = new DeliveryNote();
        dn.setCompanyId(COMPANY);
        dn.setDirection(Direction.SALES);
        dn.setDeliveryNoteNumber("DCS-IRS-" + seq);
        dn.setPartyType(PartyType.CUSTOMER);
        dn.setPartyId(customer.getId());
        dn.setWarehouseId(warehouse.getId());
        dn.setDeliveryDate(LocalDate.now());
        dn.setActualShipDate(LocalDateTime.now());
        dn.setVehiclePlate("34ABC34");
        dn.setCarrierTaxNumber("1111111111");
        dn.setCreatedBy(1L);
        DeliveryNoteItem item = new DeliveryNoteItem();
        item.setProductId(product.getId());
        item.setQuantity(new BigDecimal("4"));
        item.setUnitPrice(new BigDecimal("150"));
        item.setDeliveryNote(dn);
        dn.getItems().add(item);
        DeliveryNote created = deliveryNoteService.create(dn);
        deliveryNoteService.submitForApproval(created.getId());
        deliveryNoteService.approve(created.getId());

        deliveryNoteService.cancel(created.getId());

        Product after = productRepository.findById(product.getId()).orElseThrow();
        assertThat(after.getCurrentStock()).isEqualByComparingTo("10");
        assertThat(after.getMovingAvgCost()).as("iptal ortalama maliyeti birim fiyatıyla şişirmemeli").isEqualByComparingTo("100");
    }
}
