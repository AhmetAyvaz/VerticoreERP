package com.serp.service.pricing;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/** bkz. Faz S / S1c - kanal kümesi çakışma ve eşleşme kuralları. */
class TradeRulesTest {

    @Test
    void channelsOverlap_emptyMeansAll_otherwiseIntersection() {
        assertThat(TradeRules.channelsOverlap(null, "B2B")).isTrue();
        assertThat(TradeRules.channelsOverlap("B2B", "")).isTrue();
        assertThat(TradeRules.channelsOverlap("B2B,B2C", "B2C")).isTrue();
        assertThat(TradeRules.channelsOverlap("B2B", "B2C,POS")).isFalse();
    }

    @Test
    void appliesToChannel_restrictedRuleNeedsKnownMatchingChannel() {
        assertThat(TradeRules.appliesToChannel(null, null)).isTrue();
        assertThat(TradeRules.appliesToChannel("B2B", "b2b")).isTrue();
        assertThat(TradeRules.appliesToChannel("B2B", "B2C")).isFalse();
        assertThat(TradeRules.appliesToChannel("B2B", null)).isFalse();
    }
}
