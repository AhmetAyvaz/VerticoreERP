package com.serp.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.serp.domain.parameter.NumeratorObjectType;
import com.serp.repository.NumeratorRepository;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

/** Q4: elle numaralanan belgeler Numaratör Yönetimi'nde tanımlı ve birbirinin sayacını tüketmez. */
@SpringBootTest
@Transactional
class NumeratorCoverageTest {

    private static final Long COMPANY = 1L;

    @Autowired NumeratorService numeratorService;
    @Autowired DocumentNumberGenerator documentNumberGenerator;
    @Autowired NumeratorRepository numeratorRepository;

    @Test
    void yeni_numaratorler_tanimli_ve_numara_uretir() {
        List<NumeratorObjectType> types = List.of(NumeratorObjectType.PROFESSIONAL_RECEIPT, NumeratorObjectType.STOCK_COUNTING,
                NumeratorObjectType.POS_RECEIPT, NumeratorObjectType.EMPLOYEE, NumeratorObjectType.STOCK_SCRAP,
                NumeratorObjectType.STOCK_TRANSFER, NumeratorObjectType.INTERNAL_TRANSFER,
                NumeratorObjectType.COMMERCIAL_AGREEMENT, NumeratorObjectType.FIXED_ASSET);
        for (NumeratorObjectType type : types) {
            assertThat(numeratorService.isDefined(COMPANY, type)).as(type + " tanımlı").isTrue();
            assertThat(documentNumberGenerator.generate(COMPANY, type, null, "XXX", "TEST_" + type)).isNotBlank().doesNotStartWith("XXX");
        }
    }

    @Test
    void fire_ve_makbuz_tahsilat_odeme_sayacini_tuketmez() {
        long before = numeratorRepository.findByCompanyIdAndObjectType(COMPANY, NumeratorObjectType.PAYMENT).orElseThrow().getCurrentCounter();
        documentNumberGenerator.generate(COMPANY, NumeratorObjectType.STOCK_SCRAP, null, "FRE", "STOCK_SCRAP");
        documentNumberGenerator.generate(COMPANY, NumeratorObjectType.PROFESSIONAL_RECEIPT, null, "MAK", "PROFESSIONAL_RECEIPT");
        long after = numeratorRepository.findByCompanyIdAndObjectType(COMPANY, NumeratorObjectType.PAYMENT).orElseThrow().getCurrentCounter();
        assertThat(after).isEqualTo(before);
    }

    @Test
    void numaratorsuz_sirkette_fallback_numara_uretilir_null_donmez() {
        numeratorRepository.delete(numeratorRepository.findByCompanyIdAndObjectType(COMPANY, NumeratorObjectType.PAYMENT).orElseThrow());
        numeratorRepository.flush();
        String no = documentNumberGenerator.generate(COMPANY, NumeratorObjectType.PAYMENT, null, "ODM", "PAYMENT");
        assertThat(no).startsWith("ODM-");
    }
}
