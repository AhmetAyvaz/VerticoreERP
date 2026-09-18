package com.serp.engine;

import static org.assertj.core.api.Assertions.assertThat;

import com.serp.domain.accounting.PostingEventType;
import java.math.BigDecimal;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;

/**
 * bkz. PROGRESS madde 241 FAZ 0 - {@link PostingContext#ofPayroll}/{@link
 * PostingContext#ofProfessionalReceipt} artık net/vat/grand/cost overload'ının YANINA açık
 * isimli {@code extraFields} de ekliyor (yeni motorun kullanacağı, madde 241 FAZ 2'de eski
 * alanlar kaldırılana kadar). Bu test İKİ garantiyi kilitler: (1) eski alanlar hâlâ CANLI
 * {@code PostingRuleEngine}'in okuduğu BİREBİR AYNI değerleri taşıyor (sıfır regresyon), (2)
 * yeni extraFields doğru değerlerle dolu (gelecekteki motor için sözleşme).
 */
class PostingContextNamedAmountsTest {

    @Test
    void ofPayroll_addsNamedExtraFields_withoutChangingLegacyOverloadedFields() {
        PostingContext.PayrollPostingRequest request = new PostingContext.PayrollPostingRequest(
                1L, PostingEventType.HR_PAYROLL_POSTED, 55L,
                new BigDecimal("10000.00"), new BigDecimal("2050.00"),
                new BigDecimal("6500.00"), new BigDecimal("1200.00"),
                LocalDate.of(2026, 9, 1), 1L, "Toplu Maaş Tahakkuk Fişi");

        PostingContext ctx = PostingContext.ofPayroll(request);

        // bkz. sınıf yorumu (1) - eski overload BİREBİR korunuyor.
        assertThat(ctx.getNetTotal()).isEqualByComparingTo("10000.00");
        assertThat(ctx.getVatTotal()).isEqualByComparingTo("2050.00");
        assertThat(ctx.getGrandTotal()).isEqualByComparingTo("6500.00");
        assertThat(ctx.getCostTotal()).isEqualByComparingTo("1200.00");

        // bkz. sınıf yorumu (2) - yeni, açık isimli extraFields.
        assertThat((BigDecimal) ctx.getField("payroll_employer_cost")).isEqualByComparingTo("10000.00");
        assertThat((BigDecimal) ctx.getField("payroll_sgk_employer")).isEqualByComparingTo("2050.00");
        assertThat((BigDecimal) ctx.getField("payroll_net_payable")).isEqualByComparingTo("6500.00");
        assertThat((BigDecimal) ctx.getField("payroll_income_tax_withholding")).isEqualByComparingTo("1200.00");
    }

    @Test
    void ofProfessionalReceipt_addsNamedExtraFields_withoutChangingLegacyOverloadedFields() {
        PostingContext.ProfessionalReceiptPostingRequest request = new PostingContext.ProfessionalReceiptPostingRequest(
                1L, PostingEventType.PROFESSIONAL_RECEIPT_SMM_POSTED, 77L,
                new BigDecimal("5000.00"), new BigDecimal("1000.00"),
                new BigDecimal("1000.00"), new BigDecimal("5000.00"),
                "100.01", LocalDate.of(2026, 9, 1), 1L, "e-SMM Makbuzu Onayı");

        PostingContext ctx = PostingContext.ofProfessionalReceipt(request);

        // bkz. sınıf yorumu (1) - eski overload BİREBİR korunuyor.
        assertThat(ctx.getNetTotal()).isEqualByComparingTo("5000.00");
        assertThat(ctx.getVatTotal()).isEqualByComparingTo("1000.00");
        assertThat(ctx.getCostTotal()).isEqualByComparingTo("1000.00");
        assertThat(ctx.getGrandTotal()).isEqualByComparingTo("5000.00");

        // bkz. sınıf yorumu (2) - yeni, açık isimli extraFields (+ önceden var olan selected_account_code).
        assertThat(ctx.getField("selected_account_code")).isEqualTo("100.01");
        assertThat((BigDecimal) ctx.getField("receipt_gross_amount")).isEqualByComparingTo("5000.00");
        assertThat((BigDecimal) ctx.getField("receipt_vat_amount")).isEqualByComparingTo("1000.00");
        assertThat((BigDecimal) ctx.getField("receipt_withholding_amount")).isEqualByComparingTo("1000.00");
        assertThat((BigDecimal) ctx.getField("receipt_net_payable")).isEqualByComparingTo("5000.00");
    }
}
