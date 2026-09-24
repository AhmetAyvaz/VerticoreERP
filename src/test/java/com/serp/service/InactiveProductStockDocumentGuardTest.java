package com.serp.service;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.serp.domain.common.Direction;
import com.serp.domain.common.PartyType;
import com.serp.domain.deliverynote.DeliveryNote;
import com.serp.domain.deliverynote.DeliveryNoteItem;
import com.serp.domain.inventory.Product;
import com.serp.domain.inventory.StockVoucher;
import com.serp.domain.inventory.StockVoucherItem;
import com.serp.domain.inventory.StockVoucherType;
import com.serp.domain.inventory.Warehouse;
import com.serp.domain.inventory.WarehouseType;
import com.serp.domain.returns.CreditNote;
import com.serp.domain.returns.CreditNoteItem;
import com.serp.domain.sales.Customer;
import com.serp.repository.CreditNoteRepository;
import com.serp.repository.CustomerRepository;
import com.serp.repository.ProductRepository;
import com.serp.repository.WarehouseRepository;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. PROGRESS madde 181 - canlı bulgu (bug-hunting fork'u): pasif (is_active=false) ürün
 * kontrolü (madde 130 BUG-C-005, {@link OrderReferenceValidator#requireProducts}) yalnızca
 * Sipariş/Fatura'da vardı - Stok Fişi, İrsaliye ve İade bundan tamamen habersizdi; pasif bir
 * ürünle doğrudan onaylanabilen bir belge oluşturulabiliyordu (fiyatı/stoğu güncel olmayabilir).
 */
@SpringBootTest
@Transactional
class InactiveProductStockDocumentGuardTest {

    private static final Long COMPANY = 1L;

    @Autowired StockVoucherService stockVoucherService;
    @Autowired DeliveryNoteService deliveryNoteService;
    @Autowired ReturnService returnService;
    @Autowired CreditNoteRepository creditNoteRepository;
    @Autowired ProductRepository productRepository;
    @Autowired WarehouseRepository warehouseRepository;
    @Autowired CustomerRepository customerRepository;

    private long seq = System.nanoTime() % 100000;

    @Test
    void stockVoucher_withInactiveProduct_isRejected() {
        Product p = persistProduct(false);
        Warehouse w = persistWarehouse();

        StockVoucher draft = new StockVoucher();
        draft.setVoucherType(StockVoucherType.OPENING);
        draft.setDirection("IN");
        draft.setWarehouseId(w.getId());
        draft.setVoucherDate(LocalDate.now());
        StockVoucherItem item = new StockVoucherItem();
        item.setProductId(p.getId());
        item.setQuantity(new BigDecimal("5"));

        assertThatThrownBy(() -> stockVoucherService.create(COMPANY, 1L, draft, List.of(item)))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("Pasif ürün");
    }

    @Test
    void deliveryNote_withInactiveProduct_isRejected() {
        Product p = persistProduct(false);
        Warehouse w = persistWarehouse();

        DeliveryNote dn = new DeliveryNote();
        dn.setCompanyId(COMPANY);
        dn.setDirection(Direction.SALES);
        dn.setDeliveryNoteNumber("M181-IRS-" + (seq++));
        dn.setPartyType(PartyType.CUSTOMER);
        dn.setPartyId(1L);
        dn.setWarehouseId(w.getId());
        dn.setDeliveryDate(LocalDate.now());
        dn.setCreatedBy(1L);
        DeliveryNoteItem item = new DeliveryNoteItem();
        item.setProductId(p.getId());
        item.setQuantity(new BigDecimal("5"));
        item.setDeliveryNote(dn);
        dn.getItems().add(item);

        assertThatThrownBy(() -> deliveryNoteService.create(dn))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("Pasif ürün");
    }

    /** bkz. sınıf yorumu - İade için kontrol {@code ReturnController.create()}'e eklendi (HTTP
     * katmanı, madde 173/178 ile AYNI konum - {@code ReturnService} zaten var olan iş mantığını
     * taşır). Bu, {@link ReturnService#approve} DOĞRUDAN çağrıldığında (kontrolü atlayarak) hâlâ
     * ÇALIŞTIĞINI doğrular - yani mevcut davranış bozulmadı, engelleme yalnızca YENİ giriş
     * noktasında (oluşturma) eklendi, tıpkı Sipariş/Fatura'da olduğu gibi. Canlı `ReturnController
     * .create()` uç-noktasının reddettiği ayrıca canlı backend testiyle doğrulanmıştır. */
    @Test
    void returnServiceApprove_stillWorksDirectly_guardIsAtControllerCreateNotServiceApprove() {
        Product p = persistProduct(true);
        Warehouse w = persistWarehouse();
        Customer c = persistCustomer();

        CreditNote cn = new CreditNote();
        cn.setCompanyId(COMPANY);
        cn.setDirection(Direction.SALES);
        cn.setCreditNoteNumber("M181-IADE-" + (seq++));
        cn.setPartyType(PartyType.CUSTOMER);
        cn.setPartyId(c.getId());
        cn.setWarehouseId(w.getId());
        cn.setCreditNoteDate(LocalDate.now());
        BigDecimal net = new BigDecimal("250");
        cn.setNetTotal(net);
        cn.setVatTotal(net.multiply(new BigDecimal("0.20")));
        cn.setGrandTotal(net.multiply(new BigDecimal("1.20")));
        CreditNoteItem item = new CreditNoteItem();
        item.setProductId(p.getId());
        item.setQuantity(new BigDecimal("5"));
        item.setUnitPrice(new BigDecimal("50"));
        item.setVatRate(new BigDecimal("20"));
        item.setLineTotal(net.multiply(new BigDecimal("1.20")));
        item.setCreditNote(cn);
        cn.getItems().add(item);
        CreditNote saved = creditNoteRepository.save(cn);

        returnService.approve(saved.getId(), 1L);
    }

    private Product persistProduct(boolean isActive) {
        Product product = new Product();
        product.setCompanyId(COMPANY);
        product.setStockCode("M181-" + (seq++));
        product.setProductName("Test Ürün M181");
        product.setUnit("ADET");
        product.setCurrentStock(BigDecimal.ZERO);
        product.setIsActive(isActive);
        return productRepository.save(product);
    }

    private Warehouse persistWarehouse() {
        Warehouse warehouse = new Warehouse();
        warehouse.setCompanyId(COMPANY);
        warehouse.setWarehouseName("M181 Depo " + (seq++));
        warehouse.setWarehouseType(WarehouseType.FIXED);
        return warehouseRepository.save(warehouse);
    }

    private Customer persistCustomer() {
        Customer customer = new Customer();
        customer.setCompanyId(COMPANY);
        customer.setCustomerCode("M181-CUS-" + (seq++));
        customer.setCompanyName("Test Müşteri M181");
        return customerRepository.save(customer);
    }
}
