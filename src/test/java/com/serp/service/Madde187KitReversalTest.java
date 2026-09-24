package com.serp.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.serp.domain.common.Direction;
import com.serp.domain.common.PartyType;
import com.serp.domain.deliverynote.DeliveryNote;
import com.serp.domain.deliverynote.DeliveryNoteItem;
import com.serp.domain.inventory.Product;
import com.serp.domain.inventory.ProductKitComponent;
import com.serp.domain.inventory.StockLot;
import com.serp.domain.inventory.StockVoucher;
import com.serp.domain.inventory.StockVoucherItem;
import com.serp.domain.inventory.StockVoucherType;
import com.serp.domain.inventory.Warehouse;
import com.serp.domain.inventory.WarehouseType;
import com.serp.domain.sales.Customer;
import com.serp.repository.CustomerRepository;
import com.serp.repository.ProductKitComponentRepository;
import com.serp.repository.ProductRepository;
import com.serp.repository.StockLotRepository;
import com.serp.repository.WarehouseRepository;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. PROGRESS madde 187 - canlı bulgu (bug-hunting fork'u, 17. tur): madde 185/186'nın
 * ReturnService/SalesInvoiceService'te düzelttiği AYNI hata sınıfı - kit kalemli bir belge iptal
 * edilince kit'in KENDİ stok alanına hayalet giriş + bileşenlerin hiç geri yüklenmemesi - iki
 * kardeş kod yolunda daha vardı: {@code DeliveryNoteService#reverseStock} (SALES irsaliye iptali)
 * ve {@code StockVoucherService#reverseOut} (OUT yönlü fiş iptali - SCRAP/COUNT_DIFF/...).
 */
@SpringBootTest
@Transactional
class Madde187KitReversalTest {

    private static final Long COMPANY = 1L;

    @Autowired DeliveryNoteService deliveryNoteService;
    @Autowired StockVoucherService stockVoucherService;
    @Autowired ProductRepository productRepository;
    @Autowired ProductKitComponentRepository productKitComponentRepository;
    @Autowired WarehouseRepository warehouseRepository;
    @Autowired CustomerRepository customerRepository;
    @Autowired StockLotRepository stockLotRepository;

    private long seq = System.nanoTime() % 100000;

    @Test
    void cancellingSalesDeliveryNote_withKitLine_restoresComponentNotKitItself() {
        Product component = persistProduct("LOT", false);
        Product kit = persistProduct("NONE", true);
        linkComponent(kit, component, new BigDecimal("2"));
        Warehouse w = persistWarehouse();

        StockLot lot = new StockLot();
        lot.setCompanyId(COMPANY);
        lot.setProductId(component.getId());
        lot.setWarehouseId(w.getId());
        lot.setLotNo("M187-DN-LOT1");
        lot.setQtyOnHand(new BigDecimal("10"));
        lot.setStatus("ACTIVE");
        stockLotRepository.save(lot);
        component.setCurrentStock(new BigDecimal("10"));
        productRepository.save(component);

        DeliveryNote dn = new DeliveryNote();
        dn.setCompanyId(COMPANY);
        dn.setDirection(Direction.SALES);
        dn.setDeliveryNoteNumber("M187-IRS-" + (seq++));
        dn.setPartyType(PartyType.CUSTOMER);
        dn.setPartyId(persistCustomer().getId());
        dn.setWarehouseId(w.getId());
        dn.setDeliveryDate(LocalDate.now());
        dn.setActualShipDate(java.time.LocalDateTime.now());
        dn.setVehiclePlate("34ABC34");
        dn.setCarrierTaxNumber("1111111111");
        dn.setCreatedBy(1L);
        DeliveryNoteItem item = new DeliveryNoteItem();
        item.setProductId(kit.getId());
        item.setQuantity(BigDecimal.ONE);
        item.setDeliveryNote(dn);
        dn.getItems().add(item);

        DeliveryNote created = deliveryNoteService.create(dn);
        deliveryNoteService.submitForApproval(created.getId());
        deliveryNoteService.approve(created.getId());

        assertThat(productRepository.findById(component.getId()).orElseThrow().getCurrentStock())
                .isEqualByComparingTo("8"); // 10 - 2
        assertThat(productRepository.findById(kit.getId()).orElseThrow().getCurrentStock())
                .isEqualByComparingTo("0");

        deliveryNoteService.cancel(created.getId());

        // BUG fixed: kit'in KENDİ stoğu 0'da kalmalı, bileşen tam geri yüklenmeli.
        assertThat(productRepository.findById(kit.getId()).orElseThrow().getCurrentStock())
                .isEqualByComparingTo("0");
        assertThat(productRepository.findById(component.getId()).orElseThrow().getCurrentStock())
                .isEqualByComparingTo("10");
        assertThat(stockLotRepository.findByCompanyIdAndProductIdOrderByExpiryDateAscIdAsc(COMPANY, component.getId())
                .get(0).getQtyOnHand()).isEqualByComparingTo("10");
    }

    @Test
    void cancellingScrapVoucher_withKitLine_restoresComponentNotKitItself() {
        Product component = persistProduct("LOT", false);
        Product kit = persistProduct("NONE", true);
        linkComponent(kit, component, new BigDecimal("3"));
        Warehouse w = persistWarehouse();

        StockLot lot = new StockLot();
        lot.setCompanyId(COMPANY);
        lot.setProductId(component.getId());
        lot.setWarehouseId(w.getId());
        lot.setLotNo("M187-SV-LOT1");
        lot.setQtyOnHand(new BigDecimal("10"));
        lot.setStatus("ACTIVE");
        stockLotRepository.save(lot);
        component.setCurrentStock(new BigDecimal("10"));
        productRepository.save(component);

        StockVoucher draft = new StockVoucher();
        draft.setVoucherType(StockVoucherType.SCRAP);
        draft.setDirection("OUT");
        draft.setWarehouseId(w.getId());
        draft.setVoucherDate(LocalDate.now());
        StockVoucherItem item = new StockVoucherItem();
        item.setProductId(kit.getId());
        item.setQuantity(BigDecimal.ONE);
        StockVoucher saved = stockVoucherService.create(COMPANY, 1L, draft, List.of(item));
        stockVoucherService.approve(COMPANY, saved.getId(), 1L);

        assertThat(productRepository.findById(component.getId()).orElseThrow().getCurrentStock())
                .isEqualByComparingTo("7"); // 10 - 3
        assertThat(productRepository.findById(kit.getId()).orElseThrow().getCurrentStock())
                .isEqualByComparingTo("0");

        stockVoucherService.cancel(COMPANY, saved.getId(), 1L);

        assertThat(productRepository.findById(kit.getId()).orElseThrow().getCurrentStock())
                .isEqualByComparingTo("0");
        assertThat(productRepository.findById(component.getId()).orElseThrow().getCurrentStock())
                .isEqualByComparingTo("10");
        assertThat(stockLotRepository.findByCompanyIdAndProductIdOrderByExpiryDateAscIdAsc(COMPANY, component.getId())
                .get(0).getQtyOnHand()).isEqualByComparingTo("10");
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
        product.setStockCode("M187-" + (seq++));
        product.setProductName(isKit ? "M187 Kit Ürün" : "M187 Bilesen Ürün");
        product.setUnit("ADET");
        product.setCurrentStock(BigDecimal.ZERO);
        product.setTrackingType(trackingType);
        product.setIsKit(isKit);
        product.setPurchasePrice(BigDecimal.TEN);
        return productRepository.save(product);
    }

    private Warehouse persistWarehouse() {
        Warehouse warehouse = new Warehouse();
        warehouse.setCompanyId(COMPANY);
        warehouse.setWarehouseName("M187 Depo " + (seq++));
        warehouse.setWarehouseType(WarehouseType.FIXED);
        return warehouseRepository.save(warehouse);
    }

    private Customer persistCustomer() {
        Customer customer = new Customer();
        customer.setCompanyId(COMPANY);
        customer.setCustomerCode("M187-CUS-" + (seq++));
        customer.setCompanyName("Test Müşteri M187");
        return customerRepository.save(customer);
    }
}
