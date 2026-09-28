package com.serp.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.serp.domain.accounting.JournalEntry;
import com.serp.domain.accounting.JournalEntryLine;
import com.serp.domain.inventory.Product;
import com.serp.domain.inventory.Warehouse;
import com.serp.domain.inventory.WarehouseType;
import com.serp.domain.parameter.ParameterDataType;
import com.serp.domain.parameter.SystemParameter;
import com.serp.domain.sales.Customer;
import com.serp.domain.sales.PosReceipt;
import com.serp.domain.user.UserRole;
import com.serp.repository.CustomerRepository;
import com.serp.repository.JournalEntryRepository;
import com.serp.repository.PosReceiptRepository;
import com.serp.repository.ProductRepository;
import com.serp.repository.SystemParameterRepository;
import com.serp.repository.WarehouseRepository;
import com.serp.security.AuthenticatedPrincipal;
import com.serp.web.dto.PosReceiptCreateRequestDto;
import com.serp.web.dto.PosReceiptItemRequestDto;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.annotation.Transactional;

/** bkz. PROGRESS madde 136 MODÜL 1 - Gün Sonu (Z-Raporu) icmali: faturalanmamış perakende fişler
 * Nihai Tüketici adına TEK e-Arşiv faturasına konsolide edilir; münferit kurumsal e-Fatura hariç. */
@SpringBootTest
@Transactional
class Madde136PosDayEndTest {

    private static final Long COMPANY = 1L;

    @Autowired PosReceiptService posReceiptService;
    @Autowired PosDayEndService posDayEndService;
    @Autowired ProductRepository productRepository;
    @Autowired WarehouseRepository warehouseRepository;
    @Autowired CustomerRepository customerRepository;
    @Autowired PosReceiptRepository posReceiptRepository;
    @Autowired JournalEntryRepository journalEntryRepository;
    @Autowired SystemParameterRepository systemParameterRepository;

    private long seq = System.nanoTime() % 100000;

    @AfterEach
    void clear() {
        SecurityContextHolder.clearContext();
    }

    private void setParam(String key, String value) {
        systemParameterRepository.findByCompanyIdAndParamKey(COMPANY, key).ifPresentOrElse(
                sp -> { sp.setParamValue(value); systemParameterRepository.saveAndFlush(sp); },
                () -> {
                    SystemParameter sp = new SystemParameter();
                    sp.setCompanyId(COMPANY);
                    sp.setParamKey(key);
                    sp.setParamValue(value);
                    sp.setDataType(ParameterDataType.STRING);
                    sp.setModule("SALES");
                    systemParameterRepository.saveAndFlush(sp);
                });
    }

    @Test
    void dayEnd_consolidatesUnbilledReceiptsIntoSingleInvoice_excludingCorporate() {
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                new AuthenticatedPrincipal(1L, COMPANY, "admin", UserRole.ADMIN, 0L), "x", List.of()));
        setParam("POS_ENABLED", "true");

        Product p = new Product();
        p.setCompanyId(COMPANY);
        p.setStockCode("M136DE-" + (seq++));
        p.setProductName("Gün Sonu Ürün");
        p.setUnit("ADET");
        p.setSalesPrice(new BigDecimal("100"));
        p.setSalesVatRate(new BigDecimal("20"));
        p.setPurchasePrice(new BigDecimal("40"));
        p.setCurrentStock(new BigDecimal("100"));
        p = productRepository.save(p);

        Warehouse w = new Warehouse();
        w.setCompanyId(COMPANY);
        w.setWarehouseName("M136DE Depo " + (seq++));
        w.setWarehouseType(WarehouseType.FIXED);
        w = warehouseRepository.save(w);

        Customer retail = new Customer();
        retail.setCompanyId(COMPANY);
        retail.setCustomerCode("M136DE-RETAIL-" + (seq++));
        retail.setCompanyName("Nihai Tüketici (Test)");
        retail = customerRepository.save(retail);
        customerRepository.findFirstByCompanyIdAndRetailDefaultTrueAndIsDeletedFalse(COMPANY).ifPresent(c -> {
            c.setRetailDefault(false);
            customerRepository.saveAndFlush(c);
        });
        retail.setRetailDefault(true);
        customerRepository.saveAndFlush(retail);

        Long r1 = createReceipt(w.getId(), retail.getId(), p.getId(), "2", false).getId();
        Long r2 = createReceipt(w.getId(), retail.getId(), p.getId(), "3", false).getId();
        Long corp = createReceipt(w.getId(), retail.getId(), p.getId(), "1", true).getId();

        var result = posDayEndService.run(COMPANY, w.getId(), null, java.time.LocalDate.now(), 1L);
        assertThat(result.receiptCount()).isEqualTo(2);
        assertThat(result.invoiceId()).isNotNull();

        assertThat(posReceiptRepository.findById(r1).orElseThrow().getIsDayEnded()).isTrue();
        assertThat(posReceiptRepository.findById(r2).orElseThrow().getIsDayEnded()).isTrue();
        assertThat(posReceiptRepository.findById(corp).orElseThrow().getIsDayEnded()).isFalse();
        assertThat(posReceiptRepository.findById(r1).orElseThrow().getInvoiceId()).isEqualTo(result.invoiceId());

        // ikinci kez çalıştırınca fiş kalmaz
        assertThat(posDayEndService.preview(COMPANY, w.getId(), null, java.time.LocalDate.now()).receiptCount())
                .isEqualTo(0);

        // gün sonu faturası yevmiyesi dengeli
        List<JournalEntry> entries = journalEntryRepository.findAll().stream()
                .filter(e -> result.invoiceId().equals(e.getSourceDocumentId()))
                .toList();
        assertThat(entries).isNotEmpty();
        for (JournalEntry e : entries) {
            BigDecimal d = e.getLines().stream().map(JournalEntryLine::getDebit).reduce(BigDecimal.ZERO, BigDecimal::add);
            BigDecimal cr = e.getLines().stream().map(JournalEntryLine::getCredit).reduce(BigDecimal.ZERO, BigDecimal::add);
            assertThat(d).isEqualByComparingTo(cr);
        }

        // fiş kesilirken düşen stok gün sonu faturasıyla ikinci kez düşmemeli (100 - 2 - 3 - 1)
        assertThat(productRepository.findById(p.getId()).orElseThrow().getCurrentStock()).isEqualByComparingTo("94");
    }

    private PosReceipt createReceipt(Long warehouseId, Long customerId, Long productId, String qty, boolean corporate) {
        PosReceiptCreateRequestDto req = new PosReceiptCreateRequestDto();
        req.setWarehouseId(warehouseId);
        req.setCustomerId(customerId);
        req.setCorporateEinvoice(corporate);
        req.setPaymentType("NAKIT");
        PosReceiptItemRequestDto line = new PosReceiptItemRequestDto();
        line.setProductId(productId);
        line.setQuantity(new BigDecimal(qty));
        line.setUnitPrice(new BigDecimal("100"));
        line.setVatRate(new BigDecimal("20"));
        req.setItems(List.of(line));
        BigDecimal total = new BigDecimal(qty).multiply(new BigDecimal("120"));
        req.setCashAmount(total);
        return posReceiptService.create(COMPANY, 1L, req);
    }
}
