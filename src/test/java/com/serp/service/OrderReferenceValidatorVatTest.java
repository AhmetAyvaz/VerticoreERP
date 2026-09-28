package com.serp.service;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.serp.domain.parameter.MasterDataItem;
import com.serp.repository.MasterDataItemRepository;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;

/** KDV doğrulaması yalnızca şirketin KDV Oranları tablosuna (master data VAT_RATE) bağlıdır. */
class OrderReferenceValidatorVatTest {

    private static MasterDataItem rate(String code) {
        MasterDataItem i = new MasterDataItem();
        i.setCode(code);
        return i;
    }

    private static OrderReferenceValidator validatorWith(List<MasterDataItem> items) {
        MasterDataItemRepository repo = mock(MasterDataItemRepository.class);
        when(repo.findByCompanyIdAndCategoryAndIsActiveTrueOrderByDisplayOrderAscNameAsc(anyLong(), eq("VAT_RATE")))
                .thenReturn(items);
        return new OrderReferenceValidator(null, null, null, null, repo);
    }

    @Test
    void tabloda_tanimli_oran_gecer_tanimsiz_oran_reddedilir() {
        var v = validatorWith(List.of(rate("0"), rate("10"), rate("18")));
        assertDoesNotThrow(() -> v.requireAllowedVatRates(1L, List.of(new BigDecimal("18"), BigDecimal.TEN)));
        assertThrows(BusinessRuleViolationException.class,
                () -> v.requireAllowedVatRates(1L, List.of(new BigDecimal("20"))));
    }

    @Test
    void bos_tablo_hicbir_orani_kabul_etmez_ve_sayisal_olmayan_kod_atlanir() {
        var v = validatorWith(List.of(rate("abc")));
        assertThrows(BusinessRuleViolationException.class,
                () -> v.requireExplicitAllowedVatRates(1L, List.of(BigDecimal.ZERO)));
    }
}
