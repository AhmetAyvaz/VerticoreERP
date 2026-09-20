package com.serp.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.when;

import com.serp.domain.accounting.JournalEntry;
import com.serp.domain.accounting.JournalEntryLine;
import com.serp.domain.accounting.PostingEventType;
import com.serp.domain.common.DocumentSource;
import com.serp.domain.inventory.Product;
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
import com.serp.repository.JournalEntryRepository;
import com.serp.repository.ProductRepository;
import com.serp.repository.StockCostLayerRepository;
import com.serp.repository.SystemParameterRepository;
import com.serp.repository.UserRepository;
import com.serp.repository.WarehouseRepository;
import com.serp.service.einvoice.EInvoiceIntegratorClient;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. PROGRESS madde 133 FAZ B ([TC-MIZAN-009 / TC-DEPO-061]) - gerçek stok maliyet motoru
 * (FIFO / hareketli ağırlıklı ortalama) + SMM (621/153) yevmiye kaydı.
 */
@SpringBootTest
@Transactional
class Madde133CostEngineTest {

    private static final Long COMPANY = 1L;

    @Autowired StockCostService stockCostService;
    @Autowired StockMovementService stockMovementService;
    @Autowired ProductRepository productRepository;
    @Autowired StockCostLayerRepository layerRepository;
    @Autowired SystemParameterRepository systemParameterRepository;
    @Autowired SalesInvoiceService salesInvoiceService;
    @Autowired CustomerRepository customerRepository;
    @Autowired WarehouseRepository warehouseRepository;
    @Autowired InvoiceRepository invoiceRepository;
    @Autowired JournalEntryRepository journalEntryRepository;
    @Autowired UserRepository userRepository;

    @MockBean EInvoiceIntegratorClient eInvoiceIntegratorClient;

    private long seq = System.nanoTime() % 100000;

    private void setMethod(String v) {
        systemParameterRepository.findByCompanyIdAndParamKey(COMPANY, "INV_VALUATION_METHOD").ifPresent(sp -> {
            sp.setParamValue(v);
            systemParameterRepository.save(sp);
        });
    }

    private Product product() {
        Product p = new Product();
        p.setCompanyId(COMPANY);
        p.setStockCode("M133C-" + (seq++));
        p.setProductName("Maliyet Test");
        p.setUnit("ADET");
        p.setCurrentStock(BigDecimal.ZERO);
        return productRepository.save(p);
    }

    @Test
    void weightedAverage_recomputesOnEachInbound() {
        setMethod("WEIGHTED_AVERAGE");
        Product p = product();
        stockMovementService.recordIn(COMPANY, p.getId(), null, StockMovementType.ACILIS, 1L, new BigDecimal("10"), new BigDecimal("10"));
        stockMovementService.recordIn(COMPANY, p.getId(), null, StockMovementType.FATURA_GIRIS, 2L, new BigDecimal("10"), new BigDecimal("20"));

        Product after = productRepository.findById(p.getId()).orElseThrow();
        assertThat(after.getMovingAvgCost()).isEqualByComparingTo("15.0000");
        assertThat(stockCostService.consumeOutbound(COMPANY, p.getId(), new BigDecimal("5"))).isEqualByComparingTo("15.0000");
    }

    @Test
    void fifo_consumesOldestLayerFirst() {
        setMethod("FIFO");
        Product p = product();
        stockMovementService.recordIn(COMPANY, p.getId(), null, StockMovementType.ACILIS, 1L, new BigDecimal("10"), new BigDecimal("10"));
        stockMovementService.recordIn(COMPANY, p.getId(), null, StockMovementType.FATURA_GIRIS, 2L, new BigDecimal("10"), new BigDecimal("12"));

        var out = stockMovementService.recordOut(COMPANY, p.getId(), null, StockMovementType.FATURA_CIKIS, 3L, new BigDecimal("15"), BigDecimal.ZERO);
        // (10×10 + 5×12) / 15 = 160/15 = 10.6667
        assertThat(out.getRunningAvgCost()).isEqualByComparingTo("10.6667");

        var layers = layerRepository.findOpenFifo(COMPANY, p.getId());
        assertThat(layers).hasSize(1);
        assertThat(layers.get(0).getUnitCost()).isEqualByComparingTo("12");
        assertThat(layers.get(0).getQtyRemaining()).isEqualByComparingTo("5");
    }

    @Test
    void salesInvoice_postsBalancedCogsJournal() {
        setMethod("WEIGHTED_AVERAGE");
        lenient().when(eInvoiceIntegratorClient.send(anyLong(), any(), any(), any()))
                .thenReturn(new EInvoiceIntegratorClient.IntegratorSendResult(true, 200, "<ok/>", null));

        Product p = product();
        stockMovementService.recordIn(COMPANY, p.getId(), null, StockMovementType.ACILIS, 1L, new BigDecimal("100"), new BigDecimal("40"));

        User u = new User();
        u.setCompanyId(COMPANY);
        u.setUsername("m133c." + (seq++));
        u.setFullName("M133C");
        u.setRole(UserRole.MUHASEBECI);
        Long userId = userRepository.save(u).getId();

        Customer c = new Customer();
        c.setCompanyId(COMPANY);
        c.setCustomerCode("M133C-" + (seq++));
        c.setCompanyName("Musteri");
        c = customerRepository.save(c);

        Warehouse w = new Warehouse();
        w.setCompanyId(COMPANY);
        w.setWarehouseName("M133C Depo " + (seq++));
        w.setWarehouseType(WarehouseType.FIXED);
        w = warehouseRepository.save(w);

        Invoice inv = new Invoice();
        inv.setCompanyId(COMPANY);
        inv.setInvoiceNumber("FAT-C-" + (seq++));
        inv.setCustomerId(c.getId());
        inv.setWarehouseId(w.getId());
        inv.setInvoiceDate(LocalDate.now());
        inv.setPaymentType(PaymentType.CREDIT);
        inv.setSource(DocumentSource.STANDARD);
        inv.setInvoiceProfile("TEMEL_FATURA");
        inv.setInvoiceType("SATIS");
        inv.setNetTotal(new BigDecimal("1000.00"));
        inv.setVatTotal(new BigDecimal("200.00"));
        inv.setGrandTotal(new BigDecimal("1200.00"));

        InvoiceItem it = new InvoiceItem();
        it.setProductId(p.getId());
        it.setQuantity(new BigDecimal("10"));
        it.setUnitPrice(new BigDecimal("100.00"));
        it.setVatRate(new BigDecimal("20"));
        it.setLineTotal(new BigDecimal("1200.00"));
        it.setInvoice(inv);
        inv.getItems().add(it);
        Long invId = invoiceRepository.save(inv).getId();

        salesInvoiceService.approve(invId, userId);
        salesInvoiceService.sendToGib(invId, userId);
        salesInvoiceService.confirmEfatura(invId, userId);

        JournalEntry cogs = journalEntryRepository.findAll().stream()
                .filter(e -> invId.equals(e.getSourceDocumentId()) && e.getSourceEvent() == PostingEventType.COGS_POSTED)
                .findFirst().orElseThrow(() -> new AssertionError("SMM yevmiyesi yok"));
        List<JournalEntryLine> lines = cogs.getLines();
        BigDecimal debit = lines.stream().map(JournalEntryLine::getDebit).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal credit = lines.stream().map(JournalEntryLine::getCredit).reduce(BigDecimal.ZERO, BigDecimal::add);
        assertThat(debit).isEqualByComparingTo(credit);
        // 10 adet × 40 TL maliyet = 400
        assertThat(debit).isEqualByComparingTo("400.00");
        // bkz. test.md SAT-03 (madde 242 FAZ 5) - 621 artık 600/153 ile AYNI desende KDV oranına
        // bölünüyor (V213); %20 KDV'li ürün → 621.01 fallback DEĞİL, 621.20.
        assertThat(lines).anyMatch(l -> l.getAccountCode().equals("621.20") && l.getDebit().signum() > 0);
        // bkz. test.md BUG-0002 - stok relief'i ürünün KDV oranına göre 153.xx alt hesabına
        // bölünür ({VAT_SUBACCOUNT_153}); %20 KDV'li ürün → 153.20.
        assertThat(lines).anyMatch(l -> l.getAccountCode().equals("153.20") && l.getCredit().signum() > 0);
    }
}
