package com.serp.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.serp.domain.accounting.JournalEntry;
import com.serp.domain.accounting.JournalEntryLine;
import com.serp.domain.accounting.PostingEventType;
import com.serp.domain.inventory.Product;
import com.serp.domain.inventory.Warehouse;
import com.serp.domain.inventory.WarehouseType;
import com.serp.domain.sales.Customer;
import com.serp.domain.sales.PosReceipt;
import com.serp.domain.sales.PosReceiptPayment;
import com.serp.repository.CustomerRepository;
import com.serp.repository.JournalEntryRepository;
import com.serp.repository.ProductRepository;
import com.serp.repository.WarehouseRepository;
import com.serp.web.dto.PosReceiptCreateRequestDto;
import com.serp.web.dto.PosReceiptCreateRequestDto.PosPaymentLegDto;
import com.serp.web.dto.PosReceiptItemRequestDto;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. PROGRESS madde 133 FAZ B ([TC-POS-003 / TC-POS-004]) - POS parçalı ödeme: N bileşen
 * (Nakit + Kart + Açık Hesap) + bileşen bazında dengeli tahsilat yevmiyesi (100/108 → 120).
 */
@SpringBootTest
@Transactional
class Madde133PosSplitTest {

    private static final Long COMPANY = 1L;

    @Autowired PosReceiptService posReceiptService;
    @Autowired ProductRepository productRepository;
    @Autowired WarehouseRepository warehouseRepository;
    @Autowired CustomerRepository customerRepository;
    @Autowired JournalEntryRepository journalEntryRepository;
    @Autowired com.serp.repository.SystemParameterRepository systemParameterRepository;

    private long seq = System.nanoTime() % 100000;

    private void enablePos() {
        systemParameterRepository.findByCompanyIdAndParamKey(COMPANY, "POS_ENABLED").ifPresent(sp -> {
            sp.setParamValue("true");
            systemParameterRepository.save(sp);
        });
    }

    @Test
    void splitPayment_persistsLegs_andPostsBalancedCollectionJournals() {
        enablePos();
        Product p = new Product();
        p.setCompanyId(COMPANY);
        p.setStockCode("M133POS-" + (seq++));
        p.setProductName("POS Urun");
        p.setUnit("ADET");
        p.setSalesPrice(new BigDecimal("100"));
        p.setSalesVatRate(BigDecimal.ZERO);
        p.setCurrentStock(new BigDecimal("50"));
        p = productRepository.save(p);

        Warehouse w = new Warehouse();
        w.setCompanyId(COMPANY);
        w.setWarehouseName("M133POS Depo " + (seq++));
        w.setWarehouseType(WarehouseType.FIXED);
        w = warehouseRepository.save(w);

        Customer c = new Customer();
        c.setCompanyId(COMPANY);
        c.setCustomerCode("M133POS-" + (seq++));
        c.setCompanyName("POS Musteri");
        c = customerRepository.save(c);

        PosReceiptCreateRequestDto req = new PosReceiptCreateRequestDto();
        req.setWarehouseId(w.getId());
        req.setCustomerId(c.getId());
        req.setPaymentType("PARCALI");
        PosReceiptItemRequestDto line = new PosReceiptItemRequestDto();
        line.setProductId(p.getId());
        line.setQuantity(BigDecimal.ONE);
        line.setUnitPrice(new BigDecimal("100"));
        line.setVatRate(BigDecimal.ZERO);
        req.setItems(List.of(line));
        req.setPayments(List.of(
                leg("NAKIT", "40"), leg("KREDI_KARTI", "40"), leg("ACIK_HESAP", "20")));

        PosReceipt saved = posReceiptService.create(COMPANY, 1L, req);

        assertThat(saved.getGrandTotal()).isEqualByComparingTo("100.00");
        assertThat(saved.getPaidAmount()).isEqualByComparingTo("80.00");
        assertThat(saved.getOpenAmount()).isEqualByComparingTo("20.00");

        List<PosReceiptPayment> legs = posReceiptService.paymentsOf(saved.getId());
        assertThat(legs).extracting(PosReceiptPayment::getMethod)
                .containsExactlyInAnyOrder("NAKIT", "KREDI_KARTI", "ACIK_HESAP");

        List<JournalEntry> entries = journalEntryRepository.findAll().stream()
                .filter(e -> saved.getId().equals(e.getSourceDocumentId())
                        && e.getSourceEvent() == PostingEventType.POS_RECEIPT_POSTED)
                .toList();
        assertThat(entries).hasSize(2); // açık hesap için fiş yok
        for (JournalEntry e : entries) {
            BigDecimal d = e.getLines().stream().map(JournalEntryLine::getDebit).reduce(BigDecimal.ZERO, BigDecimal::add);
            BigDecimal cr = e.getLines().stream().map(JournalEntryLine::getCredit).reduce(BigDecimal.ZERO, BigDecimal::add);
            assertThat(d).isEqualByComparingTo(cr);
            assertThat(e.getLines()).anyMatch(l -> l.getAccountCode().equals("120.01") && l.getCredit().signum() > 0);
        }
        List<String> debitAccounts = entries.stream().flatMap(e -> e.getLines().stream())
                .filter(l -> l.getDebit() != null && l.getDebit().signum() > 0)
                .map(JournalEntryLine::getAccountCode).toList();
        assertThat(debitAccounts).containsExactlyInAnyOrder("100.01", "108.01");
    }

    private static PosPaymentLegDto leg(String method, String amount) {
        PosPaymentLegDto d = new PosPaymentLegDto();
        d.setMethod(method);
        d.setAmount(new BigDecimal(amount));
        return d;
    }
}
