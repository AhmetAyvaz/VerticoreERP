package com.serp.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.serp.domain.parameter.NumeratorObjectType;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

/** bkz. Faz S / S1f - kanal sipariş numarası serileri tanımlı, kanal başına ayrı sayaç, ERP sipariş sayacını tüketmez. */
@SpringBootTest
@Transactional
class ChannelOrderNumeratorTest {

    private static final Long COMPANY = 1L;

    @Autowired NumeratorService numeratorService;
    @Autowired DocumentNumberGenerator documentNumberGenerator;

    @Test
    void channelSeries_areDefined_withOwnPrefixAndSeparateCounters() {
        List<NumeratorObjectType> types = List.of(NumeratorObjectType.CHANNEL_ORDER_B2B,
                NumeratorObjectType.CHANNEL_ORDER_B2C, NumeratorObjectType.CHANNEL_ORDER_MARKETPLACE);
        for (NumeratorObjectType t : types) {
            assertThat(numeratorService.isDefined(COMPANY, t)).as(t + " tanımlı").isTrue();
        }
        String b2b1 = documentNumberGenerator.generate(COMPANY, NumeratorObjectType.CHANNEL_ORDER_B2B, null, "XXX", "T_B2B");
        String b2b2 = documentNumberGenerator.generate(COMPANY, NumeratorObjectType.CHANNEL_ORDER_B2B, null, "XXX", "T_B2B");
        String web = documentNumberGenerator.generate(COMPANY, NumeratorObjectType.CHANNEL_ORDER_B2C, null, "XXX", "T_B2C");
        String pzr = documentNumberGenerator.generate(COMPANY, NumeratorObjectType.CHANNEL_ORDER_MARKETPLACE, null, "XXX", "T_PZR");

        assertThat(b2b1).startsWith("B2B-").isNotEqualTo(b2b2);
        assertThat(web).startsWith("WEB-");
        assertThat(pzr).startsWith("PZR-");
    }

    @Test
    void channelSeries_doNotConsumeErpSalesOrderCounter() {
        String before = documentNumberGenerator.generate(COMPANY, NumeratorObjectType.SALES_ORDER, null, "SIP", "SALES_ORDER");
        documentNumberGenerator.generate(COMPANY, NumeratorObjectType.CHANNEL_ORDER_B2C, null, "XXX", "T_B2C");
        String after = documentNumberGenerator.generate(COMPANY, NumeratorObjectType.SALES_ORDER, null, "SIP", "SALES_ORDER");
        long b = Long.parseLong(before.substring(before.lastIndexOf('-') + 1));
        long a = Long.parseLong(after.substring(after.lastIndexOf('-') + 1));
        assertThat(a).isEqualTo(b + 1);
    }
}
