package com.serp.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.serp.domain.inventory.Product;
import com.serp.domain.order.PurchaseOrder;
import com.serp.domain.order.PurchaseOrderItem;
import com.serp.domain.order.PurchaseOrderStatus;
import com.serp.domain.purchase.PurchaseRequisitionStatus;
import com.serp.domain.purchase.Supplier;
import com.serp.domain.inventory.Warehouse;
import com.serp.domain.inventory.WarehouseType;
import com.serp.repository.ProductRepository;
import com.serp.repository.PurchaseOrderRepository;
import com.serp.repository.PurchaseRequisitionRepository;
import com.serp.repository.SupplierRepository;
import com.serp.repository.WarehouseRepository;
import com.serp.web.dto.PurchaseRequisitionDto;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. PROGRESS madde 157 - İç Talep → Sipariş ertelenmiş+kısmi bağ ({@link RequisitionOrderLinkService})
 * + Satın Alma Siparişi İsk 3 + belge (dip) iskontosu recalc. Gerçek PostgreSQL, {@code @Transactional}.
 */
@SpringBootTest
@Transactional
class Madde157PurchaseModuleTest {

    private static final Long COMPANY = 1L;

    @Autowired PurchaseRequisitionService requisitionService;
    @Autowired PurchaseOrderService purchaseOrderService;
    @Autowired RequisitionOrderLinkService linkService;
    @Autowired PurchaseRequisitionRepository requisitionRepository;
    @Autowired PurchaseOrderRepository purchaseOrderRepository;
    @Autowired ProductRepository productRepository;
    @Autowired SupplierRepository supplierRepository;
    @Autowired WarehouseRepository warehouseRepository;

    private long seq = System.nanoTime() % 1_000_000;

    private Product product() {
        Product p = new Product();
        p.setCompanyId(COMPANY);
        p.setStockCode("M157-" + (seq++));
        p.setProductName("Test M157");
        p.setUnit("ADET");
        p.setPurchasePrice(new BigDecimal("100"));
        p.setPurchaseVatRate(new BigDecimal("20"));
        p.setCurrentStock(new BigDecimal("100"));
        p.setQtyReserved(BigDecimal.ZERO);
        p.setQtyOnWay(BigDecimal.ZERO);
        return productRepository.save(p);
    }

    private Supplier supplier() {
        Supplier s = new Supplier();
        s.setCompanyId(COMPANY);
        s.setSupplierCode("M157S-" + (seq++));
        s.setCompanyName("Test Tedarikçi M157");
        return supplierRepository.save(s);
    }

    private Long warehouseId() {
        return warehouseRepository.findByCompanyIdAndIsDeletedFalse(COMPANY).stream().findFirst()
                .map(Warehouse::getId)
                .orElseGet(() -> {
                    Warehouse w = new Warehouse();
                    w.setCompanyId(COMPANY);
                    w.setWarehouseName("M157 Depo");
                    w.setWarehouseType(WarehouseType.FIXED);
                    w.setIsDefault(false);
                    return warehouseRepository.save(w).getId();
                });
    }

    private PurchaseRequisitionDto approvedRequisition(Product p, String qty) {
        PurchaseRequisitionDto dto = new PurchaseRequisitionDto();
        dto.setWarehouseId(warehouseId());
        dto.setNeededByDate(LocalDate.now().plusDays(5));
        dto.setPriority("NORMAL");
        var line = new PurchaseRequisitionDto.Line();
        line.setProductId(p.getId());
        line.setUnit("ADET");
        line.setQuantity(new BigDecimal(qty));
        dto.getItems().add(line);
        PurchaseRequisitionDto saved = requisitionService.create(COMPANY, dto, 1L);
        requisitionService.submit(COMPANY, saved.getId());
        return requisitionService.approve(COMPANY, saved.getId());
    }

    @Test
    void requisitionPartialThenFullConversion_deferredAndRevert() {
        Product p = product();
        Supplier s = supplier();
        PurchaseRequisitionDto req = approvedRequisition(p, "10");
        Long reqItemId = req.getItems().get(0).getId();

        // 1) Kısmi (4/10) sipariş → talep APPROVED kalır
        PurchaseOrder o1 = new PurchaseOrder();
        o1.setSupplierId(s.getId());
        o1.setWarehouseId(warehouseId());
        o1.setOrderDate(LocalDate.now());
        PurchaseOrderItem i1 = new PurchaseOrderItem();
        i1.setProductId(p.getId());
        i1.setQuantity(new BigDecimal("4"));
        i1.setUnitPrice(new BigDecimal("120"));
        i1.setVatRate(new BigDecimal("20"));
        i1.setSourceRequisitionItemId(reqItemId);
        i1.setOrder(o1);
        o1.getItems().add(i1);
        PurchaseOrder saved1 = purchaseOrderService.create(COMPANY, 1L, o1);

        assertThat(requisitionRepository.findById(req.getId()).orElseThrow().getStatus())
                .isEqualTo(PurchaseRequisitionStatus.APPROVED);

        // 2) Kalan 6/6 → talep CONVERTED_TO_ORDER
        PurchaseOrder o2 = new PurchaseOrder();
        o2.setSupplierId(s.getId());
        o2.setWarehouseId(warehouseId());
        o2.setOrderDate(LocalDate.now());
        PurchaseOrderItem i2 = new PurchaseOrderItem();
        i2.setProductId(p.getId());
        i2.setQuantity(new BigDecimal("6"));
        i2.setUnitPrice(new BigDecimal("120"));
        i2.setVatRate(new BigDecimal("20"));
        i2.setSourceRequisitionItemId(reqItemId);
        i2.setOrder(o2);
        o2.getItems().add(i2);
        PurchaseOrder saved2 = purchaseOrderService.create(COMPANY, 1L, o2);

        assertThat(requisitionRepository.findById(req.getId()).orElseThrow().getStatus())
                .isEqualTo(PurchaseRequisitionStatus.CONVERTED_TO_ORDER);

        // 3) 2. sipariş iptal → talep geri APPROVED
        purchaseOrderService.cancel(COMPANY, saved2.getId());
        assertThat(requisitionRepository.findById(req.getId()).orElseThrow().getStatus())
                .isEqualTo(PurchaseRequisitionStatus.APPROVED);
        assertThat(saved1.getId()).isNotEqualTo(saved2.getId());
    }

    @Test
    void purchaseOrderRecalc_discount3AndDocumentDiscount() {
        Product p = product();
        Supplier s = supplier();

        PurchaseOrder o = new PurchaseOrder();
        o.setSupplierId(s.getId());
        o.setWarehouseId(warehouseId());
        o.setOrderDate(LocalDate.now());
        o.setDocumentDiscount(new BigDecimal("100")); // matrahtan düş
        PurchaseOrderItem it = new PurchaseOrderItem();
        it.setProductId(p.getId());
        it.setQuantity(new BigDecimal("10"));
        it.setUnitPrice(new BigDecimal("100"));   // brüt 1000
        it.setVatRate(new BigDecimal("20"));
        it.setDiscountRate(new BigDecimal("10")); // → 900
        it.setDiscount2(new BigDecimal("0"));
        it.setDiscount3(new BigDecimal("10"));    // → 810
        it.setOrder(o);
        o.getItems().add(it);

        PurchaseOrder saved = purchaseOrderService.create(COMPANY, 1L, o);

        // satır net = 1000 * 0.9 * 0.9 = 810
        assertThat(saved.getNetTotal()).isEqualByComparingTo("810.00");
        // dip indirim 100 → matrah 710; KDV = 710 * %20 = 142
        assertThat(saved.getVatTotal()).isEqualByComparingTo("142.00");
        assertThat(saved.getGrandTotal()).isEqualByComparingTo("852.00");
        assertThat(saved.getDocumentDiscount()).isEqualByComparingTo("100.00");
    }

    @Test
    void requisitionIsNonFinancial_noPriceFields() {
        Product p = product();
        PurchaseRequisitionDto req = approvedRequisition(p, "5");
        // DTO'da fiyat/tutar alanı yok - kalem yalnızca ürün+miktar+birim taşır
        assertThat(req.getItems().get(0).getQuantity()).isEqualByComparingTo("5");
        assertThat(req.getItems().get(0).getProductId()).isEqualTo(p.getId());
        List<?> ignored = req.getItems();
        assertThat(ignored).hasSize(1);
    }
}
