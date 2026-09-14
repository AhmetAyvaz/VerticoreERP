package com.serp.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.when;

import com.serp.domain.common.DocumentSource;
import com.serp.domain.inventory.Product;
import com.serp.domain.inventory.StockMovement;
import com.serp.domain.inventory.StockMovementType;
import com.serp.domain.inventory.Warehouse;
import com.serp.domain.inventory.WarehouseType;
import com.serp.domain.sales.Customer;
import com.serp.domain.sales.Invoice;
import com.serp.domain.sales.InvoiceItem;
import com.serp.domain.sales.PaymentType;
import com.serp.domain.user.User;
import com.serp.domain.user.UserRole;
import com.serp.repository.CustomerRepository;
import com.serp.repository.InvoiceRepository;
import com.serp.repository.ProductRepository;
import com.serp.repository.StockMovementRepository;
import com.serp.repository.SystemParameterRepository;
import com.serp.repository.UserRepository;
import com.serp.repository.WarehouseRepository;
import com.serp.repository.WarehouseStockRepository;
import com.serp.service.einvoice.EInvoiceIntegratorClient;
import java.math.BigDecimal;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. PROGRESS madde 134 FAZ C ([TC-BIRIM-003]) - değişken tartılı (catch-weight) stok ve
 * depo-bazlı (per-warehouse) maliyetleme.
 */
@SpringBootTest
@Transactional
class Madde134CatchWeightTest {

    private static final Long COMPANY = 1L;

    @Autowired StockCostService stockCostService;
    @Autowired StockMovementService stockMovementService;
    @Autowired ProductRepository productRepository;
    @Autowired SystemParameterRepository systemParameterRepository;
    @Autowired SalesInvoiceService salesInvoiceService;
    @Autowired CustomerRepository customerRepository;
    @Autowired WarehouseRepository warehouseRepository;
    @Autowired WarehouseStockRepository warehouseStockRepository;
    @Autowired InvoiceRepository invoiceRepository;
    @Autowired StockMovementRepository stockMovementRepository;
    @Autowired UserRepository userRepository;

    @MockBean EInvoiceIntegratorClient eInvoiceIntegratorClient;

    private long seq = System.nanoTime() % 100000;

    private void setParam(String key, String v) {
        systemParameterRepository.findByCompanyIdAndParamKey(COMPANY, key).ifPresent(sp -> {
            sp.setParamValue(v);
            systemParameterRepository.save(sp);
        });
    }

    private Product product(boolean catchWeight) {
        Product p = new Product();
        p.setCompanyId(COMPANY);
        p.setStockCode("M134CW-" + (seq++));
        p.setProductName("Catch Weight Test");
        p.setUnit("KG");
        p.setCurrentStock(BigDecimal.ZERO);
        p.setIsCatchWeight(catchWeight);
        return productRepository.save(p);
    }

    private Warehouse warehouse() {
        Warehouse w = new Warehouse();
        w.setCompanyId(COMPANY);
        w.setWarehouseName("M134CW Depo " + (seq++));
        w.setWarehouseType(WarehouseType.FIXED);
        return warehouseRepository.save(w);
    }

    @Test
    void catchWeightLine_decrementsStockByActualWeight() {
        setParam("INV_VALUATION_METHOD", "WEIGHTED_AVERAGE");
        lenient().when(eInvoiceIntegratorClient.send(anyLong(), any(), any(), any()))
                .thenReturn(new EInvoiceIntegratorClient.IntegratorSendResult(true, 200, "<ok/>", null));

        Product p = product(true);
        // 50 kg giriş, 20 TL/kg
        stockMovementService.recordIn(COMPANY, p.getId(), null, StockMovementType.ACILIS, 1L,
                new BigDecimal("50"), new BigDecimal("20"));

        User u = new User();
        u.setCompanyId(COMPANY);
        u.setUsername("m134cw." + (seq++));
        u.setFullName("M134CW");
        u.setRole(UserRole.MUHASEBECI);
        Long userId = userRepository.save(u).getId();

        Customer c = new Customer();
        c.setCompanyId(COMPANY);
        c.setCustomerCode("M134CW-" + (seq++));
        c.setCompanyName("Musteri");
        c = customerRepository.save(c);

        Warehouse w = warehouse();

        Invoice inv = new Invoice();
        inv.setCompanyId(COMPANY);
        inv.setInvoiceNumber("FAT-CW-" + (seq++));
        inv.setCustomerId(c.getId());
        inv.setWarehouseId(w.getId());
        inv.setInvoiceDate(LocalDate.now());
        inv.setPaymentType(PaymentType.CREDIT);
        inv.setSource(DocumentSource.STANDARD);
        inv.setInvoiceProfile("TEMEL_FATURA");
        inv.setInvoiceType("SATIS");
        inv.setNetTotal(new BigDecimal("468.00"));
        inv.setVatTotal(new BigDecimal("93.60"));
        inv.setGrandTotal(new BigDecimal("561.60"));

        InvoiceItem it = new InvoiceItem();
        it.setProductId(p.getId());
        it.setQuantity(new BigDecimal("10"));        // 10 parça
        it.setCatchWeight(new BigDecimal("23.4"));   // fiili 23.4 kg
        it.setUnitPrice(new BigDecimal("20.00"));
        it.setVatRate(new BigDecimal("20"));
        it.setLineTotal(new BigDecimal("561.60"));
        it.setInvoice(inv);
        inv.getItems().add(it);
        Long invId = invoiceRepository.save(inv).getId();

        BigDecimal stockBefore = productRepository.findById(p.getId()).orElseThrow().getCurrentStock();

        salesInvoiceService.approve(invId, userId);
        salesInvoiceService.sendToGib(invId, userId);
        salesInvoiceService.confirmEfatura(invId, userId);

        BigDecimal stockAfter = productRepository.findById(p.getId()).orElseThrow().getCurrentStock();
        // stok, parça adedinden (10) DEĞİL fiili ağırlıktan (23.4) düşer
        assertThat(stockBefore.subtract(stockAfter)).isEqualByComparingTo("23.4");

        StockMovement out = stockMovementRepository.findAll().stream()
                .filter(m -> invId.equals(m.getSourceDocumentId()) && m.getQuantityOut() != null
                        && m.getQuantityOut().signum() > 0)
                .findFirst().orElseThrow(() -> new AssertionError("çıkış hareketi yok"));
        assertThat(out.getQuantityOut()).isEqualByComparingTo("23.4");
    }

    @Test
    void perWarehouseCost_isolatesMovingAverageByWarehouse() {
        setParam("INV_VALUATION_METHOD", "WEIGHTED_AVERAGE");
        setParam("INV_COST_PER_WAREHOUSE", "true");
        try {
            Product p = product(false);
            Warehouse wA = warehouse();
            Warehouse wB = warehouse();

            // Depo A: 100 kg @ 10 TL ; Depo B: 100 kg @ 30 TL
            stockMovementService.recordIn(COMPANY, p.getId(), wA.getId(), StockMovementType.ACILIS, 1L,
                    new BigDecimal("100"), new BigDecimal("10"));
            stockMovementService.recordIn(COMPANY, p.getId(), wB.getId(), StockMovementType.ACILIS, 2L,
                    new BigDecimal("100"), new BigDecimal("30"));

            // şirket geneli hareketli ortalama = 20
            assertThat(productRepository.findById(p.getId()).orElseThrow().getMovingAvgCost())
                    .isEqualByComparingTo("20.0000");

            // depo-bazlı çıkış maliyeti kendi deposunun ortalamasını döndürür
            assertThat(stockCostService.consumeOutbound(COMPANY, p.getId(), wA.getId(), new BigDecimal("5")))
                    .isEqualByComparingTo("10.0000");
            assertThat(stockCostService.consumeOutbound(COMPANY, p.getId(), wB.getId(), new BigDecimal("5")))
                    .isEqualByComparingTo("30.0000");

            assertThat(warehouseStockRepository
                    .findByCompanyIdAndProductIdAndWarehouseId(COMPANY, p.getId(), wA.getId())
                    .orElseThrow().getMovingAvgCost()).isEqualByComparingTo("10.0000");
            assertThat(warehouseStockRepository
                    .findByCompanyIdAndProductIdAndWarehouseId(COMPANY, p.getId(), wB.getId())
                    .orElseThrow().getMovingAvgCost()).isEqualByComparingTo("30.0000");
        } finally {
            setParam("INV_COST_PER_WAREHOUSE", "false");
        }
    }

    /** bkz. PROGRESS madde 170 - canlı bulgu (bug-hunting fork'u, madde 168'in doğrulaması
     * sırasında): madde 168'in ilk COGS düzeltmesi yalnızca şirket-geneli {@code
     * product.movingAvgCost}'a bakıyordu - {@code INV_COST_PER_WAREHOUSE} açık bir şirkette
     * depolar farklı ortalama maliyete sahip olabildiğinden bu YANLIŞ (karışık) maliyeti
     * kullanabiliyordu. {@code StockCostService#peekOutboundCost} ile düzeltildi. */
    @Test
    void deferredOutboundInvoice_approveUsesPerWarehouseCost_notCompanyWideMixedAverage() {
        setParam("INV_VALUATION_METHOD", "WEIGHTED_AVERAGE");
        setParam("INV_COST_PER_WAREHOUSE", "true");
        lenient().when(eInvoiceIntegratorClient.send(anyLong(), any(), any(), any()))
                .thenReturn(new EInvoiceIntegratorClient.IntegratorSendResult(true, 200, "<ok/>", null));
        try {
            Product p = product(false);
            Warehouse wA = warehouse();
            wA.setHasOutboundStaging(true);
            wA = warehouseRepository.save(wA);
            Warehouse wB = warehouse();

            // Depo A: 10 adet @ 100 TL ; Depo B: 10 adet @ 20 TL - şirket geneli karışık ortalama = 60.
            stockMovementService.recordIn(COMPANY, p.getId(), wA.getId(), StockMovementType.ACILIS, 1L,
                    new BigDecimal("10"), new BigDecimal("100"));
            stockMovementService.recordIn(COMPANY, p.getId(), wB.getId(), StockMovementType.ACILIS, 2L,
                    new BigDecimal("10"), new BigDecimal("20"));
            assertThat(productRepository.findById(p.getId()).orElseThrow().getMovingAvgCost())
                    .isEqualByComparingTo("60.0000");

            User u = new User();
            u.setCompanyId(COMPANY);
            u.setUsername("m170pw." + (seq++));
            u.setFullName("M170PW");
            u.setRole(UserRole.MUHASEBECI);
            Long userId = userRepository.save(u).getId();

            Customer c = new Customer();
            c.setCompanyId(COMPANY);
            c.setCustomerCode("M170PW-" + (seq++));
            c.setCompanyName("Musteri");
            c = customerRepository.save(c);

            Invoice inv = new Invoice();
            inv.setCompanyId(COMPANY);
            inv.setInvoiceNumber("FAT-M170PW-" + (seq++));
            inv.setCustomerId(c.getId());
            inv.setWarehouseId(wA.getId());
            inv.setInvoiceDate(LocalDate.now());
            inv.setPaymentType(PaymentType.CREDIT);
            inv.setSource(DocumentSource.STANDARD);
            inv.setInvoiceProfile("TEMEL_FATURA");
            inv.setInvoiceType("SATIS");
            inv.setNetTotal(new BigDecimal("200.00"));
            inv.setVatTotal(new BigDecimal("40.00"));
            inv.setGrandTotal(new BigDecimal("240.00"));

            InvoiceItem it = new InvoiceItem();
            it.setProductId(p.getId());
            it.setQuantity(new BigDecimal("4"));
            it.setUnitPrice(new BigDecimal("50.00"));
            it.setVatRate(new BigDecimal("20"));
            it.setLineTotal(new BigDecimal("240.00"));
            it.setInvoice(inv);
            inv.getItems().add(it);
            Long invId = invoiceRepository.save(inv).getId();

            salesInvoiceService.approve(invId, userId);

            Invoice approved = invoiceRepository.findById(invId).orElseThrow();
            // BUG fixed: eskiden burada 60 (şirket-geneli karışık) olurdu; doğrusu Depo A'nın
            // kendi ortalaması olan 100.
            assertThat(approved.getItems().get(0).getUnitCost()).isEqualByComparingTo("100");
        } finally {
            setParam("INV_COST_PER_WAREHOUSE", "false");
        }
    }
}
