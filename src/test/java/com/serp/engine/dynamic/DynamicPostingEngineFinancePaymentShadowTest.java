package com.serp.engine.dynamic;

import static org.assertj.core.api.Assertions.assertThat;

import com.serp.domain.accounting.PostingEventType;
import com.serp.domain.common.PartyType;
import com.serp.engine.PostingContext;
import com.serp.engine.PostingRuleEngine;
import com.serp.engine.ResolvedPosting;
import com.serp.engine.ResolvedPostingLine;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. PROGRESS madde 241 FAZ 4 - Tahsilat/Ödeme (FINANCE_PAYMENT_POSTED), 5 dallı öncelik
 * zincirinin (id 19/20/21 öncelik 5, id 17/18 öncelik 10) HER dalı için ayrı senaryo - bkz.
 * `PostingBlueprintRegistry#registerFinancePaymentFamily` guard cebiri yorumu.
 */
@SpringBootTest
@Transactional
class DynamicPostingEngineFinancePaymentShadowTest {

    private static final Long COMPANY = 1L;

    @Autowired PostingRuleEngine postingRuleEngine;
    @Autowired DynamicPostingEngine dynamicPostingEngine;

    @Test
    void komisyonluPosTahsilat_matchesOldEngine() {
        Map<String, Object> extra = baseExtra("TAHSILAT", "POS", "false");
        extra.put("gross_amount", "1000.00");
        extra.put("commission_amount", "20.00");
        extra.put("commission_vat_amount", "4.00");
        extra.put("net_cash_amount", "976.00");
        assertShadowMatch(ctx(extra));
    }

    @Test
    void masrafliBankaHavaleOdeme_matchesOldEngine() {
        Map<String, Object> extra = baseExtra("ODEME", "BANKA", "true");
        extra.put("gross_amount", "1000.00");
        extra.put("bank_fee_amount", "10.00");
        extra.put("bank_fee_vat_amount", "1.80");
        extra.put("net_cash_amount", "1011.80");
        assertShadowMatch(ctx(extra));
    }

    @Test
    void masrafliBankaHavaleTahsilat_matchesOldEngine() {
        Map<String, Object> extra = baseExtra("TAHSILAT", "BANKA", "true");
        extra.put("gross_amount", "1000.00");
        extra.put("bank_fee_amount", "10.00");
        extra.put("bank_fee_vat_amount", "1.80");
        extra.put("net_cash_amount", "988.20");
        assertShadowMatch(ctx(extra));
    }

    @Test
    void nakitHavaleTahsilatMasrafsiz_matchesOldEngine() {
        Map<String, Object> extra = baseExtra("TAHSILAT", "KASA", "false");
        extra.put("gross_amount", "1000.00");
        extra.put("net_cash_amount", "1000.00");
        assertShadowMatch(ctx(extra));
    }

    @Test
    void nakitHavaleOdemeMasrafsiz_matchesOldEngine() {
        Map<String, Object> extra = baseExtra("ODEME", "KASA", "false");
        extra.put("gross_amount", "1000.00");
        extra.put("net_cash_amount", "1000.00");
        assertShadowMatch(ctx(extra));
    }

    private Map<String, Object> baseExtra(String direction, String accountType, String hasBankFee) {
        Map<String, Object> extra = new HashMap<>();
        extra.put("payment_direction", direction);
        extra.put("account_type", accountType);
        extra.put("has_bank_fee", hasBankFee);
        extra.put("party_account_code", "120.01");
        extra.put("selected_account_code", "100.01");
        extra.put("commission_expense_account_code", "770.04");
        extra.put("commission_vat_account_code", "191.05");
        extra.put("bank_fee_vat_account_code", "191.01");
        extra.put("commission_amount", "0.00");
        extra.put("commission_vat_amount", "0.00");
        extra.put("bank_fee_amount", "0.00");
        extra.put("bank_fee_vat_amount", "0.00");
        return extra;
    }

    private PostingContext ctx(Map<String, Object> extra) {
        return PostingContext.builder()
                .companyId(COMPANY)
                .eventType(PostingEventType.FINANCE_PAYMENT_POSTED)
                .sourceDocumentId(1L)
                .partyType(PartyType.CUSTOMER)
                .partyId(1L)
                .entryDate(LocalDate.now())
                .description("Gölge Karşılaştırma - Tahsilat/Ödeme")
                .extraFields(extra)
                .build();
    }

    private void assertShadowMatch(PostingContext ctx) {
        Optional<ResolvedPosting> oldResult = postingRuleEngine.resolve(ctx);
        Optional<ResolvedPosting> newResult = dynamicPostingEngine.resolve(ctx);
        assertThat(oldResult).as("eski motor bir sonuç üretmeli").isPresent();
        assertThat(newResult).as("yeni motor bir sonuç üretmeli").isPresent();
        assertThat(grouped(newResult.get().lines()))
                .as("yeni motor eski motorla BİREBİR aynı üretmeli")
                .isEqualTo(grouped(oldResult.get().lines()));
    }

    private Map<String, BigDecimal> grouped(List<ResolvedPostingLine> lines) {
        Map<String, BigDecimal> map = new TreeMap<>();
        for (ResolvedPostingLine l : lines) {
            if (l.amount() == null || l.amount().signum() == 0) {
                continue;
            }
            map.merge(l.accountCode() + "/" + l.side(), l.amount(), BigDecimal::add);
        }
        return map;
    }
}
