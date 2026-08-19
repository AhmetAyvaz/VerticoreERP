package com.serp.engine.condition;

import static org.assertj.core.api.Assertions.assertThat;

import com.serp.domain.accounting.PostingEventType;
import com.serp.engine.PostingContext;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class ConditionEvaluatorTest {

    private final ConditionEvaluator evaluator = new ConditionEvaluator(List.of(
            new EqualsConditionStrategy(),
            new NotEqualsConditionStrategy(),
            new GreaterThanConditionStrategy(),
            new LessThanConditionStrategy(),
            new InConditionStrategy()));

    private PostingContext contextWithPaymentType(String paymentType) {
        return PostingContext.builder()
                .companyId(1L)
                .eventType(PostingEventType.SALES_INVOICE_APPROVED)
                .netTotal(new BigDecimal("100"))
                .vatTotal(new BigDecimal("20"))
                .grandTotal(new BigDecimal("120"))
                .entryDate(LocalDate.now())
                .extraFields(Map.of("payment_type", paymentType))
                .build();
    }

    @Test
    void specExampleConditionMatchesCreditPayment() {
        // bkz. serp-spec.md SS9.3 "Kosul ornegi"
        String conditionJson = """
                {"all":[{"field":"payment_type","operator":"EQUALS","value":"CREDIT"}]}""";

        assertThat(evaluator.evaluate(conditionJson, contextWithPaymentType("CREDIT"))).isTrue();
        assertThat(evaluator.evaluate(conditionJson, contextWithPaymentType("CASH"))).isFalse();
    }

    @Test
    void nullConditionAlwaysMatches() {
        assertThat(evaluator.evaluate(null, contextWithPaymentType("CASH"))).isTrue();
    }

    @Test
    void inOperatorMatchesListedValues() {
        String conditionJson = """
                {"all":[{"field":"payment_type","operator":"IN","value":["CASH","CREDIT"]}]}""";
        assertThat(evaluator.evaluate(conditionJson, contextWithPaymentType("CASH"))).isTrue();
        assertThat(evaluator.evaluate(conditionJson, contextWithPaymentType("VADELI"))).isFalse();
    }

    @Test
    void greaterThanOperatorComparesAmountFields() {
        String conditionJson = """
                {"all":[{"field":"grand_total","operator":"GREATER_THAN","value":100}]}""";
        assertThat(evaluator.evaluate(conditionJson, contextWithPaymentType("CASH"))).isTrue();

        PostingContext smallContext = PostingContext.builder()
                .companyId(1L)
                .eventType(PostingEventType.SALES_INVOICE_APPROVED)
                .grandTotal(new BigDecimal("50"))
                .entryDate(LocalDate.now())
                .build();
        assertThat(evaluator.evaluate(conditionJson, smallContext)).isFalse();
    }
}
