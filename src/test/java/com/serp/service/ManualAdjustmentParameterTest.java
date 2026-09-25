package com.serp.service;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.serp.domain.inventory.StockVoucher;
import com.serp.domain.inventory.StockVoucherType;
import com.serp.repository.SystemParameterRepository;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

/** INV_TX_ALLOW_MANUAL_ADJUSTMENT=false iken elle stok düzeltme (OPENING) fişi girilemez. */
@SpringBootTest
@Transactional
class ManualAdjustmentParameterTest {

    @Autowired StockVoucherService stockVoucherService;
    @Autowired SystemParameterRepository parameterRepository;

    @Test
    void openingVoucherRejectedWhenManualAdjustmentDisabled() {
        var row = parameterRepository.findByCompanyIdAndParamKey(1L, "INV_TX_ALLOW_MANUAL_ADJUSTMENT").orElseThrow();
        row.setParamValue("false");
        parameterRepository.saveAndFlush(row);
        StockVoucher draft = new StockVoucher();
        draft.setVoucherType(StockVoucherType.OPENING);
        assertThatThrownBy(() -> stockVoucherService.create(1L, 1L, draft, List.of()))
                .hasMessageContaining("INV_TX_ALLOW_MANUAL_ADJUSTMENT");
    }
}
