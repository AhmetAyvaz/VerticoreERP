package com.serp.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.serp.domain.inventory.Product;
import com.serp.domain.inventory.Warehouse;
import com.serp.domain.inventory.WarehouseType;
import com.serp.domain.order.OfferStatus;
import com.serp.domain.order.SalesOffer;
import com.serp.domain.order.SalesOfferItem;
import com.serp.domain.order.SalesOrder;
import com.serp.domain.order.SalesOrderItem;
import com.serp.domain.sales.Customer;
import com.serp.domain.sales.Invoice;
import com.serp.domain.sales.InvoiceItem;
import com.serp.repository.CustomerRepository;
import com.serp.repository.ProductRepository;
import com.serp.repository.SalesOfferRepository;
import com.serp.repository.SalesOrderRepository;
import com.serp.repository.WarehouseRepository;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. PROGRESS madde 155 FAZ 4 (MASTER ERP FORM & DATA INTEGRITY SPEC) — Teklif→Sipariş→Fatura
 * dönüşümünde iskonto (1/2/3) / lot / seri / SKT / satır notu / fiyat kaynağı SIFIR VERİ KAYBI.
 */
@SpringBootTest
@Transactional
class SalesLineDataIntegrityF4Test {

    private static final Long COMPANY = 1L;

    @Autowired SalesOfferToOrderService offerToOrder;
    @Autowired SalesOrderToInvoiceService orderToInvoice;
    @Autowired SalesOfferRepository salesOfferRepository;
    @Autowired SalesOrderRepository salesOrderRepository;
    @Autowired CustomerRepository customerRepository;
    @Autowired ProductRepository productRepository;
    @Autowired WarehouseRepository warehouseRepository;
    @Autowired SalesOrderService salesOrderService;

    @Test
    void offerToOrderToInvoice_preservesAllLineFields() {
        Customer c = customer();
        Product p = product();
        Warehouse w = warehouse();

        SalesOffer offer = new SalesOffer();
        offer.setCompanyId(COMPANY);
        offer.setCustomerId(c.getId());
        offer.setOfferDate(LocalDate.now());
        offer.setCreatedAt(LocalDateTime.now());
        offer.setUpdatedAt(LocalDateTime.now());
        offer.setOfferNumber("TEK-F4-1");
        offer.setStatus(OfferStatus.ACCEPTED);
        offer.setCurrency("TRY");
        SalesOfferItem oi = new SalesOfferItem();
        oi.setProductId(p.getId());
        oi.setQuantity(new BigDecimal("10"));
        oi.setUnitPrice(new BigDecimal("100"));
        oi.setVatRate(new BigDecimal("20"));
        oi.setDiscountRate(new BigDecimal("10"));
        oi.setDiscount2(new BigDecimal("5"));
        oi.setDiscount3(new BigDecimal("2"));
        oi.setLotNo("LOT-A1");
        oi.setSerialNo("SN-0007");
        oi.setExpiryDate(LocalDate.of(2027, 6, 30));
        oi.setLineNote("Kırılabilir — dikkatli taşıyın");
        oi.setPriceSource("CONTRACT");
        oi.setOffer(offer);
        offer.getItems().add(oi);
        SalesOffer savedOffer = salesOfferRepository.saveAndFlush(offer);

        // Teklif → Sipariş
        SalesOrder order = offerToOrder.convert(COMPANY, 1L, savedOffer.getId(), w.getId());
        SalesOrderItem soi = salesOrderRepository.findById(order.getId()).orElseThrow().getItems().get(0);
        assertThat(soi.getDiscountRate()).isEqualByComparingTo("10");
        assertThat(soi.getDiscount2()).isEqualByComparingTo("5");
        assertThat(soi.getDiscount3()).isEqualByComparingTo("2");
        assertThat(soi.getLotNo()).isEqualTo("LOT-A1");
        assertThat(soi.getSerialNo()).isEqualTo("SN-0007");
        assertThat(soi.getExpiryDate()).isEqualTo(LocalDate.of(2027, 6, 30));
        assertThat(soi.getLineNote()).isEqualTo("Kırılabilir — dikkatli taşıyın");
        assertThat(soi.getPriceSource()).isEqualTo("CONTRACT");
        assertThat(soi.getSourceOfferItemId()).isEqualTo(savedOffer.getItems().get(0).getId());

        // Sipariş onayı (fatura dönüşümü için gerekli)
        salesOrderService.submitForApproval(COMPANY, order.getId());
        salesOrderService.approve(COMPANY, order.getId());

        // Sipariş → Fatura (irsaliyesiz)
        Invoice inv = orderToInvoice.convert(COMPANY, 1L, order.getId(), null);
        InvoiceItem ii = inv.getItems().get(0);
        assertThat(ii.getDiscount1()).isEqualByComparingTo("10");
        assertThat(ii.getDiscount2()).isEqualByComparingTo("5");
        assertThat(ii.getDiscount3()).isEqualByComparingTo("2");
        assertThat(ii.getLotNo()).isEqualTo("LOT-A1");
        assertThat(ii.getSerialNo()).isEqualTo("SN-0007");
        assertThat(ii.getExpiryDate()).isEqualTo(LocalDate.of(2027, 6, 30));
        assertThat(ii.getLineNote()).isEqualTo("Kırılabilir — dikkatli taşıyın");
        assertThat(ii.getPriceSourceType()).isEqualTo("CONTRACT");
        // matrah 3 kademe iskontoyu yansıtır: 1000 × 0.9 × 0.95 × 0.98 = 837.90
        assertThat(inv.getNetTotal()).isEqualByComparingTo("837.90");
    }

    private Customer customer() {
        Customer c = new Customer();
        c.setCompanyId(COMPANY);
        c.setCustomerCode("F4C");
        c.setCompanyName("Test F4");
        return customerRepository.save(c);
    }

    private Product product() {
        Product p = new Product();
        p.setCompanyId(COMPANY);
        p.setStockCode("F4P");
        p.setProductName("Test F4 Ürün");
        p.setUnit("ADET");
        p.setSalesPrice(new BigDecimal("100"));
        p.setPurchasePrice(new BigDecimal("60"));
        p.setCurrentStock(new BigDecimal("500"));
        p.setQtyReserved(BigDecimal.ZERO);
        p.setQtyOnWay(BigDecimal.ZERO);
        p.setSalesVatRate(new BigDecimal("20"));
        return productRepository.save(p);
    }

    private Warehouse warehouse() {
        Warehouse w = new Warehouse();
        w.setCompanyId(COMPANY);
        w.setWarehouseName("Test Depo F4");
        w.setWarehouseType(WarehouseType.FIXED);
        w.setIsDefault(false);
        w.setIsActive(true);
        return warehouseRepository.save(w);
    }
}
