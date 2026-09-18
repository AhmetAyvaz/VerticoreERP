package com.serp.engine;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.serp.domain.accounting.JournalEntry;
import com.serp.domain.accounting.PostingEventType;
import com.serp.domain.common.PartyType;
import com.serp.engine.token.PartyAccountTokenStrategy;
import com.serp.service.JournalPostingService;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. kullanıcı sorusu "hesap tanımını atlarsa kullanıcıyı açıklayıcı şekilde yönlendiriyor mu"
 * denetimi - 2 ayrı mekanizmayı doğrular:
 * 1. Router'ların (VatRateAccountRouter) formül-fallback'i artık {@link PostingWarningCollector}
 *    üzerinden toplanıyor VE {@link JournalPostingService} bunu oluşturulan fişin açıklamasına
 *    ekliyor - önceden bu SADECE backend log'unda görünüyordu.
 * 2. Zorunlu bir extraField hesap kodu boşsa fırlatılan istisna artık teknik bir alan adı
 *    ("extraFields.party_account_code bos") yerine muhasebeci-dostu bir açıklama + hangi Hesap
 *    Bağlantısı ekranından düzeltileceğini içeriyor.
 */
@SpringBootTest
@Transactional
class PostingWarningGuidanceTest {

    private static final Long COMPANY = 1L;
    private static final Long PRODUCT_ID = 999997L;

    @Autowired JournalPostingService journalPostingService;
    @Autowired VatRateAccountRouter vatRateAccountRouter;
    @Autowired PartyAccountTokenStrategy partyAccountTokenStrategy;

    @Test
    void unknownVatRateFallback_isCollectedByWarningCollector() {
        // bkz. sınıf yorumu 1 - hesap planında olmayan bir KDV oranı (%37) istendiğinde
        // VatRateAccountRouter '600.01'e düşer VE bunu PostingWarningCollector'a bildirir.
        PostingWarningCollector.drainAndClear();
        String resolved = vatRateAccountRouter.resolveAccountForBaseAndRate(COMPANY, "600", new BigDecimal("37"));
        assertThat(resolved).isEqualTo("600.01");
        List<String> warnings = PostingWarningCollector.drainAndClear();
        assertThat(warnings).hasSize(1);
        assertThat(warnings.get(0))
                .contains("600.37")
                .contains("600.01")
                .contains("Vergi Hesap Bağlantısı");
    }

    @Test
    void unknownVatRateFallback_isEmbeddedInJournalEntryDescription() {
        // bkz. sınıf yorumu 1 - uçtan uca: SALES_INVOICE_APPROVED, %37 KDV oranıyla (hesap
        // planında YOK) postalanınca fiş yine dengeli üretilir AMA açıklamasında ⚠ uyarısı olur.
        BigDecimal net = new BigDecimal("1000.00");
        BigDecimal vat = new BigDecimal("370.00");
        BigDecimal grand = net.add(vat);
        PostingContext ctx = PostingContext.builder()
                .companyId(COMPANY)
                .eventType(PostingEventType.SALES_INVOICE_APPROVED)
                .sourceDocumentId(1L)
                .netTotal(net)
                .vatTotal(vat)
                .grandTotal(grand)
                .partyType(PartyType.CUSTOMER)
                .partyId(1L)
                .entryDate(LocalDate.now())
                .description("Test - Bilinmeyen KDV Oranı")
                .extraFields(java.util.Map.of("payment_type", "CREDIT"))
                .vatBreakdown(List.of(new VatBreakdownLine(new BigDecimal("37"), net, vat, BigDecimal.ZERO)))
                .productAccountBreakdown(List.of(
                        new ProductAccountBreakdownLine(PRODUCT_ID, null, new BigDecimal("37"), net, vat, BigDecimal.ZERO)))
                .build();

        Optional<JournalEntry> result = journalPostingService.postOrWarn(ctx);
        assertThat(result).isPresent();
        JournalEntry entry = result.get();
        assertThat(entry.getDescription()).contains("⚠").contains("Vergi Hesap Bağlantısı");

        BigDecimal debit = entry.getLines().stream()
                .map(l -> l.getDebit() == null ? BigDecimal.ZERO : l.getDebit())
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal credit = entry.getLines().stream()
                .map(l -> l.getCredit() == null ? BigDecimal.ZERO : l.getCredit())
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        assertThat(debit).isEqualByComparingTo(credit);
        assertThat(debit).isEqualByComparingTo(grand);
    }

    @Test
    void missingExtraFieldAccount_throwsDescriptiveMessage_notRawFieldName() {
        // bkz. sınıf yorumu 2 - {PARTY_ACCOUNT} token'ı extraFields.party_account_code boşken
        // artık teknik bir mesaj DEĞİL, "Carinin hesap kodu çözülemedi..." + hangi ekrandan
        // düzeltileceğini söyleyen bir mesaj fırlatır.
        PostingContext ctx = PostingContext.builder()
                .companyId(COMPANY)
                .eventType(PostingEventType.FINANCE_PAYMENT_POSTED)
                .sourceDocumentId(1L)
                .entryDate(LocalDate.now())
                .description("Test - Eksik Cari Hesabı")
                .build();

        assertThatThrownBy(() -> partyAccountTokenStrategy.resolve(ctx))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Carinin hesap kodu çözülemedi")
                .hasMessageContaining("Cari Hesap Bağlantısı");
    }
}
