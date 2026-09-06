package com.serp.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.serp.domain.common.DocumentStatus;
import com.serp.domain.sales.Invoice;
import com.serp.repository.InvoiceRepository;
import java.math.BigDecimal;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. test.md 2. tur Alan 2 (Beyanname) - BUG-R2-003: Ba/Bs özeti DRAFT + PENDING_APPROVAL
 * faturaları da sayıyordu (yalnızca CANCELLED hariç tutuluyordu).
 */
@SpringBootTest
@Transactional
class TaxDeclarationServiceR2Test {

    private static final Long COMPANY = 1L;

    @Autowired TaxDeclarationService service;
    @Autowired InvoiceRepository invoiceRepository;

    private Invoice inv(String number, DocumentStatus status, String net, LocalDate date) {
        Invoice i = new Invoice();
        i.setCompanyId(COMPANY);
        i.setInvoiceNumber(number);
        i.setInvoiceDate(date);
        i.setStatus(status);
        i.setCurrency("TRY");
        i.setNetTotal(new BigDecimal(net));
        i.setVatTotal(new BigDecimal(net).multiply(new BigDecimal("0.20")));
        i.setGrandTotal(new BigDecimal(net).multiply(new BigDecimal("1.20")));
        i.setPaymentStatus("ACIK");
        return invoiceRepository.save(i);
    }

    @Test
    void baBs_excludesDraftAndPendingApproval() {
        int y = 2035;
        int m = 4;
        LocalDate d = LocalDate.of(y, m, 10);
        // Aynı isimsiz taraf (#null) altında toplanır; eşik 5000 → sadece APPROVED 40.000 kalmalı,
        // DRAFT 99.999 ve PENDING 88.888 SAYILMAMALI.
        inv("R2BABS-APP-" + System.nanoTime(), DocumentStatus.APPROVED, "40000", d);
        inv("R2BABS-DRF-" + System.nanoTime(), DocumentStatus.DRAFT, "99999", d);
        inv("R2BABS-PND-" + System.nanoTime(), DocumentStatus.PENDING_APPROVAL, "88888", d);

        TaxDeclarationService.BaBsResult r = service.baBs(COMPANY, y, m);

        // bs toplamı SADECE onaylıyı içermeli (bu aya başka onaylı fatura yoksa 40.000)
        assertThat(r.bsTotal()).isEqualByComparingTo("40000.00");
        assertThat(r.bs()).allSatisfy(row ->
                assertThat(row.amount()).isLessThanOrEqualTo(new BigDecimal("40000.00")));
    }
}
